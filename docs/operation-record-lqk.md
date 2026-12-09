# 运行记录｜lqk 负责章节（合并进 docs/operation-record.md 第 3 节）

> 格式：时间 / 动作 / 命令或页面路径 / 结果 / 证据编号。
> 只记「我真的做过并留下证据」的动作；标「待环境」的条目等 Docker / 集群就位后补实测输出与截图。

| # | 时间 | 动作 | 命令 / 路径 | 结果 | 证据 |
|---|---|---|---|---|---|
| 1 | 2026-12-06 | 03 分片 DDL 在本机 MySQL 建表实测 | `mysql ... LectureSignPlatform < database/modules/03_lqk_checkin_feedback.sql` | `checkin_record`、`feedback` 两张表建成，字段 / 唯一键 / 索引 / CHECK 约束与设计文档一致，当前为空表 | 待补 `evidence/04-logs-events/db-tables.png` |
| 2 | 2026-12-06 | 后端编译校验 | `backend/ ./mvnw.cmd -q clean compile -DskipTests` | EXIT=0，StatsMapper 及签到 / 评价 / 统计三域骨架编译通过（target/classes 99 个 .class） | 命令输出 `evidence/构建自检-lqk.txt`；终端截图待人工补 `evidence/04-logs-events/backend-compile.png` |
| 3 | 2026-12-06 | 前端构建校验 | `frontend/ npm run build` | EXIT=0，Vite 构建成功，Checkin / Stats / Profile 等页面产物生成（dist 40 个文件） | 命令输出 `evidence/构建自检-lqk.txt`；终端截图待人工补 `evidence/01-image/frontend-build.png` |
| 4 | 2026-12-07 | 签到 / 评价写链路骨架落地（依赖倒置端口） | 新增 `checkin/port` 只读 / 推进端口与 Brief、批量结果 VO；补签到 / 评价 Service 写方法、Controller 写映射与听讲标记 Controller；前端补听讲入口与单场统计查询 | `mvnw clean compile` EXIT=0、`npm run build` EXIT=0；端口适配 Bean 待报名域接通 | 编译 / 构建输出 `evidence/构建自检-lqk.txt` |
| 5 | 2026-12-08 | 本机直跑健康探活与只读接口实测；补统计接口后端角色二次校验 | 后端 `java -cp` 直起；`GET /api/health`；登录 stu2024001 后调 overview / attendance-rate / checkins / feedbacks；StatsService 三入口统一 `requireOrganizerOrAdmin()`，学生直调统计接口按 40004 拒绝 | code=0，database=UP；四只读接口均 code=0：总览 10 讲座 / 6 有效报名 / 7 签到 / 2 评价 / 到场率 116.67% / 均分 4.5；七表行数 role3 / user10 / lecture10 / registration12 / status_log15 / checkin7 / feedback2。角色校验实测：学生 role1 访问 overview 返回 40004，教师 role2 / 管理员 role3 访问 code=0 未误伤 | `evidence/04-logs-events/05-health-db-up.txt`、`evidence/api-readonly-check-lqk.txt`、`evidence/api-stats-role-guard-lqk.txt` |
| 6 | 2026-12-08 | 需求文档权限口径对齐；登记签到码比对端口缺口；复核编译 / 构建 | 对照前端路由角色与后端角色二次校验，回写 `requirements.md` 签到页 / 签到记录 / 统计三接口权限；`registration-port-lqk.md` 补签到码 `signCode` 跨域依赖；`CheckinRecordService` 标注 30001 比对 TODO | `mvnw clean compile` EXIT=0、`npm run build` EXIT=0；未改业务表与接口签名 | `evidence/构建自检-lqk.txt`（复核输出） |
| 7 | 2026-12-06 | 提交并推送 lqk 分支 | `git push origin feat/lqk-checkin` | 骨架与文档分文件推送到远程功能分支，未直推 main | 提交数冻结前用 `git shortlog` 回填，见贡献表 |
| 8 | 2026-12-08 | Compose 配置校验（C-1，VM 内） | `docker compose config --quiet` → `docker compose config` | 退出码 0，mysql 服务配置展开无报错，变量按默认值替换；backend / frontend 在 full profile，待后端镜像 | `evidence/02-compose/01-compose-config.txt` |
| 9 | 2026-12-08 | MySQL 数据卷持久化验证（C-5，A2 硬验收点，VM 内） | `docker compose stop mysql` → `rm -f mysql`（保留具名卷）→ `up -d mysql` → 比对 7 表行数 | 重建前后行数一致：sys_role3 / sys_user10 / lecture10 / registration12 / status_log15 / checkin_record7 / feedback2，种子记录可读，数据不丢 | `evidence/02-compose/05-volume-rebuild.txt` |
| 10 | 待环境 | 集群部署与 Endpoints 核对 | `kubectl apply -f k8s/` → `get pods,svc,endpoints` | 待补：Pod Running、Endpoints 非空 | `evidence/03-k8s-deploy/`（lhg 主笔，lqk 补 mysql / events 部分） |
| 11 | 待环境 | 发布 / 异常发布 / 回滚演练（个人独立一遍） | 见下方命令序列 | 待补：v1→v2、v9 异常、undo 恢复 | `evidence/05-release-rollback/lqk/` |
| 12 | 待环境 | HPA 观察与压测 | `get hpa` / `describe hpa` / `top pods` + 压测脚本 | 待补：2→4 副本前后对比 | `evidence/06-hpa/` |
| 13 | 待环境 | MySQL 日志与集群 Events 采集 | `kubectl logs` / `get events --sort-by=.lastTimestamp` | 待补：无反复 Warning / 失败调度 | `evidence/04-logs-events/` |
| 14 | 2026-12-08 | 第七轮只读复核；统计总览前端补日期范围透传 | 复核端口适配 / DDL / 部署清单 / Stats SQL 口径 / 鉴权异常链路 / 9 接口契约；`npm run build` | 前端构建 EXIT=0，总览卡片随日期范围过滤，与到场率口径一致；后端编译复核 EXIT=0，本轮未改后端 Java | `evidence/构建自检-lqk.txt`（第七轮复核段） |
| 15 | 2026-12-08 | 第八轮复核；评价面板去重复弹错；统计总览日期参数文档与测试用例补齐 | 通读后端三域 Service / 实体 / VO / DTO / 错误码、前端页面 / 组件 / 路由 / 拦截器、文档口径与版本锁定；`FeedbackPanel.vue` 提交 catch 去除拦截器已统一弹出的重复 `ElMessage.error`；`business-flow-record-lqk.md`、`business-flow-record.md`、`stats.http` 补总览 `startDate/endDate` 参数标注；`npm run build` | 前端构建 EXIT=0（23.03s）；本轮未改后端 Java；密钥扫描无真实密码 / 令牌泄漏；lqk 自有页面 catch 均为空 catch，错误提示统一走拦截器 | `evidence/构建自检-lqk.txt`（第八轮复核段） |
| 16 | 2026-12-08 | 复用现成 VM lqk 拉起集群，启用 metrics-server / ingress；k8s 清单 client dry-run 校验 | SSH 入 VM（192.168.184.154）；`minikube start`；`minikube addons enable metrics-server`；`kubectl apply --dry-run=client -f k8s/` | 节点 Ready v1.37.0，`kubectl top` 出指标，ingress controller 1/1 Running；11 个资源（ns / cm / secret / 3 deploy / 3 svc / ingress / hpa）dry-run 通过。内置模板锁定的镜像 digest 在阿里云仓 NotFound，改用同 tag 版本镜像并导入节点（处置细节见环境文档 2.4） | `evidence/00-环境前置状态-lqk.md` 第 2 节 |

