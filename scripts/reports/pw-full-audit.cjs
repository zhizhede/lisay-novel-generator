// 全链路巡检脚本：真实浏览器（Playwright Chromium）"像人一样点击页面"
// 目标：对 client 端前后端整条链路做全面体检，记录流程中的阻塞点。
//
// 检查维度（每个页面四重检查）：
//   1) 加载   —— goto 成功 + 路由 afterEach 设置的 document.title 更新到预期值
//   2) JS 报错 —— pageerror（含动态 import chunk 加载失败 = 最常见阻塞点）
//   3) 网络   —— /api/ 请求 4xx/5xx（记录 URL + status + 响应体摘要）
//   4) 内容   —— body 文本非空、无加载遮罩残留
// 交互流（真人式点击）：
//   A. 匿名访问首页 / AI 对话
//   B. /auth 登录 → 断言跳转
//   C. 5 库逐页巡检
//   D. 项目库：新建项目 → 列表出现 → 删除清理
//   E. AI 对话：发送消息 → 收到回复
//
// 用法: node scripts/reports/pw-full-audit.cjs [baseUrl]
const { chromium } = require('playwright');
const fs = require('fs');
const path = require('path');

const BASE = process.argv[2] || 'http://localhost:5173';
const USER = { name: 'user', pass: '123456' };
const OUT_DIR = path.join(__dirname, 'audit-' + new Date().toISOString().replace(/[:.]/g, '-').slice(0, 19));
fs.mkdirSync(OUT_DIR, { recursive: true });

// ===== 统计与阻塞点收集 =====
const stats = { pages: 0, passed: 0, failed: 0 };
const blockPoints = []; // { stage, page, type, detail, screenshot? }

let passed = 0, failed = 0;
function check(name, ok, extra) {
  if (ok) { passed++; console.log(`  PASS  ${name}${extra ? '  ' + extra : ''}`); }
  else { failed++; console.log(`  FAIL  ${name}${extra ? '  ' + extra : ''}`); }
}

// 页面清单（title 来自 router meta；巡检时标题必须更新到包含这些词）
const PAGES = [
  { path: '/',                   title: '首页' },
  { path: '/ai-chat-lab',        title: 'AI 对话实验室' },
  { path: '/my-ai-config',       title: '我的 AI 配置' },
  { path: '/my/projects',        title: '项目库' },
  { path: '/my/characters',      title: '角色档案' },
  { path: '/my/outlines',        title: '大纲库' },
  { path: '/my/chapter-outlines',title: '细纲库' },
  { path: '/my/chapters',        title: '成品库' },
  { path: '/my/materials',       title: '素材库' },
  { path: '/my/skill',           title: 'Skill 库' },
  { path: '/generate',           title: '小说生成' },
  { path: '/client/parse/upload',   title: '小说解析 · 上传' },
  { path: '/client/parse/progress', title: '小说解析 · 进度' },
  { path: '/client/parse/result',   title: '小说解析 · 结果' },
];

