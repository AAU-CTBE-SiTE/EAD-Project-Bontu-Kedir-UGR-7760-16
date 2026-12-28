# Auth & User Service: Learning Guide

## 1. Architecture
```
Client -> Security filter chain -> Controller -> Service -> Repository -> PostgreSQL
                                      |             |
                                  DTO + @Valid   JwtService, PasswordEncoder
```
Each layer has one job: controllers speak HTTP, services hold the rules, repositories talk to the database. This service owns the user tables. Other services must call its API and never read its database.

## 2. Packages and classes
| Class | Job |
|---|---|
| `AuthUserServiceApplication` | Starts Spring Boot and scans `com.bontu.evms.auth` |
| `config/SecurityConfig` | Which URLs are public, how tokens become roles, BCrypt bean |
| `config/JwtConfig` | Builds the signing key, token encoder and decoder |
| `config/AdminInitializer` | Creates the first admin at startup |
| `security/JwtService` | Creates tokens |
| `security/DatabaseUserDetailsService` | Loads a user for Spring Security during login |
| `user/User`, `Role` | Database entity and the four roles |
| `user/UserRepository` | Database access |
| `user/UserService` | Business rules |
| `user/AuthController`, `UserController` | REST endpoints |
| `user/dto/*` | Shapes of requests and responses |
| `exception/GlobalExceptionHandler` | Turns exceptions into HTTP errors |

**Why DTOs?** Returning `User` directly would leak `passwordHash`. Accepting `User` directly would let a client set `role`.

## 3. Registration, traced
Request: `POST /api/auth/register` with `{"fullName":"Abebe","email":"Abebe@Example.com","password":"password123","role":"ADMIN"}`

1. The security filter chain sees this URL is `permitAll` and lets it through.
2. Spring MVC calls `AuthController.register`. Jackson turns the JSON into a `RegisterRequest`. That record has no `role`, so `ADMIN` is silently ignored.
3. `@Valid` checks the annotations. If any fail, the controller body never runs and the handler returns 400.
4. `UserService.register` lower-cases the email to `abebe@example.com`, checks the password's byte length, and calls `users.existsByEmail` (409 if true).
5. `passwordEncoder.encode` produces a BCrypt hash.
6. A `User` is created with `Role.VOLUNTEER`, and `saveAndFlush` makes Hibernate run `insert into users ...`. PostgreSQL assigns the id.
7. `UserResponse.from(user)` copies the safe fields. The client gets 201.

If two identical requests race past step 4, the unique constraint rejects the second insert and the handler returns 409.

## 4. Login
1. `AuthController.login` calls `UserService.login`.
2. `AuthenticationManager.authenticate` receives the email and raw password.
3. It asks `DatabaseUserDetailsService` for the stored hash.
4. It calls `passwordEncoder.matches(raw, hash)`. Failure throws an `AuthenticationException`, which becomes 401.
5. `JwtService.createToken` signs a token, returned in `AuthResponse`.

## 5. JWT
A token is `header.payload.signature`. The payload holds `iss` (who issued it), `sub` (user id), `iat`, `exp` and `role`. It is **signed, not encrypted**: anyone holding it can read it, so it carries no secrets. The signature is HMAC-SHA256 with `JWT_SECRET`; changing one character of the payload breaks verification.

The server stores no sessions (**stateless**). The trade-off is that a token cannot be revoked before it expires, so lifetimes are kept short.

## 6. How Spring Security filters a request
Filters run before any controller:
1. `BearerTokenAuthenticationFilter` reads `Authorization: Bearer ...`.
2. `JwtDecoder` checks signature, expiry and issuer. A bad token gives 401.
3. `roleConverter` turns `"role":"ADMIN"` into the authority `ROLE_ADMIN`.
4. The result is stored in the `SecurityContext` for this request only.
5. The URL rules run: anything not public needs authentication.
6. `@PreAuthorize` then checks finer rules on the method, such as "admin, coordinator, or your own id". Failure gives 403.

401 means "I don't know who you are". 403 means "I know, and you may not".

CSRF protection is off because the browser does not attach a Bearer header automatically, unlike a cookie. If you later store the token in a cookie, turn CSRF protection back on.

