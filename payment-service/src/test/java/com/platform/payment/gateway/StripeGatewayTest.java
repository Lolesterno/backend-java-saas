package com.platform.payment.gateway;

import com.platform.payment.dto.ChargeResponse;
import com.platform.payment.dto.PaymentIntentRequest;
import com.platform.payment.dto.PaymentIntentResponse;
import com.stripe.Stripe;
import com.stripe.exception.ApiConnectionException;
import com.stripe.model.PaymentIntent;
import com.stripe.model.PaymentMethod;
import com.stripe.model.Refund;
import com.stripe.param.PaymentIntentCreateParams;
import com.stripe.param.RefundCreateParams;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.mockito.ArgumentCaptor;
import org.mockito.MockedStatic;

import java.math.BigDecimal;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

/**
 * Las llamadas estáticas al SDK de Stripe se simulan con mockStatic: no hay tráfico de red.
 */
class StripeGatewayTest {

    private MockedStatic<PaymentIntent> intents;
    private MockedStatic<PaymentMethod> methods;
    private MockedStatic<Refund> refunds;
    private final StripeGateway gateway = new StripeGateway("sk_test_tenant");

    @BeforeEach
    void mockStripe() {
        intents = mockStatic(PaymentIntent.class);
        methods = mockStatic(PaymentMethod.class);
        refunds = mockStatic(Refund.class);
    }

    @AfterEach
    void close() {
        intents.close();
        methods.close();
        refunds.close();
        Stripe.apiKey = null;
    }

    private PaymentIntent intent(String status, long amount) {
        PaymentIntent intent = mock(PaymentIntent.class);
        when(intent.getId()).thenReturn("pi_1");
        when(intent.getStatus()).thenReturn(status);
        when(intent.getAmount()).thenReturn(amount);
        when(intent.getCurrency()).thenReturn("cop");
        when(intent.getClientSecret()).thenReturn("pi_1_secret");
        return intent;
    }

    @Test
    void getType() {
        assertThat(gateway.getType()).isEqualTo("STRIPE");
    }

    @Test
    void createPaymentIntent_convertsToCentsAndUsesTenantKey() {
        ArgumentCaptor<PaymentIntentCreateParams> params = ArgumentCaptor.forClass(PaymentIntentCreateParams.class);
        PaymentIntent created = intent("requires_payment_method", 15050L);
        intents.when(() -> PaymentIntent.create(params.capture())).thenReturn(created);

        PaymentIntentResponse response = gateway.createPaymentIntent(
                new PaymentIntentRequest(new BigDecimal("150.50"), "COP", "Reserva", "booking-1", null));

        assertThat(Stripe.apiKey).isEqualTo("sk_test_tenant");
        assertThat(params.getValue().getAmount()).isEqualTo(15050L);
        assertThat(params.getValue().getCurrency()).isEqualTo("cop");
        assertThat(params.getValue().getMetadata())
                .containsEntry("bookingId", "booking-1")
                .containsEntry("platform", "rental-platform");
        assertThat(response).isEqualTo(new PaymentIntentResponse("pi_1", "pi_1_secret",
                "requires_payment_method", 15050L, "cop"));
    }

    @Test
    void createPaymentIntent_withoutBooking_usesEmptyMetadata() {
        ArgumentCaptor<PaymentIntentCreateParams> params = ArgumentCaptor.forClass(PaymentIntentCreateParams.class);
        PaymentIntent created = intent("requires_payment_method", 100L);
        intents.when(() -> PaymentIntent.create(params.capture())).thenReturn(created);

        gateway.createPaymentIntent(new PaymentIntentRequest(BigDecimal.ONE, "usd", null, null, null));

        assertThat(params.getValue().getMetadata()).containsEntry("bookingId", "");
    }

    @Test
    void createPaymentIntent_stripeError_isWrapped() {
        intents.when(() -> PaymentIntent.create(any(PaymentIntentCreateParams.class)))
                .thenThrow(new ApiConnectionException("timeout"));

        assertThatThrownBy(() -> gateway.createPaymentIntent(
                new PaymentIntentRequest(BigDecimal.TEN, "usd", null, null, null)))
                .isInstanceOf(RuntimeException.class)
                .hasMessageContaining("Failed to create payment intent");
    }

