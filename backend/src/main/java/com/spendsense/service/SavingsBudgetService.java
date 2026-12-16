package com.spendsense.service;

import com.spendsense.dto.SavingsBudgetDtos.*;
import com.spendsense.entity.*;
import com.spendsense.exception.ResourceNotFoundException;
import com.spendsense.repository.*;
import com.spendsense.security.CurrentUserHelper;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.YearMonth;
import java.time.temporal.ChronoUnit;
import java.util.*;

@Service
public class SavingsBudgetService {

    private final SavingsGoalRepository savingsGoalRepository;
    private final BudgetRepository budgetRepository;
    private final TransactionRepository transactionRepository;
    private final UserRepository userRepository;
    private final CurrentUserHelper currentUserHelper;
    private final ApplicationEventPublisher eventPublisher;

    public SavingsBudgetService(
            SavingsGoalRepository savingsGoalRepository,
            BudgetRepository budgetRepository,
            TransactionRepository transactionRepository,
            UserRepository userRepository,
            CurrentUserHelper currentUserHelper,
            ApplicationEventPublisher eventPublisher) {
        this.savingsGoalRepository = savingsGoalRepository;
        this.budgetRepository = budgetRepository;
        this.transactionRepository = transactionRepository;
        this.userRepository = userRepository;
        this.currentUserHelper = currentUserHelper;
        this.eventPublisher = eventPublisher;
    }

    public List<SavingsGoalResponse> listGoals() {
        User user = currentUserHelper.getAuthenticatedUser();
        return savingsGoalRepository.findByUserIdOrderByCreatedAtDesc(user.getId())
                .stream()
                .map(this::toGoalResponse)
                .toList();
    }

    @Transactional
    public SavingsGoalResponse createGoal(SavingsGoalRequest req) {
        User user = currentUserHelper.getAuthenticatedUser();
        SavingsGoal goal = new SavingsGoal();
        goal.setUser(user);
        goal.setTitle(req.title().trim());
        goal.setTargetAmount(req.targetAmount());
        BigDecimal initial = req.currentAmount() != null ? req.currentAmount() : BigDecimal.ZERO;
        goal.setCurrentAmount(initial);
        goal.setTargetDate(req.targetDate());
        goal.setDailyChallengeNote(req.dailyChallengeNote());
        goal.setStatus(initial.compareTo(req.targetAmount()) >= 0 ? "COMPLETED" : "ACTIVE");

        SavingsGoal saved = savingsGoalRepository.save(goal);
        eventPublisher.publishEvent(new TransactionChangedEvent(user.getId()));
        return toGoalResponse(saved);
    }

    @Transactional
    public SavingsGoalResponse contribute(Long id, ContributeRequest req) {
        User user = currentUserHelper.getAuthenticatedUser();
        SavingsGoal goal = savingsGoalRepository.findByIdAndUserId(id, user.getId())
                .orElseThrow(() -> new ResourceNotFoundException("Savings goal not found."));
        BigDecimal updated = goal.getCurrentAmount().add(req.amount());
        goal.setCurrentAmount(updated);
        if (updated.compareTo(goal.getTargetAmount()) >= 0) {
            goal.setStatus("COMPLETED");
        }
        SavingsGoal saved = savingsGoalRepository.save(goal);
        eventPublisher.publishEvent(new TransactionChangedEvent(user.getId()));
        return toGoalResponse(saved);
    }

    @Transactional
    public void deleteGoal(Long id) {
        User user = currentUserHelper.getAuthenticatedUser();
        SavingsGoal goal = savingsGoalRepository.findByIdAndUserId(id, user.getId())
                .orElseThrow(() -> new ResourceNotFoundException("Savings goal not found."));
        savingsGoalRepository.delete(goal);
    }

