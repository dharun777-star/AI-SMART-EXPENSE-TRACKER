package com.spendsense.dto;

import com.spendsense.entity.EmotionTag;
import jakarta.validation.constraints.*;
import java.math.BigDecimal;
import java.time.LocalDate;

public class ReceiptDtos {

    public record ReceiptScanResponse(
            String merchant,
            BigDecimal amount,
            LocalDate date,
            String category,
            String confidence,
            boolean uncertain,
            String uncertaintyReason,
            String rawText,
            String source
    ) {}

    public record ReceiptConfirmRequest(
            @NotBlank(message = "Merchant / shop name is required")
            @Size(max = 120)
            String merchant,

            @NotNull(message = "Amount is required")
            @DecimalMin(value = "0.01", message = "Amount must be greater than zero")
            BigDecimal amount,

            @NotNull(message = "Receipt date is required")
            LocalDate transactionDate,

            @NotBlank(message = "Category is required")
            String categoryName,

            @Size(max = 255)
            String description,

            EmotionTag emotionTag
    ) {}
}
