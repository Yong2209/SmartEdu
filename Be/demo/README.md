# SmartEdu Backend

## Prerequisites

- Java 21
- Maven 3.9+
- Microsoft SQL Server with the existing SmartEdu database
- SQL Server JDBC access account

## Environment variables

Copy `.env.example` to `.env` and provide real values. Spring Boot imports this
local file; `.env` is ignored by Git. Do not commit database credentials, email
credentials, API keys, or JWT secrets.

| Variable | Description |
|---|---|
| `SMARTEDU_DB_URL` | SQL Server JDBC URL |
| `SMARTEDU_DB_USERNAME` | Database application account |
| `SMARTEDU_DB_PASSWORD` | Database password |
| `SMARTEDU_JPA_SHOW_SQL` | Optional SQL logging flag |
| `SMARTEDU_SERVER_PORT` | HTTP port, default `8080` |
| `SMARTEDU_CORS_ALLOWED_ORIGINS` | Comma-separated frontend origins |
| `SMARTEDU_JWT_SECRET` | JWT signing secret |
| `SMARTEDU_JWT_EXPIRATION_MS` | Access-token lifetime |
| `SMARTEDU_AI_API_KEY` | Optional Gemini key for AI features; keep it in the environment |

The application reads configuration from environment variables through
`application.properties`. Environment variables take precedence over values
from `.env`.

## Email OTP / SMTP

The authentication flow sends six-digit verification and password-reset codes
through Spring Boot Mail. It never writes OTP values to application logs. Copy
`.env.example` to `.env` and set your SMTP values there, or provide them through
your process environment or IDE run configuration. Do not commit the real
`.env` file or SMTP credentials.

For Gmail, enable 2-Step Verification and create an App Password for this
application. Then set `SMARTEDU_MAIL_HOST=smtp.gmail.com`,
`SMARTEDU_MAIL_PORT=587`, `SMARTEDU_MAIL_SMTP_AUTH=true`, and
`SMARTEDU_MAIL_STARTTLS=true`. Use the account address for both
`SMARTEDU_MAIL_USERNAME` and `SMARTEDU_MAIL_FROM`, and put that account's
provider-issued app password in `SMARTEDU_MAIL_PASSWORD`.

PowerShell environment-variable alternative (replace the placeholders locally;
do not paste credentials into source files):

```powershell
$env:SMARTEDU_MAIL_USERNAME = "your-account@gmail.com"
$env:SMARTEDU_MAIL_PASSWORD = "your-app-password"
$env:SMARTEDU_MAIL_FROM = "your-account@gmail.com"
cd Be\demo
.\mvnw.cmd spring-boot:run
```

`SMARTEDU_EMAIL_OTP_EXPIRATION_MINUTES` and
`SMARTEDU_PASSWORD_RESET_EXPIRATION_MINUTES` configure validity periods;
`SMARTEDU_EMAIL_OTP_MAX_ATTEMPTS` limits wrong codes and
`SMARTEDU_EMAIL_OTP_RESEND_SECONDS` sets the resend cooldown. For an existing
SQL Server database, run `Database/SmartEdu_EMAIL_OTP_MIGRATION.sql` once to
add the failed-attempt counter to the existing password-reset table.

For an existing SmartEdu database, run
`Database/SmartEdu_SAVED_SCHEDULES_MIGRATION.sql` once before deploying the
backend changes. It extends the existing `saved_schedules` table so both
generated options and manually entered personal schedules persist in the
signed-in user's library.

## Run

```powershell
cd Be\demo
.\mvnw.cmd clean compile
.\mvnw.cmd spring-boot:run
```

Health endpoint: `http://localhost:8080/api/health`

Swagger UI: `http://localhost:8080/swagger-ui.html`

OpenAPI document: `http://localhost:8080/v3/api-docs`

## Run the frontend

Serve the `Fe` directory over HTTP (instead of opening the HTML file directly)
so the browser sends a normal origin for CORS:

```powershell
cd Fe
py -m http.server 5500
```

Open `http://127.0.0.1:5500/super_index.html`. The registration form calls
`http://localhost:8080/api/auth/register` and then
`http://localhost:8080/api/auth/verify-email`. To use another backend URL,
define `window.SMARTEDU_API_BASE_URL` before the page script loads.

The admin page requires an authenticated account whose database role is
`ADMIN`. It reads account, role, semester, course, section, prerequisite, and
activity-log data from the protected `/api/admin/...` endpoints. Admin updates
to accounts and academic data are written to the existing SQL Server tables;
successful admin mutations are recorded in `dbo.activity_logs`.

Authentication also exposes `POST /api/auth/login` and
`POST /api/auth/logout`. The login response contains a bearer token; send it
as `Authorization: Bearer <token>` when calling protected APIs.

Password recovery uses `POST /api/auth/forgot-password` followed by
`POST /api/auth/reset-password`.

OTP email delivery requires SMTP settings. There is no console fallback: when
the sender address or SMTP transport is unavailable, the API returns a generic
delivery error and never includes the OTP in its response or backend logs.

## Architecture

The backend uses a modular-monolith structure. Shared cross-cutting concerns
are under `com.smartedu.common`. Business modules are under
`com.smartedu.modules`. Entity and repository implementation must follow the
existing SQL Server schema and must not be created before the schema is verified.

JPA is configured with `ddl-auto=none` and will not create or alter tables.
