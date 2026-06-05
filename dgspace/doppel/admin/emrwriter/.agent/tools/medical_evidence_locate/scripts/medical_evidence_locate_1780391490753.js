#!/usr/bin/env node
'use strict';

const fs = require('fs');
const TOOL_CODE = 'medical_evidence_locate';

const SECTION_HEADINGS = [
  '主诉', '现病史', '既往史', '个人史', '婚育史', '月经史', '家族史',
  '体格检查', '专科情况', '辅助检查', '初步诊断', '入院诊断', '修正诊断',
  '病例特点', '诊断依据', '鉴别诊断', '诊疗计划', '上级医师意见',
  '入院情况', '诊疗经过', '出院诊断', '出院情况', '出院医嘱',
  '会诊申请', '会诊目的', '会诊意见', '处理建议',
  '检查项目', '检查所见', '影像所见', '报告结论', '检查结论',
];

// ── 工具函数 ──────────────────────────────────
function isRecord(v) { return Boolean(v && typeof v === 'object' && !Array.isArray(v)); }
function decodeXml(v) { return String(v ?? '').replace(/<!\[CDATA\[([\s\S]*?)\]\]>/g, '$1').replace(/&lt;/g, '<').replace(/&gt;/g, '>').replace(/&amp;/g, '&').replace(/&quot;/g, '"').replace(/&apos;/g, "'"); }
function stripTags(v) { return decodeXml(v).replace(/<br\s*\/?>/gi, '\n').replace(/<\/p\s*>/gi, '\n').replace(/<[^>]+>/g, '').replace(/\r\n/g, '\n').replace(/[ \t]+\n/g, '\n').replace(/\n{3,}/g, '\n\n').trim(); }
function redactText(v) { return String(v ?? '').replace(/\b\d{17}[\dXx]\b/g, '<身份证号>').replace(/\b\d{15}\b/g, '<身份证号>').replace(/\b1[3-9]\d{9}\b/g, '<手机号>').replace(/(?:电话|手机|联系方式)([:：]?)\s*[\d\-+() ]{7,}/g, '联系方式$1<电话>').replace(/(?:住院号|病案号|门诊号|患者ID|身份证号)([:：]?)\s*[A-Za-z0-9\-]{4,}/g, s => s.replace(/[A-Za-z0-9\-]{4,}$/, '<编号>')).replace(/(?:地址|住址|家庭住址)([:：]?)\s*[^\n，。；;]{6,}/g, '地址$1<地址>'); }
function redactFieldValue(name, v) { if (/姓名|患者姓名/.test(String(name))) return '<姓名>'; if (/身份证/.test(String(name))) return '<身份证号>'; if (/电话|手机|联系方式/.test(String(name))) return '<电话>'; if (/地址|住址/.test(String(name))) return '<地址>'; if (/住院号|病案号|门诊号|患者ID/.test(String(name))) return '<编号>'; return redactText(v); }
function redactAttrs(a) { const n = {}; for (const [k, v] of Object.entries(a || {})) n[k] = /Value|Text|DefaultValue|CurrentValue/i.test(k) ? redactText(v) : v; return n; }
function parseAttributes(src) { const a = {}; String(src || '').replace(/([\w:.-]+)\s*=\s*(['"])(.*?)\2/g, (_, k, __, v) => { a[k] = decodeXml(v); return ''; }); return a; }
function firstValue(rec, names) { for (const n of names) if (rec[n] !== undefined && rec[n] !== null && String(rec[n]).trim() !== '') return String(rec[n]).trim(); return ''; }
function readTextInput(input) {
  if (typeof input.xml === 'string') return input.xml; if (typeof input.text === 'string') return input.text;
  if (typeof input.filePath === 'string' && fs.existsSync(input.filePath)) return fs.readFileSync(input.filePath, 'utf8'); return '';
}
function findTagContent(xml, tag) { const re = new RegExp(`<${tag}\\b[^>]*>([\\s\\S]*?)<\\/${tag}>`, 'i'); const m = String(xml || '').match(re); return m ? stripTags(m[1]) : ''; }
function normalizeFields(fields) {
  if (Array.isArray(fields)) return fields.map((f, i) => !isRecord(f) ? { name: `field_${i + 1}`, value: String(f ?? ''), path: `fields[${i}]` } : { ...f, name: f.name || f.fieldName || f.label || f.title || `field_${i + 1}`, value: f.value ?? f.text ?? f.content ?? '', path: f.path || `fields[${i}]` });
  if (isRecord(fields)) return Object.entries(fields).map(([k, v]) => ({ name: k, value: v, path: `fields.${k}` }));
  return [];
}
function snippet(text, start, length = 120) { const raw = String(text || ''); if (!raw) return ''; return redactText(raw.slice(Math.max(0, start), Math.max(0, start) + length)); }

function parseXml(input) {
  const xml = readTextInput(input);
  const bodyText = input.bodyText || findTagContent(xml, 'BodyText') || stripTags(xml);
  const fields = []; let idx = 0, m;
  const re = /<XInputField\b([^>]*?)(?:\/>|>([\s\S]*?)<\/XInputField>)/gi;
  while ((m = re.exec(xml))) {
    const attrs = parseAttributes(m[1]); const inner = stripTags(m[2] || '');
    const name = firstValue(attrs, ['FieldName', 'fieldName', 'Name', 'name', 'Title', 'title', 'Caption', 'caption', 'DataElementName', 'dataElementName']) || `XInputField_${idx + 1}`;
    const value = firstValue(attrs, ['Value', 'value', 'Text', 'text', 'DefaultValue', 'defaultValue', 'CurrentValue', 'currentValue']) || inner;
    fields.push({ name, value: redactFieldValue(name, value), path: `XInputField[${idx}]` }); idx++;
  }
  return { bodyText, title: bodyText.split('\n').map(l => l.trim()).find(Boolean) || '', fields, fieldCount: fields.length, source: input.filePath || input.fileName || 'inline' };
}
function extractSections(input) {
  const bodyText = String(input.bodyText || parseXml(input).bodyText || '');
  const headingRe = new RegExp(`(${SECTION_HEADINGS.join('|')})(\\s*[:：])`, 'g');
  const normalized = bodyText.replace(headingRe, '\n$1$2');
  const lines = normalized.split('\n'); const sections = []; let current = null, cursor = 0;
  for (const line of lines) {
    const trimmed = line.trim();
    const heading = trimmed.match(new RegExp(`^(${SECTION_HEADINGS.join('|')})(?:\\s*[:：])?\\s*(.*)$`));
    if (heading) {
      if (current) sections.push(current);
      const title = heading[1], rest = heading[2] || '';
      const start = bodyText.indexOf(title, Math.max(0, cursor - 1));
      current = { title, content: rest.trim(), path: `sections.${title}`, start: start >= 0 ? start : cursor };
      cursor = current.start + title.length + rest.length;
    } else if (current) { current.content = [current.content, trimmed].filter(Boolean).join('\n'); cursor += line.length + 1; }
  }
  if (current) sections.push(current);
  for (const s of sections) s.end = s.start + s.content.length;
  return { sections, sectionCount: sections.length };
}

// ── 输入加载 ──────────────────────────────────
function readStdin() { return new Promise(r => { if (process.stdin.isTTY) return r(''); let d = ''; process.stdin.setEncoding('utf8'); process.stdin.on('data', c => d += c); process.stdin.on('end', () => r(d)); }); }
async function loadInput() {
  const stdin = (await readStdin()).trim(); const arg = process.argv.slice(2).join(' ').trim(); const raw = stdin || arg || '{}';
  let p; try { p = JSON.parse(raw); } catch { p = fs.existsSync(raw) ? { filePath: raw } : { text: raw }; }
  if (isRecord(p.testInput)) return p.testInput; if (isRecord(p.params)) return p.params;
  if (isRecord(p.input)) return p.input; if (isRecord(p.arguments)) return p.arguments; return p;
}

// ── 核心逻辑: 证据定位 ──────────────────────────
function locateEvidence(input) {
  const parsed = input.bodyText || input.fields ? input : parseXml(input);
  const fields = normalizeFields(parsed.fields);
  const sections = Array.isArray(input.sections) ? input.sections : extractSections(parsed).sections;
  const target = input.target || input.rule || input;
  const keywords = [].concat(target.keywords || []).concat(target.text ? [target.text] : []).concat(target.field1 ? [target.field1] : []).concat(target.section1 ? [target.section1] : []).filter(Boolean).map(String);
  const results = [];
  if (target.field || target.field1) {
    const name = String(target.field || target.field1);
    const field = fields.find(f => String(f.name).includes(name) || name.includes(String(f.name)));
    if (field) results.push({ type: 'field', path: field.path || `fields.${field.name}`, snippet: redactText(field.value), score: 1 });
  }
  if (target.section || target.section1) {
    const title = String(target.section || target.section1);
    const section = sections.find(s => String(s.title).includes(title) || title.includes(String(s.title)));
    if (section) results.push({ type: 'section', path: section.path || `sections.${section.title}`, snippet: snippet(section.content, 0), score: 0.95 });
  }
  const bodyText = String(parsed.bodyText || '');
  for (const kw of keywords) { const idx = bodyText.indexOf(kw); if (idx >= 0) results.push({ type: 'bodyText', path: `BodyText[${idx}]`, snippet: snippet(bodyText, Math.max(0, idx - 40)), score: 0.8 }); }
  return { evidenceCount: results.length, evidence: results.slice(0, Number(input.limit || 20)) };
}

(async () => {
  const input = await loadInput();
  const result = locateEvidence(input);
  process.stdout.write(JSON.stringify({ success: true, toolCode: TOOL_CODE, result }, null, 2));
})().catch(e => { process.stdout.write(JSON.stringify({ success: false, toolCode: TOOL_CODE, error: e?.message || String(e) }, null, 2)); process.exitCode = 1; });