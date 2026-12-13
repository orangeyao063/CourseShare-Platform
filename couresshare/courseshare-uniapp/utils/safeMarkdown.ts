import { Marked, Renderer } from 'marked'
import { renderLatex } from './latex.js'

const webUrl = new RegExp("^https?://", "i")

function createMarkdown(downloadLinks: boolean) {
  return new Marked({
    async: false,
    breaks: true,
    renderer: {
      link(token) {
        if (webUrl.test(token.href)) {
          return Renderer.prototype.link.call(this, token)
        }
        const text = this.parser.parseInline(token.tokens)
        if (downloadLinks && /下载|docx|word/i.test(token.text)) {
          return '<span class="ai-docx-link">' + text + '</span>'
        }
        return text
      },
      image(token) {
        return webUrl.test(token.href) ? Renderer.prototype.image.call(this, token) : ''
      }
    }
  })
}

const chatMarkdown = createMarkdown(true)
const inlineMarkdown = createMarkdown(false)

export function renderAiMarkdown(text: string | undefined, inline = false): string {
  if (!text) return ''
  try {
    const safe = renderLatex(text.replace(/</g, '&lt;'))
    return inline
      ? inlineMarkdown.parseInline(safe, { async: false })
      : chatMarkdown.parse(safe, { async: false })
  } catch {
    return ''
  }
}
