package com.spendsense.controller;

import com.spendsense.dto.SavingsBudgetDtos.*;
import com.spendsense.service.SavingsBudgetService;
import jakarta.validation.Valid;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/budgets")
public class BudgetController {

    private final SavingsBudgetService savingsBudgetService;

    public BudgetController(SavingsBudgetService savingsBudgetService) {
        this.savingsBudgetService = savingsBudgetService;
    }

    @GetMapping
    public ResponseEntity<List<BudgetResponse>> list(
            @RequestParam(required = false) Integer month,
            @RequestParam(required = false) Integer year) {
        return ResponseEntity.ok(savingsBudgetService.listBudgets(month, year));
    }

    @PostMapping
    public ResponseEntity<BudgetResponse> upsert(@Valid @RequestBody BudgetRequest request) {
        return ResponseEntity.ok(savingsBudgetService.upsertBudget(request));
    }

    @DeleteMapping("/{id}")
    public ResponseEntity<Map<String, String>> delete(@PathVariable Long id) {
        savingsBudgetService.deleteBudget(id);
        return ResponseEntity.ok(Map.of("message", "Budget deleted."));
    }
}
