package com.zxp.dormrepair.service;

import com.zxp.dormrepair.common.TimeUtil;
import java.time.Duration;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.MediaType;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Service;
import org.springframework.web.client.RestClient;

/**
 * 调 Python 定级服务。
 *
 * <p>两条路，超时完全不一样，别合并：
 * <ul>
 *   <li>{@link #classifyFast} —— 学生点提交那一步。只跑规则，毫秒级，1.5 秒还拿不到就兜底，
 *       绝不让学生的提交流程卡住。</li>
 *   <li>{@link #classify} —— 后台复核。真模型，单次实测 2~19 秒（同一个模型，快慢差 10 倍），
 *       所以给 30 秒，而且必须在另一个线程里跑，不能挂在学生的请求上。</li>
 * </ul>
 *
 * <p>三件不许变的事：① 拿不到就兜底，兜底也标 levelSource=FALLBACK，让人事后看得见这次是猜的；
 * ② 兜底也要给类型和紧急程度；③ AI 只回答"是哪类、多急、凭什么"，不碰工单状态。
 */
@Service
public class AiClient {

    private static final Logger log = LoggerFactory.getLogger(AiClient.class);

    /** 判不出来时用的兜底档：较急而不是普通 —— 宁可让师傅多跑一趟，也别把漏水的单压到明天。 */
    static final String FALLBACK_LEVEL = "较急";
    static final String FALLBACK_CATEGORY = "给排水";

    private final RestClient fast;
    private final RestClient slow;
    private final String baseUrl;
    private final String model;
    private final String provider;
    private final int fastMs;
    private final int slowMs;

    @Value("${app.ai.admin-token:}")
    private String adminToken;

    public AiClient(@Value("${app.ai.base-url:http://127.0.0.1:8001}") String baseUrl,
                    @Value("${app.ai.model:agnes-3.0-flash}") String model,
                    @Value("${app.ai.provider:agnes-ai}") String provider,
                    @Value("${app.ai.timeout-ms:1500}") int fastMs,
                    @Value("${app.ai.review-timeout-ms:30000}") int slowMs) {
        this.baseUrl = baseUrl;
        this.model = model;
        this.provider = provider;
        this.fastMs = fastMs;
        this.slowMs = slowMs;
        this.fast = build(baseUrl, fastMs);
        this.slow = build(baseUrl, slowMs);
    }

    private static RestClient build(String baseUrl, int timeoutMs) {
        SimpleClientHttpRequestFactory f = new SimpleClientHttpRequestFactory();
        f.setConnectTimeout(Duration.ofMillis(Math.min(timeoutMs, 3000)));
        f.setReadTimeout(Duration.ofMillis(timeoutMs));
        return RestClient.builder().baseUrl(baseUrl).requestFactory(f).build();
    }

    /**
     * 判断结果。fallback=true 表示没有采用模型结果；errorCode 用于审计，不进入状态机。
     */
    public record Verdict(String category, String level, double confidence, String basis,
                          boolean fallback, String source, String model, int attempts,
                          String errorCode, String errorMessage, long latencyMs) {

        public static Verdict manual(String category, String level, String basis) {
            return new Verdict(category, level, 1.0, basis, false, "MANUAL", null, 0,
                    null, null, 0);
        }
    }

    /** 提交那一步用：只跑规则，不等模型。 */
    public Verdict classifyFast(String desc) {
        return call(fast, desc, true, "规则");
    }

    /** 后台复核用：真模型，慢。必须在异步线程里调用。 */
    public Verdict classify(String desc) {
        return call(slow, desc, false, "模型");
    }

