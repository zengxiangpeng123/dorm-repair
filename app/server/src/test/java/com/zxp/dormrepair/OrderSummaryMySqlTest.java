package com.zxp.dormrepair;

import static org.junit.jupiter.api.Assertions.assertEquals;

import com.zxp.dormrepair.statemachine.ActorType;
import com.zxp.dormrepair.store.OrderRepository;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.mybatis.spring.SqlSessionTemplate;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.annotation.Transactional;

@EnabledIfEnvironmentVariable(named = "RUN_MYSQL_SUMMARY_TEST", matches = "(?i)true")
@EnabledIfEnvironmentVariable(named = "DB_NAME", matches = "dorm_repair_redesign_[a-z0-9_]+")
@SpringBootTest(properties = {
        "app.store=mysql",
        "app.demo=false",
        "spring.datasource.url=jdbc:mysql://${DB_HOST:127.0.0.1}:${DB_PORT:3306}/${DB_NAME}?useSSL=false&allowPublicKeyRetrieval=true",
        "spring.datasource.username=${DB_USER:root}",
        "spring.datasource.password=${DB_PASSWORD:}"
})
class OrderSummaryMySqlTest {
    @Autowired JdbcTemplate jdbc;
    @Autowired OrderRepository orders;
    @Autowired SqlSessionTemplate session;

    @Test
    @Transactional
    void tenAndFiftyOrdersBothUseTwoSelects() {
        String owner = "SUMMARY_SQL_OWNER";
        String insert = """
                INSERT INTO t_work_order
                  (no,status,building_id,floor,room,student_id,student_name,description,
                   visit_window,category,level,level_source,created_at)
                VALUES (?, 'PENDING', 'B7', 4, '402', ?, '验收', '实际分页验收',
                        '全天', '给排水', '普通', 'DEFAULT', NOW())
                """;
        for (int i = 0; i < 50; i++) {
            jdbc.update(insert, "SUMMARY-SQL-" + i, owner);
        }
        for (int size : new int[]{10, 50}) {
            session.clearCache();
            long before = selects();
            var result = orders.summaryPageForActor(ActorType.STUDENT, owner, "ALL", 1, size);
            long statementCount = selects() - before;
            assertEquals(size, result.items().size());
            assertEquals(50, result.total());
            assertEquals(2, statementCount, "SELECT count for summary page " + size);
        }
    }

    private long selects() {
        return jdbc.queryForObject("SHOW SESSION STATUS LIKE 'Com_select'", (rs, row) -> rs.getLong(2));
    }
}
