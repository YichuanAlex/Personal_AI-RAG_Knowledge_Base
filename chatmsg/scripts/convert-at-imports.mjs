/**
 * Batch convert @/ imports to relative paths in chatmsg/src
 *
 * Run: node scripts/convert-at-imports.mjs
 */
import fs from "node:fs"
import path from "node:path"

const SRC_ROOT = path.resolve(process.argv[1], "../../src")

// Walk all .ts and .vue files under src/
function walkFiles(dir, exts) {
  const results = []
  for (const entry of fs.readdirSync(dir, { withFileTypes: true })) {
    const full = path.join(dir, entry.name)
    if (entry.isDirectory()) {
      if (entry.name === "embedded") continue // skip embedded session page files
      results.push(...walkFiles(full, exts))
    } else if (exts.some(e => entry.name.endsWith(e))) {
      results.push(full)
    }
  }
  return results
}

const files = walkFiles(SRC_ROOT, [".ts", ".vue"])

let totalReplacements = 0

for (const filePath of files) {
  const content = fs.readFileSync(filePath, "utf-8")
  const lines = content.split("\n")
  const fileDir = path.dirname(filePath)

  let changed = false
  const newLines = lines.map((line, idx) => {
    // Match: from "@/xxx" or from '@/xxx'
    // Also match: import "@/xxx" (dynamic imports)
    const match = line.match(/(from\s+["']|import\s+["'])(@\/[^"']+)["']/g)
    if (!match) return line

    let newLine = line
    for (const m of match) {
      // Extract the @/xxx path
      const pathMatch = m.match(/@\/([^"']+)/)
      if (!pathMatch) continue

      const targetPath = pathMatch[1] // e.g. "session/SessionDataContext"

      // Calculate relative path from this file to src/targetPath
      const targetAbs = path.resolve(SRC_ROOT, targetPath)
      let relPath = path.relative(fileDir, targetAbs)

      // Ensure it starts with ./ or ../
      if (!relPath.startsWith(".")) {
        relPath = "./" + relPath
      }

      // Replace @/xxx with the relative path
      const old = "@/" + targetPath
      newLine = newLine.replace(old, relPath)
      changed = true
      totalReplacements++
    }
    return newLine
  })

  if (changed) {
    fs.writeFileSync(filePath, newLines.join("\n"), "utf-8")
    console.log(`✓ ${path.relative(SRC_ROOT, filePath)} (${totalReplacements} total so far)`)
  }
}

console.log(`\nDone. Total replacements: ${totalReplacements} across ${files.length} files`)