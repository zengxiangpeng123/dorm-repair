package com.zxp.dormrepair;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.zxp.dormrepair.domain.AiReviewTaskStatus;
import com.zxp.dormrepair.store.InMemoryAiReviewTaskRepository;
import org.junit.jupiter.api.Test;

class AiReviewRecoveryTest {
    @Test
    void claimExpiresAndPreventsSupersededWorkerFromWriting() {
        var tasks = new InMemoryAiReviewTaskRepository();
        var task = tasks.create("RECOVERY-1", 1, "hash", "test-model", "test-provider");
        long now = System.currentTimeMillis();
        var first = tasks.claim(task.id(), now, now + 1000).orElseThrow();
        assertTrue(tasks.claim(task.id(), now + 999, now + 2000).isEmpty());
        assertFalse(tasks.recoverable(now + 999, 10).contains(task.id()));
        assertTrue(tasks.recoverable(now + 1000, 10).contains(task.id()));
        var next = tasks.claim(task.id(), now + 1000, now + 2000).orElseThrow();
        assertNotEquals(first.token(), next.token());
        assertEquals(2, next.task().attempts());
        assertFalse(tasks.finishClaim(task.id(), first.token(), AiReviewTaskStatus.FAILED,
                "TIMEOUT", null, null, null, null, null, null, 0));
        assertTrue(tasks.finishClaim(task.id(), next.token(), AiReviewTaskStatus.SUCCEEDED,
                null, null, "给排水", "紧急", 0.9, "积水风险", "llm", 10));
        assertEquals(AiReviewTaskStatus.SUCCEEDED, tasks.find(task.id()).orElseThrow().status());
        assertFalse(tasks.recoverable(now + 5000, 10).contains(task.id()));
    }

    @Test
    void transientFailureDoesNotBecomeClaimableBeforeBackoff() {
        var tasks = new InMemoryAiReviewTaskRepository();
        var task = tasks.create("RECOVERY-2", 1, "hash", "test-model", "test-provider");
        var first = tasks.claim(task.id(), 1000, 2000).orElseThrow();
        assertTrue(tasks.retryClaim(task.id(), first.token(), 3000, "AI_TIMEOUT", "timeout"));
        assertFalse(tasks.retryClaim(task.id(), first.token(), 4000, "AI_TIMEOUT", "timeout"));
        assertTrue(tasks.claim(task.id(), 2999, 5000).isEmpty());
        assertTrue(tasks.recoverable(3000, 10).contains(task.id()));
        assertEquals(2, tasks.claim(task.id(), 3000, 5000).orElseThrow().task().attempts());
    }
}
