# Event Service: Milestone 1

Contains: Spring Boot skeleton on port 8082, PostgreSQL configuration, the `events` table
(Flyway) and a health check. No event APIs and no security yet, so do not expose it publicly.

## Create the databases
Run each statement separately, as the postgres superuser (psql or pgAdmin's Query Tool):

    CREATE USER evms_event_user WITH PASSWORD 'choose-a-password';
    CREATE DATABASE evms_event OWNER evms_event_user;
    CREATE DATABASE evms_event_test OWNER evms_event_user;

## Run and test (PowerShell, inside event-service)

    $env:EVENT_DB_USERNAME="evms_event_user"
    $env:EVENT_DB_PASSWORD="choose-a-password"
    .\mvnw.cmd clean test
    .\mvnw.cmd spring-boot:run

In a second terminal: `Invoke-RestMethod http://localhost:8082/actuator/health`

## How it works
- On startup Flyway runs any new script in `db/migration` once and records it in `flyway_schema_history`.
- Never edit a migration after it has run. Add `V2__...sql` instead.
- `ddl-auto=validate` will check the `Event` entity against the table from Milestone 2.
- CHECK constraints are a last line of defence; Java validation arrives with the APIs.

## Future Volunteer Service rules (not implemented here)
- `registrationDeadline` closes **new applications**.
- **Pending applications** can still be approved until `startAt`.
