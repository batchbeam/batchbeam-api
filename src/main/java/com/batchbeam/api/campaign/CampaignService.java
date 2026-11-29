package com.batchbeam.api.campaign;

import com.batchbeam.api.campaign.dto.CreateCampaignRequest;
import com.batchbeam.api.campaign.dto.RecipientResponse;
import com.batchbeam.api.campaign.dto.TestEmailRequest;
import com.batchbeam.common.campaign.Preheader;
import com.batchbeam.api.campaign.dto.UpdateCampaignRequest;
import com.batchbeam.api.common.SecurityUtil;
import com.batchbeam.api.config.EncryptionProperties;
import com.batchbeam.api.resend.ResendClient;
import com.batchbeam.common.account.Account;
import com.batchbeam.common.account.AccountRepository;
import com.batchbeam.common.campaign.AudienceMode;
import com.batchbeam.common.campaign.filter.CampaignFilter;
import com.batchbeam.common.campaign.filter.CampaignFilterRepository;
import com.batchbeam.api.campaign.filter.CampaignFilterValidator;
import com.batchbeam.api.campaign.filter.FilterRequestMapper;
import com.batchbeam.api.campaign.filter.dto.FilterRequest;
import com.batchbeam.api.account.plan.PlanFacade;
import com.batchbeam.common.account.plan.PlanFeature;
import com.batchbeam.api.common.exceptions.AccountNotFoundException;
import com.batchbeam.api.common.exceptions.CampaignNotEditableException;
import com.batchbeam.api.common.exceptions.CampaignNotFoundException;
import com.batchbeam.api.common.exceptions.ConnectionNotFoundException;
import com.batchbeam.api.common.exceptions.InvalidCampaignFilterException;
import com.batchbeam.common.campaign.Campaign;
import com.batchbeam.common.campaign.CampaignRepository;
import com.batchbeam.common.campaign.CampaignStatus;
import com.batchbeam.common.campaign.recipient.CampaignRecipientRepository;
import com.batchbeam.common.campaign.recipient.RecipientStatus;
import com.batchbeam.common.connection.ConnectionRepository;
import com.batchbeam.common.emailprovider.EmailProvider;
import com.batchbeam.common.emailprovider.EmailProviderRepository;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.jsoup.Jsoup;
import org.jsoup.safety.Safelist;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

@Service
@RequiredArgsConstructor
public class CampaignService {
    private final CampaignRepository campaignRepository;
    private final CampaignFilterRepository filterRepository;
    private final CampaignFilterValidator filterValidator;
    private final ConnectionRepository connectionRepository;
    private final CampaignRecipientRepository recipientRepository;
    private final EmailProviderRepository emailProviderRepository;
    private final AccountRepository accountRepository;
    private final ResendClient resendClient;
    private final EncryptionProperties encryptionProperties;
    private final PlanFacade planFacade;
    private final RecipientPreviewService recipientPreviewService;


    @Transactional
    public Campaign createCampaign(UUID accountId, CreateCampaignRequest request) {
        UUID connectionId = connectionRepository.findByAccountId(accountId)
                .orElseThrow(ConnectionNotFoundException::new)
                .getId();
        Account account = accountRepository.findById(accountId).orElseThrow(AccountNotFoundException::new);
        List<FilterRequest> requestFilters = FilterRequestMapper.withValues(request.filters());
        filterValidator.validateRequests(account, requestFilters);
        Campaign campaign = mapToEntity(accountId, connectionId, request);
        Campaign saved = campaignRepository.save(campaign);
        List<CampaignFilter> filters = new ArrayList<>();

        if (requestFilters != null) {
            for (int i = 0; i < requestFilters.size(); i++) {
                filters.add(FilterRequestMapper.toEntity(saved.getId(), i, requestFilters.get(i)));
            }
            filterRepository.saveAll(filters);
        }
        return saved;
    }

    public Campaign getCampaign(UUID accountId, UUID campaignId) {
        return campaignRepository.findByAccountIdAndId(accountId, campaignId)
                .orElseThrow(() -> new CampaignNotFoundException(campaignId));
    }

    public List<CampaignFilter> getFilters(UUID campaignId) {
        return filterRepository.findByCampaignId(campaignId);
    }


