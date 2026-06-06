'use strict';

const { echo } = require('./echo');

const TOOL_HANDLERS = {
  echo,
};

async function runTool(name, args) {
  const handler = TOOL_HANDLERS[name];
  if (!handler) throw new Error(`未知工具: ${name}`);
  return handler(args || {});
}

module.exports = { TOOL_HANDLERS, runTool };
