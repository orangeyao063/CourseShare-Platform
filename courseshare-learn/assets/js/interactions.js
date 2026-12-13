/**
 * 交互层：判分、阅读进度、复习模式、提示条。
 * 与渲染解耦——渲染只管长得对，这里只管点得动。
 */

const readSet = new Set();
let detachScroll = null;

export function toast(message, kind) {
  const box = document.getElementById('toast');
  if (!box) return;
  box.textContent = message;
  box.classList.toggle('is-error', kind === 'error');
  box.classList.add('is-on');
  clearTimeout(box._timer);
  box._timer = setTimeout(() => box.classList.remove('is-on'), 2600);
}

function gradeCard(card, picked) {
  if (card.dataset.graded === 'true') return;
  const answer = JSON.parse(card.dataset.answer || '[]');
  const correct =
    picked.length === answer.length && picked.every((key) => answer.includes(key));

  card.querySelectorAll('.quiz-option').forEach((option) => {
    const key = option.dataset.key;
    option.disabled = true;
    option.classList.remove('is-picked');
    if (answer.includes(key)) option.classList.add('is-right');
    else if (picked.includes(key)) option.classList.add('is-wrong');
  });

  const explain = card.querySelector('.quiz-explain');
  if (explain) {
    explain.hidden = false;
    explain.classList.toggle('is-wrong', !correct);
  }

  const jump = card.querySelector('.quiz-jump');
  if (jump && !correct) jump.hidden = false;

  card.dataset.graded = 'true';
  card.dataset.correct = String(correct);
}

export function bindQuiz(stage) {
  stage.addEventListener('quiz-pick', (event) => {
    const option = event.target.closest('.quiz-option');
    if (!option || option.disabled) return;
    const card = option.closest('.quiz-card');
    if (!card) return;

    const type = card.dataset.type;
    if (type === 'multi') {
      option.classList.toggle('is-picked');
      return;
    }
    gradeCard(card, [option.dataset.key]);
  });

  stage.addEventListener('click', (event) => {
    const submit = event.target.closest('[data-role="submit"]');
    if (!submit) return;
    const card = submit.closest('.quiz-card');
    if (!card || card.dataset.graded === 'true') return;
    const picked = Array.from(card.querySelectorAll('.quiz-option.is-picked')).map((o) => o.dataset.key);
    if (!picked.length) {
      toast('先选一个答案');
      return;
    }
    gradeCard(card, picked);
  });
}

function updateProgress(total) {
  const read = readSet.size;
  const percent = total ? Math.round((read / total) * 100) : 0;

  const bar = document.getElementById('progress-bar');
  const text = document.getElementById('progress-text');
  const track = document.getElementById('progress-track');
  const note = document.getElementById('progress-note');

  if (bar) bar.style.width = `${percent}%`;
  if (text) text.textContent = `${percent}%`;
  if (track) track.setAttribute('aria-valuenow', String(percent));
  if (note) {
    note.textContent = read >= total && total > 0 ? '全部读完，去练习检验一下' : `已读 ${read} / ${total} 小节`;
  }

  document.querySelectorAll('.outline-item').forEach((item) => {
    const id = item.dataset.target;
    item.dataset.read = readSet.has(id) ? 'true' : 'false';
  });
}

/**
 * 阅读进度：小节底部滚过视口中线才算读完，
 * 这样一进页面不会平白多出一节已读。
 */
export function observeSections(stage) {
  if (detachScroll) detachScroll();
  readSet.clear();

  const sections = Array.from(stage.querySelectorAll('.section'));
  updateProgress(sections.length);
  if (!sections.length) return;

  const navItems = Array.from(document.querySelectorAll('.outline-item'));

  const sync = () => {
    const line = window.innerHeight * 0.55;

    for (const section of sections) {
      if (section.getBoundingClientRect().bottom < line) readSet.add(section.id);
    }
    updateProgress(sections.length);

    let current = sections[0];
    for (const section of sections) {
      if (section.getBoundingClientRect().top < line) current = section;
    }
    for (const item of navItems) {
      item.setAttribute('aria-current', current && item.dataset.target === current.id ? 'true' : 'false');
    }
  };

  window.addEventListener('scroll', sync, { passive: true });
  window.addEventListener('resize', sync);
  detachScroll = () => {
    window.removeEventListener('scroll', sync);
    window.removeEventListener('resize', sync);
  };
  sync();
}

/** 复习模式：把术语和核心概念抽成翻卡 */
export function setupReview(pack) {
  const overlay = document.getElementById('review-overlay');
  const deck = document.getElementById('review-deck');
  if (!overlay || !deck) return;

  const cards = [];
  for (const item of pack.glossary) cards.push(item);
  for (const section of pack.sections) {
    for (const block of section.blocks) {
      if (block.type !== 'definition') continue;
      const term = block.title || section.title;
      if (cards.some((c) => c.term === term)) continue;
      cards.push({ term, def: block.text });
    }
  }

  deck.textContent = '';
  if (!cards.length) {
    deck.appendChild(
      document.createTextNode('这份学习页还没有可复习的卡片。')
    );
    return;
  }

  for (const item of cards) {
    const card = document.createElement('button');
    card.type = 'button';
    card.className = 'flip-card';
    card.setAttribute('aria-pressed', 'false');
    card.addEventListener('click', () => {
      card.setAttribute('aria-pressed', card.getAttribute('aria-pressed') === 'true' ? 'false' : 'true');
    });

    const inner = document.createElement('div');
    inner.className = 'flip-inner';

    const front = document.createElement('div');
    front.className = 'flip-face flip-front';
    const term = document.createElement('span');
    term.className = 'flip-term';
    term.textContent = item.term;
    const hint = document.createElement('span');
    hint.className = 'flip-hint';
    hint.textContent = '点击翻面';
    front.append(term, hint);

    const back = document.createElement('div');
    back.className = 'flip-face flip-back';
    const def = document.createElement('span');
    def.textContent = item.def;
    back.appendChild(def);

    inner.append(front, back);
    card.appendChild(inner);
    deck.appendChild(card);
  }

  const close = document.getElementById('btn-review-close');
  const open = document.getElementById('btn-review');
  if (open) open.onclick = () => { overlay.hidden = false; };
  if (close) close.onclick = () => { overlay.hidden = true; };
  overlay.addEventListener('click', (event) => {
    if (event.target === overlay) overlay.hidden = true;
  });
  document.addEventListener('keydown', (event) => {
    if (event.key === 'Escape' && !overlay.hidden) overlay.hidden = true;
  });
}
