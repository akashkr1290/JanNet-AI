-- V13__society_office.sql
-- Tools of the society office: notices to chosen people with a seen count, machines and services, documents,
-- meetings with voting, and the second yes for a big expense.

-- ----- notices -----
-- audience: ALL, UNITS (a block or some flats), OWNERS, LATE (flats with late bills), STAFF.
-- PLANNED waits for send_at. community_notice_people: who got it, and when they opened it.

ALTER TABLE community_posts
    DROP CHECK chk_community_posts_status,
    ADD COLUMN audience       VARCHAR(8)   NOT NULL DEFAULT 'ALL' AFTER pinned,
    ADD COLUMN audience_units TEXT         NULL AFTER audience,
    ADD COLUMN audience_label VARCHAR(120) NULL AFTER audience_units,
    ADD COLUMN urgent         TINYINT(1)   NOT NULL DEFAULT 0 AFTER audience_label,
    ADD COLUMN send_at        TIMESTAMP    NULL AFTER urgent,
    ADD COLUMN reminded_at    TIMESTAMP    NULL AFTER send_at,
    ADD COLUMN file_key       VARCHAR(255) NULL AFTER reminded_at,
    ADD COLUMN file_name      VARCHAR(120) NULL AFTER file_key,
    ADD CONSTRAINT chk_community_posts_status CHECK (status IN ('VISIBLE', 'HELD', 'HIDDEN', 'DELETED', 'PLANNED')),
    ADD CONSTRAINT chk_community_posts_audience CHECK (audience IN ('ALL', 'UNITS', 'OWNERS', 'LATE', 'STAFF')),
    ADD CONSTRAINT chk_community_posts_notice CHECK (kind = 'NOTICE' OR (audience = 'ALL' AND status <> 'PLANNED'));

CREATE INDEX idx_community_posts_send ON community_posts (status, send_at);

