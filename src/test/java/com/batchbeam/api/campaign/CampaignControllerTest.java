package com.batchbeam.api.campaign;

import com.batchbeam.api.IntegrationTest;
import com.batchbeam.api.TestContainersConfiguration;
import com.batchbeam.api.TestSecurityConfig;
import com.batchbeam.api.campaign.dto.CreateCampaignRequest;
import com.batchbeam.common.account.Account;
import com.batchbeam.common.account.AccountRepository;
import com.batchbeam.common.session.SessionRepository;
import com.batchbeam.common.campaign.CampaignStatus;
import com.batchbeam.common.campaign.recipient.CampaignRecipient;
import com.batchbeam.common.campaign.recipient.CampaignRecipientRepository;
import com.batchbeam.common.campaign.recipient.RecipientStatus;
import com.batchbeam.common.outbox.OutboxEntryRepository;
import com.batchbeam.common.outbox.OutboxStatus;
import com.batchbeam.common.connection.Connection;
import com.batchbeam.common.connection.ConnectionRepository;
import com.batchbeam.api.support.CampaignTestFixtures;
import com.batchbeam.common.campaign.Campaign;
import com.batchbeam.common.campaign.CampaignRepository;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import com.batchbeam.common.campaign.filter.CampaignFilterRepository;
import com.batchbeam.common.campaign.filter.FilterOperator;
import com.batchbeam.common.campaign.filter.FilterSource;
import com.batchbeam.common.filterablecolumn.FilterableColumn;
import com.batchbeam.common.filterablecolumn.FilterableColumnRepository;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.data.domain.Pageable;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockCookie;
import org.springframework.test.web.servlet.assertj.MockMvcTester;
import org.springframework.test.web.servlet.assertj.MvcTestResult;
import com.batchbeam.api.common.SecurityUtil;
import tools.jackson.databind.ObjectMapper;

import java.util.UUID;

import static com.batchbeam.api.support.CampaignTestFixtures.TEST_SESSION_TOKEN;
import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest
@AutoConfigureMockMvc
@Import({TestContainersConfiguration.class, TestSecurityConfig.class})
class CampaignControllerTest extends IntegrationTest {

    @Autowired
    private MockMvcTester mockMvc;

    @Autowired
    private AccountRepository accountRepository;
    @Autowired
    private SessionRepository sessionRepository;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private CampaignRepository campaignRepository;
    @Autowired
    private CampaignRecipientRepository campaignRecipientRepository;
    @Autowired
    private OutboxEntryRepository outboxEntryRepository;
    @Autowired
    private ConnectionRepository connectionRepository;
    @Autowired
    private FilterableColumnRepository filterableColumnRepository;
    @Autowired
    private CampaignFilterRepository campaignFilterRepository;

    private Account account;
    private Connection connection;



    @BeforeEach
    void setUp() {
        account = accountRepository.save(CampaignTestFixtures.account().build());
        sessionRepository.save(CampaignTestFixtures.session(account.getId()).build());
        connection = connectionRepository.save(CampaignTestFixtures.connection(account.getId()).build());
    }

    @AfterEach
    void tearDown() {
        outboxEntryRepository.deleteAll();
        connectionRepository.deleteAll();
        accountRepository.deleteAll();
    }

    @Test
    void shouldReturn201WithCampaignOnCreate() throws Exception {
        // Given
        CreateCampaignRequest request = new CreateCampaignRequest("Newsletter", "Hello", "<p>Hi</p>", null, null, null, null);
        String requestBody = objectMapper.writeValueAsString(request);

        // When
        var response = authedPost("/api/v1/campaigns")
                .contentType(MediaType.APPLICATION_JSON)
                .content(requestBody)
                .exchange();

        // Then
        assertThat(response).hasStatus(201);
    }

    @Test
    void shouldCreateDraftWithEmptySubjectAndBody() throws Exception {
        // Given — what the dashboard's "New campaign" button sends
        CreateCampaignRequest request = new CreateCampaignRequest("Untitled campaign", "", "", null, null, null, null);

        // When
        var response = authedPost("/api/v1/campaigns")
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(request))
                .exchange();

