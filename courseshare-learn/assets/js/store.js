/**
 * 学习包存储客户端：走本地服务的 /api/packs。
 * 静态打开（file://）时这些接口不可用，调用方需要降级处理。
 */

async function request(path, options) {
  const res = await fetch(path, { cache: 'no-store', ...(options || {}) });
  let payload = null;
  try {
    payload = await res.json();
  } catch {
    payload = null;
  }
  if (!res.ok || !payload || payload.ok === false) {
    throw new Error((payload && payload.message) || `存储接口 ${res.status}`);
  }
  return payload.data;
}

export function listPacks() {
  return request('/api/packs');
}

export function loadPack(id) {
  return request(`/api/packs/${encodeURIComponent(id)}`);
}

export function savePack(pack, id) {
  return request('/api/packs', {
    method: 'POST',
    headers: { 'Content-Type': 'application/json' },
    body: JSON.stringify({ pack, id }),
  });
}

export function deletePack(id) {
  return request(`/api/packs/${encodeURIComponent(id)}`, { method: 'DELETE' });
}

export function currentPackId() {
  const match = window.location.hash.match(/^#pack=([A-Za-z0-9-]+)$/);
  return match ? match[1] : '';
}
