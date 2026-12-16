package com.spendsense.dto;

import jakarta.validation.constraints.*;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

public class SavingsBudgetDtos {

    public record SavingsGoalRequest(
            @NotBlank(message = "Goal title is required")
            @Size(max = 120)
            String title,

            @NotNull(message = "Target amount is required")
            @DecimalMin(value = "1.00", message = "Target amount must be at least ₹1")
            BigDecimal targetAmount,

            @DecimalMin(value = "0.00", message = "Current savings cannot be negative")
            BigDecimal currentAmount,

            @NotNull(message = "Target date is required")
            LocalDate targetDate,

            @Size(max = 255)
            String dailyChallengeNote
    ) {}

    public record ContributeRequest(
            @NotNull(message = "Contribution amount is required")
            @DecimalMin(value = "1.00", message = "Contribution must be at least ₹1")
            BigDecimal amount
    ) {}

    public record SavingsGoalResponse(
            Long id,
            String title,
            BigDecimal targetAmount,
            BigDecimal currentAmount,
            BigDecimal remainingAmount,
            double percentageCompleted,
            LocalDate targetDate,
            BigDecimal dailyRequiredAmount,
            String dailyChallengeNote,
            String status
    ) {}

    public record SavingsSuggestionsResponse(
            List<String> dailyChallenges,
            List<String> personalizedSuggestions
    ) {}

    public record BudgetRequest(
            @NotBlank(message = "Category or OVERALL is required")
            String categoryName,

            Integer month,
            Integer year,

            @NotNull(message = "Budget limit is required")
            @DecimalMin(value = "1.00", message = "Budget limit must be at least ₹1")
            BigDecimal amountLimit
    ) {}

    public record BudgetResponse(
            Long id,
            String categoryName,
            int month,
            int year,
            BigDecimal amountLimit,
            BigDecimal spentAmount,
            BigDecimal remainingAmount,
            double percentageUsed,
            boolean exceeded
    ) {}
}
