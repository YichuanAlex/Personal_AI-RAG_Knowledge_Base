/**
 * 浏览器 Web Crypto 与 `Math.random` 的兼容层。
 * 非安全上下文、旧 WebView 等环境下 `randomUUID` / `getRandomValues` 可能不可用，统一在此降级。
 */

function browserCrypto(): Crypto | undefined {
  return typeof globalThis !== "undefined" ? (globalThis as { crypto?: Crypto }).crypto : undefined
}

/** 用尽可能安全的随机源填满 buffer（无 Web Crypto 时退回 `Math.random`） */
export function fillRandomValues(target: Uint8Array): void {
  const cc = browserCrypto()
  if (cc && typeof cc.getRandomValues === "function") {
    cc.getRandomValues(target)
    return
  }
  for (let i = 0; i < target.length; i += 1) {
    target[i] = Math.floor(Math.random() * 256)
  }
}

/** 生成 RFC 4122 风格 UUID */
export function randomUUID(): string {
  const cc = browserCrypto()
  if (cc && typeof cc.randomUUID === "function") {
    return cc.randomUUID()
  }
  const bytes = new Uint8Array(16)
  fillRandomValues(bytes)
  bytes[6] = (bytes[6]! & 0x0f) | 0x40
  bytes[8] = (bytes[8]! & 0x3f) | 0x80
  let hex = ""
  for (let i = 0; i < 16; i += 1) {
    hex += bytes[i]!.toString(16).padStart(2, "0")
  }
  return `${hex.slice(0, 8)}-${hex.slice(8, 12)}-${hex.slice(12, 16)}-${hex.slice(16, 20)}-${hex.slice(20, 32)}`
}
