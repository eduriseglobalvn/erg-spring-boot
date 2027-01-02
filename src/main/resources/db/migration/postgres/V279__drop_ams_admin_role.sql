-- V279: drop the role "Quản trị tài sản IT" (role_ams_admin). Owner, 02/01/2027: the system admin already does everything it did.
-- Permissions stay: ams.admin and ams.settings.manage are still in the catalog, held by system.super_admin through "*".
-- Nobody held it when this was written (access console, 02/01/2027). If someone does by now, stop and name the count instead
-- of silently taking their access away (same rule as V160): revoke the grant in "Quản lý truy cập", then deploy again.
set local app.maintenance_mode = 'true';

do $$
declare held bigint;
begin
  select (select count(*) from user_roles where role_id = 'role_ams_admin')
       + (select count(*) from user_role_assignments
           where role_id = 'role_ams_admin' and revoked_at is null and (expires_at is null or expires_at > now()))
       + (select count(*) from iam_group_grants
           where role_id = 'role_ams_admin' and revoked_at is null and (expires_at is null or expires_at > now()))
    into held;
  if held > 0 then
    raise exception 'V279: role_ams_admin is still granted % time(s); revoke it in the access console first', held;
  end if;
end $$;

-- Revoked and expired assignments, switches and the role profile go with the role (ON DELETE CASCADE).
delete from role_permissions where role_id = 'role_ams_admin';
delete from roles where id = 'role_ams_admin';
