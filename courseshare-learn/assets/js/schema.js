/**
 * Schema 层：把模型输出收敛成前端敢渲染的结构。
 * 模型跑偏的条目直接丢弃，宁可少一节，也不要渲染出乱码。
 */

export const BLOCK_TYPES = ['definition', 'analogy', 'example', 'steps', 'compare', 'pitfall', 'quote'];

const TYPE_LABEL = {
  definition: '核心概念',
  analogy: '类比',
  example: '例子',
  steps: '步骤',
  compare: '对比',
  pitfall: '易错',
  quote: '原文',
};

const QUIZ_TYPE_LABEL = {
  single: '单选',
  multi: '多选',
  judge: '判断',
};

export function typeLabel(type) {
  return TYPE_LABEL[type] || '知识';
}

export function quizTypeLabel(type) {
  return QUIZ_TYPE_LABEL[type] || '练习';
}

/** 从可能带解释文字的模型输出里，抓出第一个完整的 JSON 对象 */
export function extractJson(text) {
  if (!text) return null;
  const src = String(text).replace(/^```(?:json)?/gim, '').replace(/```$/gim, '');
  const start = src.indexOf('{');
  if (start < 0) return null;

  let depth = 0;
  let inString = false;
  let escaped = false;

  for (let i = start; i < src.length; i += 1) {
    const ch = src[i];
    if (inString) {
      if (escaped) escaped = false;
      else if (ch === '\\') escaped = true;
      else if (ch === '"') inString = false;
      continue;
    }
    if (ch === '"') inString = true;
    else if (ch === '{') depth += 1;
    else if (ch === '}') {
      depth -= 1;
      if (depth === 0) {
        const slice = src.slice(start, i + 1);
        try {
          return JSON.parse(slice);
        } catch {
          return null;
        }
      }
    }
  }
  return null;
}

function str(value, max = 4000) {
  if (value === undefined || value === null) return '';
  const s = String(value).replace(/\r\n/g, '\n').trim();
  return s.length > max ? s.slice(0, max) : s;
}

function arr(value) {
  return Array.isArray(value) ? value : [];
}

function normalizeCite(cite) {
  if (!cite || typeof cite !== 'object') return null;
  const doc = str(cite.doc || cite.source || cite.title, 200);
  const snippet = str(cite.snippet || cite.text || cite.quote, 600);
  if (!doc && !snippet) return null;
  return { doc: doc || '课程资料', snippet };
}

function normalizeBlock(raw) {
  if (!raw || typeof raw !== 'object') return null;
  const type = BLOCK_TYPES.includes(raw.type) ? raw.type : 'definition';
  const title = str(raw.title, 120);
  const cite = normalizeCite(raw.cite);

  if (type === 'steps') {
    const items = arr(raw.items || raw.steps).map((i) => str(i, 400)).filter(Boolean);
    if (!items.length) return null;
    return { type, title: title || '操作步骤', items, cite };
  }

  if (type === 'compare') {
    const columns = arr(raw.columns).map((c) => str(c, 60)).filter(Boolean);
    const rows = arr(raw.rows)
      .map((row) => arr(row).map((c) => str(c, 400)))
      .filter((row) => row.length >= 2 && row.some(Boolean));
    if (columns.length < 2 || !rows.length) return null;
    return { type, title: title || '对比', columns, rows, cite };
  }

  const text = str(raw.text || raw.content, 4000);
  if (!text) return null;
  return { type, title, text, cite };
}

function normalizeSection(raw, index) {
  if (!raw || typeof raw !== 'object') return null;
  const title = str(raw.title, 120);
  const blocks = arr(raw.blocks || raw.points).map(normalizeBlock).filter(Boolean);
  if (!title || !blocks.length) return null;
  return {
    id: str(raw.id, 40) || `s${index + 1}`,
    title,
    goal: str(raw.goal || raw.summary, 200),
    blocks,
  };
}

