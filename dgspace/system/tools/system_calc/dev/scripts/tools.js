'use strict';

const { calc } = require('./calc');

const TOOL_HANDLERS = {
  calc,
};

async function runTool(name, args) {
  const handler = TOOL_HANDLERS[name];
  if (!handler) throw new Error(`未知工具: ${name}`);
  return handler(args || {});
}

module.exports = { TOOL_HANDLERS, runTool };
