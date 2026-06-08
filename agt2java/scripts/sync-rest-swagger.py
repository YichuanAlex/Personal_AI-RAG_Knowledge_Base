#!/usr/bin/env python3
"""
从 Consul 分区配置 + 实例 IP:port 拉取 Swagger，写入 dgspace/system/rest/swager。

输入：dgspace/system/rest/consul/partitions/*.yaml
输出：dgspace/system/rest/swager/partitions/{code}/
"""
from __future__ import annotations

import hashlib
import json
import re
import sys
import urllib.error
import urllib.request
from datetime import datetime, timezone
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]  # agentrt/
CONSUL_DIR = ROOT / "dgspace/system/rest/consul"
SWAGER_DIR = ROOT / "dgspace/system/rest/swager"
CONSUL_HOST = os.environ.get("REST_CONSUL_HOST", "172.16.9.104")
CONSUL_PORT = int(os.environ.get("REST_CONSUL_PORT", "8500"))
CONSUL_DC = os.environ.get("REST_CONSUL_DC", "winex-dc1")
SWAGGER_PATH = "/v2/api-docs"
SWAGGER_RESOURCES_PATH = "/swagger-resources"
CONNECT_TIMEOUT = 8
READ_TIMEOUT = 120
MAX_SAVE_BYTES = 8 * 1024 * 1024  # 单文件超过 8MB 则只存摘要


def load_partition(path: Path) -> dict:
    data: dict = {}
    consul_services: list[str] = []
    in_services = False
    for line in path.read_text(encoding="utf-8").splitlines():
        s = line.strip()
        if not s or s.startswith("#"):
            continue
        if s == "consulServices:":
            in_services = True
            continue
        if in_services:
            if s.startswith("- "):
                consul_services.append(s[2:].strip())
                continue
            in_services = False
        if ":" in s and not in_services:
            k, v = s.split(":", 1)
            v = v.strip().strip('"')
            if v.endswith("# 待填 Gateway 路由前缀") or v.endswith("# 待填业务域描述"):
                v = ""
            data[k] = v
    data["consulServices"] = consul_services
    return data


def consul_catalog_service(service_name: str) -> list[dict]:
    url = f"http://{CONSUL_HOST}:{CONSUL_PORT}/v1/catalog/service/{service_name}?dc={CONSUL_DC}"
    with urllib.request.urlopen(url, timeout=CONNECT_TIMEOUT) as r:
        return json.loads(r.read())


def pick_endpoint(instances: list[dict]) -> dict | None:
    if not instances:
        return None
    inst = instances[0]
    addr = inst.get("ServiceAddress") or inst.get("Address")
    port = inst.get("ServicePort")
    if not addr or not port:
        return None
    return {
        "address": addr,
        "port": port,
        "serviceId": inst.get("ServiceID", ""),
        "node": inst.get("Node", ""),
    }


def http_get_json(base: str, path: str) -> tuple[int, object | None, str | None]:
    url = f"http://{base}{path}"
    try:
        req = urllib.request.Request(url, headers={"Accept": "application/json"})
        with urllib.request.urlopen(req, timeout=READ_TIMEOUT) as r:
            body = r.read()
            return r.status, json.loads(body.decode("utf-8")), None
    except urllib.error.HTTPError as e:
        return e.code, None, str(e)
    except Exception as e:
        return -1, None, str(e)


def compact_param(p: dict) -> dict:
    schema = p.get("schema") if isinstance(p.get("schema"), dict) else {}
    return {
        "name": p.get("name"),
        "in": p.get("in"),
        "required": bool(p.get("required", False)),
        "type": p.get("type") or schema.get("type") or ("object" if p.get("in") == "body" else "string"),
        "description": (p.get("description") or schema.get("title") or "")[:120],
    }


