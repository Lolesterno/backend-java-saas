package com.platform.billing.service;

import com.platform.shared.error.UpstreamServiceException;

import com.platform.shared.error.ConflictException;
import com.platform.shared.error.NotFoundException;

import com.platform.billing.config.StripeConfig;
import com.platform.billing.domain.Plan;
import com.platform.billing.domain.Subscription;
import com.platform.billing.domain.UsageRecord;
import com.platform.billing.dto.*;
import com.platform.billing.repository.PlanRepository;
import com.platform.billing.repository.SubscriptionRepository;
import com.platform.billing.repository.UsageRecordRepository;
import com.stripe.model.Customer;
import com.stripe.exception.StripeException;
import com.stripe.model.PaymentIntent;
import com.stripe.param.CustomerCreateParams;
import com.stripe.param.PaymentIntentCreateParams;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Map;
import java.util.UUID;

@Service
@RequiredArgsConstructor
@Slf4j
public class BillingService {

    private final PlanRepository planRepository;
    private final SubscriptionRepository subscriptionRepository;
    private final StripeConfig stripeConfig;
    private final StringRedisTemplate redisTemplate;

    private static final DateTimeFormatter PERIOD_FMT = DateTimeFormatter.ofPattern("yyyy-MM");

    // Planes

    public List<PlanResponse> listPlans() {
        return planRepository.findAllByActiveTrue().stream()
                .map(this::toPlanResponse).toList();
    }

    // Suscripcion actual

    public SubscriptionResponse getSubscription(UUID tenantId) {
        return subscriptionRepository.findByTenantId(tenantId)
                .map(this::toSubscriptionResponse)
                .orElseThrow(() -> new NotFoundException("Subscription not found for tenant: " + tenantId));
    }

    @Transactional
    public CheckoutResponse checkout(UUID tenantId, String tenantEmail, CheckoutRequest request) {
        Plan plan = planRepository.findByNameAndActiveTrue(request.planName())
                .orElseThrow(() -> new NotFoundException("Plan not found : " + request.planName()));

        if (plan.getPriceMonthly().compareTo(BigDecimal.ZERO) == 0) {
            throw new IllegalArgumentException("Cannot checkout free plan");
        }

        try {
            Subscription current = subscriptionRepository
                    .findByTenantIdAndStatus(tenantId, "ACTIVE").orElse(null);

            String customerId = current != null ? current.getStripeCustomerId() : null;

            if (customerId == null) {
                Customer customer = Customer.create(
                        CustomerCreateParams.builder()
                                .setEmail(tenantEmail)
                                .putMetadata("tenantId", tenantId.toString())
                                .build()
                );
                customerId = customer.getId();
                log.info("Created Stripe customer {} for tenant {}", customerId, tenantId);
            }

            long amountCents = amountInCents(plan);

            PaymentIntent intent = PaymentIntent.create(
                    PaymentIntentCreateParams.builder()
                            .setAmount(amountCents)
                            .setCurrency("usd")
                            .setCustomer(customerId)
                            .setDescription("Suscripcion plan " + plan.getDisplayName())
                            .addPaymentMethodType("card")
                            .putMetadata("tenantId", tenantId.toString())
                            .putMetadata("planName", plan.getName())
                            .build()
            );

            log.info("PaymentIntent {} created for tenant {} plan {}",
                    intent.getId(), tenantId, plan.getName());

            if (current != null && current.getStripeCustomerId() == null) {
                current.setStripeCustomerId(customerId);
                subscriptionRepository.save(current);
            }

            return new CheckoutResponse(
                    intent.getClientSecret(),
                    intent.getId(),
                    plan.getName(),
                    amountCents,
                    "usd",
                    stripeConfig.publicKey
            );
        } catch (Exception e) {
            log.error("Stripe checkout error: {}", e.getMessage());
            throw new UpstreamServiceException("Failed to create checkout", e);
        }
    }

    // Activar plan despues del pago
    @Transactional
    public SubscriptionResponse activatePlan(UUID tenantId, String paymentIntentId, String planName) {
        Plan plan = planRepository.findByNameAndActiveTrue(planName)
                .orElseThrow(() -> new NotFoundException("Plan not found: " + planName));

        Subscription subscription = subscriptionRepository
                .findByTenantIdAndStatus(tenantId, "ACTIVE")
                .orElseThrow(() -> new NotFoundException("No active subscription"));

        verifyPayment(paymentIntentId, tenantId, plan, subscription);

        return applyPlan(subscription, plan, paymentIntentId, tenantId);
    }

