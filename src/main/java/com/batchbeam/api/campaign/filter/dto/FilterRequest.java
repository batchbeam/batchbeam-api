package com.batchbeam.api.campaign.filter.dto;

import com.batchbeam.common.campaign.filter.FilterOperator;
import com.batchbeam.common.campaign.filter.FilterSource;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import java.util.List;

/**
 * columnName means different things depending on source: the profile-table or
 * auth.users column name for PROFILE_TABLE/AUTH_METADATA, or the jsonb column
 * (raw_user_meta_data / raw_app_meta_data) for AUTH_METADATA_JSON, where jsonKey
 * then names the key inside it. jsonKey is required only for AUTH_METADATA_JSON -
 * there's no catalog of valid keys to validate against, since jsonb keys aren't
 * introspectable, so the caller is trusted to name a real one. source defaults to
 * PROFILE_TABLE when omitted, for callers written before this field existed.
 */
public record FilterRequest(
        @NotBlank
        String columnName,
        @NotNull
        FilterOperator operator,
        String filterValue,
        FilterSource source,
        String jsonKey,
        Integer groupIndex,
        String groupLogic,
        List<String> filterValues
) {
    public FilterSource sourceOrDefault() {
        return source != null ? source : FilterSource.PROFILE_TABLE;
    }
}