    public Page<Campaign> listCampaigns(UUID accountId, Pageable pageable) {
        return campaignRepository.findByAccountId(accountId, pageable);
    }

    @Transactional
    public Campaign updateCampaign(UUID accountId, UUID campaignId, UpdateCampaignRequest request) {
        Campaign campaign = getCampaign(accountId, campaignId);

        if (campaign.getStatus() != CampaignStatus.DRAFT) {
            throw new CampaignNotEditableException();
        }

        Account account = accountRepository.findById(accountId).orElseThrow(AccountNotFoundException::new);

        request.name().ifPresent(campaign::setName);
        request.subject().ifPresent(campaign::setSubject);
        // An empty string clears the preview text.
        if (request.previewText() != null) request.previewText().ifPresent(t -> campaign.setPreviewText(t.isBlank() ? null : t.strip()));
        request.bodyHtml().ifPresent(html -> campaign.setBodyHtml(sanitize(html)));
        request.scheduledAt().ifPresent(scheduledAt -> {
            planFacade.enforceFeature(account, PlanFeature.SCHEDULING);
            campaign.setScheduledAt(scheduledAt);
        });

        request.audienceMode().ifPresent(raw -> {
            try {
                campaign.setAudienceMode(AudienceMode.valueOf(raw.toUpperCase()));
            } catch (IllegalArgumentException _) {
                throw new InvalidCampaignFilterException(List.of("Invalid audienceMode: " + raw));
            }
        });

        if (request.includedIds() != null) {
            if (request.includedIds().size() > 5000) {
                throw new InvalidCampaignFilterException(List.of("includedIds exceeds the 5,000 limit"));
            }
            campaign.setIncludedIds(request.includedIds());
        }

        if (request.excludedIds() != null) {
            campaign.setExcludedIds(request.excludedIds());
        }

        if (request.excludedCampaignId() != null) {
            planFacade.enforceFeature(account, PlanFeature.EXCLUSIONS);
            validateExcludedCampaignId(accountId, campaignId, request.excludedCampaignId());
            campaign.setExcludedCampaignId(request.excludedCampaignId());
        }

        if (request.includedIds() != null) {
            // Picked users already emailed this period are free to email again, so only the others count
            // (after exclusions are applied above), the same way confirm counts them.
            planFacade.enforceRecipientLimit(account, recipientPreviewService.newManualRecipients(accountId, campaign));
        }

        if (request.filterRootLogic() != null) {
            campaign.setFilterRootLogic(request.filterRootLogic());
        }

        if (request.filters() != null) {
            List<FilterRequest> requestFilters = FilterRequestMapper.withValues(request.filters());
            filterValidator.validateRequests(account, requestFilters);
            filterRepository.deleteAll(filterRepository.findByCampaignId(campaignId));
            filterRepository.flush();
            List<CampaignFilter> filters = new ArrayList<>();
            for (int i = 0; i < requestFilters.size(); i++) {
                filters.add(FilterRequestMapper.toEntity(campaignId, i, requestFilters.get(i)));
            }
            filterRepository.saveAll(filters);
        }

        return campaignRepository.save(campaign);
    }

    public void acknowledgeRateLimit(UUID accountId, UUID campaignId) {
        Campaign campaign = getCampaign(accountId, campaignId);
        campaign.setRateLimitAcknowledged(true);
        campaignRepository.save(campaign);
    }

    public void deleteCampaign(UUID accountId, UUID campaignId) {
        Campaign campaign = getCampaign(accountId, campaignId);
        if (campaign.getStatus() != CampaignStatus.DRAFT) {
            throw new CampaignNotEditableException();
        }
        campaignRepository.deleteById(campaign.getId());
    }

    public Page<RecipientResponse> getCampaignRecipients(UUID accountId, UUID campaignId, String status, Pageable pageable) {
        getCampaign(accountId, campaignId);
        if (status == null) {
            return recipientRepository.findByCampaignId(campaignId, pageable).map(RecipientResponse::from);
        }
        RecipientStatus recipientStatus = RecipientStatus.valueOf(status.toUpperCase());
        if (recipientStatus == RecipientStatus.DELIVERED) {
            return recipientRepository.findByCampaignIdAndStatusIn(
                    campaignId, List.of(RecipientStatus.DELIVERED, RecipientStatus.OPENED), pageable)
                    .map(RecipientResponse::from);
        }
        return recipientRepository.findByCampaignIdAndStatus(campaignId, recipientStatus, pageable)
                .map(RecipientResponse::from);
    }

