package com.zxp.dormrepair.service;

import com.zxp.dormrepair.common.BizException;
import com.zxp.dormrepair.common.TimeUtil;
import com.zxp.dormrepair.domain.Actor;
import com.zxp.dormrepair.domain.AiReviewTask;
import com.zxp.dormrepair.statemachine.ActorType;
import com.zxp.dormrepair.statemachine.OrderStatus;
import com.zxp.dormrepair.store.AiReviewTaskRepository;
import com.zxp.dormrepair.store.AiRiskReviewRepository;
import com.zxp.dormrepair.store.OrderRepository;
import java.util.List;
import java.util.Set;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class AiRiskReviewService {
    private static final List<String> LEVELS = List.of("普通", "较急", "紧急");
    private static final Set<OrderStatus> ELIGIBLE = Set.of(
            OrderStatus.PENDING, OrderStatus.ASSIGNED, OrderStatus.REPAIRING, OrderStatus.PARTS);
    private static final List<String> ELIGIBLE_NAMES = ELIGIBLE.stream().map(Enum::name).sorted().toList();
    private final AiRiskReviewRepository reviews;
    private final AiReviewTaskRepository tasks;
    private final OrderRepository orders;
    @org.springframework.beans.factory.annotation.Value("${app.ai.risk-review-write-enabled:true}")
    private boolean writesEnabled = true;

    public AiRiskReviewService(AiRiskReviewRepository reviews, AiReviewTaskRepository tasks, OrderRepository orders) {
        this.reviews = reviews;
        this.tasks = tasks;
        this.orders = orders;
    }

    public record PendingView(String id, String orderNo, int orderVersion, String currentLevel, String proposedLevel,
                              String category, String basis, String workerId, String requestedAt) {
    }

    public List<PendingView> pending() {
        reviews.supersedeIneligible(ELIGIBLE_NAMES);
        return reviews.pending(ELIGIBLE_NAMES).stream().map(review -> {
            var task = tasks.find(review.id()).orElse(null);
            var order = orders.get(review.orderNo());
            if (task == null || order == null || !ELIGIBLE.contains(order.getStatus())
                    || !AiReviewService.inputHash(order.getDescription()).equals(task.inputHash())) {
                reviews.supersede(review.id(), "任务缺失、工单失效或故障描述已变化");
                return null;
            }
            return new PendingView(review.id(), review.orderNo(), order.getVersion(), order.getLevel(),
                    task.level(), task.category(), task.basis(), order.getWorkerId(), review.requestedAt());
        }).filter(java.util.Objects::nonNull).toList();
    }

    public void enqueue(AiReviewTask task, String currentLevel) {
        if (writesEnabled) {
            reviews.enqueue(task, currentLevel);
        }
    }

    public boolean pendingFor(com.zxp.dormrepair.domain.WorkOrder order) {
        if (order == null || !ELIGIBLE.contains(order.getStatus())) {
            return false;
        }
        var review = reviews.findPending(order.getNo()).orElse(null);
        if (review == null) {
            return false;
        }
        var task = tasks.find(review.id()).orElse(null);
        return task != null && AiReviewService.inputHash(order.getDescription()).equals(task.inputHash());
    }

    static boolean escalates(String current, String proposed) {
        return proposed != null && LEVELS.contains(proposed)
                && LEVELS.indexOf(proposed) > (current == null ? -1 : LEVELS.indexOf(current));
    }

    static boolean eligible(OrderStatus status) {
        return ELIGIBLE.contains(status);
    }

    @Transactional
    public synchronized AiRiskReviewRepository.Review decide(String id, String decision, String reason,
                                                             Integer version, Actor admin) {
        if (admin.type() != ActorType.ADMIN) {
            throw BizException.forbidden("只有管理员能决定 AI 风险复核");
        }
        if (!writesEnabled) {
            throw BizException.conflict("AI_RISK_REVIEW_PAUSED", "AI 风险复核暂停处理");
        }
        if (!"APPROVE".equals(decision) && !"REJECT".equals(decision)) {
            throw BizException.badRequest("decision 只能是 APPROVE 或 REJECT");
        }
        if (reason == null || reason.isBlank() || reason.length() > 300 || version == null) {
            throw BizException.precondition("请填写审查意见并刷新工单版本", "REVIEW_DECISION_REQUIRED");
        }
        var review = reviews.lock(id).orElseThrow(() -> BizException.notFound("未找到 AI 风险复核事项"));
        if (!"PENDING".equals(review.status())) {
            throw BizException.conflict("AI_RISK_REVIEW_DECIDED", "复核事项已处理");
        }
        var order = orders.require(review.orderNo());
        if (version != order.getVersion()) {
            throw BizException.versionConflict(version, order.getVersion(), List.of());
        }
        var task = tasks.find(id).orElseThrow(() -> BizException.notFound("未找到 AI 任务"));
        if (!eligible(order.getStatus()) || !AiReviewService.inputHash(order.getDescription()).equals(task.inputHash())) {
            throw BizException.conflict("AI_RISK_REVIEW_STALE", "工单已结束或故障描述已变化");
        }
        if ("APPROVE".equals(decision)) {
            if (!orders.update(order.getNo(), version, changed -> {
                if (escalates(changed.getLevel(), task.level())) {
                    changed.setLevel(task.level());
                    changed.setCategory(task.category());
                    changed.setAiBasis(task.basis());
                    changed.setLevelSource("AI_REVIEW");
                }
            })) {
                throw BizException.conflict("VERSION_CONFLICT", "工单已更新，请刷新");
            }
            tasks.markApplied(id, TimeUtil.now());
        }
        return reviews.decide(review, "APPROVE".equals(decision) ? "APPROVED" : "REJECTED",
                admin.id(), reason.trim());
    }
}
