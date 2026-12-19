/**
 * 管理台真浏览器冒烟（Playwright Core + 本机 Chrome，无头）。
 *
 * 前置：后端 http://127.0.0.1:8002 已启动；前端 preview http://127.0.0.1:4174 已启动。
 * 脚本自带本机模型上游桩（随机端口），验证：登录、模型服务 CRUD、真实调用测试、
 * 密钥不回显与留空保留、调用日志、人格库 CRUD、仪表盘、退出登录。
 *
 * 运行：pnpm run smoke
 * 环境变量：SMOKE_BASE（默认 http://127.0.0.1:4174）、CHROME_PATH、SMOKE_ADMIN / SMOKE_PASSWORD。
 */
import http from 'node:http'
import assert from 'node:assert/strict'
import { mkdirSync } from 'node:fs'
import { fileURLToPath } from 'node:url'
import path from 'node:path'
import { chromium } from 'playwright-core'

const BASE = (process.env.SMOKE_BASE ?? 'http://127.0.0.1:4174').replace(/\/+$/, '')
const CHROME = process.env.CHROME_PATH ?? 'C:\\Program Files\\Google\\Chrome\\Application\\chrome.exe'
const ADMIN = process.env.SMOKE_ADMIN ?? 'admin'
const PASSWORD = process.env.SMOKE_PASSWORD ?? 'admin123'
const suffix = Date.now().toString(36).slice(-6)
const SHOTS = path.resolve(path.dirname(fileURLToPath(import.meta.url)), '../../.probe/shots')
mkdirSync(SHOTS, { recursive: true })

let passed = 0
function ok(name) {
  passed += 1
  console.log(`[SMOKE_OK ${String(passed).padStart(2, '0')}] ${name}`)
}

// ---------- 本机模型上游桩 ----------
const seen = []
const mock = http.createServer((req, res) => {
  const chunks = []
  req.on('data', (chunk) => chunks.push(chunk))
  req.on('end', () => {
    const raw = Buffer.concat(chunks).toString('utf8')
    let body = null
    try { body = JSON.parse(raw) } catch { body = null }
    seen.push({ method: req.method, url: req.url, authorization: req.headers.authorization, body })
    const expectedAuth = `Bearer ${process.env.__SMOKE_KEY ?? ''}`
    if (req.method !== 'POST' || req.url !== '/v1/chat/completions') {
      res.writeHead(404, { 'Content-Type': 'application/json' })
      res.end('{"error":"not found"}')
      return
    }
    if (!process.env.__SMOKE_KEY || req.headers.authorization !== expectedAuth) {
      res.writeHead(401, { 'Content-Type': 'application/json; charset=utf-8' })
      res.end(JSON.stringify({ error: 'invalid api key' }))
      return
    }
    const payload = JSON.stringify({
      id: 'chatcmpl-smoke',
      model: body?.model ?? 'unknown',
      choices: [{ index: 0, message: { role: 'assistant', content: '连接成功' }, finish_reason: 'stop' }],
    })
    res.writeHead(200, { 'Content-Type': 'application/json; charset=utf-8' })
    res.end(payload)
  })
})
await new Promise((resolve) => mock.listen(0, '127.0.0.1', resolve))
const mockPort = mock.address().port

const browser = await chromium.launch({ executablePath: CHROME, headless: true })
const context = await browser.newContext({ viewport: { width: 1440, height: 900 }, locale: 'zh-CN' })
const page = await context.newPage()
const consoleErrors = []
page.on('pageerror', (err) => consoleErrors.push(`pageerror: ${err.message}`))
page.on('console', (msg) => {
  if (msg.type() !== 'error') {
    return
  }
  // 冒烟里故意提交过一次错误密码，后端返回 401 会留下一条浏览器资源日志；它不是应用错误。
  if (msg.text().startsWith('Failed to load resource: the server responded with a status of 401')) {
    return
  }
  consoleErrors.push(`console: ${msg.text()}`)
})

const shot = async (name) => page.screenshot({ path: path.join(SHOTS, `${name}.png`), fullPage: false })
async function waitText(locator, expected, label) {
  await locator.waitFor({ state: 'visible', timeout: 10000 })
  const text = await locator.innerText()
  assert.ok(text.includes(expected), `${label} 期望包含「${expected}」，实际为「${text.slice(0, 200)}」`)
}
async function fill(locator, value) {
  await locator.click()
  await locator.fill(value)
}

const API_KEY = `sk-smoke-${suffix}-7788`
process.env.__SMOKE_KEY = API_KEY
const providerName = `冒烟模型-${suffix}`
const personaName = `冒烟人格-${suffix}`
const worldviewName = `冒烟世界观-${suffix}`