| 17 | 2026-12-08 | 第九轮：后端打包自检；VM 仓库同步与集群底座复查；k8s 清单 dry-run 复跑 | 后端 mvnw clean package -DskipTests；SSH 入 VM 同步仓库至 7134fee；kubectl apply --dry-run=client -f k8s/ | 后端打出 Spring Boot fat jar（40,911,776 字节 ≈ 39.0MB）退出码 0；前端 
pm run build 退出码 0；节点 minikube Ready v1.37.0，metrics-server / ingress-nginx / flannel 均 Running；11 个资源 dry-run 语法全通过；确认集群当前无 PVC/PV，MySQL 卷清单（03-PV/04-PVC）与后端 Dockerfile 归 zjx 尚未交付，lqk 不越界代补 | evidence/构建自检-lqk.txt（第九轮段） |
| 18 | 2026-12-08 | 固化四类环境采集 / 演练脚本并复核编译 | `evidence/02-compose/collect-compose.sh`、`evidence/04-logs-events/collect-events.sh`、`evidence/05-release-rollback/lqk/rollback-demo.sh`、`evidence/06-hpa/load-test.sh`；后端 `mvnw clean compile -DskipTests` | 四个脚本 `bash -n` 语法校验通过，VM 内就位并赋可执行权限；后端编译 EXIT=0；脚本前置未就绪时自检退出、不预填实测输出；写链路 / 部署 / 压测证据待他人前置解除后按脚本采集 | 各脚本与对应 README 登记；`evidence/构建自检-lqk.txt` |
| 19 | 2026-12-08 | 开立 PR #4；回填学号与有效提交数 | PR `feat/lqk-checkin → main`（`pull/4`）；`docs/contribution-table-lqk.md`、`docs/contribution-table.md` | PR 状态 Open，待 ≥1 人 Approve 后合并；学号 `2400770056` 已回填；`git shortlog -sn --all --no-merges` 实测本人 25 个有效提交；PR 被合并数待合并后回填 | PR #4；两份贡献表 |

## 第 11 条命令序列（人人必做，答辩会随机让人复述）

```bash
# 发布 v1 → v2
kubectl set image deploy/lecture-sign-platform-backend api=lsp-api:v2 -n lecture-sign-platform
kubectl rollout status deploy/lecture-sign-platform-backend -n lecture-sign-platform
kubectl rollout history deploy/lecture-sign-platform-backend -n lecture-sign-platform

# 异常发布：不存在的标签，观察 ImagePullBackOff + Events + 探针不通过
kubectl set image deploy/lecture-sign-platform-backend api=lsp-api:v9 -n lecture-sign-platform
kubectl get pods -n lecture-sign-platform
kubectl describe pod -n lecture-sign-platform <新Pod名> | tail -20

# 回滚到上一版
kubectl rollout undo deploy/lecture-sign-platform-backend -n lecture-sign-platform
kubectl rollout status deploy/lecture-sign-platform-backend -n lecture-sign-platform

# 手动扩缩容
kubectl scale deploy/lecture-sign-platform-backend --replicas=2 -n lecture-sign-platform
```

> 前提：镜像标签必须带版本号（v1 / v2，禁止 latest），`rollout undo` 才有历史版本可回；后端 Deployment 必须声明 `resources.requests.cpu`，HPA 利用率分母才有值。

## 第 12 条 HPA 观察命令

```bash
kubectl -n lecture-sign-platform get hpa lecture-sign-platform-backend-hpa
kubectl -n lecture-sign-platform describe hpa lecture-sign-platform-backend-hpa
kubectl -n lecture-sign-platform top pods
# 压测脚本与 2→4 副本前后截图存 evidence/06-hpa/
```
