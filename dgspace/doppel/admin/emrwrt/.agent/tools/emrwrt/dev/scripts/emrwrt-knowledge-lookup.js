'use strict';

const fs = require('fs');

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

// ── 核心逻辑: 知识查询 ──────────────────────────
function lookupKnowledge(input) {
  const knowledge = loadJsonMaybe(input.knowledge ?? input.knowledgePath, []);
  const items = Array.isArray(knowledge) ? knowledge : Object.entries(knowledge).map(([k, v]) => ({ key: k, value: v }));
  const terms = [].concat(input.terms || []).concat(input.query ? [input.query] : []).map(s => String(s).toLowerCase()).filter(Boolean);
  const matches = items.filter(item => { const haystack = JSON.stringify(item).toLowerCase(); return terms.some(t => haystack.includes(t)); });
  return { query: input.query || terms.join(' '), matchedCount: matches.length, matches: matches.slice(0, Number(input.limit || 20)), source: input.knowledgePath ? 'local_file' : 'inline' };
}

module.exports = lookupKnowledge;
