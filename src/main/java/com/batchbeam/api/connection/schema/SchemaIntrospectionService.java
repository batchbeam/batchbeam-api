package com.batchbeam.api.connection.schema;

import com.batchbeam.api.connection.introspection.SupabaseIntrospectionService;
import com.batchbeam.api.connection.dto.DetectedColumn;
import com.batchbeam.api.connection.dto.SchemaIntrospectionResult;
import com.batchbeam.api.connection.dto.SupabaseIntrospectionData;
import com.batchbeam.common.connection.Connection;
import com.batchbeam.api.supabase.management.ManagementSqlRunner;
import com.batchbeam.api.supabase.SupabaseSql;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

@Service
@RequiredArgsConstructor
public class SchemaIntrospectionService {

    private final SupabaseIntrospectionService supabaseIntrospectionService;

    public SchemaIntrospectionResult process(SupabaseIntrospectionData data) {
        if (data.candidateTables().isEmpty()) return new SchemaIntrospectionResult.NotDetected();

        List<DetectedColumn> authColumns = buildAuthColumns(data);

        List<SchemaIntrospectionResult.Detected> detected = data.candidateTables().stream()
                .map(candidate -> buildDetected(data, candidate, authColumns))
                .toList();

        return detected.size() == 1
                ? detected.getFirst()
                : new SchemaIntrospectionResult.MultipleCandidates(detected);
    }

    public SchemaIntrospectionResult introspect(ManagementSqlRunner sql) {
        return process(supabaseIntrospectionService.introspect(sql));
    }

    public SchemaIntrospectionResult.Detected introspectTable(ManagementSqlRunner sql, String schema, String table, String idColumn) {
        SupabaseIntrospectionData data = supabaseIntrospectionService.introspectSingleTable(sql, schema, table, idColumn);
        return switch (process(data)) {
            case SchemaIntrospectionResult.Detected d -> d;
            default -> throw new IllegalStateException("Expected detected table: " + schema + "." + table);
        };
    }

    public SchemaIntrospectionResult.Detected introspectSaved(ManagementSqlRunner sql, Connection connection) {
        if (connection.getUserTableName() == null) {
            return new SchemaIntrospectionResult.Detected(null, null, null, List.of(),
                    buildAuthColumns(supabaseIntrospectionService.introspectAuthOnly(sql)));
        }
        return introspectTable(sql, connection.getUserTableSchema(), connection.getUserTableName(), connection.getUserIdColumn());
    }

    private List<DetectedColumn> buildAuthColumns(SupabaseIntrospectionData data) {
        List<SupabaseIntrospectionData.Column> authUserColumns = data.columnsByTable().get("auth.users");
        if (authUserColumns == null) return List.of();

        Map<String, Integer> authCardinalities = data.cardinalities().getOrDefault(SupabaseIntrospectionService.AUTH_CARDINALITY_KEY, Map.of());

        List<DetectedColumn> authColumns = new ArrayList<>();
        for (SupabaseIntrospectionData.Column col : authUserColumns) {
            if (!SupabaseSql.AUTH_METADATA_COLUMNS.contains(col.name())) continue;
            String uiType = mapToUiType(col.dataType());
            int cardinality = authCardinalities.getOrDefault(col.name(), 0);
            authColumns.add(new DetectedColumn(col.name(), uiType, false, cardinality, cardinality > 50));
        }
        return authColumns;
    }

    private SchemaIntrospectionResult.Detected buildDetected(
            SupabaseIntrospectionData data,
            SupabaseIntrospectionData.CandidateTable ref,
            List<DetectedColumn> authColumns) {
        String tableKey = ref.schema() + "." + ref.table();
        List<SupabaseIntrospectionData.Column> profileColumns = data.columnsByTable().get(tableKey);
        Map<String, Integer> tableCardinalities = data.cardinalities().getOrDefault(tableKey, Map.of());

        List<DetectedColumn> filterableColumns = new ArrayList<>();
        if (profileColumns != null) {
            for (SupabaseIntrospectionData.Column col : profileColumns) {
                if (isNonFilterable(col.name())) continue;
                String uiType = mapToUiType(col.dataType());
                int cardinality = tableCardinalities.getOrDefault(col.name(), 0);
                filterableColumns.add(new DetectedColumn(col.name(), uiType, false, cardinality, cardinality > 50));
            }
        }

        // Synthetic fallback — skipped when the table already has a real created_at, which the loop above added.
        boolean hasCreatedAt = profileColumns != null
                && profileColumns.stream().anyMatch(c -> c.name().equals("created_at"));
        if (!hasCreatedAt) {
            filterableColumns.add(new DetectedColumn("created_at", "timestamptz", false, 0, false));
        }

        return new SchemaIntrospectionResult.Detected(
                ref.table(), ref.schema(), ref.idColumn(), filterableColumns, authColumns);
    }


    // Columns that are not filterable by the user, either because they are system columns or because they are sensitive.
    private boolean isNonFilterable(String columnName) {
        return columnName.equals("id") ||
                columnName.equals("email") ||
                columnName.endsWith("_url") ||
                columnName.endsWith("_token") ||
                columnName.endsWith("_hash");
    }

    private String mapToUiType(String postgresType) {
        return switch (postgresType.toLowerCase()) {
            case "boolean" -> "boolean";
            case "integer", "bigint", "numeric", "real", "double precision" -> "number";
            case "date" -> "date";
            case "timestamp with time zone", "timestamp without time zone" -> "datetime";
            default -> "text";
        };
    }
}
