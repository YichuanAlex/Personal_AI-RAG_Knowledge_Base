/**
 * 编码与摘要工具
 *
 * 提供 URL-safe Base64、Web Crypto 哈希与轻量 FNV-1a 风格 checksum，供前端缓存键与短指纹场景使用。
 *
 * 核心功能：
 * - Base64 编解码（URL 安全字符集）
 * - SHA 等 digest（hash）
 * - 字符串 checksum
 */
export class Encode {
  /**
   * 将 UTF-8 字符串编码为 URL-safe Base64（无 padding）
   *
   * @param value - 明文
   * @returns Base64url 字符串
   */
  static base64Encode(value: string): string {
    const bytes = new TextEncoder().encode(value)
    const binary = Array.from(bytes, (b) => String.fromCharCode(b)).join("")
    return btoa(binary).replace(/\+/g, "-").replace(/\//g, "_").replace(/=/g, "")
  }

  /**
   * 解码 URL-safe Base64 为 UTF-8 字符串
   *
   * @param value - Base64url
   * @returns 明文
   */
  static base64Decode(value: string): string {
    let b64 = value.replace(/-/g, "+").replace(/_/g, "/")
    const pad = b64.length % 4
    if (pad === 1) {
      throw new Error("Invalid base64 length")
    }
    if (pad) {
      b64 += "=".repeat(4 - pad)
    }
    const binary = atob(b64)
    const bytes = Uint8Array.from(binary, (c) => c.charCodeAt(0))
    return new TextDecoder().decode(bytes)
  }

  /**
   * 使用 SubtleCrypto 计算摘要十六进制串
   *
   * @param content - 输入文本
   * @param algorithm - 算法名，默认 SHA-256
   * @returns 小写 hex
   */
  static async hash(content: string, algorithm = "SHA-256"): Promise<string> {
    const encoder = new TextEncoder()
    const data = encoder.encode(content)
    const hashBuffer = await crypto.subtle.digest(algorithm, data)
    const hashArray = Array.from(new Uint8Array(hashBuffer))
    const hashHex = hashArray.map((b) => b.toString(16).padStart(2, "0")).join("")
    return hashHex
  }

  /**
   * 32 位哈希转 36 进制短字符串，用于非密码学指纹
   *
   * @param content - 输入；空串返回 undefined
   * @returns 指纹或 undefined
   */
  static checksum(content: string): string | undefined {
    if (!content) return undefined
    let hash = 0x811c9dc5
    for (let i = 0; i < content.length; i++) {
      hash ^= content.charCodeAt(i)
      hash = Math.imul(hash, 0x01000193)
    }
    return (hash >>> 0).toString(36)
  }
}
