/** 按 speaker id 生成稳定的头像 fallback 配色（无 avatarUrl 时区分五席） */
export function speakerAvatarFallbackStyle(speaker: string): {
  background: string
  color: string
} {
  const palette = [
    { background: "linear-gradient(135deg, #dbeafe, #93c5fd)", color: "#1d4ed8" },
    { background: "linear-gradient(135deg, #d1fae5, #6ee7b7)", color: "#047857" },
    { background: "linear-gradient(135deg, #fef3c7, #fcd34d)", color: "#b45309" },
    { background: "linear-gradient(135deg, #fce7f3, #f9a8d4)", color: "#be185d" },
    { background: "linear-gradient(135deg, #e0f2fe, #7dd3fc)", color: "#0369a1" },
  ]
  let hash = 0
  for (const ch of speaker) hash = (hash * 31 + ch.charCodeAt(0)) >>> 0
  return palette[hash % palette.length]
}
