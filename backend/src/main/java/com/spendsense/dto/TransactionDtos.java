package com.spendsense.dto;

import com.spendsense.entity.EmotionTag;
import com.spendsense.entity.TransactionType;
import jakarta.validation.constraints.*;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;

public class TransactionDtos {

    public record TransactionRequest(
            @NotNull(message = "Transaction type is required")
            TransactionType type,

            @NotBlank(message = "Category is required")
            @Size(max = 60, message = "Category name is too long")
            String categoryName,

            @NotNull(message = "Amount is required")
            @DecimalMin(value = "0.01", message = "Amount must be greater than zero")
            BigDecimal amount,

            @Size(max = 120, message = "Merchant name is too long")
            String merchant,

            @Size(max = 255, message = "Description is too long")
            String description,

            @NotNull(message = "Transaction date is required")
            LocalDate transactionDate,

            EmotionTag emotionTag,

            boolean recurring,

            boolean receiptScanned
    ) {}

    public record TransactionResponse(
            Long id,
            TransactionType type,
            String categoryName,
            BigDecimal amount,
            String merchant,
            String description,
            LocalDate transactionDate,
            EmotionTag emotionTag,
            boolean recurring,
            boolean receiptScanned,
            LocalDateTime createdAt
    ) {}

    public record CategoryResponse(
            Long id,
            String name,
            String type,
            String icon,
            String color,
            boolean essential
    ) {}
}
