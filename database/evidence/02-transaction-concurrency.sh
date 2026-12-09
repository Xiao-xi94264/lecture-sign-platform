#!/usr/bin/env bash
# ============================================================
# 02 事务与并发控制 —— 可复现脚本（owner: lhg 业务 / zjx 证据）
# ============================================================
# 用法（Git Bash，需后端已在 8080 运行、MySQL 已启动）：
#   export MYSQL_PWD=<lsp密码>
#   bash database/evidence/02-transaction-concurrency.sh
#
# 四组实验，对应评分点「事务与并发（3 分）」：
#   A. 应用层并发报名：20 个学生抢 5 个名额（HTTP，真实业务路径）
#   B. 数据库层触发器兜底：20 个并发直连 INSERT（绕过应用层）
#   C. 事务原子性：事务内插入 + 后续语句失败 → 回滚无痕 vs COMMIT 留痕
#   D. 隔离级别：REPEATABLE READ 与 READ COMMITTED 的不可重复读差异
#
# 为什么要 A + B 都做（双保险）：
#   A 证明业务代码正确（FOR UPDATE 串行化 + 候补分流），
#   B 证明绕过业务代码的直连写入也卖不超（导入脚本、运维手改、批量任务都会绕过应用层）。
#   只做 A，答"有人直接连库插数据怎么办"就答不上来。
# ============================================================
set -u

BASE="http://127.0.0.1:8080/api"
DB="LectureSignPlatform"
MYSQL="mysql -h 127.0.0.1 -u lsp --database=$DB"

# 固定测试 ID 段，与业务数据隔离，便于清理
LT_HTTP=999300000000000001      # A 组讲座
LT_TRIG_BASE=999300000000000100 # B 组讲座（每轮 +1）
LT_ISO=999300000000000901       # D 组讲座（不限名额）

echo "########## 0. 前置检查 ##########"
curl -s "$BASE/health" || { echo "后端未启动，先运行 jar"; exit 1; }
echo ""

echo "########## A. 应用层并发报名：20 个学生抢 5 个名额 ##########"
ADMIN=$(curl -s -X POST "$BASE/auth/login" -H "Content-Type: application/json" \
        -d '{"username":"admin","password":"LSP@2026"}' \
        | python -c "import sys,json;print(json.load(sys.stdin)['data']['token'])")

CREATED=$(curl -s -X POST "$BASE/lectures" -H "Authorization: Bearer $ADMIN" \
  -H "Content-Type: application/json" \
  -d '{"title":"【并发压测】5 个名额 20 人抢","speaker":"压测","categoryId":2104,
       "location":"压测厅","startTime":"2027-02-01 10:00:00",
       "endTime":"2027-02-01 11:30:00","capacity":5}')
LID=$(echo "$CREATED" | python -c "import sys,json;print(json.load(sys.stdin)['data']['id'])")
echo "新建讲座 id=$LID（capacity=5，草稿）"

curl -s -X PATCH "$BASE/lectures/$LID/status" -H "Authorization: Bearer $ADMIN" \
  -H "Content-Type: application/json" -d '{"status":1}' > /dev/null
echo "已发布，报名开放"

# 20 个学生并发登录（造数用户密码统一 LSP@2026）
TOKENS_FILE=$(mktemp)
for i in $(seq -w 1 20); do
  ( T=$(curl -s -X POST "$BASE/auth/login" -H "Content-Type: application/json" \
         -d "{\"username\":\"stu_0000$i\",\"password\":\"LSP@2026\"}" \
         | python -c "import sys,json;print(json.load(sys.stdin).get('data',{}).get('token',''))")
    echo "$T" >> "$TOKENS_FILE" ) &
done
wait
echo "拿到 token 数：$(grep -c . "$TOKENS_FILE")"

