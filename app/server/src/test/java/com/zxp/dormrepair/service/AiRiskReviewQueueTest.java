package com.zxp.dormrepair.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.zxp.dormrepair.domain.AiReviewTask;
import com.zxp.dormrepair.domain.AiReviewTaskStatus;
import com.zxp.dormrepair.domain.WorkOrder;
import com.zxp.dormrepair.service.AiReviewService;
import com.zxp.dormrepair.service.AiRiskReviewService;
import com.zxp.dormrepair.statemachine.OrderStatus;
import com.zxp.dormrepair.store.AiReviewTaskRepository;
import com.zxp.dormrepair.store.AiRiskReviewRepository;
import com.zxp.dormrepair.store.OrderRepository;
import java.util.HashMap;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;

class AiRiskReviewQueueTest {

    @Test
    void stalePendingReviewsDoNotHideNewActionableReview() {
        var jdbc = mock(JdbcTemplate.class);
        var reviews = new AiRiskReviewRepository(jdbc, "memory");
        var tasks = mock(AiReviewTaskRepository.class);
        var orders = mock(OrderRepository.class);
        var taskMap = new HashMap<String, AiReviewTask>();
        when(tasks.find(anyString())).thenAnswer(call -> Optional.ofNullable(taskMap.get(call.getArgument(0))));
        when(orders.get(anyString())).thenAnswer(call -> staleOrCurrent(call.getArgument(0)));

        String firstStaleId = null;
        for (int i = 0; i < 200; i++) {
            var task = task("stale-" + String.format("%03d", i), "旧故障");
            taskMap.put(task.id(), task);
            reviews.enqueue(task, "普通");
            if (firstStaleId == null) {
                firstStaleId = task.id();
            }
        }

        var current = task("zz-current", "浴室仍在漫水");
        taskMap.put(current.id(), current);
        reviews.enqueue(current, "普通");

        var service = new AiRiskReviewService(reviews, tasks, orders);
        var pending = service.pending();

        assertEquals(1, pending.size());
        assertEquals(current.id(), pending.get(0).id());
        assertFalse(reviews.findPending("ORDER-" + firstStaleId).isPresent());
        assertTrue(reviews.findPending("ORDER-" + current.id()).isPresent());
    }

    private static WorkOrder staleOrCurrent(String no) {
        WorkOrder order = new WorkOrder();
        order.setNo(no);
        order.setDescription(no.contains("stale") ? "旧故障" : "浴室仍在漫水");
        order.setStatus(no.contains("stale") ? OrderStatus.CLOSED : OrderStatus.REPAIRING);
        order.setVersion(1);
        order.setLevel("普通");
        order.setWorkerId("W0428");
        return order;
    }

    private static AiReviewTask task(String id, String description) {
        return new AiReviewTask(id, "ORDER-" + id, 1, AiReviewService.inputHash(description),
                "test-model", "test-provider", AiReviewTaskStatus.SUCCEEDED, 1,
                "2026-12-04 23:00", "2026-12-04 23:01", null, null,
                "给排水", "紧急", 0.99, "存在漫水风险", "llm", 100, false, null);
    }
}
