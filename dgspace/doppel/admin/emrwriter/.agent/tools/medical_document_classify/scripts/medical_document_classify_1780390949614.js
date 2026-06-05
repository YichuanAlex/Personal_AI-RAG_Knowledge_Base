#!/usr/bin/env node
'use strict';

const fs = require('fs');
const TOOL_CODE = 'medical_document_classify';

const DOCUMENT_TYPES = {
  ADMISSION_RECORD: '入院记录', FIRST_COURSE_RECORD: '首次病程记录', DISCHARGE_RECORD: '出院记录',
  MEDICAL_RECORD_HOME: '病案首页', CONSULTATION_RECORD: '会诊意见记录', EXAM_REPORT: '检查/影像报告',
};

// ── 工具函数 ──────────────────────────────────
function isRecord(v) { return Boolean(v && typeof v === 'object' && !Array.isArray(v)); }
function decodeXml(v) { return String(v ?? '').replace(/<!\[CDATA\[([\s\S]*?)\]\]>/g, '$1').replace(/&lt;/g, '<').replace(/&gt;/g, '>').replace(/&amp;/g, '&').replace(/&quot;/g, '"').replace(/&apos;/g, "'"); }
function stripTags(v) { return decodeXml(v).replace(/<br\s*\/?>/gi, '\n').replace(/<\/p\s*>/gi, '\n').replace(/<[^>]+>/g, '').replace(/\r\n/g, '\n').replace(/[ \t]+\n/g, '\n').replace(/\n{3,}/g, '\n\n').trim(); }
function redactText(v) { return String(v ?? '').replace(/\b\d{17}[\dXx]\b/g, '<身份证号>').replace(/\b\d{15}\b/g, '<身份证号>').replace(/\b1[3-9]\d{9}\b/g, '<手机号>'); }
function redactFieldValue(name, v) { return redactText(v); }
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
function getFieldValue(fields, aliases) {
  const list = normalizeFields(fields);
  for (const a of aliases) { const e = list.find(f => String(f.name).trim() === a); if (e) return String(e.value ?? '').trim(); }
  for (const a of aliases) { const p = list.find(f => String(f.name).includes(a)); if (p) return String(p.value ?? '').trim(); }
  return '';
}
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
  const title = bodyText.split('\n').map(l => l.trim()).find(Boolean) || '';
  return { bodyText, title, fields, fieldCount: fields.length, source: input.filePath || input.fileName || 'inline' };
}

// ── 输入加载 ──────────────────────────────────
function readStdin() { return new Promise(r => { if (process.stdin.isTTY) return r(''); let d = ''; process.stdin.setEncoding('utf8'); process.stdin.on('data', c => d += c); process.stdin.on('end', () => r(d)); }); }
async function loadInput() {
  const stdin = (await readStdin()).trim(); const arg = process.argv.slice(2).join(' ').trim(); const raw = stdin || arg || '{}';
  let p; try { p = JSON.parse(raw); } catch { p = fs.existsSync(raw) ? { filePath: raw } : { text: raw }; }
  if (isRecord(p.testInput)) return p.testInput; if (isRecord(p.params)) return p.params;
  if (isRecord(p.input)) return p.input; if (isRecord(p.arguments)) return p.arguments; return p;
}

// ── 核心逻辑: 文书分类 ──────────────────────────
function classifyDocument(input) {
  const parsed = input.bodyText || input.fields ? input : parseXml(input);
  const fields = normalizeFields(parsed.fields);
  const documentName = input.documentName || getFieldValue(fields, ['病历名称', '文书名称', '记录名称', '报告名称']) || parsed.title || input.fileName || '';
  const bodyText = String(parsed.bodyText || input.bodyText || '');
  const fileName = String(input.fileName || input.filePath || parsed.source || '');
  const combined = `${documentName}\n${bodyText}\n${fileName}`;

  if (/会诊申请|会诊目的|会诊意见|被邀科室/.test(bodyText) && /入院记录/.test(fileName)) {
    return { documentType: 'CONSULTATION_RECORD', documentTypeName: DOCUMENT_TYPES.CONSULTATION_RECORD, confidence: 0.98, reason: '文件名包含入院记录，但正文包含会诊申请/会诊目的/会诊意见，按会诊意见记录处理。', signals: ['special_case_consultation_over_filename'] };
  }
  const candidates = [
    ['MEDICAL_RECORD_HOME', [/病案首页|住院病案首页|首页/, /离院方式|病案质量|首页诊断/]],
    ['CONSULTATION_RECORD', [/会诊意见记录|会诊记录|会诊单/, /会诊申请|会诊目的|会诊意见|被邀科室/]],
    ['EXAM_REPORT', [/检查报告|影像报告|放射报告|CT|MRI|超声/, /检查所见|影像所见|报告结论|检查结论|报告医师/]],
    ['DISCHARGE_RECORD', [/出院记录|出院小结/, /出院诊断|出院医嘱|住院经过|出院情况/]],
    ['FIRST_COURSE_RECORD', [/首次病程记录|首次病程/, /病例特点|诊断依据|鉴别诊断|诊疗计划/]],
    ['ADMISSION_RECORD', [/入院记录/, /主诉|现病史|既往史|体格检查|专科情况|初步诊断/]],
  ];
  let best = { documentType: 'ADMISSION_RECORD', score: 0, signals: [] };
  for (const [type, patterns] of candidates) {
    let score = 0; const sigs = [];
    patterns.forEach((p, i) => { if (p.test(i === 0 ? documentName : combined)) { score += i === 0 ? 4 : 2; sigs.push(p.source); } });
    if (score > best.score) best = { documentType: type, score, signals: sigs };
  }
  const confidence = best.score >= 4 ? 0.92 : best.score >= 2 ? 0.78 : 0.55;
  return { documentType: best.documentType, documentTypeName: DOCUMENT_TYPES[best.documentType], confidence, reason: best.signals.length ? `命中特征：${best.signals.join('；')}` : '未命中强特征，按默认入院记录处理。', signals: best.signals };
}

(async () => {
  const input = await loadInput();
  const result = classifyDocument(input);
  process.stdout.write(JSON.stringify({ success: true, toolCode: TOOL_CODE, result }, null, 2));
})().catch(e => { process.stdout.write(JSON.stringify({ success: false, toolCode: TOOL_CODE, error: e?.message || String(e) }, null, 2)); process.exitCode = 1; });