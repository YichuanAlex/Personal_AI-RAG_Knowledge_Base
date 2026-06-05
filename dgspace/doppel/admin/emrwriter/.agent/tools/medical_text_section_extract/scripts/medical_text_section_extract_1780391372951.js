#!/usr/bin/env node
'use strict';

const fs = require('fs');
const TOOL_CODE = 'medical_text_section_extract';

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
function readTextInput(input) {
  if (typeof input.xml === 'string') return input.xml; if (typeof input.text === 'string') return input.text;
  if (typeof input.filePath === 'string' && fs.existsSync(input.filePath)) return fs.readFileSync(input.filePath, 'utf8'); return '';
}
function findTagContent(xml, tag) { const re = new RegExp(`<${tag}\\b[^>]*>([\\s\\S]*?)<\\/${tag}>`, 'i'); const m = String(xml || '').match(re); return m ? stripTags(m[1]) : ''; }
function parseXml(input) {
  const xml = readTextInput(input);
  return { bodyText: input.bodyText || findTagContent(xml, 'BodyText') || stripTags(xml) };
}

// ── 输入加载 ──────────────────────────────────
function readStdin() { return new Promise(r => { if (process.stdin.isTTY) return r(''); let d = ''; process.stdin.setEncoding('utf8'); process.stdin.on('data', c => d += c); process.stdin.on('end', () => r(d)); }); }
async function loadInput() {
  const stdin = (await readStdin()).trim(); const arg = process.argv.slice(2).join(' ').trim(); const raw = stdin || arg || '{}';
  let p; try { p = JSON.parse(raw); } catch { p = fs.existsSync(raw) ? { filePath: raw } : { text: raw }; }
  if (isRecord(p.testInput)) return p.testInput; if (isRecord(p.params)) return p.params;
  if (isRecord(p.input)) return p.input; if (isRecord(p.arguments)) return p.arguments; return p;
}

// ── 核心逻辑: 段落切分 ──────────────────────────
function extractSections(input) {
  const bodyText = String(input.bodyText || parseXml(input).bodyText || '');
  const headingRe = new RegExp(`(${SECTION_HEADINGS.join('|')})(\\s*[:：])`, 'g');
  const normalized = bodyText.replace(headingRe, '\n$1$2');
  const lines = normalized.split('\n');
  const sections = []; let current = null, cursor = 0;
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

(async () => {
  const input = await loadInput();
  const result = extractSections(input);
  process.stdout.write(JSON.stringify({ success: true, toolCode: TOOL_CODE, result }, null, 2));
})().catch(e => { process.stdout.write(JSON.stringify({ success: false, toolCode: TOOL_CODE, error: e?.message || String(e) }, null, 2)); process.exitCode = 1; });