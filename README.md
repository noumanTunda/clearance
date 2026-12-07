# clearance-core-service

A standalone, component-based Spring Boot microservice for issuing and verifying digital
clearance certificates. It runs natively on port `8081` and integrates Keycloak, MySQL,
MinIO, OpenPDF, and SpringDoc OpenAPI.

## Stack

- Java 21
- Spring Boot 4.2.0 with Spring MVC, Spring Data JPA, Spring Security OAuth2 Resource Server,
  and Bean Validation
- Spring Security 7 stateless JWT validation
- MySQL 8.4+ (the application can also run against MariaDB 11.x with the MySQL connector)
- Keycloak 26.8.2
- MinIO server + MinIO Java SDK 9.0.4
- OpenPDF 3.0.7 (`org.openpdf.*`)
- SpringDoc OpenAPI 3.2.1
- JUnit 6, Spring Boot Test, MockMvc, Mockito, and H2 for tests

No Docker, Testcontainers, or external service is required to run `mvn test`.

## Project layout

```text
clearance/
├── keycloak/
│   └── clearance-realm.json
├── src/
│   ├── main/
│   │   ├── java/com/tundalabs/clearance/
│   │   │   ├── ClearanceApplication.java
│   │   │   ├── config/
│   │   │   │   ├── MinioConfig.java
│   │   │   │   ├── MinioProperties.java
│   │   │   │   ├── OpenApiConfig.java
│   │   │   │   └── SecurityConfig.java
│   │   │   ├── controller/ClearanceController.java
│   │   │   ├── domain/
│   │   │   │   ├── ClearanceRequest.java
│   │   │   │   └── ClearanceStatus.java
│   │   │   ├── dto/
│   │   │   ├── exception/
│   │   │   ├── integration/
│   │   │   │   ├── ObjectStorageAdapter.java
│   │   │   │   └── PdfCertificateAdapter.java
│   │   │   ├── repository/ClearanceRequestRepository.java
│   │   │   └── service/
│   │   └── resources/application.yml
│   └── test/
│       ├── java/com/tundalabs/clearance/ClearanceIntegrationTest.java
│       └── resources/application-test.yml
├── pom.xml
└── README.md
```

## Prerequisites

- JDK 21
- Maven 3.9+
- MySQL 8.4+ or MariaDB 11.x running on port `3306`
- Keycloak 26.8.2 standalone distribution running on port `8080`
- MinIO server running on port `9000` with its console on port `9001`
- `curl` and `jq`

The commands below use these local installation directories:

```bash
export OPT_DIR="$HOME/opt"
mkdir -p "$OPT_DIR"
```

## 1. Create the MySQL database

Run the following in a MySQL administrative shell:

```sql
CREATE DATABASE IF NOT EXISTS clearance_db
  CHARACTER SET utf8mb4
  COLLATE utf8mb4_unicode_ci;

CREATE USER IF NOT EXISTS 'clearance'@'localhost'
  IDENTIFIED BY 'clearance';

GRANT ALL PRIVILEGES ON clearance_db.* TO 'clearance'@'localhost';
FLUSH PRIVILEGES;
```

Or as a one-shot command:

```bash
sudo mysql <<'SQL'
CREATE DATABASE IF NOT EXISTS clearance_db
  CHARACTER SET utf8mb4
  COLLATE utf8mb4_unicode_ci;
CREATE USER IF NOT EXISTS 'clearance'@'localhost'
  IDENTIFIED BY 'clearance';
GRANT ALL PRIVILEGES ON clearance_db.* TO 'clearance'@'localhost';
FLUSH PRIVILEGES;
SQL
```

The application creates/updates the `clearance_requests` table with Hibernate. The default
database credentials are `clearance` / `clearance`. Override them with `DB_USERNAME`,
`DB_PASSWORD`, and `DB_URL`.

## 2. Start Keycloak and import the realm

Download and unpack Keycloak 26.8.2:

```bash
VERSION=26.8.2
curl -fL -o "/tmp/keycloak-${VERSION}.tar.gz" \
  "https://github.com/keycloak/keycloak/releases/download/${VERSION}/keycloak-${VERSION}.tar.gz"
tar -xzf "/tmp/keycloak-${VERSION}.tar.gz" -C "$OPT_DIR"
```

From the repository root, import the bundled realm on first startup:

```bash
mkdir -p "$OPT_DIR/keycloak-${VERSION}/data/import"
cp keycloak/clearance-realm.json "$OPT_DIR/keycloak-${VERSION}/data/import/"
cd "$OPT_DIR/keycloak-${VERSION}"
KEYCLOAK_ADMIN=admin \
KEYCLOAK_ADMIN_PASSWORD=admin \
bin/kc.sh start-dev --http-port=8080 --import-realm
```

Alternatively, start Keycloak without `--import-realm`, open the Admin Console at
`http://localhost:8080/admin`, choose **Create realm**, and import
`keycloak/clearance-realm.json` as the realm resource file.

Keycloak must be available at:

```text
http://localhost:8080/realms/clearance-realm
```

Realm configuration includes:

