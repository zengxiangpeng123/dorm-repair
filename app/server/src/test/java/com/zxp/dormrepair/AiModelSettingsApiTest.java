package com.zxp.dormrepair;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;

import com.zxp.dormrepair.service.AiClient;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import tools.jackson.databind.ObjectMapper;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
class AiModelSettingsApiTest {

    @LocalServerPort int port;
    @MockitoBean AiClient ai;

    @Test
    void onlyAdminCanReadAndUpdateModelSettings() throws Exception {
        when(ai.modelConfig()).thenReturn(Map.of(
                "mode", "llm", "model", "agnes-3.0-flash", "baseUrl", "https://api.agnes-ai.cn/v1",
                "apiKeyConfigured", true, "apiKeyHint", "••••1234", "llmEnabled", true));
        when(ai.saveModelConfig(any())).thenReturn(Map.of(
                "mode", "llm", "model", "agnes-3.0-flash", "apiKeyConfigured", true, "llmEnabled", true));

        var denied = request("GET", "/admin/ai/config", "student", "S001", null);
        assertEquals(403, denied.statusCode());

        var config = request("GET", "/admin/ai/config", "admin", "A001", null);
        assertEquals(200, config.statusCode(), config.body());
        assertTrue(config.body().contains("agnes-3.0-flash"));
        assertFalse(config.body().contains("sk-"));
        assertTrue(config.body().contains("••••1234"));

        String body = "{\"mode\":\"llm\",\"model\":\"agnes-3.0-flash\",\"apiKey\":\"\"}";
        var saved = request("PUT", "/admin/ai/config", "admin", "A001", body);
        assertEquals(200, saved.statusCode(), saved.body());
        assertEquals("agnes-3.0-flash", new ObjectMapper().readTree(saved.body())
                .path("data").path("model").asText());
    }

    @Test
    void adminCanTestTheDraftConfiguration() throws Exception {
        when(ai.testModelConfig(any())).thenReturn(Map.of(
                "ok", true, "latencyMs", 88, "model", "agnes-3.0-flash", "message", "模型连接成功"));
        var result = request("POST", "/admin/ai/config/test", "admin", "A001",
                "{\"mode\":\"llm\",\"model\":\"agnes-3.0-flash\"}");
        assertEquals(200, result.statusCode(), result.body());
        assertTrue(new ObjectMapper().readTree(result.body()).path("data").path("ok").asBoolean());
    }

    private HttpResponse<String> request(String method, String path, String role, String id,
                                         String body) throws Exception {
        var builder = HttpRequest.newBuilder(URI.create("http://127.0.0.1:" + port + "/api/v1" + path))
                .header("X-Actor-Type", role).header("X-Actor-Id", id).header("X-Actor-Name", id);
        if (body != null) builder.header("Content-Type", "application/json");
        switch (method) {
            case "GET" -> builder.GET();
            case "PUT" -> builder.PUT(HttpRequest.BodyPublishers.ofString(body == null ? "" : body, StandardCharsets.UTF_8));
            case "POST" -> builder.POST(HttpRequest.BodyPublishers.ofString(body == null ? "" : body, StandardCharsets.UTF_8));
            default -> throw new IllegalArgumentException(method);
        }
        return HttpClient.newHttpClient().send(builder.build(), HttpResponse.BodyHandlers.ofString());
    }
}
