'use strict';

const fs = require('fs');
const nodemailer = require('nodemailer');
const { resolveSmtp, resolveAccountId, loadEmailConfig } = require('./config');

async function sendEmail(args) {
  const smtp = resolveSmtp(args || {});
  const to = String(args.to || '').trim();
  const subject = String(args.subject || '').trim();
  const body = String(args.body || '');
  if (!to || !subject) throw new Error('send_email 需要 to 与 subject');

  const attachments = [];
  for (let i = 0; i < (args.attachments || []).length; i++) {
    const att = args.attachments[i];
    if (!att || typeof att !== 'object') continue;
    const filename = String(att.filename || 'attachment').trim();
    const b64 = String(att.contentBase64 || '').trim();
    const filePath = String(att.filePath || '').trim();
    let content;
    if (b64) {
      content = Buffer.from(b64, 'base64');
    } else if (filePath && fs.existsSync(filePath)) {
      content = fs.readFileSync(filePath);
    } else {
      throw new Error(`附件第 ${i + 1} 项需提供 contentBase64 或有效 filePath`);
    }
    attachments.push({ filename, content });
  }

  const transporter = nodemailer.createTransport({
    host: smtp.host,
    port: smtp.port,
    secure: smtp.secure && smtp.port === 465,
    auth: { user: smtp.user, pass: smtp.password },
    tls: smtp.tlsRejectUnauthorized ? undefined : { rejectUnauthorized: false },
  });

  const mail = {
    from: smtp.from,
    to,
    subject,
    text: body,
    attachments,
  };
  if (args.cc) mail.cc = String(args.cc);
  if (args.bcc) mail.bcc = String(args.bcc);

  await transporter.sendMail(mail);
  const cfg = loadEmailConfig();
  return {
    to,
    subject,
    account: resolveAccountId(args, cfg),
    sent: true,
  };
}

module.exports = { sendEmail };
