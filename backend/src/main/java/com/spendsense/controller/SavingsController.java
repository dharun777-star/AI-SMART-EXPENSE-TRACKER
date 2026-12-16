package com.spendsense.controller;

import com.spendsense.dto.SavingsBudgetDtos.*;
import com.spendsense.service.SavingsBudgetService;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/savings")
public class SavingsController {

    private final SavingsBudgetService savingsBudgetService;

    public SavingsController(SavingsBudgetService savingsBudgetService) {
        this.savingsBudgetService = savingsBudgetService;
    }

    @GetMapping
    public ResponseEntity<List<SavingsGoalResponse>> listGoals() {
        return ResponseEntity.ok(savingsBudgetService.listGoals());
    }

    @PostMapping
    public ResponseEntity<SavingsGoalResponse> createGoal(@Valid @RequestBody SavingsGoalRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED).body(savingsBudgetService.createGoal(request));
    }

    @PostMapping("/{id}/contribute")
    public ResponseEntity<SavingsGoalResponse> contribute(
            @PathVariable Long id,
            @Valid @RequestBody ContributeRequest request) {
        return ResponseEntity.ok(savingsBudgetService.contribute(id, request));
    }

    @DeleteMapping("/{id}")
    public ResponseEntity<Map<String, String>> deleteGoal(@PathVariable Long id) {
        savingsBudgetService.deleteGoal(id);
        return ResponseEntity.ok(Map.of("message", "Savings goal deleted."));
    }

    @GetMapping("/suggestions")
    public ResponseEntity<SavingsSuggestionsResponse> suggestions() {
        return ResponseEntity.ok(savingsBudgetService.getSuggestions());
    }
}