        // Then
        assertThat(response).hasStatus(201);
    }

    @Test
    void shouldReturn404WhenCampaignDoesNotExist() {
        // Given
        UUID nonExistentId = UUID.randomUUID();

        // When
        var response = authedGet("/api/v1/campaigns/" + nonExistentId)
                .exchange();

        // Then
        assertThat(response).hasStatus(404);
    }

    @Test
    void shouldReturn204OnDelete() {
        // Given
        Campaign campaign = campaignRepository.save(
                CampaignTestFixtures.draftCampaign(account.getId(), connection.getId()).build());

        // When
        var response = authedDelete("/api/v1/campaigns/" + campaign.getId())
                .exchange();

        // Then
        assertThat(response).hasStatus(204);
    }

    @Test
    void shouldReturn401WhenNotAuthenticated() {
        // When
        var response = mockMvc.get()
                .uri("/api/v1/campaigns")
                .exchange();

        // Then
        assertThat(response).hasStatus(401);
    }

    @Test
    void shouldReturn202WhenRetryingFailedCampaign() {
        // Given
        Campaign campaign = campaignRepository.save(
                CampaignTestFixtures.draftCampaign(account.getId(), connection.getId())
                        .status(CampaignStatus.FAILED)
                        .build());

        // When
        var response = authedPost("/api/v1/campaigns/" + campaign.getId() + "/retry")
                .exchange();

        // Then
        assertThat(response).hasStatus(202);
    }


    @Test
    void shouldCreateRetryCampaignForFailedRecipientsOnlyWhenRetryingPartiallyFailedCampaign() {
        // Given
        Campaign campaign = campaignRepository.save(
                CampaignTestFixtures.draftCampaign(account.getId(), connection.getId())
                        .status(CampaignStatus.PARTIALLY_FAILED)
                        .build());
        campaignRecipientRepository.save(recipient(campaign, "failed-user", RecipientStatus.FAILED));
        campaignRecipientRepository.save(recipient(campaign, "delivered-user", RecipientStatus.DELIVERED));

        // When
        var response = authedPost("/api/v1/campaigns/" + campaign.getId() + "/recipients/retry-failed")
                .exchange();

        // Then
        assertThat(response).hasStatus(202);
        Campaign retry = campaignRepository.findByAccountId(account.getId()).stream()
                .filter(candidate -> !candidate.getId().equals(campaign.getId()))
                .findFirst()
                .orElseThrow();
        UUID retryCampaignId = retry.getId();
        assertThat(retry.getRetryOfCampaignId()).isEqualTo(campaign.getId());
        assertThat(retry.getStatus()).isEqualTo(CampaignStatus.SENDING);
        assertThat(retry.getRecipientCount()).isEqualTo(1);
        assertThat(campaignRecipientRepository.findByCampaignId(retryCampaignId, Pageable.unpaged()))
                .singleElement()
                .satisfies(copy -> {
                    assertThat(copy.getEmail()).isEqualTo("failed-user@example.com");
                    assertThat(copy.getStatus()).isEqualTo(RecipientStatus.QUEUED);
                    assertThat(outboxEntryRepository.findAll())
                            .filteredOn(entry -> entry.getCampaignRecipientId().equals(copy.getId()))
                            .singleElement()
                            .satisfies(entry -> assertThat(entry.getStatus()).isEqualTo(OutboxStatus.PENDING));
                });

        assertThat(campaignRepository.findById(campaign.getId()).orElseThrow().getStatus())
                .isEqualTo(CampaignStatus.PARTIALLY_FAILED);
        assertThat(campaignRecipientRepository.findByCampaignIdAndStatus(
                campaign.getId(), RecipientStatus.FAILED, Pageable.unpaged())).hasSize(1);

        assertThat(authedPost("/api/v1/campaigns/" + campaign.getId() + "/recipients/retry-failed")
                .exchange()).hasStatus(409);
    }

    @Test
    void shouldReturn409WhenRetryingPartiallyFailedCampaignWithoutFailedRecipients() {
        // Given
        Campaign campaign = campaignRepository.save(
                CampaignTestFixtures.draftCampaign(account.getId(), connection.getId())
                        .status(CampaignStatus.PARTIALLY_FAILED)
                        .build());

        // When
        var response = authedPost("/api/v1/campaigns/" + campaign.getId() + "/recipients/retry-failed")
                .exchange();

        // Then
        assertThat(response).hasStatus(409);
    }

    @Test
    void shouldReturn409WhenRetryingNonFailedCampaign() {
        // Given
        Campaign campaign = campaignRepository.save(
                CampaignTestFixtures.draftCampaign(account.getId(), connection.getId())
                        .status(CampaignStatus.PARTIALLY_FAILED)
                        .build());

        // When
        var response = authedPost("/api/v1/campaigns/" + campaign.getId() + "/retry")
                .exchange();

        // Then
        assertThat(response).hasStatus(409);
        assertThat(response).bodyJson()
                .extractingPath("$.error")
                .asString()
                .isEqualTo("Campaign is not in a retryable state");
    }

    @Test
    void shouldReturn409WhenRetryingPartiallyFailedOnWrongEndpoint() {
        // Given
        Campaign campaign = campaignRepository.save(
                CampaignTestFixtures.draftCampaign(account.getId(), connection.getId())
                        .status(CampaignStatus.FAILED)
                        .build());

        // When
        var response = authedPost("/api/v1/campaigns/" + campaign.getId() + "/recipients/retry-failed")
                .exchange();

        // Then
        assertThat(response).hasStatus(409);
        assertThat(response).bodyJson()
                .extractingPath("$.error")
                .asString()
                .isEqualTo("Campaign is not in a retryable state");
    }

    @Test
    void shouldReturnExcludedCampaignIdsInCampaignResponse() {
        // Given
        Campaign sentCampaign = campaignRepository.save(
                CampaignTestFixtures.draftCampaign(account.getId(), connection.getId())
                        .status(CampaignStatus.SENT).build());
        Campaign draft = campaignRepository.save(
                CampaignTestFixtures.draftCampaign(account.getId(), connection.getId())
                        .excludedCampaignId(sentCampaign.getId()).build());

        // When
        var response = authedGet("/api/v1/campaigns/" + draft.getId())
                .exchange();

        // Then
        assertThat(response).hasStatus(200);
        assertThat(response).bodyJson()
                .extractingPath("$.excludedCampaignId").asString()
                .isEqualTo(sentCampaign.getId().toString());
    }

    // Helpers
    private CampaignRecipient recipient(Campaign campaign, String userId, RecipientStatus status) {
        return CampaignRecipient.builder()
                .campaignId(campaign.getId())
                .externalUserId(userId)
                .email(userId + "@example.com")
                .status(status)
                .idempotencyKey(campaign.getId() + ":" + userId)
                .build();
    }
    @Test
    void shouldRejectBlankNameOnUpdateAndKeepTheOldOne() {
        // Given
        Campaign campaign = campaignRepository.save(
                CampaignTestFixtures.draftCampaign(account.getId(), connection.getId()).build());

        // When
        var response = authedPatch("/api/v1/campaigns/" + campaign.getId())
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"name\": \"   \"}")
                .exchange();

        // Then
        assertThat(response).hasStatus(400);
        assertThat(campaignRepository.findById(campaign.getId()).orElseThrow().getName()).isEqualTo(campaign.getName());
    }

    @Test
    void shouldUpdateAudienceWhenTheRequestLeavesTheNameOut() {
        // Given
        Campaign campaign = campaignRepository.save(
                CampaignTestFixtures.draftCampaign(account.getId(), connection.getId()).build());

        // When
        var response = authedPatch("/api/v1/campaigns/" + campaign.getId())
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"audienceMode\": \"all\", \"includedIds\": [], \"excludedIds\": []}")
                .exchange();

        // Then
        assertThat(response).hasStatusOk();
        assertThat(campaignRepository.findById(campaign.getId()).orElseThrow().getName()).isEqualTo(campaign.getName());
    }

    @Test
    void shouldSaveAudienceFilters() {
        // Given
        Campaign campaign = campaignRepository.save(
                CampaignTestFixtures.draftCampaign(account.getId(), connection.getId()).build());
        filterableColumnRepository.save(FilterableColumn.builder().connectionId(connection.getId()).columnName("created_at")
                .columnType("datetime").displayName("Created at").source(FilterSource.AUTH_METADATA).enabled(true)
                .cardinalityWarning(false).build());

        // When
        var response = authedPatch("/api/v1/campaigns/" + campaign.getId())
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                        {"audienceMode": "all", "includedIds": [], "excludedIds": [], "filterRootLogic": "AND",
                         "filters": [{"columnName": "created_at", "operator": "after", "filterValue": "2026-01-01",
                                      "source": "AUTH_METADATA"}]}
                        """)
                .exchange();

        // Then
        assertThat(response).hasStatusOk();
        assertThat(campaignFilterRepository.findByCampaignId(campaign.getId()))
                .singleElement().satisfies(f -> assertThat(f.getOperator()).isEqualTo(FilterOperator.AFTER));
    }

    @Test
    void shouldIgnoreFiltersWithoutAValue() {
        // Given
        Campaign campaign = campaignRepository.save(
                CampaignTestFixtures.draftCampaign(account.getId(), connection.getId()).build());
        filterableColumnRepository.save(FilterableColumn.builder().connectionId(connection.getId()).columnName("created_at")
                .columnType("datetime").displayName("Created at").source(FilterSource.AUTH_METADATA).enabled(true)
                .cardinalityWarning(false).build());

        // When
        var response = authedPatch("/api/v1/campaigns/" + campaign.getId())
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                        {"audienceMode": "all", "includedIds": [], "excludedIds": [], "filterRootLogic": "AND",
                         "filters": [{"columnName": "created_at", "operator": "after", "filterValue": "",
                                      "source": "AUTH_METADATA"},
                                     {"columnName": "created_at", "operator": "is_empty", "source": "AUTH_METADATA"}]}
                        """)
                .exchange();

        // Then
        assertThat(response).hasStatusOk();
        assertThat(campaignFilterRepository.findByCampaignId(campaign.getId()))
                .singleElement().satisfies(f -> assertThat(f.getOperator()).isEqualTo(FilterOperator.IS_EMPTY));
    }

    @Test
    void shouldRefuseTheEleventhTestSendWithinAnHour() {
        // Given: ten test sends already made (an unknown campaign answers 404, so no email goes out; attempts count)
        String uri = "/api/v1/campaigns/" + UUID.randomUUID() + "/test/send";
        for (int i = 0; i < 10; i++) testSend(authedPost(uri));

        // When
        var response = testSend(authedPost(uri));

        // Then
        assertThat(response).hasStatus(429);
        assertThat(response.getResponse().getHeader("Retry-After")).isNotBlank();
    }

    @Test
    void shouldCountTestSendsPerAccount() {
        // Given: one account used up its test sends, from the same IP the other account uses
        String uri = "/api/v1/campaigns/" + UUID.randomUUID() + "/test/send";
        for (int i = 0; i < 10; i++) testSend(authedPost(uri));
        Account other = accountRepository.save(CampaignTestFixtures.account().email("other@example.com").build());
        sessionRepository.save(CampaignTestFixtures.session(other.getId())
                .tokenHash(SecurityUtil.sha256("other-session-token")).build());

        // When
        var response = testSend(mockMvc.post().uri(uri).cookie(new MockCookie("bm_session", "other-session-token")));

        // Then: past the limit, the unknown campaign answers 404
        assertThat(response).hasStatus(404);
    }

    private MvcTestResult testSend(MockMvcTester.MockMvcRequestBuilder request) {
        return request.contentType(MediaType.APPLICATION_JSON).content("{}").exchange();
    }

    private MockMvcTester.MockMvcRequestBuilder authedGet(String uri) {
        return mockMvc.get().uri(uri).cookie(new MockCookie("bm_session", TEST_SESSION_TOKEN));
    }

    private MockMvcTester.MockMvcRequestBuilder authedPost(String uri) {
        return mockMvc.post().uri(uri).cookie(new MockCookie("bm_session", TEST_SESSION_TOKEN));
    }

    private MockMvcTester.MockMvcRequestBuilder authedPatch(String uri) {
        return mockMvc.patch().uri(uri).cookie(new MockCookie("bm_session", TEST_SESSION_TOKEN));
    }

    private MockMvcTester.MockMvcRequestBuilder authedDelete(String uri) {
        return mockMvc.delete().uri(uri).cookie(new MockCookie("bm_session", TEST_SESSION_TOKEN));
    }
}