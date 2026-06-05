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

function fail(msg) {
  process.stdout.write(JSON.stringify({ success: false, error: msg }));
  process.exit(1);
}

const args = readStdin();
const a = Number(args.a);
const b = Number(args.b);
const op = args.op;

if (Number.isNaN(a) || Number.isNaN(b)) fail('a and b must be numbers');
if (!['+', '-', '*', '/'].includes(op)) fail('op must be one of + - * /');
if (op === '/' && b === 0) fail('division by zero');

let result;
switch (op) {
  case '+': result = a + b; break;
  case '-': result = a - b; break;
  case '*': result = a * b; break;
  case '/': result = a / b; break;
}

process.stdout.write(JSON.stringify({
  success: true,
  data: {
    tool: 'system_calc',
    expression: `${a} ${op} ${b}`,
    result,
  },
}));
