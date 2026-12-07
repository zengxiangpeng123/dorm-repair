package com.zxp.dormrepair.service;

import com.zxp.dormrepair.auth.UserAccount;
import com.zxp.dormrepair.auth.UserRepository;
import com.zxp.dormrepair.common.TimeUtil;
import com.zxp.dormrepair.domain.AiReviewTask;
import com.zxp.dormrepair.domain.WorkOrder;
import com.zxp.dormrepair.statemachine.ActorType;
import com.zxp.dormrepair.store.OrderRepository;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.springframework.stereotype.Service;

/**
 * 管理端只读问答。服务层只汇总数据库事实，不调用任何写服务。
 *
 * <p>AI 服务可用时把这份快照交给助手做自然语言回答；不可用时仍返回基于同一份快照的离线摘要。
 */
@Service
public class AdminAssistantService {

    private static final Pattern ORDER_NO = Pattern.compile("(?<![A-Za-z0-9])BX\\d{11}(?:-R\\d+)?(?![A-Za-z0-9])", Pattern.CASE_INSENSITIVE);
    private static final String BOUNDARY = "助手只读，不推进工单状态；派工、审查、撤销和人员变更仍须在管理流程中确认。";

    private final QueryService query;
    private final UserRepository users;
    private final OrderRepository orders;
    private final AiClient ai;

    public AdminAssistantService(QueryService query, UserRepository users,
                                 OrderRepository orders, AiClient ai) {
        this.query = query;
        this.users = users;
        this.orders = orders;
        this.ai = ai;
    }

    public Map<String, Object> chat(String rawMessage) {
        String message = rawMessage == null ? "" : rawMessage.trim();
        if (message.isEmpty()) {
            throw com.zxp.dormrepair.common.BizException.badRequest("请输入要询问的问题");
        }
        if (message.length() > 500) {
            throw com.zxp.dormrepair.common.BizException.badRequest("问题不能超过 500 个字符");
        }
        Map<String, Object> facts = facts(message);
        AiClient.AssistantReply remote = ai.assistant(message, facts);
        Map<String, Object> out = new LinkedHashMap<>();
        if (remote == null) {
            out.put("answer", fallbackAnswer(message, facts));
            out.put("intent", intent(message));
            out.put("source", "local-fallback");
            out.put("model", null);
            out.put("latencyMs", 0);
            out.put("suggestions", suggestions(intent(message)));
        } else {
            out.put("answer", remote.answer());
            out.put("intent", remote.intent());
            out.put("source", remote.source());
            out.put("model", remote.model());
            out.put("latencyMs", remote.latencyMs());
            out.put("suggestions", remote.suggestions());
        }
        out.put("generatedAt", TimeUtil.now());
        out.put("boundary", BOUNDARY);
        out.put("snapshot", snapshot(facts));
        return out;
    }

    private Map<String, Object> facts(String message) {
        Map<String, Object> dashboard = query.dashboard();
        Map<String, Object> exceptions = query.exceptions();
        Map<String, Object> rework = query.reworkReviews();
        Map<String, Object> aiPage = query.aiReviewTasks(1, 5);
        List<UserAccount> accounts = users.all();

        Map<String, Object> facts = new LinkedHashMap<>();
        facts.put("active", dashboard.get("active"));
        facts.put("pendingArchive", dashboard.get("pendingArchive"));
        facts.put("exceptionTotal", dashboard.get("exceptionTotal"));
        facts.put("avgFixMinutes", dashboard.get("avgFixMinutes"));
        facts.put("zeroManual", dashboard.get("zeroManual"));
        facts.put("byBuilding", dashboard.get("byBuilding"));
        facts.put("exceptionBreakdown", exceptions.get("counts"));
        facts.put("exceptions", firstItems(exceptions.get("items"), 5));
        facts.put("reworkPending", rework.getOrDefault("total", 0));

        Map<String, Object> review = new LinkedHashMap<>();
        review.put("total", aiPage.getOrDefault("total", 0));
        review.put("recent", recentAiReviews(aiPage.get("items")));
        facts.put("aiReview", review);

        Map<String, Object> people = new LinkedHashMap<>();
        people.put("students", countRole(accounts, ActorType.STUDENT));
        people.put("workers", countRole(accounts, ActorType.WORKER));
        people.put("admins", countRole(accounts, ActorType.ADMIN));
        people.put("inactive", accounts.stream().filter(user -> !user.active()).count());
        facts.put("users", people);

        Matcher matcher = ORDER_NO.matcher(message);
        if (matcher.find()) {
            WorkOrder order = orders.get(matcher.group().toUpperCase(Locale.ROOT));
            if (order != null) facts.put("order", orderFacts(order));
        }
        return facts;
    }

    private List<Map<String, Object>> firstItems(Object raw, int limit) {
        if (!(raw instanceof List<?> list)) return List.of();
        List<Map<String, Object>> out = new ArrayList<>();
        for (Object value : list) {
            if (value instanceof Map<?, ?> map) {
                Map<String, Object> item = new LinkedHashMap<>();
                map.forEach((key, val) -> item.put(String.valueOf(key), val));
                out.add(item);
                if (out.size() >= limit) break;
            }
        }
        return out;
    }

