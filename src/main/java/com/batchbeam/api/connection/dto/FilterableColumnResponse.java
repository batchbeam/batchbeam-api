package com.batchbeam.api.connection.dto;

import com.batchbeam.common.campaign.filter.FilterSource;
import com.batchbeam.common.filterablecolumn.FilterableColumn;

public record FilterableColumnResponse(
        String columnName,
        String columnType,
        boolean enabled,
        Integer cardinality,
        boolean cardinalityWarning,
        FilterSource source
) {
    public static FilterableColumnResponse from(FilterableColumn col) {
        return new FilterableColumnResponse(
                col.getColumnName(),
                col.getColumnType(),
                col.getEnabled(),
                col.getCardinality(),
                col.getCardinalityWarning(),
                col.getSource()
        );
    }

    public static FilterableColumnResponse from(DetectedColumn col, FilterSource source) {
        return new FilterableColumnResponse(
                col.columnName(), col.columnType(), col.enabled(), col.cardinality(), col.cardinalityWarning(), source);
    }
}