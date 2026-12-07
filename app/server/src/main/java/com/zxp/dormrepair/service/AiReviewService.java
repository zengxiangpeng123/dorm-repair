package com.zxp.dormrepair.service;

import com.zxp.dormrepair.common.TimeUtil;
import com.zxp.dormrepair.domain.AiReviewTask;
import com.zxp.dormrepair.domain.AiReviewTaskStatus;
import com.zxp.dormrepair.domain.WorkOrder;
import com.zxp.dormrepair.statemachine.OrderStatus;
import com.zxp.dormrepair.store.AiReviewTaskRepository;
import com.zxp.dormrepair.store.OrderRepository;
import jakarta.annotation.PreDestroy;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.ThreadFactory;
import java.util.concurrent.Semaphore;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.atomic.AtomicInteger;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

/**
 * 后台的 AI 复核。
 *
 * <p>为什么不在提交时同步等模型：接的这个模型单次要 2~19 秒（同一个模型，两次能差 10 倍），
 * 而学生点"提交"绝不能站着等 19 秒。所以拆成两步：
 * 提交时用规则立刻定级（毫秒级），单子马上建好、马上能派工；模型在后台慢慢看，
 * 看完了把更准的类型和紧急程度写回去，界面上只是"定级更准了"，工单状态一步没动。
 *
 * <p>线程池是守护线程、只有 2 个：模型是外部依赖，它慢不能拖垮 Web 线程和数据库连接。
 */
@Service
public class AiReviewService {

    private static final java.util.Set<String> RETRYABLE_ERRORS = java.util.Set.of(
            "AI_UNAVAILABLE", "AI_TIMEOUT", "AI_RATE_LIMITED", "AI_UPSTREAM_ERROR");
    private static final Logger log = LoggerFactory.getLogger(AiReviewService.class);

    private final AiClient ai;
    private final OrderRepository store;
    private final AiReviewTaskRepository tasks;
    private final AiRiskReviewService riskReviews;
    private final TransactionTemplate transaction;
    private final Semaphore slots = new Semaphore(2);
    private final ExecutorService pool;
    @org.springframework.beans.factory.annotation.Value("${app.ai.review-claim-timeout-minutes:30}")
    private long reviewClaimTimeoutMinutes = 30;
    @org.springframework.beans.factory.annotation.Value("${app.ai.review-max-attempts:3}")
    private int reviewMaxAttempts = 3;
    @org.springframework.beans.factory.annotation.Value("${app.ai.auto-apply:false}")
    private boolean autoApply;
    @org.springframework.beans.factory.annotation.Value("${app.ai.review-enabled:true}")
    private boolean reviewEnabled = true;

    public AiReviewService(AiClient ai, OrderRepository store, AiReviewTaskRepository tasks,
                           AiRiskReviewService riskReviews, PlatformTransactionManager transactionManager) {
        this.ai = ai;
        this.store = store;
        this.tasks = tasks;
        this.riskReviews = riskReviews;
        this.transaction = new TransactionTemplate(transactionManager);
        AtomicInteger seq = new AtomicInteger();
        ThreadFactory tf = r -> {
            Thread t = new Thread(r, "ai-review-" + seq.incrementAndGet());
            t.setDaemon(true);
            return t;
        };
        this.pool = Executors.newFixedThreadPool(2, tf);
    }

    /**
     * 把一单丢给模型复核。立刻返回，不阻塞调用方。
     *
     * <p>只改 category / level / aiBasis / levelSource 四个字段，**不碰状态、不写事件**——
     * 状态机还是只有 Java 那 14 条边，AI 说错话顶多定级不准。
     */
    public void review(String no, String desc) {
        WorkOrder snapshot = store.get(no);
        if (snapshot == null) return;
        review(no, snapshot.getVersion(), desc);
    }

