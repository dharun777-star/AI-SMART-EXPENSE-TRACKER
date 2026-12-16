package com.spendsense.controller;

import com.spendsense.dto.InsightsDtos.*;
import com.spendsense.service.SubscriptionService;
import jakarta.validation.Valid;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/subscriptions")
public class SubscriptionController {

    private final SubscriptionService subscriptionService;

    public SubscriptionController(SubscriptionService subscriptionService) {
        this.subscriptionService = subscriptionService;
    }

    @GetMapping
    public ResponseEntity<SubscriptionListResponse> listAndDetect() {
        return ResponseEntity.ok(subscriptionService.detectAndList());
    }

    @PutMapping("/{id}/status")
    public ResponseEntity<SubscriptionResponse> updateStatus(
            @PathVariable Long id,
            @Valid @RequestBody SubscriptionStatusRequest request) {
        return ResponseEntity.ok(subscriptionService.updateStatus(id, request));
    }
}
