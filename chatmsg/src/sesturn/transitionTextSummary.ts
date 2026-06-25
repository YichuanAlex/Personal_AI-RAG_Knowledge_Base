const TRIVIAL_GREETING_RE = /^你好[！!]?\s*$/

export function normalizeTransitionSingleLine(text: string): string {
  return text.replace(/\s+/g, " ").trim()
}

function splitSentences(text: string): string[] {
  const normalized = text.trim()
  if (!normalized) return []
  const parts: string[] = []
  let buf = ""
  for (const ch of normalized) {
    buf += ch
    if (/[。！？!?]/.test(ch)) {
      const sentence = buf.trim()
      if (sentence) parts.push(sentence)
      buf = ""
    }
  }
  const tail = buf.trim()
  if (tail) parts.push(tail)
  return parts.length ? parts : [normalized]
}

function isTrivialGreeting(sentence: string): boolean {
  return TRIVIAL_GREETING_RE.test(normalizeTransitionSingleLine(sentence))
}

/** 过渡正文首屏摘要：跳过纯寒暄句，过长时截断 */
export function extractTransitionSummary(text: string, maxLen = 80): string {
  const firstBlock = text.split(/\n\s*\n/).map((b) => b.trim()).find(Boolean) ?? text
  const sentences = splitSentences(firstBlock)
  const picked = sentences.find((s) => !isTrivialGreeting(s)) ?? sentences[0] ?? firstBlock
  const line = normalizeTransitionSingleLine(picked)
  if (line.length <= maxLen) return line
  return `${line.slice(0, maxLen)}…`
}

export function transitionTextHasMultipleBlocks(text: string): boolean {
  return /\n\s*\n/.test(text)
}

/** 仅多段落过渡文可展开；单段长文仍折叠为摘要 */
export function transitionTextIsExpandable(text: string): boolean {
  return transitionTextHasMultipleBlocks(text)
}
