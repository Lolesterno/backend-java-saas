package com.platform.shared.security;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnClass;
import org.springframework.boot.autoconfigure.condition.ConditionalOnWebApplication;
import org.springframework.boot.web.servlet.FilterRegistrationBean;
import org.springframework.context.annotation.Bean;
import org.springframework.core.Ordered;

/**
 * Se activa sola en los servicios servlet que dependen de shared-lib (no en el gateway, que es reactivo).
 * Sin token y required=false (dev con start-all.sh): el filtro no se registra y se avisa en el log.
 * Con required=true: el servicio no arranca sin token.
 */
@AutoConfiguration
@ConditionalOnWebApplication(type = ConditionalOnWebApplication.Type.SERVLET)
@ConditionalOnClass(name = "org.springframework.web.filter.OncePerRequestFilter")
public class InternalTokenAutoConfiguration {

    private static final Logger log = LoggerFactory.getLogger(InternalTokenAutoConfiguration.class);

    @Bean
    public FilterRegistrationBean<InternalTokenFilter> internalTokenFilter(
            @Value("${" + InternalToken.PROPERTY + ":}") String token,
            @Value("${platform.security.internal-token-required:false}") boolean required
    ) {
        FilterRegistrationBean<InternalTokenFilter> registration = new FilterRegistrationBean<>(new InternalTokenFilter(token));
        registration.setOrder(Ordered.HIGHEST_PRECEDENCE);

        if (token == null || token.isBlank()) {
            if (required) {
                throw new IllegalStateException(InternalToken.PROPERTY + " is required (set INTERNAL_TOKEN");
            }
            log.warn("{} is not set: direct calls to this service are NOT authenticated (dev only)", InternalToken.PROPERTY);
        }
        return registration;
    }
}
