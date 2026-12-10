-- BUG-056: a student signed in on the device limit asks for one more device; the class teacher approves it here.
-- PENDING rows are written by the refused login, APPROVED rows are consumed by the next login from that device.
CREATE TABLE IF NOT EXISTS auth_device_approvals (
    id varchar(36) PRIMARY KEY,
    tenant_id varchar(64) NOT NULL,
    user_id varchar(36) NOT NULL,
    device_id varchar(255) NOT NULL,
    device_name varchar(255),
    status varchar(16) NOT NULL,
    decided_by varchar(36),
    created_at timestamptz NOT NULL,
    updated_at timestamptz NOT NULL,
    CONSTRAINT uq_auth_device_approvals_device UNIQUE (tenant_id, user_id, device_id),
    CONSTRAINT ck_auth_device_approvals_status CHECK (status IN ('PENDING', 'APPROVED'))
);

ALTER TABLE auth_device_approvals ENABLE ROW LEVEL SECURITY;
CREATE POLICY auth_device_approvals_tenant_isolation ON auth_device_approvals
  USING ((select current_setting('app.maintenance_mode', true)) = 'true'
         OR tenant_id = nullif((select current_setting('app.tenant_id', true)), ''))
  WITH CHECK ((select current_setting('app.maintenance_mode', true)) = 'true'
         OR tenant_id = nullif((select current_setting('app.tenant_id', true)), ''));
