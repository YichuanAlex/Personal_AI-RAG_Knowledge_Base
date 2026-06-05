#!/usr/bin/env node
'use strict';

const fs = require('fs');
const TOOL_CODE = 'medical_cross_doc_compare';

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
function getComparableValue(doc, key) {
  const aliases = { diagnosis: ['诊断', '初步诊断', '入院诊断', '出院诊断', '主要诊断'], admissionTime: ['入院时间', '入院日期'], dischargeTime: ['出院时间', '出院日期'], patientName: ['姓名', '患者姓名'], recordNo: ['病案号', '住院号', '门诊号'] }[key] || [key];
  return getFieldValue(doc.fields, aliases);
}

// ── 输入加载 ──────────────────────────────────
function readStdin() { return new Promise(r => { if (process.stdin.isTTY) return r(''); let d = ''; process.stdin.setEncoding('utf8'); process.stdin.on('data', c => d += c); process.stdin.on('end', () => r(d)); }); }
async function loadInput() {
  const stdin = (await readStdin()).trim(); const arg = process.argv.slice(2).join(' ').trim(); const raw = stdin || arg || '{}';
  let p; try { p = JSON.parse(raw); } catch { p = fs.existsSync(raw) ? { filePath: raw } : { text: raw }; }
  if (isRecord(p.testInput)) return p.testInput; if (isRecord(p.params)) return p.params;
  if (isRecord(p.input)) return p.input; if (isRecord(p.arguments)) return p.arguments; return p;
}

// ── 核心逻辑: 跨文书比较 ──────────────────────────
function compareDocuments(input) {
  const documents = Array.isArray(input.documents) ? input.documents : [];
  const comparisons = Array.isArray(input.comparisons) ? input.comparisons : [];
  if (comparisons.length === 0) {
    const keys = input.keys || ['diagnosis', 'admissionTime', 'dischargeTime'];
    for (const key of keys)
      for (let i = 0; i < documents.length; i++)
        for (let j = i + 1; j < documents.length; j++)
          comparisons.push({ key, left: { index: i, documentType: documents[i].documentType }, right: { index: j, documentType: documents[j].documentType }, operator: 'equals_when_both_present' });
  }
  const findings = [];
  for (const cmp of comparisons) {
    const leftDoc = documents[cmp.left?.index ?? documents.findIndex(d => d.documentType === cmp.left?.documentType)];
    const rightDoc = documents[cmp.right?.index ?? documents.findIndex(d => d.documentType === cmp.right?.documentType)];
    if (!leftDoc || !rightDoc) continue;
    const leftValue = cmp.left?.value ?? getComparableValue(leftDoc, cmp.left?.field || cmp.key);
    const rightValue = cmp.right?.value ?? getComparableValue(rightDoc, cmp.right?.field || cmp.key);
    if (!leftValue || !rightValue) continue;
    const operator = cmp.operator || 'equals_when_both_present';
    let failed = operator === 'contains' ? !String(leftValue).includes(String(rightValue)) && !String(rightValue).includes(String(leftValue)) : String(leftValue).trim() !== String(rightValue).trim();
    if (failed) findings.push({ title: cmp.message || `${cmp.key || '字段'}跨文书不一致`, documentType: 'CROSS_DOCUMENT', field: cmp.key || cmp.left?.field || null, ruleId: cmp.ruleId || null, ruleSource: cmp.source || 'cross_doc_compare', evidence: { left: { documentType: leftDoc.documentType, snippet: redactText(leftValue) }, right: { documentType: rightDoc.documentType, snippet: redactText(rightValue) } }, judgeReason: '两份文书字段值不一致。', suggestion: '请核对相关文书并保持事实一致。', confidence: 0.9, reviewRequired: true, severity: cmp.severity || 'medium' });
  }
  return { comparedCount: comparisons.length, findings };
}

(async () => {
  const input = await loadInput();
  const result = compareDocuments(input);
  process.stdout.write(JSON.stringify({ success: true, toolCode: TOOL_CODE, result }, null, 2));
})().catch(e => { process.stdout.write(JSON.stringify({ success: false, toolCode: TOOL_CODE, error: e?.message || String(e) }, null, 2)); process.exitCode = 1; });