    public void unscheduleCampaign(UUID accountId, UUID campaignId) {
        Campaign campaign = getCampaign(accountId, campaignId);
        if (campaign.getStatus() != CampaignStatus.RESOLVING || campaign.getScheduledAt() == null
                || !campaign.getScheduledAt().isAfter(OffsetDateTime.now(ZoneOffset.UTC))) {
            throw new CampaignNotEditableException();
        }
        campaign.setStatus(CampaignStatus.DRAFT);
        campaign.setScheduledAt(null);
        campaignRepository.save(campaign);
    }

    public void sendTestEmail(UUID accountId, UUID campaignId, @Valid TestEmailRequest request) {
        Campaign campaign = getCampaign(accountId, campaignId);
        if (campaign.getStatus() != CampaignStatus.DRAFT) {
            throw new CampaignNotEditableException();
        }
        EmailProvider provider = emailProviderRepository.findByAccountId(accountId)
                .orElseThrow(() -> new IllegalStateException("No email provider configured for account"));

        Account account = accountRepository.findById(accountId)
                .orElseThrow(AccountNotFoundException::new);

        String apiKey = SecurityUtil.decrypt(provider.getEncryptedApiKey(), encryptionProperties.key());

        String html = Preheader.inject(campaign.getBodyHtml(), campaign.getPreviewText());
        String body = applyTemplateVariables(html, request.variables());
        resendClient.sendTestEmail(accountId, apiKey, provider.getFromAddress(), account.getEmail(), campaign.getSubject(), body);
    }
    private static final Set<CampaignStatus> UNSENT_STATUSES =
            EnumSet.of(CampaignStatus.DRAFT, CampaignStatus.RESOLVING, CampaignStatus.SENDING);

    private void validateExcludedCampaignId(UUID accountId, UUID currentCampaignId, UUID excludedId) {
        if (excludedId.equals(currentCampaignId)) {
            throw new InvalidCampaignFilterException(List.of("excludedCampaignId must not be the current campaign"));
        }
        Campaign referenced = campaignRepository.findByAccountIdAndId(accountId, excludedId)
                .orElseThrow(() -> new InvalidCampaignFilterException(
                        List.of("excludedCampaignId is unknown or belongs to a different account")));
        if (UNSENT_STATUSES.contains(referenced.getStatus())) {
            throw new InvalidCampaignFilterException(List.of("excludedCampaignId refers to a campaign that has not been sent yet"));
        }
    }

    private Campaign mapToEntity(UUID accountId, UUID connectionId, CreateCampaignRequest request) {
        return Campaign.builder()
                .accountId(accountId)
                .name(request.name())
                .subject(request.subject())
                .previewText(request.previewText() == null || request.previewText().isBlank() ? null : request.previewText().strip())
                .bodyHtml(sanitize(request.bodyHtml()))
                .status(CampaignStatus.DRAFT)
                .connectionId(connectionId)
                .scheduledAt(request.scheduledAt())
                .filterRootLogic(request.filterRootLogic() != null ? request.filterRootLogic() : "AND")
                .build();
    }

    private static final Pattern TEMPLATE_VAR_PATTERN = Pattern.compile("\\{\\{([a-zA-Z_]\\w*)\\}\\}");

    private String applyTemplateVariables(String html, Map<String, String> variables) {
        if (variables == null || variables.isEmpty() || !html.contains("{{")) return html;
        StringBuffer sb = new StringBuffer();
        Matcher m = TEMPLATE_VAR_PATTERN.matcher(html);
        while (m.find()) {
            String val = variables.getOrDefault(m.group(1), m.group(0));
            m.appendReplacement(sb, Matcher.quoteReplacement(val));
        }
        m.appendTail(sb);
        return sb.toString();
    }

    private String sanitize(String html) {
        return Jsoup.clean(html, Safelist.relaxed().addAttributes(":all", "style"));
    }
}
