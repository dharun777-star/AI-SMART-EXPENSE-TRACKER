package com.spendsense.dto;

import jakarta.validation.constraints.NotBlank;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

public class InsightsDtos {

    public record SubscriptionResponse(
            Long id,
            String name,
            BigDecimal amount,
            String billingFrequency,
            BigDecimal estimatedMonthlyCost,
            LocalDate lastDetectedDate,
            LocalDate nextExpectedDate,
            String status
    ) {}

    public record SubscriptionListResponse(
            BigDecimal totalEstimatedMonthlyCost,
            List<SubscriptionResponse> subscriptions
    ) {}

    public record SubscriptionStatusRequest(
            @NotBlank(message = "Status is required (CONFIRMED or DISMISSED)")
            String status
    ) {}

    public record EmotionBreakdownItem(
            String emotion,
            BigDecimal total,
            long count,
            double percentage
    ) {}

    public record EmotionalInsightsResponse(
            String dominantEmotion,
            long impulseCount,
            BigDecimal impulseTotal,
            BigDecimal unnecessaryTotal,
            String topImpulseCategory,
            String supportiveMessage,
            List<EmotionBreakdownItem> breakdown
    ) {}

    public record HealthScoreFactor(
            String name,
            int score,
            int maxScore,
            String explanation
    ) {}

    public record FinancialHealthScoreResponse(
            int score,
            String grade,
            String disclaimer,
            List<HealthScoreFactor> factors
    ) {}
}
