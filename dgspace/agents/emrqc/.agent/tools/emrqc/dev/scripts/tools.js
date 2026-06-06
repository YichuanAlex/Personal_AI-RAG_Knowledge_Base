'use strict';

const parseXml = require('./emrqc-xml-parse');
const classifyDocument = require('./emrqc-document-classify');
const extractSections = require('./emrqc-text-section-extract');
const matchRules = require('./emrqc-rule-match');
const validateFields = require('./emrqc-field-validate');
const locateEvidence = require('./emrqc-evidence-locate');
const compareDocuments = require('./emrqc-cross-doc-compare');
const lookupKnowledge = require('./emrqc-knowledge-lookup');
const exportReport = require('./emrqc-qc-report-export');
const redactFixture = require('./emrqc-xml-redact-fixture');

const TOOL_HANDLERS = {
  xml_parse: parseXml,
  document_classify: classifyDocument,
  text_section_extract: extractSections,
  rule_match: matchRules,
  field_validate: validateFields,
  evidence_locate: locateEvidence,
  cross_doc_compare: compareDocuments,
  knowledge_lookup: lookupKnowledge,
  qc_report_export: exportReport,
  xml_redact_fixture: redactFixture,
};

async function runTool(name, args) {
  const handler = TOOL_HANDLERS[name];
  if (!handler) throw new Error(`未知工具: ${name}`);
  return handler(args || {});
}

module.exports = { TOOL_HANDLERS, runTool };
