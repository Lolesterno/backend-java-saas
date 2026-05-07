package com.platform.payment.controller;

import com.platform.payment.config.TenantContext;
import com.platform.payment.dto.*;
import com.platform.payment.service.CardService;
import com.platform.payment.service.PaymentProcessor;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.ResponseEntity;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.web.bind.annotation.*;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;

@Slf4j
@RestController
@RequestMapping("/payments")
@RequiredArgsConstructor
public class PaymentController {

    private final CardService cardService;
    private final PaymentProcessor paymentProcessor;
    private final JdbcTemplate jdbcTemplate;

    @PostMapping("/tokenize")
    public ResponseEntity<TokenizeResponse> tokenize(
            @Valid @RequestBody TokenizeRequest request
            ){
        return ResponseEntity.ok(cardService.tokenize(request));
    }

    @PostMapping("/charge")
    public ResponseEntity<ChargeResponse> charge(
            @Valid @RequestBody ChargeRequest request
            ){
        return ResponseEntity.ok(paymentProcessor.charge(request));
    }

    @GetMapping("/transactions")
    public ResponseEntity<List<TransactionResponse>> transactions(){
        String schema = TenantContext.getSchema();
        List<TransactionResponse> txs = jdbcTemplate.query(
                "SELECT id, amount, currency, status, card_last_four, card_brand, " +
                        "response_code, response_message, description, created_at " +
                        "FROM " + schema + ".transactions ORDER BY created_at DESC LIMIT 50",
                (rs, row) -> new TransactionResponse(
                        UUID.fromString(rs.getString("id")),
                        rs.getBigDecimal("amount"),
                        rs.getString("currency"),
                        rs.getString("status"),
                        rs.getString("card_last_four"),
                        rs.getString("card_brand"),
                        rs.getString("response_code"),
                        rs.getString("response_message"),
                        rs.getString("description"),
                        rs.getObject("created_at", OffsetDateTime.class)
                )
        );
        return ResponseEntity.ok(txs);
    }

    @PostMapping("/reverse/{transactionId}")
    public ResponseEntity<Void> reverse(@PathVariable UUID transactionId){
        String schema =TenantContext.getSchema();
        int updated = jdbcTemplate.update(
                "UPDATE " + schema + ".transactions SET status = 'REVERSED', updated_at = NOW() " +
                        "WHERE id = ? AND status = 'APPROVED'",
                transactionId
        );

        if (updated == 0) {
            return ResponseEntity.badRequest().build();
        }
        return ResponseEntity.noContent().build();
    }

}
