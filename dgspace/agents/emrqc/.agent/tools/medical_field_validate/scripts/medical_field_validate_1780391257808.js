#!/usr/bin/env node
'use strict';

const fs = require('fs');
const TOOL_CODE = 'medical_field_validate';

// ── 工具函数 ──────────────────────────────────
function isRecord(v) { return Boolean(v && typeof v === 'object' && !Array.isArray(v)); }
function redactText(v) { return String(v ?? '').replace(/\b\d{17}[\dXx]\b/g, '<身份证号>').replace(/\b\d{15}\b/g, '<身份证号>').replace(/\b1[3-9]\d{9}\b/g, '<手机号>').replace(/(?:电话|手机|联系方式)([:：]?)\s*[\d\-+() ]{7,}/g, '联系方式$1<电话>').replace(/(?:住院号|病案号|门诊号|患者ID|身份证号)([:：]?)\s*[A-Za-z0-9\-]{4,}/g, s => s.replace(/[A-Za-z0-9\-]{4,}$/, '<编号>')).replace(/(?:地址|住址|家庭住址)([:：]?)\s*[^\n，。；;]{6,}/g, '地址$1<地址>'); }
function normalizeFields(fields) {
  if (Array.isArray(fields)) return fields.map((f, i) => !isRecord(f) ? { name: `field_${i + 1}`, value: String(f ?? ''), path: `fields[${i}]` } : { ...f, name: f.name || f.fieldName || f.label || f.title || `field_${i + 1}`, value: f.value ?? f.text ?? f.content ?? '', path: f.path || `fields[${i}]` });
  if (isRecord(fields)) return Object.entries(fields).map(([k, v]) => ({ name: k, value: v, path: `fields.${k}` }));
  return [];
}
function getFieldValue(fields, aliases) {
  const list = normalizeFields(fields);
  for (const a of aliases) { const e = list.find(f => String(f.name).trim() === a); if (e) return String(e.value ?? '').trim(); }
  for (const a of aliases) { const p = list.find(f => String(f.name).includes(a)); if (p) return String(p.value ?? '').trim(); }
  return '';
}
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

// ── 核心逻辑: 字段校验 ──────────────────────────
function validateFields(input) {
  const fields = normalizeFields(input.fields);
  const rules = loadJsonMaybe(input.rules ?? input.rulesPath, []);
  const ruleList = Array.isArray(rules) ? rules : rules.rules || [];
  const validators = Array.isArray(input.validators) ? [...input.validators] : [];
  for (const name of input.requiredFields || []) validators.push({ field: name, required: true });
  for (const rule of ruleList) {
    if (rule && /内容完整性|完整/.test(String(rule.attribute || rule.ruleText || '')) && rule.field1)
      validators.push({ field: rule.field1, required: true, ruleId: rule.ruleId, message: rule.message });
  }
  const findings = [];
  for (const validator of validators) {
    const fieldName = String(validator.field || validator.name || '');
    const value = getFieldValue(fields, [fieldName]);
    const empty = value === ''; let failed = false, reason = '';
    if (validator.required && empty) { failed = true; reason = '必填字段为空'; }
    if (!failed && validator.pattern && value && !(new RegExp(validator.pattern).test(value))) { failed = true; reason = `字段值不符合格式 ${validator.pattern}`; }
    if (!failed && Array.isArray(validator.enum) && value && !validator.enum.includes(value)) { failed = true; reason = '字段值不在允许枚举内'; }
    const numeric = Number(value);
    if (!failed && value && Number.isFinite(numeric)) {
      if (validator.min !== undefined && numeric < Number(validator.min)) { failed = true; reason = `字段值小于最小值 ${validator.min}`; }
      if (validator.max !== undefined && numeric > Number(validator.max)) { failed = true; reason = `字段值大于最大值 ${validator.max}`; }
    }
    if (failed) findings.push({ title: validator.message || `${fieldName}校验未通过`, documentType: input.documentType || null, field: fieldName, ruleId: validator.ruleId || null, ruleSource: validator.source || 'field_validate', evidence: { path: `fields.${fieldName}`, snippet: redactText(value) }, judgeReason: reason, suggestion: validator.suggestion || `请补充或修正"${fieldName}"。`, confidence: 0.96, reviewRequired: false, severity: validator.severity || 'medium' });
  }
  return { checkedCount: validators.length, findings };
}

(async () => {
  const input = await loadInput();
  const result = validateFields(input);
  process.stdout.write(JSON.stringify({ success: true, toolCode: TOOL_CODE, result }, null, 2));
})().catch(e => { process.stdout.write(JSON.stringify({ success: false, toolCode: TOOL_CODE, error: e?.message || String(e) }, null, 2)); process.exitCode = 1; });