/**
 * 导出层：把当前页面拍成一份自包含 HTML。
 * CSS 内联、交互内联、不依赖任何网络，发给同学双击就能看。
 */

const CSS_FILES = ['assets/css/tokens.css', 'assets/css/layout.css', 'assets/css/components.css'];

const RUNTIME = `
document.addEventListener('click', function (event) {
  var cite = event.target.closest('.cite');
  if (cite) {
    var pop = cite.parentElement.querySelector('.cite-pop');
    if (pop) pop.hidden = !pop.hidden;
    return;
  }
  var flip = event.target.closest('.flip-card');
  if (flip) {
    flip.setAttribute('aria-pressed', flip.getAttribute('aria-pressed') === 'true' ? 'false' : 'true');
    return;
  }
  var submit = event.target.closest('[data-role="submit"]');
  if (submit) {
    var card = submit.closest('.quiz-card');
    if (!card || card.dataset.graded === 'true') return;
    var picked = [].map.call(card.querySelectorAll('.quiz-option.is-picked'), function (o) { return o.dataset.key; });
    if (picked.length) grade(card, picked);
    return;
  }
  var option = event.target.closest('.quiz-option');
  if (option && !option.disabled) {
    var box = option.closest('.quiz-card');
    if (box.dataset.type === 'multi') { option.classList.toggle('is-picked'); return; }
    grade(box, [option.dataset.key]);
  }
});

function grade(card, picked) {
  var answer = JSON.parse(card.dataset.answer || '[]');
  var ok = picked.length === answer.length && picked.every(function (k) { return answer.indexOf(k) >= 0; });
  [].forEach.call(card.querySelectorAll('.quiz-option'), function (option) {
    var key = option.dataset.key;
    option.disabled = true;
    option.classList.remove('is-picked');
    if (answer.indexOf(key) >= 0) option.classList.add('is-right');
    else if (picked.indexOf(key) >= 0) option.classList.add('is-wrong');
  });
  var explain = card.querySelector('.quiz-explain');
  if (explain) { explain.hidden = false; if (!ok) explain.classList.add('is-wrong'); }
  var jump = card.querySelector('.quiz-jump');
  if (jump && !ok) jump.hidden = false;
  card.dataset.graded = 'true';
}

document.addEventListener('click', function (event) {
  var jump = event.target.closest('.quiz-jump');
  if (!jump) return;
  var card = jump.closest('.quiz-card');
  var target = card && document.getElementById('sec-' + card.dataset.section);
  if (target) target.scrollIntoView({ behavior: 'smooth', block: 'start' });
});
`;

async function readCss() {
  const parts = [];
  for (const file of CSS_FILES) {
    const res = await fetch(file, { cache: 'no-store' });
    if (!res.ok) throw new Error(`读取样式失败：${file}`);
    parts.push(`/* ${file} */\n${await res.text()}`);
  }
  return parts.join('\n\n');
}

export async function exportSingleFile(pack, stage) {
  const css = await readCss();
  const title = pack.meta.title || '学习页';

  const extra = `
.export-body { background: var(--paper); }
.export-main { max-width: 820px; margin: 0 auto; padding: 40px 24px 80px; }
.export-badge { display: inline-block; font-size: 12px; color: var(--text-3); border: 1px solid var(--line); border-radius: 999px; padding: 4px 10px; margin-bottom: 24px; }
@media print { .export-main { padding: 0; } .block { break-inside: avoid; } }
`;

  const html = `<!doctype html>
<html lang="zh-CN">
<head>
<meta charset="utf-8" />
<meta name="viewport" content="width=device-width, initial-scale=1" />
<title>${escapeHtml(title)}</title>
<style>
${css}
${extra}
</style>
</head>
<body class="export-body">
<main class="export-main">
<div class="export-badge">课享 CourseShare · 学习页 · 生成于 ${new Date(pack.meta.generatedAt || Date.now()).toLocaleString('zh-CN')}</div>
${stage.innerHTML}
</main>
<script>
${RUNTIME}
</script>
</body>
</html>`;

  const blob = new Blob([html], { type: 'text/html;charset=utf-8' });
  const url = URL.createObjectURL(blob);
  const link = document.createElement('a');
  link.href = url;
  link.download = `${sanitize(title)}.html`;
  document.body.appendChild(link);
  link.click();
  link.remove();
  setTimeout(() => URL.revokeObjectURL(url), 4000);
}

function escapeHtml(text) {
  return String(text).replace(/[&<>"']/g, (ch) => ({
    '&': '&amp;',
    '<': '&lt;',
    '>': '&gt;',
    '"': '&quot;',
    "'": '&#39;',
  })[ch]);
}

function sanitize(name) {
  return String(name).replace(/[\\/:*?"<>|]/g, '_').slice(0, 60) || '学习页';
}
