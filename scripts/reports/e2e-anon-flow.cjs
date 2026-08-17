// 匿名开放 E2E（Playwright Chromium）
// 场景：1) 匿名首页不跳登录 2) 匿名 5 库显示 LoginGuide 3) 匿名聊天可用且无历史栏 4) 登录后 5 库正常
const { chromium } = require('playwright');

const BASE = 'http://localhost:5173';
let passed = 0;
let failed = 0;

function check(name, ok, extra) {
  if (ok) {
    passed++;
    console.log(`  PASS  ${name}${extra ? '  ' + extra : ''}`);
  } else {
    failed++;
    console.log(`  FAIL  ${name}${extra ? '  ' + extra : ''}`);
  }
}

(async () => {
  const browser = await chromium.launch();
  const ctx = await browser.newContext();
  const page = await ctx.newPage();
  page.setDefaultTimeout(15000);

  console.log('[1] 匿名访问首页（应不跳 /auth）');
  await page.goto(BASE + '/', { waitUntil: 'networkidle' });
  check('首页 URL 保持在 /', !page.url().includes('/auth'), page.url());
  check('匿名无 token', !(await page.evaluate(() => localStorage.getItem('token'))));

  console.log('[2] 匿名访问 5 库页（应显示 LoginGuide）');
  await page.goto(BASE + '/my/projects', { waitUntil: 'networkidle' });
  const guideVisible = await page.locator('.login-guide').isVisible().catch(() => false);
  check('LoginGuide 可见', guideVisible);
  const guideTitle = await page.locator('.guide-title').textContent().catch(() => '');
  check('引导文案正确', guideTitle.includes('登录后使用此功能'), guideTitle);

  console.log('[3] 匿名访问 AI 对话（应可用 + 无历史栏）');
  await page.goto(BASE + '/ai-chat-lab', { waitUntil: 'networkidle' });
  const inputVisible = await page.locator('textarea[placeholder*="输入消息"]').isVisible().catch(() => false);
  check('聊天输入框可见', inputVisible);
  const historyPanel = await page.locator('.history-panel').count();
  check('历史会话栏隐藏', historyPanel === 0, `history-panel=${historyPanel}`);
  const anonTag = await page.locator('text=访客模式').count();
  check('访客模式标签显示', anonTag > 0);

  console.log('[4] 匿名发送消息（应得到 mock 回复）');
  const box = page.locator('textarea[placeholder*="输入消息"]');
  await box.fill('你好，请用一句话自我介绍');
  await box.press('Enter');
  const reply = await page
    .waitForSelector('.message-content, .msg-content, .assistant-msg', { timeout: 60000 })
    .catch(() => null);
  const replyText = reply ? await reply.textContent() : 'timeout';
  check('收到 AI 回复', !!reply && replyText.length > 0, replyText.slice(0, 60));

  console.log('[5] 登录后访问 5 库（应加载列表、LoginGuide 消失）');
  await page.goto(BASE + '/auth', { waitUntil: 'networkidle' });
  // 监听登录请求响应用于诊断
  let loginStatus = '';
  page.on('response', (r) => {
    if (r.url().includes('/login')) {
      r.text().then((t) => { loginStatus = t.slice(0, 120); }).catch(() => {});
    }
  });
  await page.getByPlaceholder('4-20 位字母/数字/下划线').first().fill('user');
  await page.getByPlaceholder('6-20 位任意字符').first().fill('123456');
  await page.getByRole('button', { name: '登录', exact: true }).click();
  await page.waitForTimeout(3000);
  check('登录成功跳转', !page.url().includes('/auth'), `${page.url()} | resp=${loginStatus}`);

  await page.goto(BASE + '/my/projects', { waitUntil: 'networkidle' });
  await page.waitForTimeout(1500);
  const guideGone = (await page.locator('.login-guide').count()) === 0;
  check('登录后 LoginGuide 消失', guideGone);
  const pageText = await page.locator('body').textContent();
  check('页面加载业务内容', pageText.includes('项目') || pageText.includes('新建'), '');

  console.log(`\n结果: ${passed} passed, ${failed} failed`);
  await browser.close();
  process.exit(failed > 0 ? 1 : 0);
})().catch((e) => {
  console.error('E2E 异常:', e.message);
  process.exit(1);
});
