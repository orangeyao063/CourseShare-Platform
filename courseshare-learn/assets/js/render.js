/**
 * 渲染层：数据 → DOM。全程 createElement + textContent，
 * 模型给的文字一律当纯文本，不拼 HTML。
 */

import { typeLabel, quizTypeLabel } from './schema.js';

export function el(tag, props, children) {
  const node = document.createElement(tag);
  if (props) {
    for (const [key, value] of Object.entries(props)) {
      if (value === null || value === undefined || value === false) continue;
      if (key === 'class') node.className = value;
      else if (key === 'text') node.textContent = value;
      else if (key === 'dataset') Object.assign(node.dataset, value);
      else if (key.startsWith('on') && typeof value === 'function') {
        node.addEventListener(key.slice(2).toLowerCase(), value);
      } else node.setAttribute(key, value === true ? '' : value);
    }
  }
  const list = children === undefined ? [] : Array.isArray(children) ? children : [children];
  for (const child of list) {
    if (child === null || child === undefined || child === false) continue;
    node.appendChild(typeof child === 'string' ? document.createTextNode(child) : child);
  }
  return node;
}

function citeNode(cite) {
  if (!cite) return null;
  const label = cite.doc || '课程资料';
  const pop = el('div', { class: 'cite-pop', hidden: true }, [
    el('em', { text: label }),
    el('span', { text: cite.snippet || '（未提供原文片段）' }),
  ]);
  const btn = el(
    'button',
    {
      class: 'cite',
      type: 'button',
      'aria-expanded': 'false',
      onclick: () => {
        const open = pop.hasAttribute('hidden');
        pop.hidden = !open;
        btn.setAttribute('aria-expanded', String(open));
      },
    },
    [el('span', { class: 'cite-dot' }), el('span', { text: `出处 · ${label}` })]
  );
  return el('div', { class: 'cite-wrap' }, [btn, pop]);
}

function blockBody(block) {
  if (block.type === 'steps') {
    return el(
      'ol',
      { class: 'steps' },
      block.items.map((item) => el('li', { text: item }))
    );
  }

  if (block.type === 'compare') {
    const head = el('tr', {}, block.columns.map((c) => el('th', { text: c, scope: 'col' })));
    const body = block.rows.map((row) =>
      el(
        'tr',
        {},
        row.map((cell, i) => (i === 0 ? el('th', { text: cell, scope: 'row' }) : el('td', { text: cell })))
      )
    );
    return el('div', { class: 'compare-wrap' }, [
      el('table', { class: 'compare' }, [el('thead', {}, head), el('tbody', {}, body)]),
    ]);
  }

  return el('p', { class: 'block-text', text: block.text });
}

export function renderBlock(block) {
  const head = el('div', { class: 'block-head' }, [
    el('span', { class: `block-tag tag-${block.type}`, text: typeLabel(block.type) }),
    block.title ? el('h3', { class: 'block-title', text: block.title }) : null,
  ]);

  return el('article', { class: `block block-${block.type}` }, [
    head,
    blockBody(block),
    citeNode(block.cite),
  ]);
}

function renderSection(section, index) {
  const num = String(index + 1).padStart(2, '0');
  return el('section', { class: 'section', id: `sec-${section.id}`, dataset: { section: section.id } }, [
    el('div', { class: 'section-head' }, [
      el('span', { class: 'section-index', text: num }),
      el('h2', { class: 'section-title', text: section.title }),
    ]),
    section.goal ? el('p', { class: 'section-goal', text: section.goal }) : null,
    el('div', { class: 'section-body' }, section.blocks.map(renderBlock)),
  ]);
}

function renderQuizCard(question, index) {
  const card = el('article', {
    class: 'quiz-card',
    dataset: {
      qid: question.id,
      type: question.type,
      answer: JSON.stringify(question.answer),
      section: question.sectionId || '',
    },
  });

  card.appendChild(
    el('div', { class: 'quiz-head' }, [
      el('span', { class: 'quiz-index', text: String(index + 1).padStart(2, '0') }),
      el('span', { class: 'quiz-type', text: quizTypeLabel(question.type) }),
    ])
  );
  card.appendChild(el('p', { class: 'quiz-stem', text: question.stem }));

  const options = el(
    'div',
    { class: 'quiz-options' },
    question.options.map((opt) =>
      el(
        'button',
        {
          class: 'quiz-option',
          type: 'button',
          dataset: { key: opt.key },
          onclick: (event) => {
            event.currentTarget.dispatchEvent(
              new CustomEvent('quiz-pick', { bubbles: true, detail: { key: opt.key } })
            );
          },
        },
        [el('span', { class: 'opt-key', text: opt.key }), el('span', { text: opt.text })]
      )
    )
  );
  card.appendChild(options);

  if (question.type === 'multi') {
    card.appendChild(
      el('div', { class: 'quiz-actions' }, [
        el('button', { class: 'btn btn-ghost', type: 'button', dataset: { role: 'submit' }, text: '确认答案' }),
      ])
    );
  }

  const explain = el('div', { class: 'quiz-explain', hidden: true }, [
    el('strong', { text: '解析：' }),
    el('span', { text: question.explain || '暂无解析。' }),
  ]);
  card.appendChild(explain);

  if (question.sectionId) {
    const jump = el('button', {
      class: 'quiz-jump',
      type: 'button',
      hidden: true,
      text: '回到对应知识点',
      onclick: () => {
        const target = document.getElementById(`sec-${question.sectionId}`);
        if (target) target.scrollIntoView({ behavior: 'smooth', block: 'start' });
      },
    });
    card.appendChild(jump);
  }

  return card;
}

