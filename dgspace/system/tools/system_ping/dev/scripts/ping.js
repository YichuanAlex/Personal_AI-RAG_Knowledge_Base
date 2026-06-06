'use strict';

function ping(args) {
  return {
    pong: true,
    tool: 'system_ping',
    received: args || {},
    timestamp: new Date().toISOString(),
  };
}

module.exports = { ping };
