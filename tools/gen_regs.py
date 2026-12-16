#!/usr/bin/env python
# -*- coding: utf-8 -*-
"""
生成报名 / 签到 / 评价记录（SIMULATED）。

分布设计（让统计图看起来像真的，而不是均匀噪声）：
  - 报名人数：按讲座名额与时间随机 2~8 人，热门讲座（名额大）报名略多；
  - 状态：已结束的讲座以 ATTENDED / NO_SHOW 为主，未来的讲座以 REGISTERED 为主；
  - 签到时间：围绕开讲时间做正态分布，大部分提前 5~30 分钟，少数迟到；
  - 评分：以 4 分为众数的正态分布，最低 2 分，不会出现全是 5 分的假数据。

输出（tab 分隔，NULL 用 \\N）：
  registrations.tsv  checkins.tsv  feedbacks.tsv

用法：
  python gen_regs.py --meta C:/lspdata/lectures_meta.tsv --out-dir C:/lspdata
"""
import argparse
import os
import random
from datetime import datetime, timedelta

REG_BASE = 50_000_000
CHK_BASE = 60_000_000
FB_BASE = 70_000_000
STU_LO, STU_HI = 2_000_001, 2_080_000

FEEDBACK_TEMPLATES = [
    "内容扎实，主讲人对细节讲得很清楚，收获很大。",
    "选题有价值，如果能多留一些提问时间会更好。",
    "案例贴近实际，听完对本方向有了整体认识。",
    "时间安排略紧，后半部分节奏偏快。",
    "现场组织有序，签到和入座都很顺畅。",
    "希望后续能有配套的资料或录播可以回看。",
    "主讲人思路清晰，PPT 信息密度合适。",
    "整体不错，场地音效稍有回声。",
]


def fmt(dt):
    return dt.strftime("%Y-%m-%d %H:%M:%S")


def main():
    ap = argparse.ArgumentParser()
    ap.add_argument("--meta", default="./data/lectures_meta.tsv")
    ap.add_argument("--out-dir", default="./data")
    ap.add_argument("--seed", type=int, default=20261211)
    args = ap.parse_args()

    rng = random.Random(args.seed)
    now = datetime.now()

    lectures = []
    with open(args.meta, "r", encoding="utf-8") as f:
        for line in f:
            parts = line.rstrip("\n").split("\t")
            if len(parts) < 4:
                continue
            lid, cap, st, status = int(parts[0]), int(parts[1]), parts[2], int(parts[3])
            start = datetime.strptime(st, "%Y-%m-%d %H:%M:%S")
            lectures.append((lid, cap, start, status))

    reg_path = os.path.join(args.out_dir, "registrations.tsv")
    chk_path = os.path.join(args.out_dir, "checkins.tsv")
    fb_path = os.path.join(args.out_dir, "feedbacks.tsv")

    reg_id = REG_BASE
    chk_id = CHK_BASE
    fb_id = FB_BASE
    n_reg = n_chk = n_fb = 0
    pool = list(range(STU_LO, STU_HI + 1))

    with open(reg_path, "w", encoding="utf-8", newline="") as rf, \
            open(chk_path, "w", encoding="utf-8", newline="") as cf, \
            open(fb_path, "w", encoding="utf-8", newline="") as ff:
        for lid, cap, start, status in lectures:
            past = start < now
            if past:
                # 名额越大越"热门"，但封顶 9 人，避免百万级爆炸
                k = min(9, max(2, int(rng.gauss(4.2, 1.6)) + (1 if cap >= 250 else 0)))
            else:
                k = min(7, max(1, int(rng.gauss(3.2, 1.4))))
            chosen = rng.sample(pool, k)

            for uid in chosen:
                if past:
                    roll = rng.random()
                    if roll < 0.52:
                        reg_status = "ATTENDED"
                    elif roll < 0.68:
                        reg_status = "EVALUATED"
                    elif roll < 0.74:
                        reg_status = "CHECKED_IN"
                    elif roll < 0.94:
                        reg_status = "NO_SHOW"
                    else:
                        reg_status = "CANCELLED"
                else:
                    roll = rng.random()
                    reg_status = "REGISTERED" if roll < 0.9 else ("WAITLISTED" if roll < 0.96 else "CANCELLED")

                applied = start - timedelta(days=rng.randint(1, 21), minutes=rng.randint(0, 600))
                approved_by = r"\N"
                approved_at = r"\N"
                if reg_status in ("ATTENDED", "EVALUATED", "CHECKED_IN"):
                    approved_by = rng.randint(3_000_001, 3_001_200)
                    approved_at = fmt(applied + timedelta(hours=rng.randint(1, 20)))

                reg_id += 1
                # registration(id, lecture_id, user_id, status, queue_no, seat_no, seat_assign_type,
                #   data_source, applied_at, approved_by, approved_at, remark, deleted, create_time, update_time)
                rf.write("\t".join(str(x) for x in [
                    reg_id, lid, uid, reg_status, r"\N", r"\N", r"\N",
                    "SIMULATED", fmt(applied), approved_by, approved_at, r"\N", 0,
                    fmt(applied), fmt(applied),
                ]) + "\n")
                n_reg += 1

                if reg_status in ("ATTENDED", "EVALUATED", "CHECKED_IN"):
                    # 正态分布：均值提前 12 分钟，标准差 15 分钟，允许少量迟到
                    delta = max(-20, min(60, int(rng.gauss(12, 15))))
                    checkin_at = start - timedelta(minutes=delta)
                    chk_id += 1
                    # checkin_record(id, registration_id, lecture_id, checkin_code, checkin_time,
                    #   checkin_method, operator_id, create_time, update_time, deleted)
                    cf.write("\t".join(str(x) for x in [
                        chk_id, reg_id, lid,
                        "".join(rng.choice("ABCDEFGHJKLMNPQRSTUVWXYZ23456789") for _ in range(8)),
                        fmt(checkin_at), rng.choice([1, 1, 1, 2]),
                        rng.randint(3_000_001, 3_001_200),
                        fmt(checkin_at), fmt(checkin_at), 0,
                    ]) + "\n")
                    n_chk += 1

                if reg_status == "EVALUATED":
                    score = min(5, max(2, int(round(rng.gauss(4.2, 0.8)))))
                    fb_id += 1
                    content = rng.choice(FEEDBACK_TEMPLATES)
                    commented = start + timedelta(hours=rng.randint(1, 48))
                    # feedback(id, registration_id, lecture_id, score, content, anonymous,
                    #   create_time, update_time, deleted)
                    ff.write("\t".join(str(x) for x in [
                        fb_id, reg_id, lid, score, content, rng.choice([0, 0, 0, 1]),
                        fmt(commented), fmt(commented), 0,
                    ]) + "\n")
                    n_fb += 1

            if n_reg % 100000 < k:
                print(f"  进度：{n_reg} 条报名", flush=True)

    print(f"完成：报名 {n_reg} 条，签到 {n_chk} 条，评价 {n_fb} 条")


if __name__ == "__main__":
    main()
