package com.spendsense.service;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.spendsense.dto.ReceiptDtos.*;
import com.spendsense.dto.TransactionDtos.TransactionRequest;
import com.spendsense.dto.TransactionDtos.TransactionResponse;
import com.spendsense.entity.TransactionType;
import com.spendsense.exception.BadRequestException;
import com.spendsense.security.CurrentUserHelper;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.*;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

@Service
public class ReceiptScannerService {

    private static final Set<String> VALID_CATEGORIES = Set.of(
            "Food", "Travel", "Shopping", "Education", "Entertainment", "Healthcare", "Bills", "Other"
    );

    private final GeminiClient geminiClient;
    private final TransactionService transactionService;
    private final CurrentUserHelper currentUserHelper;
    private final ObjectMapper objectMapper;

    public ReceiptScannerService(
            GeminiClient geminiClient,
            TransactionService transactionService,
            CurrentUserHelper currentUserHelper,
            ObjectMapper objectMapper) {
        this.geminiClient = geminiClient;
        this.transactionService = transactionService;
        this.currentUserHelper = currentUserHelper;
        this.objectMapper = objectMapper;
    }

    public ReceiptScanResponse scanReceipt(MultipartFile file, String ocrText) {
        currentUserHelper.getAuthenticatedUser();

        byte[] imageBytes = null;
        String mimeType = null;
        if (file != null && !file.isEmpty()) {
            try {
                imageBytes = file.getBytes();
                mimeType = file.getContentType();
            } catch (IOException ex) {
                throw new BadRequestException("Could not read uploaded receipt image.");
            }
        }

        String cleanedOcr = ocrText != null ? ocrText.trim() : "";
        if ((imageBytes == null || imageBytes.length == 0) && cleanedOcr.isBlank()) {
            throw new BadRequestException("Please upload a receipt image or provide OCR text to analyze.");
        }

        // Try Gemini Vision / Text extraction first when configured
        if (geminiClient.isConfigured()) {
            Optional<ReceiptScanResponse> aiParsed = tryGeminiExtraction(imageBytes, mimeType, cleanedOcr);
            if (aiParsed.isPresent()) {
                return aiParsed.get();
            }
        }

        // Deterministic OCR text parser fallback (never auto-saves; flags uncertainty clearly)
        return parseFromOcrText(cleanedOcr);
    }

    public TransactionResponse confirmAndSave(ReceiptConfirmRequest request) {
        TransactionRequest txReq = new TransactionRequest(
                TransactionType.EXPENSE,
                request.categoryName(),
                request.amount(),
                request.merchant(),
                request.description() != null && !request.description().isBlank()
                        ? request.description()
                        : "Receipt from " + request.merchant(),
                request.transactionDate(),
                request.emotionTag(),
                false,
                true
        );
        return transactionService.create(txReq);
    }

    private Optional<ReceiptScanResponse> tryGeminiExtraction(byte[] imageBytes, String mimeType, String ocrText) {
        String prompt = """
                Extract expense details from this Indian receipt image and/or OCR text.
                Return ONLY a valid JSON object (no markdown fences) with these exact keys:
                {
                  "merchant": string or null,
                  "amount": number or null,
                  "date": "YYYY-MM-DD" or null,
                  "category": one of ["Food","Travel","Shopping","Education","Entertainment","Healthcare","Bills","Other"],
                  "confidence": "HIGH" | "MEDIUM" | "LOW",
                  "uncertain": boolean,
                  "uncertaintyReason": string or null
                }
                Do NOT invent values that are not visible in the receipt. If unsure, set uncertain=true and explain why.
                OCR Text:
                """ + (ocrText.isBlank() ? "(no OCR text provided; rely on image)" : ocrText);

        Optional<String> rawOpt = (imageBytes != null && imageBytes.length > 0)
                ? geminiClient.generateFromImageAndText(imageBytes, mimeType, prompt)
                : geminiClient.generateText("You are an accurate receipt parser.", prompt);

        if (rawOpt.isEmpty()) return Optional.empty();

        try {
            String jsonText = stripCodeFences(rawOpt.get());
            JsonNode node = objectMapper.readTree(jsonText);

            String merchant = node.path("merchant").isNull() ? null : node.path("merchant").asText(null);
            BigDecimal amount = node.path("amount").isNumber() ? node.path("amount").decimalValue() : null;
            LocalDate date = parseIsoDateOrNull(node.path("date").asText(null));
            String category = normalizeCategory(node.path("category").asText("Other"));
            String confidence = node.path("confidence").asText("MEDIUM");
            boolean uncertain = node.path("uncertain").asBoolean(amount == null || merchant == null);
            String reason = node.path("uncertaintyReason").isNull() ? null : node.path("uncertaintyReason").asText(null);

            if (amount == null || merchant == null || merchant.isBlank()) {
                uncertain = true;
                if (reason == null) {
                    reason = "Some fields could not be read clearly. Please verify before saving.";
                }
            }

            return Optional.of(new ReceiptScanResponse(
                    merchant, amount, date != null ? date : LocalDate.now(), category,
                    confidence, uncertain, reason, ocrText, "GEMINI_AI"
            ));
        } catch (Exception ex) {
            return Optional.empty();
        }
    }

