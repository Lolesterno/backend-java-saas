package com.platform.billing.service;

import com.platform.billing.config.StripeConfig;
import com.platform.billing.domain.Plan;
import com.platform.billing.domain.Subscription;
import com.platform.billing.domain.UsageRecord;
import com.platform.billing.dto.*;
import com.platform.billing.repository.PlanRepository;
import com.platform.billing.repository.SubscriptionRepository;
import com.platform.billing.repository.UsageRecordRepository;
import com.stripe.model.Customer;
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
                .orElseThrow(() -> new IllegalArgumentException("Subscription not found for tenant: " + tenantId));
    }

    @Transactional
    public CheckoutResponse checkout(UUID tenantId, String tenantEmail, CheckoutRequest request) {
        Plan plan = planRepository.findByNameAndActiveTrue(request.planName())
                .orElseThrow(() -> new IllegalArgumentException("Plan not found : " + request.planName()));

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

            long amountCents = plan.getPriceMonthly()
                    .multiply(BigDecimal.valueOf(100))
                    .longValue();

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
            throw new RuntimeException("Failed to create checkout: " + e.getMessage());
        }
    }

    // Activar plan despues del pago

    @Transactional
    public SubscriptionResponse activatePlan(UUID tenantId, String paymentIntentId, String planName) {
        Plan plan = planRepository.findByNameAndActiveTrue(planName)
                .orElseThrow(() -> new IllegalArgumentException("Plan not found: " + planName));

        Subscription subscription = subscriptionRepository
                .findByTenantIdAndStatus(tenantId, "ACTIVE")
                .orElseThrow(() -> new IllegalArgumentException("No active subscription"));

        String oldPlan = subscription.getPlan().getName();

        subscription.setPlan(plan);
        subscription.setStatus("ACTIVE");
        subscription.setCurrentPeriodStart(OffsetDateTime.now());
        subscription.setCurrentPeriodEnd(OffsetDateTime.now().plusMonths(1));
        subscription.setStripePaymentIntentId(paymentIntentId);
        subscriptionRepository.save(subscription);

        log.info("Plan activated for tenant {}: {} → {}", tenantId, oldPlan, planName);

        publishPlanActivated(tenantId.toString(), planName);

        return toSubscriptionResponse(subscription);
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
