package com.zxp.dormrepair;

import static org.junit.jupiter.api.Assertions.*;

import com.zxp.dormrepair.domain.WorkOrder;
import com.zxp.dormrepair.statemachine.OrderStatus;
import com.zxp.dormrepair.store.OrderRepository;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
class OrderSummaryApiTest {
    private final HttpClient client = HttpClient.newHttpClient();
    private final ObjectMapper json = new ObjectMapper();

    @LocalServerPort int port;
    @Autowired OrderRepository orders;

    @Test
    void summaryKeepsScopeAndPaginationButOmitsDetails() throws Exception {
        save("SUMMARY-A", "S001", "W0428", "2099-01-01 14:00");
        save("SUMMARY-B", "S001", "W0429", "2099-01-01 14:00");
        save("SUMMARY-C", "S002", "W0429", "2099-01-01 14:00");
        var page = get("/my/orders?view=summary&pageSize=1", "student", "S001");
        assertEquals("SUMMARY-B", page.path("items").get(0).path("no").asText());
        assertTrue(page.path("hasMore").asBoolean());
        var row = page.path("items").get(0);
        assertFalse(row.has("events"));
        assertFalse(row.has("photosBefore"));
        assertEquals("ASSIGNED", row.path("status").asText());
        assertEquals("CANCEL", row.path("availableActions").get(0).asText());

        var worker = get("/my/orders?view=summary", "worker", "W0428");
        assertTrue(worker.path("items").valueStream().noneMatch(item ->
                item.path("no").asText().equals("SUMMARY-B")));
        var admin = get("/orders?view=summary&pageSize=1", "admin", "A001");
        assertEquals("SUMMARY-C", admin.path("items").get(0).path("no").asText());
        var legacy = get("/orders?pageSize=1", "admin", "A001");
        assertTrue(legacy.path("items").get(0).has("events"));
        assertTrue(get("/orders/SUMMARY-A", "student", "S001").has("photosBefore"));
    }

    private void save(String no, String student, String worker, String createdAt) {
        WorkOrder order = new WorkOrder();
        order.setNo(no);
        order.setStudentId(student);
        order.setWorkerId(worker);
        order.setStatus(OrderStatus.ASSIGNED);
        order.setCreatedAt(createdAt);
        orders.save(order);
    }

    private JsonNode get(String path, String role, String account) throws Exception {
        var request = HttpRequest.newBuilder(URI.create("http://127.0.0.1:" + port + "/api/v1" + path))
                .header("X-Actor-Type", role)
                .header("X-Actor-Id", account).header("X-Actor-Name", account)
                .GET().build();
        var response = client.send(request, HttpResponse.BodyHandlers.ofString());
        assertEquals(200, response.statusCode(), response.body());
        return json.readTree(response.body()).path("data");
    }
}
