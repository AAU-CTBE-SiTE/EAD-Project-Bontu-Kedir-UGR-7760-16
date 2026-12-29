CREATE TABLE events (
    id                    uuid          PRIMARY KEY,
    title                 varchar(150)  NOT NULL,
    description           varchar(2000) NOT NULL,
    category              varchar(30)   NOT NULL,
    location              varchar(200)  NOT NULL,
    start_at              timestamptz   NOT NULL,
    end_at                timestamptz   NOT NULL,
    registration_deadline timestamptz   NOT NULL,
    capacity              integer       NOT NULL,
    required_volunteers   integer       NOT NULL,
    organizer_id          bigint        NOT NULL, -- Auth Service user id; no foreign key across services
    status                varchar(20)   NOT NULL,
    version               bigint        NOT NULL,
    created_at            timestamptz   NOT NULL,
    updated_at            timestamptz   NOT NULL,
    CONSTRAINT ck_events_dates      CHECK (end_at > start_at),
    CONSTRAINT ck_events_deadline   CHECK (registration_deadline <= start_at),
    CONSTRAINT ck_events_volunteers CHECK (required_volunteers BETWEEN 1 AND capacity),
    CONSTRAINT ck_events_status     CHECK (status IN ('DRAFT', 'PUBLISHED', 'CANCELLED')),
    CONSTRAINT ck_events_category   CHECK (category IN ('EDUCATION', 'ENVIRONMENT', 'HEALTH', 'COMMUNITY', 'OTHER'))
);

CREATE INDEX ix_events_published ON events (start_at, id) WHERE status = 'PUBLISHED';
CREATE INDEX ix_events_category  ON events (category, start_at) WHERE status = 'PUBLISHED';
CREATE INDEX ix_events_organizer ON events (organizer_id, created_at);
