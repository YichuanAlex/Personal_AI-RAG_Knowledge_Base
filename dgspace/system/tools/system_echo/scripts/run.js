#!/usr/bin/env node
'use strict';

function readStdin() {
  try {
    const raw = require('fs').readFileSync(0, 'utf8').trim();
    return raw ? JSON.parse(raw) : {};
  } catch {
    return {};
  }
}

const args = readStdin();
const message = args.message;
if (!message || String(message).trim() === '') {
  process.stdout.write(JSON.stringify({ success: false, error: 'message is required' }));
  process.exit(1);
}

const prefix = args.prefix || 'Echo';
process.stdout.write(JSON.stringify({
  success: true,
  data: {
    tool: 'system_echo',
    text: `${prefix}: ${message}`,
    length: String(message).length,
  },
}));
