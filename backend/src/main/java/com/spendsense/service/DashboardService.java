package com.spendsense.service;

import com.spendsense.dto.DashboardDtos.*;
import com.spendsense.dto.TransactionDtos.TransactionResponse;
import com.spendsense.entity.Budget;
import com.spendsense.entity.SavingsGoal;
import com.spendsense.entity.Transaction;
import com.spendsense.entity.TransactionType;
import com.spendsense.entity.User;
import com.spendsense.repository.BudgetRepository;
import com.spendsense.repository.SavingsGoalRepository;
import com.spendsense.repository.TransactionRepository;
import com.spendsense.security.CurrentUserHelper;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.YearMonth;
import java.time.format.TextStyle;
import java.util.*;

@Service
public class DashboardService {

    private final TransactionRepository transactionRepository;
    private final BudgetRepository budgetRepository;
    private final SavingsGoalRepository savingsGoalRepository;
    private final TransactionService transactionService;
    private final CurrentUserHelper currentUserHelper;

    public DashboardService(
            TransactionRepository transactionRepository,
            BudgetRepository budgetRepository,
            SavingsGoalRepository savingsGoalRepository,
            TransactionService transactionService,
            CurrentUserHelper currentUserHelper) {
        this.transactionRepository = transactionRepository;
        this.budgetRepository = budgetRepository;
        this.savingsGoalRepository = savingsGoalRepository;
        this.transactionService = transactionService;
        this.currentUserHelper = currentUserHelper;
    }

    public DashboardOverviewResponse getOverview(Integer monthParam, Integer yearParam) {
        User user = currentUserHelper.getAuthenticatedUser();
        LocalDate today = LocalDate.now();
        int month = (monthParam != null && monthParam >= 1 && monthParam <= 12) ? monthParam : today.getMonthValue();
        int year = (yearParam != null && yearParam >= 2000) ? yearParam : today.getYear();

        YearMonth targetYm = YearMonth.of(year, month);
        LocalDate monthStart = targetYm.atDay(1);
        LocalDate monthEnd = targetYm.atEndOfMonth();

        List<Transaction> monthTxs = transactionRepository
                .findByUserIdAndTransactionDateBetweenOrderByTransactionDateDescIdDesc(user.getId(), monthStart, monthEnd);

        BigDecimal monthlyIncome = BigDecimal.ZERO;
        BigDecimal monthlyExpenses = BigDecimal.ZERO;
        Map<String, BigDecimal> categoryMap = new LinkedHashMap<>();

        for (Transaction tx : monthTxs) {
            if (tx.getType() == TransactionType.INCOME) {
                monthlyIncome = monthlyIncome.add(tx.getAmount());
            } else {
                monthlyExpenses = monthlyExpenses.add(tx.getAmount());
                categoryMap.merge(tx.getCategoryName(), tx.getAmount(), BigDecimal::add);
            }
        }

        BigDecimal remainingBalance = monthlyIncome.subtract(monthlyExpenses);

        List<SavingsGoal> goals = savingsGoalRepository.findByUserIdOrderByCreatedAtDesc(user.getId());
        BigDecimal totalSavings = goals.stream()
                .map(SavingsGoal::getCurrentAmount)
                .reduce(BigDecimal.ZERO, BigDecimal::add);

        BigDecimal budgetLimit = budgetRepository
                .findByUserIdAndCategoryNameIgnoreCaseAndBudgetMonthAndBudgetYear(user.getId(), "OVERALL", month, year)
                .map(Budget::getAmountLimit)
                .orElse(user.getMonthlyBudgetLimit() != null ? user.getMonthlyBudgetLimit() : BigDecimal.ZERO);

        BigDecimal budgetRemaining = budgetLimit.subtract(monthlyExpenses);
        double pctUsed = 0.0;
        if (budgetLimit.compareTo(BigDecimal.ZERO) > 0) {
            pctUsed = monthlyExpenses.multiply(BigDecimal.valueOf(100))
                    .divide(budgetLimit, 1, RoundingMode.HALF_UP)
                    .doubleValue();
        }
        boolean exceeded = budgetLimit.compareTo(BigDecimal.ZERO) > 0 && monthlyExpenses.compareTo(budgetLimit) > 0;
        BudgetSummary budgetSummary = new BudgetSummary(budgetLimit, monthlyExpenses, budgetRemaining, pctUsed, exceeded);

        BigDecimal finalExpenses = monthlyExpenses;
        List<CategoryBreakdownItem> breakdown = categoryMap.entrySet().stream()
                .sorted((a, b) -> b.getValue().compareTo(a.getValue()))
                .map(e -> {
                    double pct = finalExpenses.compareTo(BigDecimal.ZERO) > 0
                            ? e.getValue().multiply(BigDecimal.valueOf(100)).divide(finalExpenses, 1, RoundingMode.HALF_UP).doubleValue()
                            : 0.0;
                    return new CategoryBreakdownItem(e.getKey(), e.getValue(), pct);
                })
                .toList();

        // Weekly trend (last 7 days up to today)
        LocalDate weekStart = today.minusDays(6);
        List<Transaction> weekTxs = transactionRepository
                .findByUserIdAndTransactionDateBetweenOrderByTransactionDateDescIdDesc(user.getId(), weekStart, today);
        List<TrendPoint> weeklyTrend = new ArrayList<>();
        for (int i = 0; i < 7; i++) {
            LocalDate d = weekStart.plusDays(i);
            BigDecimal inc = BigDecimal.ZERO;
            BigDecimal exp = BigDecimal.ZERO;
            for (Transaction t : weekTxs) {
                if (t.getTransactionDate().equals(d)) {
                    if (t.getType() == TransactionType.INCOME) inc = inc.add(t.getAmount());
                    else exp = exp.add(t.getAmount());
                }
            }
            String label = d.getDayOfWeek().getDisplayName(TextStyle.SHORT, Locale.ENGLISH) + " " + d.getDayOfMonth();
            weeklyTrend.add(new TrendPoint(label, inc, exp));
        }

        // Monthly trend (last 6 months up to targetYm)
        YearMonth sixMonthsAgo = targetYm.minusMonths(5);
        List<Transaction> sixMonthTxs = transactionRepository
                .findByUserIdAndTransactionDateBetweenOrderByTransactionDateDescIdDesc(
                        user.getId(), sixMonthsAgo.atDay(1), targetYm.atEndOfMonth());
        List<TrendPoint> monthlyTrend = new ArrayList<>();
        for (int i = 0; i < 6; i++) {
            YearMonth ym = sixMonthsAgo.plusMonths(i);
            BigDecimal inc = BigDecimal.ZERO;
            BigDecimal exp = BigDecimal.ZERO;
            for (Transaction t : sixMonthTxs) {
                if (YearMonth.from(t.getTransactionDate()).equals(ym)) {
                    if (t.getType() == TransactionType.INCOME) inc = inc.add(t.getAmount());
                    else exp = exp.add(t.getAmount());
                }
            }
            String label = ym.getMonth().getDisplayName(TextStyle.SHORT, Locale.ENGLISH) + " '" + String.valueOf(ym.getYear()).substring(2);
            monthlyTrend.add(new TrendPoint(label, inc, exp));
        }

        List<TransactionResponse> recent = transactionRepository
                .findByUserIdOrderByTransactionDateDescIdDesc(user.getId())
                .stream()
                .limit(6)
                .map(transactionService::toResponse)
                .toList();

        return new DashboardOverviewResponse(
                month, year, monthlyIncome, monthlyExpenses, remainingBalance, totalSavings,
                budgetSummary, breakdown, weeklyTrend, monthlyTrend, recent
        );
    }
}
