# Developing batchbeam-api

## Prerequisites

- Java 25
- Maven 3.9+
- Docker (for Testcontainers)
- A Railway PostgreSQL instance or local PostgreSQL

## GitHub Packages token

`batchbeam-common` is published to GitHub Packages, which needs a token even for public packages. Create a classic
personal access token with the `read:packages` scope (GitHub → Settings → Developer settings → Personal access
tokens), then build with the repo's `settings.xml`:

```bash
export GITHUB_TOKEN=<your token>
./mvnw -s settings.xml verify
```

## Environment variables

```bash
# PostgreSQL
PGHOST=
PGPORT=5432
PGDATABASE=railway
PGUSER=postgres
PGPASSWORD=

# Encryption — 32 character random string
ENCRYPTION_KEY=

# Supabase OAuth
SUPABASE_CLIENT_ID=
SUPABASE_CLIENT_SECRET=

# Stripe
STRIPE_SECRET_KEY=
STRIPE_WEBHOOK_SECRET=
STRIPE_PRO_PRICE_ID=
STRIPE_MANAGED_PAYMENTS_ENABLED=false  # true once Managed Payments is enabled in the Stripe dashboard

# Frontend
APP_FRONTEND_URL=http://localhost:3000
UNSUBSCRIBE_REDIRECT_URL=http://localhost:3000   # GET /unsubscribe redirects to its /unsubscribe confirm page

# at least 32 bytes, same value as the worker
UNSUBSCRIBE_SECRET=
```

## Running locally

```bash
./mvnw spring-boot:run
```

API starts on `http://localhost:8080`.
Swagger UI available at `http://localhost:8080/swagger-ui.html`.

## Running tests

```bash
# All tests except local Supabase integration tests
./mvnw verify -Dgroups='!local'

# Including local Supabase integration tests (requires supabase start)
./mvnw verify
```

## Flyway migrations

Migrations run automatically on startup. Migration files live in `src/main/resources/db/migration`.

Only the API runs migrations — worker and webhooks have Flyway disabled.

## Architecture

See [ARCHITECTURE.md](https://github.com/batchbeam/.github/blob/main/ARCHITECTURE.md) for how this service fits into the full system.

## Database schema

See [DATABASE.md](https://github.com/batchbeam/.github/blob/main/DATABASE.md) for full schema documentation.
