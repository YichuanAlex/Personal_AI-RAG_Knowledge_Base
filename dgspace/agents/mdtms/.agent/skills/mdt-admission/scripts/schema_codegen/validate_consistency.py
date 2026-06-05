#!/usr/bin/env python3
"""
Validate consistency between OWL semantic anchors and YAML deployment configs.

Checks that owl_class / owl_category / owl_disease_type references in YAML files
correspond to actual OWL classes/individuals, and reports mismatches or missing coverage.

Usage (from mdt-agt root):
  python skills/mdt-admission/scripts/schema_codegen/validate_consistency.py \
    --owl-core ont/layer2-mdt-domain/MDT_Core.owl \
    --owl-admission ont/layer3-applications/01-admission/MDT_Admission.owl \
    --state-routing skills/mdt-admission/references/schema/state_routing.yaml \
    --rule-mapping skills/mdt-admission/references/ruleset/mapping/rule_mapping.yaml \
    --enum-display skills/mdt-admission/references/ruleset/mapping/enum_display.yaml

Exit code: 0 if all checks pass, 1 if any errors found, 2 if warnings only.
"""

from __future__ import annotations

import argparse
import sys
import yaml
from pathlib import Path
import xml.etree.ElementTree as ET


NS = {
    "owl": "http://www.w3.org/2002/07/owl#",
    "rdf": "http://www.w3.org/1999/02/22-rdf-syntax-ns#",
    "rdfs": "http://www.w3.org/2000/01/rdf-schema#",
}


def local_name(resource: str) -> str:
    """Extract local name from a URI (after # or last /)."""
    if "#" in resource:
        return resource.split("#", 1)[1]
    return resource.rsplit("/", 1)[-1]


def parse_owl_classes(owl_path: Path) -> dict:
    """Parse OWL classes with their parents, supporting multiple subClassOf (merge not overwrite)."""
    tree = ET.parse(owl_path)
    root = tree.getroot()

    classes: dict[str, dict] = {}  # name -> {"uri": str, "parents": list[str]}

    for cls in root.findall("owl:Class", NS):
        cls_about = cls.get(f"{{{NS['rdf']}}}about")
        if not cls_about:
            continue
        name = local_name(cls_about)
        parents = []
        for sc in cls.findall("rdfs:subClassOf", NS):
            parent = sc.get(f"{{{NS['rdf']}}}resource")
            if parent:
                parents.append(local_name(parent))

        if name in classes:
            # Merge: append parents, don't overwrite (supports multiple subClassOf across files)
            classes[name]["parents"].extend(parents)
        else:
            classes[name] = {"uri": cls_about, "parents": parents}

    return classes


def parse_owl_individuals(owl_path: Path) -> dict[str, list[str]]:
    """Parse OWL NamedIndividuals with their rdf:type class names."""
    tree = ET.parse(owl_path)
    root = tree.getroot()

    individuals: dict[str, list[str]] = {}  # name -> [type_class_names]

    for ind in root.findall("owl:NamedIndividual", NS):
        ind_about = ind.get(f"{{{NS['rdf']}}}about")
        if not ind_about:
            continue
        name = local_name(ind_about)
        types = []
        for t in ind.findall("rdf:type", NS):
            type_res = t.get(f"{{{NS['rdf']}}}resource")
            if type_res:
                types.append(local_name(type_res))
        if not types:
            # Some individuals use rdf:type as attribute
            type_attr = ind.get(f"{{{NS['rdf']}}}type")
            if type_attr:
                types.append(local_name(type_attr))
        individuals[name] = types

    return individuals


def get_subclass_closure(classes: dict, root_class: str) -> set:
    """Compute transitive closure of subclasses, supporting multiple inheritance."""
    result = set()
    queue = [root_class]
    while queue:
        current = queue.pop()
        for name, info in classes.items():
            if current in info["parents"] and name not in result:
                result.add(name)
                queue.append(name)
    return result


def load_yaml(path: Path) -> dict:
    """Load a YAML file."""
    with open(path, encoding="utf-8") as f:
        return yaml.safe_load(f)


