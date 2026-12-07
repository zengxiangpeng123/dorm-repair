package com.zxp.dormrepair;

import static org.junit.jupiter.api.Assertions.assertEquals;

import com.zxp.dormrepair.service.AiRiskReviewService;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.HexFormat;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.annotation.Transactional;

@EnabledIfEnvironmentVariable(named = "RUN_MYSQL_RISK_QUEUE_TEST", matches = "(?i)true")
@EnabledIfEnvironmentVariable(named = "DB_NAME", matches = "dorm_repair_redesign_[a-z0-9_]+")
@SpringBootTest(properties = {
        "app.store=mysql",
        "app.demo=false",
        "spring.datasource.url=jdbc:mysql://${DB_HOST:127.0.0.1}:${DB_PORT:3306}/${DB_NAME}?useSSL=false&allowPublicKeyRetrieval=true",
        "spring.datasource.username=${DB_USER:root}",
        "spring.datasource.password=${DB_PASSWORD:}"
})
class AiRiskReviewQueueMySqlTest {

    @Autowired JdbcTemplate jdbc;
    @Autowired AiRiskReviewService service;

    @Test
    @Transactional
    void validReviewRemainsVisibleAfterTwoHundredStaleRows() {
        String oldDesc = "旧故障";
        String oldHash = hash(oldDesc);
        for (int i = 0; i < 200; i++) {
            String no = String.format("STALE-%03d", i);
            String id = String.format("stale-risk-%03d", i);
            insertOrder(no, "CLOSED", oldDesc);
            insertTask(id, no, oldHash);
            insertReview(id, no);
        }
        String current = "CURRENT-RISK";
        String currentDesc = "浴室仍在漫水";
        String currentId = "current-risk";
        insertOrder(current, "REPAIRING", currentDesc);
        insertTask(currentId, current, hash(currentDesc));
        insertReview(currentId, current);

        var pending = service.pending();

        assertEquals(1, pending.size());
        assertEquals(currentId, pending.get(0).id());
        Integer stale = jdbc.queryForObject(
                "SELECT COUNT(*) FROM t_ai_risk_review WHERE status='SUPERSEDED'", Integer.class);
        assertEquals(200, stale);
    }

    private void insertOrder(String no, String status, String description) {
        jdbc.update("""
                INSERT INTO t_work_order
                  (no,status,version,building_id,floor,room,student_id,student_name,description,
                   visit_window,category,level,level_source,worker_id,created_at)
                VALUES (?, ?, 1, 'B7', 4, '402', 'S001', '验收', ?, '全天', '给排水', '普通', 'DEFAULT', 'W0428', NOW())
                """, no, status, description);
    }

    private void insertTask(String id, String no, String hash) {
        jdbc.update("""
                INSERT INTO t_ai_review_task
                  (id,order_no,order_version,input_hash,model,provider,status,attempts,requested_at,
                   category,level,confidence,basis,source,latency_ms,applied)
                VALUES (?, ?, 1, ?, 'test', 'test', 'SUCCEEDED', 1, NOW(),
                        '给排水', '紧急', 0.99, '存在漫水风险', 'llm', 1, 0)
                """, id, no, hash);
    }

    private void insertReview(String id, String no) {
        jdbc.update("""
                INSERT INTO t_ai_risk_review(id,order_no,original_level,status,requested_at)
                VALUES (?, ?, '普通', 'PENDING', NOW())
                """, id, no);
    }

    private static String hash(String text) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256")
                    .digest((text == null ? "" : text).getBytes(StandardCharsets.UTF_8)));
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }
}
