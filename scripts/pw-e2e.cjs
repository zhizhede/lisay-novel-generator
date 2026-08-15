// Playwright 真实浏览器 E2E 测试：一键 AI 生成全链路
// 修复点：
// 1. 新用户没项目时，浏览器内 fetch 后端创建项目
// 2. 加载后调 waitForLoadState('networkidle') 避免网络请求竞态
// 3. 简化元素定位（避免按钮文字含前后空格）

const { chromium } = require('playwright')
const fs = require('fs')

const FRONTEND = 'http://127.0.0.1:5173'
const SHOTS = 'e:/Program/JavaGuide/Codes/novel-generator/novel-generator/pw-shots'
if (!fs.existsSync(SHOTS)) fs.mkdirSync(SHOTS, { recursive: true })

const consoleErrors = []
const httpErrors = []

async function main() {
  const browser = await chromium.launch({ headless: true })
  const ctx = await browser.newContext({ viewport: { width: 1440, height: 900 } })
  const page = await ctx.newPage()

  page.on('console', (msg) => {
    if (msg.type() === 'error') consoleErrors.push(msg.text())
  })
  page.on('pageerror', (err) => consoleErrors.push('pageerror: ' + err.message))
  page.on('response', (resp) => {
    const url = resp.url()
    if (url.includes('/api/') && resp.status() >= 400) {
      httpErrors.push(`${resp.status()} ${resp.request().method()} ${url.replace('http://127.0.0.1:8080', '')}`)
    }
  })

  // toast 收集
  await page.addInitScript(() => {
    window.__toasts = []
    const obs = new MutationObserver(() => {
      document.querySelectorAll('.el-message').forEach((el) => {
        const t = el.textContent?.trim()
        if (t && !window.__toasts.includes(t)) window.__toasts.push(t)
      })
    })
    const start = () => obs.observe(document.body, { childList: true, subtree: true })
    if (document.body) start()
    else document.addEventListener('DOMContentLoaded', start)
  })

  const visibleInputs = () => page.locator('input:visible')
  const visibleButtons = () => page.locator('button:visible')
  const visibleSelects = () => page.locator('.el-select:visible')

  // ========== 1. 注册 + 登录 ==========
  console.log('\n[1] 注册')
  await page.goto(FRONTEND + '/auth', { waitUntil: 'networkidle' })
  await page.waitForTimeout(1500)
  await page.screenshot({ path: `${SHOTS}/01-auth.png` })

  const ts = Date.now().toString().slice(-10)
  const username = `pw${ts}`
  const password = 'Test1234'

  // 注册
  await page.locator('.el-tabs__item:visible').filter({ hasText: '注册' }).first().click()
  await page.waitForTimeout(800)
  let ins = await visibleInputs().all()
  console.log('    注册 visible inputs:', ins.length)
  if (ins.length >= 3) {
    await ins[0].fill(username)
    await ins[1].fill(password)
    await ins[2].fill(password)
  }
  await page.screenshot({ path: `${SHOTS}/02-reg-filled.png` })
  await page.locator('button:visible').filter({ hasText: '注册' }).first().click()
  await page.waitForTimeout(4000)

  // 登录
  console.log('\n[2] 登录')
  await page.locator('.el-tabs__item:visible').filter({ hasText: '登录' }).first().click()
  await page.waitForTimeout(800)
  ins = await visibleInputs().all()
  if (ins.length >= 2) {
    await ins[0].fill(username)
    await ins[1].fill(password)
  }
  await page.screenshot({ path: `${SHOTS}/03-login-filled.png` })
  await page.locator('button:visible').filter({ hasText: '登录' }).first().click()
  await page.waitForTimeout(4000)
  await page.screenshot({ path: `${SHOTS}/04-after-login.png` })
  console.log('    current URL:', page.url())

  // ========== 3. 在浏览器内 fetch 创建项目 ==========
  console.log('\n[3] 创建项目（浏览器内 fetch）')
  const projectResp = await page.evaluate(async ([code, title, password]) => {
    const token = localStorage.getItem('access-token') || localStorage.getItem('token') || ''
    const r = await fetch('/api/client/novel/my-projects', {
      method: 'POST',
      headers: { 'Authorization': 'Bearer ' + token, 'Content-Type': 'application/json' },
      body: JSON.stringify({ code, title, genre: '玄幻', description: 'pw-e2e 自动创建' }),
    })
    return { status: r.status, body: await r.text() }
  }, [`pw-${ts}`, `E2E项目-${ts}`, password])
  console.log('    project create:', projectResp.status, projectResp.body.slice(0, 200))

  // ========== 4. 进入 /generate ==========
  console.log('\n[4] /generate')
  await page.goto(FRONTEND + '/generate', { waitUntil: 'networkidle' })
  await page.waitForTimeout(2500)
  await page.screenshot({ path: `${SHOTS}/05-generate.png` })

  // ========== 5. 选项目 ==========
  console.log('\n[5] 选项目')
  const sels = await visibleSelects().all()
  console.log('    visible selects:', sels.length)
  if (sels.length > 0) {
    await sels[0].click()
    await page.waitForTimeout(800)
    const opts = await page.locator('.el-select-dropdown__item:visible').all()
    console.log('    project options:', opts.length)
    for (let i = 0; i < opts.length; i++) {
      const t = (await opts[i].textContent())?.trim()
      console.log(`      [${i}] ${t}`)
      if (t && !t.includes('请选择') && !t.includes('选择') && t.includes('E2E')) {
        await opts[i].click()
        console.log(`    selected: ${t}`)
        break
      }
    }
    await page.waitForTimeout(500)
  }

  // ========== 6. 选 kind ==========
  console.log('\n[6] 选 kind')
  const radios = await page.locator('.el-radio-button:visible').all()
  console.log('    radio-button count:', radios.length)
  for (let i = 0; i < radios.length; i++) {
    const t = (await radios[i].textContent())?.trim()
    console.log(`    radio[${i}]: ${t}`)
  }
  const chapterRadio = page.locator('.el-radio-button:visible').filter({ hasText: '章节' }).first()
  if (await chapterRadio.count() > 0) {
    await chapterRadio.click()
    console.log('    selected kind=chapter')
  }
  await page.waitForTimeout(500)
  await page.screenshot({ path: `${SHOTS}/06-after-kind.png` })

  // ========== 7. 下一步 → Step 2 ==========
  console.log('\n[7] 下一步')
  const nextBtn = page.locator('button:visible').filter({ hasText: '下一步' }).first()
  console.log('    next btn count:', await nextBtn.count(), 'disabled:', await nextBtn.first().isDisabled())
  if (await nextBtn.count() > 0) {
    await nextBtn.click({ force: true })
    await page.waitForTimeout(1500)
  }
  await page.screenshot({ path: `${SHOTS}/07-step2.png` })

  // ========== 8. 输入主题（大纲/细纲留空，自动建） ==========
  console.log('\n[8] Step 2: 输入主题')
  const ta = page.locator('textarea:visible').first()
  if (await ta.count() > 0) {
    await ta.fill('主角在玄幻世界觉醒，发现上古血脉')
  }
  await page.screenshot({ path: `${SHOTS}/08-step2-filled.png` })

  // 第二个 select 是大纲（chapter 必有）
  const sels2 = await visibleSelects().all()
  console.log('    visible selects on step 2:', sels2.length)
  for (let i = 0; i < sels2.length; i++) {
    const t = (await sels2[i].textContent())?.trim()
    console.log(`      [${i}] ${t}`)
  }

  if (sels2.length > 1) {
    await sels2[1].click()
    await page.waitForTimeout(800)
    await page.screenshot({ path: `${SHOTS}/09-outline-dropdown.png` })
    const oo = await page.locator('.el-select-dropdown__item:visible').all()
    console.log(`    outline options: ${oo.length}`)
    for (let i = 0; i < oo.length; i++) {
      const t = (await oo[i].textContent())?.trim()
      console.log(`      [${i}] ${t}`)
    }
    await page.keyboard.press('Escape')
    await page.waitForTimeout(300)
  }

  // ========== 9. 开始生成 ==========
  console.log('\n[9] 开始生成（向导）')
  const startBtn = page.locator('button:visible').filter({ hasText: /开始生成|下一步/ }).first()
  console.log('    wizard start btn count:', await startBtn.count(), 'disabled:', await startBtn.first().isDisabled())
  if (await startBtn.count() > 0) {
    await startBtn.click({ force: true })
    console.log('    clicked wizard start, wait 8s for dialog open')
    await page.waitForTimeout(8000)
  }
  await page.screenshot({ path: `${SHOTS}/10-after-start.png` })

  // ========== 9.5. 弹窗内填章节标题并开始生成 ==========
  console.log('\n[9.5] 弹窗内填章节标题 + 开始生成')
  const dialogTextareas = page.locator('.el-dialog textarea:visible').all()
  const dt = await dialogTextareas
  console.log('    dialog textareas:', dt.length)
  for (let i = 0; i < dt.length; i++) {
    const ph = (await dt[i].getAttribute('placeholder')) || ''
    console.log(`      [${i}] placeholder="${ph}"`)
  }
  if (dt.length > 0) {
    await dt[0].fill('第 1 章：主角觉醒，在废墟中发现上古血脉的秘密')
  }
  await page.waitForTimeout(500)
  await page.screenshot({ path: `${SHOTS}/11-dialog-filled.png` })

  const dialogBtn = page.locator('button:visible').filter({ hasText: '开始生成' }).last()
  console.log('    dialog btn count:', await dialogBtn.count(), 'disabled:', await dialogBtn.first().isDisabled())
  if (await dialogBtn.count() > 0) {
    await dialogBtn.click({ force: true })
    console.log('    clicked dialog start, wait 20s for SSE')
    await page.waitForTimeout(20000)
  }
  await page.screenshot({ path: `${SHOTS}/12-after-dialog-start.png` })

  // ========== 10. 收集 toasts ==========
  console.log('\n========== 测试总结 ==========')
  const toasts = await page.evaluate(() => window.__toasts || [])
  console.log('toasts:')
  toasts.forEach((t, i) => console.log(`  [${i}] ${t}`))
  console.log('\nconsole errors:', consoleErrors.length)
  consoleErrors.slice(0, 10).forEach((e, i) => console.log(`  [${i}] ${e.slice(0, 200)}`))
  console.log('\nhttp >=400:', httpErrors.length)
  httpErrors.forEach((e, i) => console.log(`  [${i}] ${e}`))

  await browser.close()
}

main().catch((e) => {
  console.error('FATAL', e.message || e)
  process.exit(1)
})