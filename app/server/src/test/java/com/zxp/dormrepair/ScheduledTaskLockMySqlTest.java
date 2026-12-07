package com.zxp.dormrepair;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.zxp.dormrepair.store.MybatisScheduledTaskLock;
import java.sql.Connection;
import java.sql.ResultSet;
import java.sql.Statement;
import javax.sql.DataSource;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;

/**
 * 真实 MySQL 验证：锁在专用连接上持有，业务操作结束后释放；
 * 另一连接在持有期间不能取得同名锁。测试不写业务表。
 */
@EnabledIfEnvironmentVariable(named = "RUN_MYSQL_LOCK_TEST", matches = "(?i)true")
@SpringBootTest(properties = {
        "app.store=mysql",
        "spring.datasource.url=jdbc:mysql://${DB_HOST:127.0.0.1}:${DB_PORT:3306}/${DB_NAME:dorm_repair_test}?useSSL=false&allowPublicKeyRetrieval=true",
        "spring.datasource.username=${DB_USER:root}",
        "spring.datasource.password=${DB_PASSWORD:}",
        "app.demo=false"
})
class ScheduledTaskLockMySqlTest {

    @Autowired
    private DataSource dataSource;

    @Test
    @DisplayName("真实 MySQL：专用连接持锁，另一连接获取失败，释放后可取得")
    void advisoryLockIsHeldOnOneConnection() throws Exception {
        String task = "integration-" + System.nanoTime();
        var lock = new MybatisScheduledTaskLock(dataSource);
        boolean ran = lock.runExclusive(task, 0, () -> {
            try (Connection other = dataSource.getConnection();
                 Statement st = other.createStatement();
                 ResultSet rs = st.executeQuery("SELECT GET_LOCK('dorm-scheduler-" + task + "',0)")) {
                assertTrue(rs.next());
                assertEquals(0, rs.getInt(1));
            } catch (Exception e) {
                throw new RuntimeException(e);
            }
        });
        assertTrue(ran);
        try (Connection other = dataSource.getConnection();
             Statement st = other.createStatement();
             ResultSet rs = st.executeQuery("SELECT IS_FREE_LOCK('dorm-scheduler-" + task + "')")) {
            assertTrue(rs.next());
            assertEquals(1, rs.getInt(1));
        }
    }
}