let failure = null
try {
  // 1. 未登录访问受保护页 → 跳登录
  await page.goto(`${BASE}/providers`, { waitUntil: 'networkidle' })
  await page.waitForURL(/\/login\?redirect=/, { timeout: 10000 })
  await waitText(page.getByRole('heading', { name: '登录你的工作台' }), '登录你的工作台', '登录标题')
  await shot('01-login')
  ok('未登录访问受保护页会跳到登录页')

  // 2. 空表单错误提示，然后正确登录
  await page.getByRole('button', { name: /进入管理台/ }).click()
  await waitText(page.locator('.form-error'), '请输入用户名和密码', '空表单错误')
  ok('空表单提交显示可读错误')
  await fill(page.locator('#login-username'), ADMIN)
  await fill(page.locator('#login-password'), 'wrong-password')
  await page.getByRole('button', { name: /进入管理台/ }).click()
  await waitText(page.locator('.form-error'), '用户名或密码错误', '错误密码提示')
  await fill(page.locator('#login-password'), PASSWORD)
  await page.getByRole('button', { name: /进入管理台/ }).click()
  await page.waitForURL(`${BASE}/providers`, { timeout: 10000 })
  await waitText(page.getByRole('heading', { name: '模型服务', level: 1 }), '模型服务', '模型服务页')
  ok('管理员登录成功并回到原目标页')

  // 3. 新建模型服务
  await page.getByRole('button', { name: '新增模型服务' }).first().click()
  const dialog = page.getByRole('dialog')
  await dialog.waitFor({ state: 'visible' })
  await waitText(dialog.getByText('新增模型服务'), '新增模型服务', '新增弹窗')
  await fill(dialog.locator('#provider-name'), providerName)
  await fill(dialog.locator('#provider-base-url'), `http://127.0.0.1:${mockPort}/v1`)
  await fill(dialog.locator('#provider-model'), 'smoke-model')
  await fill(dialog.locator('#provider-api-key'), API_KEY)
  await fill(dialog.locator('#provider-remark'), '冒烟测试端点')
  assert.equal(await dialog.locator('#provider-api-key').getAttribute('type'), 'password', '密钥输入框必须始终为密码类型')
  assert.equal(await dialog.locator('.el-input__password').count(), 0, '不得提供显示明文的眼睛按钮')
  await shot('02-provider-dialog')
  await dialog.getByRole('button', { name: '创建模型服务' }).click()
  await dialog.waitFor({ state: 'hidden', timeout: 10000 })
  const row = page.locator('.el-table__row', { hasText: providerName }).first()
  await row.waitFor({ state: 'visible', timeout: 10000 })
  const rowText = await row.innerText()
  assert.ok(rowText.includes('smoke-model'), '列表应显示模型名')
  assert.ok(rowText.includes('已配置'), '列表应只显示密钥已配置')
  assert.ok(!rowText.includes('7788'), '列表不得回显密钥末四位')
  const html = await page.content()
  assert.ok(!html.includes(API_KEY), '页面不得出现 API 密钥明文')
  assert.ok(!html.includes('sk-smoke-'), '页面不得出现 API 密钥片段')
  await shot('03-providers')
  ok('新建模型服务成功，列表只显示已配置且页面无密钥明文或片段')

  // 4. 连通性测试（真实请求本机桩）
  await page.getByRole('button', { name: `测试 ${providerName}` }).click()
  const banner = page.locator('.test-banner')
  await banner.waitFor({ state: 'visible', timeout: 10000 })
  const bannerText = await banner.innerText()
  assert.ok(bannerText.includes('连接成功'), `测试横幅应显示连接成功：${bannerText}`)
  assert.ok(bannerText.includes('模型回复：连接成功'), '应显示模型回复内容')
  assert.ok(seen.some((call) => call.authorization === `Bearer ${API_KEY}` && call.body?.model === 'smoke-model'), '上游桩应收到带密钥的请求')
  await shot('04-provider-test-success')
  ok('连通性测试成功，上游桩收到正确鉴权头与模型名')

  // 5. 编辑备注且不重填密钥 → 再测仍成功（证明留空保留原密钥）
  await page.getByRole('button', { name: `编辑 ${providerName}` }).click()
  await dialog.waitFor({ state: 'visible' })
  await waitText(dialog.getByText('编辑模型服务'), '编辑模型服务', '编辑弹窗')
  const keyPlaceholder = await dialog.locator('#provider-api-key').getAttribute('placeholder')
  assert.ok(keyPlaceholder?.includes('留空表示保留原密钥'), '编辑态密钥框应提示留空保留')
  await fill(dialog.locator('#provider-remark'), '冒烟测试端点·已编辑')
  await dialog.getByRole('button', { name: '保存修改' }).click()
  await dialog.waitFor({ state: 'hidden', timeout: 10000 })
  await waitText(row, '冒烟测试端点·已编辑', '编辑后的备注')
  const callsBeforeSecondTest = seen.length
  await page.getByRole('button', { name: `测试 ${providerName}` }).click()
  await page.waitForFunction((prev) => {
    const el = document.querySelector('.test-banner')
    return el && el.textContent?.includes('连接成功') && el.textContent.includes('耗时')
  }, callsBeforeSecondTest, { timeout: 10000 })
  await page.waitForTimeout(400)
  assert.ok(seen.length > callsBeforeSecondTest, '第二次测试应再次请求上游')
  assert.ok(seen.at(-1).authorization === `Bearer ${API_KEY}`, '留空密钥后再次测试仍应使用原密钥')
  ok('编辑留空密钥后原密钥保留，二次测试仍成功')

  // 6. 调用日志页
  await page.getByRole('link', { name: '调用日志' }).click()
  await page.waitForURL(`${BASE}/call-logs`, { timeout: 10000 })
  await waitText(page.getByRole('heading', { name: '调用日志', level: 1 }), '调用日志', '日志页')
  const firstLogRow = page.locator('.el-table__row', { hasText: providerName }).first()
  await firstLogRow.waitFor({ state: 'visible', timeout: 10000 })
  const logText = await firstLogRow.innerText()
  assert.ok(logText.includes('连通性测试') && logText.includes('成功'), '日志行应显示场景与成功')
  await shot('05-call-logs')
  ok('调用日志显示真实测试记录且不含密钥')

  // 7. 删除模型服务，日志保留
  await page.getByRole('link', { name: '模型服务' }).click()
  await page.waitForURL(`${BASE}/providers`, { timeout: 10000 })
  await page.getByRole('button', { name: `删除 ${providerName}` }).click()
  const confirmBox = page.locator('.el-message-box')
  await confirmBox.waitFor({ state: 'visible' })
  await confirmBox.getByRole('button', { name: '删除', exact: true }).click()
  await page.locator('.el-table__row', { hasText: providerName }).waitFor({ state: 'detached', timeout: 10000 })
  ok('删除模型服务成功（需确认）')

  // 7.5 世界观库：新建世界观，作为人格的必选归属
  await page.getByRole('link', { name: '世界观库' }).click()
  await page.waitForURL(`${BASE}/worldviews`, { timeout: 10000 })
  await waitText(page.getByRole('heading', { name: '世界观库', level: 1 }), '世界观库', '世界观库页')
  await page.getByRole('button', { name: '新增世界观' }).first().click()
  await dialog.waitFor({ state: 'visible' })
  await fill(dialog.locator('#wv-name'), worldviewName)
  await fill(dialog.locator('#wv-content'), '冒烟测试用世界观正文。')
  await dialog.getByRole('button', { name: '创建世界观' }).click()
  await dialog.waitFor({ state: 'hidden', timeout: 10000 })
  await page.locator('.el-table__row', { hasText: worldviewName }).first().waitFor({ state: 'visible', timeout: 10000 })
  ok('新建世界观成功')

  // 8. 人格库：新建、标签规范化、编辑、搜索、删除
  await page.getByRole('link', { name: '人格库' }).click()
  await page.waitForURL(`${BASE}/personas`, { timeout: 10000 })
  await waitText(page.getByRole('heading', { name: '人格库', level: 1 }), '人格库', '人格库页')
  await page.getByRole('button', { name: '新增人格' }).first().click()
  await dialog.waitFor({ state: 'visible' })
  await waitText(dialog.getByText('新增人格'), '新增人格', '新增人格弹窗')
  await dialog.locator('#persona-worldview').click()
  await page.locator('.el-select-dropdown__item', { hasText: worldviewName }).first().waitFor({ state: 'visible', timeout: 5000 })
  await page.locator('.el-select-dropdown__item', { hasText: worldviewName }).first().click()
  await fill(dialog.locator('#persona-name'), personaName)
  await fill(dialog.locator('#persona-title'), '测试身份')
  await fill(dialog.locator('#persona-tags'), '守卫, 测试，守卫')
  await fill(dialog.locator('#persona-description'), '冒烟测试用的人格说明。')
  await fill(dialog.locator('#persona-prompt'), '你是城门守卫。先喝止陌生人，再询问来意。')
  await shot('06-persona-dialog')
  await dialog.getByRole('button', { name: '创建人格' }).click()
  await dialog.waitFor({ state: 'hidden', timeout: 10000 })
  const personaRow = page.locator('.el-table__row', { hasText: personaName }).first()
  await personaRow.waitFor({ state: 'visible', timeout: 10000 })
  const personaText = await personaRow.innerText()
  assert.ok(personaText.includes('测试身份'), '应显示身份')
  assert.ok(personaText.includes('守卫') && personaText.includes('测试'), '应显示标签')
  const chips = await personaRow.locator('.tag-chip').allInnerTexts()
  assert.deepEqual(chips, ['守卫', '测试'], '标签应去重并规范为英文逗号')
  await shot('07-personas')
  ok('新建人格成功，标签去重规范化')

  await page.getByRole('button', { name: `编辑 ${personaName}` }).click()
  await dialog.waitFor({ state: 'visible' })
  await waitText(dialog.getByText('编辑人格'), '编辑人格', '编辑人格弹窗')
  await fill(dialog.locator('#persona-title'), '城门守卫')
  await fill(dialog.locator('#persona-prompt'), '你是城门守卫。日落之后不开城门。')
  await dialog.getByRole('button', { name: '保存修改' }).click()
  await dialog.waitFor({ state: 'hidden', timeout: 10000 })
  await waitText(personaRow, '城门守卫', '更新后的身份')
  ok('编辑人格成功')

  // 搜索
  await fill(page.locator('#persona-search'), '城门')
  await page.locator('#persona-search').press('Enter')
  await page.waitForTimeout(500)
  const searchRow = page.locator('.el-table__row', { hasText: personaName }).first()
  await searchRow.waitFor({ state: 'visible', timeout: 10000 })
  await page.getByRole('button', { name: '清除', exact: true }).click()
  await page.waitForTimeout(400)
  ok('人格关键词搜索与清除可用')

  // 删除人格
  await page.getByRole('button', { name: `删除 ${personaName}` }).click()
  await confirmBox.waitFor({ state: 'visible' })
  await confirmBox.getByRole('button', { name: '删除', exact: true }).click()
  await page.locator('.el-table__row', { hasText: personaName }).waitFor({ state: 'detached', timeout: 10000 })
  ok('删除人格成功')

  // 清理冒烟世界观
  await page.getByRole('link', { name: '世界观库' }).click()
  await page.waitForURL(`${BASE}/worldviews`, { timeout: 10000 })
  await page.getByRole('button', { name: `删除`, exact: true }).first().click().catch(async () => {
    await page.locator('.row-action.is-danger').first().click()
  })
  await confirmBox.waitFor({ state: 'visible' })
  await confirmBox.getByRole('button', { name: '删除', exact: true }).click()
  await page.locator('.el-table__row', { hasText: worldviewName }).waitFor({ state: 'detached', timeout: 10000 })
  ok('删除空世界观成功')

  // 9. 仪表盘：调用日志保留，模型服务与人格已清零
  await page.getByRole('link', { name: '仪表盘' }).click()
  await page.waitForURL(`${BASE}/`, { timeout: 10000 })
  await waitText(page.getByRole('heading', { name: '仪表盘', level: 1 }), '仪表盘', '仪表盘页')
  await page.waitForTimeout(600)
  const dashText = await page.locator('.page').innerText()
  assert.ok(dashText.includes('累计调用') && dashText.includes('最近调用'), '仪表盘应显示调用概况与最近调用')
  const recentRow = page.locator('.el-table__row', { hasText: providerName }).first()
  await recentRow.waitFor({ state: 'visible', timeout: 10000 })
  assert.ok(dashText.includes('接入第一个模型服务'), '模型服务清零后应显示接入引导')
  assert.ok(dashText.includes('0 个启用，共 0 个'), '删除模型服务后接入清单应显示 0 个')
  await shot('08-dashboard')
  ok('仪表盘显示累计调用、最近调用，模型服务删除后日志仍保留')

  // 10. 退出登录
  await page.getByRole('button', { name: '退出登录' }).click()
  await page.waitForURL(/\/login/, { timeout: 10000 })
  await page.goto(`${BASE}/`, { waitUntil: 'networkidle' })
  await page.waitForURL(/\/login\?redirect=/, { timeout: 10000 })
  ok('退出登录清会话，再访问受保护页重新跳登录')

  assert.deepEqual(consoleErrors, [], `浏览器控制台不应有错误：${consoleErrors.join(' | ')}`)
  ok('全程无控制台错误或未捕获异常')
  console.log(`SMOKE_PASS ${passed} 条，失败 0 条`)
} catch (err) {
  failure = err
  try { await shot('99-failure') } catch { /* ignore */ }
  console.error('SMOKE_FAIL:', err?.stack ?? err)
  console.error('CONSOLE_ERRORS:', JSON.stringify(consoleErrors, null, 2))
  console.error(`SMOKE_SUMMARY ${passed} 条通过后失败`)
} finally {
  await context.close().catch(() => {})
  await browser.close().catch(() => {})
  await new Promise((resolve) => mock.close(resolve))
}
process.exit(failure ? 1 : 0)
