package com.zxp.dormrepair.controller;

import com.zxp.dormrepair.common.ActorResolver;
import com.zxp.dormrepair.common.ApiResponses;
import com.zxp.dormrepair.service.AdminAssistantService;
import com.zxp.dormrepair.statemachine.ActorType;
import jakarta.servlet.http.HttpServletRequest;
import java.util.Map;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** 管理端只读 AI 助手。不允许通过该入口执行任何业务写操作。 */
@RestController
@RequestMapping("/api/v1/admin/assistant")
public class AdminAssistantController {

    private final AdminAssistantService assistant;

    public AdminAssistantController(AdminAssistantService assistant) {
        this.assistant = assistant;
    }

    public record ChatRequest(String message) {
    }

    @PostMapping("/chat")
    public Map<String, Object> chat(@RequestBody ChatRequest body, HttpServletRequest request) {
        ActorResolver.require(ActorResolver.resolve(request), ActorType.ADMIN);
        return ApiResponses.ok(assistant.chat(body == null ? null : body.message()));
    }
}
