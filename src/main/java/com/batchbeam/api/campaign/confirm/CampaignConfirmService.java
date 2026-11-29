package com.batchbeam.api.campaign.confirm;

import com.batchbeam.api.account.plan.PlanFacade;
import com.batchbeam.api.campaign.sse.CampaignStatusNotifier;
import com.batchbeam.api.campaign.CampaignService;
import com.batchbeam.api.campaign.RecipientPreviewService;
import com.batchbeam.api.campaign.filter.CampaignFilterValidator;
import com.batchbeam.api.common.exceptions.AccountNotFoundException;
import com.batchbeam.api.common.exceptions.CampaignContentMissingException;
import com.batchbeam.api.common.exceptions.CampaignNotEditableException;
import com.batchbeam.api.common.exceptions.CampaignNotFoundException;
import com.batchbeam.api.common.exceptions.CampaignNotRetryableException;
import com.batchbeam.api.common.exceptions.ConnectionNotFoundException;
import com.batchbeam.api.common.exceptions.InvalidCampaignFilterException;
import com.batchbeam.api.common.exceptions.ResendDailyLimitActiveException;
import com.batchbeam.common.account.Account;
import com.batchbeam.common.account.AccountRepository;
import com.batchbeam.common.account.plan.PlanFeature;
import com.batchbeam.common.campaign.filter.CampaignFilter;
import com.batchbeam.common.campaign.filter.CampaignFilterRepository;
import com.batchbeam.common.connection.ConnectionRepository;
import com.batchbeam.common.campaign.Campaign;
import com.batchbeam.common.campaign.CampaignRetryRepository;
import com.batchbeam.common.campaign.CampaignRepository;
import com.batchbeam.common.campaign.CampaignStatus;
import jakarta.transaction.Transactional;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.util.EnumSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

@Service
@RequiredArgsConstructor
public class CampaignConfirmService {

    private final CampaignService campaignService;
    private final CampaignRepository campaignRepository;
    private final ConnectionRepository connectionRepository;
    private final CampaignRetryRepository retryCampaignRepository;
    private final AccountRepository accountRepository;
    private final CampaignFilterRepository campaignFilterRepository;
    private final PlanFacade planFacade;
    private final CampaignFilterValidator filterValidator;
    private final CampaignStatusNotifier statusNotifier;
    private final RecipientPreviewService recipientPreviewService;

    private static final Set<CampaignStatus> UNSENT_STATUSES =
            EnumSet.of(CampaignStatus.DRAFT, CampaignStatus.RESOLVING, CampaignStatus.SENDING);

    @Transactional
    public void confirmCampaign(UUID accountId, UUID campaignId) {
        Campaign campaign = campaignService.getCampaign(accountId, campaignId);
        if (campaign.getStatus() != CampaignStatus.DRAFT) {
            throw new CampaignNotEditableException();
        }
        if (isBlank(campaign.getSubject()) || isBlank(campaign.getBodyHtml())) {
            throw new CampaignContentMissingException();
        }

        if (campaignRepository.existsByAccountIdAndFailureReason(accountId, "RATE_LIMITED")) {
            throw new ResendDailyLimitActiveException();
        }

        connectionRepository.findByAccountId(accountId)
                .orElseThrow(ConnectionNotFoundException::new);

        Account account = accountRepository.findById(accountId)
                .orElseThrow(AccountNotFoundException::new);

        List<CampaignFilter> filters = campaignFilterRepository.findByCampaignId(campaignId);
        if (!filters.isEmpty()) {
            filterValidator.validateSaved(accountId, filters);
        }
        if (campaign.getScheduledAt() != null) {
            planFacade.enforceFeature(account, PlanFeature.SCHEDULING);
        }

        planFacade.enforceRecipientLimit(account, recipientPreviewService.preview(accountId, campaignId).newRecipientCount());

        if (campaign.getExcludedCampaignId() != null) {
            planFacade.enforceFeature(account, PlanFeature.EXCLUSIONS);
            Campaign referenced = campaignRepository
                    .findByAccountIdAndId(accountId, campaign.getExcludedCampaignId())
                    .orElseThrow(() -> new InvalidCampaignFilterException(List.of(
                            "excludedCampaignId is unknown or belongs to a different account")));
            if (UNSENT_STATUSES.contains(referenced.getStatus())) {
                throw new InvalidCampaignFilterException(List.of(
                        "excludedCampaignId refers to a campaign that has not been sent yet"));
            }
        }

        campaign.setStatus(CampaignStatus.RESOLVING);
        campaignRepository.save(campaign);
        statusNotifier.notify(campaignId, accountId);
    }


