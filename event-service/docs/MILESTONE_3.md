# Event Service - Milestone 3

## Overview
Implements event updates, publishing, cancellation, deletion, authorization, validation, and optimistic locking.

## API Endpoints

| Method | Endpoint | Description |
|---|---|---|
| PUT | /api/events/{id} | Update an event |
| PATCH | /api/events/{id}/publish | Publish a draft |
| PATCH | /api/events/{id}/cancel | Cancel a published event |
| DELETE | /api/events/{id}?version={version} | Delete a draft |

## Authorization
- Organizers manage their own events.
- Administrators can manage all events.
- Volunteers and anonymous users cannot perform management operations.
- Other organizers cannot manage another organizer's events.

## Lifecycle Rules
- New events start as DRAFT.
- Draft events can be updated, published, or deleted.
- Only published events can be cancelled.
- Published events cannot be edited after they start.
- Published capacity can increase but cannot decrease.
- Cancelled and completed events are read-only.
- Invalid state transitions return HTTP 409 Conflict.

## Validation and Concurrency
- Event dates and registration deadlines are validated.
- Required volunteer count must be compatible with capacity.
- New or changed registration deadlines must be in the future.
- Clients must provide the current event version.
- Stale versions return HTTP 409 Conflict.
- JPA @Version provides optimistic locking.

## Testing
The EventManagementApiTest class adds 17 management API tests.

Complete Event Service test results:
- Total: 38
- Failures: 0
- Errors: 0
- Skipped: 0

## Running Tests

From the event-service directory:

    .\mvnw.cmd test