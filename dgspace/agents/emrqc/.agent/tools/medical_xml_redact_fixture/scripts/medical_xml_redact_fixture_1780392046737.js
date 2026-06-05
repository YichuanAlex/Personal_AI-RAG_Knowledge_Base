#!/usr/bin/env node
'use strict';

const fs = require('fs');
const path = require('path');
const TOOL_CODE = 'medical_xml_redact_fixture';

// ── 工具函数 ──────────────────────────────────
function isRecord(v) { return Boolean(v && typeof v === 'object' && !Array.isArray(v)); }
function redactText(v) { return String(v ?? '').replace(/\b\d{17}[\dXx]\b/g, '<身份证号>').replace(/\b\d{15}\b/g, '<身份证号>').replace(/\b1[3-9]\d{9}\b/g, '<手机号>').replace(/(?:电话|手机|联系方式)([:：]?)\s*[\d\-+() ]{7,}/g, '联系方式$1<电话>').replace(/(?:住院号|病案号|门诊号|患者ID|身份证号)([:：]?)\s*[A-Za-z0-9\-]{4,}/g, s => s.replace(/[A-Za-z0-9\-]{4,}$/, '<编号>')).replace(/(?:地址|住址|家庭住址)([:：]?)\s*[^\n，。；;]{6,}/g, '地址$1<地址>'); }
function readTextInput(input) {
  if (typeof input.xml === 'string') return input.xml; if (typeof input.text === 'string') return input.text;
  if (typeof input.filePath === 'string' && fs.existsSync(input.filePath)) return fs.readFileSync(input.filePath, 'utf8'); return '';
}

// ── 输入加载 ──────────────────────────────────
function readStdin() { return new Promise(r => { if (process.stdin.isTTY) return r(''); let d = ''; process.stdin.setEncoding('utf8'); process.stdin.on('data', c => d += c); process.stdin.on('end', () => r(d)); }); }
async function loadInput() {
  const stdin = (await readStdin()).trim(); const arg = process.argv.slice(2).join(' ').trim(); const raw = stdin || arg || '{}';
  let p; try { p = JSON.parse(raw); } catch { p = fs.existsSync(raw) ? { filePath: raw } : { text: raw }; }
  if (isRecord(p.testInput)) return p.testInput; if (isRecord(p.params)) return p.params;
  if (isRecord(p.input)) return p.input; if (isRecord(p.arguments)) return p.arguments; return p;
}

// ── 核心逻辑: 脱敏样例生成 ──────────────────────────
function redactFixture(input) {
  const xml = readTextInput(input);
  const redactedXml = redactText(xml)
    .replace(/(<[^>]*(?:姓名|患者姓名)[^>]*>)([\s\S]*?)(<\/[^>]+>)/g, '$1<姓名>$3')
    .replace(/(<[^>]*(?:住院号|病案号|门诊号)[^>]*>)([\s\S]*?)(<\/[^>]+>)/g, '$1<编号>$3');
  if (input.allowWrite === true && input.outputPath) {
    fs.mkdirSync(path.dirname(path.resolve(input.outputPath)), { recursive: true });
    fs.writeFileSync(input.outputPath, redactedXml, 'utf8');
  }
  return { redactedXml, changed: redactedXml !== xml, outputPath: input.allowWrite === true ? input.outputPath || null : null };
}

(async () => {
  const input = await loadInput();
  const result = redactFixture(input);
  process.stdout.write(JSON.stringify({ success: true, toolCode: TOOL_CODE, result }, null, 2));
})().catch(e => { process.stdout.write(JSON.stringify({ success: false, toolCode: TOOL_CODE, error: e?.message || String(e) }, null, 2)); process.exitCode = 1; });