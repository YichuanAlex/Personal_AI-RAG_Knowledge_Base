#!/usr/bin/env node
'use strict';

const fs = require('fs');
const path = require('path');
const TOOL_CODE = 'medical_qc_report_export';

// ── 工具函数 ──────────────────────────────────
function isRecord(v) { return Boolean(v && typeof v === 'object' && !Array.isArray(v)); }
function redactText(v) { return String(v ?? '').replace(/\b\d{17}[\dXx]\b/g, '<身份证号>').replace(/\b\d{15}\b/g, '<身份证号>').replace(/\b1[3-9]\d{9}\b/g, '<手机号>').replace(/(?:电话|手机|联系方式)([:：]?)\s*[\d\-+() ]{7,}/g, '联系方式$1<电话>').replace(/(?:住院号|病案号|门诊号|患者ID|身份证号)([:：]?)\s*[A-Za-z0-9\-]{4,}/g, s => s.replace(/[A-Za-z0-9\-]{4,}$/, '<编号>')).replace(/(?:地址|住址|家庭住址)([:：]?)\s*[^\n，。；;]{6,}/g, '地址$1<地址>'); }

// ── 输入加载 ──────────────────────────────────
function readStdin() { return new Promise(r => { if (process.stdin.isTTY) return r(''); let d = ''; process.stdin.setEncoding('utf8'); process.stdin.on('data', c => d += c); process.stdin.on('end', () => r(d)); }); }
async function loadInput() {
  const stdin = (await readStdin()).trim(); const arg = process.argv.slice(2).join(' ').trim(); const raw = stdin || arg || '{}';
  let p; try { p = JSON.parse(raw); } catch { p = fs.existsSync(raw) ? { filePath: raw } : { text: raw }; }
  if (isRecord(p.testInput)) return p.testInput; if (isRecord(p.params)) return p.params;
  if (isRecord(p.input)) return p.input; if (isRecord(p.arguments)) return p.arguments; return p;
}

// ── 核心逻辑: 报告导出 ──────────────────────────
function exportReport(input) {
  const report = {
    reportId: input.reportId || `qc_${Date.now()}`,
    generatedAt: new Date().toISOString(),
    summary: input.summary || { findingCount: Array.isArray(input.findings) ? input.findings.length : 0, reviewRequiredCount: (input.findings || []).filter(f => f.reviewRequired).length },
    findings: (input.findings || []).map(f => JSON.parse(redactText(JSON.stringify(f)))),
    documents: input.documents || [],
  };
  const format = input.format || 'json';
  const content = format === 'markdown'
    ? [`# 病历质控报告`, '', `生成时间：${report.generatedAt}`, '', `问题数：${report.summary.findingCount || 0}`, '', ...(report.findings || []).map((f, i) => `## ${i + 1}. ${f.title || '质控问题'}\n\n- 文书类型：${f.documentType || ''}\n- 规则：${f.ruleId || ''}\n- 理由：${f.judgeReason || ''}\n- 建议：${f.suggestion || ''}\n- 人工复核：${f.reviewRequired ? '是' : '否'}\n`)].join('\n')
    : JSON.stringify(report, null, 2);
  if (input.allowWrite === true && input.outputPath) {
    fs.mkdirSync(path.dirname(path.resolve(input.outputPath)), { recursive: true });
    fs.writeFileSync(input.outputPath, content, 'utf8');
  }
  return { format, content, outputPath: input.allowWrite === true ? input.outputPath || null : null };
}

(async () => {
  const input = await loadInput();
  const result = exportReport(input);
  process.stdout.write(JSON.stringify({ success: true, toolCode: TOOL_CODE, result }, null, 2));
})().catch(e => { process.stdout.write(JSON.stringify({ success: false, toolCode: TOOL_CODE, error: e?.message || String(e) }, null, 2)); process.exitCode = 1; });