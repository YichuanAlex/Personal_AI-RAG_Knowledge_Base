#!/usr/bin/env node
'use strict';

const { runTool, TOOL_HANDLERS } = require('./tools');
const { ok, fail, dumps } = require('./envelope');

async function main() {
  const argv = process.argv.slice(2);
  const jsonMode = argv.includes('--json-output') || (argv[0] === 'list' && argv.includes('--json'));

  if (argv[0] === 'list') {
    const tools = Object.keys(TOOL_HANDLERS).sort();
    process.stdout.write(dumps(ok({ tools, count: tools.length }), jsonMode));
    return;
  }

  if (argv[0] === 'run') {
    const toolName = argv[1];
    const jsonIdx = argv.indexOf('--json');
    let args = {};
    if (jsonIdx >= 0 && argv[jsonIdx + 1]) {
      try {
        args = JSON.parse(argv[jsonIdx + 1]);
      } catch (e) {
        process.stdout.write(dumps(fail(`参数 JSON 无效: ${e.message}`), true));
        process.exit(1);
      }
    }
    try {
      const data = await runTool(toolName, args);
      process.stdout.write(dumps(ok(data), jsonMode));
    } catch (e) {
      process.stdout.write(dumps(fail(e.message || e), true));
      process.exit(1);
    }
    return;
  }

  process.stderr.write(
    '用法: system-tmeet-cli list [--json] | run <tool> --json \'{...}\' [--json-output]\n'
  );
  process.exit(1);
}

main().catch((e) => {
  process.stdout.write(dumps(fail(e.message || e), true));
  process.exit(1);
});
