#!/usr/bin/env python
# -*- coding: utf-8 -*-
"""
把 gen_*.py 产出的 TSV 按外键顺序灌进库（对 load_chunked.py 的薄封装）。

为什么单独写一个：每张表的列顺序在 LOAD DATA 里必须写死，写错一列不会报错，
只会把"签到时间"灌进"签到码"里，事后极难发现。这里统一维护一份列表，
避免每个组员各自手抄命令行。

前置：
  1. 已执行 database/schema.sql 建表；
  2. 已执行 database/seed.sql（场馆、座位、分类等基础数据）；
  3. TSV 由 gen_users / gen_lectures / gen_regs 生成在 ./data 下。

用法：
  set LSP_DB_PASSWORD=你的密码
  python load_all.py
  python load_all.py --only registration --user root --password xxx
"""
import argparse
import os
import subprocess
import sys

HERE = os.path.dirname(os.path.abspath(__file__))

# 列顺序 = 表结构顺序，和 gen_*.py 写文件时的顺序一一对应（改动任一侧都要同步改这里）
TABLES = [
    ("sys_user", "sys_user.tsv",
     "id,username,password,real_name,role_code,student_no,employee_no,college,class_name,"
     "phone,email,avatar,status,last_login_time,deleted,create_time,update_time"),
    ("lecture", "lectures.tsv",
     "id,title,speaker,speaker_title,organizer_id,category_id,location,venue_id,start_time,"
     "end_time,capacity,status,sign_code,cover_url,description,data_source,source_id,"
     "event_name,event_location,deleted,create_time,update_time"),
    ("registration", "registrations.tsv",
     "id,lecture_id,user_id,status,queue_no,seat_no,seat_assign_type,data_source,applied_at,"
     "approved_by,approved_at,remark,deleted,create_time,update_time"),
    ("checkin_record", "checkins.tsv",
     "id,registration_id,lecture_id,checkin_code,checkin_time,checkin_method,operator_id,"
     "create_time,update_time,deleted"),
    ("feedback", "feedbacks.tsv",
     "id,registration_id,lecture_id,score,content,anonymous,create_time,update_time,deleted"),
]


def main():
    ap = argparse.ArgumentParser()
    ap.add_argument("--data-dir", default=os.path.join(HERE, "data"))
    ap.add_argument("--only", default=None, help="只导某张表，比如 registration")
    ap.add_argument("--chunk", default="100000")
    ap.add_argument("--user", default=os.environ.get("LSP_DB_USER", "root"))
    ap.add_argument("--password", default=os.environ.get("LSP_DB_PASSWORD", ""))
    ap.add_argument("--db", default=os.environ.get("LSP_DB", "LectureSignPlatform"))
    ap.add_argument("--mysql", default=os.environ.get("LSP_MYSQL", ""))
    args = ap.parse_args()

    python = sys.executable
    for table, fname, columns in TABLES:
        if args.only and table != args.only:
            continue
        path = os.path.join(args.data_dir, fname)
        if not os.path.exists(path):
            print(f"[skip] {table}: 找不到 {path}", flush=True)
            continue
        cmd = [python, os.path.join(HERE, "load_chunked.py"),
               "--table", table, "--file", path, "--columns", columns,
               "--chunk", args.chunk, "--user", args.user,
               "--password", args.password, "--db", args.db]
        if args.mysql:
            cmd += ["--mysql", args.mysql]
        print(f"[load] {table} <- {fname}", flush=True)
        r = subprocess.run(cmd)
        if r.returncode != 0:
            print(f"[fail] {table} 导入失败，先修上一张表再继续", flush=True)
            sys.exit(r.returncode)
    print("全部完成。接着跑 tools/backfill_status_log.py 补报名轨迹。", flush=True)


if __name__ == "__main__":
    main()