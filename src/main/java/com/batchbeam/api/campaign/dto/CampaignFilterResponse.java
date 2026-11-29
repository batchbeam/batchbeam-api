package com.batchbeam.api.campaign.dto;

import com.batchbeam.common.campaign.filter.CampaignFilter;
import com.batchbeam.common.campaign.filter.FilterOperator;
import com.batchbeam.common.campaign.filter.FilterSource;
import java.util.List;

public record CampaignFilterResponse(
        String columnName,
        FilterOperator operator,
        String filterValue,
        List<String> filterValues,
        FilterSource source,
        String jsonKey,
        Integer groupIndex,
        String groupLogic
) {
    public static CampaignFilterResponse from(CampaignFilter filter) {
        boolean isAnyOf = "IS_ANY_OF".equals(filter.getOperator().name());
        List<String> filterValues = isAnyOf && filter.getFilterValue() != null
                ? java.util.Arrays.stream(filter.getFilterValue().split(",")).map(String::trim).filter(s -> !s.isEmpty()).toList()
                : null;
        return new CampaignFilterResponse(
                filter.getColumnName(),
                filter.getOperator(),
                isAnyOf ? null : filter.getFilterValue(),
                filterValues,
                filter.getSource(),
                filter.getJsonKey(),
                filter.getGroupIndex(),
                filter.getGroupLogic()
        );
    }
}
