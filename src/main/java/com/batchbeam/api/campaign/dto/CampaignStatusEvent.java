package com.batchbeam.api.campaign.dto;

import com.batchbeam.common.campaign.Campaign;
import com.batchbeam.common.campaign.CampaignStatus;

import java.util.UUID;

public record CampaignStatusEvent(
        UUID id,
        String name,
        CampaignStatus status,
        Integer recipientsCount,
        Integer sentCount,
        Integer openedCount,
        Integer deliveredCount,
        Integer bouncedCount,
        Integer failedCount,
        String failureReason,
        boolean rateLimitAcknowledged
) {
    public static CampaignStatusEvent from(Campaign campaign) {
        return new CampaignStatusEvent(
                campaign.getId(),
                campaign.getName(),
                campaign.getStatus(),
                campaign.getRecipientCount(),
                campaign.getSentCount(),
                campaign.getOpenedCount(),
                campaign.getDeliveredCount(),
                campaign.getBouncedCount(),
                campaign.getFailedCount(),
                campaign.getFailureReason(),
                campaign.isRateLimitAcknowledged()
        );
    }
}
