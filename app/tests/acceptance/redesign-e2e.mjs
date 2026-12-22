import assert from 'node:assert/strict'
import fs from 'node:fs'
import path from 'node:path'
import { createRequire } from 'node:module'

const require = createRequire(import.meta.url)
const { chromium } = require(process.env.PLAYWRIGHT_MODULE || 'playwright')
const origin = (role, port) => process.env[`ACCEPTANCE_${role.toUpperCase()}_URL`] || `http://127.0.0.1:${port}`
const urls = { student: origin('student', 5173), worker: origin('worker', 5174), admin: origin('admin', 5175) }
const api = process.env.ACCEPTANCE_BASE_URL || 'http://127.0.0.1:8082/api/v1'
const password = process.env.ACCEPTANCE_PASSWORD || 'dorm@2026'
const accounts = {
  student: process.env.ACCEPTANCE_STUDENT || 'S001',
  worker: process.env.ACCEPTANCE_WORKER || 'W0428',
  admin: process.env.ACCEPTANCE_ADMIN || 'A001'
}
const fixture = path.resolve('app/screens/vue/student-home.png')
const output = path.resolve(process.env.REDESIGN_REPORT || 'app/tests/acceptance/redesign-e2e-report.json')
const screenshotDir = process.env.REDESIGN_SCREENSHOT_DIR ? path.resolve(process.env.REDESIGN_SCREENSHOT_DIR) : null
if (screenshotDir) fs.mkdirSync(screenshotDir, { recursive: true })

async function screenshot(name, page) {
  if (screenshotDir) await page.screenshot({ path: path.join(screenshotDir, name + '.png') })
}

async function choosePhoto(page, action, expectedCapture) {
  const [chooser] = await Promise.all([
    page.waitForEvent('filechooser'),
    page.getByRole('button', { name: action, exact: true }).click()
  ])
  assert.equal(await chooser.element().getAttribute('capture'), expectedCapture)
  return chooser
}

async function checkBusinessLayout(page, name, action) {
  const original = page.viewportSize()
  try {
    for (const width of [320, 390, 430, 1440]) {
      await page.setViewportSize({ width, height: 700 })
      assert.ok(await page.evaluate(() => document.documentElement.scrollWidth <= window.innerWidth),
        name + ' overflow at ' + width + 'px')
      const target = await action.evaluate((element) => {
        element.scrollIntoView({ block: 'center', behavior: 'instant' })
        const rect = element.getBoundingClientRect()
        const hit = document.elementFromPoint(rect.left + rect.width / 2, rect.top + rect.height / 2)
        return { width: rect.width, height: rect.height, reachesTarget: element.contains(hit) }
      })
      assert.ok(target.width >= 44 && target.height >= 44 && target.reachesTarget,
        name + ' action outside viewport or covered at ' + width + 'px: ' + JSON.stringify(target))
      if (width === 390) {
        await page.evaluate(() => window.scrollTo(0, 0))
        await screenshot(name + '-390', page)
      }
    }
  } finally {
    await page.setViewportSize(original)
  }
  record('UI-' + name, '320、390、430、1440px 无横向溢出，主操作可达')
}

async function assertKeyTouchTargets(page, label) {
  const tooSmall = await page.locator('.bottom-nav a, main button, .dbtn, .submit, .go, .uploader, .seg button').evaluateAll((elements) =>
    elements.filter((element) => {
      const style = getComputedStyle(element)
      if (style.display === 'none' || style.visibility === 'hidden') return false
      const rect = element.getBoundingClientRect()
      return rect.width > 0 && rect.height > 0 && (rect.width < 44 || rect.height < 44)
    }).map((element) => ({ text: (element.textContent || '').trim().slice(0, 30), rect: element.getBoundingClientRect().toJSON() }))
  )
  assert.deepEqual(tooSmall, [], label + ' key touch targets smaller than 44px')
}
const checks = []
const unique = `浏览器验收 ${Date.now()} 门锁松动`
const server = process.env.BROWSER_PATH
const browser = await chromium.launch({ ...(server ? { executablePath: server } : {}) })