- Realm roles: `APPLICANT`, `APPROVER`
- User `student1` / `password` with `APPLICANT`
- User `admin1` / `password` with `APPROVER`
- Public client `clearance-swagger-client` with password and authorization-code flows

If the realm was already imported, Keycloak will not replace it on a later startup. Remove
and re-import the realm from the Admin Console when changing the file.

## 3. Start MinIO

Download the native binary:

```bash
mkdir -p "$OPT_DIR/minio/bin" "$OPT_DIR/minio/data"
curl -fL -o "$OPT_DIR/minio/bin/minio" \
  https://dl.min.io/server/minio/release/linux-amd64/minio
chmod +x "$OPT_DIR/minio/bin/minio"
```

Start MinIO with the default local credentials:

```bash
MINIO_ROOT_USER=minioadmin \
MINIO_ROOT_PASSWORD=minioadmin \
"$OPT_DIR/minio/bin/minio" server "$OPT_DIR/minio/data" \
  --console-address ":9001"
```

The S3 API is at `http://localhost:9000`; the console is at `http://localhost:9001`.

The application creates the private `approved-certificates` bucket automatically. If MinIO
is unavailable at application startup, startup still succeeds and the next approval retries
the connection.

## 4. Start the application

From the repository root:

```bash
mvn clean spring-boot:run
```

Health check:

```bash
curl -sS http://localhost:8081/actuator/health | jq
```

Expected status: `UP`.

Swagger UI:

```text
http://localhost:8081/swagger-ui.html
```

OpenAPI JSON:

```text
http://localhost:8081/v3/api-docs
```

## Configuration

All configuration is in `src/main/resources/application.yml`.

| Variable | Default | Purpose |
|---|---|---|
| `DB_URL` | `jdbc:mysql://localhost:3306/clearance_db?...` | JDBC URL |
| `DB_USERNAME` | `clearance` | Database user |
| `DB_PASSWORD` | `clearance` | Database password |
| `KEYCLOAK_ISSUER_URI` | `http://localhost:8080/realms/clearance-realm` | JWT issuer |
| `KEYCLOAK_JWK_SET_URI` | `http://localhost:8080/realms/clearance-realm/protocol/openid-connect/certs` | JWK set |
| `MINIO_ENDPOINT` | `http://localhost:9000` | MinIO S3 endpoint |
| `MINIO_ACCESS_KEY` | `minioadmin` | MinIO access key |
| `MINIO_SECRET_KEY` | `minioadmin` | MinIO secret key |
| `MINIO_BUCKET` | `approved-certificates` | Private certificate bucket |

## API

| Method | Path | Access | Purpose |
|---|---|---|---|
| `POST` | `/api/v1/clearances` | `APPLICANT` | Submit a request in `PENDING` state |
| `PATCH` | `/api/v1/clearances/{id}/review` | `APPROVER` | Approve or reject a pending request |
| `GET` | `/api/v1/clearances/{id}/download` | Owner or `APPROVER` | Download an approved PDF |
| `GET` | `/api/v1/clearances/verify/{verificationCode}` | Public | Verify a certificate UUID |

### Obtain access tokens

Start a new terminal and load both tokens:

```bash
TOKEN_ENDPOINT=http://localhost:8080/realms/clearance-realm/protocol/openid-connect/token

APPLICANT_TOKEN=$(curl -sS -X POST "$TOKEN_ENDPOINT" \
  -H "Content-Type: application/x-www-form-urlencoded" \
  --data-urlencode "grant_type=password" \
  --data-urlencode "client_id=clearance-swagger-client" \
  --data-urlencode "username=student1" \
  --data-urlencode "password=password" | jq -r '.access_token')

APPROVER_TOKEN=$(curl -sS -X POST "$TOKEN_ENDPOINT" \
  -H "Content-Type: application/x-www-form-urlencoded" \
  --data-urlencode "grant_type=password" \
  --data-urlencode "client_id=clearance-swagger-client" \
  --data-urlencode "username=admin1" \
  --data-urlencode "password=password" | jq -r '.access_token')

test "$APPLICANT_TOKEN" != "null"
test "$APPROVER_TOKEN" != "null"
```

For Swagger UI, click **Authorize**, and paste the token for the role you want to use.
The scheme is an HTTP Bearer JWT, so no OAuth redirect is required.

### Submit a request

```bash
CREATE_RESPONSE=$(curl -sS -X POST http://localhost:8081/api/v1/clearances \
  -H "Authorization: Bearer $APPLICANT_TOKEN" \
  -H "Content-Type: application/json" \
  -d '{
        "applicantFullName": "Ada Student",
        "organizationUnit": "Department of Engineering",
        "purpose": "Graduation clearance"
      }')

echo "$CREATE_RESPONSE" | jq
REQUEST_ID=$(echo "$CREATE_RESPONSE" | jq -r '.id')
```

Expected HTTP status: `201 Created`; `status` is `PENDING`.

### Approve the request

