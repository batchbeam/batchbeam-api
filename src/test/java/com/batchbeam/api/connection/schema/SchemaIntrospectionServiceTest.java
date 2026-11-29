/**
 * Integration tests against local Supabase instance.
 * Prerequisites:
 *   1. Run: supabase start
 *   2. Run setup SQL in Studio (http://127.0.0.1:54323):
 *      - CREATE ROLE batchbeam_reader NOINHERIT LOGIN PASSWORD 'testpassword123';
 *      - GRANT USAGE ON SCHEMA public TO batchbeam_reader;
 *      - GRANT USAGE ON SCHEMA auth TO batchbeam_reader;
 *      - GRANT SELECT ON ALL TABLES IN SCHEMA public TO batchbeam_reader;
 *      - CREATE VIEW auth.user_emails AS SELECT
 *            id, email, created_at, updated_at, confirmed_at, email_confirmed_at,
 *            phone, phone_confirmed_at, last_sign_in_at, banned_until, is_anonymous,
 *            raw_app_meta_data, raw_user_meta_data
 *        FROM auth.users;
 *      - GRANT SELECT ON auth.user_emails TO batchbeam_reader;
 *      - CREATE TABLE public.profiles (
 *            id uuid PRIMARY KEY REFERENCES auth.users(id),
 *            full_name text,
 *            plan text,
 *            avatar_url text,
 *            created_at timestamptz
 *        );
 *      - GRANT SELECT ON public.profiles TO batchbeam_reader;
 *      - INSERT 3 test users into auth.users with profiles linked via FK
 */
package com.batchbeam.api.connection.schema;
import com.batchbeam.api.IntegrationTest;
import com.batchbeam.api.TestContainersConfiguration;
import com.batchbeam.api.connection.dto.DetectedColumn;
import com.batchbeam.api.connection.dto.SchemaIntrospectionResult;
import com.batchbeam.api.support.JdbcSqlRunner;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;

import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest
@Import(TestContainersConfiguration.class)
@Tag("local")
class SchemaIntrospectionServiceTest extends IntegrationTest {

    @Autowired
    private SchemaIntrospectionService schemaIntrospectionService;

    @Value("${test.supabase.jdbc-url}")
    private String jdbcUrl;

    private JdbcSqlRunner sql;

    @BeforeEach
    void setUp() {
        sql = new JdbcSqlRunner(jdbcUrl, "batchbeam_reader", "testpassword123");
    }

    /** All tests in this class set up {@code public.profiles}, FK'd to {@code auth.users.id} — detection always succeeds. */
    private SchemaIntrospectionResult.Detected introspectDetected() {
        SchemaIntrospectionResult result = schemaIntrospectionService.introspect(sql);
        assertThat(result).isInstanceOf(SchemaIntrospectionResult.Detected.class);
        return (SchemaIntrospectionResult.Detected) result;
    }

    @Test
    void shouldDetectLinkedProfilesTable() {
        // Given / When
        SchemaIntrospectionResult.Detected result = introspectDetected();

        // Then
        assertThat(result.userTableName()).isEqualTo("profiles");
        assertThat(result.userTableSchema()).isEqualTo("public");
        assertThat(result.userIdColumn()).isEqualTo("id");
    }

    @Test
    void shouldDetectProfilesTableIfExists() {
        // Given / When
        SchemaIntrospectionResult.Detected result = introspectDetected();

        // Then
        assertThat(result.filterableColumns())
                .extracting(DetectedColumn::columnName)
                .contains("full_name", "plan", "created_at");
    }

    @Test
    void shouldExcludeNonFilterableColumns() {
        // Given / When
        SchemaIntrospectionResult.Detected result = introspectDetected();

        // Then
        assertThat(result.filterableColumns()).isNotEmpty();
        assertThat(result.filterableColumns())
                .extracting(DetectedColumn::columnName)
                .doesNotContain("id", "email", "avatar_url");
    }

    @Test
    void shouldFlagHighCardinalityColumns() {
        // Given / When
        SchemaIntrospectionResult.Detected result = introspectDetected();

        // Then
        assertThat(result.filterableColumns())
                .filteredOn(col -> col.columnName().equals("full_name"))
                .first()
                .extracting(DetectedColumn::cardinalityWarning)
                .isEqualTo(false);
    }

    @Test
    void shouldNotPreSelectAnyColumn() {
        // Given / When
        SchemaIntrospectionResult.Detected result = introspectDetected();

        // Then — the user picks filterable columns themselves
        assertThat(result.filterableColumns()).extracting(DetectedColumn::enabled).containsOnly(false);
        assertThat(result.authColumns()).extracting(DetectedColumn::enabled).containsOnly(false);
    }

    @Test
    void shouldExposeSafeAuthMetadataColumns() {
        // Given / When
        SchemaIntrospectionResult.Detected result = introspectDetected();

        // Then
        assertThat(result.authColumns())
                .extracting(DetectedColumn::columnName)
                .contains("created_at", "email_confirmed_at", "last_sign_in_at")
                .doesNotContain("encrypted_password", "confirmation_token", "recovery_token");
    }
}