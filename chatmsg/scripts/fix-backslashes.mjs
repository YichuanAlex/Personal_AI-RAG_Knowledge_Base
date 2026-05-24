/**
 * Fix backslashes in import paths → forward slashes
 * Windows path.relative() outputs \ but JS imports require /
 */
import fs from "node:fs"
import path from "node:path"

const SRC_ROOT = path.resolve(process.argv[1], "../../src")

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

const files = walkFiles(SRC_ROOT, [".ts", ".vue"])
let fixed = 0

for (const filePath of files) {
  const content = fs.readFileSync(filePath, "utf-8")
  // Replace backslashes inside import/from strings only
  // Match: from "..\xxx\yyy" or from ".\xxx" → forward slashes
  const newContent = content.replace(
    /(from\s+["']|import\s+["'])([^"']*\\[^"']*)(["'])/g,
    (match, prefix, pathStr, suffix) => {
      const fixedPath = pathStr.replace(/\\/g, "/")
      return prefix + fixedPath + suffix
    }
  )
  if (newContent !== content) {
    fs.writeFileSync(filePath, newContent, "utf-8")
    fixed++
    console.log(`✓ ${path.relative(SRC_ROOT, filePath)}`)
  }
}

console.log(`\nFixed ${fixed} files`)