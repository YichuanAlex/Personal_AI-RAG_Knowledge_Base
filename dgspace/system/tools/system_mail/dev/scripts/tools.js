'use strict';

const { readEmail } = require('./read-email');
const { sendEmail } = require('./send-email');

const TOOL_HANDLERS = {
  read_email: readEmail,
  send_email: sendEmail,
};

async function runTool(name, args) {
  const handler = TOOL_HANDLERS[name];
  if (!handler) throw new Error(`未知邮件工具: ${name}`);
  return handler(args || {});
}

module.exports = { TOOL_HANDLERS, runTool };
