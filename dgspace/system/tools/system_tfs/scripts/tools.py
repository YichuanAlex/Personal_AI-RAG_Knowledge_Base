"""TFS 工具集 — 本目录下全部 tfs_* 命令。"""
from __future__ import annotations

import os
import re
import tempfile
from pathlib import Path
from typing import Any, Callable
from urllib.parse import parse_qs, urlparse

from .config import (
    TFS_COLLECTIONS,
    get_current_collection,
    get_query_by_name,
    load_raw_config,
    resolve_project,
    set_current_collection,
)
from .tfs_client import TfsClient
from .tfs_similar import find_similar_closed

GUID_RE = re.compile(
    r"^[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}$", re.I
)


def _client(args: dict[str, Any]) -> TfsClient:
    return TfsClient(resolve_project(args.get("projectId"), load_raw_config()))


def tfs_fetch_query_results(args: dict[str, Any]) -> Any:
    cfg = load_raw_config()
    client = _client(args)
    query_name, query_id, wiql = args.get("queryName"), args.get("queryId"), args.get("wiql")
    top = int(args.get("top") or 100)
    if sum(1 for x in (query_name, query_id, wiql) if x) != 1:
        raise ValueError("请提供 queryName、queryId 或 wiql 之一（且仅一个）")
    if query_name:
        q = get_query_by_name(cfg, str(query_name))
        if not q:
            names = [x.get("name") for x in (cfg.get("queries") or []) if isinstance(x, dict)]
            raise ValueError(f'未找到查询 "{query_name}"。可用: {", ".join(names) or "无"}')
        wiql_text = (
            (client.get_query_by_id(str(q["queryId"])) or {}).get("wiql")
            if q.get("queryId")
            else q.get("wiql") or ""
        )
    elif query_id:
        if not GUID_RE.match(str(query_id).strip()):
            raise ValueError("queryId 须为 GUID")
        wiql_text = (client.get_query_by_id(str(query_id).strip()) or {}).get("wiql") or ""
    else:
        wiql_text = str(wiql)
    if not str(wiql_text).strip():
        raise ValueError("WIQL 为空")
    ids = TfsClient.collect_wiql_ids(client.run_wiql(wiql_text, top=top))
    if not ids:
        return {"total": 0, "items": [], "message": "查询无结果"}
    lst = []
    for wi in client.get_work_items(ids[:top]):
        f = wi.get("fields") or {}
        assigned = f.get("System.AssignedTo")
        if isinstance(assigned, dict):
            assigned = assigned.get("displayName", "")
        lst.append(
            {
                "id": wi.get("id"),
                "title": f.get("System.Title") or "",
                "state": f.get("System.State") or "",
                "workItemType": f.get("System.WorkItemType") or "",
                "assignedTo": assigned or "",
                "createdDate": f.get("System.CreatedDate") or "",
                "url": client.work_item_web_url(int(wi["id"])),
            }
        )
    return {"total": len(lst), "items": lst}


def tfs_find_similar_closed_work_items(args: dict[str, Any]) -> Any:
    client = _client(args)
    return find_similar_closed(args, client, client.cfg.project)


def tfs_list_repositories(args: dict[str, Any]) -> Any:
    repos = _client(args).list_repositories()
    lst = [
        {
            "name": r.get("name", ""),
            "id": r.get("id", ""),
            "remoteUrl": r.get("remoteUrl", ""),
            "defaultBranch": r.get("defaultBranch", ""),
        }
        for r in repos
    ]
    return {"total": len(lst), "repositories": lst}


def tfs_get_work_item(args: dict[str, Any]) -> Any:
    client = _client(args)
    wid = int(args["workItemId"])
    wi = client.get_work_item(wid)
    fields = wi.get("fields") or {}
    child_ids, links = TfsClient.parse_child_relations(wi)
    children = []
    if child_ids:
        for c in client.get_work_items(child_ids):
            children.append(
                {
                    "id": c.get("id"),
                    "title": (c.get("fields") or {}).get("System.Title", ""),
                    "state": (c.get("fields") or {}).get("System.State", ""),
                }
            )
    tags_raw = (fields.get("System.Tags") or "").split(",")
    return {
        "id": wi.get("id"),
        "title": fields.get("System.Title"),
        "state": fields.get("System.State"),
        "workItemType": fields.get("System.WorkItemType"),
        "assignedTo": fields.get("System.AssignedTo"),
        "description": fields.get("System.Description"),
        "tags": [t.strip() for t in tags_raw if t.strip()],
        "url": client.work_item_web_url(wid),
        "children": children,
        "links": links,
        "teamProject": fields.get("System.TeamProject"),
        "demandAnalysis": fields.get("Winning.Demand.Analysis"),
    }


def tfs_get_work_item_relations(args: dict[str, Any]) -> Any:
    client = _client(args)
    wid = int(args["workItemId"])
    wi = client.get_work_item(wid)
    _, links = TfsClient.parse_child_relations(wi)
    return {"workItemId": wid, "relations": wi.get("relations") or [], "links": links}


