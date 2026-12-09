# 故障工单附录 B｜数据侧排查思路（lqk）

> 用途：合并进 `docs/incident-record.md` 的附录 B。主笔 lhg，本节为 lqk 提供数据库 / 数据侧视角的定位思路。
> 对应故障：F2 服务路由故障（Service selector 与 Pod 标签不一致，Endpoints 为空）。

## B.1 数据侧第一反应

看到「后端连不上数据库 / 接口 502」，不要先怀疑 SQL 或数据本身。先按网络层 → 工作负载 → 数据实例的顺序分层，数据侧只在最后两步介入。

## B.2 三分钟定位命令树

```bash
# 第 1 步：Pod 是否在跑（排除应用崩溃 / 镜像拉取失败）
kubectl -n lecture-sign-platform get pods -o wide

# 第 2 步：Service 有没有后端 Pod —— 判据性一步
kubectl -n lecture-sign-platform get endpoints
# 某服务 ENDPOINTS 为 <none>：Service 匹配不到任何 Pod，请求无处可去，
#   表现为 Connection refused (111)，而不是 DNS 解析失败。

# 第 3 步：对比 Service selector 与 Pod 标签是否一致
kubectl -n lecture-sign-platform describe svc lecture-sign-platform-mysql | grep -A2 Selector
kubectl -n lecture-sign-platform get pods --show-labels
# 两处标签字符串必须完全相等；自由文本写错（如单复数、多一个 s）apply 不会报错。

# 第 4 步：确认数据实例本身活着（排除数据库宕机 / 未就绪）
kubectl exec -n lecture-sign-platform deploy/lecture-sign-platform-mysql -- \
  mysqladmin ping -h127.0.0.1 -uroot -p"$MYSQL_ROOT_PASSWORD" --silent

# 第 5 步：确认库名与挂载（混合大小写库名、PVC 是否挂载正常）
kubectl exec -n lecture-sign-platform deploy/lecture-sign-platform-mysql -- \
  mysql -uroot -p"$MYSQL_ROOT_PASSWORD" -e "SHOW DATABASES LIKE 'LectureSignPlatform';"
```

## B.3 数据侧核对清单

| 核对项 | 命令 / 位置 | 异常判据 |
|---|---|---|
| MySQL 实例存活 | `mysqladmin ping` | 不返回 `mysqld is alive` 才是实例问题 |
| 库名大小写 | `SHOW DATABASES` | 必须是 `LectureSignPlatform`，与后端 `DB_NAME` 完全一致 |
| 凭据一致 | Secret `DB_PASSWORD` 与后端 env 引用同一 Secret | 密码不一致会报 Access denied，属配置问题不是路由问题 |
| 数据卷挂载 | `describe pod` 看 Volumes / PVC | PVC 未绑定则数据目录为空，重启后数据丢失 |
| 后端连接地址 | 后端 env `DB_HOST=lecture-sign-platform-mysql` | 容器内不能写 `localhost`，localhost 指向 Pod 自己 |

## B.4 本次工单的结论归属

本次「连库失败」是 mysql 的 Service selector 与 Pod 标签拼写不一致导致 Endpoints 为空，**与后端那个 502 是同一个根因的第二个表现**，不要拆成两个工单处理。数据实例、库表、种子数据本身没有问题；最小修复是 patch 回正确的 selector，不需要重启 Pod、不需要重建数据卷。
