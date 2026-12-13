/**
 * 生成管线：大纲 → 逐节内容 → 逐节练习。
 * 每阶段单独请求，单节失败只跳过该节，不整页作废。
 */

import { chatOnce } from './api.js';
import { extractJson, normalizePack } from './schema.js';
import { outlinePrompt, sectionPrompt, quizPrompt } from './prompts.js';

async function askJson({ conn, question, courseId, signal, label, onLog }) {
  for (let attempt = 1; attempt <= 2; attempt += 1) {
    const text = await chatOnce({
      conn,
      question,
      courseId,
      signal,
      onProgress: (chars) => onLog && onLog(`${label}：已生成 ${chars} 字`),
    });
    const json = extractJson(text);
    if (json) return json;
    if (onLog) onLog(`${label}：返回内容不是合法 JSON，第 ${attempt} 次重试`, 'err');
  }
  return null;
}

function deriveGlossary(sections) {
  const out = [];
  for (const section of sections) {
    for (const block of section.blocks) {
      if (block.type !== 'definition') continue;
      const term = block.title || section.title;
      if (!term || out.some((g) => g.term === term)) continue;
      out.push({ term, def: block.text.slice(0, 140) });
      if (out.length >= 12) return out;
    }
  }
  return out;
}

export async function buildPack({ conn, courseId, title, signal, onLog, onStep }) {
  const log = (msg, kind) => onLog && onLog(msg, kind);

  onStep && onStep({ phase: 'outline', index: 0, total: 1, title: '设计大纲' });
  log('正在设计学习大纲…');

  const outlineJson = await askJson({
    conn,
    question: outlinePrompt({ title, courseId }),
    courseId,
    signal,
    label: '大纲',
    onLog: log,
  });

  const outline = outlineJson && Array.isArray(outlineJson.outline) ? outlineJson.outline : null;
  if (!outline || !outline.length) {
    throw new Error('大纲生成失败。请确认课程已上传资料，或换一个更具体的主题。');
  }

  const nodes = outline
    .map((node, i) => ({
      id: String(node && node.id ? node.id : `s${i + 1}`),
      title: String(node && node.title ? node.title : '').trim(),
      goal: String(node && node.goal ? node.goal : '').trim(),
    }))
    .filter((n) => n.title)
    .slice(0, 6);

  if (!nodes.length) throw new Error('大纲里没有有效小节，请重试。');
  log(`大纲完成：${nodes.map((n) => n.title).join(' / ')}`, 'ok');

  const sections = [];
  const quiz = [];

  for (let i = 0; i < nodes.length; i += 1) {
    const node = nodes[i];
    onStep && onStep({ phase: 'section', index: i + 1, total: nodes.length, title: node.title });
    log(`正在撰写第 ${i + 1} 节「${node.title}」…`);

    const sectionJson = await askJson({
      conn,
      question: sectionPrompt({ sectionTitle: node.title, goal: node.goal, packTitle: title }),
      courseId,
      signal,
      label: `第 ${i + 1} 节`,
      onLog: log,
    });

    const blocks = sectionJson && Array.isArray(sectionJson.blocks) ? sectionJson.blocks : null;
    if (blocks && blocks.length) {
      sections.push({ id: node.id, title: node.title, goal: node.goal, blocks });
      log(`第 ${i + 1} 节完成：${blocks.length} 张卡片`, 'ok');
    } else {
      log(`第 ${i + 1} 节内容生成失败，已跳过`, 'err');
    }

    if (signal && signal.aborted) throw new Error('已取消');

    const quizJson = await askJson({
      conn,
      question: quizPrompt({ sectionTitle: node.title, count: 2 }),
      courseId,
      signal,
      label: `第 ${i + 1} 节练习`,
      onLog: log,
    });
    if (quizJson && Array.isArray(quizJson.quiz)) {
      for (const q of quizJson.quiz) quiz.push({ ...q, sectionId: node.id });
      log(`第 ${i + 1} 节练习完成：${quizJson.quiz.length} 道题`, 'ok');
    }
  }

  if (!sections.length) throw new Error('所有小节都生成失败，请检查模型配置或课程资料。');

  const pack = normalizePack({
    meta: {
      title,
      subject: (outlineJson.meta && outlineJson.meta.subject) || '',
      source: (outlineJson.meta && outlineJson.meta.source) || '',
      courseId,
    },
    outline: nodes,
    sections,
    quiz,
    glossary: deriveGlossary(sections),
  });

  log(`学习页生成完成：${pack.sections.length} 节 / ${pack.quiz.length} 题`, 'ok');
  onStep && onStep({ phase: 'done', index: pack.sections.length, total: pack.sections.length });
  return pack;
}
