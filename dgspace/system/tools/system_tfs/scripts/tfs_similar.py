"""相似已关闭工作项查询 — Search + WIQL 回退。"""
from __future__ import annotations

from typing import Any

from .tfs_client import TfsClient

MAX_TOP = 100
DEFAULT_TOP = 20
STATE_CONDITION = "([System.State] = '已验证' OR [System.State] = '已关闭')"
REQ_TYPE_CONDITION = (
    "([Microsoft.VSTS.CMMI.RequirementType] = '软件质量' "
    "OR [Microsoft.VSTS.CMMI.RequirementType] = '支持单' "
    "OR [Microsoft.VSTS.CMMI.RequirementType] = '')"
)
ALLOWED_STATES = frozenset({"已验证", "已关闭"})
ALLOWED_REQ_TYPES = frozenset({"软件质量", "支持单", ""})


def normalize_keywords(keywords: str | list[str]) -> list[str]:
    if isinstance(keywords, list):
        return [str(k).strip() for k in keywords if str(k).strip()]
    import re

    return [k for k in re.split(r"[,，\s]+", str(keywords)) if k.strip()]


def escape_wiql(value: str) -> str:
    return (value or "").replace("'", "''")


def filter_by_criteria(
    items: list[dict[str, Any]],
    area_path_under: str | None,
) -> list[dict[str, Any]]:
    prefix = (area_path_under or "").strip()
    out: list[dict[str, Any]] = []
    for wi in items:
        f = wi.get("fields") or {}
        if (f.get("System.State") or "") not in ALLOWED_STATES:
            continue
        if (f.get("Microsoft.VSTS.CMMI.RequirementType") or "") not in ALLOWED_REQ_TYPES:
            continue
        if prefix:
            area = f.get("System.AreaPath") or ""
            if area != prefix and not area.startswith(prefix + "\\"):
                continue
        out.append(wi)
    return out


def sort_by_changed(items: list[dict[str, Any]]) -> list[dict[str, Any]]:
    return sorted(
        items,
        key=lambda w: (w.get("fields") or {}).get("System.ChangedDate") or "",
        reverse=True,
    )


def to_result_items(client: TfsClient, items: list[dict[str, Any]]) -> list[dict[str, Any]]:
    result = []
    for wi in items:
        f = wi.get("fields") or {}
        wid = wi.get("id")
        result.append(
            {
                "id": wid,
                "title": f.get("System.Title") or "",
                "state": f.get("System.State") or "",
                "workItemType": f.get("System.WorkItemType") or "",
                "productVersion": (f.get("Winning.Prod.Version") or "").strip() or None,
                "url": client.work_item_web_url(int(wid)) if wid else "",
                "changedDate": f.get("System.ChangedDate") or "",
            }
        )
    return result


def run_one_query(
    client: TfsClient,
    project_name: str,
    product_name: str,
    area_path_under: str | None,
    keyword_list: list[str],
    limit: int,
) -> list[dict[str, Any]]:
    search_text = " ".join(keyword_list)
    try:
        ids = client.search_work_item_ids(search_text, top=min(limit * 3, MAX_TOP))
        if ids:
            items = client.get_work_items(ids)
            filtered = filter_by_criteria(items, area_path_under)
            return to_result_items(client, sort_by_changed(filtered)[:limit])
    except Exception:
        pass

    kw_conds = [
        f"[System.Title] CONTAINS '{escape_wiql(k)}' OR [System.Description] CONTAINS '{escape_wiql(k)}'"
        for k in keyword_list
    ]
    conditions = [
        STATE_CONDITION,
        REQ_TYPE_CONDITION,
        f"({' OR '.join(kw_conds)})",
        f"[Winning.Product.Name] CONTAINS '{escape_wiql(product_name.strip())}'",
    ]
    if area_path_under and area_path_under.strip():
        conditions.append(f"[System.AreaPath] UNDER '{escape_wiql(area_path_under.strip())}'")
    wiql = (
        "SELECT [System.Id], [System.Title], [System.State], [System.WorkItemType], "
        f"[System.ChangedDate] FROM WorkItems WHERE {' AND '.join(conditions)} "
        "ORDER BY [System.ChangedDate] DESC"
    )
    ids = TfsClient.collect_wiql_ids(client.run_wiql(wiql, top=limit))
    if not ids:
        return []
    return to_result_items(client, client.get_work_items(ids[:limit]))


def find_similar_closed(args: dict[str, Any], client: TfsClient, project_name: str) -> dict[str, Any]:
    product_name = str(args.get("productName") or "").strip()
    if not product_name:
        raise ValueError("productName 为必填")

    top = min(max(int(args.get("top") or DEFAULT_TOP), 1), MAX_TOP)
    area = args.get("areaPathUnder")

    groups: list[list[str]] = []
    if args.get("keywordGroups"):
        for g in args["keywordGroups"]:
            lst = normalize_keywords(g)
            if lst:
                groups.append(lst)
    elif args.get("keywords") or args.get("searchText"):
        lst = normalize_keywords(args.get("keywords") or args.get("searchText") or "")
        if lst:
            groups.append(lst)
    if not groups:
        raise ValueError("需要 keywordGroups（数组）或 keywords / searchText")

    if len(groups) == 1:
        items = run_one_query(client, project_name, product_name, area, groups[0], top)
        return {"total": len(items), "items": items, "keywordGroupCount": 1}

    id_to_item: dict[int, dict[str, Any]] = {}
    id_to_count: dict[int, int] = {}
    per_group = min(max(top * 2, top), MAX_TOP)
    for kw in groups:
        for item in run_one_query(client, project_name, product_name, area, kw, per_group):
            iid = int(item["id"])
            id_to_count[iid] = id_to_count.get(iid, 0) + 1
            id_to_item.setdefault(iid, item)

    merged = sorted(
        id_to_item.values(),
        key=lambda x: (-id_to_count.get(int(x["id"]), 0), x.get("changedDate") or ""),
    )[:top]
    return {"total": len(merged), "items": merged, "keywordGroupCount": len(groups)}
