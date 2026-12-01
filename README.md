# rumi-iam-service

Identity & Access Management service of **Rumi**, the structural monitoring platform by Kuntur Labs.

| | |
|---|---|
| Bounded context | Identity & Access Management |
| Port | `8084` |
| Gateway routes | `/api/v1/authentication/**`, `/api/v1/users/**`, `/api/v1/device-tokens/**` |
| Base package | `com.rumi.iam` |
| Database | PostgreSQL `iamdb` (in-memory H2 with the `dev` profile) |

## Purpose

Registers administrators (US01), signs users in (US02), recovers forgotten passwords with single-use links (US03),
keeps the Firebase tokens of the users' devices so that Notification can push earthquake alerts (US14) and links users
to their buildings from the events of Building Management. Sign-in issues
the HS256 JWT that
[`rumi-api-gateway`](https://github.com/upc-pre-202610-1asi0657-grupo4-Rumi/rumi-api-gateway) validates locally on every
request.

## Origin

New service. It has no code in the modular monolith
[`rumi-backend`](https://github.com/upc-pre-202610-1asi0657-grupo4-Rumi/rumi-backend); it is one of the
bounded contexts of the target architecture defined when the monolith was decomposed.

## Endpoints

`/api/v1/authentication/**` is public behind the gateway (no token). `/api/v1/device-tokens/**` and
`/api/v1/users/**` need a valid token: the gateway validates it and passes the user id in `X-User-Id`.

| Verb | Path | Description | Request | Response | User story | Status |
|---|---|---|---|---|---|---|
| POST | `/api/v1/authentication/sign-up` | Register an administrator | `SignUpRequest` | `201` `UserResponse` | US01 | implemented |
| POST | `/api/v1/authentication/resident-sign-up` | Register a resident, with no buildings | `SignUpRequest` | `201` `UserResponse` | US06 | implemented |
| POST | `/api/v1/authentication/sign-in` | Sign in and get a token | `SignInRequest` | `200` `AuthenticationResponse` | US02 | implemented |
| POST | `/api/v1/authentication/forgot-password` | Request a password reset link | `ForgotPasswordRequest` | `202`, empty body | US03 | implemented |
| POST | `/api/v1/authentication/reset-password` | Set a new password with a reset link | `ResetPasswordRequest` | `204`, empty body | US03 | implemented |
| POST | `/api/v1/device-tokens` | Register the device of the signed-in user | `DeviceTokenRequest` | `201` / `200` `DeviceTokenResponse` | US14 | implemented |
| POST | `/api/v1/users/me/token` | Reissue the token of the signed-in user with its current buildings | none (`Authorization: Bearer`) | `200` `AuthenticationResponse` | US04 | implemented |
| PUT | `/api/v1/users/me/alert-phone` | Give or change the phone for the SMS of emergency alerts, with consent | `AlertPhoneRequest` | `200` `AlertPhoneResponse` | none | implemented |
| GET | `/api/v1/users/me/alert-phone` | Read the alert phone, masked | none | `200` `AlertPhoneResponse` / `404` | none | implemented |
| DELETE | `/api/v1/users/me/alert-phone` | Withdraw the consent and delete the number | none | `204`, empty body | none | implemented |
| POST | `/api/v1/platform/users/{id}/session-revocation` | Revoke every token of a user (PLATFORM_ADMIN) | `PlatformReasonRequest` | `204` | T10a | implemented |
| POST | `/api/v1/platform/users/{id}/suspension` | Suspend a user (PLATFORM_ADMIN) | `PlatformConfirmedRequest` | `204` | T10a | implemented |
| DELETE | `/api/v1/platform/users/{id}/suspension` | Reactivate a suspended user (PLATFORM_ADMIN) | `PlatformReasonRequest` | `204` | T10a | implemented |
| GET | `/api/v1/platform/audit` | Actions of the platform (both platform roles) | `actorId`, `subjectUserId`, `types`, `from`, `to`, `page`, `size` | `200` `AuditPageResponse` | T10b | implemented |
| GET | `/api/v1/platform/audit/users/{id}` | Timeline of a user (both platform roles) | `types`, `from`, `to`, `page`, `size` | `200` `AuditPageResponse` | T10b | implemented |
| GET | `/api/v1/platform/users` | List users (both platform roles) | `q`, `role`, `status`, `subscribed`, `sort`, `dir`, `page`, `size` | `200` `PlatformUserPageResponse` | T10c | implemented |
| GET | `/api/v1/platform/users/summary` | Totals and sign-ups of the last 12 months (both) | none | `200` `UserSummaryResponse` | T10c | implemented |
| GET | `/api/v1/platform/users/{id}` | Detail of a user (both) | none | `200` `PlatformUserDetailResponse` | T10c | implemented |
| PATCH | `/api/v1/platform/users/{id}` | Correct the name, remove the alert phone (both) | `UpdatePlatformUserRequest` | `204` | T10c | implemented |
| POST | `/api/v1/platform/users/{id}/password-reset` | Send a reset link (both) | `PlatformReasonRequest` | `202` | T10c | implemented |
| POST | `/api/v1/platform/users/{id}/activation` | Resend the activation link (both) | `PlatformReasonRequest` | `202` | T10c | implemented |
| POST | `/api/v1/platform/users` | Create an ADMINISTRATOR or RESIDENT (PLATFORM_ADMIN) | `CreatePlatformUserRequest` | `201` `CreatedAccountResponse` | T10c | implemented |
| PATCH | `/api/v1/platform/users/{id}/role` | Change ADMINISTRATOR ↔ RESIDENT (PLATFORM_ADMIN) | `ChangeRoleRequest` | `204` | T10c | implemented |
| POST | `/api/v1/platform/users/{id}/anonymization` | Anonymize a user (PLATFORM_ADMIN) | `PlatformConfirmedRequest` | `204` | T10c | implemented |
| GET | `/api/v1/platform/support-accounts` | List the support accounts (PLATFORM_ADMIN) | none | `200` `SupportAccountResponse[]` | T10c | implemented |
| POST | `/api/v1/platform/support-accounts` | Create a support account (PLATFORM_ADMIN) | `CreateSupportAccountRequest` | `201` `CreatedAccountResponse` | T10c | implemented |
| POST | `/api/v1/platform/communications/email` | Email a user or every active user of a role, with an optional PDF (PLATFORM_ADMIN) | `multipart/form-data` | `202` `PlatformEmailResponse` | T10e | implemented |
| GET | `/api/v1/authentication/health` | Check that the service is running | none | `200` `HealthResponse` | none | skeleton |

Implemented functional endpoints: 27. Skeleton endpoints: 1. The rest of `/api/v1/platform/**` lives in other services
(buildings in Building, subscriptions in Billing, SMS in Notification).

### Sign-up (US01)

```json
POST /api/v1/authentication/sign-up
{
  "email": "ana.torres@rumi.pe",
  "password": "Sismo-Seguro-2026",
  "fullName": "Ana Torres"
}
```

```json
201 Created
{
  "id": "7d3c5b1e-2f4a-4c8e-9b6d-1a2b3c4d5e6f",
  "email": "ana.torres@rumi.pe",
  "fullName": "Ana Torres",
  "role": "ADMINISTRATOR"
}
```

- Every new user is an `ADMINISTRATOR` with no buildings. A building is added when the administrator registers it
  (see [Building membership](#building-membership)).
- `resident-sign-up` creates a `RESIDENT` with the same rules and no buildings. A resident reaches no building until
  it accepts an invitation of the building's administrator (`POST /api/v1/invitations/accept` in rumi-building-service);
  then it calls `POST /api/v1/users/me/token` to get the building in its token. Email verification and a limit on
  sign-up attempts are pending (they come with Cognito).
- The email is stored trimmed and in lowercase, and must be unique: `409 Conflict` otherwise.
- The password must have **at least 8 characters** (code points) and **at most 72 bytes** in UTF-8, the part BCrypt
  uses. It is stored only as a BCrypt hash.
- No `Location` header yet: `GET /api/v1/users/{id}` does not exist.

### Sign-in (US02)

```json
POST /api/v1/authentication/sign-in
{
  "email": "ana.torres@rumi.pe",
  "password": "Sismo-Seguro-2026"
}
```

```json
200 OK
{
  "userId": "7d3c5b1e-2f4a-4c8e-9b6d-1a2b3c4d5e6f",
  "email": "ana.torres@rumi.pe",
  "role": "ADMINISTRATOR",
  "token": "<jwt>",
  "tokenType": "Bearer",
  "expiresAt": "2026-10-29T15:15:00Z",
  "buildingIds": []
}
```

An unknown email and a wrong password both answer `401` with the same detail, `Invalid email or password.`
`buildingIds` is the same list as the `buildingIds` claim of the token.

### Building membership

IAM fills `user_building_ids`, and so the `buildingIds` claim, from the events of rumi-building-service:

| Event | Queue (dead letters in `<queue>.dlq`) | Effect | Status |
|---|---|---|---|
| `BuildingRegistered` | `rumi.iam.building-registered`, bound to `rumi.building-management.events` with `building-management.building.registered` | The administrator who registered the building is linked to it | implemented |
| `ResidentJoinedBuilding` | `rumi.iam.resident-joined-building`, bound with `building-management.resident.joined` | The resident who accepted an invitation is linked to the building | implemented |

- Building publishes through a transactional outbox, so an event can arrive more than once. IAM applies each
  `eventId` once (`processed_events`) and the key of `user_building_ids` avoids a duplicate link.
- An event for an unknown user or for a user with the wrong role (`BuildingRegistered` needs an administrator,
  `ResidentJoinedBuilding` a resident), or a malformed message, goes to the dead letter queue of its queue. Other
  failures are retried 3 times (1 s, 2 s) before going there.
- With the `dev` profile there is no RabbitMQ: the listener does not start, and the demo users come already linked.

### Alert contact (`AlertContactChanged`)

IAM publishes where the user gets the alerts of its buildings: its email, its devices (Firebase tokens) and its
alert phone (only with consent). rumi-notification-service keeps them, emails the `HIGH` and `CRITICAL` alerts of
those buildings (task 2 of EmailSender), pushes them to each device (T7) and sends the `CRITICAL` ones by SMS.

| | |
|---|---|
| Exchange | `rumi.iam.events` (topic, durable). IAM declares no queue on it: each consumer declares and binds its own |
| Routing key | `iam.alert-contact.changed` |
| Message | JSON, `messageId` = `eventId`, `type` = `AlertContactChanged`, no Java type headers |
| Delivery | At least once, through the outbox; consumers discard an `eventId` (or an older `occurredAt`) already applied |

```json
{"eventId":"0b6f…","userId":"c1d2e3f4-a5b6-4c7d-8e9f-0a1b2c3d4e5f",
 "buildingIds":["7a9b3c1d-2e4f-4b6a-8c0d-1e2f3a4b5c6d"],"email":"ana.torres@rumi.pe","phone":"+51987654321",
 "devices":[{"token":"<Firebase token>","platform":"WEB","updatedAt":"2026-11-28T05:59:00Z"}],
 "occurredAt":"2026-11-28T06:00:00Z"}
```

- It is a **snapshot**, not a delta: `buildingIds` and `devices` list all the buildings and devices of the user.
  The consumer replaces what it holds for the user, so a later event with fewer buildings or devices deletes the
  ones that are gone. With no buildings, `email` and `phone` are `null` and `devices` is empty (they are not needed
  for anything). `phone` is `null` also when the user has not consented to the SMS (see "Alert phone").
- `updatedAt` of each device lets the consumer keep the newest owner of a token that moved between users, whatever
  order the two events arrive in.
- When it is published (implemented):
  - a user joins a building (`BuildingRegistered`, `ResidentJoinedBuilding`);
  - a member of a building registers a new device, a device that another user had (both users get an event), or a
    known device with another platform. Refreshing a known device (`POST /api/v1/device-tokens` again, which the
    app does on every start) publishes nothing;
  - a member of a building gives, changes or withdraws its alert phone. Consenting again with the same number
    publishes nothing.
- Pending: when IAM can change an email (with Cognito: the new address must be verified first), remove a resident
  from a building (`ResidentLeftBuilding`) or delete a device at sign-out, it publishes the same event; Notification
  needs no change.
- Personal data (Ley 29733): the email, the phone and the tokens are shared only for the alerts. The payload is not logged
  (only the type and the `eventId`; `toString` leaves out the tokens), and the outbox rows are deleted 7 days after
  being published or marked as failed.

### Outbox

IAM publishes its events through a transactional outbox (decision D3.9), the same pattern as rumi-building-service,
copied instead of shared so that each service deploys on its own:

- The event is written to `outbox_events` in the transaction that links the building: both are stored or neither.
- A relay (`rumi.outbox.relay.*`, every 2 s, 50 events per run) locks due rows with `FOR UPDATE SKIP LOCKED`, so
  several instances never publish the same row, and publishes each one with publisher confirms as a `mandatory`
  message: if no queue is bound yet (Notification has not started once), the event stays in the outbox.
- A failure is retried with exponential backoff (5 s doubling up to 10 min). After 10 attempts the event is marked
  as failed and logged with its type and `eventId`.
- Every day at 03:00 published **and failed** events older than 7 days (`OUTBOX_RETENTION`) are deleted. Building
  keeps failed events for inspection; IAM does not, because their payload carries an email.
- With the `dev` profile (`rumi.messaging.enabled=false`) the relay only logs the events.

### Token reissue

The building appears in the token only after IAM has processed the event, a moment after `POST /api/v1/buildings`
answers. **The frontend calls `POST /api/v1/users/me/token` after registering a building (and, once it exists,
after accepting an invitation), and retries briefly** (for example every 500 ms, up to 5 s) until `buildingIds`
contains the new building.

```
POST /api/v1/users/me/token
Authorization: Bearer <current token>
```

```json
200 OK
{
  "userId": "7d3c5b1e-2f4a-4c8e-9b6d-1a2b3c4d5e6f",
  "email": "ana.torres@rumi.pe",
  "role": "ADMINISTRATOR",
  "token": "<new jwt>",
  "tokenType": "Bearer",
  "expiresAt": "2026-10-29T16:15:00Z",
  "buildingIds": ["7a9b3c1d-2e4f-4b6a-8c0d-1e2f3a4b5c6d"]
}
```

- IAM validates the bearer token itself (signature and expiration) and checks that it belongs to `X-User-Id`.
- The new token keeps the `auth_time` of the password sign-in. **12 hours after the sign-in**
  (`TOKEN_REISSUE_MAX_SESSION_AGE`) the answer is `401` (`The session started more than 12 hours ago; sign in
  again`), so a stolen token cannot be renewed forever. Tokens without `auth_time` (issued before this change)
  cannot be reissued.
- Revoking tokens before they expire (`tokenVersion`) is not implemented yet.

### Password recovery (US03)

```json
POST /api/v1/authentication/forgot-password
{
  "email": "ana.torres@rumi.pe"
}
```

```
202 Accepted   (empty body)
```

```json
POST /api/v1/authentication/reset-password
{
  "token": "<value after #token= in the link>",
  "newPassword": "Nueva-Clave-Sismo-2026"
}
```

```
204 No Content   (empty body)
```

- `forgot-password` always answers `202`, whether the email is registered or not, so it does not reveal which emails
  exist. A malformed email gives `400`.
- The link is `${PASSWORD_RESET_BASE_URL}#token=<token>`, emailed in Spanish (see "Integración con Amazon SES").
  The token is in the URL fragment, so browsers do not send it to any server, access log or `Referer`. The frontend
  reads it from the fragment and posts it to `reset-password`. The token is 32 random bytes (`SecureRandom`) in
  URL-safe Base64; only its SHA-256 is stored. The link works **once** and for **30 minutes** (`PASSWORD_RESET_TTL`).
- A user gets at most **3 links per hour** (`PASSWORD_RESET_MAX_PER_HOUR`); more requests answer `202` and send
  nothing, and the earlier links keep working.
- Asking again invalidates the earlier unused links. A successful reset invalidates every other unused link too.
- The new password follows the same rule as sign-up. A weak password gives `400` and does not use up the link.
- An unknown, expired or already used link gives `400` with the same detail, `Invalid or expired token.`
- Access tokens issued before the reset stay valid until they expire (15 minutes): there is no revocation list yet.

The link is never written to the logs (the former development stand-in `LoggingPasswordResetNotifier`, which
logged it, is gone).

### Device tokens (US14)

Called through the gateway with `Authorization: Bearer <token>`; the gateway adds `X-User-Id`.

```json
POST /api/v1/device-tokens
{
  "token": "<Firebase Cloud Messaging registration token>",
  "platform": "ANDROID"
}
```

```json
201 Created
{
  "id": "5c1d7e9a-3b2f-4d6e-8a1c-9f0e2d4b6a8c",
  "platform": "ANDROID",
  "registeredAt": "2026-10-29T15:00:00Z"
}
```

- `platform` is `ANDROID`, `IOS` or `WEB`. The token has at most 1024 characters and is never returned or logged.
- Registering a token that is already known answers `200` with the same body. If it belonged to another user (the
  phone changed account), it moves to the signed-in user. A user can have many devices.
- A missing or malformed `X-User-Id` header gives `401`.

> **IAM trusts the gateway headers.** The gateway removes any `X-User-Id` sent by a client and sets it from a valid
> token, so in a real deployment IAM must only be reachable through the gateway, never exposed directly.

### Alert phone (SMS of emergency alerts)

The user may give a Peruvian mobile number where it gets an SMS of the `CRITICAL` alerts of its buildings. It is
optional and needs its **explicit consent** (Ley 29733): Notification sends SMS only to the numbers it gets from IAM
in `AlertContactChanged`, and IAM puts the number there only while the consent stands.

```json
PUT /api/v1/users/me/alert-phone
{"phone": "+51987654321", "smsConsent": true, "consentVersion": "sms-emergencia-v1"}
```

```json
200 OK
{"maskedPhone": "+51******321", "consentVersion": "sms-emergencia-v1", "consentedAt": "2026-11-29T15:00:00Z"}
```

- `phone`: E.164, Peruvian mobile only (`+519` and 8 digits). Spaces or dashes are rejected; the frontend sends the
  normalized number.
- `smsConsent` must be `true` and `consentVersion` the version of the text the frontend showed. Today the only one
  is `sms-emergencia-v1`, whose text the frontend shows next to the checkbox:
  > Acepto recibir en este número un SMS cuando Rumi detecte una anomalía crítica en mis edificios. Rumi usará el
  > número solo para estas alertas y lo borrará si retiro mi consentimiento. Rumi no es una alerta oficial.

  A new text gets a new version (and the constant `AlertPhone.CONSENT_VERSION`); an old version answers `400`.
- `consentedAt` (whole seconds) is the proof of when the user consented. Consenting again refreshes it.
- `GET` answers the masked number or `404`; `DELETE` withdraws the consent and **deletes the number** (`204`, also
  when there was none). Each change of the number publishes `AlertContactChanged`.
- The number is never answered or logged whole: responses, `toString` and logs show `+51******321`.
- Not verified: IAM does not send a code to check that the number belongs to the user (it would cost an SMS and needs
  an SMS sender in IAM). It is a follow-up, with Cognito.

### Platform accounts and revocation (T10a)

Two roles for the staff of Rumi, who reach only `/api/v1/platform/**` (the gateway gives them 403 everywhere else and
the services refuse them the data of every building, T11). Their tokens carry `buildingIds: []`.

| Role | Accounts | How they are created |
|---|---|---|
| `PLATFORM_ADMIN` ("Admin Rumi") | **At most 2** (principal and backup, to recover access if one is lost). The column `platform_admin_slot` (1 or 2, unique) makes the database itself refuse a third | Never by sign-up: by the bootstrap below |
| `PLATFORM_SUPPORT` ("Soporte Rumi") | Any number, each with a **mandatory access expiry date** (at most `PLATFORM_SUPPORT_MAX_ACCESS`, 90 days) | By a PLATFORM_ADMIN (endpoint in T10c); in the dev profile, also by the bootstrap |

**Account state.** Every user has a `status` (`PENDING_ACTIVATION`, `ACTIVE`, `SUSPENDED`, `EXPIRED`, `DELETED`) and
only an `ACTIVE` one signs in: a suspended, expired or not activated account answers `403` with the reason, and only
after the right password (a wrong password is the usual `401`, so the answer never tells whether an email exists).
`last_login_at` is updated on every sign-in.

**Revocation.** Tokens last 15 minutes and carry `tv`, the token version of the user. Revoking its sessions, suspending
it or the expiry of a support account raise the version and IAM writes it to Redis (`rumi:tv:<userId>`, internal
network); the gateway rejects with `401` any token whose `tv` is not the current version, so the tokens already issued
stop working at once (within the 10 s the gateway reuses a version). The write to Redis happens inside the transaction:
if Redis fails, the change rolls back, so old tokens are never left valid by mistake. IAM writes the version again on
every sign-in and, at startup, for every user with revoked tokens, in case Redis lost its data. `POST
/api/v1/users/me/token` refuses a token of an older version and a user that is not active.

**Support expiry.** Every `PLATFORM_SUPPORT_EXPIRY_CHECK` (1 minute) the support accounts past their date become
`EXPIRED` and their tokens are revoked; the sign-in already refuses them from that moment.

**Platform actions** (`PLATFORM_ADMIN` only; `PLATFORM_SUPPORT` gets `403`, any other role too):

```json
POST /api/v1/platform/users/{id}/session-revocation      {"reason": "The user reported a lost phone (ticket 1234)"}
POST /api/v1/platform/users/{id}/suspension              {"reason": "...", "confirm": true, "confirmTarget": "<id>"}
DELETE /api/v1/platform/users/{id}/suspension            {"reason": "..."}
```

- Every write needs a `reason` of 10 to 500 characters without personal data (`400` otherwise); a destructive one also
  `confirm: true` and `confirmTarget` equal to the id of the path (`400`), so a click on the wrong row cannot go through.
- A PLATFORM_ADMIN cannot act on its own account (`409`): the other administrator does, which is what the second slot
  is for. Suspending a suspended user or reactivating an active one is `409`; an unknown id `404`.
- Each action writes an audit entry (`audit_entries`: actor, role, subject, type, reason, states and token version;
  never personal data). T10b adds the timeline and the entries of the other services.

**Bootstrap** (`PlatformBootstrap`):

| Variable | Effect |
|---|---|
| `PLATFORM_BOOTSTRAP_ENABLED` | `true` turns it on (off by default; always on in the dev profile) |
| `PLATFORM_ADMIN_EMAIL`, `PLATFORM_ADMIN_PASSWORD` | The PLATFORM_ADMIN to create, in the first free slot |
| `PLATFORM_SUPPORT_EMAIL`, `PLATFORM_SUPPORT_PASSWORD` | Dev profile only: a PLATFORM_SUPPORT whose access ends after 90 days |

- Credentials only from the environment (`deploy/.env`, never in Git). The password must meet the policy (the service
  does not start otherwise, and the error does not show it) and **is never logged**: the log shows the masked email.
- Idempotent: an email already registered, or both slots taken, creates nothing. To create the backup administrator,
  start once with the other email.
- **Turn it off afterwards** (`PLATFORM_BOOTSTRAP_ENABLED=false`) and remove the password from `.env`.

### Audit log and events of the platform (T10b)

`audit_entries` holds what happened to each user, in IAM and in the other services, and what the staff of Rumi did.
Only ids, types, states and amounts: never names, emails, phones or tokens. The subject is the UUID of the user, which
stays as its anonymous id after it is anonymized, so the history is kept.

| Type | Source | Written |
|---|---|---|
| `USER_REGISTERED`, `USER_SIGNED_IN` | iam | At sign-up and at every successful sign-in |
| `PLATFORM_*` (`PLATFORM_SESSIONS_REVOKED`, `PLATFORM_USER_SUSPENDED`, `PLATFORM_USER_REACTIVATED`, `PLATFORM_SUPPORT_ACCESS_EXPIRED`, `PLATFORM_ADMIN_BOOTSTRAPPED`...) | iam | Each action of the staff, with its `reason`, and of the platform itself |
| `BUILDING_REGISTERED`, `RESIDENT_JOINED_BUILDING` | building | When IAM links the user to the building (a link that already existed is not recorded again) |
| `INVITATION_CREATED` | building | Event `InvitationCreated` (queue `rumi.iam.audit`) |
| `SUBSCRIPTION_CHANGED` | billing | Event `SubscriptionChanged` (queue `rumi.iam.subscription-changed`) |
| `PAYMENT_RECORDED` | billing | Event `PaymentRecorded` (queue `rumi.iam.audit`) |
| `ALERT_ACKNOWLEDGED`, `ALERT_RESOLVED` | notification | Events of Notification (queue `rumi.iam.audit`) |

The entries of other services keep the `eventId` of their event, so a redelivered event is recorded once
(`event_id` is unique). A malformed or incomplete message goes to the dead letter queue (`.dlq`).

**Two views**, for both platform roles (read only; 401 without identity, 403 for any other role):

```
GET /api/v1/platform/audit/users/{id}?types=USER_SIGNED_IN,PAYMENT_RECORDED&from=2026-11-01T00:00:00Z&to=2026-12-01T00:00:00Z&page=0&size=20
GET /api/v1/platform/audit?actorId=&subjectUserId=&types=PLATFORM_USER_SUSPENDED&from=&to=&page=0&size=20
```

The first is everything about one user; the second, every action of the platform (types `PLATFORM_*`), filtered by
who did it or on whom. Newest first; `from` inclusive, `to` exclusive (ISO-8601); `size` from 1 to 100 (default
20); `400` for an invalid page, size, period or type.

```json
{
  "items": [{
    "id": "2b9c1d3e-4f5a-4b6c-8d7e-9f0a1b2c3d4e", "type": "PLATFORM_USER_SUSPENDED", "source": "iam",
    "occurredAt": "2026-11-29T15:00:00Z", "actorId": "a1a1a1a1-0000-4000-8000-000000000001",
    "actorRole": "PLATFORM_ADMIN", "subjectUserId": "d4e5f6a7-b8c9-4d0e-9f1a-2b3c4d5e6f70",
    "subjectBuildingId": null, "reason": "El usuario reporto el robo de su celular (ticket 1234)",
    "details": {"statusBefore": "ACTIVE", "statusAfter": "SUSPENDED", "tokenVersion": 1}
  }],
  "page": 0, "size": 20, "totalElements": 1, "totalPages": 1
}
```

`actorRole` is null for the system and for the entries of other services (IAM does not know the role there).

**Retention.** Every day at 03:30 (`AUDIT_CLEANUP_CRON`) the entries older than `AUDIT_RETENTION` (`P365D`) are
deleted.

**Events published** (outbox, `rumi.iam.events`):

| Event | Routing key | When | Consumer |
|---|---|---|---|
| `UserProfileChanged` | `iam.user-profile.changed` | Sign-up, change of status (suspension, reactivation, expiry), bootstrap; later name changes and anonymization (T10c) | Building (`user_directory`) |

```json
{"eventId": "6d7e...", "userId": "c1d2...", "fullName": "Ana Torres", "role": "ADMINISTRATOR", "status": "ACTIVE",
 "occurredAt": "2026-11-29T15:00:00Z"}
```

Only the name (no email, phone or password), so Building can show the administrator of each building.

**Subscriptions of the users.** `user_subscriptions` keeps each subscription of Billing (one per building) from
`SubscriptionChanged`, idempotent by `eventId` and ignoring late events; "active" is `status = ACTIVE` and `expires_at`
in the future. The platform list of users (T10c) uses it to show and sort by subscription.

### Users and support accounts for the staff (T10c)

| Who | May |
|---|---|
| Both platform roles | List, see the detail and the totals; correct the name; remove the alert phone (on the request of the user); send a reset link; resend an activation link |
| `PLATFORM_ADMIN` only | Create users and support accounts, list the support accounts, change ADMINISTRATOR ↔ RESIDENT, anonymize |
| Nobody | See or set a password, sign in as another user, set an alert phone (it needs the consent of its owner), see data of a building |

Every write needs a `reason` (10 to 500 characters) and writes an audit entry (`PLATFORM_USER_CREATED`,
`PLATFORM_SUPPORT_ACCOUNT_CREATED`, `PLATFORM_USER_UPDATED` with the names of the fields changed but not their values,
`PLATFORM_PASSWORD_RESET_SENT`, `PLATFORM_ACTIVATION_SENT`, `PLATFORM_ROLE_CHANGED`, `PLATFORM_USER_ANONYMIZED`).
Changing a role and anonymizing also need `confirm: true` and `confirmTarget` equal to the id of the path.

**List** (`GET /api/v1/platform/users`): `q` searches the name and the email (any case; `%` and `_` match literally),
`role`, `status` (the one that applies now: an active support account past its date is `EXPIRED`), `subscribed`
(`true`: an active subscription of Billing, from `user_subscriptions`), `sort` = `createdAt` (default) |
`lastLoginAt` | `subscription`, `dir` = `desc` (default) | `asc`, `page`, `size` (1 to 100). Each item carries its best
subscription (an active one first) and `totalsByRole` counts every role with the other filters, for the tabs.

**Detail** (`GET /api/v1/platform/users/{id}`): the account, `accessExpiresAt` of a support account, its buildings,
its subscriptions and the alert phone masked (`+51******321`). Never the password hash nor any data of a building.

**Summary** (`GET /api/v1/platform/users/summary`): `total`, `byRole`, `byStatus` and `signupsByMonth`: the new
ADMINISTRATOR and RESIDENT accounts of each of the last 12 months, Lima time, the current month included and months
without sign-ups as 0, for the chart of the summary:

```json
{"total": 42, "byRole": {"ADMINISTRATOR": 8, "PLATFORM_ADMIN": 1, "PLATFORM_SUPPORT": 2, "RESIDENT": 31},
 "byStatus": {"ACTIVE": 39, "PENDING_ACTIVATION": 2, "SUSPENDED": 1},
 "signupsByMonth": [{"month": "2025-12", "count": 0}, "...", {"month": "2026-11", "count": 14}]}
```

**Accounts created by the staff.** `POST /api/v1/platform/users` (`role` ADMINISTRATOR or RESIDENT) and
`POST /api/v1/platform/support-accounts` (`accessExpiresAt` in the future and at most `PLATFORM_SUPPORT_MAX_ACCESS`,
90 days, away) create the account in `PENDING_ACTIVATION`, with a random password nobody knows, and email an
**activation link** (`PLATFORM_ACTIVATION_TTL`, 72 hours). It is a single-use token like the reset link and opens the
same page (`PASSWORD_RESET_BASE_URL#token=`, `POST /api/v1/authentication/reset-password`): choosing the password
activates the account (`USER_ACTIVATED` in its timeline). Until then the sign-in answers `403`.
`POST .../activation` sends a new link (only while pending); `POST .../password-reset` sends the reset link of US03
(only to an active account). At most `PASSWORD_RESET_MAX_PER_HOUR` (3) links per user and hour: `409` after that.

**Role change.** Only ADMINISTRATOR ↔ RESIDENT and only for a user without buildings: in a building the role is what
the user is there (its administrator or a resident), so it changes with the building (T10d moves administrators).
The tokens of the user stop working (`tv` + 1).

**Anonymization (Ley 29733).** The email becomes `deleted+<uuid>@anon.rumi.invalid`, the name `Usuario eliminado`,
the password unusable and the status `DELETED`; the alert phone, the devices and the pending links are deleted, it
leaves its buildings in IAM, its tokens stop working, Notification forgets its contact (`AlertContactChanged` without
buildings) and Building gets its new name and status (`UserProfileChanged`). The UUID stays as the anonymous id: the
audit log, the payments and the alerts only ever held it, so the history is kept. An administrator of a building
cannot be anonymized until the building has another administrator (`409`, T10d), nor can the staff of Rumi.
Limit: a resident stays in `building_residents` of Building (with the anonymous name) until the backlog item
"Building: retirar a un residente del edificio" (`ResidentLeftBuilding`).

### Emails of the platform (T10e)

`POST /api/v1/platform/communications/email` lets a `PLATFORM_ADMIN` write to users (`PLATFORM_SUPPORT` gets `403`,
also at the gateway). It is `multipart/form-data`:

| Field | Rule |
|---|---|
| `userId` or `role` | Exactly one. `userId`: an `ACTIVE` user (`404` unknown, `409` not active). `role`: `ADMINISTRATOR` or `RESIDENT`, every active user of that role, at most `PLATFORM_EMAIL_MAX_RECIPIENTS` (200) |
| `subject` | 1 to 150 characters, a single line (no header injection) |
| `body` | 1 to 5000 characters of plain text; line breaks are kept and HTML is escaped |
| `reason` | 10 to 500 characters, as every write of the platform |
| `attachment` | Optional: one PDF of up to 5 MB, checked by its type (`application/pdf`) and its first bytes (`%PDF-`). Its name is reduced to a safe base name ending in `.pdf`. A request over 6 MB gets `413` |

The answer is `202 {messageId, recipients}`. Each recipient gets one audit entry `PLATFORM_EMAIL_SENT` with the
`messageId`, the number of recipients, the group and the size of the PDF: never the subject, the body or the file, which
never reach a log either. The emails use the template `platform-message` (greeting, the text of the staff and the
footer of Rumi) and leave after the transaction commits through `EmailSender` (Mailpit in local, Amazon SES in the cloud,
where a message with an attachment goes as raw MIME), one per recipient with the key
`platform-email:<messageId>:<userId>`, so a retry never delivers it twice.

**SMS of the platform.** Notification sends them (T10e) and announces each send with `PlatformSmsSent`
(`rumi.notification.events` / `notification.platform.sms-sent`, bound to `rumi.iam.audit`). IAM records it as
`PLATFORM_SMS_SENT` with the actor, its role and the reason, and the campaign, template and number of recipients in the
details, with no subject user (it is not about one person) and never a phone or the text.

### Errors

Every error is an RFC 7807 problem detail (`application/problem+json`). Validation errors list the fields in `errors`:

```json
{
  "type": "about:blank",
  "title": "Bad Request",
  "status": 400,
  "detail": "Invalid request content.",
  "instance": "/api/v1/authentication/sign-up",
  "errors": {
    "password": "Password must have at least 8 characters and at most 72 bytes"
  }
}
```

| Status | When |
|---|---|
| `400` | Invalid data (`errors` map), malformed body, `Invalid or expired token.` on reset-password, or an alert phone without consent or with an old consent text |
| `401` | Wrong credentials on sign-in; no valid `X-User-Id` on device-tokens, users/me/token or the platform; invalid bearer token, token of an older version (revoked) or session older than 12 hours on users/me/token |
| `403` | Sign-in of a suspended, expired or not activated account; a platform action or a read of the audit log by a role that may not do it |
| `404` | No alert phone on `GET /api/v1/users/me/alert-phone`; unknown user on the platform |
| `409` | Email already registered on sign-up; a platform action that does not fit the state of the user, or on one's own account |

## Token contract with the gateway

HS256, signed with `JWT_SECRET` (the same value the gateway uses). Claims:

| Claim | Value |
|---|---|
| `sub` | User id (UUID) |
| `role` | `ADMINISTRATOR`, `RESIDENT`, `PLATFORM_ADMIN` or `PLATFORM_SUPPORT` |
| `buildingIds` | List of building UUIDs; always present, `[]` for a new administrator |
| `auth_time` | When the user signed in with a password (epoch seconds, as in OpenID Connect); kept by a reissue |
| `tv` | Token version of the user (T10a); the gateway rejects a token whose version is not the current one |
| `iat`, `exp` | Issue and expiration time; `exp` = `iat` + `JWT_EXPIRATION` (15 minutes by default) |

There is no refresh token: before the token expires, the client can get a new one with
`POST /api/v1/users/me/token`, up to 12 hours after the password sign-in. After that it must sign in again.

`GatewayTokenCompatibilityTest` decodes the issued tokens exactly as the gateway does, so a change that breaks the
contract fails the build.

## API documentation

- Swagger UI: <http://localhost:8084/swagger-ui.html> (every response code has an example)
- OpenAPI spec: <http://localhost:8084/v3/api-docs>
- Exported spec: [`docs/openapi.json`](docs/openapi.json)
- Database schema: [`docs/schema.sql`](docs/schema.sql)

## Run

Requirements: JDK 21 (the Maven wrapper is included; use `mvnw.cmd` on Windows).

Without any infrastructure, on an in-memory H2 database:

```sh
JWT_SECRET=<at least 32 bytes, same as the gateway> ./mvnw spring-boot:run -Dspring-boot.run.profiles=dev
```

The `dev` profile creates two demo users, already linked to the sample building of the other services
(`7a9b3c1d-2e4f-4b6a-8c0d-1e2f3a4b5c6d`). Their password is a public demo value, valid only on a local H2 database;
`DevDataSeederTest` checks that they are never created outside the `dev` profile.

| User | Id | Email | Password | Role |
|---|---|---|---|---|
| Administradora Demo | `c1d2e3f4-a5b6-4c7d-8e9f-0a1b2c3d4e5f` | `admin.demo@rumi.dev` | `rumi-demo-2026` | `ADMINISTRATOR` |
| Residente Demo | `d4e5f6a7-b8c9-4d0e-9f1a-2b3c4d5e6f70` | `residente.demo@rumi.dev` | `rumi-demo-2026` | `RESIDENT` |

With PostgreSQL and RabbitMQ (default profile): create `iamdb` and apply [`docs/schema.sql`](docs/schema.sql) first.

| Variable | Default |
|---|---|
| `SERVER_PORT` | `8084` |
| `JWT_SECRET` | none: required, at least 32 bytes; the service does not start without it |
| `JWT_EXPIRATION` | `PT15M` (ISO-8601 duration) |
| `IAM_DB_URL` | `jdbc:postgresql://localhost:5432/iamdb` |
| `IAM_DB_USERNAME` | `postgres` |
| `IAM_DB_PASSWORD` | `postgres` |
| `PASSWORD_RESET_BASE_URL` | `http://localhost:4200/reset-password` (`rumi.password-reset.base-url`): page that opens reset links |
| `PASSWORD_RESET_TTL` | `PT30M` (`rumi.password-reset.ttl`): how long a reset link works |
| `PASSWORD_RESET_MAX_PER_HOUR` | `3` (`rumi.password-reset.max-requests-per-hour`): reset emails per user per hour |
| `EMAIL_PROVIDER`, `EMAIL_FROM`, `SMTP_*`, `AWS_REGION`, `SES_CONFIGURATION_SET` | see "Integración con Amazon SES" |
| `MESSAGING_ENABLED` | `true` (`rumi.messaging.enabled`): `false` only logs the outbox events (dev profile) |
| `OUTBOX_RELAY_ENABLED` / `OUTBOX_RELAY_INTERVAL` | `true` / `PT2S` (`rumi.outbox.relay.*`) |
| `OUTBOX_RETENTION` | `P7D` (`rumi.outbox.cleanup.retention`): published and failed events are deleted after it |
| `TOKEN_REISSUE_MAX_SESSION_AGE` | `PT12H` (`rumi.security.token-reissue.max-session-age`): reissue limit after the sign-in |
| `RABBITMQ_HOST` / `RABBITMQ_PORT` | `localhost` / `5672` |
| `RABBITMQ_USERNAME` / `RABBITMQ_PASSWORD` | `guest` / `guest` |

## Integración con Amazon SES

IAM sends its own emails (today the password reset link; email verification later) through the port
`EmailSender`. The reset token never leaves IAM: it is not published on RabbitMQ nor stored anywhere else.

### Adapters (`rumi.email.provider`, `EMAIL_PROVIDER`)

| Provider | Use | Adapter |
|---|---|---|
| `fake` | **Default** of the app and of the tests. Nothing leaves the process; the messages stay in memory and the log only says that an email was "sent", with its key and the masked recipient | `FakeEmailSender` |
| `smtp` | Local development with **Mailpit** (the default of the Compose stack in `rumi-backend/deploy`); open <http://127.0.0.1:8025> to read the emails | `SmtpEmailSender` |
| `ses` | Amazon SES v2 (`SesV2Client`, region `us-east-1`) | `SesEmailSender` |

### How an email is sent

1. `requestPasswordReset` stores the token and calls `PasswordResetNotifier`. `EmailPasswordResetNotifier` renders
   the Spanish templates (`src/main/resources/email/password-reset.html` and `.txt`) and waits for the **commit**:
   if the transaction rolls back, nothing is sent.
2. The email leaves on another thread, so `/forgot-password` takes the same time whether the email exists or not
   (it does not reveal registered accounts).
3. `EmailDeliveryService` records the delivery in `email_deliveries` under its idempotency key
   (`password-reset:<token id>`), **without the address or the body**. A key that already exists is never sent
   again.
4. Retries: up to 3 attempts, waiting 1 s and 2 s, **only for transient failures**:
   - transient: no connection, SMTP 4xx, SES throttling (`TooManyRequests`) or 5xx;
   - permanent (`FAILED`, no retry): SMTP 5xx, SES `MessageRejected`, `MailFromDomainNotVerified`,
     `AccountSuspended`, `SendingPaused`, `LimitExceeded` (daily quota), `BadRequest`;
   - unknown (`UNKNOWN`, no retry): a timeout after the request was sent. SES has no idempotency key, so a retry
     could deliver the email twice.
5. Logs carry the template, the key and the masked recipient (`a***@rumi.pe`), never the address, the body or the
   link.

**Limit:** the raw token lives only in memory until the email is sent. If the process stops in between, that email
is lost: the user asks for a new link (the answer and the 3-per-hour limit stay the same).

### How to turn on SES

```sh
EMAIL_PROVIDER=ses EMAIL_FROM="Rumi <no-reply@your-verified-domain>" AWS_REGION=us-east-1 ./mvnw spring-boot:run
```

| Variable | Default | Effect |
|---|---|---|
| `EMAIL_PROVIDER` | `fake` | `fake`, `smtp` or `ses` |
| `EMAIL_FROM` | `Rumi <no-reply@rumi.local>` | Sender; with SES it must be a **verified identity** (address or domain) |
| `AWS_REGION` | `us-east-1` | Region of SES |
| `SES_CONFIGURATION_SET` | empty | Optional configuration set (bounce and complaint events to SNS or CloudWatch) |
| `SMTP_HOST` / `SMTP_PORT` | `localhost` / `1025` | SMTP server (Mailpit) |

**Credentials never go in the code, in `application.yml` or in `.env.example`.** The SES client uses the default AWS
chain: on the EC2 of the demo, the **role of the instance**; locally, a profile (`AWS_PROFILE`) or the variables
`AWS_ACCESS_KEY_ID`/`AWS_SECRET_ACCESS_KEY` of the shell. The policy of that role needs only:

```json
{ "Effect": "Allow", "Action": "ses:SendEmail",
  "Resource": "arn:aws:ses:us-east-1:<account>:identity/<verified domain or address>" }
```

Timeouts: 5 s per attempt and 10 s per call; SDK retries are off (`EmailDeliveryService` decides).

### SES sandbox

A new SES account starts in the **sandbox**:

- the sender (`EMAIL_FROM`) must be verified: a domain (DKIM records in DNS, recommended) or a single address
  (SES sends a confirmation email);
- **every recipient must be verified too**, so only the team's addresses receive emails;
- at most 200 emails per 24 hours and 1 email per second.

To send to real users, request production access in the SES console ("Request production access": use case,
expected volume, how bounces and complaints are handled). Until then, a reset to an unverified address ends as
`FAILED` (`MessageRejected`) in `email_deliveries` and the API still answers `202`.

### How to test it

- Unit tests (no network): `EmailDeliveryServiceTest` (idempotency, retries, logs), `SesEmailSenderTest` (the
  request, the configuration set, the error mapping and that the client uses the default AWS chain),
  `SmtpEmailSenderTest` (GreenMail in process), `EmailTemplatesTest`, `EmailPasswordResetNotifierTest` (after
  commit, nothing on rollback, `#token=`).
- `PasswordResetEmailIntegrationTest`: PostgreSQL (Testcontainers) and GreenMail: the email arrives after the
  commit, its link resets the password, the 4th request in an hour sends nothing, and neither the token nor the
  address reaches the logs.
- With Mailpit: `rumi-backend/deploy/scripts/e2e-password-reset-email.sh` (see the deploy README).
- With SES (sandbox): verify the sender and your own address, start IAM with `EMAIL_PROVIDER=ses`, ask for a reset
  of a user with that address and check `SELECT * FROM email_deliveries` (`SENT` and the SES message id).

### Limits

- No bounce or complaint handling yet (configuration set + SNS, pending); a hard bounce is not stopped from being
  sent again on a new request.
- The reset email is lost if the process stops before sending it (see above).
- SES has no idempotency key: an `UNKNOWN` delivery is not retried, so in that rare case the user asks again.
- Cost: SES charges per email sent (about USD 0.10 per 1,000); the 3-per-hour limit keeps `/forgot-password` from
  running it up.

### Databases created before this change

T10b (subscriptions of the users and indexes of the audit log):

```sql
CREATE INDEX audit_entries_actor_idx ON audit_entries (actor_id, occurred_at);
CREATE INDEX audit_entries_occurred_at_idx ON audit_entries (occurred_at);
CREATE TABLE user_subscriptions (
    subscription_id uuid        PRIMARY KEY,
    user_id         uuid        NOT NULL,
    building_id     uuid        NOT NULL,
    plan_code       varchar(20) NOT NULL,
    status          varchar(20) NOT NULL,
    starts_at       timestamp,
    expires_at      timestamp,
    updated_at      timestamp   NOT NULL
);
CREATE INDEX user_subscriptions_user_idx ON user_subscriptions (user_id);
```

Users registered before T10b are not in the `user_directory` of Building until IAM announces them. Backfill through
the outbox (the relay publishes the rows):

```sql
INSERT INTO outbox_events (id, event_id, aggregate_id, event_type, payload, occurred_at, next_attempt_at)
SELECT gen_random_uuid(), e.event_id, u.id, 'UserProfileChanged',
       jsonb_build_object('eventId', e.event_id, 'userId', u.id, 'fullName', u.full_name, 'role', u.role,
                          'status', u.status, 'occurredAt', to_char(now() AT TIME ZONE 'UTC', 'YYYY-MM-DD"T"HH24:MI:SS"Z"')),
       now() AT TIME ZONE 'UTC', now() AT TIME ZONE 'UTC'
FROM users u CROSS JOIN LATERAL (SELECT gen_random_uuid() AS event_id) e;
```

T10a (platform roles, account state and audit log):

```sql
ALTER TABLE users DROP CONSTRAINT users_role_check;
ALTER TABLE users ADD CONSTRAINT users_role_check
    CHECK (role IN ('ADMINISTRATOR', 'RESIDENT', 'PLATFORM_ADMIN', 'PLATFORM_SUPPORT'));
ALTER TABLE users ADD COLUMN status varchar(20) NOT NULL DEFAULT 'ACTIVE'
    CHECK (status IN ('PENDING_ACTIVATION', 'ACTIVE', 'SUSPENDED', 'EXPIRED', 'DELETED'));
ALTER TABLE users ADD COLUMN token_version integer NOT NULL DEFAULT 0 CHECK (token_version >= 0);
ALTER TABLE users ADD COLUMN last_login_at timestamp;
ALTER TABLE users ADD COLUMN access_expires_at timestamp;
ALTER TABLE users ADD COLUMN platform_admin_slot smallint UNIQUE CHECK (platform_admin_slot IN (1, 2));
ALTER TABLE users ADD CHECK ((role = 'PLATFORM_ADMIN') = (platform_admin_slot IS NOT NULL));
ALTER TABLE users ADD CHECK ((role = 'PLATFORM_SUPPORT') = (access_expires_at IS NOT NULL));
CREATE TABLE audit_entries (
    id                  uuid         PRIMARY KEY,
    event_id            uuid         NOT NULL UNIQUE,
    subject_user_id     uuid,
    subject_building_id uuid,
    actor_id            uuid,
    actor_role          varchar(20),
    type                varchar(60)  NOT NULL,
    source              varchar(30)  NOT NULL,
    occurred_at         timestamp    NOT NULL,
    reason              varchar(500),
    details             jsonb        NOT NULL
);
CREATE INDEX audit_entries_subject_user_idx ON audit_entries (subject_user_id, occurred_at);
```

The alert phone (SMS of emergency alerts) needs one new table; nothing else changes:

```sql
CREATE TABLE user_alert_phones (
    user_id         uuid        PRIMARY KEY REFERENCES users (id),
    phone           varchar(12) NOT NULL CHECK (phone ~ '^\+519[0-9]{8}$'),
    consent_version varchar(30) NOT NULL,
    consented_at    timestamp   NOT NULL
);
```

Before that, task 2 of EmailSender added:

```sql
CREATE TABLE email_deliveries (
    idempotency_key     varchar(100) PRIMARY KEY,
    template            varchar(50)  NOT NULL,
    status              varchar(10)  NOT NULL CHECK (status IN ('PENDING', 'SENT', 'FAILED', 'UNKNOWN')),
    attempts            integer      NOT NULL,
    provider_message_id varchar(200),
    created_at          timestamp    NOT NULL,
    sent_at             timestamp,
    last_error          varchar(200)
);
```

Also for task 2 of EmailSender (alert emails):

```sql
CREATE TABLE outbox_events (
    id              uuid          PRIMARY KEY,
    event_id        uuid          NOT NULL UNIQUE,
    aggregate_id    uuid          NOT NULL,
    event_type      varchar(100)  NOT NULL,
    payload         jsonb         NOT NULL,
    occurred_at     timestamp     NOT NULL,
    published_at    timestamp,
    attempts        integer       NOT NULL DEFAULT 0,
    last_error      varchar(1000),
    next_attempt_at timestamp     NOT NULL,
    failed_at       timestamp
);
CREATE INDEX outbox_events_pending_idx ON outbox_events (next_attempt_at)
    WHERE published_at IS NULL AND failed_at IS NULL;
CREATE INDEX outbox_events_published_at_idx ON outbox_events (published_at) WHERE published_at IS NOT NULL;
CREATE INDEX outbox_events_failed_at_idx ON outbox_events (failed_at) WHERE failed_at IS NOT NULL;
```

Users linked to a building before this change have published no contact. One `AlertContactChanged` per user, with
its devices, puts them in Notification (the relay sends the rows; run it once, also after T7 to send the devices
registered before it):

```sql
INSERT INTO outbox_events (id, event_id, aggregate_id, event_type, payload, occurred_at, attempts, next_attempt_at)
SELECT gen_random_uuid(), c.event_id, c.user_id, 'AlertContactChanged',
       jsonb_build_object('eventId', c.event_id, 'userId', c.user_id, 'buildingIds', c.building_ids,
                          'email', c.email, 'devices', c.devices,
                          'occurredAt', to_char(c.now_utc, 'YYYY-MM-DD"T"HH24:MI:SS"Z"')),
       c.now_utc, 0, c.now_utc
FROM (SELECT u.id AS user_id, u.email, gen_random_uuid() AS event_id, now() AT TIME ZONE 'UTC' AS now_utc,
             (SELECT jsonb_agg(b.building_id ORDER BY b.building_id)
              FROM user_building_ids b WHERE b.user_id = u.id) AS building_ids,
             (SELECT coalesce(jsonb_agg(jsonb_build_object(
                         'token', d.token, 'platform', d.platform,
                         'updatedAt', to_char(d.updated_at, 'YYYY-MM-DD"T"HH24:MI:SS.US"Z"'))
                         ORDER BY d.registered_at, d.id), '[]'::jsonb)
              FROM device_tokens d WHERE d.user_id = u.id) AS devices
      FROM users u
      WHERE EXISTS (SELECT 1 FROM user_building_ids b WHERE b.user_id = u.id)) c;
```

## Test

```sh
./mvnw test
```

Runs the unit tests, the MockMvc and JPA slice tests, the gateway token contract test and the Cucumber scenarios
of [`src/test/resources/features`](src/test/resources/features) (tagged `@US01`, `@US02`, `@US03`, `@US04` and `@US14`)
with a fake test-only secret.

**Docker must be running.** The JPA tests, the Cucumber scenarios and the context test share one PostgreSQL 16
container (Testcontainers), created from [`docs/schema.sql`](docs/schema.sql) with Hibernate in `validate` mode, so the
build fails if the schema and the JPA entities disagree. `src/test/resources/docker-java.properties` pins Docker API
1.44, which Docker Engine 25 and later accept (Engine 29 rejects the older default of the client).

The tests send no real email: `fake` is the default, and the SMTP tests use GreenMail in process.

The tests do not need the RabbitMQ of Docker Compose: the listener and the outbox relay are off in the `test`
profile, and `BuildingRegisteredSubscriberIntegrationTest`, `ResidentJoinedBuildingSubscriberIntegrationTest` and
`RabbitOutboxPublisherTest` start their own RabbitMQ container. `OutboxRelayIntegrationTest` runs the relay on
PostgreSQL (`FOR UPDATE SKIP LOCKED`, backoff, cleanup).

## Structure

```
com.rumi.iam
├── domain
│   ├── event          AlertContactChanged, IamEventOutbox port
│   ├── model          User (aggregate root), PasswordResetToken, DeviceToken, DevicePlatform, AlertPhone, Role,
│   │                  EmailAddress, PasswordPolicy, EmailDelivery
│   ├── repository     UserRepository, PasswordResetTokenRepository, DeviceTokenRepository, AlertPhoneRepository,
│   │                  ProcessedEventRepository, EmailDeliveryRepository
│   └── service        PasswordHasher, TokenIssuer, IssuedToken, AccessTokenReader, ResetTokenGenerator,
│                      PasswordResetNotifier (Anti-Corruption Layer towards mail), EmailSender port
├── application        AuthenticationApplicationService (sign-up, sign-in, password recovery),
│                      DeviceTokenApplicationService, AlertPhoneApplicationService, AlertContactPublisher,
│                      BuildingMembershipApplicationService,
│                      TokenReissueApplicationService, EmailDeliveryService (idempotency, retries)
└── infrastructure     OpenAPI configuration
    ├── messaging      RabbitMQ queues, dead letter queues and listeners of Building events; outbox (JPA,
    │                  relay, cleanup) and RabbitMQ publisher with confirms on rumi.iam.events
    ├── persistence    JPA entities and repositories
    ├── security       BCrypt hasher, JWT issuer and reader, SHA-256 reset token generator, properties
    ├── seed           demo users of the dev profile
    ├── email          fake, SMTP (Mailpit) and SES adapters, templates, configuration
    ├── notification   EmailPasswordResetNotifier (after commit, on another thread)
    └── web            authentication, current-user, device-token, alert-phone and health endpoints, X-User-Id
                       resolver,
                       DTOs, problem details
```

## Follow-ups

- Remove a resident from a building (`ResidentLeftBuilding`, pending).
- Add `GET /api/v1/users/{id}`, then return a `Location` header from sign-up.
- Bounce and complaint handling for SES (configuration set and SNS).
- Change the email with verification of the new address (with Cognito); it publishes `AlertContactChanged`.
- `DELETE /api/v1/device-tokens/{id}` to unregister a device at sign-out.
- Verify the alert phone with a code before using it (with Cognito).
- Token revocation with a `tokenVersion` per user, also for tokens issued before a password reset.
