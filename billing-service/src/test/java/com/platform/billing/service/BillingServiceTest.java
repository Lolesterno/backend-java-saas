package com.platform.billing.service;

import com.platform.shared.error.ConflictException;
import com.platform.shared.error.NotFoundException;
import com.platform.shared.error.UpstreamServiceException;

import com.platform.billing.config.StripeConfig;
import com.platform.billing.domain.Plan;
import com.platform.billing.domain.Subscription;
import com.platform.billing.dto.CheckoutRequest;
import com.platform.billing.dto.CheckoutResponse;
import com.platform.billing.dto.PlanResponse;
import com.platform.billing.dto.SubscriptionResponse;
import com.platform.billing.repository.PlanRepository;
import com.platform.billing.repository.SubscriptionRepository;
import com.stripe.exception.ApiConnectionException;
import com.stripe.model.Customer;
import com.stripe.model.PaymentIntent;
import com.stripe.param.CustomerCreateParams;
import com.stripe.param.PaymentIntentCreateParams;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.MockedStatic;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;
import org.springframework.data.redis.core.StreamOperations;
import org.springframework.data.redis.core.StringRedisTemplate;

import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.within;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class BillingServiceTest {

    @Mock PlanRepository planRepository;
    @Mock SubscriptionRepository subscriptionRepository;
    @Mock StringRedisTemplate redisTemplate;
    @Mock StreamOperations<String, Object, Object> streamOps;

    private BillingService billingService;
    private final UUID tenantId = UUID.randomUUID();

    @BeforeEach
    void setUp() {
        StripeConfig stripeConfig = new StripeConfig();
        stripeConfig.publicKey = "pk_test_123";
        billingService = new BillingService(planRepository, subscriptionRepository, stripeConfig, redisTemplate);
        when(redisTemplate.opsForStream()).thenReturn(streamOps);
    }

    private Plan plan(String name, String price) {
        return Plan.builder().id(UUID.randomUUID()).name(name).displayName(name.toUpperCase())
                .priceMonthly(new BigDecimal(price)).priceYearly(new BigDecimal(price).multiply(BigDecimal.TEN))
                .maxRequests(1000L).maxMembers(5).maxApiKeys(2).features(List.of("fleet")).active(true).build();
    }

    private Subscription subscription(Plan plan, String customerId) {
        return Subscription.builder().id(UUID.randomUUID()).tenantId(tenantId).plan(plan).status("ACTIVE")
                .currentPeriodStart(OffsetDateTime.now()).currentPeriodEnd(OffsetDateTime.now().plusYears(100))
                .stripeCustomerId(customerId).build();
    }

    @Nested
    class Queries {

        @Test
        void listPlans_mapsActivePlans() {
            when(planRepository.findAllByActiveTrue()).thenReturn(List.of(plan("free", "0"), plan("pro", "29.99")));

            List<PlanResponse> plans = billingService.listPlans();

            assertThat(plans).extracting(PlanResponse::name).containsExactly("free", "pro");
            assertThat(plans.get(1).features()).containsExactly("fleet");
        }

        @Test
        void getSubscription_found() {
            when(subscriptionRepository.findByTenantId(tenantId)).thenReturn(Optional.of(subscription(plan("free", "0"), null)));

            SubscriptionResponse response = billingService.getSubscription(tenantId);

            assertThat(response.tenantId()).isEqualTo(tenantId);
            assertThat(response.plan().name()).isEqualTo("free");
            assertThat(response.status()).isEqualTo("ACTIVE");
        }

        @Test
        void getSubscription_notFound() {
            when(subscriptionRepository.findByTenantId(tenantId)).thenReturn(Optional.empty());

            assertThatThrownBy(() -> billingService.getSubscription(tenantId))
                    .isInstanceOf(NotFoundException.class);
        }

        @Test
        void getAllSubscriptions_mapsAll() {
            when(subscriptionRepository.findAll()).thenReturn(List.of(subscription(plan("free", "0"), null)));

            assertThat(billingService.getAllSubscriptions()).hasSize(1);
        }
    }

    @Nested
    class Checkout {

        @Test
        void unknownPlan_isRejected() {
            when(planRepository.findByNameAndActiveTrue("gold")).thenReturn(Optional.empty());

            assertThatThrownBy(() -> billingService.checkout(tenantId, "a@b.com", new CheckoutRequest("gold", null, null)))
                    .isInstanceOf(NotFoundException.class)
                    .hasMessageContaining("Plan not found");
        }

        @Test
        void freePlan_isRejected() {
            when(planRepository.findByNameAndActiveTrue("free")).thenReturn(Optional.of(plan("free", "0.00")));

            assertThatThrownBy(() -> billingService.checkout(tenantId, "a@b.com", new CheckoutRequest("free", null, null)))
                    .isInstanceOf(IllegalArgumentException.class)
                    .hasMessageContaining("free plan");
        }

        @Test
        void newCustomer_isCreatedAndPaymentIntentInCents() {
            Plan pro = plan("pro", "29.99");
            Subscription current = subscription(plan("free", "0"), null);
            when(planRepository.findByNameAndActiveTrue("pro")).thenReturn(Optional.of(pro));
            when(subscriptionRepository.findByTenantIdAndStatus(tenantId, "ACTIVE")).thenReturn(Optional.of(current));

            Customer customer = mock(Customer.class);
            when(customer.getId()).thenReturn("cus_123");
            PaymentIntent intent = mock(PaymentIntent.class);
            when(intent.getId()).thenReturn("pi_123");
            when(intent.getClientSecret()).thenReturn("pi_123_secret");

            try (MockedStatic<Customer> customers = mockStatic(Customer.class);
                 MockedStatic<PaymentIntent> intents = mockStatic(PaymentIntent.class)) {
                customers.when(() -> Customer.create(any(CustomerCreateParams.class))).thenReturn(customer);
                ArgumentCaptor<PaymentIntentCreateParams> params = ArgumentCaptor.forClass(PaymentIntentCreateParams.class);
                intents.when(() -> PaymentIntent.create(params.capture())).thenReturn(intent);

                CheckoutResponse response = billingService.checkout(tenantId, "owner@acme.com",
                        new CheckoutRequest("pro", null, null));

                assertThat(response.amount()).isEqualTo(2999L);
                assertThat(response.currency()).isEqualTo("usd");
                assertThat(response.clientSecret()).isEqualTo("pi_123_secret");
                assertThat(response.paymentIntentId()).isEqualTo("pi_123");
                assertThat(response.publicKey()).isEqualTo("pk_test_123");
                assertThat(params.getValue().getAmount()).isEqualTo(2999L);
                assertThat(params.getValue().getCustomer()).isEqualTo("cus_123");
                assertThat(params.getValue().getMetadata())
                        .containsEntry("tenantId", tenantId.toString())
                        .containsEntry("planName", "pro");
            }

            assertThat(current.getStripeCustomerId()).isEqualTo("cus_123");
            verify(subscriptionRepository).save(current);
        }

        @Test
        void existingCustomer_isReused() {
            when(planRepository.findByNameAndActiveTrue("pro")).thenReturn(Optional.of(plan("pro", "10")));
            when(subscriptionRepository.findByTenantIdAndStatus(tenantId, "ACTIVE"))
                    .thenReturn(Optional.of(subscription(plan("free", "0"), "cus_existing")));
            PaymentIntent intent = mock(PaymentIntent.class);

            try (MockedStatic<Customer> customers = mockStatic(Customer.class);
                 MockedStatic<PaymentIntent> intents = mockStatic(PaymentIntent.class)) {
                intents.when(() -> PaymentIntent.create(any(PaymentIntentCreateParams.class))).thenReturn(intent);

                billingService.checkout(tenantId, "owner@acme.com", new CheckoutRequest("pro", null, null));

                customers.verifyNoInteractions();
            }
            verify(subscriptionRepository, never()).save(any());
        }

        @Test
        void stripeError_isWrapped() {
            when(planRepository.findByNameAndActiveTrue("pro")).thenReturn(Optional.of(plan("pro", "10")));
            when(subscriptionRepository.findByTenantIdAndStatus(any(), anyString()))
                    .thenReturn(Optional.of(subscription(plan("free", "0"), "cus_existing")));

            try (MockedStatic<PaymentIntent> intents = mockStatic(PaymentIntent.class)) {
                intents.when(() -> PaymentIntent.create(any(PaymentIntentCreateParams.class)))
                        .thenThrow(new ApiConnectionException("network"));

                assertThatThrownBy(() -> billingService.checkout(tenantId, "a@b.com", new CheckoutRequest("pro", null, null)))
                        .isInstanceOf(RuntimeException.class)
                        .hasMessageContaining("Failed to create checkout");
            }
        }
    }

    @Nested
    class Activate {

        private Plan pro;
        private Subscription current;

        @BeforeEach
        void setUp() {
            pro = plan("pro", "10");
            current = subscription(plan("free", "0"), "cus_1");
            current.setCurrentPeriodStart(OffsetDateTime.now().minusDays(30));
            when(planRepository.findByNameAndActiveTrue("pro")).thenReturn(Optional.of(pro));
            when(subscriptionRepository.findByTenantIdAndStatus(tenantId, "ACTIVE")).thenReturn(Optional.of(current));
        }

        private PaymentIntent intent(String status, UUID forTenant, String forPlan, long amount, String currency) {
            PaymentIntent intent = mock(PaymentIntent.class);
            when(intent.getStatus()).thenReturn(status);
            when(intent.getMetadata()).thenReturn(Map.of("tenantId", forTenant.toString(), "planName", forPlan));
            when(intent.getAmount()).thenReturn(amount);
            when(intent.getCurrency()).thenReturn(currency);
            when(intent.getCreated()).thenReturn(OffsetDateTime.now().minusMinutes(5).toEpochSecond());
            return intent;
        }

        private PaymentIntent paidIntent() {
            return intent("succeeded", tenantId, "pro", 1000L, "usd");
        }

        @Test
        void unknownPlan_isRejected() {
            when(planRepository.findByNameAndActiveTrue("gold")).thenReturn(Optional.empty());

            assertThatThrownBy(() -> billingService.activatePlan(tenantId, "pi_1", "gold"))
                    .isInstanceOf(NotFoundException.class);
        }

        @Test
        void withoutActiveSubscription_isRejected() {
            when(subscriptionRepository.findByTenantIdAndStatus(tenantId, "ACTIVE")).thenReturn(Optional.empty());

            assertThatThrownBy(() -> billingService.activatePlan(tenantId, "pi_1", "pro"))
                    .isInstanceOf(NotFoundException.class)
                    .hasMessageContaining("No active subscription");
        }

        @Test
        void verifiedPayment_upgradesPlanForOneMonthAndPublishesEvent() {
            PaymentIntent paid = paidIntent();
            try (MockedStatic<PaymentIntent> intents = mockStatic(PaymentIntent.class)) {
                intents.when(() -> PaymentIntent.retrieve("pi_1")).thenReturn(paid);

                SubscriptionResponse response = billingService.activatePlan(tenantId, "pi_1", "pro");

                assertThat(response.plan().name()).isEqualTo("pro");
                assertThat(response.stripePaymentIntentId()).isEqualTo("pi_1");
            }
            assertThat(current.getCurrentPeriodEnd())
                    .isCloseTo(OffsetDateTime.now().plusMonths(1), within(5, java.time.temporal.ChronoUnit.SECONDS));
            verify(subscriptionRepository).save(current);
            verify(streamOps).add(eq("stream:billing:events"), eq(Map.of(
                    "eventType", "PLAN_ACTIVATED", "tenantId", tenantId.toString(), "planName", "pro")));
        }

        @Test
        void redisFailure_doesNotBreakActivation() {
            PaymentIntent paid = paidIntent();
            when(streamOps.add(anyString(), any(Map.class))).thenThrow(new RuntimeException("redis down"));
            try (MockedStatic<PaymentIntent> intents = mockStatic(PaymentIntent.class)) {
                intents.when(() -> PaymentIntent.retrieve("pi_1")).thenReturn(paid);

                assertThat(billingService.activatePlan(tenantId, "pi_1", "pro").plan().name()).isEqualTo("pro");
            }
        }

        @Test
        @DisplayName("BUG-BIL-01 corregido: un PaymentIntent sin pagar no activa el plan")
        void unpaidPaymentIntent_isRejected() {
            PaymentIntent unpaid = intent("requires_payment_method", tenantId, "pro", 1000L, "usd");
            assertRejected(unpaid, "pi_fake");
        }

        @Test
        void paymentOfAnotherTenant_isRejected() {
            assertRejected(intent("succeeded", UUID.randomUUID(), "pro", 1000L, "usd"), "pi_1");
        }

        @Test
        void paymentForCheaperPlan_isRejected() {
            assertRejected(intent("succeeded", tenantId, "basic", 1000L, "usd"), "pi_1");
        }

        @Test
        void wrongAmountOrCurrency_isRejected() {
            assertRejected(intent("succeeded", tenantId, "pro", 1L, "usd"), "pi_1");
            assertRejected(intent("succeeded", tenantId, "pro", 1000L, "cop"), "pi_1");
        }

        @Test
        void paymentOlderThanCurrentPeriod_isRejected() {
            PaymentIntent old = paidIntent();
            when(old.getCreated()).thenReturn(current.getCurrentPeriodStart().minusDays(1).toEpochSecond());
            assertRejected(old, "pi_old", ConflictException.class);
        }

        @Test
        void sameIntentAsCurrentSubscription_isRejectedWithoutCallingStripe() {
            current.setStripePaymentIntentId("pi_used");
            try (MockedStatic<PaymentIntent> intents = mockStatic(PaymentIntent.class)) {
                assertThatThrownBy(() -> billingService.activatePlan(tenantId, "pi_used", "pro"))
                        .isInstanceOf(ConflictException.class)
                        .hasMessageContaining("already applied");
                intents.verifyNoInteractions();
            }
        }

        @Test
        void malformedIntentId_isRejected() {
            assertThatThrownBy(() -> billingService.activatePlan(tenantId, "admin-override", "pro"))
                    .isInstanceOf(IllegalArgumentException.class);
            verify(subscriptionRepository, never()).save(any());
        }

        @Test
        void stripeUnavailable_failsWithoutActivating() {
            try (MockedStatic<PaymentIntent> intents = mockStatic(PaymentIntent.class)) {
                intents.when(() -> PaymentIntent.retrieve("pi_1")).thenThrow(new ApiConnectionException("down"));

                assertThatThrownBy(() -> billingService.activatePlan(tenantId, "pi_1", "pro"))
                        .isInstanceOf(UpstreamServiceException.class);
            }
            verify(subscriptionRepository, never()).save(any());
        }

        @Test
        void adminOverride_changesPlanWithoutStripe() {
            current.setStripePaymentIntentId("pi_prev");
            try (MockedStatic<PaymentIntent> intents = mockStatic(PaymentIntent.class)) {
                SubscriptionResponse response = billingService.overridePlan(tenantId, "pro");

                assertThat(response.plan().name()).isEqualTo("pro");
                assertThat(response.stripePaymentIntentId()).isEqualTo("pi_prev");
                intents.verifyNoInteractions();
            }
        }

        private void assertRejected(PaymentIntent intent, String id) {
            assertRejected(intent, id, IllegalArgumentException.class);
        }

        private void assertRejected(PaymentIntent intent, String id, Class<? extends Throwable> expected) {
            try (MockedStatic<PaymentIntent> intents = mockStatic(PaymentIntent.class)) {
                intents.when(() -> PaymentIntent.retrieve(id)).thenReturn(intent);

                assertThatThrownBy(() -> billingService.activatePlan(tenantId, id, "pro"))
                        .isInstanceOf(expected);
            }
            assertThat(current.getPlan().getName()).isEqualTo("free");
            verify(subscriptionRepository, never()).save(any());
        }
    }
}
