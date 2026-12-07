package com.zxp.dormrepair.controller;

import com.zxp.dormrepair.common.ActorResolver;
import com.zxp.dormrepair.common.ApiResponses;
import com.zxp.dormrepair.service.AiRiskReviewService;
import com.zxp.dormrepair.statemachine.ActorType;
import jakarta.servlet.http.HttpServletRequest;
import java.util.Map;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1/admin/ai-risk-reviews")
public class AiRiskReviewController {
    private final AiRiskReviewService reviews;

    public AiRiskReviewController(AiRiskReviewService reviews) {
        this.reviews = reviews;
    }

    @GetMapping
    public Map<String, Object> pending(HttpServletRequest request) {
        ActorResolver.require(ActorResolver.resolve(request), ActorType.ADMIN);
        return ApiResponses.ok(Map.of("items", reviews.pending()));
    }

    public record Decision(String decision, String reason, Integer orderVersion) {
    }

    @PostMapping("/{id}/decision")
    public Map<String, Object> decide(@PathVariable String id, @RequestBody Decision body, HttpServletRequest request) {
        var actor = ActorResolver.require(ActorResolver.resolve(request), ActorType.ADMIN);
        return ApiResponses.ok(reviews.decide(id, body.decision(), body.reason(), body.orderVersion(), actor));
    }
}
