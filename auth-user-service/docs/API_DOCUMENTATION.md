# Auth & User Service API

Base URL: `http://localhost:8081`. Bodies are JSON. Protected endpoints need `Authorization: Bearer <accessToken>`.

## User object
```json
{"id":1,"fullName":"Abebe Kebede","email":"abebe@example.com","phoneNumber":"+251911000000",
 "role":"VOLUNTEER","createdAt":"2026-12-28T10:00:00Z","updatedAt":"2026-12-28T10:00:00Z"}
```
The password and its hash are never returned.

## POST /api/auth/register (public)
```json
{"fullName":"Abebe Kebede","email":"abebe@example.com","password":"password123","phoneNumber":"+251911000000"}
```
- `fullName`: required, max 100. `email`: required, valid, max 254, stored in lower case.
- `password`: required, 8 to 72 characters and at most 72 UTF-8 bytes. `phoneNumber`: optional, 7 to 15 digits.
- The role is always `VOLUNTEER`. A `role` field in the request is ignored.

**201** user object. **400** validation or malformed JSON. **409** email already registered.

## POST /api/auth/login (public)
```json
{"email":"abebe@example.com","password":"password123"}
```
**200**
```json
{"accessToken":"eyJ...","tokenType":"Bearer","expiresInSeconds":3600,"user":{"id":1,"role":"VOLUNTEER"}}
```
(`user` is the full user object.) **400** missing field. **401** wrong email or password.

## GET /api/users/me (any signed-in user)
No body. **200** user object. **401** missing, invalid or expired token.

## PUT /api/users/me (any signed-in user)
```json
{"fullName":"Abebe K.","phoneNumber":"+251922000000"}
```
This replaces both fields, so leaving out `phoneNumber` clears it. Email and role cannot be changed here.
**200** updated user. **400** validation. **401** no valid token.

## GET /api/users/{id} (self, ADMIN or COORDINATOR)
**200** user. **400** id is not a number. **401** no valid token. **403** not allowed. **404** not found.

## PATCH /api/users/{id}/role (ADMIN)
```json
{"role":"ORGANIZER"}
```
Values: `ADMIN`, `ORGANIZER`, `VOLUNTEER`, `COORDINATOR`.
**200** updated user. **400** missing or unknown role. **401**. **403** not an admin. **404**. **409** changing your own role.

The target user must **log in again** to get a token with the new role. The old token keeps the old role until it expires.

## GET /actuator/health (public)
**200** `{"status":"UP"}` (may also list health groups). **503** when a dependency such as the database is down.

## Error format
```json
{"status":400,"title":"Bad Request","detail":"Validation failed","instance":"/api/auth/register",
 "errors":{"email":"must be a well-formed email address"}}
```
`errors` appears only for field validation. **401 and 403 caused by the security filters or `@PreAuthorize`** have an empty body; check the status code and the `WWW-Authenticate` header.

## Postman walkthrough
1. Create an environment variable `baseUrl` = `http://localhost:8081`.
2. `POST {{baseUrl}}/api/auth/register` with the register body (Body → raw → JSON). Expect 201. Send it again: 409.
3. `POST {{baseUrl}}/api/auth/login`. In the request's post-response script add:
   `pm.environment.set("token", pm.response.json().accessToken);`
4. `GET {{baseUrl}}/api/users/me` with Authorization → Bearer Token → `{{token}}`. Expect 200.
5. `PUT {{baseUrl}}/api/users/me`. Expect 200.
6. `GET {{baseUrl}}/api/users/1` while signed in as a different volunteer. Expect 403.
7. Log in with `ADMIN_EMAIL` and `ADMIN_PASSWORD`, then `PATCH {{baseUrl}}/api/users/{id}/role`. Expect 200.
8. `GET {{baseUrl}}/actuator/health`. Expect 200.
