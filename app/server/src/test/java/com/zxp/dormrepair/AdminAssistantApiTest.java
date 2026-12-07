package com.zxp.dormrepair;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.when;

import com.zxp.dormrepair.service.AiClient;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import tools.jackson.databind.ObjectMapper;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
class AdminAssistantApiTest {

    @LocalServerPort int port;
    @MockitoBean AiClient ai;

    @Test
    void adminGetsReadOnlySnapshotAndOtherRolesAreRejected() throws Exception {
        when(ai.assistant(anyString(), any())).thenReturn(null);
        var denied = post("当前总体情况如何？", "student", "S001");
        assertEquals(403, denied.statusCode());

        var result = post("当前总体情况如何？", "admin", "A001");
        assertEquals(200, result.statusCode(), result.body());
        var data = new ObjectMapper().readTree(result.body()).path("data");
        assertTrue(data.path("answer").asText().contains("当前有"));
        assertEquals("local-fallback", data.path("source").asText());
        assertTrue(data.path("snapshot").has("active"));
        assertTrue(data.path("boundary").asText().contains("助手只读"));
        assertFalse(data.path("boundary").asText().contains("可以批准"));
    }

    @Test
    void remoteAssistantCanEnhanceAnswerWithoutChangingTheContract() throws Exception {
        when(ai.assistant(anyString(), any())).thenReturn(new AiClient.AssistantReply(
                "当前有 4 张在办工单，建议先查看例外工单。", "attention", "llm", "test-model", 42,
                List.of("AI 复核情况如何？")));
        var result = post("哪些工单需要关注？", "admin", "A001");
        assertEquals(200, result.statusCode(), result.body());
        var data = new ObjectMapper().readTree(result.body()).path("data");
        assertEquals("llm", data.path("source").asText());
        assertEquals("test-model", data.path("model").asText());
        assertEquals("AI 复核情况如何？", data.path("suggestions").get(0).asText());
    }

    @Test
    void blankQuestionIsRejected() throws Exception {
        var result = post("   ", "admin", "A001");
        assertEquals(400, result.statusCode());
    }

    private HttpResponse<String> post(String message, String role, String id) throws Exception {
        String body = new ObjectMapper().writeValueAsString(Map.of("message", message));
        var request = HttpRequest.newBuilder(URI.create("http://127.0.0.1:" + port + "/api/v1/admin/assistant/chat"))
                .header("Content-Type", "application/json")
                .header("X-Actor-Type", role).header("X-Actor-Id", id).header("X-Actor-Name", id)
                .POST(HttpRequest.BodyPublishers.ofString(body, StandardCharsets.UTF_8));
        return HttpClient.newHttpClient().send(request.build(), HttpResponse.BodyHandlers.ofString());
    }
}
