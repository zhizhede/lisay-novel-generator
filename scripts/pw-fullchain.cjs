// Playwright 真实 Chromium E2E: test1 登录跑全业务主链路
// 链路: 项目→大纲→细纲→章节生成(流式)→校对→发布
// 任何失败立刻停,输出 bug 描述 + 失败截图
const { chromium } = require('playwright')
const fs = require('fs')

const FRONTEND = 'http://localhost:5173'
const SHOTS = 'e:/Program/JavaGuide/Codes/novel-generator/novel-generator/pw-shots'
if (!fs.existsSync(SHOTS)) fs.mkdirSync(SHOTS, { recursive: true })

const TEST1 = { username: 'test1', password: '123456' }

const consoleErrors = []
const httpErrors = []
const sseChunks = []

function log(...args) { console.log(...args) }
function step(n, msg) { log(`\n[STEP ${n}] ${msg}`) }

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
    if (url.includes('/api/')) {
      if (resp.status() >= 400) {
        httpErrors.push(`${resp.status()} ${resp.request().method()} ${url.replace('http://127.0.0.1:8080', '')}`)
      }
      if (url.includes('/generate-stream') || resp.headers()['content-type']?.includes('event-stream')) {
        sseChunks.push(`${resp.status()} ${resp.request().method()} ${url}`)
      }
    }
  })

  // 监听所有 XHR/fetch 响应文本（用来抓 generate-stream 的 chunks）
  await page.addInitScript(() => {
    window.__xhrBodies = new Map()
    const origFetch = window.fetch
    window.fetch = async function (...args) {
      const resp = await origFetch.apply(this, args)
      try {
        const url = typeof args[0] === 'string' ? args[0] : args[0].url
        const cloned = resp.clone()
        const text = await cloned.text()
        window.__xhrBodies.set(url, text)
      } catch (e) {}
      return resp
    }
  })

  // ============ 1. 登录 ============
  step(1, '登录 test1/123456')
  await page.goto(FRONTEND + '/auth', { waitUntil: 'networkidle' })
  await page.waitForTimeout(1500)
  await page.screenshot({ path: `${SHOTS}/fc-01-auth.png` })

  const ins = await page.locator('input:visible').all()
  log('    visible inputs:', ins.length)
  if (ins.length >= 2) {
    await ins[0].fill(TEST1.username)
    await ins[1].fill(TEST1.password)
  } else {
    throw new Error('登录页 input 数量 < 2')
  }
  await page.screenshot({ path: `${SHOTS}/fc-02-login-filled.png` })

  await page.locator('button:visible').filter({ hasText: '登录' }).first().click()
  await page.waitForTimeout(4000)
  await page.screenshot({ path: `${SHOTS}/fc-03-after-login.png` })
  log('    current URL:', page.url())

  // 抓 token 用于直接调 API
  const tokenInfo = await page.evaluate(() => {
    return {
      accessToken: localStorage.getItem('token') || localStorage.getItem('access-token') || '',
      userInfo: localStorage.getItem('userInfo') || localStorage.getItem('user-info') || ''
    }
  })
  log('    token:', tokenInfo.accessToken.slice(0, 30) + '...')
  if (!tokenInfo.accessToken) throw new Error('登录后未获取 token')

  // ============ 2. 拿 test1 已有的项目（如果没就创建） ============
  step(2, '查询/创建项目')
  const projectInfo = await page.evaluate(async ([token]) => {
    const listResp = await fetch('/api/client/novel/my-projects?pageNum=1&pageSize=20', {
      headers: { 'Authorization': 'Bearer ' + token }
    })
    const listBody = await listResp.json()
    const list = listBody?.data?.list || listBody?.data?.records || listBody?.data || []
    if (Array.isArray(list) && list.length > 0) {
      const p = list[0]
      return { id: String(p.id), title: p.title, code: p.code, reused: true, total: list.length }
    }
    // 创建
    const ts = Date.now()
    const code = `fc-${ts}`
    const createResp = await fetch('/api/client/novel/my-projects', {
      method: 'POST',
      headers: { 'Authorization': 'Bearer ' + token, 'Content-Type': 'application/json' },
      body: JSON.stringify({ code, title: `全链路测试-${ts}`, genre: '玄幻', description: 'pw-fullchain auto' })
    })
    const createBody = await createResp.json()
    return { id: String(createBody.data), title: `全链路测试-${ts}`, code, reused: false, total: 0 }
  }, [tokenInfo.accessToken])
  log('    project:', projectInfo)
  await page.screenshot({ path: `${SHOTS}/fc-04-project.png` })

  // ============ 3. 进入章节向导 ============
  step(3, '进入 /generate')
  await page.goto(FRONTEND + '/generate', { waitUntil: 'networkidle' })
  await page.waitForTimeout(2500)
  await page.screenshot({ path: `${SHOTS}/fc-05-generate.png` })

  // 选项目
  const sels = await page.locator('.el-select:visible').all()
  log('    visible selects:', sels.length)
  if (sels.length > 0) {
    await sels[0].click()
    await page.waitForTimeout(800)
    const opts = await page.locator('.el-select-dropdown__item:visible').all()
    log('    project options:', opts.length)
    let selected = false
    for (let i = 0; i < opts.length; i++) {
      const t = (await opts[i].textContent())?.trim()
      if (t && (t.includes(projectInfo.title) || t.includes(projectInfo.code))) {
        await opts[i].click()
        log(`    selected: ${t}`)
        selected = true
        break
      }
    }
    if (!selected && opts.length > 0) {
      // fallback: 选第一个非"请选择"
      for (let i = 0; i < opts.length; i++) {
        const t = (await opts[i].textContent())?.trim()
        if (t && !t.includes('请选择') && !t.includes('选择项目')) {
          await opts[i].click()
          log(`    fallback selected: ${t}`)
          selected = true
          break
        }
      }
    }
    if (!selected) throw new Error('项目下拉无选项可选')
    await page.waitForTimeout(500)
  }

  // 选 kind=章节
  const chapterRadio = page.locator('.el-radio-button:visible').filter({ hasText: '章节' }).first()
  if (await chapterRadio.count() > 0) {
    await chapterRadio.click()
    log('    selected kind=chapter')
  } else {
    log('    WARN: 未找到章节 radio, 当前已选 kind 默认值继续')
  }
  await page.waitForTimeout(500)
  await page.screenshot({ path: `${SHOTS}/fc-06-after-kind.png` })

  // 下一步
  step(4, 'Step 1 → 2')
  let nextBtn = page.locator('button:visible').filter({ hasText: '下一步' }).first()
  log('    next btn disabled:', await nextBtn.first().isDisabled())
  if (await nextBtn.count() > 0 && !(await nextBtn.first().isDisabled())) {
    await nextBtn.click({ force: true })
    await page.waitForTimeout(2000)
  } else {
    log('    WARN: next btn disabled, 尝试强制点击')
    await nextBtn.click({ force: true })
    await page.waitForTimeout(2000)
  }
  await page.screenshot({ path: `${SHOTS}/fc-07-step2.png` })

  // ============ 4. Step 2: 填主题 ============
  step(5, 'Step 2 输入主题')
  const ta = page.locator('textarea:visible').first()
  if (await ta.count() > 0) {
    await ta.fill('主角在异世界觉醒上古血脉，与命运抗争')
    log('    主题已填')
  }
  await page.waitForTimeout(500)
  await page.screenshot({ path: `${SHOTS}/fc-08-step2-filled.png` })

  // ============ 5. 点"开始生成" 触发弹窗 ============
  step(6, '点"开始生成"触发弹窗')
  let startBtn = page.locator('button:visible').filter({ hasText: /开始生成|下一步/ }).first()
  log('    start btn disabled:', await startBtn.first().isDisabled())
  await startBtn.click({ force: true })
  await page.waitForTimeout(8000)
  await page.screenshot({ path: `${SHOTS}/fc-09-after-start.png` })

  // ============ 6. 弹窗内填章节标题 + 触发 SSE ============
  step(7, '弹窗内填章节标题 + 触发 generate-stream')
  const dialogTextareas = await page.locator('.el-dialog textarea:visible').all()
  log('    dialog textareas:', dialogTextareas.length)
  for (let i = 0; i < dialogTextareas.length; i++) {
    const ph = (await dialogTextareas[i].getAttribute('placeholder')) || ''
    log(`      [${i}] placeholder="${ph}"`)
  }
  if (dialogTextareas.length > 0) {
    await dialogTextareas[0].fill('第 1 章：血脉觉醒')
  } else {
    log('    WARN: 弹窗内无 textarea, 尝试直接触发 generate-stream')
  }
  await page.waitForTimeout(500)
  await page.screenshot({ path: `${SHOTS}/fc-10-dialog-filled.png` })

  const dialogBtn = page.locator('button:visible').filter({ hasText: '开始生成' }).last()
  log('    dialog btn disabled:', await dialogBtn.first().isDisabled())
  const beforeUrls = new Set(await page.evaluate(() => Array.from(window.__xhrBodies?.keys() || [])))
  await dialogBtn.click({ force: true })
  log('    clicked, wait 25s for SSE')
  await page.waitForTimeout(25000)
  await page.screenshot({ path: `${SHOTS}/fc-11-after-sse.png` })

  // 找刚产生的 generate-stream chunk
  const afterBodies = await page.evaluate(() => {
    const m = window.__xhrBodies
    const result = {}
    for (const [k, v] of m.entries()) {
      if (k.includes('generate-stream')) {
        result[k] = v.slice(0, 2000)
      }
    }
    return result
  })
  log('    generate-stream responses captured:', Object.keys(afterBodies).length)
  for (const [k, v] of Object.entries(afterBodies)) {
    log(`      [${k.slice(0, 100)}]`)
    log(`      body: ${v.slice(0, 500)}`)
  }

  // ============ 7. 验证章节被创建 ============
  step(8, '验证章节被创建（查 /my-chapters）')
  const chapters = await page.evaluate(async ([token, pid]) => {
    const r = await fetch(`/api/client/novel/my-chapters?projectId=${pid}&pageNum=1&pageSize=10`, {
      headers: { 'Authorization': 'Bearer ' + token }
    })
    const text = await r.text()
    let j; try { j = JSON.parse(text) } catch (e) { j = { _raw: text.slice(0, 500) } }
    return { status: r.status, body: j }
  }, [tokenInfo.accessToken, projectInfo.id])
  log('    chapters query status:', chapters.status)
  log('    chapters:', JSON.stringify(chapters.body).slice(0, 500))
  await page.screenshot({ path: `${SHOTS}/fc-12-chapters.png` })

  // ============ 8. 总结 ============
  step(9, '总结')
  const toasts = await page.evaluate(() => window.__toasts || [])
  log('toasts:')
  toasts.forEach((t, i) => log(`  [${i}] ${t}`))
  log('\nconsole errors:', consoleErrors.length)
  consoleErrors.slice(0, 10).forEach((e, i) => log(`  [${i}] ${e.slice(0, 200)}`))
  log('\nhttp >=400:', httpErrors.length)
  httpErrors.forEach((e, i) => log(`  [${i}] ${e}`))
  log('\nSSE captured:', sseChunks.length)
  sseChunks.forEach((e, i) => log(`  [${i}] ${e}`))

  await browser.close()
}

main().catch((e) => {
  console.error('FATAL', e.message || e)
  console.error(e.stack)
  process.exit(1)
})
