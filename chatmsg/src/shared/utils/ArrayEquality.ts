/** 浅比较数组是否一致 */
export const ArrayEquality = {
  shallow<T>(a: readonly T[], b: readonly T[]): boolean {
    if (a.length !== b.length) return false
    for (let i = 0; i < a.length; i++) {
      if (a[i] !== b[i]) return false
    }
    return true
  },
  equals<T>(a: readonly T[], b: readonly T[]): boolean {
    return ArrayEquality.shallow(a, b)
  },
}
