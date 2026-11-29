package com.batchbeam.api.campaign.dto;


import com.batchbeam.common.campaign.Campaign;
import com.batchbeam.common.campaign.CampaignStatus;

import java.time.OffsetDateTime;
import java.util.UUID;

public record CampaignSummaryResponse(
        UUID id,
        String name,
        CampaignStatus status,
        Integer recipientCount,
        OffsetDateTime scheduledAt,
        OffsetDateTime sentAt,
        OffsetDateTime createdAt
) {
    public static CampaignSummaryResponse from(Campaign campaign) {
        return new CampaignSummaryResponse(
                campaign.getId(),
                campaign.getName(),
                campaign.getStatus(),
                campaign.getRecipientCount(),
                campaign.getScheduledAt(),
                campaign.getSentAt(),
                campaign.getCreatedAt()
        );
    }
}
