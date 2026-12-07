package com.zxp.dormrepair;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.sun.net.httpserver.HttpServer;
import com.zxp.dormrepair.service.AiClient;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.Test;

class AiClientPrivacyTest {

    @Test
    void classifySendsOnlySanitizedDescription() throws Exception {
        var received = new AtomicReference<String>();
        HttpServer server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/classify", exchange -> {
            received.set(new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8));
            byte[] body = """
                    {"category":"给排水","level":"紧急","confidence":0.98,"basis":"存在积水风险",
                     "fallback":false,"source":"llm","model":"test","attempts":1,"latencyMs":1}
                    """.getBytes(StandardCharsets.UTF_8);
            exchange.getResponseHeaders().set("Content-Type", "application/json");
            exchange.sendResponseHeaders(200, body.length);
            exchange.getResponseBody().write(body);
            exchange.close();
        });
        server.start();
        try {
            var client = new AiClient("http://127.0.0.1:" + server.getAddress().getPort(),
                    "test", "test", 1000, 1000);
            client.classify("张三，学号 S20230001，电话 13800138000，B7-402 水管一直在漏水");
            String requestBody = received.get();
            assertFalse(requestBody.contains("张三"));
            assertFalse(requestBody.contains("S20230001"));
            assertFalse(requestBody.contains("13800138000"));
            assertFalse(requestBody.contains("B7-402"));
            assertTrue(requestBody.contains("水管一直在漏水"));
        } finally {
            server.stop(0);
        }
    }
}