    /** Cambio de plan forzado por un admin de plataforma, sin pago (antes usaba /activate con un id falso). */
    @Transactional
    public SubscriptionResponse overridePlan(UUID tenantId, String planName) {
        Plan plan = planRepository.findByNameAndActiveTrue(planName)
                .orElseThrow(() -> new NotFoundException("Plan not found: " + planName));

        Subscription subscription = subscriptionRepository
                .findByTenantIdAndStatus(tenantId, "ACTIVE")
                .orElseThrow(() -> new NotFoundException("No active subscription"));

        log.info("Admin override for tenant {} -> {}", tenantId, planName);
        return applyPlan(subscription, plan, subscription.getStripePaymentIntentId(), tenantId);
    }

    private SubscriptionResponse applyPlan(Subscription subscription, Plan plan, String paymentIntentId, UUID tenantId) {
        String oldPlan = subscription.getPlan().getName();
        subscription.setPlan(plan);
        subscription.setStatus("ACTIVE");
        subscription.setCurrentPeriodStart(OffsetDateTime.now());
        subscription.setCurrentPeriodEnd(OffsetDateTime.now().plusMonths(1));
        subscription.setStripePaymentIntentId(paymentIntentId);
        subscriptionRepository.save(subscription);

        log.info("Plan activated for tenant {}: {} → {}", tenantId, oldPlan, plan.getName());

        publishPlanActivated(tenantId.toString(), plan.getName());

        return toSubscriptionResponse(subscription);
    }

    /**
     * Comprueba con Stripe que el PaymentIntent está pagado y corresponde a este tenant, a este plan y a su
     * importe, y que no se reutiliza un pago ya aplicado (BUG-BIL-01).
     */
    private void verifyPayment(String paymentIntentId, UUID tenantId, Plan plan, Subscription subscription) {
        if (paymentIntentId == null || !paymentIntentId.startsWith("pi_")) {
            throw new IllegalArgumentException("Invalid payment intent");
        }
        if (paymentIntentId.equals(subscription.getStripePaymentIntentId())) {
            throw new ConflictException("Payment already applied");
        }

        PaymentIntent intent;
        try {
            intent = PaymentIntent.retrieve(paymentIntentId);
        } catch (StripeException e) {
            log.error("Could not verify PaymentIntent {}: {}", paymentIntentId, e.getMessage());
            throw new UpstreamServiceException("Could not verify payment with Stripe", e);
        }

        Map<String, String> metadata = intent.getMetadata() != null ? intent.getMetadata() : Map.of();
        boolean matches = "succeeded".equals(intent.getStatus())
                && tenantId.toString().equals(metadata.get("tenantId"))
                && plan.getName().equals(metadata.get("planName"))
                && Long.valueOf(amountInCents(plan)).equals(intent.getAmount())
                && "usd".equalsIgnoreCase(intent.getCurrency());
        if (!matches) {
            log.warn("Rejected activation for tenant {} with PaymentIntent {} (status={})",
                    tenantId, paymentIntentId, intent.getStatus());
            throw new IllegalArgumentException("Payment is not valid for this plan");
        }

        // Un pago anterior a la última activación ya se consumió (o es de otra compra)
        if (intent.getCreated() != null && subscription.getCurrentPeriodStart() != null
                && intent.getCreated() < subscription.getCurrentPeriodStart().toEpochSecond()) {
            throw new ConflictException("Payment already applied");
        }
    }

    private static long amountInCents(Plan plan) {
        return plan.getPriceMonthly().multiply(BigDecimal.valueOf(100)).longValue();
    }

    public List<SubscriptionResponse> getAllSubscriptions() {
        return subscriptionRepository.findAll()
                .stream().map(this::toSubscriptionResponse).toList();
    }

    private void publishPlanActivated(String tenantId, String planName) {
        try {
            redisTemplate.opsForStream().add(
                    "stream:billing:events",
                    Map.of(
                            "eventType", "PLAN_ACTIVATED",
                            "tenantId", tenantId,
                            "planName", planName
                    )
            );
        } catch (Exception e) {
            log.error("Failed to publish billing event: {}", e.getMessage());
        }
    }

    private PlanResponse toPlanResponse(Plan p) {
        return new PlanResponse(p.getId(), p.getName(), p.getDisplayName(),
                p.getPriceMonthly(), p.getPriceYearly(), p.getMaxRequests(),
                p.getMaxMembers(), p.getMaxApiKeys(), p.getFeatures());
    }

    private SubscriptionResponse toSubscriptionResponse(Subscription s){
        return new SubscriptionResponse(
                s.getId(), s.getTenantId(),
                toPlanResponse(s.getPlan()),
                s.getStatus(),
                s.getCurrentPeriodStart(),
                s.getCurrentPeriodEnd(),
                s.getStripeCustomerId(),
                s.getStripePaymentIntentId()
        );
    }

}
