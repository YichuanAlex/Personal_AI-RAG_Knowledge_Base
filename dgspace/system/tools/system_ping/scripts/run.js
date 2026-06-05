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
const out = {
  success: true,
  data: {
    pong: true,
    tool: 'system_ping',
    received: args,
    timestamp: new Date().toISOString(),
  },
};
process.stdout.write(JSON.stringify(out));
