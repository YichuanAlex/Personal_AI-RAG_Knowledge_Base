#!/usr/bin/env bash
set -euo pipefail

# Repo layout: this script lives under mdt-agt/skills/mdt-admission/scripts/schema_codegen;
# four levels up is the mdt-agt package root (contains ont/ and skills/).
ROOT_DIR="$(cd "$(dirname "$0")/../../../.." && pwd)"
OWL_PATH="$ROOT_DIR/ont/layer3-applications/01-admission/MDT_Admission.owl"
OVERLAY_PATH="$ROOT_DIR/skills/mdt-admission/scripts/schema_codegen/schema_overlay.json"
OUTPUT_PATH="$ROOT_DIR/skills/mdt-admission/references/schema/admission_facts.schema.json"

python3 "$ROOT_DIR/skills/mdt-admission/scripts/schema_codegen/generate_schema_from_owl.py" \
  --owl "$OWL_PATH" \
  --overlay "$OVERLAY_PATH" \
  --output "$OUTPUT_PATH"

echo "Schema regenerated at: $OUTPUT_PATH"