function flipCard(item) {
  return el(
    'button',
    {
      class: 'flip-card',
      type: 'button',
      'aria-pressed': 'false',
      onclick: (event) => {
        const btn = event.currentTarget;
        btn.setAttribute('aria-pressed', btn.getAttribute('aria-pressed') === 'true' ? 'false' : 'true');
      },
    },
    [
      el('div', { class: 'flip-inner' }, [
        el('div', { class: 'flip-face flip-front' }, [
          el('span', { class: 'flip-term', text: item.term }),
          el('span', { class: 'flip-hint', text: '点击翻面' }),
        ]),
        el('div', { class: 'flip-face flip-back' }, [el('span', { text: item.def })]),
      ]),
    ]
  );
}

export function renderPack(pack, { stage, outlineEl }) {
  stage.textContent = '';

  const hero = el('div', { class: 'hero' }, [
    el('div', { class: 'hero-eyebrow', text: 'CourseShare · 学习页' }),
    el('h1', { class: 'hero-title', text: pack.meta.title }),
    el('p', {
      class: 'hero-sub',
      text: pack.meta.source
        ? `本页内容来自课程资料「${pack.meta.source}」，每个知识点都可回溯到原文。`
        : '本页内容由课享 AI 依据课程资料整理，每个知识点都可回溯到原文。',
    }),
    el('div', { class: 'hero-meta' }, [
      pack.meta.subject ? el('span', { class: 'chip', text: pack.meta.subject }) : null,
      el('span', { class: 'chip', text: `${pack.sections.length} 个小节` }),
      pack.quiz.length ? el('span', { class: 'chip', text: `${pack.quiz.length} 道练习` }) : null,
      pack.glossary.length ? el('span', { class: 'chip', text: `${pack.glossary.length} 条术语` }) : null,
    ]),
  ]);

  const sections = el('div', { class: 'sections' }, pack.sections.map(renderSection));

  stage.appendChild(hero);
  stage.appendChild(sections);

  if (pack.quiz.length) {
    stage.appendChild(
      el('section', { class: 'quiz-section', id: 'quiz' }, [
        el('div', { class: 'section-head' }, [
          el('span', { class: 'section-index', text: '练习' }),
          el('h2', { class: 'section-title', text: '检验一下' }),
        ]),
        el('p', { class: 'section-goal', text: '点选项即时判分，答错可以直接跳回对应知识点。' }),
        el('div', { class: 'quiz-list' }, pack.quiz.map(renderQuizCard)),
      ])
    );
  }

  if (pack.glossary.length) {
    stage.appendChild(
      el('section', { class: 'glossary-section', id: 'glossary' }, [
        el('div', { class: 'section-head' }, [
          el('span', { class: 'section-index', text: '速查' }),
          el('h2', { class: 'section-title', text: '术语卡' }),
        ]),
        el('p', { class: 'section-goal', text: '先回想再看背面，复习模式会把这些卡片单独抽出来。' }),
        el('div', { class: 'review-deck' }, pack.glossary.map(flipCard)),
      ])
    );
  }

  outlineEl.textContent = '';
  pack.sections.forEach((section, index) => {
    outlineEl.appendChild(
      el(
        'button',
        {
          class: 'outline-item',
          type: 'button',
          dataset: { target: `sec-${section.id}`, read: 'false' },
          onclick: () => {
            const target = document.getElementById(`sec-${section.id}`);
            if (target) target.scrollIntoView({ behavior: 'smooth', block: 'start' });
          },
        },
        [
          el('span', { class: 'outline-num', text: String(index + 1).padStart(2, '0') }),
          el('span', { text: section.title }),
        ]
      )
    );
  });
}

export function renderEmpty(stage, { title, desc, actionLabel, onAction }) {
  stage.textContent = '';
  stage.appendChild(
    el('div', { class: 'empty' }, [
      el('h2', { text: title }),
      el('p', { text: desc }),
      actionLabel ? el('button', { class: 'btn btn-primary', type: 'button', text: actionLabel, onclick: onAction }) : null,
    ])
  );
}
