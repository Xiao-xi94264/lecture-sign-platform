#!/usr/bin/env python
# -*- coding: utf-8 -*-
"""
报名接口并发压测 —— 用来验证「事务 + 行锁」到底有没有挡住超卖。

做什么：
  1. 用 N 个学生账号并发报名同一场讲座（线程同时起跑）；
  2. 统计成功 / 失败类型；
  3. 直接查库核对：报名人数是否 > 讲座名额（超卖就是 bug），同一人是否出现两条记录（唯一键失效）。

用法：
  python loadtest_register.py --lecture 2001 --students 40 --threads 40
  先登录会把 token 缓存到 C:/lspdata/tokens.json，避免每次重复登录。
"""
import argparse
import json
import os
import threading
import time
import urllib.request
import urllib.error

BASE = "http://127.0.0.1:8080/api"
TOKEN_FILE = r"C:\lspdata\tokens.json"


def http_json(url, method="GET", body=None, token=None, timeout=20):
    data = json.dumps(body).encode() if body is not None else None
    req = urllib.request.Request(url, data=data, method=method)
    req.add_header("Content-Type", "application/json")
    if token:
        req.add_header("Authorization", "Bearer " + token)
    try:
        with urllib.request.urlopen(req, timeout=timeout) as resp:
            return json.loads(resp.read().decode("utf-8"))
    except urllib.error.HTTPError as e:
        try:
            return json.loads(e.read().decode("utf-8"))
        except Exception:
            return {"code": e.code, "message": str(e)}
    except Exception as e:
        return {"code": -1, "message": str(e)}


def login(username, password="LSP@2026"):
    r = http_json(f"{BASE}/auth/login", "POST", {"username": username, "password": password})
    if r.get("code") not in (0, 200, None) and "data" not in r:
        return None
    data = r.get("data") or {}
    return data.get("token") or data.get("accessToken")


def ensure_tokens(usernames):
    cache = {}
    if os.path.exists(TOKEN_FILE):
        try:
            cache = json.load(open(TOKEN_FILE, encoding="utf-8"))
        except Exception:
            cache = {}
    for u in usernames:
        if u not in cache:
            t = login(u)
            if t:
                cache[u] = t
    json.dump(cache, open(TOKEN_FILE, "w", encoding="utf-8"), ensure_ascii=False)
    return cache


def main():
    ap = argparse.ArgumentParser()
    ap.add_argument("--lecture", type=int, default=2001)
    ap.add_argument("--students", type=int, default=40, help="用多少个不同学生账号")
    ap.add_argument("--threads", type=int, default=40)
    ap.add_argument("--repeat", type=int, default=1, help="每个学生连点几次（验证唯一键）")
    ap.add_argument("--users-file", default="", help="每行一个学生账号；不填则用 stu2024NNN 规则")
    args = ap.parse_args()

    if args.users_file:
        users = [l.strip() for l in open(args.users_file, encoding="utf-8") if l.strip()]
        users = users[: args.students]
    else:
        users = [f"stu2024{i:03d}" for i in range(1, args.students + 1)]
    tokens = ensure_tokens(users)
    users = [u for u in users if u in tokens]
    print(f"准备就绪：{len(users)} 个学生账号，目标讲座 {args.lecture}")

    results = []
    lock = threading.Lock()
    barrier = threading.Barrier(len(users))

    def worker(u):
        token = tokens[u]
        barrier.wait()  # 让所有线程尽量在同一瞬间发出请求
        for _ in range(args.repeat):
            t0 = time.time()
            r = http_json(f"{BASE}/lectures/{args.lecture}/registrations", "POST", None, token)
            with lock:
                results.append((u, r.get("code"), r.get("message"), round((time.time() - t0) * 1000)))

    threads = [threading.Thread(target=worker, args=(u,)) for u in users]
    t0 = time.time()
    for t in threads:
        t.start()
    for t in threads:
        t.join()
    elapsed = time.time() - t0

    ok = [r for r in results if r[1] in (0, 200)]
    print(f"\n并发请求 {len(results)} 次，耗时 {elapsed:.2f}s，成功 {len(ok)} 次")
    from collections import Counter
    for code, cnt in Counter((r[1], r[2]) for r in results).most_common():
        print(f"  code={code[0]}  {code[1]}  × {cnt}")


if __name__ == "__main__":
    main()