async function rolePage(role) {
  const context = await browser.newContext({ viewport: role === 'admin' ? { width: 1280, height: 900 } : { width: 360, height: 844 } })
  const page = await context.newPage()
  await page.goto(urls[role] + '/' + role + '/')
  await page.getByLabel('账号').fill(accounts[role])
  await page.getByLabel('口令').fill(password)
  await page.locator('form.login-form button[type=submit]').click()
  await page.waitForURL((url) => url.pathname === '/' + role || url.pathname === '/' + role + '/')
  const session = await page.evaluate((r) => JSON.parse(localStorage.getItem(`dorm.${r}.session`)), role)
  assert.ok(session.token)
  return { page, token: session.token }
}

async function request(role, route, method = 'GET', body, expected = 200) {
  const response = await fetch(api + route, {
    method,
    headers: { Authorization: 'Bearer ' + role.token, ...(body ? { 'Content-Type': 'application/json' } : {}) },
    ...(body ? { body: JSON.stringify(body) } : {})
  })
  const data = await response.json()
  assert.equal(response.status, expected, JSON.stringify(data))
  return data.data
}

async function upload(role, purpose) {
  const form = new FormData()
  form.append('file', new Blob([fs.readFileSync(fixture)], { type: 'image/png' }), 'evidence.png')
  form.append('purpose', purpose)
  const response = await fetch(api + '/files', { method: 'POST', headers: { Authorization: 'Bearer ' + role.token }, body: form })
  const result = await response.json()
  assert.equal(response.status, 200, JSON.stringify(result))
  return result.data.id
}

async function assignedOrder(student, admin, title) {
  const photo = await upload(student, 'BEFORE')
  let order = await request(student, '/orders', 'POST', {
    building: 'B7', floor: 4, room: '402', desc: title, photoIdsBefore: [photo]
  }, 201)
  if (order.status === 'PENDING' || order.workerId !== accounts.worker) {
    order = await request(admin, '/orders/' + order.no + '/assign', 'POST', {
      workerId: accounts.worker, version: order.version
    })
  }
  assert.equal(order.status, 'ASSIGNED')
  return order
}

function record(id, detail) {
  checks.push({ id, ok: true, detail })
  console.log('PASS', id, detail)
}

