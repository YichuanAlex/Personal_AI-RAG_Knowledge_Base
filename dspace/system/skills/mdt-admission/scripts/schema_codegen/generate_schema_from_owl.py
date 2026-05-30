#!/usr/bin/env python3
"""
Generate admission_facts.schema.json from OWL and local overlay.

Usage (from monorepo root, paths under mdt-agt):
  python mdt-agt/skills/mdt-admission/scripts/schema_codegen/generate_schema_from_owl.py \
    --owl mdt-agt/ont/layer3-applications/01-admission/MDT_Admission.owl \
    --overlay mdt-agt/skills/mdt-admission/scripts/schema_codegen/schema_overlay.json \
    --output mdt-agt/skills/mdt-admission/runtime/schema/admission_facts.schema.json
"""

from __future__ import annotations

import argparse
import json
from pathlib import Path
import xml.etree.ElementTree as ET


NS = {
    "owl": "http://www.w3.org/2002/07/owl#",
    "rdf": "http://www.w3.org/1999/02/22-rdf-syntax-ns#",
    "rdfs": "http://www.w3.org/2000/01/rdf-schema#",
}

XSD_PREFIX = "http://www.w3.org/2001/XMLSchema#"


def local_name(resource: str) -> str:
    if "#" in resource:
        return resource.split("#", 1)[1]
    return resource.rsplit("/", 1)[-1]


def xsd_to_nullable_ref(xsd_type: str) -> str:
    mapping = {
        "boolean": "NullableBoolean",
        "string": "NullableString",
        "integer": "NullableInteger",
        "float": "NullableNumber",
        "double": "NullableNumber",
        "decimal": "NullableNumber",
    }
    ref = mapping.get(xsd_type, "NullableString")
    return f"#/$defs/{ref}"


def parse_owl(owl_path: Path) -> tuple[dict[str, dict[str, str]], str | None]:
    tree = ET.parse(owl_path)
    root = tree.getroot()

    fact_classes: set[str] = set()
    for cls in root.findall("owl:Class", NS):
        cls_about = cls.get(f"{{{NS['rdf']}}}about")
        if not cls_about:
            continue
        class_name = local_name(cls_about)
        for sc in cls.findall("rdfs:subClassOf", NS):
            parent = sc.get(f"{{{NS['rdf']}}}resource")
            if parent and local_name(parent) == "AdmissionFact":
                fact_classes.add(class_name)
                break

    class_props: dict[str, dict[str, str]] = {name: {} for name in sorted(fact_classes)}
    for prop in root.findall("owl:DatatypeProperty", NS):
        about = prop.get(f"{{{NS['rdf']}}}about")
        if not about:
            continue
        prop_name = local_name(about)

        domain_elem = prop.find("rdfs:domain", NS)
        range_elem = prop.find("rdfs:range", NS)
        if domain_elem is None or range_elem is None:
            continue
        domain_res = domain_elem.get(f"{{{NS['rdf']}}}resource")
        range_res = range_elem.get(f"{{{NS['rdf']}}}resource")
        if not domain_res or not range_res:
            continue

        domain_name = local_name(domain_res)
        if domain_name not in class_props:
            continue

        if not range_res.startswith(XSD_PREFIX):
            continue
        xsd_type = range_res[len(XSD_PREFIX) :]
        class_props[domain_name][prop_name] = xsd_type

    version = None
    ontology = root.find("owl:Ontology", NS)
    if ontology is not None:
        vi = ontology.find("owl:versionInfo", NS)
        if vi is not None and vi.text:
            version = vi.text.strip()

    return class_props, version


def apply_overlay(
    class_props: dict[str, dict[str, str]], overlay: dict
) -> tuple[dict[str, dict[str, str]], dict, dict]:
    merged = {k: dict(v) for k, v in class_props.items()}

    for class_name, props in overlay.get("include_fact_classes", {}).items():
        merged.setdefault(class_name, {})
        for prop_name, prop_type in props.items():
            merged[class_name][prop_name] = prop_type

    for class_name, props in overlay.get("extend_fact_classes", {}).items():
        merged.setdefault(class_name, {})
        for prop_name, prop_type in props.items():
            merged[class_name][prop_name] = prop_type

    root_props = overlay.get("root_properties", {})
    defs = overlay.get("defs", {})
    return merged, root_props, defs


def build_schema(
    class_props: dict[str, dict[str, str]],
    root_properties: dict,
    overlay_defs: dict,
    owl_version: str | None,
) -> dict:
    schema = {
        "$schema": "https://json-schema.org/draft/2020-12/schema",
        "$id": "mdt-admission/admission_facts.schema.json",
        "title": "AdmissionFactsSchema",
        "type": "object",
        "required": ["schema_version", "facts"],
        "properties": {
            "schema_version": {"type": "string"},
            "facts": {"type": "object", "properties": {}, "additionalProperties": False},
        },
        "additionalProperties": False,
        "$defs": {
            "NullableBoolean": {"type": ["boolean", "null"]},
            "NullableString": {"type": ["string", "null"]},
            "NullableInteger": {"type": ["integer", "null"]},
            "NullableNumber": {"type": ["number", "null"]},
        },
    }
    if owl_version:
        schema["x_ontology_version"] = owl_version

    for class_name in sorted(class_props.keys()):
        schema["properties"]["facts"]["properties"][class_name] = {"$ref": f"#/$defs/{class_name}"}
        props = {}
        for prop_name in sorted(class_props[class_name].keys()):
            props[prop_name] = {"$ref": xsd_to_nullable_ref(class_props[class_name][prop_name])}
        schema["$defs"][class_name] = {
            "type": "object",
            "properties": props,
            "additionalProperties": False,
        }

    for key, value in root_properties.items():
        schema["properties"][key] = value

    for def_name, def_body in overlay_defs.items():
        schema["$defs"][def_name] = def_body

    return schema


def main() -> None:
    parser = argparse.ArgumentParser(description="Generate admission schema from OWL + overlay.")
    parser.add_argument("--owl", required=True, type=Path, help="Path to OWL file.")
    parser.add_argument("--overlay", required=True, type=Path, help="Path to overlay json file.")
    parser.add_argument("--output", required=True, type=Path, help="Output schema json path.")
    args = parser.parse_args()

    class_props, owl_version = parse_owl(args.owl)
    overlay = json.loads(args.overlay.read_text(encoding="utf-8"))
    merged, root_properties, overlay_defs = apply_overlay(class_props, overlay)
    schema = build_schema(merged, root_properties, overlay_defs, owl_version)

    args.output.parent.mkdir(parents=True, exist_ok=True)
    args.output.write_text(
        json.dumps(schema, ensure_ascii=False, indent=2, sort_keys=False) + "\n",
        encoding="utf-8",
    )
    print(f"Generated schema: {args.output}")


if __name__ == "__main__":
    main()
