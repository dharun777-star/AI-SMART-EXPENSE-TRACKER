package com.spendsense.dto;

import com.spendsense.dto.TransactionDtos.TransactionResponse;
import java.math.BigDecimal;
import java.util.List;

public class DashboardDtos {

    public record CategoryBreakdownItem(
            String category,
            BigDecimal amount,
            double percentage
    ) {}

    public record TrendPoint(
            String label,
            BigDecimal income,
            BigDecimal expense
    ) {}

    public record BudgetSummary(
            BigDecimal limit,
            BigDecimal spent,
            BigDecimal remaining,
            double percentageUsed,
            boolean exceeded
    ) {}

    public record DashboardOverviewResponse(
            int month,
            int year,
            BigDecimal monthlyIncome,
            BigDecimal monthlyExpenses,
            BigDecimal remainingBalance,
            BigDecimal totalSavings,
            BudgetSummary budgetProgress,
            List<CategoryBreakdownItem> categoryBreakdown,
            List<TrendPoint> weeklyTrend,
            List<TrendPoint> monthlyTrend,
            List<TransactionResponse> recentTransactions
    ) {}
}
