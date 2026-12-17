-- Comments and the "next action" note use columns that V0007 already created. This adds the
-- rules the database keeps for them, so they hold even for SQL that skips the application.

-- A comment says something.
ALTER TABLE service_case_activity
    ADD CONSTRAINT ck_case_activity_comment
        CHECK (activity_type <> 'COMMENT' OR btrim(coalesce(note, '')) <> '');

-- The next action is either absent or real text, and a finished case has nothing left to do.
ALTER TABLE service_case
    ADD CONSTRAINT ck_service_case_next_action
        CHECK (next_action IS NULL OR (next_action = btrim(next_action) AND next_action <> '')),
    ADD CONSTRAINT ck_service_case_next_action_finished
        CHECK (status NOT IN ('CLOSED', 'CANCELLED') OR next_action IS NULL);
