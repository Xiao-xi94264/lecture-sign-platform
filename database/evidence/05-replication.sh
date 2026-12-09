#!/usr/bin/env bash
# ============================================================
# 05 主从复制 —— 可复现脚本（owner: lqk 业务 / zjx 证据）
# ============================================================
# 用法（Git Bash，管理员权限以便监听端口；MySQL 9.7.1 在 D:\App-Dowload\MySql\mysql-9.7.1-winx64\bin）：
#   bash database/evidence/05-replication.sh
#
# 拓扑：
#   主库 127.0.0.1:3306  server_id=1  datadir=D:\App-Dowload\MySql\mysql-9.7.1-winx64\data（本机已装实例）
#   从库 127.0.0.1:3308  server_id=2  datadir=D:\mysql-replica（本脚本新建，独立目录）
#
# 为什么从库用 3308 而不是计划里的 3307：
#   本机 3307 已被 WSL relay + Docker backend 占用（netstat 实测 Listen）。
#   换端口比重启 Docker 便宜，且不影响复制机制的任何一环。
#
# 为什么必须 mysqldump 全量 + --set-gtid-purged=ON：
#   主库已经跑了几千万个 GTID（造数 + 实验）。从库如果只建空库就
#   CHANGE ... AUTO_POSITION=1，会报 "Missing GTID" —— 因为它找不到那些 GTID
#   对应的数据。dump 文件里的 SET @@GLOBAL.GTID_PURGED 告诉从库
#   "1~N 这些事务的数据我已经给你了"，复制才能从 N+1 开始接上。
# ============================================================
set -u

MY_BIN="/d/App-Dowload/MySql/mysql-9.7.1-winx64/bin"
export PATH="$MY_BIN:$PATH"
REPLICA_DIR="/d/mysql-replica"
REPL_USER="repl"
REPL_PWD="LSP_Repl_2026"

# 主库 root 有密码，从库 root 是 initialize-insecure 的空密码。
# 两个实例密码不同，必须分别指定，不能共用一个 MYSQL_PWD（踩过：从库 Access denied）。
M() { MYSQL_PWD="${MASTER_PWD:-111}" mysql -h 127.0.0.1 -P3306 -u root --database=LectureSignPlatform "$@"; }
S() { MYSQL_PWD="" mysql -h 127.0.0.1 -P3308 -u root --database=LectureSignPlatform "$@"; }

echo "########## 1. 从库实例：初始化（若已存在则跳过）##########"
if [ -f "$REPLICA_DIR/auto.cnf" ]; then
  echo "datadir 已存在，跳过初始化"
else
  mkdir -p "$REPLICA_DIR"
  mysqld --no-defaults --initialize-insecure \
    --basedir="D:/App-Dowload/MySql/mysql-9.7.1-winx64" \
    --datadir="D:/mysql-replica" \
    --log-error="D:/mysql-replica/init-error.log"
  echo "初始化完成"
fi

echo "########## 2. 从库是否已在运行 ##########"
if S -e "SELECT 1" >/dev/null 2>&1; then
  echo "3308 已在运行"
else
  echo "启动 3308（后台）..."
  mysqld --no-defaults --basedir="D:/App-Dowload/MySql/mysql-9.7.1-winx64" \
    --datadir="D:/mysql-replica" --port=3308 --server-id=2 --mysqlx=0 \
    --log-error="D:/mysql-replica/error.log" --pid-file="D:/mysql-replica/mysqld.pid" \
    --relay-log="D:/mysql-replica/relay-bin" --log-bin="D:/mysql-replica/binlog" \
    --log-bin-trust-function-creators=0 &
  for i in $(seq 1 15); do
    S -e "SELECT 1" >/dev/null 2>&1 && break
    sleep 2
  done
fi
S -e "SELECT @@port AS port, @@server_id AS server_id, VERSION() AS version;"

echo "########## 3. 主库：建复制账号 ##########"
M -e "
CREATE USER IF NOT EXISTS '$REPL_USER'@'%' IDENTIFIED BY '$REPL_PWD';
GRANT REPLICATION SLAVE ON *.* TO '$REPL_USER'@'%';
SELECT user, host FROM mysql.user WHERE user='$REPL_USER';"

