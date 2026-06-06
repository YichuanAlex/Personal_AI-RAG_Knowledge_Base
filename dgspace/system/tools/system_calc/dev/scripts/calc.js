'use strict';

function calc(args) {
  const a = Number(args.a);
  const b = Number(args.b);
  const op = args.op;

  if (Number.isNaN(a) || Number.isNaN(b)) {
    throw new Error('a and b must be numbers');
  }
  if (!['+', '-', '*', '/'].includes(op)) {
    throw new Error('op must be one of + - * /');
  }
  if (op === '/' && b === 0) {
    throw new Error('division by zero');
  }

  let result;
  switch (op) {
    case '+': result = a + b; break;
    case '-': result = a - b; break;
    case '*': result = a * b; break;
    case '/': result = a / b; break;
  }

  return {
    tool: 'system_calc',
    expression: `${a} ${op} ${b}`,
    result,
  };
}

module.exports = { calc };
