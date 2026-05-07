package com.platform.billing.service;

import com.platform.billing.domain.Plan;
import com.platform.billing.domain.Subscription;
import com.platform.billing.domain.UsageRecord;
import com.platform.billing.dto.*;
import com.platform.billing.repository.PlanRepository;
import com.platform.billing.repository.SubscriptionRepository;
import com.platform.billing.repository.UsageRecordRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.OffsetDateTime;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.UUID;

@Service
@RequiredArgsConstructor
public class BillingService {

    private final PlanRepository planRepository;
    private final SubscriptionRepository subscriptionRepository;
    private final UsageRecordRepository usageRecordRepository;

    private static final DateTimeFormatter PERIOD_FMT = DateTimeFormatter.ofPattern("yyyy-MM");

    public List<PlanResponse> listPlans() {
        return planRepository.findAllByActiveTrue().stream()
                .map(this::toPlanResponse).toList();
    }

    public SubscriptionResponse getSubscription(UUID tenantId) {
        return subscriptionRepository.findByTenantId(tenantId)
                .map(this::toSubscriptionResponse)
                .orElseThrow(() -> new IllegalArgumentException("Subscription not found for tenant: " + tenantId));
    }

    @Transactional
    public SubscriptionResponse create(CreateSubscriptionRequest request) {
        Plan plan = planRepository.findByName(request.planName())
                .orElseThrow(() -> new IllegalArgumentException("Plan not found: " + request.planName()));

        if (subscriptionRepository.findByTenantId(request.tenantId()).isPresent()) {
            throw new IllegalArgumentException("Tenant already has a subscription");
        }

        OffsetDateTime now = OffsetDateTime.now();
        Subscription subscription = Subscription.builder()
                .tenantId(request.tenantId())
                .plan(plan)
                .status("active")
                .currentPeriodStart(now)
                .currentPeriodEnd(now.plusMonths(1))
                .cancelAtPeriodEnd(false)
                .build();

        subscriptionRepository.save(subscription);
        return toSubscriptionResponse(subscription);
    }

    @Transactional
    public SubscriptionResponse updatePlan(UUID tenantId, UpdateSubscriptionRequest request) {
        Subscription subscription = subscriptionRepository.findByTenantId(tenantId)
                .orElseThrow(() -> new IllegalArgumentException("Subscription not found for tenant: " + tenantId));

        Plan plan = planRepository.findByName(request.planName())
                .orElseThrow(() -> new IllegalArgumentException("Plan not found: " + request.planName()));

        subscription.setPlan(plan);
        subscriptionRepository.save(subscription);
        return toSubscriptionResponse(subscription);
    }

    public UsageResponse getUsage(UUID tenantId) {
        String period = PERIOD_FMT.format(OffsetDateTime.now());
        Subscription subscription = subscriptionRepository.findByTenantId(tenantId)
                .orElseThrow(() -> new IllegalArgumentException("Subscription not found for tenant: " + tenantId));

        Long used = usageRecordRepository.sumUsage(tenantId, period, "requests");
        long requestsUsed = used != null ? used : 0L;
        long limit = subscription.getPlan().getMaxRequests();
        double percent = limit == -1 ? 0.0 : (double) requestsUsed / limit * 100;

        return new UsageResponse(tenantId, period, requestsUsed, limit, Math.round(percent * 100.0) / 100.0);
    }

    public List<UsageHistoryResponse> getUsageHistory(UUID tenantId) {
        String period = PERIOD_FMT.format(OffsetDateTime.now());
        return usageRecordRepository.findAllByTenantIdAndBillingPeriodOrderByRecordedAtDesc(tenantId, period)
                .stream().map(this::toUsageHistoryResponse).toList();
    }

    @Transactional
    public void recordUsage(UUID tenantId, String metric, long quantity) {
        String period = PERIOD_FMT.format(OffsetDateTime.now());
        UsageRecord record = UsageRecord.builder()
                .tenantId(tenantId)
                .metric(metric)
                .quantity(quantity)
                .billingPeriod(period)
                .build();
        usageRecordRepository.save(record);
    }

    private PlanResponse toPlanResponse(Plan p) {
        return new PlanResponse(p.getId(), p.getName(), p.getDisplayName(),
                p.getPriceMonthly(), p.getPriceYearly(), p.getMaxRequests(),
                p.getMaxMembers(), p.getMaxApiKeys(), p.getFeatures());
    }

    private SubscriptionResponse toSubscriptionResponse(Subscription s){
        return new SubscriptionResponse(s.getId(), s.getTenantId(),
                toPlanResponse(s.getPlan()), s.getStatus(),
                s.getCurrentPeriodStart(), s.getCurrentPeriodEnd(),
                s.isCancelAtPeriodEnd());
    }

    private UsageHistoryResponse toUsageHistoryResponse(UsageRecord u) {
        return new UsageHistoryResponse(u.getId(), u.getMetric(),
                u.getQuantity(), u.getBillingPeriod(), u.getRecordedAt());
    }

}
