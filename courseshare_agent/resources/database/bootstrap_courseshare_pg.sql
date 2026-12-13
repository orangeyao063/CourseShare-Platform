\set ON_ERROR_STOP on
BEGIN;
SELECT pg_advisory_xact_lock(hashtext('courseshare-db-bootstrap'));
SELECT to_regclass('public.t_agent_profile') IS NULL AS fresh_database \gset
\if :fresh_database
    \ir schema_pg.sql
    \ir init_data_pg.sql
\endif
\ir upgrade_course_kb_binding.sql
\ir upgrade_study_task.sql
\ir upgrade_exercise.sql
\ir upgrade_user_model_config.sql
\ir upgrade_courseshare_identity.sql
\ir upgrade_courseshare_attempts.sql
\ir upgrade_courseshare_prompts.sql
COMMIT;