    @ParameterizedTest
    @CsvSource({
            "succeeded, APPROVED",
            "requires_payment_method, DECLINED",
            "canceled, DECLINED",
            "processing, PENDING",
            "requires_action, PENDING"})
    void confirmPayment_mapsStripeStatus(String stripeStatus, String expected) {
        PaymentIntent retrieved = intent(stripeStatus, 2999L);
        intents.when(() -> PaymentIntent.retrieve("pi_1")).thenReturn(retrieved);

        ChargeResponse response = gateway.confirmPayment("pi_1");

        assertThat(response.status()).isEqualTo(expected);
        assertThat(response.amount()).isEqualByComparingTo("29.99");
        assertThat(response.currency()).isEqualTo("COP");
        assertThat(response.gatewayTransactionId()).isEqualTo("pi_1");
    }

    @Test
    void confirmPayment_includesCardDetails() {
        PaymentIntent retrieved = intent("succeeded", 1000L);
        when(retrieved.getPaymentMethod()).thenReturn("pm_1");
        intents.when(() -> PaymentIntent.retrieve("pi_1")).thenReturn(retrieved);
        PaymentMethod pm = mock(PaymentMethod.class);
        PaymentMethod.Card card = mock(PaymentMethod.Card.class);
        when(pm.getCard()).thenReturn(card);
        when(card.getLast4()).thenReturn("4242");
        when(card.getBrand()).thenReturn("visa");
        methods.when(() -> PaymentMethod.retrieve("pm_1")).thenReturn(pm);

        ChargeResponse response = gateway.confirmPayment("pi_1");

        assertThat(response.cardLastFour()).isEqualTo("4242");
        assertThat(response.cardBrand()).isEqualTo("VISA");
    }

    @Test
    void confirmPayment_cardLookupFailure_isTolerated() {
        PaymentIntent retrieved = intent("succeeded", 1000L);
        when(retrieved.getPaymentMethod()).thenReturn("pm_1");
        intents.when(() -> PaymentIntent.retrieve("pi_1")).thenReturn(retrieved);
        methods.when(() -> PaymentMethod.retrieve("pm_1")).thenThrow(new ApiConnectionException("x"));

        ChargeResponse response = gateway.confirmPayment("pi_1");

        assertThat(response.status()).isEqualTo("APPROVED");
        assertThat(response.cardLastFour()).isNull();
    }

    @Test
    void refund_returnsReversedCharge() {
        PaymentIntent retrieved = intent("succeeded", 5000L);
        intents.when(() -> PaymentIntent.retrieve("pi_1")).thenReturn(retrieved);
        Refund refund = mock(Refund.class);
        when(refund.getId()).thenReturn("re_1");
        when(refund.getAmount()).thenReturn(5000L);
        when(refund.getCurrency()).thenReturn("usd");
        when(refund.getStatus()).thenReturn("succeeded");
        ArgumentCaptor<RefundCreateParams> params = ArgumentCaptor.forClass(RefundCreateParams.class);
        refunds.when(() -> Refund.create(params.capture())).thenReturn(refund);

        ChargeResponse response = gateway.refund("pi_1", "requested_by_customer");

        assertThat(params.getValue().getPaymentIntent()).isEqualTo("pi_1");
        assertThat(response.status()).isEqualTo("REVERSED");
        assertThat(response.amount()).isEqualByComparingTo("50");
        assertThat(response.currency()).isEqualTo("USD");
        assertThat(response.gatewayTransactionId()).isEqualTo("re_1");
    }

    @Test
    void refund_stripeError_isWrapped() {
        intents.when(() -> PaymentIntent.retrieve("pi_1")).thenThrow(new ApiConnectionException("x"));

        assertThatThrownBy(() -> gateway.refund("pi_1", "fraudulent"))
                .isInstanceOf(RuntimeException.class)
                .hasMessageContaining("Failed to refund");
    }
}
