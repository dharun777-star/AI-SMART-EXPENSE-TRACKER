package com.spendsense.service;

import com.spendsense.dto.InsightsDtos.*;
import com.spendsense.entity.*;
import com.spendsense.repository.*;
import com.spendsense.security.CurrentUserHelper;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.*;

@Service
public class HealthScoreService {

    private static final Set<String> ESSENTIAL_CATEGORIES = Set.of(
            "food", "travel", "education", "healthcare", "bills"
    );

    private final TransactionRepository transactionRepository;
    private final BudgetRepository budgetRepository;
    private final SavingsGoalRepository savingsGoalRepository;
    private final CurrentUserHelper currentUserHelper;

    public HealthScoreService(
            TransactionRepository transactionRepository,
            BudgetRepository budgetRepository,
            SavingsGoalRepository savingsGoalRepository,
            CurrentUserHelper currentUserHelper) {
        this.transactionRepository = transactionRepository;
        this.budgetRepository = budgetRepository;
        this.savingsGoalRepository = savingsGoalRepository;
        this.currentUserHelper = currentUserHelper;
    }

    public FinancialHealthScoreResponse calculate() {
        User user = currentUserHelper.getAuthenticatedUser();
        LocalDate today = LocalDate.now();
        YearMonth ym = YearMonth.from(today);

        List<Transaction> monthTxs = transactionRepository
                .findByUserIdAndTransactionDateBetweenOrderByTransactionDateDescIdDesc(
                        user.getId(), ym.atDay(1), ym.atEndOfMonth());

        BigDecimal monthIncome = BigDecimal.ZERO;
        BigDecimal monthExpenses = BigDecimal.ZERO;
        BigDecimal essentialSpend = BigDecimal.ZERO;
        BigDecimal impulseSpend = BigDecimal.ZERO;
        List<Double> dailyTotals = new ArrayList<>();
        Map<LocalDate, BigDecimal> byDay = new HashMap<>();

        for (Transaction t : monthTxs) {
            if (t.getType() == TransactionType.INCOME) {
                monthIncome = monthIncome.add(t.getAmount());
            } else {
                monthExpenses = monthExpenses.add(t.getAmount());
                if (ESSENTIAL_CATEGORIES.contains(t.getCategoryName().toLowerCase())) {
                    essentialSpend = essentialSpend.add(t.getAmount());
                }
                if (t.getEmotionTag() == EmotionTag.IMPULSE) {
                    impulseSpend = impulseSpend.add(t.getAmount());
                }
                byDay.merge(t.getTransactionDate(), t.getAmount(), BigDecimal::add);
            }
        }
        byDay.values().forEach(v -> dailyTotals.add(v.doubleValue()));

        // 1. Budget Adherence (25 pts)
        BigDecimal budgetLimit = budgetRepository
                .findByUserIdAndCategoryNameIgnoreCaseAndBudgetMonthAndBudgetYear(user.getId(), "OVERALL", ym.getMonthValue(), ym.getYear())
                .map(Budget::getAmountLimit)
                .orElse(user.getMonthlyBudgetLimit() != null ? user.getMonthlyBudgetLimit() : BigDecimal.ZERO);

        int budgetScore;
        String budgetExpl;
        if (budgetLimit.compareTo(BigDecimal.ZERO) > 0) {
            double ratio = monthExpenses.divide(budgetLimit, 4, RoundingMode.HALF_UP).doubleValue();
            if (ratio <= 0.85) {
                budgetScore = 25;
                budgetExpl = "Well within your monthly budget limit.";
            } else if (ratio <= 1.0) {
                budgetScore = 20;
                budgetExpl = "Close to your monthly budget limit — stay mindful.";
            } else {
                budgetScore = Math.max(5, (int) Math.round(25 - (ratio - 1.0) * 35));
                budgetExpl = "Monthly spending has exceeded your configured budget.";
            }
        } else if (monthIncome.compareTo(BigDecimal.ZERO) > 0) {
            double ratio = monthExpenses.divide(monthIncome, 4, RoundingMode.HALF_UP).doubleValue();
            budgetScore = ratio <= 0.75 ? 22 : ratio <= 1.0 ? 15 : 8;
            budgetExpl = "Scored from expense-to-income ratio (set a budget for exact tracking).";
        } else {
            budgetScore = 15;
            budgetExpl = "Set a monthly budget limit to measure budget adherence accurately.";
        }

        // 2. Savings Progress (25 pts)
        List<SavingsGoal> goals = savingsGoalRepository.findByUserIdOrderByCreatedAtDesc(user.getId());
        int savingsScore;
        String savingsExpl;
        if (!goals.isEmpty()) {
            BigDecimal totalTarget = goals.stream().map(SavingsGoal::getTargetAmount).reduce(BigDecimal.ZERO, BigDecimal::add);
            BigDecimal totalCurrent = goals.stream().map(SavingsGoal::getCurrentAmount).reduce(BigDecimal.ZERO, BigDecimal::add);
            double progress = totalTarget.compareTo(BigDecimal.ZERO) > 0
                    ? totalCurrent.divide(totalTarget, 4, RoundingMode.HALF_UP).doubleValue() : 0.0;
            savingsScore = Math.min(25, Math.max(10, (int) Math.round(10 + progress * 15)));
            savingsExpl = String.format("Active savings goals are %.0f%% funded overall.", Math.min(100, progress * 100));
        } else if (monthIncome.compareTo(monthExpenses) > 0) {
            savingsScore = 18;
            savingsExpl = "Positive monthly net surplus, though no dedicated savings goal is set yet.";
        } else {
            savingsScore = 10;
            savingsExpl = "Create a savings goal to build consistent monthly savings momentum.";
        }

        // 3. Essential vs Discretionary (20 pts)
        int essentialScore;
        String essentialExpl;
        if (monthExpenses.compareTo(BigDecimal.ZERO) > 0) {
            double essentialRatio = essentialSpend.divide(monthExpenses, 4, RoundingMode.HALF_UP).doubleValue();
            if (essentialRatio >= 0.60) {
                essentialScore = 20;
                essentialExpl = String.format("%.0f%% of monthly spending went toward essentials.", essentialRatio * 100);
            } else if (essentialRatio >= 0.40) {
                essentialScore = 15;
                essentialExpl = String.format("%.0f%% essential vs %.0f%% discretionary spending.", essentialRatio * 100, (1 - essentialRatio) * 100);
            } else {
                essentialScore = 9;
                essentialExpl = String.format("Discretionary spending is %.0f%% of this month's total.", (1 - essentialRatio) * 100);
            }
        } else {
            essentialScore = 14;
            essentialExpl = "No monthly expenses logged yet.";
        }

        // 4. Spending Consistency (15 pts)
        int consistencyScore;
        String consistencyExpl;
        if (dailyTotals.size() >= 3) {
            double mean = dailyTotals.stream().mapToDouble(Double::doubleValue).average().orElse(0);
            double variance = dailyTotals.stream().mapToDouble(v -> Math.pow(v - mean, 2)).average().orElse(0);
            double cv = mean > 0 ? Math.sqrt(variance) / mean : 0;
            if (cv <= 0.75) {
                consistencyScore = 15;
                consistencyExpl = "Daily spending amounts have remained steady.";
            } else if (cv <= 1.35) {
                consistencyScore = 11;
                consistencyExpl = "Moderate day-to-day variation in spending.";
            } else {
                consistencyScore = 7;
                consistencyExpl = "Noticeable spending spikes compared to your usual daily average.";
            }
        } else {
            consistencyScore = 12;
            consistencyExpl = "More daily entries will sharpen spending consistency analysis.";
        }

        // 5. Unusual / Impulse Pattern Control (15 pts)
        int patternScore;
        String patternExpl;
        if (monthExpenses.compareTo(BigDecimal.ZERO) > 0) {
            double impulseRatio = impulseSpend.divide(monthExpenses, 4, RoundingMode.HALF_UP).doubleValue();
            if (impulseRatio <= 0.10) {
                patternScore = 15;
                patternExpl = "Low impulse spending share this month.";
            } else if (impulseRatio <= 0.25) {
                patternScore = 10;
                patternExpl = String.format("Impulse purchases make up %.0f%% of monthly spending.", impulseRatio * 100);
            } else {
                patternScore = 5;
                patternExpl = String.format("Impulse purchases account for %.0f%% of monthly spending.", impulseRatio * 100);
            }
        } else {
            patternScore = 12;
            patternExpl = "No unusual or impulse patterns detected.";
        }

        int totalScore = Math.min(100, Math.max(0,
                budgetScore + savingsScore + essentialScore + consistencyScore + patternScore));

        String grade = totalScore >= 85 ? "Excellent"
                : totalScore >= 70 ? "Good"
                : totalScore >= 50 ? "Fair"
                : "Needs Focus";

        List<HealthScoreFactor> factors = List.of(
                new HealthScoreFactor("Budget Adherence", budgetScore, 25, budgetExpl),
                new HealthScoreFactor("Savings Progress", savingsScore, 25, savingsExpl),
                new HealthScoreFactor("Essential vs Discretionary", essentialScore, 20, essentialExpl),
                new HealthScoreFactor("Spending Consistency", consistencyScore, 15, consistencyExpl),
                new HealthScoreFactor("Mindful & Unusual Patterns", patternScore, 15, patternExpl)
        );

        return new FinancialHealthScoreResponse(
                totalScore,
                grade,
                "Educational SpendSense habit score (0–100) calculated from your logged data — NOT an official credit score.",
                factors
        );
    }
}
