/**
 * 接口层：只做协议，不做业务。
 * 所有请求都走 /open/v1（默认经 server/proxy.mjs 转发到 127.0.0.1:9090）。
 */

const STORE_KEY = 'courseshare.learn.conn.v1';

const DEFAULT_CONN = Object.freeze({
  base: '/open/v1',
  appKey: '',
  user: 'learn-ui',
});

export function loadConn() {
  try {
    const raw = localStorage.getItem(STORE_KEY);
    return raw ? { ...DEFAULT_CONN, ...JSON.parse(raw) } : { ...DEFAULT_CONN };
  } catch {
    return { ...DEFAULT_CONN };
  }
}

export function saveConn(patch) {
  const next = { ...loadConn(), ...patch };
  localStorage.setItem(STORE_KEY, JSON.stringify(next));
  return next;
}

function buildUrl(conn, path, params) {
  const base = String(conn.base || '/open/v1').replace(/\/+$/, '');
  const url = new URL(base + path, window.location.href);
  if (params) {
    for (const [k, v] of Object.entries(params)) {
      if (v !== undefined && v !== null && v !== '') url.searchParams.set(k, v);
    }
  }
  return url.toString();
}

function buildHeaders(conn, extra) {
  const headers = { 'X-External-User': conn.user || 'learn-ui', ...(extra || {}) };
  // 直连 9090 时才需要 AppKey；走代理时密钥留在服务端
  if (conn.appKey) headers['X-App-Key'] = conn.appKey;
  return headers;
}

function unwrap(json) {
  if (!json || typeof json !== 'object') throw new Error('接口返回为空');
  if (json.code !== undefined && json.code !== '0') {
    throw new Error(json.message || `接口返回错误码 ${json.code}`);
  }
  return json.data === undefined ? json : json.data;
}

function parseFrame(raw) {
  let event = 'message';
  const dataLines = [];
  for (const line of raw.split('\n')) {
    if (line.startsWith('event:')) event = line.slice(6).trim();
    else if (line.startsWith('data:')) dataLines.push(line.slice(5).replace(/^ /, ''));
  }
  if (!dataLines.length) return null;
  const payload = dataLines.join('\n');
  let data;
  try {
    data = JSON.parse(payload);
  } catch {
    data = { type: 'answer', delta: payload };
  }
  return { event, data };
}

/**
 * 流式对话。onEvent 会收到 { event, data }，
 * data.type 为 answer / done / error / thinking / tool 等。
 */
export async function chatStream({ conn, question, courseId, conversationId, signal, onEvent }) {
  const res = await fetch(
    buildUrl(conn, '/chat', { question, courseId, conversationId }),
    { method: 'GET', headers: buildHeaders(conn, { Accept: 'text/event-stream' }), signal }
  );

  if (!res.ok) {
    const text = await res.text().catch(() => '');
    throw new Error(`对话接口 ${res.status}${text ? '：' + text.slice(0, 160) : ''}`);
  }
  if (!res.body) throw new Error('当前浏览器不支持流式响应');

  const reader = res.body.getReader();
  const decoder = new TextDecoder('utf-8');
  let buffer = '';

  while (true) {
    const { done, value } = await reader.read();
    if (done) break;
    buffer += decoder.decode(value, { stream: true });

    let cut;
    while ((cut = buffer.indexOf('\n\n')) >= 0) {
      const frame = buffer.slice(0, cut);
      buffer = buffer.slice(cut + 2);
      const evt = parseFrame(frame);
      if (evt && onEvent) onEvent(evt);
    }
  }

  const tail = parseFrame(buffer.trim());
  if (tail && onEvent) onEvent(tail);
}

/** 一次性对话：把流式结果收成整段文本 */
export async function chatOnce({ conn, question, courseId, signal, onProgress }) {
  let text = '';
  let failure = '';
  await chatStream({
    conn,
    question,
    courseId,
    signal,
    onEvent: ({ data }) => {
      if (!data) return;
      if (data.type === 'answer' && data.delta) {
        text += data.delta;
        if (onProgress) onProgress(text.length);
      } else if (data.type === 'error') {
        failure = data.message || data.delta || '模型返回错误';
      }
    },
  });
  if (failure && !text.trim()) throw new Error(failure);
  return text;
}

/** 绑定/创建课程知识库，返回 { kbId, collectionName } */
export async function syncKb({ conn, courseId, courseName }) {
  const res = await fetch(buildUrl(conn, '/kb/sync'), {
    method: 'POST',
    headers: buildHeaders(conn, { 'Content-Type': 'application/json' }),
    body: JSON.stringify({ courseId, courseName }),
  });
  return unwrap(await res.json());
}

export async function lookupKb({ conn, courseId }) {
  const res = await fetch(buildUrl(conn, '/kb/lookup', { courseId }), {
    headers: buildHeaders(conn),
  });
  return unwrap(await res.json());
}

/** 上传资料到课程知识库 */
export async function uploadDoc({ conn, kbId, courseId, file, chunk = true }) {
  const form = new FormData();
  form.append('kbId', kbId);
  form.append('courseId', courseId);
  form.append('chunk', String(chunk));
  form.append('file', file, file.name);

  const res = await fetch(buildUrl(conn, '/kb/docs'), {
    method: 'POST',
    headers: buildHeaders(conn),
    body: form,
  });
  return unwrap(await res.json());
}

export async function docStatus({ conn, docId }) {
  const res = await fetch(buildUrl(conn, `/kb/docs/${encodeURIComponent(docId)}/status`), {
    headers: buildHeaders(conn),
  });
  return unwrap(await res.json());
}

/** 轮询解析状态，直到完成或超时 */
export async function waitDocReady({ conn, docId, timeoutMs = 180000, onTick }) {
  const started = Date.now();
  while (Date.now() - started < timeoutMs) {
    const info = await docStatus({ conn, docId });
    if (onTick) onTick(info);
    const status = String(info && info.status ? info.status : '').toUpperCase();
    if (['COMPLETED', 'SUCCESS', 'READY', 'FINISHED', 'INDEXED'].includes(status)) return info;
    if (['FAILED', 'ERROR'].includes(status)) throw new Error(`资料解析失败：${status}`);
    await new Promise((r) => setTimeout(r, 2000));
  }
  throw new Error('资料解析超时，请稍后重试');
}
