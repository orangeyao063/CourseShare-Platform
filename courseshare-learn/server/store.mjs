/**
 * 学习包存储：一个包一个 JSON 文件，落在 data/packs/。
 * 不用数据库——单人本地场景，文件更好备份、更好直接发给别人。
 */

import { mkdir, readdir, readFile, writeFile, unlink, rename } from 'node:fs/promises';
import path from 'node:path';
import { fileURLToPath } from 'node:url';

const ROOT = path.resolve(path.dirname(fileURLToPath(import.meta.url)), '..');
const PACK_DIR = path.join(ROOT, 'data', 'packs');

const ID_RE = /^p-[a-z0-9-]{6,40}$/;
const MAX_LIST = 60;

export function newId() {
  const stamp = new Date().toISOString().replace(/[-:TZ.]/g, '').slice(0, 14);
  const rand = Math.random().toString(36).slice(2, 6);
  return `p-${stamp}-${rand}`;
}

export function isValidId(id) {
  return ID_RE.test(String(id || ''));
}

function assertPack(pack) {
  if (!pack || typeof pack !== 'object') throw new Error('学习包为空');
  if (!Array.isArray(pack.sections) || !pack.sections.length) throw new Error('学习包没有小节，拒绝保存');
}

function summary(record) {
  const pack = record.pack || {};
  return {
    id: record.id,
    savedAt: record.savedAt,
    title: (pack.meta && pack.meta.title) || '未命名学习页',
    subject: (pack.meta && pack.meta.subject) || '',
    source: (pack.meta && pack.meta.source) || '',
    sections: Array.isArray(pack.sections) ? pack.sections.length : 0,
    quiz: Array.isArray(pack.quiz) ? pack.quiz.length : 0,
  };
}

export async function listPacks() {
  await mkdir(PACK_DIR, { recursive: true });
  const files = (await readdir(PACK_DIR)).filter((f) => f.endsWith('.json'));

  const records = [];
  for (const file of files) {
    try {
      const raw = await readFile(path.join(PACK_DIR, file), 'utf8');
      const record = JSON.parse(raw);
      if (record && record.id && record.pack) records.push(record);
    } catch {
      // 坏文件跳过，不要让一个损坏的包拖垮整个列表
    }
  }

  return records
    .sort((a, b) => String(b.savedAt).localeCompare(String(a.savedAt)))
    .slice(0, MAX_LIST)
    .map(summary);
}

export async function readPack(id) {
  if (!isValidId(id)) throw new Error('无效的学习包编号');
  const raw = await readFile(path.join(PACK_DIR, `${id}.json`), 'utf8');
  const record = JSON.parse(raw);
  if (!record || !record.pack) throw new Error('学习包内容损坏');
  return record;
}

export async function writePack(pack, id) {
  assertPack(pack);
  await mkdir(PACK_DIR, { recursive: true });

  const packId = isValidId(id) ? id : newId();
  const record = { id: packId, savedAt: new Date().toISOString(), pack };

  const target = path.join(PACK_DIR, `${packId}.json`);
  const temp = `${target}.tmp`;
  await writeFile(temp, JSON.stringify(record, null, 2), 'utf8');
  await rename(temp, target);

  return summary(record);
}

export async function removePack(id) {
  if (!isValidId(id)) throw new Error('无效的学习包编号');
  await unlink(path.join(PACK_DIR, `${id}.json`));
  return { id };
}
