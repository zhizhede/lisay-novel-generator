/* E2E 证据链：Model 页「新建弹窗」Provider/类型下拉框完整选择流程
 * 模拟用户全部操作 + 记录每个请求/响应 + 关键步骤截图
 */
const { chromium } = require('playwright');
const path = require('path');

const BASE = 'http://localhost:5174';
const OUT_DIR = __dirname;
const log = [];
const REQ = (s) => { log.push(s); console.log(s); };

async function main() {
  const browser = await chromium.launch();
  const page = await browser.newPage({ viewport: { width: 1440, height: 900 } });

  page.on('request', (r) => {
    const u = r.url();
    if (u.includes('/api/admin/ai/')) {
      REQ(`REQ ${r.method()} ${u.replace(BASE, '')}${r.postData() ? ' body=' + r.postData() : ''}`);
    }
  });
  page.on('response', async (r) => {
    const u = r.url();
    if (u.includes('/api/admin/ai/')) {
      let body = '';
      try { body = (await r.text()).slice(0, 500); } catch {}
      REQ(`RES ${r.status()} ${u.replace(BASE, '')} ${body}`);
    }
  });
  page.on('console', (m) => { if (m.type() === 'error') REQ(`CONSOLE-ERROR ${m.text()}`); });
  page.on('pageerror', (e) => REQ(`PAGE-ERROR ${e.message}`));

  // ── 1. 登录 ──
  await page.goto(BASE + '/auth', { waitUntil: 'domcontentloaded' });
  await page.getByPlaceholder('管理员账号').fill('admin');
  await page.getByPlaceholder('密码').fill('123456');
  await page.locator('.login-btn').click();
  await page.waitForTimeout(2000);
  REQ('✓ 登录成功，当前 URL: ' + page.url());

  // ── 2. 进入 Model 页 ──
  await page.goto(BASE + '/admin/ai/model', { waitUntil: 'domcontentloaded' });
  await page.waitForSelector('.el-table__row', { timeout: 10000 });
  await page.waitForTimeout(800);
  const rowCount = await page.locator('.el-table__row').count();
  REQ(`✓ Model 列表已加载，表格行数=${rowCount}`);
  await page.screenshot({ path: path.join(OUT_DIR, 'pw-e2e-1-model-list.png') });

  // ── 3. 打开新建弹窗 ──
  await page.getByRole('button', { name: /新建全局 Model/ }).click();
  await page.waitForSelector('.el-dialog', { timeout: 8000 });
  await page.waitForTimeout(500);
  REQ('✓ 新建弹窗已打开');

  // ── 4. Provider 下拉框 ──
  const providerSelect = page.locator('.el-dialog .el-select').first();
  await providerSelect.click();
  await page.waitForTimeout(600);
  const provOpts = page.locator('.el-select-dropdown__item:visible');
  const provCount = await provOpts.count();
  const provLabels = [];
  for (let i = 0; i < provCount; i++) provLabels.push((await provOpts.nth(i).textContent()).trim());
  REQ(`✓ Provider 下拉框展开，选项数=${provCount} 选项=${JSON.stringify(provLabels)}`);
  await page.screenshot({ path: path.join(OUT_DIR, 'pw-e2e-2-provider-dropdown.png') });

  if (provCount > 0) {
    const target = provLabels.includes('minimax') ? 'minimax' : provLabels[0];
    await provOpts.filter({ hasText: target }).first().click();
    await page.waitForTimeout(400);
    const selText = await providerSelect.locator('.el-select__selected-item, .el-select__selection span').first().textContent().catch(() => '');
    REQ(`✓ 点击选项「${target}」→ Provider 已选中，显示值=${selText.trim()}`);
  }

  // ── 5. 类型下拉框 ──
  const typeSelect = page.locator('.el-dialog .el-select').nth(1);
  await typeSelect.click();
  await page.waitForTimeout(600);
  const typeOpts = page.locator('.el-select-dropdown__item:visible');
  const typeCount = await typeOpts.count();
  const typeLabels = [];
  for (let i = 0; i < typeCount; i++) typeLabels.push((await typeOpts.nth(i).textContent()).trim());
  REQ(`✓ 类型下拉框展开，选项数=${typeCount} 选项=${JSON.stringify(typeLabels)}`);
  await page.screenshot({ path: path.join(OUT_DIR, 'pw-e2e-3-type-dropdown.png') });

  if (typeLabels.includes('CHAT')) {
    await typeOpts.filter({ hasText: 'CHAT' }).first().click();
    await page.waitForTimeout(400);
    const selText = await typeSelect.locator('.el-select__selected-item, .el-select__selection span').first().textContent().catch(() => '');
    REQ(`✓ 点击「CHAT」→ 类型已选中，显示值=${selText.trim()}`);
  }

  // ── 6. 填 Code/名称 → 保存 ──
  const code = 'diag-e2e-model-' + Date.now().toString().slice(-6);
  await page.locator('.el-dialog input').first().fill(code);
  await page.locator('.el-dialog input').nth(1).fill('E2E 诊断模型');
  await page.screenshot({ path: path.join(OUT_DIR, 'pw-e2e-4-form-filled.png') });
  await page.getByRole('button', { name: '保存' }).click();
  await page.waitForTimeout(1500);
  const afterCreate = await page.locator('.el-table__row', { hasText: code }).count();
  REQ(`✓ 保存请求已发，列表出现新行=${afterCreate > 0}`);

  // ── 7. 清理测试数据 ──
  const resp = await page.evaluate(async (modelCode) => {
    const token = localStorage.getItem('token');
    const r = await fetch('/admin-api/admin/ai/model/' + modelCode, {
      method: 'DELETE',
      headers: { Authorization: 'Bearer ' + token },
    });
    return r.text();
  }, code);
  REQ(`✓ 已删除测试数据 DELETE ${code} → ${resp.slice(0, 200)}`);

  await page.screenshot({ path: path.join(OUT_DIR, 'pw-e2e-5-after-delete.png') });
  await browser.close();
  console.log('\n========== E2E 证据链结束 ==========');
}

main().catch((e) => { console.error('FAILED:', e.message); process.exit(1); });