def tfs_create_work_item(args: dict[str, Any]) -> Any:
    client = _client(args)
    fields: list[dict[str, Any]] = [{"path": "/fields/System.Title", "value": args["title"]}]
    if args.get("description"):
        fields.append({"path": "/fields/System.Description", "value": args["description"]})
    if args.get("assignedTo"):
        fields.append({"path": "/fields/System.AssignedTo", "value": args["assignedTo"]})
    project_override = None
    if args.get("parentId"):
        parent = client.get_work_item(int(args["parentId"]))
        tp = (parent.get("fields") or {}).get("System.TeamProject")
        if tp:
            project_override = str(tp)
        fields.append(
            {
                "path": "/relations/-",
                "value": {
                    "rel": "System.LinkTypes.Hierarchy-Reverse",
                    "url": client.work_item_web_url(int(args["parentId"])),
                },
            }
        )
    wi = client.create_work_item(str(args["type"]), fields, project_override=project_override)
    new_id = wi.get("id")
    return {
        "id": new_id,
        "url": client.work_item_web_url(int(new_id)) if new_id else None,
        "title": (wi.get("fields") or {}).get("System.Title"),
    }


def tfs_upload_work_item_attachment(args: dict[str, Any]) -> Any:
    client = _client(args)
    wid = int(args["workItemId"])
    file_path = Path(str(args["filePath"])).expanduser()
    if not file_path.is_file():
        raise ValueError(f"文件不存在: {file_path}")
    uploaded = client.upload_attachment(file_path.name, file_path.read_bytes())
    client.add_attachment_to_work_item(wid, uploaded["url"], str(args.get("comment") or ""))
    return {"workItemId": wid, "fileName": file_path.name, "attachmentUrl": uploaded["url"]}


def tfs_add_work_item_tags(args: dict[str, Any]) -> Any:
    client = _client(args)
    wid = int(args["workItemId"])
    tags = args.get("tags") or []
    if isinstance(tags, str):
        tags = [t.strip() for t in tags.split(",") if t.strip()]
    client.update_tags(wid, list(tags), merge=bool(args.get("merge", True)))
    return {"workItemId": wid, "tags": tags}


def tfs_add_work_item_comment(args: dict[str, Any]) -> Any:
    client = _client(args)
    wid = int(args["workItemId"])
    client.add_comment(wid, str(args["comment"]))
    return {"workItemId": wid, "workItemUrl": client.work_item_web_url(wid)}


def tfs_update_demand_analysis(args: dict[str, Any]) -> Any:
    client = _client(args)
    wid = int(args["workItemId"])
    client.update_fields(
        wid, {"Winning.Demand.Analysis": str(args.get("analysis") or args.get("value") or "")}
    )
    return {"workItemId": wid, "updated": True}


def tfs_update_work_item_state(args: dict[str, Any]) -> Any:
    client = _client(args)
    wid = int(args["workItemId"])
    client.update_fields(wid, {"System.State": str(args["state"])})
    return {"workItemId": wid, "state": args["state"]}


def tfs_download_attachments(args: dict[str, Any]) -> Any:
    client = _client(args)
    wid = int(args["workItemId"])
    wi = client.get_work_item(wid)
    out_dir = Path(args.get("outputDir") or tempfile.mkdtemp(prefix="tfs-att-"))
    out_dir.mkdir(parents=True, exist_ok=True)
    downloaded: list[dict[str, Any]] = []
    existing: set[str] = set()
    for r in wi.get("relations") or []:
        if (r.get("rel") or "").lower() != "attachedfile":
            continue
        url = r.get("url") or ""
        name = _attachment_name(url)
        if name in existing:
            base, ext = os.path.splitext(name)
            i = 1
            while f"{base}_{i}{ext}" in existing:
                i += 1
            name = f"{base}_{i}{ext}"
        existing.add(name)
        dest = out_dir / name
        resp = __import__("requests").get(url, headers=client._auth(), timeout=120)
        resp.raise_for_status()
        dest.write_bytes(resp.content)
        downloaded.append({"fileName": name, "path": str(dest), "size": dest.stat().st_size})
    return {"workItemId": wid, "outputDir": str(out_dir), "files": downloaded}


def _attachment_name(url: str) -> str:
    try:
        q = parse_qs(urlparse(url).query)
        if q.get("fileName"):
            return q["fileName"][0]
    except Exception:
        pass
    return f"attachment_{os.getpid()}"


def tfs_get_collections(_args: dict[str, Any]) -> Any:
    cfg = load_raw_config()
    return {
        "currentCollection": get_current_collection(cfg),
        "availableCollections": list(
            (cfg.get("collections") or {}).get("available") or TFS_COLLECTIONS
        ),
    }


def tfs_set_collection(args: dict[str, Any]) -> Any:
    result = set_current_collection(str(args["collection"]))
    if not result.get("success"):
        raise ValueError(result.get("error", "切换集合失败"))
    return result


TOOL_HANDLERS: dict[str, Callable[[dict[str, Any]], Any]] = {
    "tfs_fetch_query_results": tfs_fetch_query_results,
    "tfs_find_similar_closed_work_items": tfs_find_similar_closed_work_items,
    "tfs_list_repositories": tfs_list_repositories,
    "tfs_get_work_item": tfs_get_work_item,
    "tfs_get_work_item_relations": tfs_get_work_item_relations,
    "tfs_create_work_item": tfs_create_work_item,
    "tfs_upload_work_item_attachment": tfs_upload_work_item_attachment,
    "tfs_add_work_item_tags": tfs_add_work_item_tags,
    "tfs_add_work_item_comment": tfs_add_work_item_comment,
    "tfs_update_demand_analysis": tfs_update_demand_analysis,
    "tfs_update_work_item_state": tfs_update_work_item_state,
    "tfs_download_attachments": tfs_download_attachments,
    "tfs_get_collections": tfs_get_collections,
    "tfs_set_collection": tfs_set_collection,
}


def run_tool(name: str, args: dict[str, Any]) -> Any:
    handler = TOOL_HANDLERS.get(name)
    if not handler:
        raise ValueError(f"未知 TFS 工具: {name}")
    return handler(args)
