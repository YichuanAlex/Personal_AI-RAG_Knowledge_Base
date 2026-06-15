import { inject } from "vue"
import { turnProcessPartErrorKey } from "./turnProcessPartErrorContext"

export function injectProcessPartErrors() {
  return inject(turnProcessPartErrorKey, null)
}
