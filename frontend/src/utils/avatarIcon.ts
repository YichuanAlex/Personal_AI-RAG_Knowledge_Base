const AVATAR_GRADIENTS = [
  'linear-gradient(135deg, #2d5afa, #6ea4ff)',
  'linear-gradient(135deg, #00ab44, #45d46a)',
  'linear-gradient(135deg, #ff8c00, #ffb357)',
  'linear-gradient(135deg, #7c4dff, #a78bfa)',
]

export const AVATAR_ACCEPT = 'image/png,image/jpeg,image/jpg,image/webp,image/svg+xml,.png,.jpg,.jpeg,.webp,.svg'
export const AVATAR_MAX_BYTES = 2 * 1024 * 1024
export const AVATAR_FORMAT_LABELS = ['PNG', 'JPG', 'WebP', 'SVG'] as const

export function resolveAvatarDisplayUrl(url?: string | null): string {
  const trimmed = url?.trim() || ''
  if (!trimmed) return ''
  if (trimmed.startsWith('data:')) return trimmed
  if (trimmed.startsWith('/')) return trimmed
  if (trimmed.startsWith('http://') || trimmed.startsWith('https://')) return trimmed
  return trimmed
}

export function buildLetterAvatarStyle(seed: string): Record<string, string> {
  const hash = (seed || 'A').split('').reduce((sum, char) => sum + char.charCodeAt(0), 0)
  return { background: AVATAR_GRADIENTS[hash % AVATAR_GRADIENTS.length] }
}

export function avatarInitialFromName(instanceName?: string | null, avatarCode?: string | null): string {
  const source = instanceName || avatarCode || 'A'
  return source.slice(0, 1).toUpperCase()
}

export function validateAvatarFile(file: File): string | null {
  const allowed = ['image/png', 'image/jpeg', 'image/jpg', 'image/webp', 'image/svg+xml']
  if (!allowed.includes(file.type) && !file.name.match(/\.(png|jpe?g|webp|svg)$/i)) {
    return '仅支持 PNG、JPG、WebP、SVG 格式'
  }
  if (file.size > AVATAR_MAX_BYTES) {
    return '图片大小不能超过 2MB'
  }
  return null
}
