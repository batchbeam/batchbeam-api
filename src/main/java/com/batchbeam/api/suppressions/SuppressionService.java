package com.batchbeam.api.suppressions;

import com.batchbeam.common.campaign.recipient.CampaignRecipientRepository;
import com.batchbeam.common.suppressions.SuppressionsRepository;
import com.batchbeam.common.unsubscribe.UnsubscribeClaims;
import jakarta.transaction.Transactional;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

@Service
@RequiredArgsConstructor
public class SuppressionService {

    private final CampaignRecipientRepository campaignRecipientRepository;
    private final SuppressionsRepository suppressionsRepository;

    @Transactional
    public void unsubscribe(UnsubscribeClaims claims) {
        suppressionsRepository.insertWithReason(claims.accountId(), claims.email(), "UNSUBSCRIBE");
        if (campaignRecipientRepository.existsById(claims.recipientId())) {
            campaignRecipientRepository.markUnsubscribed(claims.recipientId());
        }
    }
}
