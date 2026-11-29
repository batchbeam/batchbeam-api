package com.batchbeam.api.common;

import lombok.NoArgsConstructor;

import java.util.List;

@NoArgsConstructor(access = lombok.AccessLevel.PRIVATE)
public class SecurityPaths {

    private static final List<String> PUBLIC_PATHS = List.of(
            "/api/v1/auth/**",
            "/api/v1/oauth/**",
            "/api/v1/onboarding/**",
            "/api/v1/public/**",
            "/unsubscribe",
            "/actuator/health",
            "/webhooks/**"
//            ,"/swagger-ui/**",
//            "/v3/api-docs/**"`
    );

    public static String[] publicPaths() {
        return PUBLIC_PATHS.toArray(String[]::new);
    }
}
