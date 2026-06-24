'use strict';

const fs = require('fs');
const os = require('os');
const path = require('path');
const yaml = require('yaml');

const ENV_REF = /^\$\{([A-Za-z_][A-Za-z0-9_]*)\}$/;

function packageRoot() {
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
  return process.env[m[1]] || '';
}

function resolveConfigFile() {
  const override = (process.env.TMEET_CONFIG_FILE || '').trim();
  if (override) return path.resolve(override);
  const bundled = path.join(packageRoot(), 'config', 'tmeet.yaml');
  if (fs.existsSync(bundled)) return bundled;
  return path.join(os.homedir(), '.agentrt', 'clis', 'tmeet.yaml');
}

function loadConfig() {
  const file = resolveConfigFile();
  if (!fs.existsSync(file)) return {};
  const raw = fs.readFileSync(file, 'utf8');
  const data = yaml.parse(raw);
  return data && typeof data === 'object' ? data : {};
}

function getBinary() {
  const cfg = loadConfig();
  const fromEnv = (process.env.TMEET_BINARY || '').trim();
  const fromCfg = expandEnv(cfg.binary || '');
  return fromEnv || fromCfg || 'tmeet';
}

function getCredentialsDir() {
  const cfg = loadConfig();
  const fromEnv = (process.env.TMEET_CREDENTIALS_DIR || '').trim();
  const fromCfg = expandEnv(cfg.credentialsDir || '');
  return fromEnv || fromCfg || '';
}

module.exports = {
  packageRoot,
  loadConfig,
  getBinary,
  getCredentialsDir,
  resolveConfigFile,
};