    @SuppressWarnings("unchecked")
    private Verdict call(RestClient client, String desc, boolean onlyRules, String who) {
        long t0 = System.currentTimeMillis();
        String safeDesc = AiInputSanitizer.sanitize(desc);
        try {
            Map<String, Object> body = client.post()
                    .uri("/classify")
                    .contentType(MediaType.APPLICATION_JSON)
                    .body(Map.of("desc", safeDesc, "fast", onlyRules))
                    .retrieve()
                    .body(Map.class);
            long ms = System.currentTimeMillis() - t0;
            if (body == null) {
                return fallback(safeDesc, who + "返回空内容");
            }
            String category = str(body.get("category"), "");
            String level = str(body.get("level"), "");
            double confidence = body.get("confidence") instanceof Number n ? n.doubleValue() : Double.NaN;
            String basis = str(body.get("basis"), "");
            if (!List.of("给排水", "电气", "电器", "门窗家具", "网络").contains(category)
                    || !List.of("普通", "较急", "紧急").contains(level)
                    || !Double.isFinite(confidence) || confidence < 0 || confidence > 1
                    || basis.isBlank() || basis.length() > 300) {
                Verdict safe = fallback(safeDesc, who + "定级字段无效");
                return new Verdict(safe.category(), safe.level(), safe.confidence(), safe.basis(),
                        true, "FALLBACK", model, 0, "AI_INVALID_OUTPUT", "定级字段无效", ms);
            }
            // source 只用于日志：llm=真模型 / rule-gate=安全闸拦下没调模型 / rule-fast=调用方要求先给快的
            String remote = str(body.get("source"), "AI");
            String remoteModel = str(body.get("model"), model);
            int attempts = body.get("attempts") instanceof Number n ? n.intValue() : 1;
            String errorCode = body.get("errorCode") == null ? null : String.valueOf(body.get("errorCode"));
            String errorMessage = body.get("errorMessage") == null ? null : String.valueOf(body.get("errorMessage"));
            log.debug("AI 定级 {}ms -> {} {} {} [{}]", ms, category, level, confidence, remote);
            boolean fallback = Boolean.TRUE.equals(body.get("fallback"));
            return new Verdict(category, level, confidence, basis, fallback, fallback ? "FALLBACK" : "AI", remoteModel,
                    attempts, errorCode, errorMessage, ms);
        } catch (Exception e) {
            long ms = System.currentTimeMillis() - t0;
            log.warn("AI 定级不可用（{}ms，{}），走兜底：{}", ms, e.getClass().getSimpleName(),
                    e.getMessage());
            return fallback(safeDesc, "AI 不可用：" + e.getClass().getSimpleName());
        }
    }

    /**
     * 兜底：给一个能用的类型和保守的紧急程度，并把原因写进依据，方便事后追。
     * 兜底里也做一次最朴素的关键词判断——安全类词命中就直接紧急，细节交人工。
     */
    /** 模型设置由 Python AI 服务保存到本机忽略文件，密钥不回传浏览器。 */
    @SuppressWarnings("unchecked")
    public Map<String, Object> modelConfig() {
        Map<String, Object> body = fast.get().uri("/config")
                .headers(headers -> {
                    if (adminToken != null && !adminToken.isBlank()) {
                        headers.set("X-AI-Admin-Token", adminToken);
                    }
                })
                .retrieve().body(Map.class);
        return body == null ? Map.of() : body;
    }

    @SuppressWarnings("unchecked")
    public Map<String, Object> saveModelConfig(Map<String, Object> config) {
        Map<String, Object> body = fast.put().uri("/config")
                .headers(headers -> {
                    if (adminToken != null && !adminToken.isBlank()) {
                        headers.set("X-AI-Admin-Token", adminToken);
                    }
                })
                .contentType(MediaType.APPLICATION_JSON)
                .body(config == null ? Map.of() : config)
                .retrieve().body(Map.class);
        return body == null ? Map.of() : body;
    }

    @SuppressWarnings("unchecked")
    public Map<String, Object> testModelConfig(Map<String, Object> config) {
        Map<String, Object> body = slow.post().uri("/config/test")
                .headers(headers -> {
                    if (adminToken != null && !adminToken.isBlank()) {
                        headers.set("X-AI-Admin-Token", adminToken);
                    }
                })
                .contentType(MediaType.APPLICATION_JSON)
                .body(config == null ? Map.of() : config)
                .retrieve().body(Map.class);
        return body == null ? Map.of() : body;
    }
    public record AssistantReply(String answer, String intent, String source, String model,
                                 long latencyMs, List<String> suggestions) {
    }

