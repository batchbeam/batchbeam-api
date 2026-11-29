package com.batchbeam.api.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties(prefix = "stripe")
public record StripeProperties(
        String secretKey,
        String monthlyPriceId,
        String yearlyPriceId
) {}
