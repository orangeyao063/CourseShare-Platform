/**
 * 本地开发服务器：静态文件 + 学习包存储接口 + /open/v1 反向代理。
 *
 * 为什么需要它：
 * 1. 9090 默认只监听本机，浏览器直接访问会被 CORS 拦；
 * 2. X-App-Key 不能出现在前端代码里，只能由这一层注入；
 * 3. SSE 必须逐块透传，不能被缓冲；
 * 4. 学习包要落到磁盘，浏览器做不到写文件。
 *
 * 用法：
 *   set RAGENT_OPEN_API_KEY=...   (PowerShell: $env:RAGENT_OPEN_API_KEY="...")
 *   node server/proxy.mjs
 */

import http from 'node:http';
import { readFile } from 'node:fs/promises';
import path from 'node:path';
import { fileURLToPath } from 'node:url';
import { listPacks, readPack, writePack, removePack } from './store.mjs';

const ROOT = path.resolve(path.dirname(fileURLToPath(import.meta.url)), '..');
const PORT = Number(process.env.LEARN_PORT || 5178);
const AGENT_ORIGIN = process.env.AGENT_ORIGIN || 'http://127.0.0.1:9090';
const AGENT_CONTEXT = process.env.AGENT_CONTEXT || '/api/ragent';
const APP_KEY = process.env.RAGENT_OPEN_API_KEY || '';

const MAX_BODY = 8 * 1024 * 1024;

const MIME = {
  '.html': 'text/html; charset=utf-8',
  '.css': 'text/css; charset=utf-8',
  '.js': 'text/javascript; charset=utf-8',
  '.mjs': 'text/javascript; charset=utf-8',
  '.json': 'application/json; charset=utf-8',
  '.svg': 'image/svg+xml',
  '.png': 'image/png',
  '.jpg': 'image/jpeg',
  '.webp': 'image/webp',
  '.ico': 'image/x-icon',
  '.woff2': 'font/woff2',
};

function sendJson(res, status, payload) {
  const body = JSON.stringify(payload);
  res.writeHead(status, {
    'Content-Type': 'application/json; charset=utf-8',
    'Content-Length': Buffer.byteLength(body),
    'Cache-Control': 'no-store',
  });
  res.end(body);
}

function readJson(req) {
  return new Promise((resolve, reject) => {
    let size = 0;
    const chunks = [];
    req.on('data', (chunk) => {
      size += chunk.length;
      if (size > MAX_BODY) {
        reject(new Error('请求体过大'));
        req.destroy();
        return;
      }
      chunks.push(chunk);
    });
    req.on('end', () => {
      if (!chunks.length) return resolve({});
      try {
        resolve(JSON.parse(Buffer.concat(chunks).toString('utf8')));
      } catch {
        reject(new Error('请求体不是合法 JSON'));
      }
    });
    req.on('error', reject);
  });
}

async function handlePacks(req, res, url) {
  try {
    if (url.pathname === '/api/packs') {
      if (req.method === 'GET') {
        sendJson(res, 200, { ok: true, data: await listPacks() });
        return;
      }
      if (req.method === 'POST') {
        const body = await readJson(req);
        const saved = await writePack(body.pack, body.id);
        sendJson(res, 200, { ok: true, data: saved });
        return;
      }
      sendJson(res, 405, { ok: false, message: '不支持的方法' });
      return;
    }

    const match = url.pathname.match(/^\/api\/packs\/([A-Za-z0-9-]+)$/);
    if (!match) {
      sendJson(res, 404, { ok: false, message: '接口不存在' });
      return;
    }

    const id = match[1];

    if (req.method === 'GET') {
      const record = await readPack(id);
      sendJson(res, 200, { ok: true, data: record });
      return;
    }
    if (req.method === 'DELETE') {
      sendJson(res, 200, { ok: true, data: await removePack(id) });
      return;
    }
    sendJson(res, 405, { ok: false, message: '不支持的方法' });
  } catch (error) {
    const status = error.code === 'ENOENT' ? 404 : 400;
    sendJson(res, status, { ok: false, message: error.message });
  }
}

const server = http.createServer(async (req, res) => {
  const url = new URL(req.url, `http://${req.headers.host || '127.0.0.1'}`);

  if (url.pathname === '/healthz') {
    sendJson(res, 200, {
      ok: true,
      agent: AGENT_ORIGIN + AGENT_CONTEXT,
      appKey: Boolean(APP_KEY),
      store: path.join(ROOT, 'data', 'packs'),
    });
    return;
  }

  if (url.pathname.startsWith('/api/packs')) {
    await handlePacks(req, res, url);
    return;
  }

  if (url.pathname.startsWith('/open/v1')) {
    proxy(req, res, url);
    return;
  }

  serveStatic(url.pathname, res);
});

function proxy(req, res, url) {
  const target = new URL(AGENT_CONTEXT + url.pathname + url.search, AGENT_ORIGIN);
  const headers = { ...req.headers, host: target.host };
  if (APP_KEY && !headers['x-app-key']) headers['x-app-key'] = APP_KEY;

  const upstream = http.request(
    {
      protocol: target.protocol,
      hostname: target.hostname,
      port: target.port || 80,
      path: target.pathname + target.search,
      method: req.method,
      headers,
    },
    (upstreamRes) => {
      const outHeaders = { ...upstreamRes.headers };
      delete outHeaders['content-length'];
      delete outHeaders.connection;
      res.writeHead(upstreamRes.statusCode || 502, outHeaders);
      upstreamRes.pipe(res);
    }
  );

  upstream.on('error', (error) => {
    if (res.headersSent) {
      res.end();
      return;
    }
    sendJson(res, 502, {
      code: 'PROXY_ERROR',
      message: `连不上本地 Agent（${AGENT_ORIGIN}）：${error.message}。请确认 9090 已启动。`,
    });
  });

  req.on('aborted', () => upstream.destroy());
  req.pipe(upstream);
}

async function serveStatic(pathname, res) {
  const rel = pathname === '/' ? '/index.html' : pathname;
  const filePath = path.join(ROOT, decodeURIComponent(rel));

  if (!filePath.startsWith(ROOT)) {
    res.writeHead(403).end('Forbidden');
    return;
  }

  try {
    const data = await readFile(filePath);
    res.writeHead(200, {
      'Content-Type': MIME[path.extname(filePath).toLowerCase()] || 'application/octet-stream',
      'Cache-Control': 'no-store',
    });
    res.end(data);
  } catch {
    res.writeHead(404, { 'Content-Type': 'text/plain; charset=utf-8' });
    res.end('Not found');
  }
}

server.listen(PORT, '127.0.0.1', () => {
  console.log(`学习页已启动：http://127.0.0.1:${PORT}/`);
  console.log(`代理目标：${AGENT_ORIGIN}${AGENT_CONTEXT}/open/v1`);
  console.log(`AppKey：${APP_KEY ? '已注入' : '未设置（RAGENT_OPEN_API_KEY 为空，开放接口会拒绝）'}`);
  console.log(`学习包目录：${path.join(ROOT, 'data', 'packs')}`);
});
