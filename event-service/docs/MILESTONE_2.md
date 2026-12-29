# Event Service: Milestone 2

JWT security, event creation, view by id and "my events". No update, publish, cancel, delete, search or
public listing yet (`GET /api/events` arrives in Milestone 4).

## JWT contract (must match Auth Service)
HS256 · secret = raw UTF-8 bytes of `JWT_SECRET`, at least 32 · issuer `evms-auth` · `sub` = numeric user id ·
claim `role` = ADMIN, ORGANIZER, VOLUNTEER or COORDINATOR · expiry required (60 s clock tolerance).
Any violation gives 401, even on public endpoints. Event Service never issues tokens or reads Auth's database.
Because HS256 is a shared secret, anyone holding it can also create tokens; keep it out of Git.

## Endpoints
| Endpoint | Who | Success |
|---|---|---|
| `POST /api/events` | ORGANIZER, ADMIN | 201 |
| `GET /api/events/{id}` | anyone; drafts only owner or ADMIN | 200 |
| `GET /api/events/mine?page=0&size=20` | ORGANIZER (own), ADMIN (all) | 200 |

Errors: 400 invalid input · 401 token · 403 role · 404 unknown or hidden draft. 401/403 have empty bodies.

## Request and response
```json
{"title":"Clean-up","description":"Park clean-up","category":"ENVIRONMENT","location":"Central Park",
 "startAt":"2027-02-10T09:00:00+03:00","endAt":"2027-02-10T13:00:00+03:00",
 "registrationDeadline":"2027-02-07T23:59:00+03:00","capacity":100,"requiredVolunteers":15}
```
The response adds `id`, `organizerId`, `status`, `registrationOpen`, `version`, `createdAt`, `updatedAt`.
Times come back in UTC. A page is `{"items":[],"page":0,"size":20,"totalItems":0,"totalPages":0}`.

## Validation
Text required (title 150, description 2000, location 200) · category EDUCATION, ENVIRONMENT, HEALTH,
COMMUNITY or OTHER · capacity and requiredVolunteers at least 1, volunteers not above capacity ·
endAt after startAt · registrationDeadline in the future and not after startAt. Page size 1 to 100.

## Request flow (POST /api/events)
1. Security filter reads the Bearer token; `JwtConfig` verifies it (401 if bad).
2. `SecurityConfig` turns `role` into `ROLE_...` and checks the URL rule (403 if not allowed).
3. `EventController` binds and validates the body (400), and takes the organizer id from `sub`.
4. `EventService` checks date and capacity rules using the injected `Clock`.
5. `Event` is created as DRAFT; `EventRepository` saves it; `EventResponse` is returned.

## Environment variables
`EVENT_DB_USERNAME`, `EVENT_DB_PASSWORD`, `JWT_SECRET`; optional `EVENT_DB_URL`, `EVENT_TEST_DB_URL`.
Set the secret once so every new terminal gets the same value (stored in your Windows user settings):

```powershell
$bytes = New-Object byte[] 48
[Security.Cryptography.RandomNumberGenerator]::Create().GetBytes($bytes)
[Environment]::SetEnvironmentVariable("JWT_SECRET", [Convert]::ToBase64String($bytes), "User")
```
Then open new terminals (restart the IDE if you use its terminal).

## Test and run (inside event-service)
```powershell
.\mvnw.cmd clean test       # uses its own test secret
.\mvnw.cmd spring-boot:run  # needs JWT_SECRET
```

## Manual check
Start Auth Service (8081) with its database variables, the same `JWT_SECRET`, `ADMIN_EMAIL` and
`ADMIN_PASSWORD`. Start Event Service (8082). Then, in a third window:

```powershell
$auth = "http://localhost:8081/api"; $api = "http://localhost:8082/api/events"
function Send($method, $url, $body, $headers) {
  Invoke-RestMethod -Method $method -Uri $url -Headers $headers -ContentType "application/json" -Body ($body | ConvertTo-Json)
}
$pw = Read-Host "Password for the test organizer (8+ characters)"
$user = Send POST "$auth/auth/register" @{fullName="Org One"; email="org1@example.com"; password=$pw}
$admin = Send POST "$auth/auth/login" @{email=(Read-Host "Admin email"); password=(Read-Host "Admin password")}
Send PATCH "$auth/users/$($user.id)/role" @{role="ORGANIZER"} @{Authorization="Bearer $($admin.accessToken)"}
$org = Send POST "$auth/auth/login" @{email="org1@example.com"; password=$pw}   # new token carries the new role
$h = @{Authorization="Bearer $($org.accessToken)"}

$event = Send POST $api @{title="Clean-up"; description="Park"; category="ENVIRONMENT"; location="Park"
  startAt="2027-02-10T06:00:00Z"; endAt="2027-02-10T10:00:00Z"; registrationDeadline="2027-02-07T00:00:00Z"
  capacity=100; requiredVolunteers=15} $h
Invoke-RestMethod "$api/$($event.id)" -Headers $h
Invoke-RestMethod "$api/mine" -Headers $h
Invoke-RestMethod "$api/$($event.id)"    # no token: expect 404, it is a draft
```
