-- Phase 8, part F: reporting.
--
-- Reports keep no tables: every number is counted from the records when it is asked for. What
-- they do need is a quick way to the records of a period, which nothing asked for before.

-- Cases reported in a period.
CREATE INDEX ix_service_case_created ON service_case (institution_id, created_at);

-- Cases closed in a period. Most cases of a busy year are closed, the open ones are not here.
CREATE INDEX ix_service_case_closed ON service_case (institution_id, closed_at) WHERE closed_at IS NOT NULL;

-- Maintenance work done in a period, whichever asset it was done on. Records written down by
-- mistake and withdrawn are never counted.
CREATE INDEX ix_asset_maintenance_performed ON asset_maintenance (institution_id, performed_on)
    WHERE withdrawn_reason IS NULL;
