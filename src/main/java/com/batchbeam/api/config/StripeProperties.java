package com.batchbeam.api.config;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

@ConfigurationProperties(prefix = "stripe")
public record StripeProperties(
        String secretKey,
        String monthlyPriceId,
        String yearlyPriceId,
        @DefaultValue("false") boolean managedPaymentsEnabled
) {}
