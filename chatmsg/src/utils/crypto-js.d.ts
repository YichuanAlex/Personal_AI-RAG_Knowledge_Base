declare module 'crypto-js' {
  const CryptoJS: {
    enc: {
      Utf8: { parse(str: string): unknown }
      Base64: { stringify(data: unknown): string; parse(str: string): unknown }
    }
    AES: {
      encrypt(message: string, key: unknown, options?: { mode?: unknown; padding?: unknown }): { toString(): string }
      decrypt(ciphertext: string, key: unknown, options?: { mode?: unknown; padding?: unknown }): { toString(encoding?: unknown): string }
    }
    mode: { ECB: unknown }
    pad: { Pkcs7: unknown }
  }
  export default CryptoJS
}