    public SavingsSuggestionsResponse getSuggestions() {
        User user = currentUserHelper.getAuthenticatedUser();
        LocalDate now = LocalDate.now();
        YearMonth ym = YearMonth.from(now);
        List<Transaction> monthTxs = transactionRepository
                .findByUserIdAndTransactionDateBetweenOrderByTransactionDateDescIdDesc(
                        user.getId(), ym.atDay(1), ym.atEndOfMonth());
        List<SavingsGoal> goals = savingsGoalRepository.findByUserIdOrderByCreatedAtDesc(user.getId());

        Map<String, BigDecimal> byCat = new LinkedHashMap<>();
        BigDecimal impulseTotal = BigDecimal.ZERO;
        for (Transaction t : monthTxs) {
            if (t.getType() == TransactionType.EXPENSE) {
                byCat.merge(t.getCategoryName(), t.getAmount(), BigDecimal::add);
                if (t.getEmotionTag() == EmotionTag.IMPULSE) {
                    impulseTotal = impulseTotal.add(t.getAmount());
                }
            }
        }

        List<String> dailyChallenges = new ArrayList<>();
        dailyChallenges.add("No-Spend Day Challenge: Try keeping today's discretionary spend at ₹0 and log your streak.");
        dailyChallenges.add("Home-Brew / Canteen Swap: Skip one ₹120 cafe or delivery order today and transfer ₹120 into your top goal.");

        if (!goals.isEmpty()) {
            SavingsGoal active = goals.stream()
                    .filter(g -> !"COMPLETED".equalsIgnoreCase(g.getStatus()))
                    .findFirst()
                    .orElse(goals.get(0));
            SavingsGoalResponse resp = toGoalResponse(active);
            if (resp.remainingAmount().compareTo(BigDecimal.ZERO) > 0) {
                dailyChallenges.add(String.format("Goal Sprint (%s): Save ₹%s/day to stay on track for %s.",
                        resp.title(), resp.dailyRequiredAmount().toPlainString(), resp.targetDate()));
            }
        }

        List<String> suggestions = new ArrayList<>();
        if (!byCat.isEmpty()) {
            var top = byCat.entrySet().stream().max(Map.Entry.comparingByValue()).get();
            BigDecimal tenPct = top.getValue().multiply(BigDecimal.valueOf(0.10)).setScale(0, RoundingMode.HALF_UP);
            suggestions.add(String.format("Your top category this month is %s (₹%s). Trimming 10%% frees up ~₹%s.",
                    top.getKey(), top.getValue().toPlainString(), tenPct.toPlainString()));
        } else {
            suggestions.add("Log this week's expenses so SpendSense can pinpoint where small cuts make the biggest difference.");
        }

        if (impulseTotal.compareTo(BigDecimal.ZERO) > 0) {
            suggestions.add(String.format("You logged ₹%s in impulse purchases this month. Try a 24-hour wishlist rule before buying.",
                    impulseTotal.toPlainString()));
        } else {
            suggestions.add("Automate a small weekly transfer (even ₹250/week) right after receiving allowance or salary.");
        }

        return new SavingsSuggestionsResponse(dailyChallenges, suggestions);
    }