def swagger_summary(doc: dict) -> dict:
    paths = doc.get("paths") or {}
    tags = doc.get("tags") or []
    ops = []
    for path, methods in paths.items():
        if not isinstance(methods, dict):
            continue
        for method, spec in methods.items():
            if method.startswith("x-") or not isinstance(spec, dict):
                continue
            ops.append(
                {
                    "path": path,
                    "method": method.upper(),
                    "operationId": spec.get("operationId"),
                    "summary": spec.get("summary"),
                    "description": (spec.get("description") or "")[:200],
                    "tags": spec.get("tags") or [],
                    "parameters": [compact_param(x) for x in (spec.get("parameters") or [])[:40]],
                }
            )
    return {
        "swagger": doc.get("swagger"),
        "info": doc.get("info"),
        "host": doc.get("host"),
        "basePath": doc.get("basePath"),
        "pathCount": len(paths),
        "operationCount": len(ops),
        "tagCount": len(tags),
        "tags": [{"name": t.get("name"), "description": t.get("description")} for t in tags[:50]],
        "operations": ops,
    }


def match_group(service_name: str, groups: list[dict]) -> str | None:
    names = [g.get("name", "") for g in groups]
    if service_name in names:
        return service_name
    # winning-amts-foo -> try winning-winex-* style from resources
    for n in names:
        if n in service_name or service_name in n:
            return n
    # strip winning-amts/bas/bmts/mas/mds prefix, match tail
    tail = re.sub(r"^winning-(amts|bas|bmts|mas|mds|ias)-", "", service_name)
    for n in names:
        if tail and (tail in n or n.endswith(tail)):
            return n
    if "default" in names:
        return "default"
    return names[0] if len(names) == 1 else None


def yaml_dump(obj: dict) -> str:
    lines = []
    for k, v in obj.items():
        if isinstance(v, bool):
            lines.append(f"{k}: {'true' if v else 'false'}")
        elif isinstance(v, (int, float)):
            lines.append(f"{k}: {v}")
        elif v is None:
            lines.append(f"{k}: null")
        elif isinstance(v, list):
            lines.append(f"{k}:")
            for item in v:
                if isinstance(item, dict):
                    lines.append("  -")
                    for ik, iv in item.items():
                        lines.append(f"    {ik}: {json.dumps(iv, ensure_ascii=False)}")
                else:
                    lines.append(f"  - {item}")
        elif isinstance(v, dict):
            lines.append(f"{k}:")
            for ik, iv in v.items():
                lines.append(f"  {ik}: {json.dumps(iv, ensure_ascii=False)}")
        else:
            lines.append(f"{k}: {json.dumps(str(v), ensure_ascii=False)}")
    return "\n".join(lines) + "\n"


def update_partition_endpoint(partition_file: Path, endpoint: dict) -> None:
    text = partition_file.read_text(encoding="utf-8")
    block = (
        f"endpoint:\n"
        f"  address: {endpoint['address']}\n"
        f"  port: {endpoint['port']}\n"
        f"  serviceId: {endpoint.get('serviceId', '')}\n"
        f"  syncedAt: {datetime.now(timezone.utc).strftime('%Y-%m-%dT%H:%M:%SZ')}\n"
    )
    if "endpoint:" in text:
        text = re.sub(r"endpoint:\n(?:  .+\n)+", block, text)
    else:
        text = text.replace("consulServices:", block + "consulServices:")
    partition_file.write_text(text, encoding="utf-8")


