'use strict';

const {
  authStatus,
  createMeeting,
  getMeeting,
  listMeetings,
  listMeetingsEnded,
  listRecordings,
  getTranscript,
} = require('./tmeet-tools');

const TOOL_HANDLERS = {
  auth_status: authStatus,
  create_meeting: createMeeting,
  get_meeting: getMeeting,
  list_meetings: listMeetings,
  list_meetings_ended: listMeetingsEnded,
  list_recordings: listRecordings,
  get_transcript: getTranscript,
};

async function runTool(name, args) {
  const handler = TOOL_HANDLERS[name];
  if (!handler) throw new Error(`未知腾讯会议工具: ${name}`);
  return handler(args || {});
}

module.exports = { TOOL_HANDLERS, runTool };
