package com.spendsense.service;

import com.spendsense.entity.*;
import com.spendsense.exception.ResourceNotFoundException;
import com.spendsense.repository.*;
import com.spendsense.security.CurrentUserHelper;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.YearMonth;
import java.util.*;

@Service
public class NotificationService {

    public record NotificationDto(
            Long id,
            String alertType,
            String title,
            String message,
            String severity,
            boolean read,
            LocalDateTime createdAt
    ) {}

    public record NotificationListResponse(
            long unreadCount,
            List<NotificationDto> notifications
    ) {}

    private final NotificationRepository notificationRepository;
    private final UserRepository userRepository;
    private final TransactionRepository transactionRepository;
    private final BudgetRepository budgetRepository;
    private final SavingsGoalRepository savingsGoalRepository;
    private final SubscriptionRepository subscriptionRepository;
    private final CurrentUserHelper currentUserHelper;

    public NotificationService(
            NotificationRepository notificationRepository,
            UserRepository userRepository,
            TransactionRepository transactionRepository,
            BudgetRepository budgetRepository,
            SavingsGoalRepository savingsGoalRepository,
            SubscriptionRepository subscriptionRepository,
            CurrentUserHelper currentUserHelper) {
        this.notificationRepository = notificationRepository;
        this.userRepository = userRepository;
        this.transactionRepository = transactionRepository;
        this.budgetRepository = budgetRepository;
        this.savingsGoalRepository = savingsGoalRepository;
        this.subscriptionRepository = subscriptionRepository;
        this.currentUserHelper = currentUserHelper;
    }

    @EventListener
    @Transactional
    public void onTransactionChanged(TransactionChangedEvent event) {
        userRepository.findById(event.userId()).ifPresent(this::evaluateAlertsForUser);
    }

    @Transactional
    public NotificationListResponse listAndEvaluate() {
        User user = currentUserHelper.getAuthenticatedUser();
        evaluateAlertsForUser(user);
        List<NotificationDto> list = notificationRepository.findByUserIdOrderByCreatedAtDesc(user.getId())
                .stream()
                .map(n -> new NotificationDto(n.getId(), n.getAlertType(), n.getTitle(), n.getMessage(), n.getSeverity(), n.isRead(), n.getCreatedAt()))
                .toList();
        long unread = notificationRepository.countByUserIdAndReadFalse(user.getId());
        return new NotificationListResponse(unread, list);
    }

    @Transactional
    public void markRead(Long id) {
        User user = currentUserHelper.getAuthenticatedUser();
        Notification n = notificationRepository.findByIdAndUserId(id, user.getId())
                .orElseThrow(() -> new ResourceNotFoundException("Notification not found."));
        n.setRead(true);
        notificationRepository.save(n);
    }

    @Transactional
    public void markAllRead() {
        User user = currentUserHelper.getAuthenticatedUser();
        List<Notification> all = notificationRepository.findByUserIdOrderByCreatedAtDesc(user.getId());
        for (Notification n : all) {
            if (!n.isRead()) {
                n.setRead(true);
            }
        }
        notificationRepository.saveAll(all);
    }