RESULT_DIR=$(mktemp -d)
START=$(date +%s%N)
IDX=0
while read -r T; do
  [ -z "$T" ] && continue
  IDX=$((IDX + 1))
  # 每个请求单独一个文件：并发 append 同一个文件会让 JSON 粘在一行，
  # 解析直接抛 JSONDecodeError —— 这是并发采集最容易踩的坑
  ( curl -s -X POST "$BASE/lectures/$LID/registrations" \
        -H "Authorization: Bearer $T" > "$RESULT_DIR/r$IDX.json" ) &
done < "$TOKENS_FILE"
wait
END=$(date +%s%N)
echo "20 个请求并发完成，总耗时 $(( (END-START)/1000000 )) ms"

python - "$(cygpath -w "$RESULT_DIR")" <<'PY'
import json, sys, collections, glob, os
c = collections.Counter()
for path in sorted(glob.glob(os.path.join(sys.argv[1], '*.json'))):
    text = open(path, encoding='utf-8').read().strip()
    if not text:
        c['空响应'] += 1
        continue
    d = json.loads(text)
    if d.get('code') == 0:
        c['成功 ' + d['data']['status']] += 1
    else:
        c['失败 ' + str(d.get('code')) + ' ' + str(d.get('msg'))[:40]] += 1
for k, v in sorted(c.items()):
    print('  ', k, '=', v)
PY
echo "数据库实际分布："
$MYSQL -N -e "SELECT CONCAT('  ', status, ' = ', COUNT(*)) FROM registration WHERE lecture_id=$LID GROUP BY status;"

echo ""
echo "########## B. 数据库层触发器兜底：5 轮 × 20 并发直连 INSERT ##########"
echo "（绕过应用层直接 INSERT，模拟导入脚本 / 运维手改）"
$MYSQL -e "DELETE FROM registration WHERE lecture_id BETWEEN $LT_TRIG_BASE AND 999300000000000200;
           DELETE FROM lecture WHERE id BETWEEN $LT_TRIG_BASE AND 999300000000000200;" 2>/dev/null

