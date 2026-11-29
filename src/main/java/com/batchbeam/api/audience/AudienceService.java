package com.batchbeam.api.audience;

import com.batchbeam.api.audience.dto.AudienceListResponse;
import com.batchbeam.api.campaign.filter.CampaignFilterValidator;
import com.batchbeam.api.campaign.filter.FilterRequestMapper;
import com.batchbeam.common.campaign.filter.CampaignFilterSerializer;
import com.batchbeam.common.campaign.filter.FilterQuery;
import com.batchbeam.api.campaign.filter.dto.FilterRequest;
import com.batchbeam.api.common.exceptions.ConnectionNotFoundException;
import com.batchbeam.common.filterablecolumn.FilterableColumn;
import com.batchbeam.common.filterablecolumn.FilterableColumnRepository;
import com.batchbeam.api.supabase.ConnectionQueryContext;
import com.batchbeam.api.supabase.SupabaseSql;
import com.batchbeam.common.account.Account;
import com.batchbeam.common.campaign.filter.FilterSource;
import com.batchbeam.common.connection.Connection;
import com.batchbeam.common.connection.ConnectionRepository;
import com.batchbeam.common.suppressions.Suppression;
import com.batchbeam.common.suppressions.SuppressionsRepository;
import lombok.RequiredArgsConstructor;
import org.hibernate.query.SortDirection;
import org.springframework.stereotype.Service;

import java.sql.SQLException;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;

@Service
@RequiredArgsConstructor
public class AudienceService {

    private final ConnectionRepository connectionRepository;
    private final FilterableColumnRepository filterableColumnRepository;
    private final TenantAudienceGateway tenantAudienceGateway;
    private final CampaignFilterValidator filterValidator;
    private final SuppressionsRepository suppressionsRepository;
    private final CampaignFilterSerializer filterSerializer;

    public AudienceListResponse list(
            Account account,
            Optional<String> cursor,
            int limit,
            List<FilterRequest> filters,
            String filterRootLogic,
            String sortKey,
            SortDirection sortDirection) {

        if (!SupabaseSql.IDENTIFIER_PATTERN.matcher(sortKey).matches()) {
            throw new IllegalArgumentException("Invalid sort key: " + sortKey);
        }
        filters = FilterRequestMapper.withValues(filters != null ? filters : List.of());
        filterValidator.validateRequests(account, filters);

        Connection connection = connectionRepository.findByAccountId(account.getId())
                .orElseThrow(ConnectionNotFoundException::new);

        FilterSource sortSource = sortSource(connection.getId(), sortKey);
        ConnectionQueryContext ctx = ConnectionQueryContext.from(connection);
        SupabaseSql.SortSpec sort = ctx.buildSortSpec(sortSource, sortKey, sortDirection);

        String rootLogic = "OR".equalsIgnoreCase(filterRootLogic) ? "OR" : "AND";
        FilterQuery where = filterSerializer.serialize(FilterRequestMapper.toEntities(filters), rootLogic, ctx.filterAliases());
        String baseWhere = where.sql();
        List<Object> filterParams = new ArrayList<>(where.parameters());
        AudienceCursor.PageQuery page = AudienceCursor.buildPageQuery(cursor, baseWhere, filterParams, sort, ctx.idRef());

        String sql = ctx.buildAudienceQuery(baseWhere, page.whereClause(), sort);

        try {
            TenantAudienceGateway.AudienceQueryResult result = tenantAudienceGateway.queryAudience(connection, sql, filterParams, page.pageParams(), limit);
            String nextCursor = result.recipients().size() == limit
                    ? AudienceCursor.encode(result.recipients().getLast(), sortKey)
                    : null;
            List<AudienceListResponse.AudienceRecipient> marked = markSuppressed(account.getId(), result.recipients());
            return new AudienceListResponse(marked, nextCursor, nextCursor != null, result.total());
        } catch (SQLException e) {
            throw new RuntimeException("Audience list failed: " + e.getMessage(), e);
        }
    }

    // The same column name can exist in auth.users and the profile table (e.g. created_at); auth.users wins.
    private FilterSource sortSource(UUID connectionId, String sortKey) {
        List<FilterSource> sources = filterableColumnRepository.findByConnectionId(connectionId).stream()
                .filter(c -> sortKey.equals(c.getColumnName()))
                .map(FilterableColumn::getSource)
                .toList();
        return sources.isEmpty() || sources.contains(FilterSource.AUTH_METADATA)
                ? FilterSource.AUTH_METADATA
                : sources.getFirst();
    }

    private List<AudienceListResponse.AudienceRecipient> markSuppressed(
            UUID accountId, List<AudienceListResponse.AudienceRecipient> recipients) {
        if (recipients.isEmpty()) return recipients;
        List<String> emails = recipients.stream().map(r -> lowerCase(r.email())).filter(Objects::nonNull).toList();
        List<String> suppressed = suppressionsRepository.findByAccountIdAndEmailIn(accountId, emails).stream().map(Suppression::getEmail).toList();
        if (suppressed.isEmpty()) return recipients;
        return recipients.stream()
                .map(r -> new AudienceListResponse.AudienceRecipient(
                        r.id(), r.email(), r.attributes(), suppressed.contains(lowerCase(r.email()))))
                .toList();
    }

    private static String lowerCase(String email) {
        return email == null ? null : email.toLowerCase(Locale.ROOT);
    }

}
