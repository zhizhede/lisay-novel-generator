-- ============================================================
--  init-120-p4-streaming-generation-permissions.sql
--  P4 D-14/15/16 流式生成 + 模板化生成 + 断点续传 - 权限码补漏 + 验证
--
--  ⚠️  本 SQL 是"补漏 + 验证"脚本，不是初始化脚本。
--     实际权限码定义在 P3 / P4 各 controller 提交时已经写好：
--     - admin 段 610-635 + 701-702（init-110 写了 601-612；其他来自 controller commit）
--     - client 段 633-646（P4 D-14 写 controller 时 init-? 写了）
--  本 SQL 只做：
--     §1 补漏：把 role-perm 关系中遗漏的绑上
--     §2 验证：SELECT 报告当前所有 P4 相关权限码 + role 绑定
--     §3 文档：注释清楚 5 库权限码 map（前端 router / 后端 controller 引用）
--
--  段位：
--    admin 段：601-643 (43 条 P3+P4) + 701-702 (P4 新)
--    client 段：621-646 (26 条 P3+P4) + 513-521 (init-81) + 3 条 ai:client:*
--
--  5 库权限码（用于前端 router meta.permission + 后端 @PreAuthorize）：
--    素材库         novel:material:*         (admin 615-618)   /  novel:my-material:*         (client 635-638, 643)
--    大纲库         novel:outline:list,610   (admin)            /  novel:my-outline:list,generate (client 629, 630)
--    细纲库         701 chapter-outline:gen  (admin)            /  634 my-chapter-outline:gen   (client)
--    成品库         701 chapter:gen          (admin)            /  633 my-chapter:gen           (client)
--    模板库         620-623 template:*       (admin)            /  640 my-template:list         (client, 只读)
--    Skill 库       630-635 ai:skill:*       (admin)            /  644-645 my-skill:list/read    (client, 只读)
--    角色档案       619 character:gen-stream (admin)            /  639 my-character:gen-stream  (client)
--    AI 对话实验室  --                                          /  646 my-ai-chat:invoke        (client)
--    断点续传       -- chapter:resume 等同 chapter:gen (admin)  /  641 my-chapter:resume (client)
-- ============================================================

DO $$ BEGIN RAISE NOTICE 'init-120 P4 流式生成权限码补漏 start'; END $$;

-- ===========================================================
-- §1 补漏：把已有权限码的 role 关系补齐
-- ===========================================================

-- 1.1 outline generate 应当 ADMIN (role 2) + 审稿 (role 3) 都能用
--     当前只绑了 role 1，补 role 2/3
INSERT INTO sys_admin_role_permission (id, role_id, permission_id, create_time)
VALUES
    (20610, 2, 610, NOW()),   -- ADMIN 也能触发大纲生成
    (30610, 3, 610, NOW())    -- role 3 (审核 / 编辑) 也能触发
ON CONFLICT DO NOTHING;

-- 1.2 ai:skill 6 条全部没绑（630-635），补 role 1 (SUPER_ADMIN) 全部 + role 2 (ADMIN) 部分
INSERT INTO sys_admin_role_permission (id, role_id, permission_id, create_time)
VALUES
    -- SUPER_ADMIN 绑 5 条 (skill delete 634 是 SUPER_ADMIN-only 风险操作)
    (10630, 1, 630, NOW()),  -- list skills
    (10631, 1, 631, NOW()),  -- read skill
    (10632, 1, 632, NOW()),  -- update skill
    (10634, 1, 634, NOW()),  -- reload skill registry
    -- ADMIN 绑 list + read 2 条（不能 update / delete / reload 防止误改）
    (20630, 2, 630, NOW()),
    (20631, 2, 631, NOW())
ON CONFLICT DO NOTHING;

-- 1.3 outline create/update/delete (626-628) 应当 ADMIN (role 2) 也能用
INSERT INTO sys_admin_role_permission (id, role_id, permission_id, create_time)
VALUES
    (30626, 3, 626, NOW()),
    (30627, 3, 627, NOW()),
    (30628, 3, 628, NOW())
ON CONFLICT DO NOTHING;

-- 1.4 chapter generate (701) + chapter-outline generate (702) 应当 ADMIN (role 2) 也能用
INSERT INTO sys_admin_role_permission (id, role_id, permission_id, create_time)
VALUES
    (30701, 3, 701, NOW()),
    (30702, 3, 702, NOW())
ON CONFLICT DO NOTHING;

-- 1.5 client 端模板库目前只 1 条 (640 list)，补 client 模板 save/delete 给 USER/VIP 拥有自己的模板能力
--     复用 admin 段 template 语义，但用 my-template 前缀
INSERT INTO sys_client_permission (id, code, name, status, create_time, update_time, deleted, description)
VALUES
    (647, 'novel:my-template:save',   'save my template',  1, NOW(), NOW(), 0, 'Save user-owned template skeleton (private)'),
    (648, 'novel:my-template:delete', 'delete my template', 1, NOW(), NOW(), 0, 'Soft-delete user-owned template')
ON CONFLICT (id) DO NOTHING;

