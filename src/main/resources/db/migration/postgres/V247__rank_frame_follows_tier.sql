-- A frame picked before (mostly "Dùng khung" in the promotion dialog) stayed behind when the student moved to another tier, so the
-- boards drew an old tier's frame. From here a tier change drops the choice; this clears the ones already stuck.
-- "Không dùng" (tier_key null) stays. Forced RLS: the migration acts on all tenants (transaction-local).
select set_config('app.maintenance_mode', 'true', true);

delete from student_frame_choice where tier_key is not null;
