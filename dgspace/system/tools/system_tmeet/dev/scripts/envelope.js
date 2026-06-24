'use strict';

function ok(data = null) {
  return { success: true, data };
}

function fail(error) {
  return { success: false, error: String(error) };
}

function dumps(envelope, jsonMode) {
  if (jsonMode) {
    return JSON.stringify(envelope, null, 2);
  }
  if (!envelope.success) {
    return `错误: ${envelope.error || 'unknown'}`;
  }
  const data = envelope.data;
  if (typeof data === 'string') return data;
  return JSON.stringify(data, null, 2);
}

module.exports = { ok, fail, dumps };
