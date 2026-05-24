/**
 * Fix remaining @/ in inline import() type references and dynamic imports
 *
 * Patterns to fix:
 *   import("@/xxx")          → import("../xxx")
 *   typeof import("@/xxx")   → typeof import("../xxx")
 *   await import("@/xxx")    → await import("../xxx")
 */
import fs from "node:fs"
import path from "node:path"

const SRC_ROOT = path.resolve(process.argv[1], "../../src")
const DEMO_ROOT = path.resolve(process.argv[1], "../../demo")

function walkFiles(dir, exts) {
  const results = []
  for (const entry of fs.readdirSync(dir, { withFileTypes: true })) {
    const full = path.join(dir, entry.name)
    if (entry.isDirectory()) {
      if (entry.name === "embedded") continue
      results.push(...walkFiles(full, exts))
    } else if (exts.some(e => entry.name.endsWith(e))) {
      results.push(full)
    }
  }
  return results
}

function fixFile(filePath, srcRoot) {
  const content = fs.readFileSync(filePath, "utf-8")
  const fileDir = path.dirname(filePath)

  // Replace all import("@/xxx") patterns with relative paths
  const newContent = content.replace(
    /import\(["']@\/([^"']+)["']\)/g,
    (match, targetPath) => {
      const targetAbs = path.resolve(srcRoot, targetPath)
      let relPath = path.relative(fileDir, targetAbs).replace(/\\/g, "/")
      if (!relPath.startsWith(".")) relPath = "./" + relPath
      return `import("${relPath}")`
    }
  )

  if (newContent !== content) {
    fs.writeFileSync(filePath, newContent, "utf-8")
    console.log(`✓ ${path.relative(srcRoot, filePath)}`)
    return true
  }
  return false
}

let fixedCount = 0
const srcFiles = walkFiles(SRC_ROOT, [".ts", ".vue"])
for (const f of srcFiles) {
  if (fixFile(f, SRC_ROOT)) fixedCount++
}

const demoFiles = walkFiles(DEMO_ROOT, [".ts", ".vue"])
for (const f of demoFiles) {
  if (fixFile(f, SRC_ROOT)) fixedCount++
}

console.log(`\nFixed ${fixedCount} files`)