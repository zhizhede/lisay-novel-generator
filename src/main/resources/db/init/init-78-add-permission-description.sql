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

-- 2026-08-16: 雪花 → AUTO_INCREMENT 改造同步补 type 列。
-- migrate-21 用 'CLIENT'/'ADMIN' 区分管理端 vs 客户端权限类型。
ALTER TABLE sys_admin_permission
    ADD COLUMN IF NOT EXISTS type VARCHAR(16) NOT NULL DEFAULT 'ADMIN';

ALTER TABLE sys_client_permission
    ADD COLUMN IF NOT EXISTS type VARCHAR(16) NOT NULL DEFAULT 'CLIENT';

-- 2026-08-16: 雪花 → AUTO_INCREMENT 改造同步补 version 列（init-130/140 的 INSERT 用了它）。
-- MP 乐观锁字段，所有权限表统一加上，保持与 BaseAuditEntity 6 字段一致。
ALTER TABLE sys_admin_permission
    ADD COLUMN IF NOT EXISTS version INTEGER NOT NULL DEFAULT 0;

ALTER TABLE sys_client_permission
    ADD COLUMN IF NOT EXISTS version INTEGER NOT NULL DEFAULT 0;

DO $$ BEGIN RAISE NOTICE 'init-82 OK (description column added to both permission tables)'; END $$;