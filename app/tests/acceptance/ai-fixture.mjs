import http from 'node:http'

const port = Number(process.env.ACCEPTANCE_AI_FIXTURE_PORT || '18002')
const bodyLimit = 8192
const sleep = (ms) => new Promise((resolve) => setTimeout(resolve, ms))
const modelConfig = {
  mode: 'llm',
  baseUrl: 'https://api.agnes-ai.cn/v1',
  model: 'agnes-3.0-flash',
  apiKeyConfigured: true,
  apiKeyHint: '••••test',
  llmEnabled: true,
  timeoutSeconds: 20,
  cacheTtlSeconds: 3600,
  maxRetries: 1
}

async function readJson(request) {
  let bytes = 0
  const chunks = []
  for await (const chunk of request) {
    bytes += chunk.length
    if (bytes > bodyLimit) throw new Error('body too large')
    chunks.push(chunk)
  }
  return JSON.parse(Buffer.concat(chunks).toString('utf8'))
}

http.createServer(async (request, response) => {
  response.setHeader('Content-Type', 'application/json')
  if (request.url === '/health') {
    response.end(JSON.stringify({ status: 'UP', classifier: { mode: 'llm', llmEnabled: true, model: modelConfig.model } }))
    return
  }
  if (request.method === 'GET' && request.url === '/config') {
    response.end(JSON.stringify(modelConfig))
    return
  }
  if ((request.method === 'PUT' && request.url === '/config') || (request.method === 'POST' && request.url === '/config/test')) {
    try {
      const payload = await readJson(request)
      if (request.url === '/config/test') {
        response.end(JSON.stringify({ ok: true, latencyMs: 12, model: payload.model || modelConfig.model, message: '模型连接成功' }))
      } else {
        Object.assign(modelConfig, payload, { apiKeyConfigured: true, apiKeyHint: '••••test', llmEnabled: payload.mode !== 'rules' })
        response.end(JSON.stringify(modelConfig))
      }
    } catch {
      response.writeHead(400).end('{}')
    }
    return
  }
  if (request.method === 'POST' && request.url === '/assistant') {
    try {
      const { message } = await readJson(request)
      const personnel = String(message).includes('人员')
      response.end(JSON.stringify({
        answer: personnel ? '当前共有 6 个人员账号，其中学生 3、师傅 2、管理员 1。' : '当前有 5 张在办工单、1 张待归档。',
        intent: personnel ? 'personnel' : 'overview',
        source: 'llm',
        model: 'acceptance-fixture',
        latencyMs: 8,
        suggestions: ['当前总体情况如何？', '哪些工单需要关注？']
      }))
    } catch {
      response.writeHead(400).end('{}')
    }
    return
  }
  if (request.method !== 'POST' || request.url !== '/classify') {
    response.writeHead(404).end('{}')
    return
  }
  try {
    const { desc, fast } = await readJson(request)
    const risk = !fast && String(desc).startsWith('E03-FIXTURE')
    const recover = !fast && String(desc).startsWith('E06-FIXTURE')
    if (risk) await sleep(2500)
    if (recover) await sleep(Number(process.env.ACCEPTANCE_AI_RECOVERY_DELAY_MS || '0'))
    response.end(JSON.stringify({
      category: '给排水',
      level: risk ? '紧急' : '普通',
      confidence: 0.96,
      basis: risk ? '验收模拟升险' : '验收定级',
      source: fast ? 'rule-fast' : 'llm',
      fallback: false,
      model: 'acceptance-fixture'
    }))
  } catch {
    response.writeHead(400).end('{}')
  }
}).listen(port, '127.0.0.1', () => console.log(`AI acceptance fixture listening on ${port}`))
