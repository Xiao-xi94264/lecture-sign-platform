#!/usr/bin/env bash
# ============================================================
# 04 binlog 时间点恢复 —— 可复现脚本（owner: zjx）
# ============================================================
# 用法（Git Bash，MySQL bin 目录在 D:\App-Dowload\MySql\mysql-9.7.1-winx64\bin）：
#   MYSQL_PWD=<root密码> bash database/evidence/04-binlog-recovery.sh
#
# 为什么用 root 而不是业务账号 lsp：
#   SHOW BINARY LOG STATUS 需要 REPLICATION CLIENT 权限，重放需要 SUPER。
#   业务账号 lsp 被拒（ERROR 1227）是**正确**的权限设计 —— 应用不该能看/改 binlog。
#   本实验在 DBA 视角下执行，所以用 root。
#
# 实验设计要点（为什么这样做才可信）：
#   1. FLUSH BINARY LOGS 先切一个干净文件，起点固定为 198，
#      避免在 107MB 的历史文件里做区间解析，也避免误把别的业务写入一起重放。
#   2. 只用固定 ID 段 999100000000000001~005 做测试讲座，
#      与业务数据完全隔离，清理无副作用。
#   3. 重放加 --skip-gtids：GTID 模式下直接重放会报
#      "GTID already exists"，因为它要求每个 GTID 只执行一次。
#      走匿名事务重放才能把同一段 binlog 再执行一遍。
# ============================================================
set -u

MYSQL_BIN="mysqlbinlog"
MYSQL="mysql -h 127.0.0.1 -u root"
DB="LectureSignPlatform"
ID_LO=999100000000000001
ID_HI=999100000000000005
DATA_DIR="/d/App-Dowload/MySql/mysql-9.7.1-winx64/data"

get_pos() { $MYSQL -N -e "SHOW BINARY LOG STATUS;" | awk '{print $1, $2}'; }
get_file() { get_pos | awk '{print $1}'; }
get_offset() { get_pos | awk '{print $2}'; }

echo "########## 1. 确认 binlog 已开启 ##########"
$MYSQL -e "SHOW VARIABLES WHERE Variable_name IN ('log_bin','binlog_format','gtid_mode','server_id');"

echo "########## 2. 切一个干净 binlog 文件 ##########"
$MYSQL -e "FLUSH BINARY LOGS;"
BINLOG_FILE=$(get_file)
echo "当前文件：$BINLOG_FILE"

echo "########## 2.5 清理上一轮残留（保证脚本幂等）##########"
# 第一版漏了这一步，重跑时 INSERT 撞主键 '999100000000000001'，
# 后续 P2 等于 P1、重放区间为空，最后"恢复 0 行"——实验静默失效。
# 结论：任何做时间点恢复的脚本，第一步必须是"把测试段清干净"，而不是假设库是干净的。
$MYSQL --database="$DB" -e "DELETE FROM lecture WHERE id BETWEEN $ID_LO AND $ID_HI;"
echo "残留行数：$($MYSQL -N --database="$DB" -e "SELECT COUNT(*) FROM lecture WHERE id BETWEEN $ID_LO AND $ID_HI;")"

echo "########## 3. 记位点 P1（插入前）##########"
P1=$(get_offset)
echo "P1 = $P1"

echo "########## 4. 写入 5 条测试讲座 ##########"
$MYSQL --database="$DB" -e "
INSERT INTO lecture (id,title,speaker,organizer_id,category_id,location,start_time,end_time,capacity,status,description) VALUES
($((ID_LO+0)),'BINLOG 恢复测试 01','张测试',1002,2101,'A101','2027-03-01 09:00:00','2027-03-01 10:00:00',10,0,'binlog 恢复实验第 1 条'),
($((ID_LO+1)),'BINLOG 恢复测试 02','张测试',1002,2101,'A101','2027-03-01 09:00:00','2027-03-01 10:00:00',10,0,'binlog 恢复实验第 2 条'),
($((ID_LO+2)),'BINLOG 恢复测试 03','张测试',1002,2101,'A101','2027-03-01 09:00:00','2027-03-01 10:00:00',10,0,'binlog 恢复实验第 3 条'),
($((ID_LO+3)),'BINLOG 恢复测试 04','张测试',1002,2101,'A101','2027-03-01 09:00:00','2027-03-01 10:00:00',10,0,'binlog 恢复实验第 4 条'),
($((ID_LO+4)),'BINLOG 恢复测试 05','张测试',1002,2101,'A101','2027-03-01 09:00:00','2027-03-01 10:00:00',10,0,'binlog 恢复实验第 5 条');
SELECT COUNT(*) AS rows_after_insert FROM lecture WHERE id BETWEEN $ID_LO AND $ID_HI;"

P2=$(get_offset)
echo "P2 = $P2（插入后 / 误删前，恢复的上界）"

echo "########## 5. 模拟误操作：DELETE 5 行 ##########"
$MYSQL --database="$DB" -e "
DELETE FROM lecture WHERE id BETWEEN $ID_LO AND $ID_HI;
SELECT COUNT(*) AS rows_after_delete FROM lecture WHERE id BETWEEN $ID_LO AND $ID_HI;"

P3=$(get_offset)
echo "P3 = $P3（误删后）"

echo "########## 6. 解析 binlog：确认能定位到误删事件 ##########"
cd "$DATA_DIR"
echo "--- P1~P2 区间应看到 5 条 Write_rows（INSERT）---"
$MYSQL_BIN --base64-output=DECODE-ROWS -v \
    --start-position="$P1" --stop-position="$P2" "$BINLOG_FILE" 2>/dev/null \
    | grep -E "Write_rows|### INSERT|###   @1=" | head -12
echo "--- P2~P3 区间应看到 5 条 Delete_rows（DELETE）---"
$MYSQL_BIN --base64-output=DECODE-ROWS -v \
    --start-position="$P2" --stop-position="$P3" "$BINLOG_FILE" 2>/dev/null \
    | grep -E "Delete_rows|### DELETE|###   @1=" | head -12

echo "########## 7. 重放到 P2（误删前一刻）恢复数据 ##########"
START=$(date +%s%N)
$MYSQL_BIN --start-position="$P1" --stop-position="$P2" --skip-gtids "$BINLOG_FILE" | $MYSQL
RC=$?
END=$(date +%s%N)
echo "重放退出码=$RC，耗时 $(( (END-START)/1000000 )) ms"

echo "########## 8. 验证恢复结果 ##########"
$MYSQL -N --database="$DB" -e "
SELECT COUNT(*) AS rows_recovered FROM lecture WHERE id BETWEEN $ID_LO AND $ID_HI;
SELECT id, title, description FROM lecture WHERE id BETWEEN $ID_LO AND $ID_HI ORDER BY id;"

echo "########## 9. 清理测试数据 ##########"
$MYSQL --database="$DB" -e "DELETE FROM lecture WHERE id BETWEEN $ID_LO AND $ID_HI;
SELECT COUNT(*) AS rows_left_after_cleanup FROM lecture WHERE id BETWEEN $ID_LO AND $ID_HI;"

echo "完成。位点记录：P1=$P1 P2=$P2 P3=$P3 文件=$BINLOG_FILE"
