"""TFS REST 客户端。"""
from __future__ import annotations

import base64
import re
from typing import Any

import requests

from .config import TfsProjectConfig

API_VERSION = "4.1"
BATCH_SIZE = 200
WORK_ITEM_ID_FROM_URL = re.compile(r"/workitems?/(\d+)(?:\?|$|/)", re.I)


class TfsClient:
    def __init__(self, cfg: TfsProjectConfig) -> None:
        self.cfg = cfg
        path = f"{cfg.collection}/{cfg.project}"
        self.project_api = f"{cfg.url}/{path}/_apis"
        self.collection_api = f"{cfg.url}/{cfg.collection}/_apis"
        self.project_web = f"{cfg.url}/{path}"
        self.collection_web = f"{cfg.url}/{cfg.collection}"

    def _auth(self) -> dict[str, str]:
        token = base64.b64encode(f":{self.cfg.pat}".encode()).decode()
        return {"Authorization": f"Basic {token}"}

    def _request(
        self,
        method: str,
        url: str,
        *,
        json_body: Any = None,
        data: bytes | None = None,
        content_type: str = "application/json",
        patch: bool = False,
    ) -> Any:
        headers = {**self._auth(), "Content-Type": content_type}
        if patch:
            headers["Content-Type"] = "application/json-patch+json"
        resp = requests.request(
            method,
            url,
            headers=headers,
            json=json_body if json_body is not None and data is None else None,
            data=data,
            timeout=120,
        )
        text = resp.text or ""
        if not resp.ok:
            msg = f"TFS API {resp.status_code}: {resp.reason}"
            try:
                body = resp.json()
                if isinstance(body, dict) and body.get("message"):
                    msg = str(body["message"])
            except Exception:
                if text:
                    msg += f" - {text[:200]}"
            raise RuntimeError(msg)
        if not text:
            return None
        return resp.json()

    def get_query_by_id(self, query_id: str) -> dict[str, Any]:
        url = (
            f"{self.project_api}/wit/queries/{query_id}"
            f"?$expand=wiql&api-version={API_VERSION}"
        )
        return self._request("GET", url)

    def run_wiql(self, wiql: str, top: int = 200) -> dict[str, Any]:
        url = f"{self.project_api}/wit/wiql?api-version={API_VERSION}&$top={top}"
        return self._request("POST", url, json_body={"query": wiql})

    def get_work_item(self, wid: int, expand: str = "relations") -> dict[str, Any]:
        url = f"{self.project_api}/wit/workitems/{wid}?$expand={expand}&api-version={API_VERSION}"
        return self._request("GET", url)

    def get_work_items(self, ids: list[int], expand: str = "relations") -> list[dict[str, Any]]:
        if not ids:
            return []
        out: list[dict[str, Any]] = []
        for i in range(0, len(ids), BATCH_SIZE):
            batch = ids[i : i + BATCH_SIZE]
            id_list = ",".join(str(x) for x in batch)
            url = (
                f"{self.project_api}/wit/workitems?ids={id_list}"
                f"&$expand={expand}&api-version={API_VERSION}"
            )
            result = self._request("GET", url) or {}
            out.extend(result.get("value") or [])
        return out

    def list_repositories(self) -> list[dict[str, Any]]:
        url = f"{self.project_api}/git/repositories?api-version={API_VERSION}"
        result = self._request("GET", url) or {}
        return result.get("value") or []

    def search_work_item_ids(self, search_text: str, top: int = 100) -> list[int]:
        url = f"{self.collection_web}/_api/_search/postWorkItemQuery?__v=5"
        body = {
            "searchText": (search_text or "*").strip() or "*",
            "scope": "Team Foundation Server",
            "filters": "",
            "skipResults": 0,
            "takeResults": top,
            "sortOptions": "",
        }
        headers = {**self._auth(), "Content-Type": "application/json"}
        resp = requests.post(url, headers=headers, json=body, timeout=120)
        if not resp.ok:
            raise RuntimeError(f"TFS Search 不可用 ({resp.status_code})")
        parsed = resp.json()
        ids: list[int] = []
        raw = parsed.get("results")
        items = raw if isinstance(raw, list) else (raw or {}).get("values") or []
        for item in items:
            if not isinstance(item, dict):
                continue
            wid = item.get("id")
            if wid is None and isinstance(item.get("document"), dict):
                wid = item["document"].get("id")
            if wid is not None:
                ids.append(int(wid))
        return ids

    def get_work_item_types(self, project_override: str | None = None) -> list[dict[str, Any]]:
        base = self.project_api
        if project_override:
            base = f"{self.cfg.url}/{self.cfg.collection}/{project_override}/_apis"
        url = f"{base}/wit/workitemtypes?api-version={API_VERSION}"
        result = self._request("GET", url) or {}
        return result.get("value") or []

    def resolve_work_item_type(self, type_name: str, project_override: str | None = None) -> str:
        trimmed = (type_name or "").replace("$", "").strip()
        mapping = {
            "Task": "任务",
            "User Story": "用户故事",
            "Feature": "功能",
            "Issue": "问题",
            "Bug": "Bug",
        }
        types = self.get_work_item_types(project_override)
        if types:
            for t in types:
                if t.get("name") == trimmed or t.get("referenceName") == trimmed:
                    return str(t.get("name"))
            mapped = mapping.get(trimmed)
            if mapped:
                for t in types:
                    if t.get("name") == mapped:
                        return mapped
        return trimmed

    def create_work_item(
        self,
        work_item_type: str,
        fields: list[dict[str, Any]],
        project_override: str | None = None,
    ) -> dict[str, Any]:
        base = self.project_api
        if project_override:
            base = f"{self.cfg.url}/{self.cfg.collection}/{project_override}/_apis"
        resolved = self.resolve_work_item_type(work_item_type, project_override)
        wit = resolved if resolved.startswith("$") else f"${resolved}"
        url = f"{base}/wit/workitems/{requests.utils.quote(wit, safe='')}?api-version={API_VERSION}"
        patch = [{"op": "add", "path": f["path"], "value": f["value"]} for f in fields]
        return self._request("POST", url, json_body=patch, patch=True)

    def upload_attachment(self, file_name: str, content: bytes) -> dict[str, str]:
        url = (
            f"{self.project_api}/wit/attachments"
            f"?fileName={requests.utils.quote(file_name)}&api-version={API_VERSION}"
        )
        result = self._request(
            "POST", url, data=content, content_type="application/octet-stream"
        )
        if not result or not result.get("url"):
            raise RuntimeError("附件上传响应无效")
        return {"id": str(result.get("id", "")), "url": str(result["url"])}

    def patch_work_item(self, wid: int, patch: list[dict[str, Any]]) -> None:
        url = f"{self.project_api}/wit/workitems/{wid}?api-version={API_VERSION}"
        self._request("PATCH", url, json_body=patch, patch=True)

    def add_attachment_to_work_item(self, wid: int, attachment_url: str, comment: str = "") -> None:
        value: dict[str, Any] = {"rel": "AttachedFile", "url": attachment_url}
        if comment:
            value["attributes"] = {"comment": comment}
        self.patch_work_item(wid, [{"op": "add", "path": "/relations/-", "value": value}])

    def update_tags(self, wid: int, tags: list[str], merge: bool = True) -> None:
        value: str
        if merge:
            wi = self.get_work_item(wid, expand="none")
            existing = (wi.get("fields") or {}).get("System.Tags") or ""
            parts = {t.strip() for t in existing.split(";") if t.strip()}
            for t in tags:
                if t.strip():
                    parts.add(t.strip())
            value = "; ".join(sorted(parts))
        else:
            value = "; ".join(t.strip() for t in tags if t.strip())
        self.patch_work_item(wid, [{"op": "replace", "path": "/fields/System.Tags", "value": value}])

    def update_fields(self, wid: int, fields: dict[str, str]) -> None:
        patch = [{"op": "add", "path": f"/fields/{k}", "value": v} for k, v in fields.items()]
        self.patch_work_item(wid, patch)

    def add_comment(self, wid: int, comment: str) -> None:
        self.patch_work_item(
            wid,
            [{"op": "add", "path": "/fields/System.History", "value": comment}],
        )

    def work_item_web_url(self, wid: int) -> str:
        return f"{self.project_web}/_workitems/edit/{wid}"

    @staticmethod
    def collect_wiql_ids(result: dict[str, Any]) -> list[int]:
        ids: list[int] = []
        for w in result.get("workItems") or []:
            if w.get("id") is not None:
                ids.append(int(w["id"]))
        for r in result.get("workItemRelations") or []:
            for key in ("target", "source"):
                node = r.get(key) or {}
                if node.get("id") is not None:
                    ids.append(int(node["id"]))
        return list(dict.fromkeys(ids))

    @staticmethod
    def parse_child_relations(wi: dict[str, Any]) -> tuple[list[int], list[dict[str, Any]]]:
        child_ids: list[int] = []
        links: list[dict[str, Any]] = []
        for r in wi.get("relations") or []:
            rel = (r.get("rel") or "").lower()
            url = r.get("url") or ""
            m = WORK_ITEM_ID_FROM_URL.search(url)
            if ("hierarchy" in rel or rel == "child") and m:
                child_ids.append(int(m.group(1)))
            else:
                links.append(
                    {
                        "rel": r.get("rel"),
                        "url": url,
                        "comment": (r.get("attributes") or {}).get("comment")
                        or (r.get("attributes") or {}).get("name"),
                    }
                )
        return child_ids, links
