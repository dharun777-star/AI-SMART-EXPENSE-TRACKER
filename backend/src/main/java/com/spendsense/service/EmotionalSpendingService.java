package com.spendsense.service;

import com.spendsense.dto.InsightsDtos.*;
import com.spendsense.entity.EmotionTag;
import com.spendsense.entity.Transaction;
import com.spendsense.entity.TransactionType;
import com.spendsense.entity.User;
import com.spendsense.repository.TransactionRepository;
import com.spendsense.security.CurrentUserHelper;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.*;

@Service
public class EmotionalSpendingService {

    private final TransactionRepository transactionRepository;
    private final CurrentUserHelper currentUserHelper;

    public EmotionalSpendingService(
            TransactionRepository transactionRepository,
            CurrentUserHelper currentUserHelper) {
        this.transactionRepository = transactionRepository;
        this.currentUserHelper = currentUserHelper;
    }

    public EmotionalInsightsResponse analyze() {
        User user = currentUserHelper.getAuthenticatedUser();
        List<Transaction> taggedExpenses = transactionRepository
                .findByUserIdOrderByTransactionDateDescIdDesc(user.getId())
                .stream()
                .filter(t -> t.getType() == TransactionType.EXPENSE && t.getEmotionTag() != null)
                .toList();

        if (taggedExpenses.isEmpty()) {
            return new EmotionalInsightsResponse(
                    "No Tagged Purchases",
                    0,
                    BigDecimal.ZERO,
                    BigDecimal.ZERO,
                    "None",
                    "Adding a quick reason (Need, Want, Emergency, or Impulse) when logging expenses helps uncover gentle ways to save without feeling restricted.",
                    List.of()
            );
        }

        Map<EmotionTag, BigDecimal> totals = new EnumMap<>(EmotionTag.class);
        Map<EmotionTag, Long> counts = new EnumMap<>(EmotionTag.class);
        Map<String, BigDecimal> impulseCategories = new HashMap<>();
        BigDecimal grandTotal = BigDecimal.ZERO;

        for (Transaction t : taggedExpenses) {
            EmotionTag tag = t.getEmotionTag();
            totals.merge(tag, t.getAmount(), BigDecimal::add);
            counts.merge(tag, 1L, Long::sum);
            grandTotal = grandTotal.add(t.getAmount());
            if (tag == EmotionTag.IMPULSE) {
                impulseCategories.merge(t.getCategoryName(), t.getAmount(), BigDecimal::add);
            }
        }

        BigDecimal finalGrand = grandTotal;
        List<EmotionBreakdownItem> breakdown = totals.entrySet().stream()
                .sorted((a, b) -> b.getValue().compareTo(a.getValue()))
                .map(e -> {
                    double pct = finalGrand.compareTo(BigDecimal.ZERO) > 0
                            ? e.getValue().multiply(BigDecimal.valueOf(100)).divide(finalGrand, 1, RoundingMode.HALF_UP).doubleValue()
                            : 0.0;
                    return new EmotionBreakdownItem(e.getKey().name(), e.getValue(), counts.getOrDefault(e.getKey(), 0L), pct);
                })
                .toList();

        String dominant = breakdown.get(0).emotion();
        long impulseCount = counts.getOrDefault(EmotionTag.IMPULSE, 0L);
        BigDecimal impulseTotal = totals.getOrDefault(EmotionTag.IMPULSE, BigDecimal.ZERO);
        BigDecimal wantTotal = totals.getOrDefault(EmotionTag.WANT, BigDecimal.ZERO);
        BigDecimal unnecessaryTotal = impulseTotal.add(wantTotal);
        String topImpulseCat = impulseCategories.entrySet().stream()
                .max(Map.Entry.comparingByValue())
                .map(Map.Entry::getKey)
                .orElse("None");

        String supportiveMessage;
        if (impulseCount >= 3 || (grandTotal.compareTo(BigDecimal.ZERO) > 0
                && impulseTotal.divide(grandTotal, 2, RoundingMode.HALF_UP).doubleValue() > 0.25)) {
            supportiveMessage = String.format(
                    "You've noticed %d impulse purchases totaling ₹%s, mostly in %s. Totally normal! Trying a 24-hour pause or setting a small guilt-free 'fun budget' can protect your savings goals.",
                    impulseCount, impulseTotal.toPlainString(), topImpulseCat);
        } else if (impulseCount > 0) {
            supportiveMessage = String.format(
                    "Great self-awareness! Only %d impulse purchase(s) recorded (₹%s). Your spending leans thoughtfully toward planned needs and wants.",
                    impulseCount, impulseTotal.toPlainString());
        } else {
            supportiveMessage = "Awesome balance! None of your tagged expenses were impulse buys, keeping your discretionary spending intentional.";
        }

        return new EmotionalInsightsResponse(
                dominant, impulseCount, impulseTotal, unnecessaryTotal, topImpulseCat, supportiveMessage, breakdown
        );
    }
}
