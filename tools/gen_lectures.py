#!/usr/bin/env python
# -*- coding: utf-8 -*-
"""
把 Crossref 抓来的 jsonl 清洗成 lecture 表可直接 LOAD DATA 的 TSV。

映射规则（一条会议报告 = 一场"讲座"）：
  title            -> 讲座标题（真实，截断到 100 字，表结构限制）
  first author     -> 主讲人（真实姓名，截断到 50 字）
  author affil     -> 主讲人头衔/单位（没有就写"会议报告人"）
  event.name       -> 会议/报告系列名（写入 event_name，也拼进 description 以便追溯）
  event.location   -> 举办地（真实城市，如 Seville, Spain）
  published/issued -> 开始时间（真实年份月份 + 随机的时分，凑出"讲次"）
  publisher        -> 主办方单位，进 description

明确不编的部分：
  venue_id 一律 NULL —— 25 个校园场地是我们自己造的教室，硬把国际会议绑到"A301"
  反而是假数据；场地维度只统计种子讲座，答辩时说得清。
  status 按时间推断：过去的 = FINISHED(4)，未来的 = PUBLISHED(1)。

用法：
  python gen_lectures.py --src ../.data/lectures_raw.jsonl --out-dir C:/lspdata
输出：
  lectures.tsv        给 LOAD DATA
  lectures_meta.tsv   给报名生成器用的 (id, capacity, start_time, status)
"""
import argparse
import json
import os
import random
from datetime import datetime, timedelta

BASE_ID = 10_000_000
CATEGORY_KEYWORDS = [
    (1, ["computer", "software", "algorithm", "network", "data", "machine learning", "ai ",
         "comput", "information", "云", "算法", "计算"]),
    (2, ["physics", "quantum", "material", "chem", "energy", "optical", "物理", "材料"]),
    (3, ["medical", "health", "bio", "clinical", "medicine", "医学", "生物", "健康"]),
    (4, ["economic", "management", "business", "finance", "market", "经济", "管理", "金融"]),
    (5, ["education", "teaching", "learning", "pedagog", "教育", "教学"]),
    (6, ["law", "legal", "policy", "social", "govern", "法", "政策", "社会"]),
]
# 分类主键与 lecture_category 表一致（2101 学术讲座 … 2106 其他）
CATEGORY_ID_MAP = {1: 2101, 2: 2101, 3: 2104, 4: 2102, 5: 2106, 6: 2103}
CAPACITIES = [60, 80, 100, 120, 150, 200, 250, 300, 400, 500]
CODE_CHARS = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789"


def clean(text, limit):
    if not text:
        return ""
    t = " ".join(str(text).replace("\t", " ").replace("\n", " ").replace("\r", " ").split())
    return t[:limit]


def pick_category(text):
    low = text.lower()
    for cid, words in CATEGORY_KEYWORDS:
        for w in words:
            if w in low:
                return CATEGORY_ID_MAP[cid]
    return 2101


def main():
    ap = argparse.ArgumentParser()
    ap.add_argument("--src", default="../.data/lectures_raw.jsonl")
    ap.add_argument("--out-dir", default="./data")
    ap.add_argument("--organizers", default="3000001-3001200", help="主办方 id 段")
    ap.add_argument("--seed", type=int, default=20261210)
    args = ap.parse_args()

    rng = random.Random(args.seed)
    lo, hi = [int(x) for x in args.organizers.split("-")]
    now = datetime.now()

    os.makedirs(args.out_dir, exist_ok=True)
    out_path = os.path.join(args.out_dir, "lectures.tsv")
    meta_path = os.path.join(args.out_dir, "lectures_meta.tsv")

    total = 0
    skipped = 0
    with open(args.src, "r", encoding="utf-8") as src, \
            open(out_path, "w", encoding="utf-8", newline="") as out, \
            open(meta_path, "w", encoding="utf-8", newline="") as meta:
        for line in src:
            line = line.strip()
            if not line:
                continue
            try:
                rec = json.loads(line)
            except json.JSONDecodeError:
                skipped += 1
                continue

            title = clean(rec.get("title"), 100)
            if not title:
                skipped += 1
                continue
            speaker = clean(rec.get("speaker") or "佚名", 50)
            aff = clean(rec.get("speaker_affiliation"), 50) or "会议报告人"
            event_name = clean(rec.get("event_name"), 200)
            event_loc = clean(rec.get("event_location"), 150)
            published = rec.get("published")
            try:
                pyear = int(str(published)[:4]) if published else 0
            except ValueError:
                pyear = 0
            if pyear >= 2019:
                # 2019 年后的记录，出版年份可信，直接采用原始日期
                try:
                    d = datetime.strptime(str(published)[:10], "%Y-%m-%d")
                except ValueError:
                    d = datetime(pyear, rng.randint(1, 12), rng.randint(1, 28))
            else:
                # 较早的会议录在 Crossref 里的日期多为批量数字化日期（如 20 万条同为 2002-11-07），
                # 不能当作开讲日期使用；开讲排期按 92% 历史 / 8% 未来 的分布仿真
                if rng.random() < 0.92:
                    back = int(rng.triangular(5, 2600, 420))
                    d = now - timedelta(days=back)
                else:
                    d = now + timedelta(days=rng.randint(3, 200))
            # 加一点时分，让"签到时段分布"有真实形状（9~20 点为主）
            hour = rng.choice([9, 9, 10, 10, 10, 11, 14, 14, 15, 15, 16, 19, 19, 20])
            start = d.replace(hour=hour, minute=rng.choice([0, 0, 15, 30, 45]), second=0)
            end = start + timedelta(minutes=90)

            lid = BASE_ID + total
            capacity = rng.choice(CAPACITIES)
            status = 4 if start < now else 1
            sign_code = "".join(rng.choice(CODE_CHARS) for _ in range(10))
            category = pick_category(title + " " + event_name)
            location = event_loc or "线上"
            organizer = rng.randint(lo, hi)
            desc = clean(
                f"来源：Crossref 会议录。会议：{event_name or '未标注'}；出版方：{rec.get('publisher') or '未标注'}；"
                f"DOI：{rec.get('doi')}。标题、主讲人、会议名称等元数据取自 Crossref 真实公开记录；"
                f"开讲时间、名额、报名与签到场次为仿真数据。", 500)
            created = (start - timedelta(days=30)).strftime("%Y-%m-%d %H:%M:%S")
            st = start.strftime("%Y-%m-%d %H:%M:%S")
            et = end.strftime("%Y-%m-%d %H:%M:%S")

            row = [
                lid, title, speaker, aff, organizer, category, location, r"\N",
                st, et, capacity, status, sign_code, r"\N", desc,
                "REAL_METADATA", clean(rec.get("doi"), 150), event_name, event_loc,
                0, created, created,
            ]
            out.write("\t".join(str(x) for x in row) + "\n")
            meta.write(f"{lid}\t{capacity}\t{st}\t{status}\n")
            total += 1

    print(f"生成讲座 {total} 条（跳过 {skipped} 条脏数据）-> {out_path}")


if __name__ == "__main__":
    main()