CREATE TABLE community_notice_people (
    post_id             BIGINT UNSIGNED NOT NULL,
    user_id             BIGINT       NOT NULL,
    seen_at             TIMESTAMP    NULL,

    PRIMARY KEY (post_id, user_id),
    CONSTRAINT fk_community_notice_people_post FOREIGN KEY (post_id) REFERENCES community_posts (post_id) ON DELETE CASCADE
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci
  COMMENT='Who a notice was sent to and when they opened it; only numbers are shown';

-- ----- machines, services, insurance and licences -----

CREATE TABLE machines (
    machine_id          BIGINT UNSIGNED AUTO_INCREMENT PRIMARY KEY,
    public_id           CHAR(36)     NOT NULL,
    name                VARCHAR(60)  NOT NULL,
    kind                VARCHAR(12)  NOT NULL,
    block_public_id     CHAR(36)     NULL,
    next_on             DATE         NULL,
    every_months        TINYINT      NULL,
    company             VARCHAR(80)  NULL,
    phone               VARCHAR(15)  NULL,
    contract_ends_on    DATE         NULL,
    contract_cost       INT          NULL,
    note                VARCHAR(300) NULL,
    stopped_at          TIMESTAMP    NULL,
    stopped_why         VARCHAR(200) NULL,
    next_reminded_on    DATE         NULL,
    contract_reminded   DATE         NULL,
    is_active           TINYINT(1)   NOT NULL DEFAULT 1,
    created_at          TIMESTAMP    NOT NULL DEFAULT CURRENT_TIMESTAMP,

    CONSTRAINT uq_machines_public_id UNIQUE (public_id),
    CONSTRAINT chk_machines_kind CHECK (kind IN ('LIFT', 'GENERATOR', 'PUMP', 'TANK', 'FIRE', 'CCTV', 'GATE', 'GAS',
        'SOLAR', 'PEST', 'INSURANCE', 'LICENCE', 'OTHER')),
    CONSTRAINT chk_machines_every CHECK (every_months IS NULL OR every_months BETWEEN 1 AND 60)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci
  COMMENT='Things that need a service or end on a day, with the company and the contract';

CREATE TABLE machine_services (
    service_id          BIGINT UNSIGNED AUTO_INCREMENT PRIMARY KEY,
    machine_id          BIGINT UNSIGNED NOT NULL,
    done_on             DATE         NOT NULL,
    note                VARCHAR(200) NULL,
    cost                INT          NULL,
    added_by_user_id    BIGINT       NOT NULL,
    created_at          TIMESTAMP    NOT NULL DEFAULT CURRENT_TIMESTAMP,

    CONSTRAINT fk_machine_services_machine FOREIGN KEY (machine_id) REFERENCES machines (machine_id) ON DELETE CASCADE
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci
  COMMENT='Services that were done';
CREATE INDEX idx_machine_services_machine ON machine_services (machine_id, done_on);

-- ----- documents -----

CREATE TABLE society_documents (
    document_id         BIGINT UNSIGNED AUTO_INCREMENT PRIMARY KEY,
    public_id           CHAR(36)     NOT NULL,
    title               VARCHAR(80)  NOT NULL,
    for_committee       TINYINT(1)   NOT NULL DEFAULT 0,
    file_key            VARCHAR(255) NOT NULL,
    is_pdf              TINYINT(1)   NOT NULL,
    added_by_user_id    BIGINT       NOT NULL,
    created_at          TIMESTAMP    NOT NULL DEFAULT CURRENT_TIMESTAMP,
    removed_at          TIMESTAMP    NULL,

    CONSTRAINT uq_society_documents_public_id UNIQUE (public_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci
  COMMENT='Rules, forms and accounts, for residents or only for the admin team';

CREATE TABLE document_reads (
    document_id         BIGINT UNSIGNED NOT NULL,
    user_id             BIGINT       NOT NULL,
    read_at             TIMESTAMP    NOT NULL DEFAULT CURRENT_TIMESTAMP,

    PRIMARY KEY (document_id, user_id),
    CONSTRAINT fk_document_reads_document FOREIGN KEY (document_id) REFERENCES society_documents (document_id) ON DELETE CASCADE
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci
  COMMENT='Who opened a document; only the number is shown';

-- ----- meetings: one vote for each flat, by its owner or co-owner -----

CREATE TABLE meetings (
    meeting_id          BIGINT UNSIGNED AUTO_INCREMENT PRIMARY KEY,
    public_id           CHAR(36)     NOT NULL,
    title               VARCHAR(100) NOT NULL,
    meets_at            TIMESTAMP    NOT NULL,
    place               VARCHAR(120) NOT NULL,
    details             VARCHAR(1000) NULL,
    voting_opened_at    TIMESTAMP    NULL,
    voting_until        TIMESTAMP    NULL,
    minutes             TEXT         NULL,
    cancelled_at        TIMESTAMP    NULL,
    created_by_user_id  BIGINT       NOT NULL,
    created_at          TIMESTAMP    NOT NULL DEFAULT CURRENT_TIMESTAMP,

    CONSTRAINT uq_meetings_public_id UNIQUE (public_id),
    CONSTRAINT chk_meetings_voting CHECK ((voting_opened_at IS NULL) = (voting_until IS NULL))
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci
  COMMENT='Meetings of the society';
CREATE INDEX idx_meetings_when ON meetings (meets_at);

CREATE TABLE meeting_items (
    item_id             BIGINT UNSIGNED AUTO_INCREMENT PRIMARY KEY,
    meeting_id          BIGINT UNSIGNED NOT NULL,
    position            TINYINT      NOT NULL,
    text                VARCHAR(200) NOT NULL,

    CONSTRAINT uq_meeting_items_position UNIQUE (meeting_id, position),
    CONSTRAINT fk_meeting_items_meeting FOREIGN KEY (meeting_id) REFERENCES meetings (meeting_id) ON DELETE CASCADE
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci
  COMMENT='What the meeting decides';

CREATE TABLE meeting_votes (
    item_id             BIGINT UNSIGNED NOT NULL,
    unit_public_id      CHAR(36)     NOT NULL,
    choice              VARCHAR(8)   NOT NULL,
    user_id             BIGINT       NOT NULL,
    voted_at            TIMESTAMP    NOT NULL DEFAULT CURRENT_TIMESTAMP,

    PRIMARY KEY (item_id, unit_public_id),
    CONSTRAINT fk_meeting_votes_item FOREIGN KEY (item_id) REFERENCES meeting_items (item_id) ON DELETE CASCADE,
    CONSTRAINT chk_meeting_votes_choice CHECK (choice IN ('YES', 'NO', 'ABSTAIN'))
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci
  COMMENT='One vote of a flat; the app shows numbers only, after the voting';

CREATE TABLE meeting_flats (
    meeting_id          BIGINT UNSIGNED NOT NULL,
    unit_public_id      CHAR(36)     NOT NULL,

    PRIMARY KEY (meeting_id, unit_public_id),
    CONSTRAINT fk_meeting_flats_meeting FOREIGN KEY (meeting_id) REFERENCES meetings (meeting_id) ON DELETE CASCADE
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci
  COMMENT='Flats that said somebody comes';

-- ----- second yes for a big expense (setting money.second_yes_above, rupees) -----

CREATE TABLE expense_requests (
    request_id          BIGINT UNSIGNED AUTO_INCREMENT PRIMARY KEY,
    public_id           CHAR(36)     NOT NULL,
    title               VARCHAR(80)  NOT NULL,
    category            VARCHAR(16)  NOT NULL,
    amount              INT          NOT NULL,
    spent_on            DATE         NOT NULL,
    photo_key           VARCHAR(255) NULL,
    status              VARCHAR(8)   NOT NULL DEFAULT 'WAITING',
    asked_by_user_id    BIGINT       NOT NULL,
    asked_by_name       VARCHAR(120) NOT NULL,
    asked_at            TIMESTAMP    NOT NULL,
    decided_by_user_id  BIGINT       NULL,
    decided_by_name     VARCHAR(120) NULL,
    decided_at          TIMESTAMP    NULL,
    refuse_reason       VARCHAR(200) NULL,

    CONSTRAINT uq_expense_requests_public_id UNIQUE (public_id),
    CONSTRAINT chk_expense_requests_status CHECK (status IN ('WAITING', 'YES', 'NO', 'BACK'))
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci
  COMMENT='Expenses above the limit that wait for a second person; not in the ledger before the yes';
CREATE INDEX idx_expense_requests_status ON expense_requests (status, asked_at);
