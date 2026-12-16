package com.spendsense.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.spendsense.dto.AiDtos.*;
import com.spendsense.entity.*;
import com.spendsense.repository.*;
import com.spendsense.security.CurrentUserHelper;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.text.NumberFormat;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.*;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

@Service
public class AiInsightsService {

    private final TransactionRepository transactionRepository;
    private final BudgetRepository budgetRepository;
    private final SavingsGoalRepository savingsGoalRepository;
    private final CurrentUserHelper currentUserHelper;
    private final GeminiClient geminiClient;
    private final ObjectMapper objectMapper;

    public AiInsightsService(
            TransactionRepository transactionRepository,
            BudgetRepository budgetRepository,
            SavingsGoalRepository savingsGoalRepository,
            CurrentUserHelper currentUserHelper,
            GeminiClient geminiClient,
            ObjectMapper objectMapper) {
        this.transactionRepository = transactionRepository;
        this.budgetRepository = budgetRepository;
        this.savingsGoalRepository = savingsGoalRepository;
        this.currentUserHelper = currentUserHelper;
        this.geminiClient = geminiClient;
        this.objectMapper = objectMapper;
    }

    public FuturePredictionResponse predictCurrentMonth() {
        User user = currentUserHelper.getAuthenticatedUser();
        LocalDate today = LocalDate.now();
        YearMonth ym = YearMonth.from(today);
        LocalDate monthStart = ym.atDay(1);
        LocalDate threeMonthsAgo = ym.minusMonths(3).atDay(1);

        List<Transaction> allRecent = transactionRepository
                .findByUserIdAndTransactionDateBetweenOrderByTransactionDateDescIdDesc(
                        user.getId(), threeMonthsAgo, ym.atEndOfMonth());

        BigDecimal currentExpenses = BigDecimal.ZERO;
        BigDecimal currentIncome = BigDecimal.ZERO;
        Map<String, BigDecimal> currentCatMap = new LinkedHashMap<>();
        Map<YearMonth, BigDecimal> pastMonthExpenses = new LinkedHashMap<>();

        for (Transaction tx : allRecent) {
            YearMonth txYm = YearMonth.from(tx.getTransactionDate());
            if (txYm.equals(ym)) {
                if (tx.getType() == TransactionType.EXPENSE) {
                    currentExpenses = currentExpenses.add(tx.getAmount());
                    currentCatMap.merge(tx.getCategoryName(), tx.getAmount(), BigDecimal::add);
                } else {
                    currentIncome = currentIncome.add(tx.getAmount());
                }
            } else if (tx.getType() == TransactionType.EXPENSE) {
                pastMonthExpenses.merge(txYm, tx.getAmount(), BigDecimal::add);
            }
        }

        int daysElapsed = Math.max(1, today.getDayOfMonth());
        int totalDaysInMonth = ym.lengthOfMonth();
        BigDecimal dailyRate = currentExpenses.divide(BigDecimal.valueOf(daysElapsed), 2, RoundingMode.HALF_UP);
        BigDecimal runRateProjection = dailyRate.multiply(BigDecimal.valueOf(totalDaysInMonth)).setScale(2, RoundingMode.HALF_UP);

        BigDecimal historicalAvg = BigDecimal.ZERO;
        if (!pastMonthExpenses.isEmpty()) {
            BigDecimal sumPast = pastMonthExpenses.values().stream().reduce(BigDecimal.ZERO, BigDecimal::add);
            historicalAvg = sumPast.divide(BigDecimal.valueOf(pastMonthExpenses.size()), 2, RoundingMode.HALF_UP);
        }

        // Blend run-rate with historical average early in the month to avoid extreme spikes on day 1-4
        BigDecimal predictedMonthEnd;
        if (historicalAvg.compareTo(BigDecimal.ZERO) > 0 && daysElapsed < 10) {
            BigDecimal weightRun = BigDecimal.valueOf(daysElapsed / 10.0);
            BigDecimal weightHist = BigDecimal.ONE.subtract(weightRun);
            predictedMonthEnd = runRateProjection.multiply(weightRun)
                    .add(historicalAvg.multiply(weightHist))
                    .setScale(2, RoundingMode.HALF_UP);
        } else {
            predictedMonthEnd = runRateProjection;
        }
        if (predictedMonthEnd.compareTo(currentExpenses) < 0) {
            predictedMonthEnd = currentExpenses;
        }

        BigDecimal referenceIncome = currentIncome.compareTo(BigDecimal.ZERO) > 0
                ? currentIncome
                : (user.getMonthlyIncomeGoal() != null ? user.getMonthlyIncomeGoal() : BigDecimal.ZERO);
        BigDecimal expectedRemainingBalance = referenceIncome.subtract(predictedMonthEnd).setScale(2, RoundingMode.HALF_UP);

        String highestCat = currentCatMap.entrySet().stream()
                .max(Map.Entry.comparingByValue())
                .map(Map.Entry::getKey)
                .orElse("None yet");

        String trend;
        if (currentExpenses.compareTo(BigDecimal.ZERO) == 0 && historicalAvg.compareTo(BigDecimal.ZERO) == 0) {
            trend = "Insufficient Data";
        } else if (historicalAvg.compareTo(BigDecimal.ZERO) == 0) {
            trend = "Tracking Current Month";
        } else {
            BigDecimal diffPct = predictedMonthEnd.subtract(historicalAvg)
                    .multiply(BigDecimal.valueOf(100))
                    .divide(historicalAvg, 1, RoundingMode.HALF_UP);
            if (diffPct.doubleValue() > 10.0) trend = "Increasing";
            else if (diffPct.doubleValue() < -10.0) trend = "Decreasing";
            else trend = "Stable";
        }

        BigDecimal budgetLimit = budgetRepository
                .findByUserIdAndCategoryNameIgnoreCaseAndBudgetMonthAndBudgetYear(user.getId(), "OVERALL", ym.getMonthValue(), ym.getYear())
                .map(Budget::getAmountLimit)
                .orElse(user.getMonthlyBudgetLimit() != null ? user.getMonthlyBudgetLimit() : BigDecimal.ZERO);

        String overspendingAlert = null;
        if (budgetLimit.compareTo(BigDecimal.ZERO) > 0 && predictedMonthEnd.compareTo(budgetLimit) > 0) {
            BigDecimal overBy = predictedMonthEnd.subtract(budgetLimit);
            overspendingAlert = "At your current pace, estimated spending may exceed your "
                    + inr(budgetLimit) + " budget by about " + inr(overBy) + ".";
        } else if (historicalAvg.compareTo(BigDecimal.ZERO) > 0
                && predictedMonthEnd.compareTo(historicalAvg.multiply(BigDecimal.valueOf(1.15))) > 0) {
            overspendingAlert = "Projected spending is more than 15% above your recent monthly average (" + inr(historicalAvg) + ").";
        }

        // Build 4-week comparison chart series (cumulative)
        List<PredictionPoint> series = buildComparisonSeries(allRecent, ym, today, predictedMonthEnd);

        String summary = String.format(
                "Estimated month-end spend is %s based on %s spent across %d days this month%s.",
                inr(predictedMonthEnd), inr(currentExpenses), daysElapsed,
                historicalAvg.compareTo(BigDecimal.ZERO) > 0 ? " and your " + inr(historicalAvg) + " past monthly average" : ""
        );

        return new FuturePredictionResponse(
                currentExpenses,
                predictedMonthEnd,
                currentIncome,
                expectedRemainingBalance,
                highestCat,
                trend,
                overspendingAlert,
                summary,
                "Estimate only based on your historical & current-month spending pace — not a guaranteed outcome.",
                series
        );
    }

