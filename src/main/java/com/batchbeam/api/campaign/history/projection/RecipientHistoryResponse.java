package com.batchbeam.api.campaign.history.projection;

import com.batchbeam.common.campaign.recipient.RecipientHistoryRow;
import com.batchbeam.common.campaign.recipient.RecipientStatus;

import java.time.OffsetDateTime;
import java.util.UUID;

public record RecipientHistoryResponse(
        UUID campaignId,
        String campaignName,
        OffsetDateTime campaignSentAt,
        String email,
        String externalUserId,
        RecipientStatus status
) {
    public static RecipientHistoryResponse from(RecipientHistoryRow row) {
        return new RecipientHistoryResponse(row.campaignId(), row.campaignName(), row.campaignSentAt(),
                row.email(), row.externalUserId(), row.status());
    }
}
