-- ============================================================
--  init-95-ai-triggers.sql
--  update_time trigger: function definition + 18 tables centralized install
--
--  MUST run after all CREATE TABLE (else relation does not exist)
--  Trigger function definition consolidated here (decision F4)
--  Trigger FOREACH covers all business tables (decision G1: audit_log too)
--
--  Coverage (18 tables):
--    sys_* (11):  admin_user/role/user_role/permission/role_permission
--                 client_user/role/user_role/permission/role_permission
--                 refresh_token
--    ai_* P1 (4): skill_definition/tool_definition/knowledge_chunk/audit_log
--    ai_* P2 (3): provider_config/model_config/config_audit_log
-- ============================================================

DO $$ BEGIN RAISE NOTICE 'init-95 sec 0 trg_set_update_time function definition'; END $$;

CREATE OR REPLACE FUNCTION trg_set_update_time()
RETURNS TRIGGER AS $$
BEGIN
    NEW.update_time = NOW();
    RETURN NEW;
END;
$$ LANGUAGE plpgsql;

-- sec 9, update_time trigger centralized install (18 tables FOREACH)
DO $$
DECLARE
    t TEXT;
BEGIN
    FOREACH t IN ARRAY ARRAY[
        'sys_admin_user',
        'sys_admin_role',
        'sys_admin_user_role',
        'sys_admin_permission',
        'sys_admin_role_permission',
        'sys_client_user',
        'sys_client_role',
        'sys_client_user_role',
        'sys_client_permission',
        'sys_client_role_permission',
        'sys_refresh_token',
        'ai_skill_definition',
        'ai_tool_definition',
        'ai_knowledge_chunk',
        'ai_audit_log',
        'ai_provider_config',
        'ai_model_config',
        'ai_config_audit_log'
    ] LOOP
        EXECUTE format('DROP TRIGGER IF EXISTS set_update_time ON %I', t);
        EXECUTE format(
            'CREATE TRIGGER set_update_time BEFORE UPDATE ON %I '
            'FOR EACH ROW EXECUTE FUNCTION trg_set_update_time()',
            t
        );
    END LOOP;
END $$;

DO $$ BEGIN RAISE NOTICE 'init-95 trigger centralized install OK (18 tables)'; END $$;
-- sec 9 supplement, COMMENT ON filling (PR-2 landing)
-- Covers 7 sys_* tables whose COMMENT was missed during CREATE TABLE
DO $$ BEGIN RAISE NOTICE 'init-95 COMMENT filling (7 sys_* tables)'; END $$;

COMMENT ON TABLE  sys_admin_permission             IS 'admin permission table - static def, loaded by AdminRoleManageService at startup';
COMMENT ON COLUMN sys_admin_permission.code        IS 'permission code, e.g. admin.user.create / admin.role.assign';
COMMENT ON COLUMN sys_admin_permission.name        IS 'permission name (Chinese display)';
COMMENT ON COLUMN sys_admin_permission.status      IS '0=disabled 1=enabled';
COMMENT ON COLUMN sys_admin_permission.deleted     IS '0=normal 1=soft-deleted';

COMMENT ON TABLE  sys_admin_user_role              IS 'admin user-role association (M:N); cancel via soft-delete (partial unique allows re-assignment)';
COMMENT ON COLUMN sys_admin_user_role.user_id      IS 'sys_admin_user.id';
COMMENT ON COLUMN sys_admin_user_role.role_id      IS 'sys_admin_role.id';
COMMENT ON COLUMN sys_admin_user_role.deleted      IS '0=valid 1=cancelled';

COMMENT ON TABLE  sys_admin_role_permission        IS 'admin role-permission association (M:N); revoke via soft-delete';
COMMENT ON COLUMN sys_admin_role_permission.role_id        IS 'sys_admin_role.id';
COMMENT ON COLUMN sys_admin_role_permission.permission_id  IS 'sys_admin_permission.id';
COMMENT ON COLUMN sys_admin_role_permission.deleted        IS '0=valid 1=revoked';

COMMENT ON TABLE  sys_client_permission             IS 'client permission table';
COMMENT ON COLUMN sys_client_permission.code        IS 'permission code, e.g. novel.read / chapter.read';
COMMENT ON COLUMN sys_client_permission.name        IS 'permission name (Chinese display)';
COMMENT ON COLUMN sys_client_permission.status      IS '0=disabled 1=enabled';
COMMENT ON COLUMN sys_client_permission.deleted     IS '0=normal 1=soft-deleted';

COMMENT ON TABLE  sys_client_user_role              IS 'client user-role association (M:N); cancel via soft-delete';
COMMENT ON COLUMN sys_client_user_role.user_id      IS 'sys_client_user.id';
COMMENT ON COLUMN sys_client_user_role.role_id      IS 'sys_client_role.id';
COMMENT ON COLUMN sys_client_user_role.deleted      IS '0=valid 1=cancelled';

COMMENT ON TABLE  sys_client_role_permission        IS 'client role-permission association (M:N); revoke via soft-delete';
COMMENT ON COLUMN sys_client_role_permission.role_id        IS 'sys_client_role.id';
COMMENT ON COLUMN sys_client_role_permission.permission_id  IS 'sys_client_permission.id';
COMMENT ON COLUMN sys_client_role_permission.deleted        IS '0=valid 1=revoked';

COMMENT ON TABLE  sys_refresh_token             IS 'Refresh Token table (admin + client share, user_type distinguishes, physical cleanup for expired)';
COMMENT ON COLUMN sys_refresh_token.user_type   IS 'ADMIN or CLIENT';
COMMENT ON COLUMN sys_refresh_token.user_id     IS 'related user id';
COMMENT ON COLUMN sys_refresh_token.token       IS 'Refresh Token string (partial unique allows re-issue same-name token)';
COMMENT ON COLUMN sys_refresh_token.expires_at  IS 'expiration time';
COMMENT ON COLUMN sys_refresh_token.revoked     IS '0=valid 1=revoked (business revoke, separate from deleted)';
COMMENT ON COLUMN sys_refresh_token.deleted      IS '0=normal 1=soft-deleted (audit field)';

DO $$ BEGIN RAISE NOTICE 'init-95 COMMENT filling OK (7 sys_* tables)'; END $$;