    public ChatResponse chat(ChatRequest request) {
        User user = currentUserHelper.getAuthenticatedUser();
        FinancialSnapshot snap = buildSnapshot(user);

        if (geminiClient.isConfigured()) {
            try {
                String snapshotJson = objectMapper.writeValueAsString(snap);
                String systemPrompt = """
                        You are SpendSense AI Assistant, a supportive personal finance assistant for college students and young professionals in India.
                        STRICT RULES:
                        1. Answer ONLY using the verified financial data in the JSON snapshot below.
                        2. NEVER invent, guess, or fabricate transaction records, merchants, dates, or Rupee amounts.
                        3. If the user asks about a category or transaction with zero records, state clearly that ₹0 / no matching records were found.
                        4. Format currency in Indian Rupees (₹). Keep answers concise, accurate, and encouraging.
                        VERIFIED USER FINANCIAL DATA:
                        """ + snapshotJson;

                Optional<String> aiReply = geminiClient.generateText(systemPrompt, request.message());
                if (aiReply.isPresent()) {
                    return new ChatResponse(aiReply.get(), "GEMINI_AI", true);
                }
            } catch (Exception ignored) {
                // Fall back to deterministic grounded responder below
            }
        }

        return new ChatResponse(answerDeterministically(request.message(), snap), "DATA_ENGINE", true);
    }

