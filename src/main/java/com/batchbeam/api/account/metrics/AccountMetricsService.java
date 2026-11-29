package com.batchbeam.api.account.metrics;

import com.batchbeam.api.account.metrics.dto.AccountMetricsResponse;
import com.batchbeam.common.account.AccountRepository;
import com.batchbeam.common.campaign.CampaignRepository;
import com.batchbeam.common.campaign.DeliveryStats;
import com.batchbeam.common.usage.RecipientUsageRepository;
import com.batchbeam.common.connection.ConnectionRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.util.UUID;

@Service
@RequiredArgsConstructor
public class AccountMetricsService {

    private final ConnectionRepository connectionRepository;
    private final CampaignRepository campaignRepository;
    private final RecipientUsageRepository recipientUsageRepository;
    private final AccountRepository accountRepository;

    public AccountMetricsResponse getMetrics(UUID accountId) {
        OffsetDateTime since = OffsetDateTime.now(ZoneId.systemDefault()).minusDays(30);

        int audience = connectionRepository.findByAccountId(accountId)
                .map(c -> c.getEstimatedUserCount() != null ? c.getEstimatedUserCount() : 0)
                .orElse(0);

        String audienceSource = connectionRepository.findByAccountId(accountId)
                .map(c -> c.getUserTableSchema() + "." + c.getUserTableName())
                .orElse("auth.users");

        DeliveryStats stats = campaignRepository.sumDeliveryStatsSince(accountId, since);

        double deliveryRate = stats.getRecipients() > 0
                ? Math.round((double) stats.getDelivered() / stats.getRecipients() * 1000.0) / 10.0
                : 0.0;

        long recipientsUsed = recipientUsageRepository
                .countSince(accountId, since);

        int filterConditionsLimit = accountRepository.findById(accountId)
                .map(a -> a.effectivePlan().strategy().filterConditionLimit())
                .orElse(1);

        int recipientsLimit = accountRepository.findById(accountId)
                .map(a -> a.effectivePlan().strategy().recipientLimit())
                .orElse(0);

        return new AccountMetricsResponse(
                audience,
                audienceSource,
                stats.getDelivered(),
                deliveryRate,
                recipientsUsed,
                recipientsLimit,
                filterConditionsLimit
        );
    }
}