class ValidationResult:
    def __init__(self):
        self.errors: list[str] = []
        self.warnings: list[str] = []

    def error(self, msg: str):
        self.errors.append(msg)

    def warn(self, msg: str):
        self.warnings.append(msg)

    def exit_code(self) -> int:
        if self.errors:
            return 1
        if self.warnings:
            return 2
        return 0

    def report(self) -> str:
        lines = []
        if self.errors:
            lines.append("=== ERRORS ===")
            for e in self.errors:
                lines.append(f"  ❌ {e}")
        if self.warnings:
            lines.append("=== WARNINGS ===")
            for w in self.warnings:
                lines.append(f"  ⚠ {w}")
        if not self.errors and not self.warnings:
            lines.append("✅ All consistency checks passed.")
        return "\n".join(lines)


def validate_state_routing(
    state_routing: dict,
    all_classes: dict,
    individuals: dict,
    result: ValidationResult,
):
    """Check 1-2: state_routing.yaml owl_class exists and owl_category matches OWL."""
    owl_class_set = set(all_classes.keys())
    individual_set = set(individuals.keys())

    for status_code, config in state_routing.items():
        if status_code == "_default":
            continue
        owl_class = config.get("owl_class")
        owl_category = config.get("owl_category")

        # Check 1: owl_class exists in OWL (as class or individual)
        if owl_class and owl_class not in owl_class_set and owl_class not in individual_set:
            result.error(f"state_routing[{status_code}]: owl_class '{owl_class}' not found in OWL")

        # Check 2: owl_category matches OWL classification
        if owl_class and owl_category:
            class_info = all_classes.get(owl_class)
            if class_info:
                if owl_category not in class_info["parents"]:
                    result.error(
                        f"state_routing[{status_code}]: owl_class '{owl_class}' is not subClassOf '{owl_category}' "
                        f"(actual parents: {class_info['parents']})"
                    )


def validate_disease_configs(
    rule_mapping: dict,
    individuals: dict,
    result: ValidationResult,
):
    """Check 3: disease_configs owl_class exists as DiseaseType individual in OWL."""
    disease_configs = rule_mapping.get("disease_configs", rule_mapping.get("disease_configs", {}))
    disease_type_individuals = {
        name for name, types in individuals.items() if "DiseaseType" in types
    }

    for disease_key, config in disease_configs.items():
        owl_class = config.get("owl_class")
        if owl_class:
            if owl_class not in disease_type_individuals:
                result.error(f"disease_configs[{disease_key}]: owl_class '{owl_class}' not found as DiseaseType individual in OWL")


def validate_specialty_configs(
    rule_mapping: dict,
    individuals: dict,
    result: ValidationResult,
):
    """Check 4: specialty_configs owl_class exists as MDTSpecialtyCategory individual in OWL."""
    specialty_configs = rule_mapping.get("specialty_configs", {})
    specialty_individuals = {
        name for name, types in individuals.items() if "MDTSpecialtyCategory" in types
    }

    for specialty_key, config in specialty_configs.items():
        owl_class = config.get("owl_class")
        if owl_class:
            if owl_class not in specialty_individuals:
                result.error(f"specialty_configs[{specialty_key}]: owl_class '{owl_class}' not found as MDTSpecialtyCategory individual in OWL")


def validate_icd_mapping_v2(
    rule_mapping: dict,
    individuals: dict,
    result: ValidationResult,
):
    """Check 5: icd_mapping_v2 owl_disease_type exists as DiseaseType individual in OWL."""
    icd_mapping_v2 = rule_mapping.get("icd_mapping_v2", {})
    if not icd_mapping_v2:
        return  # v2 not yet populated, skip

    disease_type_individuals = {
        name for name, types in individuals.items() if "DiseaseType" in types
    }

    for internal_code, config in icd_mapping_v2.items():
        owl_disease_type = config.get("owl_disease_type")
        if owl_disease_type:
            if owl_disease_type not in disease_type_individuals:
                result.error(f"icd_mapping_v2[{internal_code}]: owl_disease_type '{owl_disease_type}' not found as DiseaseType individual in OWL")