// 单页巡检：返回该页发现的阻塞点
async function auditPage(page, spec, stage) {
  const issues = [];
  const snapshot = { pageerrors: [], httpBad: [] };

  page.on('pageerror', (err) => snapshot.pageerrors.push(err.message));
  page.on('response', (r) => {
    if (r.url().includes('/api/') && r.status() >= 400) {
      snapshot.httpBad.push({ status: r.status(), url: r.url() });
    }
  });

  try {
    await page.goto(BASE + spec.path, { waitUntil: 'domcontentloaded', timeout: 20000 });
  } catch (e) {
    issues.push({ type: 'load-timeout', detail: 'goto 超时/失败: ' + e.message });
    return issues;
  }

  // 1) 标题应更新（路由 afterEach 同步设置）—— 没更新 = 组件未挂载 / chunk 加载失败
  try {
    await page.waitForFunction(
      (t) => document.title.includes(t) || document.title.includes('Novel Generator'),
      spec.title, { timeout: 15000 });
  } catch (e) {
    issues.push({ type: 'title-not-updated', detail: `标题未更新，当前 title=${await page.title().catch(() => '?')}` });
  }

  // 等页面数据请求基本完成
  await page.waitForTimeout(2500);

  // 2) JS 报错
  for (const m of snapshot.pageerrors) issues.push({ type: 'pageerror', detail: m.slice(0, 300) });

  // 3) 网络 4xx/5xx
  for (const h of snapshot.httpBad) {
    issues.push({ type: `http-${h.status}`, detail: h.url });
  }

  // 4) 内容：body 非空 + 无全屏 loading 残留
  const bodyLen = await page.evaluate(() => (document.body.innerText || '').length).catch(() => 0);
  if (bodyLen < 20) issues.push({ type: 'blank-page', detail: `body 文本仅 ${bodyLen} 字符` });
  const loadingLeft = await page.locator('.el-loading-mask, .v-loading').count().catch(() => 0);
  if (loadingLeft > 0) issues.push({ type: 'loading-stuck', detail: `残留 ${loadingLeft} 个加载遮罩` });

  // 截图存档（无论成败）
  const shot = path.join(OUT_DIR, spec.path.replace(/\//g, '_').slice(1) + '.png');
  await page.screenshot({ path: shot, fullPage: false }).catch(() => {});
  return issues;
}

(async () => {
  const browser = await chromium.launch();
  const ctx = await browser.newContext({ viewport: { width: 1440, height: 900 } });
  const page = await ctx.newPage();
  page.setDefaultTimeout(20000);

  const report = [];
  report.push(`# 全链路巡检报告 ${new Date().toLocaleString('zh-CN')}`, '');
  report.push(`- 前端: ${BASE}（代理 -> 后端 8080）`);
  report.push(`- 账号: ${USER.name}`);
  report.push('');

  // ================= 阶段 A：匿名态 =================
  console.log('\n[阶段 A] 匿名访问（不应被踢到登录）');
  await page.goto(BASE + '/', { waitUntil: 'domcontentloaded' });
  await page.waitForTimeout(1000);
  check('匿名首页可打开', !page.url().includes('/auth'), page.url());
  const anonToken = await page.evaluate(() => localStorage.getItem('token') || localStorage.getItem('client_token'));
  check('匿名无 token', !anonToken);

  // ================= 阶段 B：登录 =================
  console.log('\n[阶段 B] 登录');
  await page.goto(BASE + '/auth', { waitUntil: 'domcontentloaded' });
  await page.waitForTimeout(1000);
  let loginFailed = false;
  try {
    await page.getByPlaceholder('4-20 位字母/数字/下划线').first().fill(USER.name);
    await page.getByPlaceholder('6-20 位任意字符').first().fill(USER.pass);
    await page.getByRole('button', { name: '登录', exact: true }).click();
    await page.waitForURL((u) => !u.pathname.includes('/auth'), { timeout: 15000 });
    check('登录成功并跳转', true, page.url());
  } catch (e) {
    loginFailed = true;
    const errText = await page.locator('.el-alert, [class*="error"]').first().textContent().catch(() => '');
    const bp = { stage: '登录', page: '/auth', type: 'login-failed', detail: errText || e.message };
    blockPoints.push(bp);
    report.push(`## 阻塞点: 登录失败`, `\`\`\`\n${JSON.stringify(bp, null, 2)}\n\`\`\``, '');
    check('登录成功并跳转', false, errText || e.message);
    await page.screenshot({ path: path.join(OUT_DIR, 'login-failed.png') }).catch(() => {});
  }

  // ================= 阶段 C：登录后逐页巡检 =================
  console.log('\n[阶段 C] 登录后逐页巡检');
  for (const spec of PAGES) {
    const tag = `${spec.path} (${spec.title})`;
    console.log(`[巡检] ${tag}`);
    const issues = await auditPage(page, spec, '页面巡检');
    if (issues.length === 0) {
      check(`页面正常: ${tag}`, true);
    } else {
      check(`页面正常: ${tag}`, false, `阻塞点 ${issues.length} 个`);
      for (const i of issues) {
        const bp = { stage: '页面巡检', page: spec.path, ...i };
        blockPoints.push(bp);
        console.log(`   └ 阻塞点: [${i.type}] ${i.detail}`);
      }
    }
  }

  // ================= 阶段 D：真人式交互流 =================
  if (!loginFailed) {
    console.log('\n[阶段 D] 项目库：新建 → 出现 → 删除（清理）');
    // 交互阶段网络/JS 诊断监听
    const diag = { deleteStatus: [], listGets: [], pageerrors: [] };
    page.on('pageerror', (e) => diag.pageerrors.push(e.message));
    page.on('response', (r) => {
      const u = r.url();
      if (r.request().method() === 'DELETE' && u.includes('/api/')) diag.deleteStatus.push(r.status());
      if (r.request().method() === 'GET' && u.includes('/api/client/novel/my-projects')) diag.listGets.push({ status: r.status(), t: Date.now() });
    });
    await page.goto(BASE + '/my/projects', { waitUntil: 'domcontentloaded' });
    await page.waitForTimeout(2500);
    const stamp = Date.now().toString().slice(-8);
    const projTitle = `audit-e2e-${stamp}`;
    const projCode = `audit${stamp}`;

    // D1 打开新建弹窗
    let d1ok = false;
    try {
      await page.locator('button:has-text("新建")').first().click({ timeout: 8000 });
      await page.waitForSelector('input[placeholder="请输入项目名"]', { timeout: 8000 });
      d1ok = true;
    } catch (e) {
      const bp = { stage: '交互', page: '/my/projects', type: '新建弹窗打不开', detail: e.message };
      blockPoints.push(bp); report.push(`## 阻塞点: 新建弹窗打不开\n\`\`\`\n${JSON.stringify(bp, null, 2)}\n\`\`\`\n`);
      await page.screenshot({ path: path.join(OUT_DIR, 'd1-new-dialog-fail.png') }).catch(() => {});
    }
    check('D1 新建弹窗可打开', d1ok);

    // D2 填写并提交
    if (d1ok) {
      let d2ok = false;
      try {
        await page.fill('input[placeholder="请输入项目名"]', projTitle);
        await page.fill('input[placeholder*="短代码"]', projCode);
        await page.fill('input[placeholder="如：玄幻、都市、言情"]', '巡检');
        await page.locator('.el-dialog__footer button.el-button--primary').first().click({ timeout: 5000 });
        // 等列表中出现新项目（或成功 toast）
        await page.waitForSelector(`text=${projTitle}`, { timeout: 15000 });
        d2ok = true;
      } catch (e) {
        const bp = { stage: '交互', page: '/my/projects', type: '新建提交失败', detail: e.message };
        blockPoints.push(bp); report.push(`## 阻塞点: 新建提交失败\n\`\`\`\n${JSON.stringify(bp, null, 2)}\n\`\`\`\n`);
        await page.screenshot({ path: path.join(OUT_DIR, 'd2-submit-fail.png') }).catch(() => {});
      }
      check('D2 新建项目提交成功并出现在列表', d2ok, projTitle);

      // D3 删除清理：删除本次新建 + 历史残留（标题含 audit-e2e 的项目全清）
      // 注意确认框按钮文本为「删除」（MyProjects.vue confirmButtonText），不是「确定」
      if (d2ok) {
        let d3ok = false;
        try {
          let cleaned = 0;
          let refreshFailed = false;
          for (let guard = 0; guard < 10 && !refreshFailed; guard++) {
            const row = page.locator('tbody tr', { hasText: 'audit-e2e' }).first();
            if (await row.count() === 0) break;
            await row.locator('button:has-text("删除")').first().click({ timeout: 8000 });
            await page.locator('.el-message-box__btns button:has-text("删除")').first().click({ timeout: 5000 });
            // 等该行从 DOM 消失（列表 reload 完成）；超时 = 删除未生效
            // 注意：必须用本行唯一标识（本次创建的 projTitle）定位，不能用 'audit-e2e'
            // 列表里可能还有其他历史残留 audit-e2e 行，匹配到它们就永远 detached 不了
            try {
              await page.waitForSelector(`tbody tr:has-text("${projTitle}")`, { state: 'detached', timeout: 10000 });
            } catch {
              refreshFailed = true;
              const st = await page.evaluate(() => ({
                errToast: [...document.querySelectorAll('.el-message--error')].map((e) => e.textContent?.trim()).slice(0, 3),
                okToast: [...document.querySelectorAll('.el-message--success')].map((e) => e.textContent?.trim()).slice(0, 3),
                rows: document.querySelectorAll('tbody tr').length,
                rowTexts: [...document.querySelectorAll('tbody tr')].map((r) => r.textContent?.trim().slice(0, 40)).slice(0, 10),
              })).catch(() => ({}));
              const bp = { stage: '交互', page: '/my/projects', type: '删除后列表未刷新', detail: '10s 内 audit-e2e 行未消失; DELETE=' + JSON.stringify(diag.deleteStatus) + '; GET列表请求=' + JSON.stringify(diag.listGets) + '; 页面=' + JSON.stringify(st) };
              blockPoints.push(bp);
              console.log('   └ 诊断: DELETE=', JSON.stringify(diag.deleteStatus), 'listGets=', JSON.stringify(diag.listGets), 'pageerrors=', JSON.stringify(diag.pageerrors.slice(0, 2)), 'state=', JSON.stringify(st));
              break;
            }
            cleaned++;
          }
          d3ok = cleaned > 0;
          check('D3 删除清理成功', d3ok, `清理 ${cleaned} 个 audit-e2e 项目`);
          if (!d3ok) {
            const bp = { stage: '交互', page: '/my/projects', type: '删除清理无目标', detail: '列表中没有找到 audit-e2e 项目' };
            blockPoints.push(bp);
          }
        } catch (e) {
          const bp = { stage: '交互', page: '/my/projects', type: '删除清理失败', detail: e.message };
          blockPoints.push(bp); report.push(`## 阻塞点: 删除清理失败\n\`\`\`\n${JSON.stringify(bp, null, 2)}\n\`\`\`\n`);
          check('D3 删除清理成功', false, e.message);
        }
      }
    }

    console.log('[阶段 E] AI 对话：发送消息 → 等回复');
    await page.goto(BASE + '/ai-chat-lab', { waitUntil: 'domcontentloaded' });
    await page.waitForTimeout(2000);
    let e1ok = false;
    try {
      const box = page.locator('textarea[placeholder*="输入消息"]').first();
      await box.fill('你好，请用一句话自我介绍');
      await box.press('Enter');
      const reply = await page.waitForSelector('.message-content, .msg-content, .assistant-msg', { timeout: 60000 }).catch(() => null);
      const txt = reply ? (await reply.textContent().catch(() => '')).trim() : '';
      e1ok = !!reply && txt.length > 0;
      check('AI 对话收到回复', e1ok, txt.slice(0, 60));
      if (!e1ok) {
        const bp = { stage: '交互', page: '/ai-chat-lab', type: 'AI 无回复', detail: '60s 内未等到回复元素' };
        blockPoints.push(bp); report.push(`## 阻塞点: AI 无回复\n\`\`\`\n${JSON.stringify(bp, null, 2)}\n\`\`\`\n`);
      }
    } catch (e) {
      check('AI 对话收到回复', false, e.message);
      const bp = { stage: '交互', page: '/ai-chat-lab', type: 'AI 对话异常', detail: e.message };
      blockPoints.push(bp);
    }
  }

  // ================= 汇总报告 =================
  await browser.close();

  stats.pages = PAGES.length;
  stats.passed = passed;
  stats.failed = failed;
  report.push('', '---', '', `## 汇总`, `- 检查项通过: ${passed}`, `- 检查项失败: ${failed}`, `- 页面数: ${PAGES.length}`, `- 阻塞点总数: ${blockPoints.length}`, '');
  if (blockPoints.length > 0) {
    report.push('', '## 阻塞点清单', '');
    blockPoints.forEach((b, i) => {
      report.push(`### ${i + 1}. [${b.type}] ${b.page} (${b.stage})`);
      report.push(`\`\`\`\n${b.detail}\n\`\`\``);
    });
  } else {
    report.push('🎉 未发现阻塞点');
  }
  const outFile = path.join(OUT_DIR, 'report.md');
  fs.writeFileSync(outFile, report.join('\n'), 'utf8');
  console.log(`\n=== 巡检完成: ${passed} passed, ${failed} failed, ${blockPoints.length} 个阻塞点 ===`);
  console.log(`报告: ${outFile}`);
  process.exit(failed > 0 || blockPoints.length > 0 ? 1 : 0);
})().catch((e) => {
  console.error('巡检异常:', e.message);
  process.exit(1);
});
