#!/usr/bin/env node
'use strict';

const fs = require('fs');
const TOOL_CODE = 'medical_knowledge_lookup';

// ── 工具函数 ──────────────────────────────────
function isRecord(v) { return Boolean(v && typeof v === 'object' && !Array.isArray(v)); }
function loadJsonMaybe(value, fallback) {
  if (Array.isArray(value) || isRecord(value)) return value;
  if (typeof value === 'string' && value.trim()) {
    if (fs.existsSync(value)) return JSON.parse(fs.readFileSync(value, 'utf8'));
    try { return JSON.parse(value); } catch { return fallback; }
  }
  return fallback;
}

// ── 输入加载 ──────────────────────────────────
function readStdin() { return new Promise(r => { if (process.stdin.isTTY) return r(''); let d = ''; process.stdin.setEncoding('utf8'); process.stdin.on('data', c => d += c); process.stdin.on('end', () => r(d)); }); }
async function loadInput() {
  const stdin = (await readStdin()).trim(); const arg = process.argv.slice(2).join(' ').trim(); const raw = stdin || arg || '{}';
  let p; try { p = JSON.parse(raw); } catch { p = fs.existsSync(raw) ? { filePath: raw } : { text: raw }; }
  if (isRecord(p.testInput)) return p.testInput; if (isRecord(p.params)) return p.params;
  if (isRecord(p.input)) return p.input; if (isRecord(p.arguments)) return p.arguments; return p;
}

// ── 核心逻辑: 知识查询 ──────────────────────────
function lookupKnowledge(input) {
  const knowledge = loadJsonMaybe(input.knowledge ?? input.knowledgePath, []);
  const items = Array.isArray(knowledge) ? knowledge : Object.entries(knowledge).map(([k, v]) => ({ key: k, value: v }));
  const terms = [].concat(input.terms || []).concat(input.query ? [input.query] : []).map(s => String(s).toLowerCase()).filter(Boolean);
  const matches = items.filter(item => { const haystack = JSON.stringify(item).toLowerCase(); return terms.some(t => haystack.includes(t)); });
  return { query: input.query || terms.join(' '), matchedCount: matches.length, matches: matches.slice(0, Number(input.limit || 20)), source: input.knowledgePath ? 'local_file' : 'inline' };
}

(async () => {
  const input = await loadInput();
  const result = lookupKnowledge(input);
  process.stdout.write(JSON.stringify({ success: true, toolCode: TOOL_CODE, result }, null, 2));
})().catch(e => { process.stdout.write(JSON.stringify({ success: false, toolCode: TOOL_CODE, error: e?.message || String(e) }, null, 2)); process.exitCode = 1; });