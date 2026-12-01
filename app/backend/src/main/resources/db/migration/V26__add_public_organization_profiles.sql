ALTER TABLE organizations
    ADD COLUMN public_slug VARCHAR(80),
    ADD COLUMN logo_url VARCHAR(2048),
    ADD CONSTRAINT uk_organizations_public_slug UNIQUE (public_slug),
    ADD CONSTRAINT ck_organizations_public_slug CHECK (public_slug ~ '^[a-z0-9]+(-[a-z0-9]+)*$');

CREATE INDEX idx_events_public_organization
    ON events (organization_id, start_date, id)
    WHERE published AND event_status = 'PUBLISHED';
