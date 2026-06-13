/**
 * WiNEX Portal 登录加密工具。
 * 与 Portal 前端加密逻辑保持一致：
 * - 用户名加密：trim → AES-ECB 加密
 * - 密码加密：反转 → Base64 编码 → AES-ECB 加密
 * 密钥：A991B63F50D4F70E（与 Portal encryption.ts 一致）
 */
import CryptoJS from 'crypto-js'

const AES_KEY = CryptoJS.enc.Utf8.parse('A991B63F50D4F70E')

/** 加密用户名（与 Portal 的 ke 函数一致）：trim → AES-ECB(PKCS7) */
export function encryptUsername(raw: string): string {
  return CryptoJS.AES.encrypt(raw.trim(), AES_KEY, {
    mode: CryptoJS.mode.ECB,
    padding: CryptoJS.pad.Pkcs7,
  }).toString()
}

/** 加密密码（与 Portal 的 Dt 函数一致）：反转 → Base64 → AES-ECB(PKCS7) */
export function encryptPassword(raw: string): string {
  const reversed = raw.split('').reverse().join('')
  const base64 = CryptoJS.enc.Base64.stringify(CryptoJS.enc.Utf8.parse(reversed))
  return CryptoJS.AES.encrypt(base64, AES_KEY, {
    mode: CryptoJS.mode.ECB,
    padding: CryptoJS.pad.Pkcs7,
  }).toString()
}
