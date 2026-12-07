package com.zxp.dormrepair.store;

import com.zxp.dormrepair.domain.AiReviewTask;
import com.zxp.dormrepair.common.TimeUtil;
import java.util.Collection;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

@Repository
public class AiRiskReviewRepository {
    private final JdbcTemplate jdbc;
    private final boolean persistent;
    private final Map<String, Review> memory = new ConcurrentHashMap<>();

    public AiRiskReviewRepository(JdbcTemplate jdbc, @Value("${app.store:mysql}") String store) {
        this.jdbc = jdbc;
        this.persistent = "mysql".equalsIgnoreCase(store);
    }

    public record Review(String id, String orderNo, String originalLevel, String status, String requestedAt,
                         String decidedBy, String reason, String decidedAt) {
    }

    private static final org.springframework.jdbc.core.RowMapper<Review> ROW = (rs, ignored) ->
            new Review(rs.getString("id"), rs.getString("order_no"), rs.getString("original_level"),
                    rs.getString("status"), rs.getString("requested_at"), rs.getString("decided_by"),
                    rs.getString("reason"), rs.getString("decided_at"));

    public void enqueue(AiReviewTask task, String originalLevel) {
        String at = TimeUtil.now();
        if (persistent) {
            jdbc.update("""
                    INSERT INTO t_ai_risk_review(id, order_no, original_level, status, requested_at)
                    VALUES (?, ?, ?, 'PENDING', ?) ON DUPLICATE KEY UPDATE id = id
                    """, task.id(), task.orderNo(), originalLevel, at);
        } else {
            memory.putIfAbsent(task.id(), new Review(task.id(), task.orderNo(), originalLevel,
                    "PENDING", at, null, null, null));
        }
    }

    /**
     * 某张工单当前是否仍有一条待处理的风险复核。
     *
     * <p>这里只按审查记录判断；调用方还要用任务输入摘要确认建议仍对应当前描述。
     */
    public Optional<Review> findPending(String orderNo) {
        if (persistent) {
            return jdbc.query("""
                    SELECT * FROM t_ai_risk_review
                    WHERE order_no = ? AND status = 'PENDING'
                    ORDER BY requested_at DESC, id DESC LIMIT 1
                    """, ROW, orderNo).stream().findFirst();
        }
        return memory.values().stream()
                .filter(r -> orderNo.equals(r.orderNo()) && "PENDING".equals(r.status()))
                .sorted(Comparator.comparing(Review::requestedAt).reversed()
                        .thenComparing(Review::id, Comparator.reverseOrder()))
                .findFirst();
    }

    /**
     * 先把已结束、已删除或业务阶段不允许复核的事项移出待办。
     *
     * <p>MySQL 在这里用联接完成清理，后续查询就不会被长期占用容量的旧记录堵住。
     * 内存实现没有工单表，由服务层逐条校验并调用 {@link #supersede(String, String)}。
     */
    public int supersedeIneligible(Collection<String> eligibleStatuses) {
        if (!persistent || eligibleStatuses.isEmpty()) {
            return 0;
        }
        String placeholders = String.join(",", java.util.Collections.nCopies(eligibleStatuses.size(), "?"));
        List<Object> args = new java.util.ArrayList<>();
        args.add("工单已结束、删除或不再允许风险复核");
        args.add(TimeUtil.now());
        args.addAll(eligibleStatuses);
        String sql = """
                UPDATE t_ai_risk_review r
                LEFT JOIN t_work_order o ON o.no = r.order_no
                SET r.status = 'SUPERSEDED', r.decided_by = 'SYSTEM',
                    r.reason = ?, r.decided_at = ?
                WHERE r.status = 'PENDING'
                  AND (o.no IS NULL OR o.status NOT IN (%s))
                """.formatted(placeholders);
        return jdbc.update(sql, args.toArray());
    }

    /** 只返回仍可复核的工单；数据库在 LIMIT 前完成联接过滤，避免无效记录占满队列。 */
    public List<Review> pending(Collection<String> eligibleStatuses) {
        if (persistent) {
            if (eligibleStatuses.isEmpty()) {
                return List.of();
            }
            String placeholders = String.join(",", java.util.Collections.nCopies(eligibleStatuses.size(), "?"));
            String sql = """
                    SELECT r.* FROM t_ai_risk_review r
                    JOIN t_work_order o ON o.no = r.order_no
                    WHERE r.status = 'PENDING' AND o.status IN (%s)
                    ORDER BY r.requested_at, r.id LIMIT 200
                    """.formatted(placeholders);
            return jdbc.query(sql, ROW, eligibleStatuses.toArray());
        }
        return memory.values().stream()
                .filter(r -> "PENDING".equals(r.status()))
                .sorted(Comparator.comparing(Review::requestedAt).thenComparing(Review::id))
                .toList();
    }

    /** 将一条无法继续处理的待办保留为终态，便于审计但不再占队列。 */
    public void supersede(String id, String reason) {
        String at = TimeUtil.now();
        if (persistent) {
            jdbc.update("""
                    UPDATE t_ai_risk_review
                    SET status = 'SUPERSEDED', decided_by = 'SYSTEM', reason = ?, decided_at = ?
                    WHERE id = ? AND status = 'PENDING'
                    """, reason, at, id);
            return;
        }
        memory.computeIfPresent(id, (ignored, current) -> "PENDING".equals(current.status())
                ? new Review(current.id(), current.orderNo(), current.originalLevel(), "SUPERSEDED",
                        current.requestedAt(), "SYSTEM", reason, at)
                : current);
    }

    public Optional<Review> lock(String id) {
        if (persistent) {
            return jdbc.query("SELECT * FROM t_ai_risk_review WHERE id = ? FOR UPDATE", ROW, id)
                    .stream().findFirst();
        }
        return Optional.ofNullable(memory.get(id));
    }

    public Review decide(Review current, String status, String actor, String reason) {
        String at = TimeUtil.now();
        if (persistent) {
            jdbc.update("""
                    UPDATE t_ai_risk_review SET status = ?, decided_by = ?, reason = ?, decided_at = ? WHERE id = ?
                    """, status, actor, reason, at, current.id());
        }
        var updated = new Review(current.id(), current.orderNo(), current.originalLevel(), status,
                current.requestedAt(), actor, reason, at);
        if (!persistent) {
            memory.put(current.id(), updated);
        }
        return updated;
    }
}
