// Evidence Span 定位 —— 展示层 deterministic query-focused span 选择, 不调用 LLM, 不改写原文。
// 输出为原文摘取(raw excerpt), 可映射回 sanitized content 的 offset。

export interface EvidenceUnit { text: string; start: number; end: number }
export interface EvidenceSpan {
  text: string
  startOffset: number
  endOffset: number
  unitStart: number
  unitEnd: number
  matchedTerms: string[]
  sourceChunkId?: string
  spanFallback: boolean
  score: number
}

// 高频/低区分度词: 在 query anchor 中降权, 避免只匹配 PSC/患者 这类全文高频词。
const LOW_DISCRIMINATIVE = new Set([
  'PSC', 'psc', '患者', '进行', '使用', '建议', '应该', '可以', '对于', '临床',
  '实践', '如何', '什么', '是否', '这种', '情况', '以及', '并且', '或者', '需要',
  '哪些', '哪个', '怎么', '为什', '什么情', '之后', '相关', '出现', '存在',
])

// 数量/时间/阈值型问句触发词: 命中则提升含数字/单位/时间表达的 unit 分数。
const QUANTITY_HINT = /多少|多久|阈值|几|什么情况|何时|多长|频率|间隔|剂量|范围/

const CLEAN_STOP2 = new Set(['哪个', '哪些', '什么', '怎么', '如何', '是否', '可以', '进行', '以及', '这个', '那个', '为什', '之后'])

// 数字 + 单位 / 时间表达(用于高亮 + 打分)
export const NUMERIC_UNIT_RE =
  /(\d[\d.,]*\s?(?:kPa|mmHg|mg\/kg|mg·kg|mg|mL|ml|cm|mm³|mm3|mm|kg|g|IU|U|个月|周|年|月|日|次|岁|%|‰|d)|\d{1,4}(?:\s?[~\-－～]\s?\d{1,4})?(?:\s?(?:个月|年|月|次|周|岁|d|kPa|mg|mm))?|每\s?\d+\s?(?:年|月|周|次|个月|日)|\d{2,})/g

