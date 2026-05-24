import { Encode } from "agt-util/Encode"

export class Base64 {
  static decode(value: string | undefined): string | undefined {
    if (value === undefined) return
    try {
      return Encode.base64Decode(value)
    } catch {
      return
    }
  }
}
