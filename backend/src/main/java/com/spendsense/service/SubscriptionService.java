package com.spendsense.service;

import com.spendsense.dto.InsightsDtos.*;
import com.spendsense.entity.Subscription;
import com.spendsense.entity.Transaction;
import com.spendsense.entity.TransactionType;
import com.spendsense.entity.User;
import com.spendsense.exception.BadRequestException;
import com.spendsense.exception.ResourceNotFoundException;
import com.spendsense.repository.SubscriptionRepository;
import com.spendsense.repository.TransactionRepository;
import com.spendsense.security.CurrentUserHelper;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.*;

@Service
public class SubscriptionService {

    private static final List<String> SUB_KEYWORDS = List.of(
            "netflix", "spotify", "amazon prime", "prime", "youtube", "hotstar", "jio", "airtel",
            "icloud", "google one", "chatgpt", "gym", "broadband", "wifi", "subscription", "zee5", "sonyliv"
    );

    private final SubscriptionRepository subscriptionRepository;
    private final TransactionRepository transactionRepository;
    private final CurrentUserHelper currentUserHelper;

    public SubscriptionService(
            SubscriptionRepository subscriptionRepository,
            TransactionRepository transactionRepository,
            CurrentUserHelper currentUserHelper) {
        this.subscriptionRepository = subscriptionRepository;
        this.transactionRepository = transactionRepository;
        this.currentUserHelper = currentUserHelper;
    }

    @Transactional
    public SubscriptionListResponse detectAndList() {
        User user = currentUserHelper.getAuthenticatedUser();
        detectForUser(user);

        List<SubscriptionResponse> list = subscriptionRepository
                .findByUserIdOrderByEstimatedMonthlyCostDesc(user.getId())
                .stream()
                .map(this::toResponse)
                .toList();

        BigDecimal monthlyTotal = list.stream()
                .filter(s -> !"DISMISSED".equalsIgnoreCase(s.status()))
                .map(SubscriptionResponse::estimatedMonthlyCost)
                .reduce(BigDecimal.ZERO, BigDecimal::add);

        return new SubscriptionListResponse(monthlyTotal, list);
    }

    @Transactional
    public SubscriptionResponse updateStatus(Long id, SubscriptionStatusRequest req) {
        User user = currentUserHelper.getAuthenticatedUser();
        Subscription sub = subscriptionRepository.findByIdAndUserId(id, user.getId())
                .orElseThrow(() -> new ResourceNotFoundException("Subscription entry not found."));

        String normalized = req.status().trim().toUpperCase();
        if (!normalized.equals("CONFIRMED") && !normalized.equals("DISMISSED") && !normalized.equals("DETECTED")) {
            throw new BadRequestException("Status must be CONFIRMED or DISMISSED.");
        }
        sub.setStatus(normalized);
        return toResponse(subscriptionRepository.save(sub));
    }