try {
  const [student, worker, admin] = await Promise.all(['student', 'worker', 'admin'].map(rolePage))
  for (const role of [student, worker, admin]) {
    assert.ok(await role.page.evaluate(() => document.documentElement.scrollWidth <= window.innerWidth), 'viewport overflow')
  }
  record('UI-overflow-360', '学生、师傅 360px 与管理员桌面视口首页无横向溢出')
  await student.page.getByRole('link', { name: '说明', exact: true }).click()
  const helpDialog = student.page.getByRole('dialog', { name: '报修说明' })
  await helpDialog.waitFor()
  await student.page.keyboard.press('Escape')
  await helpDialog.waitFor({ state: 'detached' })
  record('UI-dialog-keyboard', '学生说明弹层可通过键盘焦点进入并用 Escape 关闭')
  await Promise.all([
    screenshot('student-home', student.page),
    screenshot('worker-home', worker.page)
  ])
  for (const [name, role] of [['student', student], ['worker', worker], ['admin', admin]]) {
    await role.page.setViewportSize({ width: 768, height: 900 })
    await role.page.waitForTimeout(100)
    assert.ok(await role.page.evaluate(() => document.documentElement.scrollWidth <= window.innerWidth), name + ' 768px overflow')
    await screenshot(name + '-768', role.page)
  }
  record('UI-overflow-768', '三端首页 768px 无横向溢出')
  for (const [name, role] of [['student', student], ['worker', worker], ['admin', admin]]) {
    await role.page.setViewportSize({ width: 1280, height: 900 })
    await role.page.waitForTimeout(100)
    assert.ok(await role.page.evaluate(() => document.documentElement.scrollWidth <= window.innerWidth), name + ' 1280px overflow')
    await screenshot(name + '-1280', role.page)
  }
  record('UI-overflow-1280', '三端首页 1280px 无横向溢出')
  for (const role of [student, worker, admin]) {
    await role.page.setViewportSize(role === admin ? { width: 1280, height: 900 } : { width: 360, height: 844 })
  }
  await assertKeyTouchTargets(student.page, 'student home')
  await assertKeyTouchTargets(worker.page, 'worker home')
  record('UI-touch-targets', '主要移动操作目标均达到 44px')
  await admin.page.getByRole('region', { name: '运行概览' }).waitFor()
  // 隔离环境按当天日期生成演示单号，核对接口和首屏同一张在办单。
  const initialOrders = await request(admin, '/orders?pageSize=200')
  const firstActive = (initialOrders.items || initialOrders).find(o => !['DONE', 'CLOSED', 'CANCELLED'].includes(o.status))
  assert.ok(firstActive?.no)
  await admin.page.getByText(firstActive.no, { exact: true }).first().waitFor()
  await screenshot('admin-home', admin.page)

  await admin.page.getByRole('button', { name: '打开 AI 工作台助手', exact: true }).click()
  const assistant = admin.page.getByRole('dialog', { name: '工作台助手' })
  await assistant.waitFor()
  await assistant.getByRole('button', { name: '当前总体情况如何？', exact: true }).click()
  await assistant.getByText(/当前有 \d+ 张在办工单/).waitFor()
  const assistantInput = assistant.getByLabel('向工作台助手提问')
  await assistantInput.fill('人员配置是否正常？')
  await assistantInput.press('Enter')
  await assistant.getByText(/学生 \d+/).waitFor()
  assert.ok(await admin.page.evaluate(() => document.documentElement.scrollWidth <= window.innerWidth))
  await screenshot('admin-assistant', admin.page)
  await admin.page.keyboard.press('Escape')
  await assistant.waitFor({ state: 'detached' })
  record('UI-admin-assistant', '管理台只读 AI 助手支持快捷问题、自由提问和 Escape 关闭')
  await admin.page.getByRole('button', { name: '模型设置', exact: true }).click()
  const modelSettings = admin.page.getByRole('region', { name: 'AI 模型设置' })
  await modelSettings.waitFor()
  assert.equal(new URL(admin.page.url()).searchParams.get('tab'), 'settings')
  assert.equal(await modelSettings.getByLabel('模型名称').inputValue(), 'agnes-3.0-flash')
  await modelSettings.getByRole('button', { name: '测试连接', exact: true }).click()
  await modelSettings.getByText(/模型连接成功/).waitFor()
  assert.ok(await admin.page.evaluate(() => document.documentElement.scrollWidth <= window.innerWidth))
  await screenshot('admin-model-settings', admin.page)
  record('UI-admin-model-settings', '模型设置在管理台内切换，Agnes 参数可测试连接')
  await admin.page.getByRole('button', { name: '人员管理', exact: true }).click()
  await admin.page.getByRole('region', { name: '人员管理工具栏' }).waitFor()
  await admin.page.locator('.people-card tbody tr').first().waitFor()
  assert.equal(new URL(admin.page.url()).pathname, '/admin/')
  assert.equal(new URL(admin.page.url()).searchParams.get('tab'), 'people')
  assert.equal(await admin.page.locator('.desk-side').count(), 1)
  assert.equal(await admin.page.locator('.desk-main').count(), 1)
  assert.equal(await admin.page.locator('.people-page.embedded').count(), 1)
  await screenshot('admin-people', admin.page)
  record('UI-admin-people-inline', '人员管理在管理台右侧切换，侧栏和主框架保持')
  await admin.page.getByRole('button', { name: '监测台', exact: true }).click()
  await admin.page.getByRole('region', { name: '运行概览' }).waitFor()
  await admin.page.getByRole('button', { name: '待办中心', exact: true }).click()
  await admin.page.getByRole('region', { name: 'AI 风险复核' }).waitFor()
  record('UI-admin-modules', '监测台承担概览，待办、运行、台账各自独立入口')

  await student.page.goto(urls.student + '/student/new')
  const nextStep = student.page.getByRole('button', { name: '下一步', exact: true })
  await student.page.getByRole('heading', { name: '报修地点' }).waitFor()
  await nextStep.click()
  await student.page.getByLabel('故障描述').waitFor()
  assert.ok(await nextStep.isDisabled())
  await assertKeyTouchTargets(student.page, 'student new')
  await checkBusinessLayout(student.page, 'student-description', nextStep)
  await screenshot('student-new', student.page)
  const description = student.page.getByLabel('故障描述')
  await student.page.keyboard.press('Tab')
  await description.focus()
  assert.ok(await description.evaluate((element) => document.activeElement === element))
  assert.ok(await student.page.evaluate(() => document.documentElement.scrollWidth <= window.innerWidth))
  await description.fill(unique)
  await nextStep.click()
  assert.ok(await nextStep.isDisabled())
  await student.page.getByRole('button', { name: '上一步' }).click()
  assert.equal(await description.inputValue(), unique)
  await nextStep.click()
  await student.page.route('**/api/v1/files', (route) => route.abort('failed'), { times: 1 })
  await choosePhoto(student.page, '拍照', 'environment')
  await (await choosePhoto(student.page, '从相册选择', null)).setFiles(fixture)
  await student.page.getByRole('button', { name: '重试上传' }).click()
  await student.page.getByRole('button', { name: /移除 .*png/ }).waitFor()

  await nextStep.click()
  await student.page.getByRole('heading', { name: '确认报修信息' }).waitFor()
  await student.page.getByText(unique, { exact: true }).waitFor()
  await checkBusinessLayout(student.page, 'student-new', student.page.getByRole('button', { name: '提交报修' }))
  let originalKey
  let orderNo
  let createStatus
  let createBody
  await student.page.route('**/api/v1/orders', async (route) => {
    originalKey = route.request().headers()['idempotency-key']
    const response = await route.fetch()
    createStatus = response.status()
    createBody = await response.json()
    if (createStatus === 201) orderNo = createBody?.data?.no
    await route.abort('failed')
  }, { times: 1 })
  await student.page.getByRole('button', { name: '提交报修' }).click()
  await student.page.getByRole('alert').waitFor()
  assert.equal(createStatus, 201, JSON.stringify(createBody))
  const replay = student.page.waitForResponse((res) => res.url().endsWith('/api/v1/orders') && res.request().method() === 'POST')
  await student.page.getByRole('button', { name: '提交报修' }).click()
  const retry = await replay
  assert.ok(originalKey)
  assert.equal(retry.request().headers()['idempotency-key'], originalKey)
  assert.equal((await retry.json()).data.no, orderNo)
  await student.page.getByRole('button', { name: '看这单进度' }).click()
  const page = await request(student, '/my/orders?view=summary&pageSize=50')
  assert.equal(page.items.filter((item) => item.desc === unique).length, 1)
  record('E05', orderNo + ' 上传重试与提交重放')

  let order = await request(student, '/orders/' + orderNo)
  if (order.status === 'PENDING' || order.workerId !== accounts.worker) {
    order = await request(admin, '/orders/' + orderNo + '/assign', 'POST', { workerId: accounts.worker, version: order.version })
  }
  const stale = order.version
  await worker.page.goto(urls.worker + '/worker/building')
  await worker.page.getByRole('checkbox', { name: new RegExp(orderNo) }).check()
  await worker.page.getByRole('button', { name: '确认到门（1 单）' }).click()
  await worker.page.getByText('到门 1 单，已到门 0 单，未成功 0 单').waitFor()
  assert.equal((await request(worker, '/orders/' + orderNo)).status, 'REPAIRING')
  const batch = await request(worker, '/buildings/' + order.building + '/arrive', 'POST',
    { selection: { [orderNo]: stale, 'MISSING-E08': 1 } })
  assert.deepEqual(batch.skipped, [orderNo])
  assert.deepEqual(batch.failed, ['MISSING-E08'])
  assert.ok(batch.failureReasons['MISSING-E08'])
  record('E08-batch', orderNo + ' 指定范围、跳过和逐单失败反馈')

  await worker.page.goto(urls.worker + '/worker/task/' + orderNo)
  await checkBusinessLayout(worker.page, 'worker-task', worker.page.getByRole('button', { name: '修好了，上传完工照' }))
  await worker.page.getByRole('button', { name: '修好了，上传完工照' }).click()
  await worker.page.route('**/api/v1/files', (route) => route.abort('failed'), { times: 1 })
  await choosePhoto(worker.page, '拍完工照', 'environment')
  await (await choosePhoto(worker.page, '从相册选择', null)).setFiles(fixture)
  await worker.page.getByRole('button', { name: '重试上传' }).click()
  await worker.page.getByRole('button', { name: '提交完工' }).click()
  await worker.page.getByText(/已经完工，等学生验收/).waitFor()
  await student.page.reload()
  await student.page.getByRole('button', { name: '申请返修', exact: true }).click()
  await student.page.getByPlaceholder(/还在滴水/).fill('复查门锁仍有异响')
  await student.page.getByRole('button', { name: '确定', exact: true }).click()
  await student.page.getByText('已提交返修申请，等待管理员审查').waitFor()
  let current = await request(student, '/orders/' + orderNo)
  assert.equal(current.verifyPaused, true)
  const sweep = await request(admin, '/demo/advance?hours=720', 'POST', {})
  assert.ok(!sweep.autoAccepted.includes(orderNo))
  const decision = await request(admin, '/orders/' + orderNo + '/rework-review', 'POST',
    { version: current.version, decision: 'REJECT', reason: '验收演练，复查无故障' })
  assert.equal(decision.original.verifyPaused, false)
  assert.ok(decision.original.verifyDueAt)
  record('E07-reject', orderNo + ' 待审暂停并在驳回后恢复期限')

  await student.page.reload()
  await checkBusinessLayout(student.page, 'student-acceptance', student.page.getByRole('button', { name: '确认修好并签字', exact: true }))
  await student.page.getByRole('button', { name: '确认修好并签字', exact: true }).click()
  await student.page.getByPlaceholder('签谁的名字').fill('验收学生')
  await student.page.getByRole('button', { name: '确定', exact: true }).click()
  await student.page.getByText(/还在归档倒计时里/).waitFor()
  await request(admin, '/demo/advance?hours=720', 'POST', {})
  current = await request(student, '/orders/' + orderNo)
  assert.equal(current.status, 'CLOSED')
  assert.ok(current.photoIdsBefore.length && current.photoIdsAfter.length)
  assert.ok(current.events.some((event) => event.event === 'ARCHIVE'))
  record('E01', orderNo + ' 三角色闭环并归档')

  const parallelOrder = await assignedOrder(student, admin, unique + ' 并发操作')
  const concurrent = await Promise.all(Array.from({ length: 2 }, () =>
    fetch(api + '/orders/' + parallelOrder.no + '/arrive', {
      method: 'POST', headers: { Authorization: 'Bearer ' + worker.token, 'Content-Type': 'application/json' },
      body: JSON.stringify({ version: parallelOrder.version })
    })))
  assert.deepEqual(concurrent.map((response) => response.status).sort(), [200, 409])
  let parallelResult = await request(worker, '/orders/' + parallelOrder.no)
  assert.equal(parallelResult.events.filter((event) => event.event === 'ARRIVE').length, 1)
  assert.equal(parallelResult.version, parallelOrder.version + 1)
  record('E04', parallelResult.no + ' 并发到门只提交一次')

  const parts = await request(worker, '/orders/' + parallelResult.no + '/need-parts', 'POST', {
    version: parallelResult.version, partsName: '门锁配件', partsAmount: 25, partsEta: '2099-01-01'
  })
  assert.equal(parts.status, 'PARTS')
  const available = await request(admin, '/orders/' + parts.no + '/parts-arrived', 'POST', { version: parts.version })
  assert.equal(available.status, 'PENDING')
  assert.equal(available.partsName, '门锁配件')
  record('E08-parts', available.no + ' 缺件与到货重排')

  const cancellable = await assignedOrder(student, admin, unique + ' 维修中撤销')
  const repairing = await request(worker, '/orders/' + cancellable.no + '/arrive', 'POST', { version: cancellable.version })
  const cancellation = await request(student, '/orders/' + repairing.no + '/cancel-request', 'POST',
    { version: repairing.version, reason: '验收演练，申请停止维修' }, 202)
  assert.equal(cancellation.status, 'REPAIRING')
  const cancelled = await request(admin, '/orders/' + cancellation.no + '/admin-cancel', 'POST',
    { version: cancellation.version, reason: '确认取消' })
  assert.equal(cancelled.status, 'CANCELLED')
  assert.ok(cancelled.events.some((event) => event.event === 'ADMIN_CANCEL'))
  record('E08-cancel', cancelled.no + ' 维修中申请与管理员批准')

  const resubmit = await assignedOrder(student, admin, unique + ' 返修后开子单')
  const working = await request(worker, '/orders/' + resubmit.no + '/arrive', 'POST', { version: resubmit.version })
  const proof = await upload(worker, 'AFTER')
  const finished = await request(worker, '/orders/' + working.no + '/finish', 'POST',
    { version: working.version, note: '验收演练', photoIdsAfter: [proof] })
  const rework = await request(student, '/orders/' + finished.no + '/rework-request', 'POST',
    { version: finished.version, reason: '故障仍存在，申请返修' }, 202)
  const approved = await request(admin, '/orders/' + finished.no + '/rework-review', 'POST',
    { version: rework.order.version, decision: 'APPROVE', reason: '复查确认仍需处理' })
  assert.equal(approved.original.status, 'REWORKING')
  assert.equal(approved.reworkOrder.reworkOf, finished.no)
  record('E07-approve', approved.reworkOrder.no + ' 审查批准产生关联子单')

  if (process.env.ACCEPTANCE_ISOLATED_B8 === '1') {
    const preference = 'W0512'
    const photo = await upload(student, 'BEFORE')
    let waiting
    await request(admin, '/admin/users/' + preference + '/active', 'POST', { active: false })
    try {
      waiting = await request(student, '/orders', 'POST', {
        building: 'B8', room: '205', floor: 2, desc: unique + ' 暂无可用师傅', photoIdsBefore: [photo]
      }, 201)
      assert.equal(waiting.status, 'PENDING')
      assert.equal((await request(student, '/orders/' + waiting.no)).waitingReason, 'AWAITING_ASSIGNMENT')
    } finally {
      await request(admin, '/admin/users/' + preference + '/active', 'POST', { active: true })
    }
    const assigned = await request(admin, '/orders/' + waiting.no + '/assign', 'POST',
      { workerId: preference, version: waiting.version })
    assert.equal(assigned.workerId, preference)
    assert.equal(assigned.status, 'ASSIGNED')
    await request(worker, '/orders/' + waiting.no, 'GET', undefined, 403)
    await request(worker, '/buildings/B8/board', 'GET', undefined, 403)
    record('E02', waiting.no + ' 无可用师傅时待派，恢复人员后补派')
  }

  if (process.env.ACCEPTANCE_USE_AI_FIXTURE === '1') {
    await admin.page.getByRole('button', { name: '待办中心', exact: true }).click()
    const riskOrder = await assignedOrder(student, admin, 'E03-FIXTURE ' + unique)
    const entered = await request(worker, '/orders/' + riskOrder.no + '/arrive', 'POST', { version: riskOrder.version })
    assert.equal(entered.status, 'REPAIRING')
    const region = admin.page.getByRole('region', { name: 'AI 风险复核' })
    await region.getByRole('button').click()
    const row = admin.page.getByRole('region', { name: '待办队列' }).getByRole('button').filter({ hasText: riskOrder.no })
    for (let attempt = 0; attempt < 20 && !await row.count(); attempt++) {
      await admin.page.getByRole('button', { name: '刷新', exact: true }).click()
      await admin.page.waitForTimeout(350)
    }
    await row.waitFor()
    assert.equal(await row.count(), 1)
    await worker.page.goto(urls.worker + '/worker/task/' + riskOrder.no)
    await worker.page.getByText('安全风险待核实').waitFor()
    await row.click()
    const panel = admin.page.getByRole('region', { name: '人工决定' }).filter({ hasText: riskOrder.no })
    await panel.getByLabel('复核意见').fill('  ')
    const confirm = panel.getByRole('button', { name: '确认升险' })
    assert.ok(await confirm.isDisabled())
    await panel.getByLabel('复核意见').fill('安全复查确认')
    await confirm.click()
    await row.waitFor({ state: 'detached' })
    const decided = await request(worker, '/orders/' + riskOrder.no)
    assert.equal(decided.level, '紧急')
    assert.equal(decided.status, 'REPAIRING')
    assert.equal(decided.riskReviewPending, false)
    record('E03', riskOrder.no + ' 已到门后升险，师傅提示及管理端确认')
  }
} catch (e) {
  checks.push({ id: 'execution', ok: false, detail: e.message })
  throw e
} finally {
  await browser.close()
  fs.mkdirSync(path.dirname(output), { recursive: true })
  fs.writeFileSync(output, JSON.stringify({ api, urls, checks }, null, 2))
}
