CREATE TABLE organization_audit_log (
    id UUID PRIMARY KEY,
    organization_id UUID NOT NULL,
    actor_id UUID,
    actor_type VARCHAR(12) NOT NULL,
    action VARCHAR(40) NOT NULL,
    resource_id UUID NOT NULL,
    occurred_at TIMESTAMPTZ NOT NULL,
    result VARCHAR(12) NOT NULL,
    previous_value VARCHAR(24),
    new_value VARCHAR(24),
    CONSTRAINT ck_organization_audit_actor CHECK (
        (actor_type = 'USER' AND actor_id IS NOT NULL) OR (actor_type = 'STRIPE' AND actor_id IS NULL)
    )
);

CREATE INDEX idx_organization_audit_history
    ON organization_audit_log (organization_id, occurred_at DESC, id DESC);

CREATE FUNCTION reject_organization_audit_mutation() RETURNS TRIGGER
LANGUAGE plpgsql AS $$
BEGIN
    RAISE EXCEPTION 'Organization audit records are append-only' USING ERRCODE = '55000';
END;
$$;

CREATE TRIGGER organization_audit_append_only
    BEFORE UPDATE OR DELETE OR TRUNCATE ON organization_audit_log
    FOR EACH STATEMENT EXECUTE FUNCTION reject_organization_audit_mutation();