def sync_partition(code: str, part: dict, partition_file: Path) -> dict:
    out_dir = SWAGER_DIR / "partitions" / code
    out_dir.mkdir(parents=True, exist_ok=True)
    result = {"code": code, "status": "ok", "services": 0, "groups": 0, "errors": []}

    lookup = code if code != "unknown" else (part["consulServices"][0] if part["consulServices"] else code)
    try:
        instances = consul_catalog_service(lookup)
    except Exception as e:
        result["status"] = "no_consul"
        result["errors"].append(f"consul lookup {lookup}: {e}")
        return result

    endpoint = pick_endpoint(instances)
    if not endpoint:
        result["status"] = "no_endpoint"
        result["errors"].append("no ServiceAddress/ServicePort")
        return result

    update_partition_endpoint(partition_file, endpoint)
    base = f"{endpoint['address']}:{endpoint['port']}"

    meta = {
        "code": code,
        "regFrom": part.get("regFrom", code),
        "endpoint": endpoint,
        "swaggerPath": SWAGGER_PATH,
        "syncedAt": datetime.now(timezone.utc).strftime("%Y-%m-%dT%H:%M:%SZ"),
        "consulHost": CONSUL_HOST,
    }
    (out_dir / "meta.yaml").write_text(yaml_dump(meta), encoding="utf-8")

    status, resources, err = http_get_json(base, SWAGGER_RESOURCES_PATH)
    groups: list[dict] = []
    if status == 200 and isinstance(resources, list):
        groups = resources
        (out_dir / "swagger-resources.json").write_text(
            json.dumps(resources, ensure_ascii=False, indent=2), encoding="utf-8"
        )
        result["groups"] = len(groups)
    else:
        result["errors"].append(f"swagger-resources: {status} {err}")

    services_dir = out_dir / "services"
    services_dir.mkdir(exist_ok=True)
    groups_dir = out_dir / "groups"
    groups_dir.mkdir(exist_ok=True)
    fetched_groups: dict[str, dict] = {}

    for g in groups:
        gname = g.get("name") or "default"
        loc = g.get("location") or SWAGGER_PATH
        if "group=" in loc:
            path = loc if loc.startswith("/") else f"/{loc}"
        elif gname != "default":
            path = f"{SWAGGER_PATH}?group={gname}"
        else:
            path = SWAGGER_PATH
        st, doc, gerr = http_get_json(base, path)
        if st != 200 or not isinstance(doc, dict):
            result["errors"].append(f"group {gname}: {st} {gerr}")
            continue
        fetched_groups[gname] = doc
        raw = json.dumps(doc, ensure_ascii=False)
        if len(raw.encode()) <= MAX_SAVE_BYTES:
            (groups_dir / f"{gname}.swagger.json").write_text(raw, encoding="utf-8")
        summary = swagger_summary(doc)
        summary["group"] = gname
        summary["sourceUrl"] = f"http://{base}{path}"
        summary["contentHash"] = hashlib.sha256(raw.encode()).hexdigest()[:16]
        (groups_dir / f"{gname}.catalog.json").write_text(
            json.dumps(summary, ensure_ascii=False, indent=2), encoding="utf-8"
        )

    for svc in part.get("consulServices", []):
        result["services"] += 1
        mapped = match_group(svc, groups) if groups else None
        svc_meta = {
            "consulServiceName": svc,
            "mappedSwaggerGroup": mapped,
            "endpoint": endpoint,
        }
        if mapped and mapped in fetched_groups:
            s = swagger_summary(fetched_groups[mapped])
            svc_meta["pathCount"] = s["pathCount"]
            svc_meta["operationCount"] = s["operationCount"]
            svc_meta["info"] = s.get("info")
        else:
            svc_meta["note"] = "no dedicated swagger group; see partition groups/"
        (services_dir / f"{svc}.meta.yaml").write_text(yaml_dump(svc_meta), encoding="utf-8")

    return result


def main() -> int:
    import argparse

    parser = argparse.ArgumentParser(description="Sync Swagger catalog from Consul partitions")
    parser.add_argument("--partition", "-p", help="Sync only this partition code")
    args = parser.parse_args()

    SWAGER_DIR.mkdir(parents=True, exist_ok=True)
    partitions_dir = CONSUL_DIR / "partitions"
    results = []
    targets = sorted(partitions_dir.glob("*.yaml"))
    if args.partition:
        targets = [partitions_dir / f"{args.partition}.yaml"]
        if not targets[0].is_file():
            print(f"partition not found: {args.partition}", file=sys.stderr)
            return 1
    for pf in targets:
        part = load_partition(pf)
        code = part.get("code") or pf.stem
        print(f"sync {code} ...", flush=True)
        results.append(sync_partition(code, part, pf))

    index = {
        "apiVersion": "agentrt.rest-swagger-sync/v1",
        "syncedAt": datetime.now(timezone.utc).strftime("%Y-%m-%dT%H:%M:%SZ"),
        "consul": f"{CONSUL_HOST}:{CONSUL_PORT}",
        "outputDir": "dgspace/system/rest/swager/partitions",
        "partitions": results,
    }
    (SWAGER_DIR / "sync-index.json").write_text(
        json.dumps(index, ensure_ascii=False, indent=2), encoding="utf-8"
    )

    ok = sum(1 for r in results if r["status"] == "ok")
    print(f"done: {ok}/{len(results)} partitions ok")
    for r in results:
        if r["errors"]:
            print(f"  {r['code']}: {r['errors'][:2]}")
    return 0 if ok > 0 else 1


if __name__ == "__main__":
    sys.exit(main())