    private List<Map<String, Object>> recentAiReviews(Object raw) {
        if (!(raw instanceof List<?> list)) return List.of();
        List<Map<String, Object>> out = new ArrayList<>();
        for (Object value : list) {
            if (!(value instanceof AiReviewTask task)) continue;
            Map<String, Object> item = new LinkedHashMap<>();
            item.put("orderNo", task.orderNo());
            item.put("status", task.status());
            item.put("model", task.model());
            item.put("latencyMs", task.latencyMs());
            item.put("errorCode", task.errorCode());
            out.add(item);
        }
        return out;
    }

    private long countRole(List<UserAccount> accounts, ActorType role) {
        return accounts.stream().filter(user -> user.role() == role).count();
    }

    private Map<String, Object> orderFacts(WorkOrder order) {
        Map<String, Object> item = new LinkedHashMap<>();
        item.put("no", order.getNo());
        item.put("status", order.getStatus() == null ? null : order.getStatus().name());
        item.put("statusLabel", order.getStatus() == null ? null : order.getStatus().label());
        item.put("location", order.location());
        item.put("description", order.getDescription());
        item.put("category", order.getCategory());
        item.put("level", order.getLevel());
        item.put("workerName", order.getWorkerName());
        return item;
    }

    private Map<String, Object> snapshot(Map<String, Object> facts) {
        Map<String, Object> out = new LinkedHashMap<>();
        for (String key : List.of("active", "pendingArchive", "exceptionTotal", "reworkPending")) {
            out.put(key, facts.getOrDefault(key, 0));
        }
        Map<String, Object> review = facts.get("aiReview") instanceof Map<?, ?> map
                ? toMap(map) : Map.of();
        out.put("aiReviewTotal", review.getOrDefault("total", 0));
        return out;
    }

    private Map<String, Object> toMap(Map<?, ?> raw) {
        Map<String, Object> out = new LinkedHashMap<>();
        raw.forEach((key, value) -> out.put(String.valueOf(key), value));
        return out;
    }

    private String intent(String message) {
        String text = message.toLowerCase(Locale.ROOT);
        if (ORDER_NO.matcher(message).find()) return "order";
        if (containsAny(text, "人员", "师傅", "管理员", "账号", "停用", "排班")) return "personnel";
        if (containsAny(text, "ai", "模型", "复核", "审计")) return "ai";
        if (containsAny(text, "例外", "风险", "关注", "异常", "返修", "撤销")) return "attention";
        if (containsAny(text, "完成率", "指标", "统计", "耗时", "平均", "楼栋", "口径")) return "metrics";
        if (containsAny(text, "待办", "在办", "当前", "今天", "概况", "多少", "情况")) return "overview";
        return "help";
    }

    private boolean containsAny(String text, String... words) {
        for (String word : words) if (text.contains(word)) return true;
        return false;
    }

    private List<String> suggestions(String intent) {
        return switch (intent) {
            case "overview" -> List.of("哪些工单需要关注？", "AI 复核情况如何？", "人员配置是否正常？");
            case "attention" -> List.of("当前总体情况如何？", "AI 复核情况如何？", "维修效率指标怎么看？");
            case "ai" -> List.of("哪些工单需要关注？", "当前总体情况如何？", "人员配置是否正常？");
            case "personnel" -> List.of("当前总体情况如何？", "哪些工单需要关注？", "维修效率指标怎么看？");
            case "metrics" -> List.of("当前总体情况如何？", "哪些工单需要关注？", "AI 复核情况如何？");
            default -> List.of("当前总体情况如何？", "哪些工单需要关注？", "人员配置是否正常？");
        };
    }

    private String fallbackAnswer(String message, Map<String, Object> facts) {
        String intent = intent(message);
        long active = number(facts.get("active"));
        long exceptions = number(facts.get("exceptionTotal"));
        long rework = number(facts.get("reworkPending"));
        if ("personnel".equals(intent)) {
            Map<String, Object> people = facts.get("users") instanceof Map<?, ?> map ? toMap(map) : Map.of();
            return "当前共有学生 " + people.getOrDefault("students", 0) + " 人、师傅 "
                    + people.getOrDefault("workers", 0) + " 人、管理员 " + people.getOrDefault("admins", 0)
                    + " 人，停用账号 " + people.getOrDefault("inactive", 0) + " 个。\n" + BOUNDARY;
        }
        if ("ai".equals(intent)) {
            Map<String, Object> review = facts.get("aiReview") instanceof Map<?, ?> map ? toMap(map) : Map.of();
            return "AI 复核记录共 " + number(review.get("total"))
                    + " 条。服务当前未返回增强回答，但审计数据仍可在管理台查看。\n" + BOUNDARY;
        }
        if ("order".equals(intent)) {
            Object order = facts.get("order");
            return (order == null ? "没有找到该单号的可见工单。" : "已找到该工单，详情可结合监测台列表查看。")
                    + "\n当前实时概况：在办 " + active + " 张，例外 " + exceptions + " 条。\n" + BOUNDARY;
        }
        return "当前有 " + active + " 张在办工单、" + exceptions + " 条例外待看、" + rework
                + " 条返修申请待审查。AI 服务未返回增强回答，以下数据仍来自实时数据库。\n" + BOUNDARY;
    }

    private long number(Object value) {
        return value instanceof Number n ? n.longValue() : 0L;
    }
}
