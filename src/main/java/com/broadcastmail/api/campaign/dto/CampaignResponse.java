package com.broadcastmail.api.campaign.dto;


import com.broadcastmail.common.campaign.AudienceMode;
import com.broadcastmail.common.campaign.Campaign;
import com.broadcastmail.common.campaign.CampaignStatus;

import com.broadcastmail.common.campaign.filter.CampaignFilter;

import java.time.OffsetDateTime;
import java.util.Comparator;
import java.util.List;
import java.util.UUID;

public record CampaignResponse(
        UUID id,
        UUID connectionId,
        UUID retryOfCampaignId,
        String name,
        String subject,
        String bodyHtml,
        String previewText,
        CampaignStatus status,
        Integer recipientCount,
        Integer sentCount,
        Integer deliveredCount,
        Integer openedCount,
        Integer bouncedCount,
        Integer failedCount,
        String failureReason,
        boolean rateLimitAcknowledged,
        OffsetDateTime scheduledAt,
        OffsetDateTime sentAt,
        OffsetDateTime createdAt,
        OffsetDateTime updatedAt,
        List<CampaignFilterResponse> filters,
        String filterRootLogic,
        AudienceMode audienceMode,
        List<String> includedIds,
        List<String> excludedIds,
        UUID excludedCampaignId
) {
    /** For campaigns whose filters aren't relevant to the caller (e.g. retry campaigns). */
    public static CampaignResponse from(Campaign campaign) {
        return from(campaign, List.of());
    }

    /** Filters are returned in their saved order. */
    public static CampaignResponse from(Campaign campaign, List<CampaignFilter> filters) {
        return new CampaignResponse(
                campaign.getId(),
                campaign.getConnectionId(),
                campaign.getRetryOfCampaignId(),
                campaign.getName(),
                campaign.getSubject(),
                campaign.getBodyHtml(),
                campaign.getPreviewText(),
                campaign.getStatus(),
                campaign.getRecipientCount(),
                campaign.getSentCount(),
                campaign.getDeliveredCount(),
                campaign.getOpenedCount(),
                campaign.getBouncedCount(),
                campaign.getFailedCount(),
                campaign.getFailureReason(),
                campaign.isRateLimitAcknowledged(),
                campaign.getScheduledAt(),
                campaign.getSentAt(),
                campaign.getCreatedAt(),
                campaign.getUpdatedAt(),
                filters.stream()
                        .sorted(Comparator.comparingInt(CampaignFilter::getFilterOrder))
                        .map(CampaignFilterResponse::from)
                        .toList(),
                campaign.getFilterRootLogic(),
                campaign.getAudienceMode(),
                campaign.getIncludedIds(),
                campaign.getExcludedIds(),
                campaign.getExcludedCampaignId()
        );
    }
}
