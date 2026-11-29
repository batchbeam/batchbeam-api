package com.batchbeam.api.onboarding;

import com.batchbeam.api.IntegrationTest;
import com.batchbeam.api.TestContainersConfiguration;
import com.batchbeam.api.TestSecurityConfig;
import com.batchbeam.api.emailprovider.EmailProviderService;
import com.batchbeam.api.emailprovider.dto.VerifyKeyResponse;
import com.batchbeam.api.oauth.OAuthSessionStore;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockCookie;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.assertj.MockMvcTester;
import org.springframework.test.web.servlet.assertj.MvcTestResult;

import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.*;

@SpringBootTest
@AutoConfigureMockMvc
@Import({TestContainersConfiguration.class, TestSecurityConfig.class})
@ActiveProfiles("test")
class OnboardingControllerTest extends IntegrationTest {

    @Autowired
    private MockMvcTester mockMvc;

    @Autowired
    private OAuthSessionStore onboardingSessionStore;

    private static final AtomicInteger IP_COUNTER = new AtomicInteger();

    @MockitoBean
    private OnboardingService onboardingService;

    @MockitoBean
    private EmailProviderService emailProviderService;

    @Test
    void shouldReturnConnectSupabaseWhenNoCookiePresent() {
        // Given — no cookie

        // When
        var response = mockMvc.get()
                .uri("/api/v1/onboarding/status");

        // Then
        assertThat(response)
                .hasStatus(200)
                .bodyJson()
                .extractingPath("$.step")
                .asString()
                .isEqualTo("CONNECT_SUPABASE");
    }

    @Test
    void shouldReturnConfirmSchemaWhenSessionHasNoSchemaDetails() {
        // Given
        String sessionToken = createSession();

        // When
        var response = mockMvc.get()
                .uri("/api/v1/onboarding/status")
                .cookie(new MockCookie("onboarding_session", sessionToken));

        // Then
        assertThat(response)
                .hasStatus(200)
                .bodyJson()
                .extractingPath("$.step")
                .asString()
                .isEqualTo("CONFIRM_SCHEMA");
    }

    @Test
    void shouldReturnConnectResendWhenSchemaConfirmed() {
        // Given
        String sessionToken = createSessionWithSchemaConfirmed();

        // When
        var response = mockMvc.get()
                .uri("/api/v1/onboarding/status")
                .cookie(new MockCookie("onboarding_session", sessionToken));

        // Then
        assertThat(response)
                .hasStatus(200)
                .bodyJson()
                .extractingPath("$.step")
                .asString()
                .isEqualTo("CONNECT_RESEND");
    }

    @Test
    void shouldReturnConfirmAccountWhenSchemaConfirmedAndResendConnected() {
        // Given
        String sessionToken = createSessionWithSchemaConfirmed();
        OnboardingSession session = onboardingSessionStore.get(sessionToken);
        onboardingSessionStore.updateSession(sessionToken,
                session.withResendDetails(
                        new OnboardingSession.ResendDetails(
                                "encrypted-resend-key",
                                "test@example.com")));

        // When
        var response = mockMvc.get()
                .uri("/api/v1/onboarding/status")
                .cookie(new MockCookie("onboarding_session", sessionToken));

        // Then
        assertThat(response)
                .hasStatus(200)
                .bodyJson()
                .extractingPath("$.step")
                .asString()
                .isEqualTo("CONFIRM_ACCOUNT");
    }

    @Test
    void shouldReturnConnectSupabaseWhenSessionExpired() {
        // Given
        String sessionToken = createExpiredSession();

        // When
        var response = mockMvc.get()
                .uri("/api/v1/onboarding/status")
                .cookie(new MockCookie("onboarding_session", sessionToken));

        // Then
        assertThat(response)
                .hasStatus(200)
                .bodyJson()
                .extractingPath("$.step")
                .asString()
                .isEqualTo("CONNECT_SUPABASE");
    }

    @Test
    void shouldReturnConnectSupabaseWhenInvalidSessionToken() {
        // Given
        String fakeToken = "thisisaninvalidsessiontoken";

        // When
        var response = mockMvc.get()
                .uri("/api/v1/onboarding/status")
                .cookie(new MockCookie("onboarding_session", fakeToken));

        // Then
        assertThat(response)
                .hasStatus(200)
                .bodyJson()
                .extractingPath("$.step")
                .asString()
                .isEqualTo("CONNECT_SUPABASE");
    }

    @Test
    void shouldReturn401WhenSelectingColumnsWithNoSession() {
        // Given — no cookie

        // When
        var response = mockMvc.post()
                .uri("/api/v1/onboarding/schema/select-columns")
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"columnNames\":[\"plan\",\"full_name\"]}")
                .exchange();

