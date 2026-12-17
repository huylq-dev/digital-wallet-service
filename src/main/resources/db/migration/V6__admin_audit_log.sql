-- Audit trail of admin state changes (brief section 4 item 9). Append-only: the trigger rejects
-- UPDATE, DELETE and TRUNCATE for every database user, so history cannot be rewritten.

CREATE TABLE admin_audit_log (
    id                 BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    admin_user_id      BIGINT      NOT NULL,
    action             VARCHAR(30) NOT NULL,
    target_account_no  VARCHAR(10) NOT NULL,
    old_value          VARCHAR(64),
    new_value          VARCHAR(64),
    created_at         TIMESTAMPTZ NOT NULL DEFAULT now(),
    CONSTRAINT fk_admin_audit_log_admin FOREIGN KEY (admin_user_id) REFERENCES users (id),
    CONSTRAINT ck_admin_audit_log_action CHECK (action IN ('WALLET_LOCKED', 'WALLET_UNLOCKED', 'DAILY_LIMIT_CHANGED'))
);

CREATE INDEX idx_admin_audit_log_created_at ON admin_audit_log (created_at);

CREATE FUNCTION forbid_admin_audit_log_change() RETURNS trigger AS $$
BEGIN
    RAISE EXCEPTION 'admin_audit_log is append-only' USING ERRCODE = 'restrict_violation';
END;
$$ LANGUAGE plpgsql;

CREATE TRIGGER trg_admin_audit_log_no_update_delete
    BEFORE UPDATE OR DELETE ON admin_audit_log
    FOR EACH ROW EXECUTE FUNCTION forbid_admin_audit_log_change();

CREATE TRIGGER trg_admin_audit_log_no_truncate
    BEFORE TRUNCATE ON admin_audit_log
    FOR EACH STATEMENT EXECUTE FUNCTION forbid_admin_audit_log_change();
