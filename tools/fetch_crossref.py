#!/usr/bin/env python
# -*- coding: utf-8 -*-
"""
从 Crossref 抓取真实会议报告元数据（type=proceedings-article）。

为什么要这个脚本：
  演示库需要"真实的讲座标题/主讲人/主办方/地点/时间"，而这些东西不在公网
  任何"讲座数据库"里。最接近、且完全合规的开放源是 Crossref：它收录了全球
  会议录里每一篇报告（proceedings-article），自带标题、作者、会议名、会议
  举办城市、出版年月、DOI。把一条会议报告映射成一条"讲座"，标题与主讲人是
  真的，DOI 可回溯，答辩时经得起追问。

用法：
  python fetch_crossref.py --target 300000 --out ../.data/lectures_raw.jsonl
  支持断点续传：游标存在 <out>.cursor 里，中断后重跑同一命令会继续。

合规说明：
  - 只取公开元数据，不触碰任何个人信息；
  - 带 mailto 进入 Crossref polite pool，请求间隔默认 0.15s；
  - 失败重试 3 次，仍失败则记录并跳过，不阻塞整体。
"""
import argparse
import gzip
import json
import os
import sys
import time
import urllib.parse
import urllib.request
import urllib.error

API = "https://api.crossref.org/works"
SELECT = ",".join([
    "DOI", "title", "author", "container-title", "event", "publisher",
    "published", "issued", "published-print", "created", "subject", "type", "URL",
])
UA = "LSP-demo-dataset/1.0 (mailto:demo@example.com)"


def fetch_page(cursor, rows):
    params = {
        "filter": "type:proceedings-article",
        "rows": str(rows),
        "cursor": cursor,
        "select": SELECT,
        "mailto": "demo@example.com",
    }
    url = API + "?" + urllib.parse.urlencode(params)
    req = urllib.request.Request(url, headers={"User-Agent": UA, "Accept-Encoding": "gzip"})
    for attempt in range(3):
        try:
            with urllib.request.urlopen(req, timeout=90) as resp:
                raw = resp.read()
                if resp.headers.get("Content-Encoding") == "gzip":
                    raw = gzip.decompress(raw)
                return json.loads(raw.decode("utf-8"))
        except (urllib.error.URLError, urllib.error.HTTPError, TimeoutError) as exc:
            wait = 2 ** attempt
            print(f"  [warn] 请求失败({exc})，{wait}s 后重试", flush=True)
            time.sleep(wait)
    return None


def norm_author(item):
    """取第一作者作为主讲人；Crossref 的作者名是名+姓，中文场景直接拼。"""
    authors = item.get("author") or []
    if not authors:
        return "佚名", ""
    first = authors[0]
    given = (first.get("given") or "").strip()
    family = (first.get("family") or "").strip()
    name = (given + " " + family).strip() or first.get("name") or "佚名"
    aff = ""
    for a in first.get("affiliation") or []:
        if a.get("name"):
            aff = a["name"].strip()
            break
    return name, aff


def norm_date(item):
    """published 一般是 {'date-parts': [[2016, 11]]}，缺月日就补 1。"""
    # 老记录常常没有 published，只有 issued / published-print / created，逐个兜底
    parts = [None]
    for key in ("published", "issued", "published-print", "created"):
        node = item.get(key) or {}
        candidate = (node.get("date-parts") or [[None]])[0]
        if candidate and candidate[0]:
            parts = candidate
            break
    year = parts[0] if len(parts) > 0 and parts[0] else None
    month = parts[1] if len(parts) > 1 and parts[1] else 1
    day = parts[2] if len(parts) > 2 and parts[2] else 1
    if not year:
        return None
    return f"{int(year):04d}-{int(month):02d}-{int(day):02d}"


def main():
    ap = argparse.ArgumentParser()
    ap.add_argument("--target", type=int, default=300000, help="目标条数")
    ap.add_argument("--rows", type=int, default=1000, help="每页条数（Crossref 上限 1000）")
    ap.add_argument("--out", default="../.data/lectures_raw.jsonl", help="输出 jsonl 路径")
    ap.add_argument("--cursor-file", default=None, help="游标文件，默认 <out>.cursor")
    ap.add_argument("--sleep", type=float, default=0.15, help="每页间隔秒数")
    args = ap.parse_args()

    out_path = os.path.abspath(args.out)
    os.makedirs(os.path.dirname(out_path), exist_ok=True)
    cursor_path = args.cursor_file or (out_path + ".cursor")

    cursor = "*"
    written = 0
    if os.path.exists(cursor_path):
        with open(cursor_path, "r", encoding="utf-8") as f:
            saved = json.load(f)
        cursor = saved.get("cursor", "*")
        written = saved.get("written", 0)
        print(f"续传：已写入 {written} 条，从游标继续", flush=True)

    seen_doi = set()
    if os.path.exists(out_path) and written > 0:
        # 续传时把已有 DOI 读进内存去重（30 万条约 20MB，可接受）
        with open(out_path, "r", encoding="utf-8") as f:
            for line in f:
                try:
                    seen_doi.add(json.loads(line)["doi"])
                except Exception:
                    continue

    mode = "a" if written > 0 else "w"
    started = time.time()
    empty_pages = 0

    with open(out_path, mode, encoding="utf-8") as out:
        while written < args.target:
            page = fetch_page(cursor, args.rows)
            if page is None:
                print("  [error] 连续 3 次失败，中止（可重跑续传）", flush=True)
                break
            items = page.get("message", {}).get("items", [])
            next_cursor = page.get("message", {}).get("next-cursor")
            if not items:
                empty_pages += 1
                if empty_pages >= 3:
                    print("  没有更多数据了", flush=True)
                    break
            else:
                empty_pages = 0
                for it in items:
                    doi = it.get("DOI")
                    if not doi or doi in seen_doi:
                        continue
                    title = (it.get("title") or [""])[0].strip()
                    if not title:
                        continue
                    speaker, aff = norm_author(it)
                    event = it.get("event") or {}
                    container = (it.get("container-title") or [""])
                    rec = {
                        "doi": doi,
                        "title": title,
                        "speaker": speaker,
                        "speaker_affiliation": aff,
                        "event_name": (event.get("name") or (container[0] if container else "") or "").strip(),
                        "event_location": (event.get("location") or "").strip(),
                        "publisher": (it.get("publisher") or "").strip(),
                        "published": norm_date(it),
                        "subject": ";".join(it.get("subject") or []),
                        "url": it.get("URL") or ("https://doi.org/" + doi),
                    }
                    out.write(json.dumps(rec, ensure_ascii=False) + "\n")
                    seen_doi.add(doi)
                    written += 1
                    if written >= args.target:
                        break
                out.flush()

            if next_cursor:
                cursor = next_cursor
            with open(cursor_path, "w", encoding="utf-8") as f:
                json.dump({"cursor": cursor, "written": written}, f)

            cost = time.time() - started
            rate = written / cost if cost else 0
            print(f"  {written}/{args.target}  用时 {cost/60:.1f} 分钟  速度 {rate:.0f} 条/秒", flush=True)
            time.sleep(args.sleep)

    print(f"完成：共 {written} 条 -> {out_path}", flush=True)
    return 0


if __name__ == "__main__":
    sys.exit(main())