    /** 显式传入任务快照版本；调用方必须在所有同步建单动作完成后取值。 */
    public void review(String no, int orderVersion, String desc) {
        if (!reviewEnabled) {
            return;
        }
        String inputHash = inputHash(desc);
        boolean hasTransaction = TransactionSynchronizationManager.isSynchronizationActive()
                && TransactionSynchronizationManager.isActualTransactionActive();
        Runnable submit;
        if (hasTransaction && !tasks.participatesInTransaction()) {
            submit = () -> submitTask(tasks.create(no, orderVersion, inputHash, ai.model(), ai.provider()).id());
        } else {
            AiReviewTask task = tasks.create(no, orderVersion, inputHash, ai.model(), ai.provider());
            submit = () -> submitTask(task.id());
        }
        if (hasTransaction) {
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                @Override
                public void afterCommit() {
                    submit.run();
                }
            });
        } else {
            submit.run();
        }
    }

    /** 每次仅提交有空闲处理位的任务，未提交任务留在数据库中供轮询。 */
    private void submitTask(String id) {
        if (!reviewEnabled || !slots.tryAcquire()) {
            return;
        }
        try {
            pool.execute(() -> {
                try {
                    tasks.find(id).ifPresent(task -> {
                        var order = store.get(task.orderNo());
                        var desc = order == null || order.getDescription() == null ? "" : order.getDescription();
                        if (order == null || !inputHash(desc).equals(task.inputHash())) {
                            long now = TimeUtil.nowMs();
                            tasks.claim(id, now, now + leaseMillis()).ifPresent(claim ->
                                    tasks.finishClaim(id, claim.token(), AiReviewTaskStatus.SUPERSEDED,
                                            "STALE_ORDER", "工单描述已变化或已删除",
                                            null, null, null, null, null, 0));
                            return;
                        }
                        runTask(task, desc);
                    });
                } catch (RuntimeException e) {
                    log.warn("读取 AI 任务 {} 失败，保留任务等待恢复", id, e);
                } finally {
                    slots.release();
                }
            });
        } catch (RejectedExecutionException e) {
            slots.release();
        }
    }

    /** 同步执行一次已创建任务，供后台线程和确定性测试共用。 */
    public void runTask(AiReviewTask task, String desc) {
        long now = TimeUtil.nowMs();
        var claim = tasks.claim(task.id(), now, now + leaseMillis()).orElse(null);
        if (claim == null) {
            return;
        }
        String no = task.orderNo();
        try {
            AiClient.Verdict v = ai.classify(desc);
            if (v == null || (!v.fallback() && !valid(v))) {
                tasks.finishClaim(task.id(), claim.token(), AiReviewTaskStatus.FAILED, "AI_INVALID_OUTPUT",
                        "定级字段无效", null, null, null, null, null, 0);
                return;
            }
            String error = v.errorCode();
            if (v.fallback() && error != null && RETRYABLE_ERRORS.contains(error)
                    && retry(claim, error, v.errorMessage())) {
                return;
            }
            try {
                transaction.executeWithoutResult(ignored -> recordResult(claim, v));
            } catch (org.springframework.dao.TransientDataAccessException
                     | org.springframework.dao.RecoverableDataAccessException
                     | org.springframework.transaction.CannotCreateTransactionException e) {
                try {
                    if (!retry(claim, "AI_RESULT_PERSISTENCE", e.getClass().getSimpleName())) {
                        tasks.finishClaim(task.id(), claim.token(), AiReviewTaskStatus.FAILED, "AI_RESULT_PERSISTENCE",
                                e.getClass().getSimpleName(), null, null, null, null, null, 0L);
                    }
                } catch (RuntimeException retryFailure) {
                    log.warn("AI 任务 {} 暂时无法重新排队，等待租约到期", task.id(), retryFailure);
                }
            }
        } catch (Exception e) {
            tasks.finishClaim(task.id(), claim.token(), AiReviewTaskStatus.FAILED, "AI_REVIEW_EXCEPTION",
                    e.getClass().getSimpleName(), null, null, null, null, null, 0L);
            log.warn("AI 复核 {} 出错，保留规则定级", no, e);
        }
    }

    private boolean retry(AiReviewTaskRepository.Claim claim, String code, String message) {
        if (claim.task().attempts() >= Math.max(1, reviewMaxAttempts)) {
            return false;
        }
        long delay = Math.min(60_000L, 5_000L * claim.task().attempts());
        tasks.retryClaim(claim.task().id(), claim.token(), TimeUtil.nowMs() + delay, code, message);
        return true;
    }

    private void recordResult(AiReviewTaskRepository.Claim claim, AiClient.Verdict v) {
        AiReviewTask task = claim.task();
        String no = task.orderNo();
        AiReviewTaskStatus resultStatus = v.fallback()
                ? AiReviewTaskStatus.FALLBACK : AiReviewTaskStatus.SUCCEEDED;
        if (!tasks.finishClaim(task.id(), claim.token(), resultStatus, v.errorCode(), v.errorMessage(),
                v.category(), v.level(), v.confidence(), v.basis(), v.source(), v.latencyMs())) {
            return;
        }
        if (v.fallback()) {
            log.debug("AI 复核 {}：模型没给结果，保留规则定级", no);
            return;
        }
        WorkOrder cur = store.get(no);
        if (cur == null || !AiRiskReviewService.eligible(cur.getStatus())
                || !inputHash(cur.getDescription()).equals(task.inputHash())) {
            tasks.markSuperseded(task.id(), "工单已结束或故障描述已变化");
            return;
        }
        if (AiRiskReviewService.escalates(cur.getLevel(), v.level())) {
            riskReviews.enqueue(task, cur.getLevel());
            return;
        }
        if (cur.getVersion() != task.orderVersion()) {
            tasks.markSuperseded(task.id(), "工单版本已变化");
            return;
        }
        if (!autoApply || cur.getStatus() != OrderStatus.PENDING || "紧急".equals(cur.getLevel())
                || (java.util.Objects.equals(cur.getCategory(), v.category())
                    && java.util.Objects.equals(cur.getLevel(), v.level()))) {
            return;
        }
        boolean ok = store.update(no, task.orderVersion(), o -> {
            o.setCategory(v.category());
            o.setLevel(v.level());
            o.setAiBasis(v.basis());
            o.setLevelSource("AI");
        });
        if (ok) tasks.markApplied(task.id(), TimeUtil.now());
        else tasks.markSuperseded(task.id(), "CAS 写回失败");
        log.info("AI 复核 {} -> {} / {}（{}）", no, v.category(), v.level(),
                ok ? "已写回" : "写回失败");
    }

    @Scheduled(fixedDelayString = "${app.ai.review-poll-millis:5000}", initialDelay = 5000L)
    public void recoverTasks() {
        int available = slots.availablePermits();
        if (reviewEnabled && available > 0) {
            tasks.recoverable(TimeUtil.nowMs(), available).forEach(this::submitTask);
        }
    }

    private long leaseMillis() {
        return Math.max(1, reviewClaimTimeoutMinutes) * 60_000L;
    }

    private boolean valid(AiClient.Verdict verdict) {
        return verdict.category() != null && verdict.level() != null
                && java.util.List.of("给排水", "电气", "电器", "门窗家具", "网络").contains(verdict.category())
                && java.util.List.of("普通", "较急", "紧急").contains(verdict.level())
                && Double.isFinite(verdict.confidence()) && verdict.confidence() >= 0 && verdict.confidence() <= 1
                && verdict.basis() != null && verdict.basis().length() <= 300;
    }

    static String inputHash(String text) {
        try {
            return java.util.HexFormat.of().formatHex(
                    java.security.MessageDigest.getInstance("SHA-256")
                            .digest((text == null ? "" : text).getBytes(java.nio.charset.StandardCharsets.UTF_8)));
        } catch (java.security.NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 不可用", e);
        }
    }

    @PreDestroy
    void shutdown() {
        pool.shutdownNow();
    }
}