    /**
     * Retries a FAILED campaign. If resolution failed (no failed recipients exist) the same
     * campaign is sent back to resolution and empty is returned; if every recipient failed,
     * a retry campaign is created for them instead.
     */
    @Transactional
    public Optional<Campaign> retryFailed(UUID accountId, UUID campaignId) {
        Campaign campaign = getCampaignInStatus(accountId, campaignId, CampaignStatus.FAILED);
        long failedRecipients = countFailedRecipients(campaignId);
        if (failedRecipients == 0) {
            restartResolution(campaign);
            return Optional.empty();
        }
        Account account = accountRepository.findById(accountId).orElseThrow(AccountNotFoundException::new);
        planFacade.enforceRetryLimit(account, campaignId);
        return Optional.of(createRetryCampaign(campaign, failedRecipients));
    }

    /**
     * Creates a new campaign that resends only to the FAILED recipients of a
     * PARTIALLY_FAILED one. The original campaign and its recipients stay untouched.
     */
    @Transactional
    public Campaign retryPartiallyFailed(UUID accountId, UUID campaignId) {
        Campaign campaign = getCampaignInStatus(accountId, campaignId, CampaignStatus.PARTIALLY_FAILED);
        long failedRecipients = countFailedRecipients(campaignId);
        if (failedRecipients == 0) {
            throw new CampaignNotRetryableException();
        }
        Account account = accountRepository.findById(accountId).orElseThrow(AccountNotFoundException::new);
        planFacade.enforceRetryLimit(account, campaignId);
        return createRetryCampaign(campaign, failedRecipients);
    }

    private Campaign getCampaignInStatus(UUID accountId, UUID campaignId, CampaignStatus expectedStatus) {
        Campaign campaign = retryCampaignRepository.findByAccountIdAndIdForUpdate(accountId, campaignId)
                .orElseThrow(() -> new CampaignNotFoundException(campaignId));
        if (campaign.getStatus() != expectedStatus) {
            throw new CampaignNotRetryableException();
        }
        return campaign;
    }

    private long countFailedRecipients(UUID campaignId) {
        return retryCampaignRepository.countFailedRecipients(campaignId);
    }

    private void restartResolution(Campaign campaign) {
        campaign.setStatus(CampaignStatus.RESOLVING);
        campaign.setSentCount(0);
        campaign.setDeliveredCount(0);
        campaign.setOpenedCount(0);
        campaign.setBouncedCount(0);
        campaign.setFailedCount(0);
        campaignRepository.save(campaign);
    }

    private Campaign createRetryCampaign(Campaign original, long failedRecipients) {
        if (original.getRetryOfCampaignId() != null) {
            throw new CampaignNotRetryableException();
        }
        if (retryCampaignRepository.hasRetryCampaign(original.getId())) {
            throw new CampaignNotRetryableException();
        }
        Campaign retry = campaignRepository.saveAndFlush(Campaign.builder()
                .accountId(original.getAccountId())
                .connectionId(original.getConnectionId())
                .retryOfCampaignId(original.getId())
                .name(original.getName() + " (retry)")
                .subject(original.getSubject())
                .bodyHtml(original.getBodyHtml())
                .previewText(original.getPreviewText())
                .filterRootLogic("AND")
                .status(CampaignStatus.SENDING)
                .recipientCount(Math.toIntExact(failedRecipients))
                .build());

        int copied = retryCampaignRepository.copyFailedRecipients(original.getId(), retry.getId());
        if (copied != failedRecipients) {
            throw new IllegalStateException("Failed recipient count changed while creating retry campaign");
        }
        int enqueued = retryCampaignRepository.enqueueRecipients(retry.getId());
        if (enqueued != copied) {
            throw new IllegalStateException("Could not enqueue every retry recipient");
        }
        return retry;
    }

    private static boolean isBlank(String value) {
        return value == null || value.isBlank();
    }
}
