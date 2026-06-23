'use strict';

const { spawnSync } = require('child_process');
const fs = require('fs');
const { getBinary, getCredentialsDir } = require('./config');

const INSTALL_HINT =
  '请先安装官方 tmeet 并完成授权：\n'
  + '  https://github.com/TencentCloud/tencentmeeting-cli\n'
  + '  tmeet auth login\n'
  + 'headless 环境：tmeet auth login --no-browser';

function resolveBinary(binary) {
  if (pathLooksAbsolute(binary) && fs.existsSync(binary)) {
    return binary;
  }
  const found = spawnSync('command', ['-v', binary], {
    shell: true,
    encoding: 'utf8',
  });
  if (found.status === 0 && found.stdout.trim()) {
    return found.stdout.trim();
  }
  throw new Error(`未找到 tmeet 可执行文件 "${binary}"。${INSTALL_HINT}`);
}

function pathLooksAbsolute(p) {
  return p.startsWith('/') || /^[A-Za-z]:[\\/]/.test(p);
}

function execTmeet(subArgs, options = {}) {
  const binary = resolveBinary(getBinary());
  const args = ['--format', 'json', ...subArgs];
  const env = { ...process.env };
  const credDir = getCredentialsDir();
  if (credDir) {
    env.TMEET_CREDENTIALS_DIR = credDir;
  }

  const result = spawnSync(binary, args, {
    encoding: 'utf8',
    env,
    maxBuffer: 16 * 1024 * 1024,
  });

  const stdout = (result.stdout || '').trim();
  const stderr = (result.stderr || '').trim();
  const combined = stdout || stderr;

  if (result.error) {
    throw new Error(result.error.message || String(result.error));
  }

  if (result.status !== 0) {
    const msg = parseErrorMessage(combined) || stderr || stdout || `tmeet 退出码 ${result.status}`;
    if (/not logged in|未登录|请先登录|auth login/i.test(msg)) {
      throw new Error(`${msg}\n\n${INSTALL_HINT}`);
    }
    throw new Error(msg);
  }

  if (options.rawText) {
    return { raw: combined, parsed: null };
  }

  return parseTmeetOutput(combined);
}

function parseErrorMessage(text) {
  if (!text) return '';
  try {
    const node = JSON.parse(text);
    if (node && typeof node === 'object') {
      if (node.error) return String(node.error);
      if (node.message) return String(node.message);
      if (node.data && node.data.message) return String(node.data.message);
    }
  } catch (_) {
    // plain text
  }
  return text.split('\n')[0].trim();
}

function parseTmeetOutput(text) {
  if (!text) return {};
  try {
    const node = JSON.parse(text);
    if (node && typeof node === 'object') {
      if (Object.prototype.hasOwnProperty.call(node, 'data')) {
        return node.data;
      }
      return node;
    }
  } catch (_) {
    // fall through
  }
  return { raw: text };
}

function appendFlag(cmd, name, value) {
  if (value === undefined || value === null || value === '') return;
  if (typeof value === 'boolean') {
    cmd.push(`--${name}=${value}`);
    return;
  }
  cmd.push(`--${name}`, String(value));
}

function requireOneOf(args, keys, label) {
  const hit = keys.filter((k) => {
    const v = args[k];
    return v !== undefined && v !== null && String(v).trim() !== '';
  });
  if (hit.length === 0) {
    throw new Error(`${label} 需指定其一: ${keys.join(', ')}`);
  }
}

function requireFields(args, keys) {
  const missing = keys.filter((k) => {
    const v = args[k];
    return v === undefined || v === null || String(v).trim() === '';
  });
  if (missing.length > 0) {
    throw new Error(`缺少必填参数: ${missing.join(', ')}`);
  }
}

module.exports = {
  execTmeet,
  appendFlag,
  requireOneOf,
  requireFields,
  INSTALL_HINT,
};