    /** 管理端只读问答。失败返回 null，由业务层生成离线摘要。 */
    @SuppressWarnings("unchecked")
    public AssistantReply assistant(String message, Map<String, Object> facts) {
        long t0 = System.currentTimeMillis();
        String safeMessage = AiInputSanitizer.sanitize((message == null ? "" : message).trim());
        try {
            Map<String, Object> body = slow.post()
                    .uri("/assistant")
                    .contentType(MediaType.APPLICATION_JSON)
                    .body(Map.of("message", safeMessage, "facts", facts == null ? Map.of() : facts))
                    .retrieve()
                    .body(Map.class);
            long ms = System.currentTimeMillis() - t0;
            if (body == null) return null;
            String answer = str(body.get("answer"), "").trim();
            if (answer.isEmpty() || answer.length() > 2000) return null;
            String intent = str(body.get("intent"), "help");
            String source = str(body.get("source"), "local-rule");
            String remoteModel = body.get("model") == null ? null : String.valueOf(body.get("model"));
            List<String> suggestions = body.get("suggestions") instanceof List<?> raw
                    ? raw.stream().filter(v -> v != null && !String.valueOf(v).isBlank())
                    .map(String::valueOf).limit(4).toList()
                    : List.of();
            return new AssistantReply(answer, intent, source, remoteModel, ms, suggestions);
        } catch (Exception e) {
            log.warn("管理端 AI 助手不可用（{}ms，{}），返回离线摘要：{}",
                    System.currentTimeMillis() - t0, e.getClass().getSimpleName(), e.getMessage());
            return null;
        }
    }
    public Verdict fallback(String desc, String why) {
        String text = desc == null ? "" : desc;
        List<String> safety = List.of("漏电", "触电", "打火", "冒烟", "起火", "着火", "焦味", "糊味", "煤气味", "破皮", "发麻");
        List<String> waterRisk = List.of("快接满", "接满了", "快满", "漫出来", "淹", "积水", "全是水", "溢出来", "快溢");
        String level = FALLBACK_LEVEL;
        StringBuilder basis = new StringBuilder(why).append("，按保守档兜底");
        for (String w : safety) {
            if (text.contains(w)) {
                level = "紧急";
                basis.append("；描述里有「").append(w).append("」，按安全类定紧急");
                break;
            }
        }
        if (FALLBACK_LEVEL.equals(level)) {
            for (String w : waterRisk) {
                if (text.contains(w)) {
                    level = "紧急";
                    basis.append("；描述里有「").append(w).append("」，按浸水风险定紧急");
                    break;
                }
            }
        }
        basis.append("（时间 ").append(TimeUtil.now()).append("）");
        return new Verdict(FALLBACK_CATEGORY, level, 0.0, basis.toString(), true, "FALLBACK",
                model, 0, "AI_UNAVAILABLE", why, 0);
    }

    /** 给 /health 与看板用：不仅服务在线，还要确认 LLM 模式、密钥和模型配置都真正生效。 */
    @SuppressWarnings("unchecked")
    public Map<String, Object> health() {
        long t0 = System.currentTimeMillis();
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("baseUrl", baseUrl);
        m.put("model", model);
        m.put("provider", provider);
        m.put("timeoutMs", fastMs);
        m.put("reviewTimeoutMs", slowMs);
        try {
            Map<String, Object> body = fast.get().uri("/health").retrieve().body(Map.class);
            m.put("up", true);
            m.put("latencyMs", System.currentTimeMillis() - t0);
            m.put("remote", body);
            Map<String, Object> classifier = body == null ? Map.of()
                    : body.get("classifier") instanceof Map<?, ?> c
                    ? (Map<String, Object>) c : Map.of();
            String mode = str(classifier.get("mode"), "");
            boolean llmEnabled = Boolean.TRUE.equals(classifier.get("llmEnabled"));
            String remoteModel = str(classifier.get("model"), "");
            m.put("mode", mode);
            m.put("llmEnabled", llmEnabled);
            m.put("remoteModel", remoteModel);
            m.put("modelMatched", model.equals(remoteModel));
            m.put("llmReady", llmEnabled && model.equals(remoteModel));
            if (!llmEnabled) {
                m.put("warning", "AI service is not running in LLM mode with an API key");
            } else if (!model.equals(remoteModel)) {
                m.put("warning", "AI service model does not match the backend model");
            }
        } catch (Exception e) {
            m.put("up", false);
            m.put("llmReady", false);
            m.put("latencyMs", System.currentTimeMillis() - t0);
            m.put("error", e.getClass().getSimpleName());
        }
        return m;
    }

    public String model() {
        return model;
    }

    public String provider() {
        return provider;
    }

    private static String str(Object v, String dft) {
        return v == null || String.valueOf(v).isBlank() ? dft : String.valueOf(v);
    }
}
