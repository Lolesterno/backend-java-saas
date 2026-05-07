package com.platform.payment.service;

import com.platform.payment.config.TenantContext;
import com.platform.payment.domain.CardVault;
import com.platform.payment.dto.TokenizeRequest;
import com.platform.payment.dto.TokenizeResponse;
import com.platform.payment.repository.CardVaultRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.util.Base64;
import java.util.UUID;

@Slf4j
@Service
@RequiredArgsConstructor
public class CardService {

    private final CardVaultRepository cardVaultRepository;
    private final EncryptionService encryptionService;

    @Transactional
    public TokenizeResponse tokenize(TokenizeRequest request) {
        UUID tenantId = UUID.fromString(TenantContext.getTenantId());

        if (!isValidLuhn(request.cardNumber())) {
            throw new IllegalArgumentException("Invalid card number");
        }

        if (isExpired(request.expiryMonth(), request.expiryYear())) {
            throw new IllegalArgumentException("Card is expired");
        }

        String lastFour = request.cardNumber().substring(request.cardNumber().length() - 4);
        String brand = detectBrand(request.cardNumber());
        String cardHash = hash(request.cardHolder() + request.expiryMonth() + request.expiryYear());

        return cardVaultRepository.findByCardHashAndTenantId(cardHash, tenantId)
                .map(existing -> new TokenizeResponse(
                        existing.getToken(), existing.getLastFour(),
                        existing.getBrand(), existing.getExpiryMonth(),
                        existing.getExpiryYear(), existing.getCardHolder()
                ))
                .orElseGet(() -> {
                    String encryptedPan = encryptionService.encrypt(request.cardNumber(), tenantId);
                    String token = "tok_" + generateToken();

                    CardVault vault = CardVault.builder()
                            .token(token)
                            .tenantId(tenantId)
                            .cardHash(cardHash)
                            .encryptedPan(encryptedPan)
                            .lastFour(lastFour)
                            .brand(brand)
                            .expiryMonth(request.expiryMonth())
                            .expiryYear(request.expiryYear())
                            .cardHolder(request.cardHolder())
                            .build();

                    cardVaultRepository.save(vault);
                    log.info("Card tokenized for tenant {}: **** **** **** {}", tenantId, lastFour);

                    return new TokenizeResponse(token, lastFour, brand, request.expiryMonth(), request.expiryYear(), request.cardHolder());
                });
    }

    public boolean isValidLuhn(String cardNumber) {
        String digits = cardNumber.replaceAll("\\s", "");
        if (!digits.matches("\\d+")) return false;

        int sum = 0;
        boolean alternate = false;

        for (int i = digits.length() - 1; i >= 0; i--) {
            int n = Integer.parseInt(String.valueOf(digits.charAt(i)));
            if (alternate) {
                n *= 2;
                if (n > 9) n-= 9;
            }
            sum += n;
            alternate = !alternate;
        }
        return sum % 10 == 0;
    }

    public String detectBrand(String cardNumber) {
        String number = cardNumber.replaceAll("\\s", "");
        if (number.startsWith("4")) return "VISA";
        if (number.startsWith("5") || number.startsWith("2")) return "MASTERCARD";
        if (number.startsWith("34") || number.startsWith("37")) return "AMEX";
        if (number.startsWith("6")) return "DISCOVER";
        return "UNKNOWN";
    }

    private boolean isExpired(String month, String year) {
        int currentYear = java.time.LocalDate.now().getYear();
        int currentMonth = java.time.LocalDate.now().getMonthValue();
        int expYear = Integer.parseInt(year);
        int expMonth = Integer.parseInt(month);
        return expYear < currentYear || (expYear == currentYear && expMonth < currentMonth);
    }

    private String generateToken(){
        byte[] bytes = new byte[16];
        new SecureRandom().nextBytes(bytes);
        return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
    }

    private String hash(String value) {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            return Base64.getEncoder().encodeToString(
                    digest.digest(value.getBytes(StandardCharsets.UTF_8))
            );
        } catch (Exception e) {
    throw  new RuntimeException("Hash failed", e);
        }
    }

}
