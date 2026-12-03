-- Enforce append-only semantics at the database level for audit and lifecycle history.
-- Even a buggy service (or a manual SQL session) cannot silently rewrite history rows.

CREATE OR REPLACE FUNCTION rr_prevent_history_mutation() RETURNS trigger AS $$
BEGIN
    RAISE EXCEPTION 'Table % is append-only; % is not permitted', TG_TABLE_NAME, TG_OP;
END;
$$ LANGUAGE plpgsql;

CREATE TRIGGER trg_audit_logs_append_only
    BEFORE UPDATE OR DELETE ON audit_logs
    FOR EACH ROW EXECUTE FUNCTION rr_prevent_history_mutation();

CREATE TRIGGER trg_status_history_append_only
    BEFORE UPDATE OR DELETE ON incident_status_history
    FOR EACH ROW EXECUTE FUNCTION rr_prevent_history_mutation();
