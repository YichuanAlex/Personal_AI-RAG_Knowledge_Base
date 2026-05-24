import z from "zod"
import { fillRandomValues } from "./secureRandom"

const prefixes = {
  session: "ses",
  message: "msg",
  permission: "per",
  user: "usr",
  part: "prt",
  pty: "pty",
} as const

const LENGTH = 26

type Prefix = keyof typeof prefixes

export class Identifier {
  private static lastTimestamp = 0
  private static counter = 0

  static schema(prefix: Prefix) {
    return z.string().startsWith(prefixes[prefix])
  }

  static ascending(prefix: Prefix, given?: string): string {
    return Identifier.generateID(prefix, false, given)
  }

  static descending(prefix: Prefix, given?: string): string {
    return Identifier.generateID(prefix, true, given)
  }

  private static generateID(prefix: Prefix, descending: boolean, given?: string): string {
    if (!given) {
      return Identifier.create(prefix, descending)
    }

    if (!given.startsWith(prefixes[prefix])) {
      throw new Error(`ID ${given} does not start with ${prefixes[prefix]}`)
    }

    return given
  }

  private static create(prefix: Prefix, descending: boolean, timestamp?: number): string {
    const currentTimestamp = timestamp ?? Date.now()

    if (currentTimestamp !== Identifier.lastTimestamp) {
      Identifier.lastTimestamp = currentTimestamp
      Identifier.counter = 0
    }

    Identifier.counter += 1

    let now = BigInt(currentTimestamp) * BigInt(0x1000) + BigInt(Identifier.counter)

    if (descending) {
      now = ~now
    }

    const timeBytes = new Uint8Array(6)
    for (let i = 0; i < 6; i += 1) {
      timeBytes[i] = Number((now >> BigInt(40 - 8 * i)) & BigInt(0xff))
    }

    return prefixes[prefix] + "_" + Identifier.bytesToHex(timeBytes) + Identifier.randomBase62(LENGTH - 12)
  }

  private static bytesToHex(bytes: Uint8Array): string {
    let hex = ""
    for (let i = 0; i < bytes.length; i += 1) {
      hex += bytes[i].toString(16).padStart(2, "0")
    }
    return hex
  }

  private static randomBase62(length: number): string {
    const chars = "0123456789ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz"
    const bytes = Identifier.getRandomBytes(length)
    let result = ""
    for (let i = 0; i < length; i += 1) {
      result += chars[bytes[i] % 62]
    }
    return result
  }

  private static getRandomBytes(length: number): Uint8Array {
    const bytes = new Uint8Array(length)
    fillRandomValues(bytes)
    return bytes
  }
}