function normalizeAnswerKeys(raw, optionKeys) {
  const collect = (v) => {
    if (Array.isArray(v)) return v.flatMap(collect);
    const s = str(v, 40).toUpperCase();
    if (!s) return [];
    const letters = s.match(/[A-Z]/g);
    return letters || [];
  };
  const picked = collect(raw).filter((k) => optionKeys.includes(k));
  return Array.from(new Set(picked));
}

function normalizeQuiz(raw, index, sectionIds) {
  if (!raw || typeof raw !== 'object') return null;
  const stem = str(raw.stem || raw.question || raw.q, 800);
  if (!stem) return null;

  const options = arr(raw.options)
    .map((opt, i) => {
      if (typeof opt === 'string') return { key: String.fromCharCode(65 + i), text: str(opt, 300) };
      const text = str(opt && (opt.text || opt.label || opt.content), 300);
      const key = str(opt && opt.key, 4).toUpperCase() || String.fromCharCode(65 + i);
      return { key, text };
    })
    .filter((o) => o.text);

  if (options.length < 2) return null;

  const optionKeys = options.map((o) => o.key);
  const answer = normalizeAnswerKeys(raw.answer, optionKeys);
  if (!answer.length) return null;

  const declaredType = str(raw.type, 20).toLowerCase();
  const type = ['single', 'multi', 'judge'].includes(declaredType)
    ? declaredType
    : answer.length > 1
      ? 'multi'
      : 'single';

  const sectionId = str(raw.sectionId, 40);
  return {
    id: str(raw.id, 40) || `q${index + 1}`,
    sectionId: sectionIds.includes(sectionId) ? sectionId : '',
    type,
    stem,
    options,
    answer,
    explain: str(raw.explain || raw.explanation, 1200),
    cite: normalizeCite(raw.cite),
  };
}

export function emptyPack(meta = {}) {
  return {
    meta: {
      title: meta.title || '未命名学习页',
      subject: meta.subject || '',
      source: meta.source || '',
      courseId: meta.courseId || '',
      generatedAt: meta.generatedAt || new Date().toISOString(),
    },
    outline: [],
    sections: [],
    quiz: [],
    glossary: [],
  };
}

/** 把任意来源的 JSON 收敛成标准学习包 */
export function normalizePack(raw) {
  if (!raw || typeof raw !== 'object') throw new Error('学习包格式不正确');

  const sections = arr(raw.sections).map(normalizeSection).filter(Boolean);
  if (!sections.length) throw new Error('学习包没有可渲染的小节');

  const sectionIds = sections.map((s) => s.id);

  const outlineSource = arr(raw.outline).length
    ? arr(raw.outline)
        .map((node, i) => {
          const id = str(node && node.id, 40) || (sections[i] && sections[i].id) || `s${i + 1}`;
          const title = str(node && node.title, 120) || (sections[i] && sections[i].title) || '';
          return title ? { id, title, goal: str(node && (node.goal || node.summary), 200) } : null;
        })
        .filter(Boolean)
    : sections.map((s) => ({ id: s.id, title: s.title, goal: s.goal }));

  const quiz = arr(raw.quiz)
    .map((q, i) => normalizeQuiz(q, i, sectionIds))
    .filter(Boolean);

  const glossary = arr(raw.glossary)
    .map((g) => {
      if (!g || typeof g !== 'object') return null;
      const term = str(g.term || g.name, 60);
      const def = str(g.def || g.definition || g.text, 600);
      return term && def ? { term, def } : null;
    })
    .filter(Boolean);

  const meta = raw.meta && typeof raw.meta === 'object' ? raw.meta : {};

  return {
    meta: {
      title: str(meta.title, 120) || '未命名学习页',
      subject: str(meta.subject, 60),
      source: str(meta.source, 200),
      courseId: str(meta.courseId, 80),
      generatedAt: str(meta.generatedAt, 40) || new Date().toISOString(),
    },
    outline: outlineSource,
    sections,
    quiz,
    glossary,
  };
}
