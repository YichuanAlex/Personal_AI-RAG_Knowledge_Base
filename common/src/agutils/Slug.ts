/**
 * 随机 slug 生成器
 *
 * 从预置形容词与名词词库中各取一项拼接为 `adjective-noun` 形式，用于会话等需要人类可读短标识的场景。
 *
 * 核心功能：
 * - 生成随机 slug（create）
 */
export class Slug {
  private static readonly ADJECTIVES = [
    "brave",
    "calm",
    "clever",
    "cosmic",
    "crisp",
    "curious",
    "eager",
    "gentle",
    "glowing",
    "happy",
    "hidden",
    "jolly",
    "kind",
    "lucky",
    "mighty",
    "misty",
    "neon",
    "nimble",
    "playful",
    "proud",
    "quick",
    "quiet",
    "shiny",
    "silent",
    "stellar",
    "sunny",
    "swift",
    "tidy",
    "witty",
  ] as const

  private static readonly NOUNS = [
    "cabin",
    "cactus",
    "canyon",
    "circuit",
    "comet",
    "eagle",
    "engine",
    "falcon",
    "forest",
    "garden",
    "harbor",
    "island",
    "knight",
    "lagoon",
    "meadow",
    "moon",
    "mountain",
    "nebula",
    "orchid",
    "otter",
    "panda",
    "pixel",
    "planet",
    "river",
    "rocket",
    "sailor",
    "squid",
    "star",
    "tiger",
    "wizard",
    "wolf",
  ] as const

  /**
   * 生成一个新的随机 slug
   *
   * @returns `形容词-名词` 格式字符串
   */
  static create(): string {
    return [
      Slug.ADJECTIVES[Math.floor(Math.random() * Slug.ADJECTIVES.length)],
      Slug.NOUNS[Math.floor(Math.random() * Slug.NOUNS.length)],
    ].join("-")
  }
}