## 7. BCrypt
BCrypt is a deliberately slow, salted, one-way hash. A stored value looks like `$2a$10$<22 chars salt><31 chars hash>`: algorithm, cost (2^10 rounds), salt, result. The salt is random, so the same password hashes differently each time. `matches` re-hashes the attempt with the stored salt and compares. BCrypt only handles 72 **bytes**; an Amharic letter takes 3, which is why the service checks bytes and not just characters.

## 8. Controller, service, repository
`UserController.me` reads the id from the token and calls `userService.getById`, which calls `users.findById`, which Spring Data implements for you. The id comes from the verified token, never from the request body, so users cannot edit someone else's `/me`.

## 9. IoC and dependency injection
**Inversion of Control:** you do not write `new UserService(...)` in the application. The Spring container creates objects (**beans**) and connects them. **Constructor injection:** `UserService` lists what it needs as constructor parameters. Fields can be `final`, and tests can pass mocks (see `UserServiceTest`).

Beans come from two places: classes marked `@Service`, `@Component`, `@RestController` or `@Configuration`, and methods marked `@Bean` (used for library classes such as `BCryptPasswordEncoder`).

## 10. JPA and Hibernate
JPA is the specification; Hibernate implements it; Spring Data JPA generates repositories on top. `User` maps to table `users`; `fullName` becomes column `full_name`. `existsByEmail` is a **derived query**: Spring builds it from the method name. `@Transactional` makes a method's database work succeed or fail together. `ddl-auto=update` is for development only.

## 11. Annotations
| Annotation | Why |
|---|---|
| `@SpringBootApplication` | Auto-configuration and component scanning |
| `@Configuration`, `@Bean` | Declare beans in code |
| `@RestController`, `@RequestMapping` | HTTP endpoints returning JSON |
| `@RequestBody`, `@PathVariable`, `@Valid` | Bind and validate input |
| `@AuthenticationPrincipal` | Inject the verified JWT |
| `@EnableMethodSecurity`, `@PreAuthorize` | Method-level authorization |
| `@Entity`, `@Id`, `@Column`, `@Enumerated` | Database mapping |
| `@CreationTimestamp`, `@UpdateTimestamp` | Hibernate fills the times |
| `@Value` | Read a property or environment variable |
| `@RestControllerAdvice`, `@ExceptionHandler` | Central error handling |

## 12. Exceptions
The service throws `ResponseStatusException` (400, 404, 409). `GlobalExceptionHandler` extends `ResponseEntityExceptionHandler`, which formats those and standard MVC errors as `ProblemDetail`. It adds field errors, the login 401 and the database conflict 409. It has no catch-all, so access-denied errors still reach Spring Security.

## 13. Run and test
### Create the database (run in `psql` as the postgres superuser)
```sql
CREATE USER evms_auth_user WITH PASSWORD 'choose-a-password';
CREATE DATABASE evms_auth OWNER evms_auth_user;
```
### Run (PowerShell, inside `auth-user-service`)
```powershell
$env:DB_USERNAME="evms_auth_user"
$env:DB_PASSWORD="choose-a-password"
$bytes = New-Object byte[] 48
[Security.Cryptography.RandomNumberGenerator]::Create().GetBytes($bytes)
$env:JWT_SECRET = [Convert]::ToBase64String($bytes)
$env:ADMIN_EMAIL="admin@example.com"       # optional
$env:ADMIN_PASSWORD="a-long-admin-password" # optional, 12+ characters
.\mvnw.cmd spring-boot:run
```
`.env.example` lists the variables. Spring does **not** load `.env` files by itself. A newly generated secret invalidates old tokens.

### Test
```powershell
.\mvnw.cmd clean test
```
| Test | Needs PostgreSQL? |
|---|---|
| `UserServiceTest` (Mockito) | No |
| `JwtServiceTest` (plain Java) | No |
| `UserApiIntegrationTest` (full app, H2 in memory) | No |

H2 is not PostgreSQL, so also run the Postman walkthrough in `API_DOCUMENTATION.md` against the real database.

## 14. Limitations and decisions
- Spring Security's own JWT support is used instead of a separate JWT library, so versions are managed by Spring Boot.
- HS256 uses one shared secret. A service that can verify tokens could also forge them. Before other services verify tokens, consider RS256 (private key here, public key elsewhere).
- No logout, refresh tokens, password change or reset, email verification, or login rate limiting.
- Role changes apply at the next login.
- Registration reveals whether an email is taken (409).
