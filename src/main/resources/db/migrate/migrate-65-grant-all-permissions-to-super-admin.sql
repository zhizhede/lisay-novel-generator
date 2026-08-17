-- ============================================================
--  migrate-65-grant-all-permissions-to-super-admin.sql
--  SUPER_ADMIN 绑定全部权限码（新旧表同步补齐）
--
--  ⚠️  背景（2026-08-17 用户要求"对于 admin 用户，所有权限全部启用"）：
--      admin 账号（id=1）绑定 SUPER_ADMIN(role 1) + AUDITOR(role 3)。
--      migrate-64 已补注册 22 条缺失码并绑定 role 1（新表 SUPER_ADMIN 达 68 条
--      = 全部 52 条 ADMIN + 全部 16 条 SHARED，旧表 68/68 已全绑）。
--      剩余缺口：新表 sys_permission 中 57 条 CLIENT 类型码（id 10001-10xxx，
--      客户端权限段）未绑定任何 admin 角色 —— 本次补全到 SUPER_ADMIN，
--      使新表 SUPER_ADMIN 绑定数 = 125（全量）。
--
--  影响面说明：
--      - CLIENT 码绑定到 SUPER_ADMIN 无副作用：admin 端菜单/AOP 只按
--        ADMIN/SHARED 码匹配；客户端登录走 client 表，互不影响。
--      - 角色管理 UI 读旧表，旧表无 CLIENT 概念，UI 显示不受影响。
--
--  执行后必须热重载 AOP 缓存：
--    curl -X POST /api/sys/role/reload  （仅 SUPER_ADMIN，否则需重启后端）
--
--  前端 localStorage 缓存的 admin_permissions 也要刷新（重新登录即可）。
-- ============================================================

DO $$ BEGIN RAISE NOTICE 'migrate-65 SUPER_ADMIN 全量权限绑定 start'; END $$;

-- ===========================================================
-- §1 新表 sys_role_permission：SUPER_ADMIN(role 1) 绑定全部权限码
--     id 为 identity 列，自动生成，不手工指定，避免 id 冲突
-- ===========================================================
INSERT INTO sys_role_permission (
    role_id, permission_id,
    version, create_time, update_time, deleted, created_by, updated_by
)
SELECT 1, p.id, 0, NOW(), NOW(), 0, NULL, NULL
FROM sys_permission p
WHERE p.deleted = 0
  AND NOT EXISTS (
      SELECT 1 FROM sys_role_permission rp
      WHERE rp.role_id = 1 AND rp.permission_id = p.id AND rp.deleted = 0
  )
ON CONFLICT (role_id, permission_id) WHERE deleted = 0 DO NOTHING;

-- ===========================================================
-- §2 验证
-- ===========================================================
DO $$
DECLARE
    v_total       INT;
    v_bound       INT;
    v_orphan      INT;
BEGIN
    SELECT COUNT(*) INTO v_total FROM sys_permission WHERE deleted = 0;
    SELECT COUNT(*) INTO v_bound
    FROM sys_role_permission rp
    WHERE rp.role_id = 1 AND rp.deleted = 0;

    SELECT COUNT(*) INTO v_orphan
    FROM sys_role_permission rp
    WHERE rp.deleted = 0
      AND NOT EXISTS (SELECT 1 FROM sys_permission p
                      WHERE p.id = rp.permission_id AND p.deleted = 0);

    RAISE NOTICE '=== §2 SUPER_ADMIN 权限绑定报告 ===';
    RAISE NOTICE 'sys_permission 总权限码 = %', v_total;
    RAISE NOTICE 'SUPER_ADMIN 新表已绑定   = %', v_bound;
    RAISE NOTICE '新表孤儿 role_permission = %', v_orphan;

    IF v_bound = v_total THEN
        RAISE NOTICE '✅ SUPER_ADMIN 已绑定全部 % 条权限码', v_total;
    ELSE
        RAISE WARNING '⚠️ SUPER_ADMIN 绑定 % / %，仍有 % 条未绑',
            v_bound, v_total, v_total - v_bound;
    END IF;
    IF v_orphan > 0 THEN
        RAISE WARNING '⚠️ 新表存在 % 条孤儿 role_permission', v_orphan;
    END IF;
END $$;

DO $$ BEGIN RAISE NOTICE 'migrate-65 SUPER_ADMIN 全量权限绑定 OK'; END $$;
