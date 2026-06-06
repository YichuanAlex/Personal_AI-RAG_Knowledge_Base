'use strict';

const parseXml = require('./emrwrt-xml-parse');
const classifyDocument = require('./emrwrt-document-classify');
const extractSections = require('./emrwrt-text-section-extract');
const validateFields = require('./emrwrt-field-validate');
const lookupKnowledge = require('./emrwrt-knowledge-lookup');

const TOOL_HANDLERS = {
  xml_parse: parseXml,
  document_classify: classifyDocument,
  text_section_extract: extractSections,
  field_validate: validateFields,
  knowledge_lookup: lookupKnowledge,
};

async function runTool(name, args) {
  const handler = TOOL_HANDLERS[name];
  if (!handler) throw new Error(`未知工具: ${name}`);
  return handler(args || {});
}

module.exports = { TOOL_HANDLERS, runTool };
