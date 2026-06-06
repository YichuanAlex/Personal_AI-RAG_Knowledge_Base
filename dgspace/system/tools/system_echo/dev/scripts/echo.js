'use strict';

function echo(args) {
  const message = args.message;
  if (!message || String(message).trim() === '') {
    throw new Error('message is required');
  }
  const prefix = args.prefix || 'Echo';
  return {
    tool: 'system_echo',
    text: `${prefix}: ${message}`,
    length: String(message).length,
  };
}

module.exports = { echo };
