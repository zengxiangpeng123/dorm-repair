package com.zxp.dormrepair;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.when;

import com.zxp.dormrepair.domain.WorkOrder;
import com.zxp.dormrepair.service.AiClient;
import com.zxp.dormrepair.service.AiReviewService;
import com.zxp.dormrepair.statemachine.OrderStatus;
import com.zxp.dormrepair.store.AiReviewTaskRepository;
import com.zxp.dormrepair.store.OrderRepository;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.HexFormat;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import tools.jackson.databind.ObjectMapper;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
class AiRiskReviewApiTest {
    @LocalServerPort int port;
    @Autowired OrderRepository orders;
    @Autowired AiReviewTaskRepository tasks;
    @Autowired AiReviewService aiReviews;
    @MockitoBean AiClient ai;

    @Test
    void escalatedRiskAfterAssignmentNeedsAdminDecision() throws Exception {
        String desc = "浴室水一直往外漫";
        String hash = HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256")
                .digest(desc.getBytes(StandardCharsets.UTF_8)));
        WorkOrder order = new WorkOrder();
        order.setNo("RISK-API-1");
        order.setVersion(4);
        order.setStatus(OrderStatus.REPAIRING);
        order.setDescription(desc);
        order.setStudentId("S001");
        order.setWorkerId("W0428");
        order.setLevel("普通");
        order.setCategory("给排水");
        orders.save(order);
        var task = tasks.create(order.getNo(), 2, hash, "test-model", "test-provider");
        when(ai.classify(desc)).thenReturn(new AiClient.Verdict("给排水", "紧急", 0.98, "可能漫水",
                false, "llm", "test-model", 1, null, null, 25));

        aiReviews.runTask(task, desc);
        assertEquals(4, orders.require(order.getNo()).getVersion());
        assertEquals(403, request("/admin/ai-risk-reviews", "student", "S001", null).statusCode());
        var pending = request("/admin/ai-risk-reviews", "admin", "A001", null);
        assertEquals(200, pending.statusCode(), pending.body());
        var item = new ObjectMapper().readTree(pending.body()).path("data").path("items").get(0);
        assertEquals(task.id(), item.path("id").asText());
        var worker = request("/orders/RISK-API-1", "worker", "W0428", null);
        assertTrue(new ObjectMapper().readTree(worker.body()).path("data").path("riskReviewPending").asBoolean());
        String decision = "{\"decision\":\"APPROVE\",\"reason\":\"确认存在漫水风险\",\"orderVersion\":4}";
        var result = request("/admin/ai-risk-reviews/" + task.id() + "/decision", "admin", "A001", decision);
        assertEquals(200, result.statusCode(), result.body());
        assertEquals("紧急", orders.require(order.getNo()).getLevel());
        assertEquals(OrderStatus.REPAIRING, orders.require(order.getNo()).getStatus());
        assertEquals(409, request("/admin/ai-risk-reviews/" + task.id() + "/decision",
                "admin", "A001", decision).statusCode());
        assertEquals(5, orders.require(order.getNo()).getVersion());
        var refreshedWorker = request("/orders/RISK-API-1", "worker", "W0428", null);
        assertEquals(false, new ObjectMapper().readTree(refreshedWorker.body())
                .path("data").path("riskReviewPending").asBoolean());
    }

    private HttpResponse<String> request(String path, String role, String id, String body) throws Exception {
        var request = HttpRequest.newBuilder(URI.create("http://127.0.0.1:" + port + "/api/v1" + path))
                .header("X-Actor-Type", role).header("X-Actor-Id", id).header("X-Actor-Name", id);
        if (body != null) {
            request.header("Content-Type", "application/json")
                    .POST(HttpRequest.BodyPublishers.ofString(body, StandardCharsets.UTF_8));
        }
        return HttpClient.newHttpClient().send(request.build(), HttpResponse.BodyHandlers.ofString());
    }
}
