package com.spendsense.controller;

import com.spendsense.dto.InsightsDtos.*;
import com.spendsense.service.EmotionalSpendingService;
import com.spendsense.service.HealthScoreService;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/insights")
public class InsightsController {

    private final EmotionalSpendingService emotionalSpendingService;
    private final HealthScoreService healthScoreService;

    public InsightsController(
            EmotionalSpendingService emotionalSpendingService,
            HealthScoreService healthScoreService) {
        this.emotionalSpendingService = emotionalSpendingService;
        this.healthScoreService = healthScoreService;
    }

    @GetMapping("/emotional")
    public ResponseEntity<EmotionalInsightsResponse> emotionalInsights() {
        return ResponseEntity.ok(emotionalSpendingService.analyze());
    }

    @GetMapping("/health-score")
    public ResponseEntity<FinancialHealthScoreResponse> healthScore() {
        return ResponseEntity.ok(healthScoreService.calculate());
    }
}
