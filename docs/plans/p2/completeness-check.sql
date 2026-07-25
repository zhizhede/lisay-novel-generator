-- ============================================================
--  数据库初始化完备性核对（按 DEVELOPMENT-STANDARDS 4 字段规范版）
--  3 个 init/seed + migrate-1 跑完后用
--  输出规则：pass='✓' 一致；pass='✗' 不一致，缺啥补啥
-- ============================================================

WITH checks(metric, value, expect) AS (
    -- ============ A. 扩展（init-1 §六） ============
    SELECT 'A1.扩展 pgvector',     (SELECT COUNT(*) FROM pg_extension WHERE extname='vector'),     1
    UNION ALL SELECT 'A2.扩展 pg_trgm',    (SELECT COUNT(*) FROM pg_extension WHERE extname='pg_trgm'),  1

    -- ============ B. 表（init-1 + init-2） ============
    UNION ALL SELECT 'B1.sys_admin_user 表',       (SELECT COUNT(*) FROM information_schema.tables WHERE table_name='sys_admin_user'),        1
    UNION ALL SELECT 'B2.sys_admin_role 表',       (SELECT COUNT(*) FROM information_schema.tables WHERE table_name='sys_admin_role'),        1
    UNION ALL SELECT 'B3.sys_admin_user_role 表',  (SELECT COUNT(*) FROM information_schema.tables WHERE table_name='sys_admin_user_role'),   1
    UNION ALL SELECT 'B4.sys_admin_permission 表', (SELECT COUNT(*) FROM information_schema.tables WHERE table_name='sys_admin_permission'),  1
    UNION ALL SELECT 'B5.sys_admin_role_permission 表', (SELECT COUNT(*) FROM information_schema.tables WHERE table_name='sys_admin_role_permission'), 1
    UNION ALL SELECT 'B6.sys_client_user 表',      (SELECT COUNT(*) FROM information_schema.tables WHERE table_name='sys_client_user'),       1
    UNION ALL SELECT 'B7.sys_client_role 表',      (SELECT COUNT(*) FROM information_schema.tables WHERE table_name='sys_client_role'),       1
    UNION ALL SELECT 'B8.sys_client_user_role 表', (SELECT COUNT(*) FROM information_schema.tables WHERE table_name='sys_client_user_role'),  1
    UNION ALL SELECT 'B9.sys_client_permission 表',(SELECT COUNT(*) FROM information_schema.tables WHERE table_name='sys_client_permission'), 1
    UNION ALL SELECT 'B10.sys_client_role_permission 表', (SELECT COUNT(*) FROM information_schema.tables WHERE table_name='sys_client_role_permission'), 1
    UNION ALL SELECT 'B11.sys_refresh_token 表',   (SELECT COUNT(*) FROM information_schema.tables WHERE table_name='sys_refresh_token'),    1
    UNION ALL SELECT 'B12.ai_skill_definition 表', (SELECT COUNT(*) FROM information_schema.tables WHERE table_name='ai_skill_definition'),  1
    UNION ALL SELECT 'B13.ai_tool_definition 表',  (SELECT COUNT(*) FROM information_schema.tables WHERE table_name='ai_tool_definition'),   1
    UNION ALL SELECT 'B14.ai_knowledge_chunk 表',  (SELECT COUNT(*) FROM information_schema.tables WHERE table_name='ai_knowledge_chunk'),   1
    UNION ALL SELECT 'B15.ai_audit_log 表',        (SELECT COUNT(*) FROM information_schema.tables WHERE table_name='ai_audit_log'),         1
    UNION ALL SELECT 'B16.ai_provider_config 表',  (SELECT COUNT(*) FROM information_schema.tables WHERE table_name='ai_provider_config'),   1
    UNION ALL SELECT 'B17.ai_model_config 表',     (SELECT COUNT(*) FROM information_schema.tables WHERE table_name='ai_model_config'),      1
    UNION ALL SELECT 'B18.ai_config_audit_log 表', (SELECT COUNT(*) FROM information_schema.tables WHERE table_name='ai_config_audit_log'),  1

    -- ============ C. 视图（init-1 §六） ============
    UNION ALL SELECT 'C1.v_ai_health 视图', (SELECT COUNT(*) FROM information_schema.views WHERE table_name='v_ai_health'), 1

    -- ============ D. 角色（init-1 §四） ============
    UNION ALL SELECT 'D1.admin 角色数', (SELECT COUNT(*) FROM sys_admin_role WHERE deleted=0), 3
    UNION ALL SELECT 'D2.SUPER_ADMIN',  (SELECT COUNT(*) FROM sys_admin_role WHERE code='SUPER_ADMIN' AND deleted=0), 1
    UNION ALL SELECT 'D3.ADMIN',        (SELECT COUNT(*) FROM sys_admin_role WHERE code='ADMIN'       AND deleted=0), 1
    UNION ALL SELECT 'D4.AUDITOR',      (SELECT COUNT(*) FROM sys_admin_role WHERE code='AUDITOR'     AND deleted=0), 1
    UNION ALL SELECT 'D5.client 角色数',(SELECT COUNT(*) FROM sys_client_role WHERE deleted=0), 2
    UNION ALL SELECT 'D6.USER',         (SELECT COUNT(*) FROM sys_client_role WHERE code='USER' AND deleted=0), 1
    UNION ALL SELECT 'D7.VIP',          (SELECT COUNT(*) FROM sys_client_role WHERE code='VIP'  AND deleted=0), 1

    -- ============ E. 权限码（init-1 §四 + init-2 §P2-1） ============
    UNION ALL SELECT 'E1.admin 权限码', (SELECT COUNT(*) FROM sys_admin_permission WHERE deleted=0),  26   -- 14 P1 + 12 P2
    UNION ALL SELECT 'E2.client 权限码',(SELECT COUNT(*) FROM sys_client_permission WHERE deleted=0), 9
    UNION ALL SELECT 'E3.AI 权限码 501-512', (SELECT COUNT(*) FROM sys_admin_permission WHERE id BETWEEN 501 AND 512), 12

    -- ============ F. 角色-权限绑定（init-1 §四 + init-2 §P2-2） ============
    UNION ALL SELECT 'F1.SUPER_ADMIN 绑定 admin 权限',  (SELECT COUNT(*) FROM sys_admin_role_permission WHERE role_id=1 AND permission_id < 500), 14
    UNION ALL SELECT 'F2.SUPER_ADMIN 绑定 AI 权限',     (SELECT COUNT(*) FROM sys_admin_role_permission WHERE role_id=1 AND permission_id BETWEEN 501 AND 512), 12
    UNION ALL SELECT 'F3.ADMIN 角色绑定',                (SELECT COUNT(*) FROM sys_admin_role_permission WHERE role_id=2 AND permission_id < 500), 9
    UNION ALL SELECT 'F4.ADMIN 绑定 AI list 三件套',     (SELECT COUNT(*) FROM sys_admin_role_permission WHERE role_id=2 AND permission_id IN (501,506,511)), 3
    UNION ALL SELECT 'F5.AUDITOR 绑定',                  (SELECT COUNT(*) FROM sys_admin_role_permission WHERE role_id=3), 3
    UNION ALL SELECT 'F6.USER 角色绑定',                 (SELECT COUNT(*) FROM sys_client_role_permission WHERE role_id=1), 6
    UNION ALL SELECT 'F7.VIP 角色绑定',                  (SELECT COUNT(*) FROM sys_client_role_permission WHERE role_id=2), 9

    -- ============ G. 示例账号（init-1 §四） ============
    UNION ALL SELECT 'G1.admin 示例账号',   (SELECT COUNT(*) FROM sys_admin_user  WHERE deleted=0), 2
    UNION ALL SELECT 'G2.client 示例账号',  (SELECT COUNT(*) FROM sys_client_user WHERE deleted=0), 2
    UNION ALL SELECT 'G3.admin 账号密码已 BCrypt',
        (SELECT COUNT(*) FROM sys_admin_user WHERE deleted=0 AND password NOT IN ('123456')), 2

    -- ============ H. Skill 种子（init-1 §八）— 按规范 status SMALLINT ============
    UNION ALL SELECT 'H1.Skill 种子数（deleted=0）',  (SELECT COUNT(*) FROM ai_skill_definition WHERE deleted = 0), 3
    UNION ALL SELECT 'H2.Skill status=1 启用',       (SELECT COUNT(*) FROM ai_skill_definition WHERE deleted = 0 AND status = 1), 3
    UNION ALL SELECT 'H3.novel.outline',  (SELECT COUNT(*) FROM ai_skill_definition WHERE code='novel.outline'  AND deleted = 0), 1
    UNION ALL SELECT 'H4.novel.chapter',  (SELECT COUNT(*) FROM ai_skill_definition WHERE code='novel.chapter'  AND deleted = 0), 1
    UNION ALL SELECT 'H5.novel.polish',   (SELECT COUNT(*) FROM ai_skill_definition WHERE code='novel.polish'   AND deleted = 0), 1
    UNION ALL SELECT 'H6.novel.polish max_tool_loop=1',(SELECT COUNT(*) FROM ai_skill_definition WHERE code='novel.polish' AND max_tool_loop = 1), 1

    -- ============ I. Provider/Model 业务数据（seed-1） ============
    UNION ALL SELECT 'I1.Provider 总数',         (SELECT COUNT(*) FROM ai_provider_config WHERE deleted=0), 1
    UNION ALL SELECT 'I2.Provider 启用数',       (SELECT COUNT(*) FROM ai_provider_config WHERE status=1 AND deleted=0), 1
    UNION ALL SELECT 'I3.Provider key 已替换',   (SELECT COUNT(*) FROM ai_provider_config WHERE api_key <> '<YOUR_REAL_API_KEY>' AND deleted=0), 1
    UNION ALL SELECT 'I4.Model 总数',            (SELECT COUNT(*) FROM ai_model_config WHERE deleted=0), 3
    UNION ALL SELECT 'I5.Model 启用数',          (SELECT COUNT(*) FROM ai_model_config WHERE status=1 AND deleted=0), 3
    UNION ALL SELECT 'I6.默认 CHAT Model',       (SELECT COUNT(*) FROM ai_model_config WHERE model_type='CHAT'  AND is_default=1 AND deleted=0), 1
    UNION ALL SELECT 'I7.默认 EMBED Model',      (SELECT COUNT(*) FROM ai_model_config WHERE model_type='EMBED' AND is_default=1 AND deleted=0), 1

    -- ============ J. 4 字段规范（DEVELOPMENT-STANDARDS §1）==========
    UNION ALL SELECT 'J1.ai_skill_definition.deleted 列',     (SELECT COUNT(*) FROM information_schema.columns WHERE table_name='ai_skill_definition'  AND column_name='deleted'), 1
    UNION ALL SELECT 'J2.ai_tool_definition.deleted 列',      (SELECT COUNT(*) FROM information_schema.columns WHERE table_name='ai_tool_definition'   AND column_name='deleted'), 1
    UNION ALL SELECT 'J3.ai_audit_log.deleted 列',            (SELECT COUNT(*) FROM information_schema.columns WHERE table_name='ai_audit_log'         AND column_name='deleted'), 1
    UNION ALL SELECT 'J4.ai_config_audit_log.deleted 列',     (SELECT COUNT(*) FROM information_schema.columns WHERE table_name='ai_config_audit_log'  AND column_name='deleted'), 1
    UNION ALL SELECT 'J5.ai_skill_definition.create_time 列', (SELECT COUNT(*) FROM information_schema.columns WHERE table_name='ai_skill_definition'  AND column_name='create_time'), 1
    UNION ALL SELECT 'J6.ai_tool_definition.create_time 列',  (SELECT COUNT(*) FROM information_schema.columns WHERE table_name='ai_tool_definition'   AND column_name='create_time'), 1
    UNION ALL SELECT 'J7.ai_audit_log.create_time 列',        (SELECT COUNT(*) FROM information_schema.columns WHERE table_name='ai_audit_log'         AND column_name='create_time'), 1
    UNION ALL SELECT 'J8.ai_config_audit_log.create_time 列', (SELECT COUNT(*) FROM information_schema.columns WHERE table_name='ai_config_audit_log'  AND column_name='create_time'), 1
    UNION ALL SELECT 'J9.ai_skill_definition.update_time 列', (SELECT COUNT(*) FROM information_schema.columns WHERE table_name='ai_skill_definition'  AND column_name='update_time'), 1
    UNION ALL SELECT 'J10.ai_skill_definition.status SMALLINT',
        (SELECT COUNT(*) FROM information_schema.columns WHERE table_name='ai_skill_definition' AND column_name='status' AND data_type='smallint'), 1
    UNION ALL SELECT 'J11.ai_tool_definition.status SMALLINT',
        (SELECT COUNT(*) FROM information_schema.columns WHERE table_name='ai_tool_definition' AND column_name='status' AND data_type='smallint'), 1
    UNION ALL SELECT 'J12.ai_audit_log.status SMALLINT',
        (SELECT COUNT(*) FROM information_schema.columns WHERE table_name='ai_audit_log' AND column_name='status' AND data_type='smallint'), 1
    UNION ALL SELECT 'J13.ai_config_audit_log.status SMALLINT',
        (SELECT COUNT(*) FROM information_schema.columns WHERE table_name='ai_config_audit_log' AND column_name='status' AND data_type='smallint'), 1
    UNION ALL SELECT 'J14.ai_audit_log.invoked_at TIMESTAMPTZ',
        (SELECT COUNT(*) FROM information_schema.columns WHERE table_name='ai_audit_log' AND column_name='invoked_at' AND data_type='timestamp with time zone'), 1
    UNION ALL SELECT 'J15.ai_tool_definition.enabled 已删',
        (SELECT COUNT(*) FROM information_schema.columns WHERE table_name='ai_tool_definition' AND column_name='enabled'), 0

    -- ============ K. 触发器（migrate-1 §5）==========
    UNION ALL SELECT 'K1.ai_skill_definition.update_time 触发器',    (SELECT COUNT(*) FROM information_schema.triggers WHERE event_object_table='ai_skill_definition'  AND trigger_name='set_update_time'), 1
    UNION ALL SELECT 'K2.ai_tool_definition.update_time 触发器',     (SELECT COUNT(*) FROM information_schema.triggers WHERE event_object_table='ai_tool_definition'   AND trigger_name='set_update_time'), 1
    UNION ALL SELECT 'K3.ai_audit_log.update_time 触发器',           (SELECT COUNT(*) FROM information_schema.triggers WHERE event_object_table='ai_audit_log'         AND trigger_name='set_update_time'), 1
    UNION ALL SELECT 'K4.ai_config_audit_log.update_time 触发器',    (SELECT COUNT(*) FROM information_schema.triggers WHERE event_object_table='ai_config_audit_log'  AND trigger_name='set_update_time'), 1
)
SELECT metric,
       value                                       AS 实际,
       expect                                      AS 期望,
       CASE WHEN value = expect THEN '✓' ELSE '✗' END AS pass
  FROM checks
 ORDER BY metric;