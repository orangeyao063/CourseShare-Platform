/**
 * 装配层：把接口、管线、渲染、交互、存储接起来。
 * 优先恢复地址栏里的 #pack=xxx，其次加载离线样例。
 */

import { loadConn, saveConn, syncKb, uploadDoc, waitDocReady } from './api.js';
import { normalizePack } from './schema.js';
import { buildPack } from './pipeline.js';
import { renderPack, renderEmpty, el } from './render.js';
import { bindQuiz, observeSections, setupReview, toast } from './interactions.js';
import { exportSingleFile } from './export.js';
import { listPacks, loadPack, savePack, deletePack, currentPackId } from './store.js';

const state = {
  conn: loadConn(),
  pack: null,
  packId: '',
  file: null,
  busy: false,
};

const stage = document.getElementById('stage');
const outlineEl = document.getElementById('outline');
const connBadge = document.getElementById('conn-state');
const courseInput = document.getElementById('course-id');
const fileInput = document.getElementById('file-input');
const exportBtn = document.getElementById('btn-export');

function setBadge(text, kind) {
  connBadge.textContent = text;
  connBadge.className = 'badge' + (kind ? ` badge-${kind}` : '');
}

async function applyPack(pack, options = {}) {
  state.pack = pack;
  state.packId = options.id || '';

  renderPack(pack, { stage, outlineEl });
  bindQuiz(stage);
  observeSections(stage);
  setupReview(pack);
  exportBtn.disabled = false;

  if (options.save) {
    try {
      const saved = await savePack(pack);
      state.packId = saved.id;
      history.replaceState(null, '', `#pack=${saved.id}`);
      setBadge('已保存到本地', 'live');
    } catch (error) {
      toast(`自动保存失败：${error.message}`, 'error');
      setBadge('未保存', 'error');
    }
  } else if (state.packId) {
    history.replaceState(null, '', `#pack=${state.packId}`);
  }

  if (!state.packId && window.location.hash && !window.location.hash.startsWith('#pack=')) {
    const target = document.querySelector(window.location.hash);
    if (target) target.scrollIntoView({ block: 'start' });
  }
}

function makeLogger() {
  const box = el('div', { class: 'build-log' });
  stage.textContent = '';
  stage.appendChild(box);
  return {
    push(message, kind) {
      box.appendChild(el('p', { class: kind || '', text: message }));
      box.scrollTop = box.scrollHeight;
    },
  };
}

async function loadDemo() {
  try {
    const res = await fetch('data/demo-pack.json', { cache: 'no-store' });
    if (!res.ok) throw new Error('样例数据缺失');
    await applyPack(normalizePack(await res.json()));
    setBadge('离线样例', 'muted');
  } catch (error) {
    renderEmpty(stage, {
      title: '还没有学习页',
      desc: `读取样例失败：${error.message}。请通过 server/proxy.mjs 打开页面。`,
    });
  }
}

async function openSaved(id) {
  try {
    const record = await loadPack(id);
    await applyPack(normalizePack(record.pack), { id: record.id });
    setBadge('已保存到本地', 'live');
    document.getElementById('history-dialog').close();
    window.scrollTo({ top: 0 });
    toast('已打开保存的学习页');
  } catch (error) {
    toast(`打开失败：${error.message}`, 'error');
  }
}

async function removeSaved(id) {
  if (!window.confirm('删除这份学习页？文件会从 data/packs/ 移除。')) return;
  try {
    await deletePack(id);
    if (state.packId === id) {
      state.packId = '';
      history.replaceState(null, '', window.location.pathname);
    }
    await refreshHistory();
    toast('已删除');
  } catch (error) {
    toast(`删除失败：${error.message}`, 'error');
  }
}

function renderHistory(items) {
  const list = document.getElementById('history-list');
  list.textContent = '';

  if (!items.length) {
    list.appendChild(el('li', { class: 'history-empty', text: '还没有保存的学习页，先生成一份。' }));
    return;
  }

  for (const item of items) {
    const when = item.savedAt ? new Date(item.savedAt).toLocaleString('zh-CN') : '';
    list.appendChild(
      el('li', { class: 'history-item', dataset: { current: String(item.id === state.packId) } }, [
        el('div', {}, [
          el('p', { class: 'history-title', text: item.title }),
          el('p', { class: 'history-meta', text: `${item.sections} 节 · ${item.quiz} 题 · ${when}` }),
        ]),
        el('div', { class: 'history-actions' }, [
          el('button', {
            class: 'btn btn-ghost btn-mini',
            type: 'button',
            text: '打开',
            onclick: () => openSaved(item.id),
          }),
          el('button', {
            class: 'btn btn-ghost btn-mini',
            type: 'button',
            text: '删除',
            onclick: () => removeSaved(item.id),
          }),
        ]),
      ])
    );
  }
}

