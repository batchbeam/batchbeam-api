package com.broadcastmail.api.config;

import com.broadcastmail.api.common.SecurityPaths;
import com.broadcastmail.api.common.exceptions.SecurityConfigurationException;
import com.broadcastmail.api.security.SessionAuthFilter;
import jakarta.servlet.DispatcherType;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.boot.web.servlet.FilterRegistrationBean;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.annotation.Order;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.UsernamePasswordAuthenticationFilter;
import org.springframework.security.web.csrf.CookieCsrfTokenRepository;
import org.springframework.web.cors.CorsConfigurationSource;

@Configuration
@EnableWebSecurity
public class SecurityConfig {

    @Bean
    public PasswordEncoder passwordEncoder() {
        return new BCryptPasswordEncoder(12);
    }

    /** SessionAuthFilter belongs only in the security chain below; without this Boot also adds it to the servlet chain. */
    @Bean
    public FilterRegistrationBean<SessionAuthFilter> sessionAuthFilterRegistration(SessionAuthFilter sessionAuthFilter) {
        FilterRegistrationBean<SessionAuthFilter> registration = new FilterRegistrationBean<>(sessionAuthFilter);
        registration.setEnabled(false);
        return registration;
    }

    @Bean
    @Order(1)
    public SecurityFilterChain publicFilterChain(HttpSecurity http, CorsConfigurationSource corsConfigurationSource) {
        try {
            http
                    .securityMatcher(SecurityPaths.publicPaths())
                    .cors(cors -> cors.configurationSource(corsConfigurationSource))
                    .csrf(AbstractHttpConfigurer::disable) // NOSONAR — public endpoints
                    .authorizeHttpRequests(auth -> auth
                            .anyRequest().permitAll());
            return http.build();
        } catch (Exception e) {
            throw new SecurityConfigurationException("Failed to configure public filter chain", e);
        }
    }

    @Bean
    @Order(2)
    @ConditionalOnMissingBean(name = "testFilterChain")
    public SecurityFilterChain authenticatedFilterChain(
            HttpSecurity http,
            SessionAuthFilter sessionAuthFilter,
            CorsConfigurationSource corsConfigurationSource,
            AppProperties appProperties) {
        try {
            // The frontend calls the API cross-origin, so its JS can only read XSRF-TOKEN if the cookie lives on the
            // shared parent domain; spa() makes Spring issue it on every request and accept the raw value as a header.
            CookieCsrfTokenRepository csrfTokenRepository = CookieCsrfTokenRepository.withHttpOnlyFalse(); // NOSONAR
            csrfTokenRepository.setCookieCustomizer(cookie -> cookie.domain(appProperties.frontend().cookieDomainOrNull()));
            http
                    .cors(cors -> cors.configurationSource(corsConfigurationSource))
                    .csrf(csrf -> csrf
                            .spa()
                            .csrfTokenRepository(csrfTokenRepository) // NOSONAR
                            .ignoringRequestMatchers("/api/v1/oauth/supabase/**")) // NOSONAR
                    .sessionManagement(session -> session
                            .sessionCreationPolicy(SessionCreationPolicy.STATELESS))
                    .authorizeHttpRequests(auth -> auth
                            .dispatcherTypeMatchers(DispatcherType.ERROR, DispatcherType.ASYNC).permitAll()
                            .anyRequest().authenticated())
                    .addFilterBefore(
                            sessionAuthFilter,
                            UsernamePasswordAuthenticationFilter.class);
            return http.build();
        } catch (Exception e) {
            throw new SecurityConfigurationException("Failed to configure authenticated filter chain", e);
        }
    }
}
