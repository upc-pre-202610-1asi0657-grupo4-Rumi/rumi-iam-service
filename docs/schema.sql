-- Schema of iamdb (PostgreSQL), the database of rumi-iam-service.
-- The default profile runs Hibernate with ddl-auto=validate, so these tables must exist.
-- Create the database first:  CREATE DATABASE iamdb;

CREATE TABLE users (
    id            uuid         PRIMARY KEY,
    email         varchar(254) NOT NULL UNIQUE,
    full_name     varchar(100) NOT NULL,
    password_hash varchar(60)  NOT NULL,
    role          varchar(20)  NOT NULL
        CHECK (role IN ('ADMINISTRATOR', 'RESIDENT', 'PLATFORM_ADMIN', 'PLATFORM_SUPPORT')),
    created_at    timestamp    NOT NULL,
    -- Account (T10a). Only ACTIVE users get tokens. token_version is the tv claim of every valid token: raising it
    -- (revoking the sessions, suspending, expiring) makes the tokens already issued stop working at the gateway.
    status              varchar(20) NOT NULL DEFAULT 'ACTIVE'
        CHECK (status IN ('PENDING_ACTIVATION', 'ACTIVE', 'SUSPENDED', 'EXPIRED', 'DELETED')),
    token_version       integer     NOT NULL DEFAULT 0 CHECK (token_version >= 0),
    last_login_at       timestamp,
    -- A PLATFORM_SUPPORT account may be used until this date, and only it has one.
    access_expires_at   timestamp,
    -- A PLATFORM_ADMIN takes slot 1 or 2 and only it has one: never more than two platform administrators.
    platform_admin_slot smallint    UNIQUE CHECK (platform_admin_slot IN (1, 2)),
    CHECK ((role = 'PLATFORM_ADMIN') = (platform_admin_slot IS NOT NULL)),
    CHECK ((role = 'PLATFORM_SUPPORT') = (access_expires_at IS NOT NULL))
);

-- Buildings a user belongs to; copied into the buildingIds claim of the token. Filled from the BuildingRegistered
-- events of rumi-building-service (and, later, ResidentJoinedBuilding).
CREATE TABLE user_building_ids (
    user_id     uuid NOT NULL REFERENCES users (id),
    building_id uuid NOT NULL,
    PRIMARY KEY (user_id, building_id)
);

-- Single-use password reset tokens (US03). Only the SHA-256 of the token is stored, never the token itself.
-- created_at also limits how many reset emails a user gets per hour.
CREATE TABLE password_reset_tokens (
    id          uuid        PRIMARY KEY,
    user_id     uuid        NOT NULL REFERENCES users (id),
    token_hash  varchar(64) NOT NULL UNIQUE,
    expires_at  timestamp   NOT NULL,
    used_at     timestamp,
    created_at  timestamp   NOT NULL
);
CREATE INDEX idx_password_reset_tokens_user ON password_reset_tokens (user_id);

-- Firebase tokens of the devices of each user, used by Notification to push alerts (US14).
CREATE TABLE device_tokens (
    id            uuid          PRIMARY KEY,
    user_id       uuid          NOT NULL REFERENCES users (id),
    token         varchar(1024) NOT NULL UNIQUE,
    platform      varchar(10)   NOT NULL CHECK (platform IN ('ANDROID', 'IOS', 'WEB')),
    registered_at timestamp     NOT NULL,
    updated_at    timestamp     NOT NULL
);
CREATE INDEX idx_device_tokens_user ON device_tokens (user_id);

-- Mobile phone where the user accepted to get the SMS of the emergency alerts of its buildings (Ley 29733): one per
-- user, only with consent. consent_version is the consent text the user accepted and consented_at when. Withdrawing
-- the consent deletes the row. Published to Notification in AlertContactChanged; never logged whole.
CREATE TABLE user_alert_phones (
    user_id         uuid        PRIMARY KEY REFERENCES users (id),
    phone           varchar(12) NOT NULL CHECK (phone ~ '^\+519[0-9]{8}$'),
    consent_version varchar(30) NOT NULL,
    consented_at    timestamp   NOT NULL
);

-- Audit log of the platform (T10). One row per thing that happened to a user or a building, or that the staff of
-- Rumi did, with the reason of every platform action. Never personal data: ids, types, states and amounts only. The
-- subject is a UUID, which stays as the anonymous id of a user after it is anonymized (Ley 29733). event_id keeps it
-- idempotent when the entry comes from an event of another service (T10b).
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
-- T10b: the view of the actions of the platform (by actor, by period) and the daily retention.
CREATE INDEX audit_entries_actor_idx ON audit_entries (actor_id, occurred_at);
CREATE INDEX audit_entries_occurred_at_idx ON audit_entries (occurred_at);

-- Local copy of the subscriptions of Billing (T10b), fed by SubscriptionChanged, for the platform list of users
-- (subscribed or not, sort by subscription). One row per subscription: an administrator may own one per building.
-- "Active" is computed at read time (status ACTIVE and expires_at in the future). updated_at is when the event occurred.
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

-- Integration events already applied, by eventId: a redelivered event is discarded (at-least-once delivery).
CREATE TABLE processed_events (
    event_id     uuid         PRIMARY KEY,
    event_type   varchar(100) NOT NULL,
    processed_at timestamp    NOT NULL
);

-- Emails sent by IAM (password reset), one row per idempotency key, so the same email is never sent twice.
-- No address and no body are stored: only what is needed to deduplicate and to see what happened.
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

-- Transactional outbox (decision D3.9, same pattern as rumi-building-service). Each event is written in the same
-- transaction as the change of the user and published later by the relay, so an event is never lost when RabbitMQ
-- is down. Pending: published_at and failed_at are NULL. The relay locks due rows with FOR UPDATE SKIP LOCKED.
-- The payload of AlertContactChanged carries an email address: published and failed rows are deleted after 7 days.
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
CREATE INDEX outbox_events_published_at_idx ON outbox_events (published_at)
    WHERE published_at IS NOT NULL;
CREATE INDEX outbox_events_failed_at_idx ON outbox_events (failed_at)
    WHERE failed_at IS NOT NULL;