async function refreshHistory() {
  const list = document.getElementById('history-list');
  try {
    renderHistory(await listPacks());
  } catch (error) {
    list.textContent = '';
    list.appendChild(
      el('li', { class: 'history-empty', text: `读取历史失败：${error.message}。请用 node server/proxy.mjs 打开页面。` })
    );
  }
}

async function generate() {
  if (state.busy) return;
  const courseId = courseInput.value.trim();
  if (!courseId) {
    toast('先填写课程 ID，与课享里的课程保持一致');
    courseInput.focus();
    return;
  }

  state.busy = true;
  const buildBtn = document.getElementById('btn-build');
  buildBtn.disabled = true;
  setBadge('生成中', 'busy');
  const log = makeLogger();

  try {
    if (state.file) {
      log.push(`正在上传「${state.file.name}」…`);
      const kb = await syncKb({ conn: state.conn, courseId, courseName: courseId });
      log.push(`知识库就绪：${kb.kbId}`, 'ok');
      const doc = await uploadDoc({ conn: state.conn, kbId: kb.kbId, courseId, file: state.file });
      log.push(`已入库，等待解析（${doc.docId}）…`);
      await waitDocReady({
        conn: state.conn,
        docId: doc.docId,
        onTick: (info) => log.push(`解析状态：${(info && info.status) || '处理中'}`),
      });
      log.push('资料解析完成', 'ok');
    }

    const title = (state.file && state.file.name.replace(/\.[^.]+$/, '')) || courseId;
    const pack = await buildPack({
      conn: state.conn,
      courseId,
      title,
      onLog: (msg, kind) => log.push(msg, kind),
      onStep: (step) => {
        if (step.phase === 'section') log.push(`进度 ${step.index}/${step.total} · ${step.title}`);
      },
    });

    await applyPack(pack, { save: true });
    setBadge('已保存到本地', 'live');
    toast('学习页已生成并保存');
  } catch (error) {
    log.push(`失败：${error.message}`, 'err');
    setBadge('出错', 'error');
    toast(error.message, 'error');
  } finally {
    state.busy = false;
    buildBtn.disabled = false;
  }
}

function initSettings() {
  const dialog = document.getElementById('settings-dialog');
  const baseInput = document.getElementById('set-base');
  const keyInput = document.getElementById('set-key');
  const userInput = document.getElementById('set-user');

  document.getElementById('btn-settings').addEventListener('click', () => {
    baseInput.value = state.conn.base;
    keyInput.value = state.conn.appKey;
    userInput.value = state.conn.user;
    dialog.showModal();
  });

  dialog.addEventListener('close', () => {
    if (dialog.returnValue !== 'save') return;
    state.conn = saveConn({
      base: baseInput.value.trim() || '/open/v1',
      appKey: keyInput.value.trim(),
      user: userInput.value.trim() || 'learn-ui',
    });
    setBadge('已配置连接', 'live');
    toast('连接配置已保存');
  });
}

function initHistory() {
  const dialog = document.getElementById('history-dialog');
  document.getElementById('btn-history').addEventListener('click', async () => {
    dialog.showModal();
    await refreshHistory();
  });
  document.getElementById('btn-history-close').addEventListener('click', () => dialog.close());
}

function init() {
  document.getElementById('btn-build').addEventListener('click', generate);

  document.getElementById('btn-upload').addEventListener('click', () => fileInput.click());
  fileInput.addEventListener('change', () => {
    state.file = fileInput.files && fileInput.files[0] ? fileInput.files[0] : null;
    if (state.file) toast(`已选择「${state.file.name}」，点「生成学习页」开始`);
  });

  exportBtn.disabled = true;
  exportBtn.addEventListener('click', async () => {
    if (!state.pack) return;
    try {
      await exportSingleFile(state.pack, stage);
      toast('已导出单文件 HTML');
    } catch (error) {
      toast(`导出失败：${error.message}`, 'error');
    }
  });

  initSettings();
  initHistory();

  const savedId = currentPackId();
  if (savedId) {
    openSaved(savedId).catch(() => loadDemo());
  } else {
    loadDemo();
  }
}

init();
