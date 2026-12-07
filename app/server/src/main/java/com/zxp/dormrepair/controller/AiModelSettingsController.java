package com.zxp.dormrepair.controller;

import com.zxp.dormrepair.common.ActorResolver;
import com.zxp.dormrepair.common.ApiResponses;
import com.zxp.dormrepair.service.AiClient;
import com.zxp.dormrepair.statemachine.ActorType;
import jakarta.servlet.http.HttpServletRequest;
import java.util.Map;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** 管理端模型设置。只允许管理员读取、测试和更新 AI 运行配置。 */
@RestController
@RequestMapping("/api/v1/admin/ai")
public class AiModelSettingsController {

    private final AiClient ai;

    public AiModelSettingsController(AiClient ai) {
        this.ai = ai;
    }

    @GetMapping("/config")
    public Map<String, Object> config(HttpServletRequest request) {
        requireAdmin(request);
        return ApiResponses.ok(ai.modelConfig());
    }

    @PutMapping("/config")
    public Map<String, Object> save(@RequestBody Map<String, Object> body, HttpServletRequest request) {
        requireAdmin(request);
        return ApiResponses.ok(ai.saveModelConfig(body));
    }

    @PostMapping("/config/test")
    public Map<String, Object> test(@RequestBody Map<String, Object> body, HttpServletRequest request) {
        requireAdmin(request);
        return ApiResponses.ok(ai.testModelConfig(body));
    }

    private void requireAdmin(HttpServletRequest request) {
        ActorResolver.require(ActorResolver.resolve(request), ActorType.ADMIN);
    }
}