    private List<PredictionPoint> buildComparisonSeries(
            List<Transaction> allRecent, YearMonth ym, LocalDate today, BigDecimal predictedMonthEnd) {
        int[] cutoffs = {7, 14, 21, ym.lengthOfMonth()};
        String[] labels = {"Week 1", "Week 2", "Week 3", "Week 4 / End"};
        int currentDay = today.getDayOfMonth();
        List<PredictionPoint> points = new ArrayList<>();

        for (int i = 0; i < cutoffs.length; i++) {
            int cutoffDay = cutoffs[i];
            LocalDate cutoffDate = ym.atDay(cutoffDay);
            BigDecimal actualCum = null;
            if (currentDay >= (i == 0 ? 1 : cutoffs[i - 1] + 1)) {
                actualCum = allRecent.stream()
                        .filter(t -> YearMonth.from(t.getTransactionDate()).equals(ym)
                                && t.getType() == TransactionType.EXPENSE
                                && !t.getTransactionDate().isAfter(cutoffDate)
                                && !t.getTransactionDate().isAfter(today))
                        .map(Transaction::getAmount)
                        .reduce(BigDecimal.ZERO, BigDecimal::add);
            }
            BigDecimal predictedCum = predictedMonthEnd
                    .multiply(BigDecimal.valueOf((double) cutoffDay / ym.lengthOfMonth()))
                    .setScale(2, RoundingMode.HALF_UP);
            points.add(new PredictionPoint(labels[i], actualCum, predictedCum));
        }
        return points;
    }

