package com.platform.payment.gateway;

import com.platform.payment.dto.ChargeResponse;
import com.platform.payment.dto.PaymentIntentRequest;
import com.platform.payment.dto.PaymentIntentResponse;

public interface PaymentGateway {

    PaymentIntentResponse createPaymentIntent(PaymentIntentRequest request);

    ChargeResponse confirmPayment(String paymentIntentId);

    ChargeResponse refund(String paymentIntentId, String reason);

    String getType();
}
