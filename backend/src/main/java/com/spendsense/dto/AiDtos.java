package com.spendsense.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;
import java.util.List;

public class AiDtos {

    public record ChatRequest(
            @NotBlank(message = "Please enter a question")
            @Size(max = 1000, message = "Message is too long")
            String message
    ) {}

    public record ChatResponse(
            String reply,
            String source,
            boolean groundedInUserData
    ) {}

    public record PredictionPoint(
            String label,
            BigDecimal actual,
            BigDecimal predicted
    ) {}

    public record FuturePredictionResponse(
            BigDecimal currentMonthExpenses,
            BigDecimal predictedMonthEndExpenses,
            BigDecimal monthlyIncome,
            BigDecimal expectedRemainingBalance,
            String highestSpendingCategory,
            String spendingTrend,
            String overspendingAlert,
            String summary,
            String disclaimer,
            List<PredictionPoint> comparisonSeries
    ) {}
}
