import { marked } from 'marked'
import DOMPurify from 'dompurify'

export function renderChunkMd(content: string, docId?: string, query?: string): string {
  if (!content) return ''
  let html = marked.parse(content, { async: false }) as string
  if (docId) {
    html = html.replace(/<img\s+src=["']([^"']+)["']/gi, (match, src) => {
      if (src.startsWith('http://') || src.startsWith('https://') || src.startsWith('data:')) {
        return match
      }
      const encodedPath = encodeURIComponent(src)
      return `<img src="/api/knowledge/parse-image?docId=${docId}&path=${encodedPath}"`
    })
  }
  html = DOMPurify.sanitize(html)
  if (query) {
    html = highlightKeywords(html, query)
  }
  return html
}

function highlightKeywords(html: string, query: string): string {
  const terms = extractKeywords(query)
  if (!terms.length) return html
  const doc = new DOMParser().parseFromString(`<div>${html}</div>`, 'text/html')
  const root = doc.body.firstElementChild as HTMLElement | null
  if (!root) return html
  const walker = doc.createTreeWalker(root, NodeFilter.SHOW_TEXT)
  const textNodes: Text[] = []
  let n: Node | null
  while ((n = walker.nextNode())) textNodes.push(n as Text)
  for (const node of textNodes) {
    if (node.parentElement?.closest('mark, code, pre, a')) continue
    const text = node.nodeValue ?? ''
    const marked = markText(text, terms)
    if (marked !== escapeHtml(text)) {
      const span = doc.createElement('span')
      span.innerHTML = marked
      node.replaceWith(...Array.from(span.childNodes))
    }
  }
  return root.innerHTML
}

function markText(text: string, terms: string[]): string {
  const taken = new Array(text.length).fill(false)
  const ranges: Array<[number, number]> = []
  for (const term of terms) {
    let from = 0
    let idx: number
    while ((idx = text.indexOf(term, from)) !== -1) {
      let overlap = false
      for (let k = idx; k < idx + term.length; k++) if (taken[k]) { overlap = true; break }
      if (!overlap) {
        for (let k = idx; k < idx + term.length; k++) taken[k] = true
        ranges.push([idx, idx + term.length])
      }
      from = idx + term.length
    }
  }
  if (!ranges.length) return escapeHtml(text)
  ranges.sort((a, b) => a[0] - b[0])
  let out = ''
  let pos = 0
  for (const [s, e] of ranges) {
    out += escapeHtml(text.slice(pos, s)) + '<mark class="hl">' + escapeHtml(text.slice(s, e)) + '</mark>'
    pos = e
  }
  return out + escapeHtml(text.slice(pos))
}

function escapeHtml(s: string): string {
  return s.replace(/&/g, '&amp;').replace(/</g, '&lt;').replace(/>/g, '&gt;')
}

const CJK_STOP = new Set(['哪个', '哪些', '什么', '怎么', '如何', '用哪', '用什', '是否', '可以', '进行', '以及', '并且', '或者', '这个', '那个'])

// 生成高亮候选词：英文/数字整词保留；中文按 2-4 gram 切，靠"是否出现在正文"自过滤噪声。
// 返回按长度降序，供 markText 做最长优先、非重叠标记。
function extractKeywords(query: string): string[] {
  const cleaned = query.replace(/[？?！!，,。.、；;：:（）()【】\[\]""''《》<>\s]/g, ' ')
  const segments = cleaned.split(/\s+/).filter(Boolean)
  const terms = new Set<string>()
  for (const seg of segments) {
    if (/^[a-zA-Z0-9]+$/.test(seg)) {
      if (seg.length >= 2) terms.add(seg)
      continue
    }
    for (let len = 4; len >= 2; len--) {
      for (let i = 0; i + len <= seg.length; i++) {
        const gram = seg.slice(i, i + len)
        if (gram.length === 2 && CJK_STOP.has(gram)) continue
        terms.add(gram)
      }
    }
  }
  return [...terms].sort((a, b) => b.length - a.length)
}