-- USER (role 1) + VIP (role 2) 绑
INSERT INTO sys_client_role_permission (id, role_id, permission_id, create_time)
VALUES
    (10647, 1, 647, NOW()),
    (10648, 1, 648, NOW()),
    (20647, 2, 647, NOW()),
    (20648, 2, 648, NOW())
ON CONFLICT DO NOTHING;

-- ===========================================================
-- §2 验证：报告当前所有 P4 相关权限码 + role 绑定
-- ===========================================================
DO $$
DECLARE
    rec RECORD;
    cnt_perm INT := 0;
    cnt_role_perm INT := 0;
    cnt_unbound INT := 0;
BEGIN
    RAISE NOTICE '=== P4 权限码现状报告 ===';
    RAISE NOTICE '-- admin 段 601-702 (不含 613-625/636-700 已被 ON CONFLICT 跳过) --';
    FOR rec IN
        SELECT a.id, a.code, COALESCE(string_agg(b.role_id::text, ',' ORDER BY b.role_id), '<UNBOUND>') AS roles
        FROM sys_admin_permission a
        LEFT JOIN sys_admin_role_permission b ON b.permission_id = a.id
        WHERE a.id IN (610, 612, 617, 619, 620, 621, 622, 623, 626, 627, 628, 629, 630, 631, 632, 633, 634, 635, 701, 702)
          AND a.deleted = 0
        GROUP BY a.id, a.code
        ORDER BY a.id
    LOOP
        RAISE NOTICE 'admin % % roles=[%]', rpad(rec.id::text, 5), rpad(rec.code, 40), rec.roles;
        cnt_perm := cnt_perm + 1;
        IF rec.roles = '<UNBOUND>' THEN cnt_unbound := cnt_unbound + 1; END IF;
    END LOOP;
    RAISE NOTICE '-- client 段 633-648 --';
    FOR rec IN
        SELECT a.id, a.code, COALESCE(string_agg(b.role_id::text, ',' ORDER BY b.role_id), '<UNBOUND>') AS roles
        FROM sys_client_permission a
        LEFT JOIN sys_client_role_permission b ON b.permission_id = a.id
        WHERE a.id BETWEEN 633 AND 648
          AND a.deleted = 0
        GROUP BY a.id, a.code
        ORDER BY a.id
    LOOP
        RAISE NOTICE 'client % % roles=[%]', rpad(rec.id::text, 5), rpad(rec.code, 40), rec.roles;
        cnt_perm := cnt_perm + 1;
        IF rec.roles = '<UNBOUND>' THEN cnt_unbound := cnt_unbound + 1; END IF;
    END LOOP;
    RAISE NOTICE '=== 总计 P4 相关权限码 % 条，未绑定 role % 条 ===', cnt_perm, cnt_unbound;
    IF cnt_unbound > 0 THEN
        RAISE WARNING '存在 % 条权限码未绑定任何 role，请检查 §1 补漏 INSERT', cnt_unbound;
    END IF;
END $$;

DO $$ BEGIN RAISE NOTICE 'init-120 P4 流式生成权限码补漏 OK'; END $$;

-- ============================================================
--  5 库权限码使用指引（前端 router + 后端 @PreAuthorize 引用）：

--  [admin 端 - 管理后台]
--    素材库 CRUD:        novel:material:list/615, create/616, update/617, delete/618, generate/626
--    大纲库:             novel:outline:list/609, create/626, update/627, delete/628, generate/610, export/629
--    细纲库:             701 chapter-outline:generate
--    成品库:             novel:chapter:list/611, generate/701, publish/612
--    模板库:             novel:template:list/620, save/621, delete/622, reload/623, export/627, import/628, preview/629
--    Skill 库:           ai:skill:list/630, read/631, update/632, delete/633, reload/634, audit/635
--    角色档案 5 层流式:   novel:character:generate-stream/619

--  [client 端 - 客户端]
--    素材库:             635-638 list/create/update/delete, 643 generate
--    大纲库:             629 list, 630 generate
--    细纲库:             634 generate, 642 resume
--    成品库:             631 list, 632 publish, 633 generate, 641 resume
--    模板库:             640 list, 647 save, 648 delete
--    Skill 库:           644 list, 645 read (只读)
--    角色档案 5 层流式:   639 generate-stream
--    AI 对话实验室:      646 ai-chat:invoke

--  前端 router 写法：
--    {
--      path: '/admin/template',
--      name: 'TemplateLibrary',
--      meta: { title: '模板库', permission: 'novel:template:list' }
--    }

--  前端 router 守卫写法（admin-ui/src/router/index.ts beforeEach）：
--    if (to.meta.permission && !userPermissions.includes(to.meta.permission)) {
--      next({ name: 'Forbidden' })
--    }

--  后端 controller 写法（AdminNovelGenerationStreamController 等）：
--    @PreAuthorize("hasAuthority('novel:chapter:generate')")
--    @PostMapping("/chapter/generate-stream")
--    public SseEmitter chapterStream(...) { ... }

--  验证清单（pr self-check）：
--    1. 所有 5 库 controller 加 @PreAuthorize
--    2. 11 个 router 加 meta.permission
--    3. Layout.vue 侧边栏菜单按 userPermissions 过滤
--    4. 启动时 GET /api/admin/me/permissions（待实现） 缓存到 localStorage
-- ============================================================