/** 展示层清理: 移除残缺 img / 孤立 html 片段(如 jpg" alt="..." width="38%" />), 不改原始 content。 */
export function sanitizePreview(raw: string): string {
  if (!raw) return ''
  let s = raw
  // 完整 img/table/div
  s = s.replace(/<img[^>]*>/gi, ' ')
  s = s.replace(/<table[\s\S]*?<\/table>/gi, ' [表格] ')
  s = s.replace(/<\/?(?:div|span|p|br|figure|figcaption)[^>]*>/gi, ' ')
  // 残缺 img 片段: 从被截断的属性起点(可能以 alt/width/src/height/文件后缀开头)吃到结尾 >
  s = s.replace(/[^\s<>"']*\.(?:jpg|jpeg|png|gif|webp|bmp)"?[^>]*\/?>/gi, ' ')
  s = s.replace(/(?:alt|width|height|src|style|class)\s*=\s*"[^"]*"\s*/gi, ' ')
  // 孤立后缀引号残片: jpg"  png"  webp"
  s = s.replace(/\b(?:jpg|jpeg|png|gif|webp|bmp)"/gi, ' ')
  // 残余孤立标签符号
  s = s.replace(/\/?>/g, ' ')
  s = s.replace(/<\/?[a-z][^>]*>/gi, ' ')
  s = s.replace(/[ \t]+/g, ' ').replace(/\n{3,}/g, '\n\n')
  return s.trim()
}

/** unit 分段: 优先 numbered item, 其次段落, 最后句子。 */
export function segmentUnits(text: string): EvidenceUnit[] {
  if (!text) return []
  const numbered = segmentNumbered(text)
  if (numbered.length >= 2) return numbered
  const paras = segmentByRegex(text, /\n{2,}/g)
  if (paras.length >= 2) return paras
  const sents = segmentSentences(text)
  if (sents.length >= 1) return sents
  return [{ text: text.trim(), start: 0, end: text.length }]
}

function segmentNumbered(text: string): EvidenceUnit[] {
  const re = /(^|\n)\s*(?:\d{1,3}|[A-Za-z])[.、．)]\s+/g
  const starts: number[] = []
  let m: RegExpExecArray | null
  while ((m = re.exec(text)) !== null) {
    // marker 起点(跳过前导换行)
    const idx = m[0].startsWith('\n') ? m.index + 1 : m.index
    starts.push(idx)
  }
  if (starts.length < 2) return []
  const units: EvidenceUnit[] = []
  for (let i = 0; i < starts.length; i++) {
    const s = starts[i]
    const e = i + 1 < starts.length ? starts[i + 1] : text.length
    const body = text.slice(s, e).trim()
    if (body) units.push({ text: body, start: s, end: e })
  }
  return units
}

function segmentByRegex(text: string, re: RegExp): EvidenceUnit[] {
  const units: EvidenceUnit[] = []
  let last = 0
  let m: RegExpExecArray | null
  const r = new RegExp(re.source, 'g')
  while ((m = r.exec(text)) !== null) {
    const seg = text.slice(last, m.index).trim()
    if (seg) units.push({ text: seg, start: last, end: m.index })
    last = m.index + m[0].length
  }
  const tail = text.slice(last).trim()
  if (tail) units.push({ text: tail, start: last, end: text.length })
  return units
}

function segmentSentences(text: string): EvidenceUnit[] {
  const units: EvidenceUnit[] = []
  const re = /[^。！？!?；;\n]+[。！？!?；;]?/g
  let m: RegExpExecArray | null
  while ((m = re.exec(text)) !== null) {
    const seg = m[0].trim()
    if (seg) units.push({ text: seg, start: m.index, end: m.index + m[0].length })
  }
  return units
}

export interface Anchor { term: string; weight: number }

/** query anchors: CJK 2-4gram + ascii 词, 低区分度词降权, 长词/领域词升权。 */
export function extractAnchors(query: string): Anchor[] {
  const cleaned = query.replace(/[？?！!，,。.、；;：:（）()【】\[\]""''《》<>\s]/g, ' ')
  const segs = cleaned.split(/\s+/).filter(Boolean)
  const map = new Map<string, number>()
  const add = (t: string, w: number) => { map.set(t, Math.max(map.get(t) ?? 0, w)) }
  for (const seg of segs) {
    if (/^[a-zA-Z0-9]+$/.test(seg)) {
      if (seg.length >= 2) add(seg, LOW_DISCRIMINATIVE.has(seg) ? 0.3 : (seg.length >= 3 ? 1.6 : 1.0))
      continue
    }
    for (let len = 4; len >= 2; len--) {
      for (let i = 0; i + len <= seg.length; i++) {
        const g = seg.slice(i, i + len)
        if (len === 2 && CLEAN_STOP2.has(g)) continue
        let w = len >= 3 ? 1.5 : 0.9
        if (LOW_DISCRIMINATIVE.has(g)) w = 0.3
        add(g, w)
      }
    }
  }
  return [...map.entries()].map(([term, weight]) => ({ term, weight })).sort((a, b) => b.term.length - a.term.length)
}

function scoreUnit(unit: string, anchors: Anchor[], quantityQuery: boolean): { score: number; matched: string[] } {
  if (!unit) return { score: 0, matched: [] }
  const matched: string[] = []
  const taken = new Array(unit.length).fill(false)
  let overlap = 0
  let longest = 0
  for (const a of anchors) {
    let from = 0
    let idx: number
    let hit = false
    while ((idx = unit.indexOf(a.term, from)) !== -1) {
      let clash = false
      for (let k = idx; k < idx + a.term.length; k++) if (taken[k]) { clash = true; break }
      if (!clash) {
        for (let k = idx; k < idx + a.term.length; k++) taken[k] = true
        overlap += a.weight
        longest = Math.max(longest, a.term.length * a.weight)
        hit = true
      }
      from = idx + a.term.length
    }
    if (hit) matched.push(a.term)
  }
  let score = overlap + longest * 0.5
  // 数量/时间/阈值型问句: 含数字单位表达的 unit 加分
  if (quantityQuery && NUMERIC_UNIT_RE.test(unit)) score += 2.0
  NUMERIC_UNIT_RE.lastIndex = 0
  // 轻度长度归一, 抑制超长 unit 靠堆词取胜
  const lenNorm = 1 + Math.max(0, unit.length - 160) / 400
  return { score: score / lenNorm, matched }
}

/**
 * 在单个 chunk(sanitized)内定位最高分 evidence span。相邻高分 unit 允许扩展 1~2 个。
 * 找不到可信 span 才 fallback 到 chunk 头部, 并标记 spanFallback=true。
 */
export function selectEvidenceSpan(rawContent: string, query: string, chunkId?: string): EvidenceSpan | null {
  const content = sanitizePreview(rawContent)
  if (!content) return null
  const anchors = extractAnchors(query)
  const units = segmentUnits(content)
  if (!units.length) return null
  const quantityQuery = QUANTITY_HINT.test(query)

  const scored = units.map(u => ({ u, ...scoreUnit(u.text, anchors, quantityQuery) }))
  let bestIdx = 0
  for (let i = 1; i < scored.length; i++) if (scored[i].score > scored[bestIdx].score) bestIdx = i
  const best = scored[bestIdx]

  if (best.score <= 0.001) {
    const head = units[0]
    return {
      text: head.text.slice(0, 260), startOffset: head.start, endOffset: Math.min(head.end, head.start + 260),
      unitStart: 0, unitEnd: 0, matchedTerms: [], sourceChunkId: chunkId, spanFallback: true, score: 0,
    }
  }

  // 相邻扩展: 后/前相邻 unit 分数 >= best*0.5 则纳入(最多扩 2 个)
  let lo = bestIdx, hi = bestIdx
  const matched = new Set(best.matched)
  const thr = best.score * 0.5
  for (let step = 0; step < 2; step++) {
    const nextHi = hi + 1, nextLo = lo - 1
    const hiScore = nextHi < scored.length ? scored[nextHi].score : -1
    const loScore = nextLo >= 0 ? scored[nextLo].score : -1
    if (hiScore >= thr && hiScore >= loScore) { hi = nextHi; scored[nextHi].matched.forEach(t => matched.add(t)) }
    else if (loScore >= thr) { lo = nextLo; scored[nextLo].matched.forEach(t => matched.add(t)) }
    else break
  }

  const startOffset = units[lo].start
  const endOffset = units[hi].end
  return {
    text: content.slice(startOffset, endOffset).trim(),
    startOffset, endOffset, unitStart: lo, unitEnd: hi,
    matchedTerms: [...matched], sourceChunkId: chunkId, spanFallback: false, score: best.score,
  }
}

/** 高亮 span 内 query anchors + 数字/单位/时间表达。返回 HTML(已转义)。 */
export function highlightSpan(spanText: string, query: string): string {
  if (!spanText) return ''
  const anchors = extractAnchors(query).filter(a => a.weight >= 0.9).map(a => a.term)
  const taken = new Array(spanText.length).fill(false)
  const ranges: Array<[number, number, string]> = []
  const claim = (idx: number, len: number, cls: string) => {
    for (let k = idx; k < idx + len; k++) if (taken[k]) return false
    for (let k = idx; k < idx + len; k++) taken[k] = true
    ranges.push([idx, idx + len, cls]); return true
  }
  // 数字/单位/时间优先(强调 evidence 数值)
  let m: RegExpExecArray | null
  const nr = new RegExp(NUMERIC_UNIT_RE.source, 'g')
  while ((m = nr.exec(spanText)) !== null) { if (m[0].trim()) claim(m.index, m[0].length, 'hl-num') }
  // anchors(最长优先)
  for (const term of anchors.sort((a, b) => b.length - a.length)) {
    let from = 0, idx: number
    while ((idx = spanText.indexOf(term, from)) !== -1) { claim(idx, term.length, 'hl'); from = idx + term.length }
  }
  if (!ranges.length) return escapeHtml(spanText)
  ranges.sort((a, b) => a[0] - b[0])
  let out = '', pos = 0
  for (const [s, e, cls] of ranges) {
    if (s < pos) continue
    out += escapeHtml(spanText.slice(pos, s)) + `<mark class="${cls}">` + escapeHtml(spanText.slice(s, e)) + '</mark>'
    pos = e
  }
  return out + escapeHtml(spanText.slice(pos))
}

function escapeHtml(s: string): string {
  return s.replace(/&/g, '&amp;').replace(/</g, '&lt;').replace(/>/g, '&gt;')
}