echo "########## 4. 主库：全量备份（含 GTID_PURGED）##########"
if [ -f "$REPLICA_DIR/dump.sql" ]; then
  echo "dump 已存在，跳过（删掉可重新生成）"
else
  mysqldump -h 127.0.0.1 -P3306 -u root -p"${MASTER_PWD:-111}" \
    --single-transaction --set-gtid-purged=ON --routines --triggers \
    --databases LectureSignPlatform > "$REPLICA_DIR/dump.sql"
  echo "dump 完成：$(du -h "$REPLICA_DIR/dump.sql" | cut -f1)"
  grep -m1 "GTID_PURGED" "$REPLICA_DIR/dump.sql"
fi

echo "########## 5. 从库：导入基线数据 ##########"
if S -N -e "SELECT 1 FROM information_schema.TABLES WHERE TABLE_SCHEMA='LectureSignPlatform' LIMIT 1" 2>/dev/null | grep -q 1; then
  echo "从库已有数据，跳过导入"
else
  MYSQL_PWD="" mysql -h 127.0.0.1 -P3308 -u root < "$REPLICA_DIR/dump.sql"
  echo "导入完成"
fi
S -N -e "SELECT CONCAT('  lecture=', COUNT(*)) FROM lecture;
         SELECT CONCAT('  registration=', COUNT(*)) FROM registration;
         SELECT CONCAT('  GTID=', @@GLOBAL.gtid_executed);"

echo "########## 6. 配置复制源（GTID 自动定位）##########"
S -e "
STOP REPLICA;
CHANGE REPLICATION SOURCE TO
  SOURCE_HOST='127.0.0.1', SOURCE_PORT=3306,
  SOURCE_USER='$REPL_USER', SOURCE_PASSWORD='$REPL_PWD',
  SOURCE_AUTO_POSITION=1;
START REPLICA;
SELECT SLEEP(2) AS wait_for_connect;"

echo "########## 7. 复制状态（三项必须同时满足）##########"
S -E -e "SHOW REPLICA STATUS" 2>&1 | grep -E \
  "Source_Host|Source_Port|Auto_Position|Replica_IO_Running|Replica_SQL_Running:|Seconds_Behind_Source|Last_Error|Retrieved_Gtid_Set|Executed_Gtid_Set|Replica_SQL_Running_State"

echo "########## 8. 同步验证：INSERT / UPDATE / DELETE ##########"
M -e "DELETE FROM lecture WHERE id=999400000000000001;" 2>/dev/null

echo "--- 8.1 主库 INSERT ---"
M -e "INSERT INTO lecture (id,title,speaker,organizer_id,category_id,location,start_time,end_time,capacity,status)
      VALUES (999400000000000001,'【主从同步测试】原始标题','同步',1002,2104,'同步厅',
              '2027-04-01 10:00:00','2027-04-01 11:30:00',20,0);
      SELECT id,title FROM lecture WHERE id=999400000000000001;"
sleep 1
echo "--- 8.2 从库查（应看到同一行）---"
S -e "SELECT id,title FROM lecture WHERE id=999400000000000001;"

echo "--- 8.3 主库 UPDATE ---"
M -e "UPDATE lecture SET title='【主从同步测试】改过的标题' WHERE id=999400000000000001;"
sleep 1
echo "--- 8.4 从库查（应是改后的标题）---"
S -e "SELECT id,title FROM lecture WHERE id=999400000000000001;"

echo "--- 8.5 主库 DELETE ---"
M -e "DELETE FROM lecture WHERE id=999400000000000001;"
sleep 1
echo "--- 8.6 从库查（应为 0）---"
S -e "SELECT COUNT(*) AS should_be_zero FROM lecture WHERE id=999400000000000001;"

echo "########## 9. 收尾 ##########"
M -e "DELETE FROM lecture WHERE id=999400000000000001;" 2>/dev/null
echo "主从复制实验完成。从库仍在 3308 运行，如需停止："
echo "  mysql -h 127.0.0.1 -P3308 -u root -e 'SHUTDOWN;'"
