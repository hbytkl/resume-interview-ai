const JSON_HEADERS = { 'Content-Type': 'application/json' }
const KEY_STORAGE = 'wb_interviewdesk_api_key'

/** 云端版：API Key 由用户在浏览器里填写，只存本机 localStorage，随请求头发给自己的后端 */
export function getApiKey() {
  return localStorage.getItem(KEY_STORAGE) || ''
}

export function setApiKey(value) {
  const key = (value || '').trim()
  if (key) localStorage.setItem(KEY_STORAGE, key)
  else localStorage.removeItem(KEY_STORAGE)
}

function headers(extra = {}) {
  const key = getApiKey()
  return key ? { ...extra, 'X-AI-Key': key } : extra
}

async function errorMessage(res) {
  try {
    const j = await res.json()
    return j.message || `请求失败（${res.status}）`
  } catch (e) {
    return `请求失败（${res.status}）`
  }
}

export async function getJSON(url) {
  const res = await fetch(url, { headers: headers() })
  if (!res.ok) throw new Error(await errorMessage(res))
  return res.json()
}

export async function postJSON(url, body) {
  const res = await fetch(url, { method: 'POST', headers: headers(JSON_HEADERS), body: JSON.stringify(body) })
  if (!res.ok) throw new Error(await errorMessage(res))
  return res.json()
}

export async function patchJSON(url, body) {
  const res = await fetch(url, { method: 'PATCH', headers: headers(JSON_HEADERS), body: JSON.stringify(body) })
  if (!res.ok) throw new Error(await errorMessage(res))
  return res.json()
}

export async function deleteJSON(url) {
  const res = await fetch(url, { method: 'DELETE', headers: headers() })
  if (!res.ok) throw new Error(await errorMessage(res))
  return res.json()
}

/** 上传文件，后端抽文本（不调模型） */
export async function uploadFile(file) {
  const fd = new FormData()
  fd.append('file', file)
  const res = await fetch('/api/resumes/extract', { method: 'POST', headers: headers(), body: fd })
  if (!res.ok) throw new Error(await errorMessage(res))
  return res.json()
}

/**
 * POST + SSE 流式读取（EventSource 只支持 GET，这里用 fetch + ReadableStream）
 * onEvent(eventName, data)
 */
export async function postSSE(url, body, onEvent, signal) {
  const res = await fetch(url, {
    method: 'POST',
    headers: headers({ ...JSON_HEADERS, Accept: 'text/event-stream' }),
    body: JSON.stringify(body),
    signal
  })
  if (!res.ok || !res.body) throw new Error(await errorMessage(res))
  await readSSE(res, onEvent)
}

/** 上传文件 + SSE（图片型 PDF 的视觉 OCR） */
export async function uploadSSE(url, file, onEvent) {
  const fd = new FormData()
  fd.append('file', file)
  const res = await fetch(url, {
    method: 'POST',
    headers: headers({ Accept: 'text/event-stream' }),
    body: fd
  })
  if (!res.ok || !res.body) throw new Error(await errorMessage(res))
  await readSSE(res, onEvent)
}

async function readSSE(res, onEvent) {
  const reader = res.body.getReader()
  const decoder = new TextDecoder('utf-8')
  let buffer = ''

  const flush = (block) => {
    let event = 'message'
    const dataLines = []
    for (const rawLine of block.split(/\r?\n/)) {
      const line = rawLine.trimEnd()
      if (line.startsWith('event:')) event = line.slice(6).trim()
      else if (line.startsWith('data:')) dataLines.push(line.slice(5).replace(/^ /, ''))
    }
    if (!dataLines.length) return
    const payload = dataLines.join('\n')
    let data = payload
    try { data = JSON.parse(payload) } catch (e) { /* 纯文本 token */ }
    onEvent(event, data)
  }

  while (true) {
    const { done, value } = await reader.read()
    if (done) break
    buffer += decoder.decode(value, { stream: true })
    let idx
    while ((idx = buffer.search(/\r?\n\r?\n/)) >= 0) {
      const block = buffer.slice(0, idx)
      buffer = buffer.slice(idx).replace(/^\r?\n\r?\n/, '')
      if (block.trim()) flush(block)
    }
  }
  if (buffer.trim()) flush(buffer)
}
