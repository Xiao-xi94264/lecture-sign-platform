#!/usr/bin/env python
# -*- coding: utf-8 -*-
"""
分块 LOAD DATA 导入器（避免一条语句 100 万行、失败回滚一小时的坑）。

为什么需要它：
  MySQL 的 LOAD DATA 是"一个事务"，一旦客户端断开（比如被 PowerShell 超时杀掉），
  InnoDB 要按 undo 一条条回滚，100 万行能回滚一个多小时，期间表被锁死。
  改成每 10 万行一句，最坏情况只回滚 10 万行。

用法：
  set LSP_MYSQL=C:\\Program Files\\MySQL\\MySQL Server 8.0\\bin\\mysql.exe
  python load_chunked.py --table registration --file .\\data\\registrations.tsv \
      --columns id,lecture_id,user_id,status,queue_no,seat_no,seat_assign_type,data_source,applied_at,approved_by,approved_at,remark,deleted,create_time,update_time \
      --chunk 100000 --user root --password 你的密码

连接参数默认从环境变量取，命令行优先：
  LSP_MYSQL      mysql.exe 路径（不填则用 PATH 里的 mysql）
  LSP_DB         库名，默认 LectureSignPlatform
  LSP_DB_HOST    默认 127.0.0.1
  LSP_DB_PORT    默认 3306
  LSP_DB_USER    默认 root
  LSP_DB_PASSWORD
"""
import argparse
import os
import shutil
import subprocess
import tempfile
import time


def main():
    ap = argparse.ArgumentParser()
    ap.add_argument("--table", required=True)
    ap.add_argument("--file", required=True)
    ap.add_argument("--columns", required=True)
    ap.add_argument("--chunk", type=int, default=100000)
    ap.add_argument("--mode", default="INTO", choices=["INTO", "REPLACE"], help="INTO 或 REPLACE")
    ap.add_argument("--mysql", default=os.environ.get("LSP_MYSQL") or "mysql")
    ap.add_argument("--host", default=os.environ.get("LSP_DB_HOST", "127.0.0.1"))
    ap.add_argument("--port", default=os.environ.get("LSP_DB_PORT", "3306"))
    ap.add_argument("--user", default=os.environ.get("LSP_DB_USER", "root"))
    ap.add_argument("--password", default=os.environ.get("LSP_DB_PASSWORD", ""))
    ap.add_argument("--db", default=os.environ.get("LSP_DB", "LectureSignPlatform"))
    ap.add_argument("--chunk-dir", default=None, help="切片临时目录，默认用系统临时目录")
    args = ap.parse_args()
    verb = "REPLACE INTO" if args.mode == "REPLACE" else "INTO"

    chunk_dir = args.chunk_dir or os.path.join(tempfile.gettempdir(), "lsp_chunks")
    os.makedirs(chunk_dir, exist_ok=True)
    total = 0
    t_all = time.time()

    with open(args.file, "r", encoding="utf-8") as src:
        idx = 0
        while True:
            lines = []
            for _ in range(args.chunk):
                line = src.readline()
                if not line:
                    break
                lines.append(line)
            if not lines:
                break
            idx += 1
            chunk_path = os.path.join(chunk_dir, f"{args.table}_{idx:04d}.tsv")
            with open(chunk_path, "w", encoding="utf-8", newline="") as out:
                out.writelines(lines)

            sql = (f"SET foreign_key_checks=0; SET unique_checks=0; "
                   f"LOAD DATA LOCAL INFILE '{chunk_path.replace(chr(92), '/')}' {verb} TABLE {args.table} "
                   f"CHARACTER SET utf8mb4 FIELDS TERMINATED BY '\\t' LINES TERMINATED BY '\\n' "
                   f"({args.columns}); SELECT ROW_COUNT();")
            t0 = time.time()
            cmd = [args.mysql, "--local-infile=1", "-h", str(args.host), "-P", str(args.port),
                   "-u", args.user, "--default-character-set=utf8mb4", "-D", args.db, "-N", "-e", sql]
            if args.password:
                cmd.insert(1, f"-p{args.password}")
            r = subprocess.run(cmd, capture_output=True, text=True,
                               encoding="utf-8", errors="replace")
            loaded = (r.stdout or "").strip().splitlines()
            loaded = loaded[-1] if loaded else "?"
            total += len(lines)
            print(f"  {args.table} 第 {idx} 块：{len(lines)} 行，耗时 {time.time()-t0:.1f}s，累计 {total}"
                  + (f"，错误：{r.stderr.strip()[-200:]}" if r.returncode != 0 else ""), flush=True)
            os.remove(chunk_path)

    print(f"完成 {args.table}：{total} 行，总耗时 {time.time()-t_all:.1f}s", flush=True)


if __name__ == "__main__":
    main()
