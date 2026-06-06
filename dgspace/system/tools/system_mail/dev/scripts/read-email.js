'use strict';

const { ImapFlow } = require('imapflow');
const { simpleParser } = require('mailparser');
const { resolveImap } = require('./config');

async function readEmail(args) {
  const imap = resolveImap(args || {});
  const folder = String(args.folder || 'INBOX').trim();
  const limit = Math.min(Math.max(parseInt(args.limit, 10) || 10, 1), 50);

  const client = new ImapFlow({
    host: imap.host,
    port: imap.port,
    secure: imap.secure,
    auth: { user: imap.user, pass: imap.password },
    logger: false,
  });

  await client.connect();
  try {
    const lock = await client.getMailboxLock(folder);
    try {
      const uids = await client.search({ all: true }, { uid: true });
      if (!uids.length) return '暂无邮件';
      const pick = uids.slice(-limit).reverse();
      const emails = [];
      for (const uid of pick) {
        const msg = await client.fetchOne(String(uid), { source: true, envelope: true }, { uid: true });
        if (!msg) continue;
        let subject = msg.envelope?.subject || '';
        let from = '';
        if (msg.envelope?.from?.[0]) {
          const f = msg.envelope.from[0];
          from = f.address || f.name || '';
        }
        const date = msg.envelope?.date ? String(msg.envelope.date) : '';
        let snippet = '';
        if (msg.source) {
          const parsed = await simpleParser(msg.source);
          const text = parsed.text || '';
          snippet = text.replace(/\s+/g, ' ').trim().slice(0, 200);
        }
        emails.push({ from, subject, date, bodySnippet: snippet });
      }
      if (!emails.length) return '暂无邮件';
      return emails
        .map((m, i) => {
          let line = `[${i + 1}] 发件人: ${m.from} | 主题: ${m.subject} | 日期: ${m.date}`;
          if (m.bodySnippet) line += `\n  摘要: ${m.bodySnippet}`;
          return line;
        })
        .join('\n');
    } finally {
      lock.release();
    }
  } finally {
    await client.logout();
  }
}

module.exports = { readEmail };
