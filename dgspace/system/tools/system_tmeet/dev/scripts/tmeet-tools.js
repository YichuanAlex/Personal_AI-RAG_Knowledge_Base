'use strict';

const {
  execTmeet,
  appendFlag,
  requireOneOf,
  requireFields,
  INSTALL_HINT,
} = require('./tmeet-runner');

async function authStatus() {
  try {
    const data = execTmeet(['auth', 'status'], { rawText: true });
    const raw = data.raw || '';
    const loggedIn = !/not logged in|未登录/i.test(raw);
    let parsed = null;
    try {
      parsed = JSON.parse(raw);
    } catch (_) {
      // text output
    }
    return {
      logged_in: loggedIn,
      raw,
      parsed,
      hint: loggedIn ? null : INSTALL_HINT,
    };
  } catch (e) {
    const msg = e.message || String(e);
    if (/not logged in|未登录/i.test(msg)) {
      return { logged_in: false, raw: msg, hint: INSTALL_HINT };
    }
    throw e;
  }
}

async function createMeeting(args) {
  requireFields(args, ['subject', 'start', 'end']);
  const cmd = ['meeting', 'create'];
  appendFlag(cmd, 'subject', args.subject);
  appendFlag(cmd, 'start', args.start);
  appendFlag(cmd, 'end', args.end);
  appendFlag(cmd, 'password', args.password);
  appendFlag(cmd, 'timezone', args.timezone || 'Asia/Shanghai');
  appendFlag(cmd, 'waiting-room', args.waiting_room);
  appendFlag(cmd, 'auto-record-type', args.auto_record_type || 'cloud');
  appendFlag(cmd, 'auto-asr', args.auto_asr !== false);
  appendFlag(cmd, 'invitees', args.invitees);
  return execTmeet(cmd);
}

async function getMeeting(args) {
  requireOneOf(args, ['meeting_id', 'meeting_code'], 'get_meeting');
  const cmd = ['meeting', 'get'];
  appendFlag(cmd, 'meeting-id', args.meeting_id);
  appendFlag(cmd, 'meeting-code', args.meeting_code);
  return execTmeet(cmd);
}

async function listMeetings(args) {
  const cmd = ['meeting', 'list'];
  appendFlag(cmd, 'start', args.start);
  appendFlag(cmd, 'end', args.end);
  appendFlag(cmd, 'page-token', args.page_token);
  appendFlag(cmd, 'page-size', args.page_size);
  return execTmeet(cmd);
}

async function listMeetingsEnded(args) {
  const cmd = ['meeting', 'list-ended'];
  appendFlag(cmd, 'start', args.start);
  appendFlag(cmd, 'end', args.end);
  appendFlag(cmd, 'page-token', args.page_token);
  appendFlag(cmd, 'page-size', args.page_size);
  return execTmeet(cmd);
}

async function listRecordings(args) {
  const hasRange = args.start && args.end;
  const hasId = args.meeting_id || args.meeting_code;
  if (!hasRange && !hasId) {
    throw new Error('list_recordings 需指定 start+end，或 meeting_id / meeting_code');
  }
  const cmd = ['record', 'list'];
  appendFlag(cmd, 'start', args.start);
  appendFlag(cmd, 'end', args.end);
  appendFlag(cmd, 'meeting-id', args.meeting_id);
  appendFlag(cmd, 'meeting-code', args.meeting_code);
  appendFlag(cmd, 'page-token', args.page_token);
  appendFlag(cmd, 'page-size', args.page_size);
  return execTmeet(cmd);
}

async function getTranscript(args) {
  requireFields(args, ['record_file_id']);
  const cmd = ['record', 'transcript-get'];
  appendFlag(cmd, 'record-file-id', args.record_file_id);
  appendFlag(cmd, 'meeting-id', args.meeting_id);
  appendFlag(cmd, 'pid', args.pid);
  appendFlag(cmd, 'limit', args.limit);
  return execTmeet(cmd);
}

module.exports = {
  authStatus,
  createMeeting,
  getMeeting,
  listMeetings,
  listMeetingsEnded,
  listRecordings,
  getTranscript,
};