for round in 1 2 3 4 5; do
  LID2=$((LT_TRIG_BASE + round))
  $MYSQL -e "INSERT INTO lecture (id,title,speaker,organizer_id,category_id,location,start_time,end_time,capacity,status)
             VALUES ($LID2,'触发器压测第 $round 轮','压测',1002,2104,'压测厅',
                    '2027-02-01 10:00:00','2027-02-01 11:30:00',5,1);"
  for i in $(seq 1 20); do
    ( mysql -h 127.0.0.1 -u lsp --database=$DB -e "
        INSERT INTO registration (id, lecture_id, user_id, status, applied_at)
        VALUES ($((999310000000000000 + round * 100 + i)), $LID2,
                $((7000000 + round * 100 + i)), 'REGISTERED', NOW(6));" >/dev/null 2>&1 ) &
  done
  wait
  N=$($MYSQL -N -e "SELECT COUNT(*) FROM registration WHERE lecture_id=$LID2 AND status='REGISTERED';")
  echo "  第 $round 轮：capacity=5，并发 20，实际落库 REGISTERED = $N"
done

echo ""
echo "########## C. 事务原子性：回滚 vs 提交 ##########"
$MYSQL -e "DELETE FROM registration WHERE lecture_id=$LT_ISO;
           DELETE FROM lecture WHERE id=$LT_ISO;
           INSERT INTO lecture (id,title,speaker,organizer_id,category_id,location,start_time,end_time,capacity,status)
           VALUES ($LT_ISO,'【隔离级别】不限名额','压测',1002,2104,'压测厅',
                   '2027-02-01 10:00:00','2027-02-01 11:30:00',0,1);"

echo "--- C1. 事务内插入成功，第二条语句因外键失败 ---"
mysql -h 127.0.0.1 -u lsp --database=$DB --force -t <<SQL
START TRANSACTION;
INSERT INTO registration (id, lecture_id, user_id, status, applied_at)
VALUES (999300000000000910, $LT_ISO, 8000001, 'REGISTERED', NOW(6));
SELECT '事务内（未提交）可见' AS step, COUNT(*) AS n FROM registration WHERE id=999300000000000910;
INSERT INTO status_log (id, registration_id, to_status) VALUES (999300000000000911, 999999, 'REGISTERED');
ROLLBACK;
SELECT 'ROLLBACK 之后可见' AS step, COUNT(*) AS n FROM registration WHERE id=999300000000000910;
SQL

echo "--- C2. 对照组：同样的插入，但 COMMIT ---"
$MYSQL -t <<SQL
START TRANSACTION;
INSERT INTO registration (id, lecture_id, user_id, status, applied_at)
VALUES (999300000000000912, $LT_ISO, 8000002, 'REGISTERED', NOW(6));
COMMIT;
SELECT 'COMMIT 之后可见' AS step, COUNT(*) AS n FROM registration WHERE id=999300000000000912;
SQL

echo ""
echo "########## D. 隔离级别：RR vs RC 的不可重复读 ##########"
run_iso_demo() {
  local level="$1" tag="$2" user_id="$3" reg_id="$4"
  ( mysql -h 127.0.0.1 -u lsp --database=$DB -t -e "
      SET SESSION TRANSACTION ISOLATION LEVEL $level;
      START TRANSACTION;
      SELECT @@transaction_isolation AS iso_level;
      SELECT COUNT(*) AS first_read FROM registration WHERE lecture_id=$LT_ISO;
      SELECT SLEEP(2) AS waiting;
      SELECT COUNT(*) AS second_read FROM registration WHERE lecture_id=$LT_ISO;
      COMMIT;" ) &
  local pid=$!
  sleep 1
  $MYSQL -e "INSERT INTO registration (id, lecture_id, user_id, status, applied_at)
             VALUES ($reg_id, $LT_ISO, $user_id, 'REGISTERED', NOW(6));"
  echo "  （会话 B 在等待期间插入并提交 1 行）"
  wait $pid
}

echo "--- D1. REPEATABLE READ（MySQL 默认）：两次读数应相同 ---"
run_iso_demo "REPEATABLE READ" rr 8000010 999300000000000920
echo "--- D2. READ COMMITTED：两次读数应不同（不可重复读）---"
run_iso_demo "READ COMMITTED" rc 8000011 999300000000000921

echo ""
echo "########## 清理 ##########"
# A 组的讲座 id 是雪花（运行时才知道），不能用固定段清，
# 必须用运行时变量 LID；B/D 组用固定段。两条都要有，漏掉任一条都会留垃圾。
$MYSQL -e "
DELETE FROM registration WHERE lecture_id = $LID;
DELETE FROM lecture WHERE id = $LID;
DELETE FROM registration WHERE lecture_id BETWEEN 999300000000000000 AND 999300000000000999;
DELETE FROM lecture WHERE id BETWEEN 999300000000000000 AND 999300000000000999;
DELETE FROM registration WHERE lecture_id BETWEEN 999100000000000000 AND 999200000000000999;
DELETE FROM lecture WHERE id BETWEEN 999100000000000000 AND 999200000000000999;"

echo "残留自检（三项都应为 0）："
$MYSQL -N -e "
SELECT CONCAT('  压测讲座（按标题）= ', COUNT(*)) FROM lecture
 WHERE title LIKE '【并发压测】%' OR title LIKE '触发器压测%' OR title LIKE '【隔离级别】%';
SELECT CONCAT('  固定段讲座 = ', COUNT(*)) FROM lecture
 WHERE id BETWEEN 999100000000000000 AND 999300000000000999;
SELECT CONCAT('  固定段报名 = ', COUNT(*)) FROM registration
 WHERE lecture_id BETWEEN 999100000000000000 AND 999300000000000999;"

rm -f "$TOKENS_FILE" "$RESULT_DIR"/*.json 2>/dev/null
rmdir "$RESULT_DIR" 2>/dev/null
echo "完成"
