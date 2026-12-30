-- Index clean-up from the production survey of 30/12/2026 (pg_stat_user_indexes since 17/12, structure checked on a fresh schema).
-- Every index here is covered by another index on the same table, so no query loses its access path; each write to the table
-- maintains one index less. Non-transactional by design: ONLY `DROP INDEX CONCURRENTLY` (see V114).

-- Same columns as a unique index, a primary key or a twin on the table (for user_permissions the twin that stays is idx_user_permission_overrides_user_id).
DROP INDEX CONCURRENTLY IF EXISTS idx_profiles_user_id;
DROP INDEX CONCURRENTLY IF EXISTS idx_user_permissions_user_id;
DROP INDEX CONCURRENTLY IF EXISTS idx_curriculum_subjects_tenant_code;
DROP INDEX CONCURRENTLY IF EXISTS idx_refresh_token_history_hash;
DROP INDEX CONCURRENTLY IF EXISTS idx_curriculum_teaching_plan_scope;
DROP INDEX CONCURRENTLY IF EXISTS idx_teaching_schedule_settings_tenant;
DROP INDEX CONCURRENTLY IF EXISTS student_rank_reset_tenant;

-- A leading prefix of the table's primary key or of a unique index.
DROP INDEX CONCURRENTLY IF EXISTS idx_assignment_progress_aggregates_lookup;
DROP INDEX CONCURRENTLY IF EXISTS idx_curriculum_class_subject_allocations_scope;
DROP INDEX CONCURRENTLY IF EXISTS idx_lms_assignment_reminders_tenant;
DROP INDEX CONCURRENTLY IF EXISTS idx_lms_gradebook_student_notes_sheet;
DROP INDEX CONCURRENTLY IF EXISTS idx_lms_lesson_log_entries_tenant;
DROP INDEX CONCURRENTLY IF EXISTS idx_lms_lesson_log_changes_tenant;
DROP INDEX CONCURRENTLY IF EXISTS idx_notification_preferences_user;
DROP INDEX CONCURRENTLY IF EXISTS idx_school_travel_times_tenant;
DROP INDEX CONCURRENTLY IF EXISTS idx_student_badge_tenant;
DROP INDEX CONCURRENTLY IF EXISTS idx_student_discussion_follows_tenant;
DROP INDEX CONCURRENTLY IF EXISTS idx_student_discussion_reactions_target;
DROP INDEX CONCURRENTLY IF EXISTS idx_student_frame_tenant;
DROP INDEX CONCURRENTLY IF EXISTS idx_student_frame_choice_tenant;
DROP INDEX CONCURRENTLY IF EXISTS idx_student_pet_tenant;
DROP INDEX CONCURRENTLY IF EXISTS idx_student_pet_item_tenant;
DROP INDEX CONCURRENTLY IF EXISTS idx_student_pet_rest_tenant;
DROP INDEX CONCURRENTLY IF EXISTS idx_student_pet_species_tenant;
DROP INDEX CONCURRENTLY IF EXISTS idx_student_rank_replay_tenant;
DROP INDEX CONCURRENTLY IF EXISTS idx_student_theme_tenant;
DROP INDEX CONCURRENTLY IF EXISTS idx_student_tier_cutoff_tenant;
DROP INDEX CONCURRENTLY IF EXISTS idx_student_tier_seen_tenant;
DROP INDEX CONCURRENTLY IF EXISTS idx_student_wallet_tenant;
DROP INDEX CONCURRENTLY IF EXISTS ix_tk_saturday_modes_tenant;
DROP INDEX CONCURRENTLY IF EXISTS idx_tk_teaching_confirmations_tenant;
DROP INDEX CONCURRENTLY IF EXISTS idx_tk_teaching_month_lines_tenant;
DROP INDEX CONCURRENTLY IF EXISTS idx_tk_teaching_months_tenant;

-- Never read in 13 days, and an index with the same leading columns stays: idx_lms_attempts_tenant_quiz and
-- idx_auth_login_attempts_ip_result_created.
DROP INDEX CONCURRENTLY IF EXISTS idx_lms_attempts_tenant_quiz_updated;
DROP INDEX CONCURRENTLY IF EXISTS idx_auth_login_attempts_ip_result;