    private FinancialSnapshot buildSnapshot(User user) {
        LocalDate today = LocalDate.now();
        YearMonth ym = YearMonth.from(today);
        List<Transaction> allTxs = transactionRepository.findByUserIdOrderByTransactionDateDescIdDesc(user.getId());

        BigDecimal monthIncome = BigDecimal.ZERO;
        BigDecimal monthExpenses = BigDecimal.ZERO;
        Map<String, BigDecimal> monthByCategory = new LinkedHashMap<>();
        Map<String, BigDecimal> emotionByTag = new LinkedHashMap<>();

        for (Transaction t : allTxs) {
            if (YearMonth.from(t.getTransactionDate()).equals(ym)) {
                if (t.getType() == TransactionType.INCOME) {
                    monthIncome = monthIncome.add(t.getAmount());
                } else {
                    monthExpenses = monthExpenses.add(t.getAmount());
                    monthByCategory.merge(t.getCategoryName(), t.getAmount(), BigDecimal::add);
                    if (t.getEmotionTag() != null) {
                        emotionByTag.merge(t.getEmotionTag().name(), t.getAmount(), BigDecimal::add);
                    }
                }
            }
        }

        BigDecimal budgetLimit = budgetRepository
                .findByUserIdAndCategoryNameIgnoreCaseAndBudgetMonthAndBudgetYear(user.getId(), "OVERALL", ym.getMonthValue(), ym.getYear())
                .map(Budget::getAmountLimit)
                .orElse(user.getMonthlyBudgetLimit() != null ? user.getMonthlyBudgetLimit() : BigDecimal.ZERO);

        BigDecimal remainingBudget = budgetLimit.compareTo(BigDecimal.ZERO) > 0
                ? budgetLimit.subtract(monthExpenses) : BigDecimal.ZERO;

        List<SavingsGoal> goals = savingsGoalRepository.findByUserIdOrderByCreatedAtDesc(user.getId());
        List<Map<String, Object>> goalSummaries = goals.stream().map(g -> Map.<String, Object>of(
                "title", g.getTitle(),
                "target", g.getTargetAmount(),
                "current", g.getCurrentAmount(),
                "remaining", g.getTargetAmount().subtract(g.getCurrentAmount()).max(BigDecimal.ZERO)
        )).toList();

        List<Map<String, Object>> recentTxs = allTxs.stream().limit(12).map(t -> Map.<String, Object>of(
                "date", t.getTransactionDate().toString(),
                "type", t.getType().name(),
                "category", t.getCategoryName(),
                "merchant", t.getMerchant() != null ? t.getMerchant() : "",
                "amount", t.getAmount()
        )).toList();

        return new FinancialSnapshot(
                user.getFullName(),
                ym.toString(),
                monthIncome,
                monthExpenses,
                monthIncome.subtract(monthExpenses),
                budgetLimit,
                remainingBudget,
                monthByCategory,
                emotionByTag,
                goalSummaries,
                recentTxs
        );
    }