        // Then
        assertThat(response).hasStatus(401);
    }

    @Test
    void shouldReturnDomainsWhenVerifyingResendKey() {
        // Given
        String sessionToken = createSession();
        when(emailProviderService.verifyKeyAndStore(sessionToken, "re_test"))
                .thenReturn(new VerifyKeyResponse(List.of("example.com")));

        // When
        var response = mockMvc.post()
                .uri("/api/v1/onboarding/email/provider/verify-key")
                .cookie(new MockCookie("onboarding_session", sessionToken))
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"apiKey\":\"re_test\"}")
                .exchange();

        // Then
        assertThat(response).hasStatus(200)
                .bodyJson().extractingPath("$.domains[0]").asString().isEqualTo("example.com");
    }

    @Test
    void shouldReturnDomainsFromSessionWhenListingResendDomains() {
        // Given
        String sessionToken = createSession();
        when(emailProviderService.listDomainsFromSession(sessionToken))
                .thenReturn(new VerifyKeyResponse(List.of("example.com")));

        // When
        var response = mockMvc.get()
                .uri("/api/v1/onboarding/email/provider/domains")
                .cookie(new MockCookie("onboarding_session", sessionToken))
                .exchange();

        // Then
        assertThat(response).hasStatus(200)
                .bodyJson().extractingPath("$.domains[0]").asString().isEqualTo("example.com");
    }

    @Test
    void shouldClearOnboardingCookieAfterAccountCreation() {
        // Given
        String sessionToken = createSession();
        when(onboardingService.completeOnboarding(eq(sessionToken), any())).thenReturn("session-token");

        // When
        var response = mockMvc.post()
                .uri("/api/v1/onboarding/complete")
                .header("Origin", "http://localhost:3000")
                .cookie(new MockCookie("onboarding_session", sessionToken))
                .exchange();

        // Then
        assertThat(response).hasStatus(204);
        assertThat(response.getResponse().getHeaders("Set-Cookie"))
                .anyMatch(cookie -> cookie.contains("onboarding_session=") && cookie.contains("Max-Age=0"));
    }

    @Test
    void shouldSetSessionCookieAfterAccountCreation() {
        // Given
        String sessionToken = createSession();
        when(onboardingService.completeOnboarding(eq(sessionToken), any())).thenReturn("session-token");

        // When
        var response = mockMvc.post()
                .uri("/api/v1/onboarding/complete")
                .header("Origin", "http://localhost:3000")
                .cookie(new MockCookie("onboarding_session", sessionToken))
                .exchange();

        // Then
        assertThat(response).hasStatus(204);
        assertThat(response.getResponse().getHeaders("Set-Cookie"))
                .anyMatch(cookie -> cookie.contains("bm_session=session-token"));
    }

    @Test
    void shouldInvalidateSessionAfterAccountCreation() {
        // Given
        String sessionToken = createSession();
        when(onboardingService.completeOnboarding(eq(sessionToken), any())).thenReturn("session-token");

        // When
        mockMvc.post()
                .uri("/api/v1/onboarding/complete")
                .header("Origin", "http://localhost:3000")
                .cookie(new MockCookie("onboarding_session", sessionToken))
                .exchange();

        // Then
        verify(onboardingService).completeOnboarding(eq(sessionToken), any());
    }

    @Test
    void shouldRefuseAVisitorWhoChecksOnboardingStatusTooOften() {
        // Given: one IP used up its 30 requests this minute
        String ip = uniqueIp();
        for (int i = 0; i < 30; i++) statusFrom(ip, null);

        // When
        var sameIp = statusFrom(ip, null);
        var otherIp = statusFrom(uniqueIp(), null);

        // Then
        assertThat(sameIp).hasStatus(429);
        assertThat(otherIp).hasStatus(200);
    }

    @Test
    void shouldNotResetTheLimitWhenTheVisitorForgesCfConnectingIp() {
        // Given: CF-Connecting-IP isn't trusted until the origin is closed to everything but Cloudflare
        String ip = uniqueIp();
        for (int i = 0; i < 30; i++) statusFrom(ip, uniqueIp());

        // When
        var response = statusFrom(ip, uniqueIp());

        // Then
        assertThat(response).hasStatus(429);
    }

    // Helpers
    /** Each test counts from its own IP, so the shared rate-limit buckets never carry over between tests. */
    private static String uniqueIp() {
        int n = IP_COUNTER.incrementAndGet();
        return "10.0." + (n / 256) + "." + (n % 256);
    }

    private MvcTestResult statusFrom(String ip, String cfConnectingIp) {
        var request = mockMvc.get().uri("/api/v1/onboarding/status").with(r -> {
            r.setRemoteAddr(ip);
            return r;
        });
        if (cfConnectingIp != null) request.header("CF-Connecting-IP", cfConnectingIp);
        return request.exchange();
    }

    private OnboardingSession.OnboardingSessionBuilder baseSession() {
        return OnboardingSession.builder()
                .projectRef("project-ref")
                .projectUrl("https://project-ref.supabase.co")
                .encryptedRolePassword("encrypted-role-password")
                .ownerEmail("test@example.com")
                .encryptedAccessToken("encrypted-access-token")
                .encryptedRefreshToken("encrypted-refresh-token")
                .tokenExpiresAt(Instant.now().plusSeconds(3600))
                .expiresAt(Instant.now().plus(Duration.ofMinutes(30)));
    }

    private String createSession() {
        return onboardingSessionStore.create(baseSession().build());
    }

    private String createSessionWithSchemaConfirmed() {
        return onboardingSessionStore.create(baseSession()
                .schemaDetails(new OnboardingSession.SchemaDetails("profiles", "public", "id", true))
                .confirmedColumnNames(List.of("plan", "full_name"))
                .emailTableConfirmed(true)
                .build());
    }

    private String createExpiredSession() {
        return onboardingSessionStore.create(baseSession()
                .expiresAt(Instant.now().minusSeconds(1))
                .build());
    }
}