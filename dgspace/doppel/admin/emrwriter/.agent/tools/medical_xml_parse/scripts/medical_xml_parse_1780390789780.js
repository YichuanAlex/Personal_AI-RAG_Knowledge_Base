#!/usr/bin/env node
'use strict';

const fs = require('fs');
const TOOL_CODE = 'medical_xml_parse';

// ── 工具函数 ──────────────────────────────────
function isRecord(v) { return Boolean(v && typeof v === 'object' && !Array.isArray(v)); }

function decodeXml(v) {
  return String(v ?? '').replace(/<!\[CDATA\[([\s\S]*?)\]\]>/g, '$1').replace(/&lt;/g, '<').replace(/&gt;/g, '>').replace(/&amp;/g, '&').replace(/&quot;/g, '"').replace(/&apos;/g, "'");
}
function stripTags(v) {
  return decodeXml(v).replace(/<br\s*\/?>/gi, '\n').replace(/<\/p\s*>/gi, '\n').replace(/<[^>]+>/g, '').replace(/\r\n/g, '\n').replace(/[ \t]+\n/g, '\n').replace(/\n{3,}/g, '\n\n').trim();
}
function redactText(v) {
  return String(v ?? '').replace(/\b\d{17}[\dXx]\b/g, '<身份证号>').replace(/\b\d{15}\b/g, '<身份证号>').replace(/\b1[3-9]\d{9}\b/g, '<手机号>').replace(/(?:电话|手机|联系方式)([:：]?)\s*[\d\-+() ]{7,}/g, '联系方式$1<电话>').replace(/(?:住院号|病案号|门诊号|患者ID|身份证号)([:：]?)\s*[A-Za-z0-9\-]{4,}/g, s => s.replace(/[A-Za-z0-9\-]{4,}$/, '<编号>')).replace(/(?:地址|住址|家庭住址)([:：]?)\s*[^\n，。；;]{6,}/g, '地址$1<地址>');
}
function redactFieldValue(name, v) {
  if (/姓名|患者姓名/.test(String(name))) return '<姓名>';
  if (/身份证/.test(String(name))) return '<身份证号>';
  if (/电话|手机|联系方式/.test(String(name))) return '<电话>';
  if (/地址|住址/.test(String(name))) return '<地址>';
  if (/住院号|病案号|门诊号|患者ID/.test(String(name))) return '<编号>';
  return redactText(v);
}
function redactAttrs(attrs) {
  const next = {};
  for (const [k, v] of Object.entries(attrs || {})) next[k] = /Value|Text|DefaultValue|CurrentValue/i.test(k) ? redactText(v) : v;
  const fn = firstValue(attrs, ['FieldName', 'fieldName', 'Name', 'name', 'Title', 'title', 'Caption', 'caption', 'DataElementName', 'dataElementName']);
  for (const k of ['Value', 'value', 'Text', 'text', 'DefaultValue', 'defaultValue', 'CurrentValue', 'currentValue'])
    if (next[k] !== undefined) next[k] = redactFieldValue(fn, next[k]);
  return next;
}
function parseAttributes(src) {
  const attrs = {};
  String(src || '').replace(/([\w:.-]+)\s*=\s*(['"])(.*?)\2/g, (_, k, __, v) => { attrs[k] = decodeXml(v); return ''; });
  return attrs;
}
function firstValue(rec, names) {
  for (const n of names) if (rec[n] !== undefined && rec[n] !== null && String(rec[n]).trim() !== '') return String(rec[n]).trim();
  return '';
}
function readTextInput(input) {
  if (typeof input.xml === 'string') return input.xml;
  if (typeof input.xmlText === 'string') return input.xmlText;
  if (typeof input.text === 'string') return input.text;
  if (typeof input.filePath === 'string' && fs.existsSync(input.filePath)) return fs.readFileSync(input.filePath, 'utf8');
  return '';
}
function findTagContent(xml, tag) {
  const re = new RegExp(`<${tag}\\b[^>]*>([\\s\\S]*?)<\\/${tag}>`, 'i');
  const m = String(xml || '').match(re);
  return m ? stripTags(m[1]) : '';
}

// ── 输入加载 ──────────────────────────────────
function readStdin() {
  return new Promise(resolve => {
    if (process.stdin.isTTY) return resolve('');
    let d = ''; process.stdin.setEncoding('utf8');
    process.stdin.on('data', c => d += c);
    process.stdin.on('end', () => resolve(d));
  });
}
async function loadInput() {
  const stdin = (await readStdin()).trim();
  const arg = process.argv.slice(2).join(' ').trim();
  const raw = stdin || arg || '{}';
  let p; try { p = JSON.parse(raw); } catch { p = fs.existsSync(raw) ? { filePath: raw } : { text: raw }; }
  if (isRecord(p.testInput)) return p.testInput;
  if (isRecord(p.params)) return p.params;
  if (isRecord(p.input)) return p.input;
  if (isRecord(p.arguments)) return p.arguments;
  return p;
}

// ── 核心逻辑: XML解析 ──────────────────────────
function parseXml(input) {
  const xml = readTextInput(input);
  const bodyText = input.bodyText || findTagContent(xml, 'BodyText') || stripTags(xml);
  const fields = [];
  let index = 0, match;
  const xInputRe = /<XInputField\b([^>]*?)(?:\/>|>([\s\S]*?)<\/XInputField>)/gi;
  while ((match = xInputRe.exec(xml))) {
    const attrs = parseAttributes(match[1]);
    const inner = stripTags(match[2] || '');
    const name = firstValue(attrs, ['FieldName', 'fieldName', 'Name', 'name', 'Title', 'title', 'Caption', 'caption', 'DataElementName', 'dataElementName']) || `XInputField_${index + 1}`;
    const value = firstValue(attrs, ['Value', 'value', 'Text', 'text', 'DefaultValue', 'defaultValue', 'CurrentValue', 'currentValue']) || inner;
    fields.push({ name, value: redactFieldValue(name, value), path: `XInputField[${index}]`, dataElementCode: firstValue(attrs, ['DataElementCode', 'dataElementCode', 'Code', 'code']), controlType: firstValue(attrs, ['ControlType', 'controlType', 'Type', 'type']), canEmpty: firstValue(attrs, ['CanEmpty', 'canEmpty', 'Nullable', 'nullable']), attrs: redactAttrs(attrs) });
    index++;
  }
  const genericRe = /<([A-Za-z_\u4e00-\u9fa5][\w:.\-\u4e00-\u9fa5]*)\b[^>]*>([^<>]{1,200})<\/\1>/g;
  while ((match = genericRe.exec(xml))) {
    if (/^(BodyText|XInputField)$/i.test(match[1])) continue;
    const val = stripTags(match[2]);
    if (!val) continue;
    if (!fields.some(f => f.name === match[1] && String(f.value) === val)) fields.push({ name: match[1], value: redactFieldValue(match[1], val), path: match[1] });
  }
  const title = bodyText.split('\n').map(l => l.trim()).find(Boolean) || '';
  return { bodyText, title, fields, fieldCount: fields.length, source: input.filePath || input.fileName || 'inline' };
}

// ── 入口 ──────────────────────────────────────
(async () => {
  const input = await loadInput();
  const result = parseXml(input);
  process.stdout.write(JSON.stringify({ success: true, toolCode: TOOL_CODE, result }, null, 2));
})().catch(e => {
  process.stdout.write(JSON.stringify({ success: false, toolCode: TOOL_CODE, error: e?.message || String(e) }, null, 2));
  process.exitCode = 1;
});