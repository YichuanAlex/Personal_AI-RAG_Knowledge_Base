#!/usr/bin/env node
'use strict';

const fs = require('fs');
const TOOL_CODE = 'medical_rule_match';

const DOCUMENT_TYPES = {
  ADMISSION_RECORD: '入院记录', FIRST_COURSE_RECORD: '首次病程记录', DISCHARGE_RECORD: '出院记录',
  MEDICAL_RECORD_HOME: '病案首页', CONSULTATION_RECORD: '会诊意见记录', EXAM_REPORT: '检查/影像报告',
};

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
function documentTypeMatches(rule, documentType) {
  if (!documentType) return true;
  const values = [rule.documentType, rule.primaryDocument, rule.secondaryDocument, rule.sourceDocument].filter(Boolean).join(' ');
  if (values.includes(documentType)) return true;
  const cn = DOCUMENT_TYPES[documentType];
  return cn ? values.includes(cn.replace('检查/影像报告', '检查')) || values.includes(cn) : false;
}

// ── 输入加载 ──────────────────────────────────
function readStdin() { return new Promise(r => { if (process.stdin.isTTY) return r(''); let d = ''; process.stdin.setEncoding('utf8'); process.stdin.on('data', c => d += c); process.stdin.on('end', () => r(d)); }); }
async function loadInput() {
  const stdin = (await readStdin()).trim(); const arg = process.argv.slice(2).join(' ').trim(); const raw = stdin || arg || '{}';
  let p; try { p = JSON.parse(raw); } catch { p = fs.existsSync(raw) ? { filePath: raw } : { text: raw }; }
  if (isRecord(p.testInput)) return p.testInput; if (isRecord(p.params)) return p.params;
  if (isRecord(p.input)) return p.input; if (isRecord(p.arguments)) return p.arguments; return p;
}

// ── 核心逻辑: 规则匹配 ──────────────────────────
function matchRules(input) {
  const rules = loadJsonMaybe(input.rules ?? input.rulesPath, []);
  const list = Array.isArray(rules) ? rules : rules.rules || [];
  const matched = list.filter(rule => {
    if (!isRecord(rule)) return false;
    if (!documentTypeMatches(rule, input.documentType)) return false;
    if (input.executionMode && rule.executionMode !== input.executionMode) return false;
    if (input.category && rule.category !== input.category) return false;
    if (input.attribute && rule.attribute !== input.attribute) return false;
    if (input.section && ![rule.section1, rule.section2].filter(Boolean).some(x => String(x).includes(input.section))) return false;
    if (input.field && ![rule.field1, rule.field2].filter(Boolean).some(x => String(x).includes(input.field))) return false;
    return true;
  });
  const limit = Number(input.limit || 200);
  return { totalRules: list.length, matchedCount: matched.length, rules: matched.slice(0, limit) };
}

(async () => {
  const input = await loadInput();
  const result = matchRules(input);
  process.stdout.write(JSON.stringify({ success: true, toolCode: TOOL_CODE, result }, null, 2));
})().catch(e => { process.stdout.write(JSON.stringify({ success: false, toolCode: TOOL_CODE, error: e?.message || String(e) }, null, 2)); process.exitCode = 1; });