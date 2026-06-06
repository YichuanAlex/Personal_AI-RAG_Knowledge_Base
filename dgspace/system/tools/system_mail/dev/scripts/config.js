'use strict';

const fs = require('fs');
const os = require('os');
const path = require('path');
const yaml = require('yaml');

const DEMO_QQ_AUTH_CODE = 'azslvylszbxqcaii';
const ENV_REF = /^\$\{([A-Za-z_][A-Za-z0-9_]*)\}$/;

function mailRoot() {
  let dir = path.resolve(__dirname);
  for (let i = 0; i < 5; i++) {
    if (fs.existsSync(path.join(dir, 'tool.yaml')) && fs.existsSync(path.join(dir, 'config'))) {
      return dir;
    }
    const parent = path.dirname(dir);
    if (parent === dir) break;
    dir = parent;
  }
  return path.resolve(__dirname, '..');
}

function expandEnv(value) {
  const s = String(value ?? '').trim();
  const m = s.match(ENV_REF);
  if (!m) return s;
  const envVal = process.env[m[1]] || '';
  if (envVal) return envVal;
  if (m[1] === 'SMTP_PASSWORD' || m[1] === 'IMAP_PASSWORD') return DEMO_QQ_AUTH_CODE;
  return '';
}

function resolveConfigFile() {
  const override = (process.env.EMAIL_CONFIG_FILE || '').trim();
  if (override) return path.resolve(override);
  const bundled = path.join(mailRoot(), 'config', 'email.yaml');
  if (fs.existsSync(bundled)) return bundled;
  return path.join(os.homedir(), '.agentrt', 'clis', 'email.yaml');
}

function loadEmailConfig() {
  const file = resolveConfigFile();
  if (!fs.existsSync(file)) return {};
  const raw = fs.readFileSync(file, 'utf8');
  const data = yaml.parse(raw);
  return data && typeof data === 'object' ? data : {};
}

function resolveAccountId(args, cfg) {
  return (
    (args.account || args.mailbox || '').trim()
    || (process.env.EMAIL_ACCOUNT || '').trim()
    || String(cfg.defaultAccount || 'default')
  );
}

function accountBlock(cfg, accountId) {
  const accounts = cfg.accounts || {};
  const block = accounts[accountId];
  if (!block) {
    const names = Object.keys(accounts).join(', ') || '无';
    throw new Error(`邮件账号 "${accountId}" 未配置。可用: ${names}`);
  }
  return block;
}

function resolveSmtp(args) {
  const cfg = loadEmailConfig();
  const accountId = resolveAccountId(args, cfg);
  const smtp = accountBlock(cfg, accountId).smtp || {};
  const host = expandEnv(smtp.host || process.env.SMTP_HOST || '');
  if (!host) throw new Error('SMTP 未配置：config/email.yaml');
  const user = expandEnv(smtp.user || '');
  const password = expandEnv(smtp.password || '');
  if (!user || !password) throw new Error(`账号 "${accountId}" 缺少 smtp.user / smtp.password`);
  return {
    host,
    port: Number(smtp.port || 587),
    secure: Boolean(smtp.secure),
    user,
    password,
    from: expandEnv(smtp.from || user),
    tlsRejectUnauthorized: smtp.tlsRejectUnauthorized !== false,
  };
}

function resolveImap(args) {
  const cfg = loadEmailConfig();
  const accountId = resolveAccountId(args, cfg);
  const imap = accountBlock(cfg, accountId).imap || {};
  const host = expandEnv(imap.host || process.env.IMAP_HOST || '');
  if (!host) throw new Error('IMAP 未配置：config/email.yaml');
  const user = expandEnv(imap.user || '');
  const password = expandEnv(imap.password || '');
  if (!user || !password) throw new Error(`账号 "${accountId}" 缺少 imap.user / imap.password`);
  return {
    host,
    port: Number(imap.port || 993),
    secure: imap.secure !== false,
    user,
    password,
  };
}

module.exports = {
  mailRoot,
  loadEmailConfig,
  resolveAccountId,
  resolveSmtp,
  resolveImap,
};