    ReceiptScanResponse parseFromOcrText(String text) {
        if (text == null || text.isBlank()) {
            return new ReceiptScanResponse(
                    null, null, LocalDate.now(), "Other",
                    "LOW", true,
                    "No OCR text was extracted and Gemini Vision is not configured. Please enter details manually.",
                    "", "OCR_FALLBACK"
            );
        }

        String[] lines = text.split("\\r?\\n");
        String merchant = null;
        for (String line : lines) {
            String trimmed = line.trim();
            if (trimmed.length() >= 3 && trimmed.matches(".*[A-Za-z]{3,}.*")
                    && !trimmed.toLowerCase().contains("tax invoice")
                    && !trimmed.toLowerCase().contains("receipt")) {
                merchant = trimmed.length() > 80 ? trimmed.substring(0, 80) : trimmed;
                break;
            }
        }

        BigDecimal amount = extractTotalAmount(text);
        LocalDate date = extractDate(text);
        String category = guessCategory(text);

        List<String> missing = new ArrayList<>();
        if (merchant == null) missing.add("shop name");
        if (amount == null) missing.add("total amount");
        if (date == null) missing.add("receipt date");

        boolean uncertain = !missing.isEmpty();
        String confidence = missing.isEmpty() ? "MEDIUM" : "LOW";
        String reason = uncertain
                ? "Please review carefully — could not confidently detect: " + String.join(", ", missing) + "."
                : "Parsed from OCR text. Please confirm all values before saving.";

        return new ReceiptScanResponse(
                merchant,
                amount,
                date != null ? date : LocalDate.now(),
                category,
                confidence,
                uncertain,
                reason,
                text,
                "OCR_PARSER"
        );
    }

    private BigDecimal extractTotalAmount(String text) {
        Pattern totalPattern = Pattern.compile(
                "(?i)(?:grand\\s*total|net\\s*amount|total\\s*payable|amount\\s*due|total)\\s*[:\\-]?\\s*(?:rs\\.?|inr|₹)?\\s*([0-9,]+(?:\\.[0-9]{1,2})?)");
        Matcher m = totalPattern.matcher(text);
        BigDecimal lastTotal = null;
        while (m.find()) {
            try {
                lastTotal = new BigDecimal(m.group(1).replace(",", ""));
            } catch (NumberFormatException ignored) {}
        }
        if (lastTotal != null && lastTotal.compareTo(BigDecimal.ZERO) > 0) return lastTotal;

        Pattern currencyPattern = Pattern.compile("(?i)(?:₹|rs\\.?|inr)\\s*([0-9,]+(?:\\.[0-9]{1,2})?)");
        Matcher cm = currencyPattern.matcher(text);
        BigDecimal maxFound = null;
        while (cm.find()) {
            try {
                BigDecimal val = new BigDecimal(cm.group(1).replace(",", ""));
                if (maxFound == null || val.compareTo(maxFound) > 0) maxFound = val;
            } catch (NumberFormatException ignored) {}
        }
        return maxFound;
    }

    private LocalDate extractDate(String text) {
        List<Pattern> patterns = List.of(
                Pattern.compile("(\\d{4}-\\d{2}-\\d{2})"),
                Pattern.compile("(\\d{2}/\\d{2}/\\d{4})"),
                Pattern.compile("(\\d{2}-\\d{2}-\\d{4})")
        );
        List<DateTimeFormatter> formatters = List.of(
                DateTimeFormatter.ISO_LOCAL_DATE,
                DateTimeFormatter.ofPattern("dd/MM/yyyy"),
                DateTimeFormatter.ofPattern("dd-MM-yyyy")
        );
        for (int i = 0; i < patterns.size(); i++) {
            Matcher m = patterns.get(i).matcher(text);
            if (m.find()) {
                try {
                    return LocalDate.parse(m.group(1), formatters.get(i));
                } catch (Exception ignored) {}
            }
        }
        return null;
    }

    private String guessCategory(String text) {
        String lower = text.toLowerCase();
        if (containsAny(lower, "cafe", "coffee", "restaurant", "zomato", "swiggy", "food", "bakery", "hotel", "tea", "pizza", "biryani")) return "Food";
        if (containsAny(lower, "uber", "ola", "metro", "rail", "petrol", "fuel", "airlines", "bus", "ticket")) return "Travel";
        if (containsAny(lower, "pharmacy", "medical", "hospital", "clinic", "apollo", "medplus", "doctor")) return "Healthcare";
        if (containsAny(lower, "book", "tuition", "college", "university", "course", "stationery", "udemy")) return "Education";
        if (containsAny(lower, "electricity", "water", "broadband", "jio", "airtel", "recharge", "bill")) return "Bills";
        if (containsAny(lower, "movie", "pvr", "inox", "netflix", "spotify", "gaming", "cinema")) return "Entertainment";
        if (containsAny(lower, "mart", "amazon", "flipkart", "myntra", "mall", "store", "apparel")) return "Shopping";
        return "Other";
    }

    private boolean containsAny(String haystack, String... needles) {
        for (String n : needles) {
            if (haystack.contains(n)) return true;
        }
        return false;
    }

    private String normalizeCategory(String cat) {
        for (String valid : VALID_CATEGORIES) {
            if (valid.equalsIgnoreCase(cat)) return valid;
        }
        return "Other";
    }

    private LocalDate parseIsoDateOrNull(String val) {
        if (val == null || val.isBlank() || "null".equalsIgnoreCase(val)) return null;
        try {
            return LocalDate.parse(val.trim());
        } catch (Exception ex) {
            return null;
        }
    }

    private String stripCodeFences(String raw) {
        String s = raw.trim();
        if (s.startsWith("```")) {
            s = s.replaceFirst("^```[a-zA-Z]*\\s*", "");
            s = s.replaceFirst("```\\s*$", "");
        }
        return s.trim();
    }
}
