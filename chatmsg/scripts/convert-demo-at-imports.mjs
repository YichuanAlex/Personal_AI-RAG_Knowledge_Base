/**
 * Fix @/ imports in demo/ directory to relative paths
 * Same logic as convert-at-imports.mjs but for demo files
 */
import fs from "node:fs"
import path from "node:path"

const ROOT = path.resolve(process.argv[1], "../..")
const SRC_ROOT = path.join(ROOT, "src")

function walkFiles(dir, exts) {
  const results = []
  for (const entry of fs.readdirSync(dir, { withFileTypes: true })) {
    const full = path.join(dir, entry.name)
    if (entry.isDirectory()) {
      results.push(...walkFiles(full, exts))
    } else if (exts.some(e => entry.name.endsWith(e))) {
      results.push(full)
    }
  }
  return results
}

const files = walkFiles(path.join(ROOT, "demo"), [".ts", ".vue"])
let totalReplacements = 0

for (const filePath of files) {
  const content = fs.readFileSync(filePath, "utf-8")
  const lines = content.split("\n")
  const fileDir = path.dirname(filePath)

  let changed = false
  const newLines = lines.map((line, idx) => {
    const match = line.match(/(from\s+["']|import\s+["'])(@\/[^"']+)["']/g)
    if (!match) return line

    let newLine = line
    for (const m of match) {
      const pathMatch = m.match(/@\/([^"']+)/)
      if (!pathMatch) continue

      const targetPath = pathMatch[1]
      const targetAbs = path.resolve(SRC_ROOT, targetPath)
      let relPath = path.relative(fileDir, targetAbs).replace(/\\/g, "/")
      if (!relPath.startsWith(".")) {
        relPath = "./" + relPath
      }

      const old = "@/" + targetPath
      newLine = newLine.replace(old, relPath)
      changed = true
      totalReplacements++
    }
    return newLine
  })

  if (changed) {
    fs.writeFileSync(filePath, newLines.join("\n"), "utf-8")
    console.log(`✓ ${path.relative(ROOT, filePath)}`)
  }
}

console.log(`\nDone. Total replacements: ${totalReplacements}`)