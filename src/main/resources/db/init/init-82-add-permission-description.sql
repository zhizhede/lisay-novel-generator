-- ============================================================
--  init-82-add-permission-description.sql
--  Add description column to sys_admin_permission / sys_client_permission
--
--  Reason: P2-now init-81 hit "column description does not exist" bug because
--          permission tables were missing the description column while
--          role tables had it. Align them.
--
--  Idempotent: uses ADD COLUMN IF NOT EXISTS (PG >= 9.6).
--  Note: P2-now is already deployed, so existing perm rows will have NULL description.
--        New rows from init-81 will get descriptions.
--  Future: P3 may backfill descriptions for old perms 101-401 / 101-203.
-- ============================================================

DO $$ BEGIN RAISE NOTICE 'init-82 add permission description start'; END $$;

ALTER TABLE sys_admin_permission
    ADD COLUMN IF NOT EXISTS description VARCHAR(255);

ALTER TABLE sys_client_permission
    ADD COLUMN IF NOT EXISTS description VARCHAR(255);

DO $$ BEGIN RAISE NOTICE 'init-82 OK (description column added to both permission tables)'; END $$;