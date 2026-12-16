package com.spendsense.controller;

import com.spendsense.dto.AiDtos.*;
import com.spendsense.service.AiInsightsService;
import jakarta.validation.Valid;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/ai")
public class AiController {

    private final AiInsightsService aiInsightsService;

    public AiController(AiInsightsService aiInsightsService) {
        this.aiInsightsService = aiInsightsService;
    }

    @GetMapping("/predict")
    public ResponseEntity<FuturePredictionResponse> predict() {
        return ResponseEntity.ok(aiInsightsService.predictCurrentMonth());
    }

    @PostMapping("/chat")
    public ResponseEntity<ChatResponse> chat(@Valid @RequestBody ChatRequest request) {
        return ResponseEntity.ok(aiInsightsService.chat(request));
    }
}
