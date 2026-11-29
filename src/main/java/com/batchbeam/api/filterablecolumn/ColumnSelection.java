package com.batchbeam.api.filterablecolumn;

import com.batchbeam.api.connection.dto.DetectedColumn;

import java.util.List;

public record ColumnSelection(List<DetectedColumn> profileColumns, List<DetectedColumn> authColumns,
                              List<String> confirmedNames) {}
