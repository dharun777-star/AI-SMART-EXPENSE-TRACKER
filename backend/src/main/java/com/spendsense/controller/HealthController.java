package com.spendsense.controller;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.time.Instant;
import java.util.Map;

@RestController
@RequestMapping("/api/health")
public class HealthController {

    @Value("${app.gemini.api-key:}")
    private String geminiApiKey;

    @GetMapping
    public ResponseEntity<Map<String, Object>> health() {
        boolean aiConfigured = geminiApiKey != null && !geminiApiKey.isBlank();
        return ResponseEntity.ok(Map.of(
                "status", "UP",
                "application", "SpendSense AI",
                "geminiConfigured", aiConfigured,
                "timestamp", Instant.now().toString()
        ));
    }
}
