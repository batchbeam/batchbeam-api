package com.batchbeam.api.emailprovider;

import com.batchbeam.api.campaign.CampaignInProgressValidator;
import com.batchbeam.api.common.exceptions.CampaignInProgressException;
import com.batchbeam.api.common.exceptions.InvalidOnboardingSessionException;
import com.batchbeam.api.config.EncryptionProperties;
import com.batchbeam.api.onboarding.OnboardingSession;
import com.batchbeam.api.oauth.OAuthSessionStore;
import com.batchbeam.api.resend.ResendClient;
import com.batchbeam.common.emailprovider.EmailProviderRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Captor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class EmailProviderServiceTest {

    @Mock
    private OAuthSessionStore onboardingSessionStore;

    @Mock
    private ResendClient resendClient;

    @Mock
    private EmailProviderRepository emailProviderRepository;

    @Mock
    private CampaignInProgressValidator campaignInProgressValidator;

    @Captor
    private ArgumentCaptor<OnboardingSession> sessionCaptor;

    private EmailProviderService emailProviderService;

    @BeforeEach
    void setUp() {
        emailProviderService = new EmailProviderService(
                onboardingSessionStore,
                resendClient,
                new EncryptionProperties("12345678901234567890123456789012"),
                emailProviderRepository,
                campaignInProgressValidator
        );
    }

    private OnboardingSession sessionWithSchemaConfirmed() {
        return OnboardingSession.builder()
                .ownerEmail("test@example.com")
                .encryptedAccessToken("encrypted-access")
                .encryptedRefreshToken("encrypted-refresh")
                .projectRef("project-ref")
                .projectUrl("https://project-ref.supabase.co")
                .encryptedRolePassword("encrypted-role-password")
                .tokenExpiresAt(Instant.now().plusSeconds(3600))
                .expiresAt(Instant.now().plusSeconds(1800))
                .schemaDetails(new OnboardingSession.SchemaDetails("profiles", "public", "id", true))
                .confirmedColumnNames(List.of("plan", "full_name"))
                .build();
    }

    @Test
    void shouldThrowWhenSessionTokenIsNull() {
        // Given / When / Then
        assertThatThrownBy(() -> emailProviderService.addEmailProvider(null, "re_validkey123", "hello@example.com"))
                .isInstanceOf(InvalidOnboardingSessionException.class);
    }

    @Test
    void shouldThrowWhenSchemaNotConfirmed() {
        // Given
        OnboardingSession session = OnboardingSession.builder()
                .ownerEmail("test@example.com")
                .encryptedAccessToken("encrypted-access")
                .encryptedRefreshToken("encrypted-refresh")
                .projectRef("project-ref")
                .projectUrl("https://project-ref.supabase.co")
                .encryptedRolePassword("encrypted-role-password")
                .tokenExpiresAt(Instant.now().plusSeconds(3600))
                .expiresAt(Instant.now().plusSeconds(1800))
                .build();
        when(onboardingSessionStore.get("token")).thenReturn(session);

        // When / Then
        assertThatThrownBy(() -> emailProviderService.addEmailProvider("token", "re_validkey123", "hello@example.com"))
                .isInstanceOf(InvalidOnboardingSessionException.class);
    }

    @Test
    void shouldUpdateSessionWithResendDetailsAfterValidation() {
        // Given
        when(onboardingSessionStore.get("token")).thenReturn(sessionWithSchemaConfirmed());
        doNothing().when(resendClient).validateApiKey(anyString());

        // When
        emailProviderService.addEmailProvider("token", "re_validkey123", "hello@example.com");

        // Then
        verify(onboardingSessionStore).updateSession(eq("token"), sessionCaptor.capture());
        assertThat(sessionCaptor.getValue().getResendDetails()).isNotNull();
        assertThat(sessionCaptor.getValue().getResendDetails().fromAddress()).isEqualTo("hello@example.com");
    }



    @Test
    void shouldNotSwapTheResendKeyOrSenderWhileACampaignIsInProgress() {
        // Given
        UUID accountId = UUID.randomUUID();
        doThrow(new CampaignInProgressException(UUID.randomUUID(), "Launch"))
                .when(campaignInProgressValidator).validateNoneInProgress(accountId);

        // When / Then
        assertThatThrownBy(() -> emailProviderService.reconfigure(accountId, "re_new", "Name", "new@example.com"))
                .isInstanceOf(CampaignInProgressException.class);
        assertThatThrownBy(() -> emailProviderService.updateSender(accountId, "Name", "new@example.com"))
                .isInstanceOf(CampaignInProgressException.class);
        verifyNoInteractions(resendClient, emailProviderRepository);
    }
}