    public void detectForUser(User user) {
        List<Transaction> expenses = transactionRepository
                .findByUserIdOrderByTransactionDateDescIdDesc(user.getId())
                .stream()
                .filter(t -> t.getType() == TransactionType.EXPENSE)
                .toList();

        Map<String, List<Transaction>> byName = new LinkedHashMap<>();
        for (Transaction tx : expenses) {
            String key = extractMerchantKey(tx);
            if (key != null && !key.isBlank()) {
                byName.computeIfAbsent(key, k -> new ArrayList<>()).add(tx);
            }
        }

        for (Map.Entry<String, List<Transaction>> entry : byName.entrySet()) {
            List<Transaction> group = entry.getValue();
            boolean explicitRecurring = group.stream().anyMatch(Transaction::isRecurring);
            boolean keywordMatch = SUB_KEYWORDS.stream().anyMatch(k -> entry.getKey().toLowerCase().contains(k));
            boolean repeatedSimilar = hasRepeatedSimilarCharges(group);

            if (!explicitRecurring && !repeatedSimilar && !(keywordMatch && group.size() >= 1)) {
                continue;
            }

            group.sort(Comparator.comparing(Transaction::getTransactionDate));
            Transaction latest = group.get(group.size() - 1);
            String freq = inferFrequency(group);
            BigDecimal estMonthly = toMonthlyCost(latest.getAmount(), freq);
            LocalDate nextExpected = addFrequency(latest.getTransactionDate(), freq);

            Optional<Subscription> existingOpt = subscriptionRepository
                    .findByUserIdAndNameIgnoreCase(user.getId(), entry.getKey());

            Subscription sub = existingOpt.orElseGet(() -> {
                Subscription s = new Subscription();
                s.setUser(user);
                s.setName(entry.getKey());
                s.setStatus("DETECTED");
                return s;
            });

            // Preserve user's DISMISSED or CONFIRMED choice
            sub.setAmount(latest.getAmount());
            sub.setBillingFrequency(freq);
            sub.setEstimatedMonthlyCost(estMonthly);
            sub.setLastDetectedDate(latest.getTransactionDate());
            sub.setNextExpectedDate(nextExpected);
            subscriptionRepository.save(sub);
        }
    }

    private String extractMerchantKey(Transaction tx) {
        if (tx.getMerchant() != null && !tx.getMerchant().isBlank()) {
            return tx.getMerchant().trim();
        }
        if (tx.isRecurring() && tx.getDescription() != null && !tx.getDescription().isBlank()) {
            return tx.getDescription().trim();
        }
        return null;
    }

    private boolean hasRepeatedSimilarCharges(List<Transaction> group) {
        if (group.size() < 2) return false;
        long distinctDates = group.stream().map(Transaction::getTransactionDate).distinct().count();
        if (distinctDates < 2) return false;
        BigDecimal first = group.get(0).getAmount();
        if (first.compareTo(BigDecimal.ZERO) <= 0) return false;
        for (Transaction t : group) {
            BigDecimal diff = t.getAmount().subtract(first).abs();
            if (diff.divide(first, 4, RoundingMode.HALF_UP).doubleValue() > 0.15) {
                return false;
            }
        }
        return true;
    }

    private String inferFrequency(List<Transaction> sorted) {
        if (sorted.size() < 2) return "MONTHLY";
        long totalGap = ChronoUnit.DAYS.between(sorted.get(0).getTransactionDate(), sorted.get(sorted.size() - 1).getTransactionDate());
        double avgGap = (double) totalGap / (sorted.size() - 1);
        if (avgGap <= 10) return "WEEKLY";
        if (avgGap <= 45) return "MONTHLY";
        if (avgGap <= 120) return "QUARTERLY";
        return "YEARLY";
    }

    private BigDecimal toMonthlyCost(BigDecimal amount, String freq) {
        return switch (freq) {
            case "WEEKLY" -> amount.multiply(BigDecimal.valueOf(4.33)).setScale(2, RoundingMode.HALF_UP);
            case "QUARTERLY" -> amount.divide(BigDecimal.valueOf(3), 2, RoundingMode.HALF_UP);
            case "YEARLY" -> amount.divide(BigDecimal.valueOf(12), 2, RoundingMode.HALF_UP);
            default -> amount.setScale(2, RoundingMode.HALF_UP);
        };
    }

    private LocalDate addFrequency(LocalDate date, String freq) {
        return switch (freq) {
            case "WEEKLY" -> date.plusWeeks(1);
            case "QUARTERLY" -> date.plusMonths(3);
            case "YEARLY" -> date.plusYears(1);
            default -> date.plusMonths(1);
        };
    }

    private SubscriptionResponse toResponse(Subscription s) {
        return new SubscriptionResponse(
                s.getId(), s.getName(), s.getAmount(), s.getBillingFrequency(),
                s.getEstimatedMonthlyCost(), s.getLastDetectedDate(), s.getNextExpectedDate(), s.getStatus()
        );
    }
}
