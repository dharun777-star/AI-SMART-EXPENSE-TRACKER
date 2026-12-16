package com.spendsense.service;

import com.spendsense.dto.TransactionDtos.*;
import com.spendsense.entity.Category;
import com.spendsense.entity.Transaction;
import com.spendsense.entity.TransactionType;
import com.spendsense.entity.User;
import com.spendsense.exception.ResourceNotFoundException;
import com.spendsense.repository.CategoryRepository;
import com.spendsense.repository.TransactionRepository;
import com.spendsense.security.CurrentUserHelper;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.util.List;

@Service
public class TransactionService {

    private final TransactionRepository transactionRepository;
    private final CategoryRepository categoryRepository;
    private final CurrentUserHelper currentUserHelper;
    private final ApplicationEventPublisher eventPublisher;

    public TransactionService(
            TransactionRepository transactionRepository,
            CategoryRepository categoryRepository,
            CurrentUserHelper currentUserHelper,
            ApplicationEventPublisher eventPublisher) {
        this.transactionRepository = transactionRepository;
        this.categoryRepository = categoryRepository;
        this.currentUserHelper = currentUserHelper;
        this.eventPublisher = eventPublisher;
    }

    public List<TransactionResponse> list(
            TransactionType type,
            String category,
            LocalDate startDate,
            LocalDate endDate,
            String keyword) {
        User user = currentUserHelper.getAuthenticatedUser();
        String normalizedCategory = (category == null || category.isBlank()) ? null : category.trim();
        String normalizedKeyword = (keyword == null || keyword.isBlank()) ? null : keyword.trim();

        return transactionRepository
                .searchTransactions(user.getId(), type, normalizedCategory, startDate, endDate, normalizedKeyword)
                .stream()
                .map(this::toResponse)
                .toList();
    }

    public TransactionResponse getById(Long id) {
        User user = currentUserHelper.getAuthenticatedUser();
        Transaction tx = transactionRepository.findByIdAndUserId(id, user.getId())
                .orElseThrow(() -> new ResourceNotFoundException("Transaction not found."));
        return toResponse(tx);
    }

    @Transactional
    public TransactionResponse create(TransactionRequest request) {
        User user = currentUserHelper.getAuthenticatedUser();
        Transaction tx = new Transaction();
        tx.setUser(user);
        applyFields(tx, user.getId(), request);
        Transaction saved = transactionRepository.save(tx);
        eventPublisher.publishEvent(new TransactionChangedEvent(user.getId()));
        return toResponse(saved);
    }

    @Transactional
    public TransactionResponse update(Long id, TransactionRequest request) {
        User user = currentUserHelper.getAuthenticatedUser();
        Transaction tx = transactionRepository.findByIdAndUserId(id, user.getId())
                .orElseThrow(() -> new ResourceNotFoundException("Transaction not found."));
        applyFields(tx, user.getId(), request);
        Transaction saved = transactionRepository.save(tx);
        eventPublisher.publishEvent(new TransactionChangedEvent(user.getId()));
        return toResponse(saved);
    }

    @Transactional
    public void delete(Long id) {
        User user = currentUserHelper.getAuthenticatedUser();
        Transaction tx = transactionRepository.findByIdAndUserId(id, user.getId())
                .orElseThrow(() -> new ResourceNotFoundException("Transaction not found."));
        transactionRepository.delete(tx);
        eventPublisher.publishEvent(new TransactionChangedEvent(user.getId()));
    }

    private void applyFields(Transaction tx, Long userId, TransactionRequest req) {
        String catName = req.categoryName().trim();
        Category matchedCategory = categoryRepository.findByNameForUser(userId, catName).orElse(null);

        tx.setType(req.type());
        tx.setCategory(matchedCategory);
        tx.setCategoryName(matchedCategory != null ? matchedCategory.getName() : catName);
        tx.setAmount(req.amount());
        tx.setMerchant(req.merchant() != null ? req.merchant().trim() : null);
        tx.setDescription(req.description() != null ? req.description().trim() : null);
        tx.setTransactionDate(req.transactionDate());
        tx.setEmotionTag(req.type() == TransactionType.EXPENSE ? req.emotionTag() : null);
        tx.setRecurring(req.recurring());
        tx.setReceiptScanned(req.receiptScanned());
    }

    public TransactionResponse toResponse(Transaction t) {
        return new TransactionResponse(
                t.getId(),
                t.getType(),
                t.getCategoryName(),
                t.getAmount(),
                t.getMerchant(),
                t.getDescription(),
                t.getTransactionDate(),
                t.getEmotionTag(),
                t.isRecurring(),
                t.isReceiptScanned(),
                t.getCreatedAt()
        );
    }
}