```bash
APPROVAL_RESPONSE=$(curl -sS -X PATCH \
  "http://localhost:8081/api/v1/clearances/${REQUEST_ID}/review" \
  -H "Authorization: Bearer $APPROVER_TOKEN" \
  -H "Content-Type: application/json" \
  -d '{
        "decision": "APPROVED",
        "approverRemarks": "Documents verified"
      }')

echo "$APPROVAL_RESPONSE" | jq
VERIFICATION_CODE=$(echo "$APPROVAL_RESPONSE" | jq -r '.verificationCode')
```

Approval performs this sequence atomically from the API consumer's perspective:

1. Generate the verification UUID.
2. Render the PDF in memory.
3. Upload `certificates/{year}/{requestId}.pdf` to MinIO.
4. Commit the `APPROVED` state and verification metadata to MySQL.

If MinIO fails, the transaction rolls back and the response is `503 Service Unavailable`.

### Verify publicly

No token is required:

```bash
curl -sS \
  "http://localhost:8081/api/v1/clearances/verify/${VERIFICATION_CODE}" | jq
```

Expected fields include `"status": "VALID"`, applicant name, organization unit, approval
time, and approver username. An unknown UUID returns `404 Not Found`.

### Download the PDF

The owner may download their own certificate; any `APPROVER` may download any approved
certificate.

```bash
curl -sS \
  -H "Authorization: Bearer $APPLICANT_TOKEN" \
  "http://localhost:8081/api/v1/clearances/${REQUEST_ID}/download" \
  -o clearance.pdf

head -c 5 clearance.pdf
file clearance.pdf
```

The PDF starts with `%PDF-` and is returned as `application/pdf`.

### Reject a request

Create another pending request, then:

```bash
curl -sS -X PATCH \
  "http://localhost:8081/api/v1/clearances/${REQUEST_ID}/review" \
  -H "Authorization: Bearer $APPROVER_TOKEN" \
  -H "Content-Type: application/json" \
  -d '{
        "decision": "REJECTED",
        "approverRemarks": "Supporting document is missing"
      }' | jq
```

No PDF is rendered and no MinIO object is written for a rejected request.

### Verify the immutable-state rule

Repeat an approval or rejection on an already-processed request:

```bash
curl -sS -o /tmp/repeat.json -w '%{http_code}\n' -X PATCH \
  "http://localhost:8081/api/v1/clearances/${REQUEST_ID}/review" \
  -H "Authorization: Bearer $APPROVER_TOKEN" \
  -H "Content-Type: application/json" \
  -d '{"decision":"APPROVED","approverRemarks":"Duplicate attempt"}'

cat /tmp/repeat.json | jq
```

Expected result: `409 Conflict` with error code `BUSINESS_RULE_VIOLATION`.

### Invalid input

```bash
curl -sS -o /tmp/invalid.json -w '%{http_code}\n' -X POST \
  http://localhost:8081/api/v1/clearances \
  -H "Authorization: Bearer $APPLICANT_TOKEN" \
  -H "Content-Type: application/json" \
  -d '{"applicantFullName":"","organizationUnit":"","purpose":""}'

cat /tmp/invalid.json | jq
```

Expected result: `400 Bad Request` with error code `VALIDATION_ERROR`.

## Failure scenario: MinIO unavailable

1. Stop the MinIO process with `Ctrl+C`.
2. Create a new pending request with the applicant token.
3. Approve it with the approver token.

The response should be `503 Service Unavailable` with:

```json
{
  "status": 503,
  "errorCode": "COMPONENT_UNAVAILABLE",
  "failedComponent": "MINIO_STORAGE"
}
```

Confirm that the database transaction rolled back:

```bash
mysql -u clearance -p clearance_db -e \
  "SELECT id, status, verification_code, certificate_object_key
   FROM clearance_requests ORDER BY id DESC LIMIT 5;"
```

The failed request remains `PENDING` with `verification_code` and
`certificate_object_key` set to `NULL`.

Start MinIO again and repeat the same approval request. The service reconnects, creates the
bucket if needed, and completes the approval.

## Tests

Run the complete integration suite without Keycloak, MySQL, or MinIO:

```bash
mvn clean test
```

The suite covers:

- End-to-end approval, in-memory PDF generation (`%PDF-`), storage upload, MySQL/H2 update,
  public verification, and authenticated download
- Blank submission fields (`400`) and immutable processed requests (`409`)
- Simulated MinIO failure (`503`, `MINIO_STORAGE`) with database rollback to `PENDING`
- Structured `401`, `403`, and `404` responses
- Keycloak realm-role and `preferred_username` JWT conversion
- Public OpenAPI JSON and Swagger UI access

Expected result:

```text
Tests run: 6, Failures: 0, Errors: 0, Skipped: 0
```

## Error response contract

All handled errors use one JSON shape:

```json
{
  "timestamp": "2026-12-07T10:15:30Z",
  "status": 409,
  "errorCode": "BUSINESS_RULE_VIOLATION",
  "failedComponent": null,
  "message": "Clearance request 42 has already been processed.",
  "path": "/api/v1/clearances/42/review"
}
```

Handled statuses: `400`, `401`, `403`, `404`, `409`, and `503`. Stack traces are logged
server-side but never returned to clients.
