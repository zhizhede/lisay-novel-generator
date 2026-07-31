-- ============================================================
--  P3 Day 3.5 (2026-08-01) - 绑定 character + outline 权限到角色
--  SUPER_ADMIN (id=1) + ADMIN (id=2) 全有 + AUDITOR (id=3) 只读
-- ============================================================

INSERT INTO sys_admin_role_permission (id, role_id, permission_id, status, created_by, updated_by, version)
SELECT * FROM (VALUES
    -- SUPER_ADMIN: 全部
    (9001::bigint, 1::bigint, 613::bigint, 1::smallint, 0::bigint, 0::bigint, 0),
    (9002::bigint, 1::bigint, 614::bigint, 1::smallint, 0::bigint, 0::bigint, 0),
    (9003::bigint, 1::bigint, 615::bigint, 1::smallint, 0::bigint, 0::bigint, 0),
    (9004::bigint, 1::bigint, 616::bigint, 1::smallint, 0::bigint, 0::bigint, 0),
    (9005::bigint, 1::bigint, 617::bigint, 1::smallint, 0::bigint, 0::bigint, 0),
    (9006::bigint, 1::bigint, 625::bigint, 1::smallint, 0::bigint, 0::bigint, 0),
    (9007::bigint, 1::bigint, 626::bigint, 1::smallint, 0::bigint, 0::bigint, 0),
    (9008::bigint, 1::bigint, 627::bigint, 1::smallint, 0::bigint, 0::bigint, 0),
    (9009::bigint, 1::bigint, 628::bigint, 1::smallint, 0::bigint, 0::bigint, 0),
    (9010::bigint, 1::bigint, 629::bigint, 1::smallint, 0::bigint, 0::bigint, 0),
    -- ADMIN: 全有
    (9101::bigint, 2::bigint, 613::bigint, 1::smallint, 0::bigint, 0::bigint, 0),
    (9102::bigint, 2::bigint, 614::bigint, 1::smallint, 0::bigint, 0::bigint, 0),
    (9103::bigint, 2::bigint, 615::bigint, 1::smallint, 0::bigint, 0::bigint, 0),
    (9104::bigint, 2::bigint, 616::bigint, 1::smallint, 0::bigint, 0::bigint, 0),
    (9105::bigint, 2::bigint, 617::bigint, 1::smallint, 0::bigint, 0::bigint, 0),
    (9106::bigint, 2::bigint, 625::bigint, 1::smallint, 0::bigint, 0::bigint, 0),
    (9107::bigint, 2::bigint, 626::bigint, 1::smallint, 0::bigint, 0::bigint, 0),
    (9108::bigint, 2::bigint, 627::bigint, 1::smallint, 0::bigint, 0::bigint, 0),
    (9109::bigint, 2::bigint, 628::bigint, 1::smallint, 0::bigint, 0::bigint, 0),
    (9110::bigint, 2::bigint, 629::bigint, 1::smallint, 0::bigint, 0::bigint, 0),
    -- AUDITOR: 只读 list + export
    (9201::bigint, 3::bigint, 613::bigint, 1::smallint, 0::bigint, 0::bigint, 0),
    (9202::bigint, 3::bigint, 617::bigint, 1::smallint, 0::bigint, 0::bigint, 0),
    (9203::bigint, 3::bigint, 625::bigint, 1::smallint, 0::bigint, 0::bigint, 0),
    (9204::bigint, 3::bigint, 629::bigint, 1::smallint, 0::bigint, 0::bigint, 0)
) AS v(id, role_id, permission_id, status, created_by, updated_by, version)
WHERE NOT EXISTS (
    SELECT 1 FROM sys_admin_role_permission
    WHERE role_id = v.role_id AND permission_id = v.permission_id AND deleted = 0
);