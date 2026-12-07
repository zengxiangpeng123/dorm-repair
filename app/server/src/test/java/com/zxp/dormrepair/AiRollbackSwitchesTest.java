package com.zxp.dormrepair;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;

import com.zxp.dormrepair.domain.AiReviewTask;
import com.zxp.dormrepair.service.AiClient;
import com.zxp.dormrepair.service.AiReviewService;
import com.zxp.dormrepair.service.AiRiskReviewService;
import com.zxp.dormrepair.store.AiReviewTaskRepository;
import com.zxp.dormrepair.store.AiRiskReviewRepository;
import com.zxp.dormrepair.store.OrderRepository;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.transaction.PlatformTransactionManager;

class AiRollbackSwitchesTest {

    @Test
    void disablingReviewPreventsTaskCreation() {
        var ai = mock(AiClient.class);
        var orders = mock(OrderRepository.class);
        var tasks = mock(AiReviewTaskRepository.class);
        var risks = mock(AiRiskReviewService.class);
        var transaction = mock(PlatformTransactionManager.class);
        var service = new AiReviewService(ai, orders, tasks, risks, transaction);
        ReflectionTestUtils.setField(service, "reviewEnabled", false);

        service.review("BX-ROLLBACK-1", 1, "水管漏水");

        verifyNoInteractions(tasks, ai);
    }

    @Test
    void disablingRiskWritesPreventsQueueInsert() {
        var reviews = mock(AiRiskReviewRepository.class);
        var tasks = mock(AiReviewTaskRepository.class);
        var orders = mock(OrderRepository.class);
        var service = new AiRiskReviewService(reviews, tasks, orders);
        ReflectionTestUtils.setField(service, "writesEnabled", false);
        var task = mock(AiReviewTask.class);

        service.enqueue(task, "普通");

        verify(reviews, never()).enqueue(any(), anyString());
    }
}