    public List<BudgetResponse> listBudgets(Integer monthParam, Integer yearParam) {
        User user = currentUserHelper.getAuthenticatedUser();
        LocalDate now = LocalDate.now();
        int month = (monthParam != null && monthParam >= 1 && monthParam <= 12) ? monthParam : now.getMonthValue();
        int year = (yearParam != null && yearParam >= 2000) ? yearParam : now.getYear();

        YearMonth ym = YearMonth.of(year, month);
        List<Transaction> monthExpenses = transactionRepository
                .findByUserIdAndTypeAndTransactionDateBetweenOrderByTransactionDateDesc(
                        user.getId(), TransactionType.EXPENSE, ym.atDay(1), ym.atEndOfMonth());

        BigDecimal totalSpent = monthExpenses.stream()
                .map(Transaction::getAmount)
                .reduce(BigDecimal.ZERO, BigDecimal::add);

        Map<String, BigDecimal> catSpent = new HashMap<>();
        for (Transaction t : monthExpenses) {
            catSpent.merge(t.getCategoryName().toLowerCase(), t.getAmount(), BigDecimal::add);
        }

        return budgetRepository.findByUserIdAndBudgetMonthAndBudgetYearOrderByCategoryNameAsc(user.getId(), month, year)
                .stream()
                .map(b -> {
                    BigDecimal spent = "OVERALL".equalsIgnoreCase(b.getCategoryName())
                            ? totalSpent
                            : catSpent.getOrDefault(b.getCategoryName().toLowerCase(), BigDecimal.ZERO);
                    BigDecimal remaining = b.getAmountLimit().subtract(spent);
                    double pct = b.getAmountLimit().compareTo(BigDecimal.ZERO) > 0
                            ? spent.multiply(BigDecimal.valueOf(100)).divide(b.getAmountLimit(), 1, RoundingMode.HALF_UP).doubleValue()
                            : 0.0;
                    return new BudgetResponse(
                            b.getId(), b.getCategoryName(), b.getBudgetMonth(), b.getBudgetYear(),
                            b.getAmountLimit(), spent, remaining, pct, spent.compareTo(b.getAmountLimit()) > 0
                    );
                })
                .toList();
    }

    @Transactional
    public BudgetResponse upsertBudget(BudgetRequest req) {
        User user = currentUserHelper.getAuthenticatedUser();
        LocalDate now = LocalDate.now();
        int month = (req.month() != null && req.month() >= 1 && req.month() <= 12) ? req.month() : now.getMonthValue();
        int year = (req.year() != null && req.year() >= 2000) ? req.year() : now.getYear();
        String category = req.categoryName().trim();

        Budget budget = budgetRepository
                .findByUserIdAndCategoryNameIgnoreCaseAndBudgetMonthAndBudgetYear(user.getId(), category, month, year)
                .orElseGet(() -> {
                    Budget b = new Budget();
                    b.setUser(user);
                    b.setCategoryName("OVERALL".equalsIgnoreCase(category) ? "OVERALL" : category);
                    b.setBudgetMonth(month);
                    b.setBudgetYear(year);
                    return b;
                });

        budget.setAmountLimit(req.amountLimit());
        Budget saved = budgetRepository.save(budget);

        if ("OVERALL".equalsIgnoreCase(saved.getCategoryName())) {
            user.setMonthlyBudgetLimit(req.amountLimit());
            userRepository.save(user);
        }

        eventPublisher.publishEvent(new TransactionChangedEvent(user.getId()));
        return listBudgets(month, year).stream()
                .filter(b -> b.id().equals(saved.getId()))
                .findFirst()
                .orElseThrow();
    }

    @Transactional
    public void deleteBudget(Long id) {
        User user = currentUserHelper.getAuthenticatedUser();
        Budget b = budgetRepository.findByIdAndUserId(id, user.getId())
                .orElseThrow(() -> new ResourceNotFoundException("Budget not found."));
        budgetRepository.delete(b);
    }

    private SavingsGoalResponse toGoalResponse(SavingsGoal g) {
        BigDecimal remaining = g.getTargetAmount().subtract(g.getCurrentAmount()).max(BigDecimal.ZERO);
        double pct = g.getTargetAmount().compareTo(BigDecimal.ZERO) > 0
                ? g.getCurrentAmount().multiply(BigDecimal.valueOf(100))
                        .divide(g.getTargetAmount(), 1, RoundingMode.HALF_UP)
                        .min(BigDecimal.valueOf(100))
                        .doubleValue()
                : 0.0;

        long daysLeft = Math.max(1, ChronoUnit.DAYS.between(LocalDate.now(), g.getTargetDate()));
        BigDecimal dailyReq = remaining.divide(BigDecimal.valueOf(daysLeft), 2, RoundingMode.CEILING);

        return new SavingsGoalResponse(
                g.getId(), g.getTitle(), g.getTargetAmount(), g.getCurrentAmount(),
                remaining, pct, g.getTargetDate(), dailyReq, g.getDailyChallengeNote(), g.getStatus()
        );
    }
}
