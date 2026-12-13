// 数学公式渲染：把模型输出里的 $...$ / $$...$$ / \[...\] / \(...\) 交给 KaTeX 转成 HTML。
//
// 为什么需要它：模型（尤其数学、数据结构类问题）习惯用 LaTeX 写公式，直接当纯文本渲染
// 会显示成 $2^{i-1}$、$\lfloor i/2 \rfloor$ 这种"乱码"。KaTeX 把公式真正排出来。
//
// 三个约定：
// 1. 只处理带 LaTeX 特征的片段（含 \ ^ _ { }），避免把「$100」这类金额当公式；
// 2. 单个公式解析失败时原样返回，不让一处坏公式毁掉整段回答；
// 3. 兼容「裸 LaTeX」：模型经常不写 $ 定界符，直接把 `V = \frac{1}{3} \times ...`
//    单独放一行（真踩过）。这类行只在出现明确数学命令时才渲染，避免把文件路径、代码当公式。
import katex from 'katex'

const BLOCK = /\$\$([\s\S]+?)\$\$/g
const INLINE = /\$([^$\n]+?)\$/g
const BRACKET_BLOCK = /\\\[([\s\S]+?)\\\]/g
const PAREN_INLINE = /\\\(([\s\S]+?)\\\)/g
const LATEX_HINT = /[\\^_{}]/
// 金额不当公式：$100、$1,000、$20 元
const MONEY_LIKE = /^[\d.,]+\s*(元|块|万|亿)?$/

// 裸 LaTeX 判据：必须出现这些「高置信」数学命令之一才当公式。
// 不能只凭「有反斜杠」判断——Windows 路径 C:\Users、正则 \d、转义 \n 都会被误伤。
// 刻意排除歧义命令（\bar、\hat、\in、\to、\dot、\cup 等）：它们正是路径/普通文本里的高频片段
// （\bar 命中 D:\Users\foo\bar.txt 这种坑真踩过）。歧义命令只在 $...$ 定界符里才安全渲染。
// 结尾的 (?![a-zA-Z]) 防止 \text 误配 \textbook 这种前缀。
const MATH_COMMAND =
  /\\(?:frac|dfrac|tfrac|sqrt|times|div|cdot|sum|prod|int|iint|oint|lim|log|ln|exp|sin|cos|tan|cot|sec|csc|arcsin|arccos|arctan|alpha|beta|gamma|delta|epsilon|varepsilon|zeta|eta|theta|lambda|mu|nu|xi|pi|rho|sigma|tau|phi|varphi|chi|psi|omega|Gamma|Delta|Theta|Lambda|Pi|Sigma|Phi|Psi|Omega|left|right|text|mathrm|mathbf|mathit|mathbb|mathcal|operatorname|overline|underline|widehat|vec|leq|geq|neq|approx|infty|partial|nabla|binom|begin|end|quad|qquad|cdots|ldots)(?![a-zA-Z])/

// 盘符开头的绝对路径整体跳过，公式不会长这样
const DRIVE_PATH = /^[A-Za-z]:[\\/]/

// 代码块整体跳过，避免把代码里的 \frac 之类误当公式（带捕获组，split 后奇数位是代码块）
const CODE_FENCE = /(```[\s\S]*?```)/g

function renderExpr(expr, display) {
  try {
    return katex
      .renderToString(expr, {
        displayMode: display,
        throwOnError: false,
        strict: false,
        trust: false,
        output: 'html'
      })
      .replace(/\n/g, '')
  } catch (error) {
    expr = expr.replace(/&/g, '&amp;').replace(/</g, '&lt;').replace(/>/g, '&gt;')
    return display ? `$$${expr}$$` : `$${expr}$`
  }
}

/** 调用方会先把 < 转义成 &lt; 防 XSS；进 KaTeX 前要还原，否则公式里的 < 会变成字面量 */
function unescapeMath(expr) {
  return expr.replace(/&lt;/g, '<').replace(/&gt;/g, '>').replace(/&amp;/g, '&')
}

/**
 * 逐行扫描裸 LaTeX：一行里出现明确数学命令就整行交给 KaTeX（display 模式）。
 * 列表项 / 引用前缀原样保留，渲染结果接在前缀后面。
 */
function renderBareLines(segment) {
  return segment
    .split('\n')
    .map((line) => {
      const trimmed = line.trim()
      if (!trimmed || trimmed.indexOf('\\') < 0) return line
      // 已经渲染过的 KaTeX HTML 不再处理
      if (trimmed.indexOf('class="katex') >= 0) return line
      // 盘符路径不当公式
      if (DRIVE_PATH.test(trimmed)) return line
      if (!MATH_COMMAND.test(trimmed)) return line
      const match = line.match(/^(\s*(?:[-*+]\s+|\d+[.)]\s+|>\s*)?)([\s\S]*)$/)
      const prefix = match ? match[1] : ''
      const expr = (match ? match[2] : line).trim()
      if (!expr || !MATH_COMMAND.test(expr)) return line
      return prefix + renderExpr(unescapeMath(expr), true)
    })
    .join('\n')
}

export function renderLatex(text) {
  if (!text) return text
  let result = text
  // 1) 带定界符的公式：先块级再行内（块级优先，避免 $$ 被行内规则截断）
  result = result.replace(BLOCK, (match, expr) => renderExpr(unescapeMath(expr.trim()), true))
  result = result.replace(BRACKET_BLOCK, (match, expr) => renderExpr(unescapeMath(expr.trim()), true))
  result = result.replace(PAREN_INLINE, (match, expr) => {
    const body = expr.trim()
    return body ? renderExpr(unescapeMath(body), false) : match
  })
  result = result.replace(INLINE, (match, expr) => {
    const body = expr.trim()
    if (!body) return match
    if (MONEY_LIKE.test(body)) return match
    // 单字母变量（$k$、$n$）也要渲染，否则满屏都是 $ k $
    if (!LATEX_HINT.test(body) && !/[A-Za-z]/.test(body)) return match
    return renderExpr(unescapeMath(body), false)
  })
  // 2) 裸 LaTeX：没有 \$ 也要处理。没有反斜杠直接跳过，省掉逐行扫描
  if (result.indexOf('\\') < 0) return result
  const parts = result.split(CODE_FENCE)
  for (let i = 0; i < parts.length; i += 1) {
    // 奇数下标是代码块，保持原样
    if (i % 2 === 0) parts[i] = renderBareLines(parts[i])
  }
  return parts.join('')
}