def validate_enum_display(
    enum_display: dict,
    individuals: dict,
    all_classes: dict,
    result: ValidationResult,
):
    """Check 6: enum_display enum individuals exist in OWL."""
    # Check EligibilityStatus, PriorityLevel, AdmissionReasonCode individuals
    enum_individuals_in_owl = {
        name for name, types in individuals.items()
        if any(t in ("EligibilityStatus", "PriorityLevel", "AdmissionReasonCode") for t in types)
    }

    for section_name in ("eligibility_status", "priority_level", "reason_code"):
        section = enum_display.get(section_name, {})
        for enum_name in section.keys():
            if enum_name not in enum_individuals_in_owl:
                result.warn(f"enum_display[{section_name}]: '{enum_name}' not found as OWL individual")


def check_owl_state_coverage(
    state_routing: dict,
    all_classes: dict,
    result: ValidationResult,
):
    """Check 7: OWL State subclasses covered by state_routing.yaml."""
    # Find all classes that are subclasses of MDTWorkflowState or its admission subcategories
    mdt_state_closure = get_subclass_closure(all_classes, "MDTWorkflowState")

    covered_states = set()
    for status_code, config in state_routing.items():
        if status_code == "_default":
            continue
        owl_class = config.get("owl_class")
        if owl_class:
            covered_states.add(owl_class)

    for state_class in mdt_state_closure:
        if state_class.startswith("State_") and state_class not in covered_states:
            # Exclude semantic category classes
            if state_class in ("AdmissionEntryState", "AdmissionPostState",
                               "AdmissionTerminalState", "AdmissionUnclassifiedState"):
                continue
            result.warn(f"OWL State '{state_class}' not covered by state_routing.yaml")


def check_owl_disease_coverage(
    rule_mapping: dict,
    individuals: dict,
    result: ValidationResult,
):
    """Check 8: OWL DiseaseType individuals covered by disease_configs."""
    disease_configs = rule_mapping.get("disease_config", rule_mapping.get("disease_configs", {}))
    disease_type_individuals = {
        name for name, types in individuals.items() if "DiseaseType" in types
    }

    configured = set()
    for disease_key, config in disease_configs.items():
        owl_class = config.get("owl_class", disease_key)
        configured.add(owl_class)

    for dt in disease_type_individuals:
        if dt not in configured:
            result.warn(f"OWL DiseaseType individual '{dt}' not covered by disease_configs")


def main() -> int:
    parser = argparse.ArgumentParser(description="Validate OWL-YAML consistency for MDT admission.")
    parser.add_argument("--owl-core", required=True, type=Path)
    parser.add_argument("--owl-admission", required=True, type=Path)
    parser.add_argument("--state-routing", required=True, type=Path)
    parser.add_argument("--rule-mapping", required=True, type=Path)
    parser.add_argument("--enum-display", required=True, type=Path)
    args = parser.parse_args()

    # Parse OWL files and merge classes (preserve all subClassOf parents)
    core_classes = parse_owl_classes(args.owl_core)
    admission_classes = parse_owl_classes(args.owl_admission)
    all_classes = {}
    for name, info in core_classes.items():
        all_classes[name] = {"uri": info["uri"], "parents": list(info["parents"])}
    for name, info in admission_classes.items():
        if name in all_classes:
            all_classes[name]["parents"].extend(info["parents"])  # Merge, not overwrite
        else:
            all_classes[name] = {"uri": info["uri"], "parents": list(info["parents"])}

    # Parse individuals from admission OWL only (disease/specialty individuals are in admission)
    individuals = parse_owl_individuals(args.owl_admission)
    # Also parse individuals from core (State classes may have individual members)
    core_individuals = parse_owl_individuals(args.owl_core)
    for name, types in core_individuals.items():
        if name not in individuals:
            individuals[name] = types
        else:
            individuals[name].extend(types)

    # Load YAML files
    state_routing = load_yaml(args.state_routing)
    rule_mapping = load_yaml(args.rule_mapping)
    enum_display = load_yaml(args.enum_display)

    result = ValidationResult()

    # Run all checks
    validate_state_routing(state_routing, all_classes, individuals, result)
    validate_disease_configs(rule_mapping, individuals, result)
    validate_specialty_configs(rule_mapping, individuals, result)
    validate_icd_mapping_v2(rule_mapping, individuals, result)
    validate_enum_display(enum_display, individuals, all_classes, result)
    check_owl_state_coverage(state_routing, all_classes, result)
    check_owl_disease_coverage(rule_mapping, individuals, result)

    print(result.report())
    return result.exit_code()


if __name__ == "__main__":
    sys.exit(main())