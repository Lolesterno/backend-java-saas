package com.platform.payment.gateway;

import com.platform.shared.error.UpstreamServiceException;

import com.platform.payment.dto.ChargeResponse;
import com.platform.payment.dto.PaymentIntentRequest;
import com.platform.payment.dto.PaymentIntentResponse;
import com.stripe.net.RequestOptions;
import com.stripe.exception.StripeException;
import com.stripe.model.PaymentIntent;
import com.stripe.model.Refund;
import com.stripe.param.PaymentIntentCreateParams;
import com.stripe.param.RefundCreateParams;
import lombok.extern.slf4j.Slf4j;

import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.UUID;

@Slf4j
public class StripeGateway implements PaymentGateway{

    private final RequestOptions options;

    public StripeGateway(String secretKey) {
        this.options = RequestOptions.builder().setApiKey(secretKey).build();
    }

    @Override
    public PaymentIntentResponse createPaymentIntent(PaymentIntentRequest request) {
        try {
            long amountInCents = request.amount()
                    .multiply(BigDecimal.valueOf(100))
                    .longValue();

            PaymentIntentCreateParams params = PaymentIntentCreateParams.builder()
                    .setAmount(amountInCents)
                    .setCurrency(request.currency().toLowerCase())
                    .setDescription(request.description())
                    .addPaymentMethodType("card")
                    .putMetadata("bookingId", request.bookingId() != null ? request.bookingId() : "")
                    .putMetadata("platform", "rental-platform")
                    .build();

            PaymentIntent intent = PaymentIntent.create(params, options);

            log.info("PaymentIntent created: {} - Amount: {} {}",
                    intent.getId(), request.amount(), request.currency());

            return new PaymentIntentResponse(
                    intent.getId(),
                    intent.getClientSecret(),
                    intent.getStatus(),
                    intent.getAmount(),
                    intent.getCurrency()
            );
        } catch (StripeException e) {
            log.error("Stripe createPaymentIntent error: {}", e.getMessage());
            throw new UpstreamServiceException("Failed to create payment intent", e);
        }
    }

    @Override
    public ChargeResponse confirmPayment(String paymentIntentId) {
        try {

            PaymentIntent intent = PaymentIntent.retrieve(paymentIntentId, options);

            String status = mapStripeStatus(intent.getStatus());
            String lastFour = null;
            String brand = null;

            if (intent.getPaymentMethod() != null) {
                try {
                    var pm = com.stripe.model.PaymentMethod.retrieve(intent.getPaymentMethod(), options);
                    if (pm.getCard() != null) {
                       lastFour = pm.getCard().getLast4();
                       brand = pm.getCard().getBrand().toUpperCase();
                    }
                } catch (Exception e) {
                    log.warn("Could not retrieve payment method details: {}", e.getMessage());
                }
            }

            BigDecimal amount = BigDecimal.valueOf(intent.getAmount())
                    .divide(BigDecimal.valueOf(100));

            return new ChargeResponse(
                    UUID.randomUUID(),
                    status,
                    amount,
                    intent.getCurrency().toUpperCase(),
                    lastFour,
                    brand,
                    intent.getStatus(),
                    intent.getStatus(),
                    intent.getId(),
                    OffsetDateTime.now()
            );

        } catch (Exception e) {
            log.error("Stripe confirmPayment error: {}", e.getMessage());
            throw new UpstreamServiceException("Failed to confirm payment", e);
        }
    }

    @Override
    public ChargeResponse refund(String paymentIntentId, String reason) {
        try {

            RefundCreateParams params = RefundCreateParams.builder()
                    .setPaymentIntent(paymentIntentId)
                    .setReason(RefundCreateParams.Reason.REQUESTED_BY_CUSTOMER)
                    .build();

            Refund refund = Refund.create(params, options);

            BigDecimal amount = BigDecimal.valueOf(refund.getAmount())
                    .divide(BigDecimal.valueOf(100));

            log.info("Refund created: {} for PaymentIntent: {}", refund.getId(), paymentIntentId);

            return new ChargeResponse(
                    UUID.randomUUID(),
                    "REVERSED",
                    amount,
                    refund.getCurrency().toUpperCase(),
                    null,
                    null,
                    refund.getStatus(),
                    "Refunded",
                    refund.getId(),
                    OffsetDateTime.now()
            );
        } catch (Exception e) {
            log.error("Stripe refund error: {}", e.getMessage());
            throw new UpstreamServiceException("Failed to refund payment", e);
        }
    }

    @Override
    public String getType() {
        return "STRIPE";
    }

    private String mapStripeStatus(String stripeStatus) {
        return switch (stripeStatus) {
            case "succeeded" -> "APPROVED";
            case "requires_payment_method", "canceled" -> "DECLINED";
            case "processing" -> "PENDING";
            default -> "PENDING";
        };
    }

}
