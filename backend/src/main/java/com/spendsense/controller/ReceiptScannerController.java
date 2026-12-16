package com.spendsense.controller;

import com.spendsense.dto.ReceiptDtos.*;
import com.spendsense.dto.TransactionDtos.TransactionResponse;
import com.spendsense.service.ReceiptScannerService;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

@RestController
@RequestMapping("/api/receipts")
public class ReceiptScannerController {

    private final ReceiptScannerService receiptScannerService;

    public ReceiptScannerController(ReceiptScannerService receiptScannerService) {
        this.receiptScannerService = receiptScannerService;
    }

    @PostMapping(value = "/scan", consumes = {MediaType.MULTIPART_FORM_DATA_VALUE})
    public ResponseEntity<ReceiptScanResponse> scanReceipt(
            @RequestPart(value = "file", required = false) MultipartFile file,
            @RequestParam(value = "ocrText", required = false) String ocrText) {
        return ResponseEntity.ok(receiptScannerService.scanReceipt(file, ocrText));
    }

    @PostMapping("/confirm")
    public ResponseEntity<TransactionResponse> confirmReceipt(@Valid @RequestBody ReceiptConfirmRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED).body(receiptScannerService.confirmAndSave(request));
    }
}