    @Transactional
    public void evaluateAlertsForUser(User user) {
        LocalDate today = LocalDate.now();
        YearMonth ym = YearMonth.from(today);
        List<Transaction> monthExpenses = transactionRepository
                .findByUserIdAndTypeAndTransactionDateBetweenOrderByTransactionDateDesc(
                        user.getId(), TransactionType.EXPENSE, ym.atDay(1), ym.atEndOfMonth());

        BigDecimal totalMonthSpent = monthExpenses.stream()
                .map(Transaction::getAmount)
                .reduce(BigDecimal.ZERO, BigDecimal::add);

        // 1. Monthly budget exceeded
        BigDecimal overallLimit = budgetRepository
                .findByUserIdAndCategoryNameIgnoreCaseAndBudgetMonthAndBudgetYear(user.getId(), "OVERALL", ym.getMonthValue(), ym.getYear())
                .map(Budget::getAmountLimit)
                .orElse(user.getMonthlyBudgetLimit() != null ? user.getMonthlyBudgetLimit() : BigDecimal.ZERO);

        if (overallLimit.compareTo(BigDecimal.ZERO) > 0 && totalMonthSpent.compareTo(overallLimit) > 0) {
            createIfAbsent(user, "BUDGET_EXCEEDED_" + ym, "BUDGET_EXCEEDED",
                    "Monthly Budget Exceeded",
                    String.format("Your %s spending (₹%s) has crossed your monthly budget limit of ₹%s.",
                            ym, totalMonthSpent.toPlainString(), overallLimit.toPlainString()),
                    "ALERT");
        }

        // 2. Unusual spending check (single expense > 2.2x average when >= 3 expenses)
        if (monthExpenses.size() >= 3) {
            BigDecimal avg = totalMonthSpent.divide(BigDecimal.valueOf(monthExpenses.size()), 2, RoundingMode.HALF_UP);
            BigDecimal threshold = avg.multiply(BigDecimal.valueOf(2.2));
            for (Transaction t : monthExpenses) {
                if (t.getAmount().compareTo(threshold) > 0) {
                    createIfAbsent(user, "UNUSUAL_" + t.getId(), "UNUSUAL_SPENDING",
                            "Unusual Spending Detected",
                            String.format("An expense of ₹%s (%s) on %s is noticeably higher than your monthly average of ₹%s.",
                                    t.getAmount().toPlainString(), t.getCategoryName(), t.getTransactionDate(), avg.toPlainString()),
                            "WARNING");
                    break;
                }
            }
        }

        // 3. High spending in a single category (> 45% of monthly spend across 2+ categories)
        Map<String, BigDecimal> catTotals = new HashMap<>();
        for (Transaction t : monthExpenses) {
            catTotals.merge(t.getCategoryName(), t.getAmount(), BigDecimal::add);
        }
        if (catTotals.size() >= 2 && totalMonthSpent.compareTo(BigDecimal.ZERO) > 0) {
            for (Map.Entry<String, BigDecimal> e : catTotals.entrySet()) {
                double share = e.getValue().divide(totalMonthSpent, 4, RoundingMode.HALF_UP).doubleValue();
                if (share >= 0.45) {
                    createIfAbsent(user, "HIGH_CAT_" + e.getKey().toUpperCase() + "_" + ym, "HIGH_CATEGORY",
                            "High Spending in " + e.getKey(),
                            String.format("%s accounts for %.0f%% (₹%s) of your expenses in %s.",
                                    e.getKey(), share * 100, e.getValue().toPlainString(), ym),
                            "WARNING");
                }
            }
        }

        // 4. Savings milestones (50% & 100%)
        List<SavingsGoal> goals = savingsGoalRepository.findByUserIdOrderByCreatedAtDesc(user.getId());
        for (SavingsGoal g : goals) {
            if (g.getTargetAmount().compareTo(BigDecimal.ZERO) <= 0) continue;
            double pct = g.getCurrentAmount().divide(g.getTargetAmount(), 4, RoundingMode.HALF_UP).doubleValue();
            if (pct >= 1.0) {
                createIfAbsent(user, "GOAL_100_" + g.getId(), "SAVINGS_MILESTONE",
                        "Savings Goal Completed!",
                        String.format("Congrats! You reached 100%% of your '%s' goal (₹%s).", g.getTitle(), g.getTargetAmount().toPlainString()),
                        "SUCCESS");
            } else if (pct >= 0.5) {
                createIfAbsent(user, "GOAL_50_" + g.getId(), "SAVINGS_MILESTONE",
                        "Halfway to Your Goal!",
                        String.format("You've saved over 50%% toward '%s' (₹%s of ₹%s).",
                                g.getTitle(), g.getCurrentAmount().toPlainString(), g.getTargetAmount().toPlainString()),
                        "SUCCESS");
            }
        }

        // 5. Upcoming recurring payments (within 5 days)
        List<Subscription> subs = subscriptionRepository.findByUserIdOrderByEstimatedMonthlyCostDesc(user.getId());
        for (Subscription s : subs) {
            if (!"DISMISSED".equalsIgnoreCase(s.getStatus()) && s.getNextExpectedDate() != null) {
                LocalDate due = s.getNextExpectedDate();
                if (!due.isBefore(today) && !due.isAfter(today.plusDays(5))) {
                    createIfAbsent(user, "SUB_DUE_" + s.getId() + "_" + due, "RECURRING_DUE",
                            "Upcoming Recurring Payment",
                            String.format("%s (~₹%s) may renew around %s.", s.getName(), s.getAmount().toPlainString(), due),
                            "INFO");
                }
            }
        }
    }

    private void createIfAbsent(User user, String alertKey, String type, String title, String message, String severity) {
        if (notificationRepository.existsByUserIdAndAlertKey(user.getId(), alertKey)) {
            return;
        }
        Notification n = new Notification();
        n.setUser(user);
        n.setAlertKey(alertKey);
        n.setAlertType(type);
        n.setTitle(title);
        n.setMessage(message);
        n.setSeverity(severity);
        n.setRead(false);
        notificationRepository.save(n);
    }
}
