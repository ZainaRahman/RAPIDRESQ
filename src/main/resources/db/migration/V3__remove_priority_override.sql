-- Priority override was removed: the effective priority is always the value calculated by the priority engine.
ALTER TABLE incidents DROP COLUMN priority_overridden;
ALTER TABLE incidents DROP COLUMN priority_override_reason;
