package com.platform.billing.config;

import com.stripe.Stripe;
import jakarta.annotation.PostConstruct;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Configuration;

@Configuration
public class StripeConfig {

    @Value("${platform.stripe.secret-key}")
    private String secretKey;

    @PostConstruct
    public void init() {
        Stripe.apiKey = secretKey;
    }

    @Value("${platform.stripe.public-key}")
    public String publicKey;

//    @Value("${platform.stripe.webhook-secret:}")
//    public String webhookSecret;
}