    private String answerDeterministically(String rawQuestion, FinancialSnapshot s) {
        String q = rawQuestion.toLowerCase();

        if (q.contains("food") || q.contains("travel") || q.contains("shopping") || q.contains("education")
                || q.contains("entertainment") || q.contains("healthcare") || q.contains("bills")) {
            for (String cat : List.of("Food", "Travel", "Shopping", "Education", "Entertainment", "Healthcare", "Bills", "Other")) {
                if (q.contains(cat.toLowerCase())) {
                    BigDecimal amt = s.monthByCategory().getOrDefault(cat, BigDecimal.ZERO);
                    return String.format("In %s, you spent %s on %s based on your recorded transactions.", s.month(), inr(amt), cat);
                }
            }
        }

        if (q.contains("highest") || q.contains("top") || q.contains("most")) {
            if (s.monthByCategory().isEmpty()) {
                return "You have not recorded any expenses in " + s.month() + " yet.";
            }
            var top = s.monthByCategory().entrySet().stream().max(Map.Entry.comparingByValue()).get();
            return String.format("Your highest spending category in %s is %s at %s (out of %s total expenses).",
                    s.month(), top.getKey(), inr(top.getValue()), inr(s.monthExpenses()));
        }

        if (q.contains("remaining budget") || (q.contains("budget") && q.contains("left"))) {
            if (s.budgetLimit().compareTo(BigDecimal.ZERO) <= 0) {
                return "You haven't set a monthly budget limit yet for " + s.month()
                        + ". So far you've spent " + inr(s.monthExpenses()) + ". You can set a budget on the Savings & Budgets page.";
            }
            return s.remainingBudget().compareTo(BigDecimal.ZERO) >= 0
                    ? String.format("Your remaining budget for %s is %s (spent %s of %s).",
                        s.month(), inr(s.remainingBudget()), inr(s.monthExpenses()), inr(s.budgetLimit()))
                    : String.format("You have exceeded your %s budget of %s by %s (total spent: %s).",
                        s.month(), inr(s.budgetLimit()), inr(s.remainingBudget().abs()), inr(s.monthExpenses()));
        }

        if (q.contains("save") && (q.contains("can i") || q.contains("1,000") || q.contains("1000") || q.matches(".*\\d+.*"))) {
            BigDecimal targetSave = extractRequestedAmount(rawQuestion, BigDecimal.valueOf(1000));
            BigDecimal net = s.netBalance();
            if (s.monthIncome().compareTo(BigDecimal.ZERO) == 0 && s.monthExpenses().compareTo(BigDecimal.ZERO) == 0) {
                return "You don't have recorded income or expenses for " + s.month() + " yet. Log your income and spending so I can calculate whether saving " + inr(targetSave) + " is feasible.";
            }
            if (net.compareTo(targetSave) >= 0) {
                return String.format("Yes — based on your recorded %s income (%s) and expenses (%s), your current net balance is %s, which covers saving %s.",
                        s.month(), inr(s.monthIncome()), inr(s.monthExpenses()), inr(net), inr(targetSave));
            }
            BigDecimal gap = targetSave.subtract(net.max(BigDecimal.ZERO));
            String topCat = s.monthByCategory().entrySet().stream()
                    .max(Map.Entry.comparingByValue()).map(Map.Entry::getKey).orElse("discretionary categories");
            return String.format("Right now your net balance for %s is %s (Income %s − Expenses %s). To save %s, you would need about %s more in income or lower spending in %s.",
                    s.month(), inr(net), inr(s.monthIncome()), inr(s.monthExpenses()), inr(targetSave), inr(gap), topCat);
        }

        if (q.contains("reduce") || q.contains("cut") || q.contains("unnecessary")) {
            BigDecimal impulse = s.emotionByTag().getOrDefault("IMPULSE", BigDecimal.ZERO);
            BigDecimal want = s.emotionByTag().getOrDefault("WANT", BigDecimal.ZERO);
            String topCat = s.monthByCategory().entrySet().stream()
                    .max(Map.Entry.comparingByValue()).map(e -> e.getKey() + " (" + inr(e.getValue()) + ")").orElse("none recorded yet");
            return String.format("Based on your %s records: your top category is %s. Tagged 'Impulse' spending is %s and 'Want' spending is %s. Setting a weekly cap on your top discretionary category or using a 24-hour pause before impulse buys can help.",
                    s.month(), topCat, inr(impulse), inr(want));
        }

        if (q.contains("spend") || q.contains("spent") || q.contains("total") || q.contains("how much")) {
            return String.format("In %s, your recorded total expenses are %s against recorded income of %s (remaining balance: %s).",
                    s.month(), inr(s.monthExpenses()), inr(s.monthIncome()), inr(s.netBalance()));
        }

        return String.format("Here is your verified %s snapshot: Income %s · Expenses %s · Net Balance %s%s. Ask about any specific category, remaining budget, or savings target!",
                s.month(), inr(s.monthIncome()), inr(s.monthExpenses()), inr(s.netBalance()),
                s.budgetLimit().compareTo(BigDecimal.ZERO) > 0 ? " · Remaining Budget " + inr(s.remainingBudget()) : "");
    }

    private BigDecimal extractRequestedAmount(String text, BigDecimal fallback) {
        Matcher m = Pattern.compile("([0-9][0-9,]*)").matcher(text);
        if (m.find()) {
            try {
                return new BigDecimal(m.group(1).replace(",", ""));
            } catch (NumberFormatException ignored) {}
        }
        return fallback;
    }

    private String inr(BigDecimal val) {
        NumberFormat nf = NumberFormat.getCurrencyInstance(Locale.of("en", "IN"));
        return nf.format(val != null ? val : BigDecimal.ZERO);
    }

    private record FinancialSnapshot(
            String userName,
            String month,
            BigDecimal monthIncome,
            BigDecimal monthExpenses,
            BigDecimal netBalance,
            BigDecimal budgetLimit,
            BigDecimal remainingBudget,
            Map<String, BigDecimal> monthByCategory,
            Map<String, BigDecimal> emotionByTag,
            List<Map<String, Object>> savingsGoals,
            List<Map<String, Object>> recentTransactions
    ) {}
}
