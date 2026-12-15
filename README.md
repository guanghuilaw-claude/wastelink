# WasteLink 固废供应链协同平台

连接产废方（供应端）、供应链服务企业和垃圾焚烧厂的多租户 SaaS。业务按 生产 → 运输 → 处置 → 利用 组织：合同、地磅单、第三方检测报告、结算在一处完成，买卖双方共见同一份数据。

需求依据：《WasteLink 需求文档 v2.0（重建版）》。开发计划与本期默认做法见 [docs/开发计划.md](docs/开发计划.md)。

## 技术栈

Java 21 · Spring Boot 4.1 · PostgreSQL 16 · Flyway · Spring Security（JWT）· Maven

## 本地运行

```bash
# 1. 准备数据库
createuser wastelink -P          # 密码 wastelink
createdb -O wastelink wastelink
createdb -O wastelink wastelink_test   # 跑测试用

# 2. 启动（首次启动自动建表，并按环境变量创建平台管理员）
WASTELINK_ADMIN_USERNAME=admin WASTELINK_ADMIN_PASSWORD='至少12位的密码' mvn spring-boot:run

# 3. 打开 http://localhost:8080 。企业注册后需平台管理员审核通过才能登录
```

测试（单元测试 + 基于真实 PostgreSQL 的集成测试，会清空 `wastelink_test` 库）：

```bash
mvn test
```

## 部署（Docker）

```bash
cp .env.example .env      # 填写数据库密码、JWT 密钥、管理员账号
docker compose up -d --build
```

| 环境变量 | 说明 | 默认 |
| --- | --- | --- |
| `WASTELINK_DB_URL` | JDBC 地址 | `jdbc:postgresql://localhost:5432/wastelink` |
| `WASTELINK_DB_USERNAME` / `WASTELINK_DB_PASSWORD` | 数据库账号 | `wastelink` / `wastelink` |
| `WASTELINK_JWT_SECRET` | 登录凭证签名密钥，**生产必须设置**，≥ 32 字符随机串 | 仅开发用的固定值 |
| `WASTELINK_JWT_TTL` | 登录有效期 | `12h` |
| `WASTELINK_ADMIN_USERNAME` / `WASTELINK_ADMIN_PASSWORD` | 首个平台管理员（库里已有则忽略），密码 ≥ 12 位 | 空（不创建） |
| `WASTELINK_STORAGE_DIR` | 检测报告文件目录，需持久化并备份 | `./data/files` |
| `PORT` | 端口 | `8080` |

私有部署：同一镜像、独立一套数据库即可。

**备份**：数据库（`pg_dump`）和 `WASTELINK_STORAGE_DIR` 目录都要备份。

## 角色与权限

| 企业角色 | 能做什么 |
| --- | --- |
| 供应端 | 签收购合同（卖方）/ 直供焚烧厂的供货合同；管理车辆司机；查看关联的地磅单、检测报告；结算 |
| 供应链服务企业 | 签收购合同（买方）和供货合同（卖方）；管理车辆司机；为地磅单标注货源收购合同；上传检测报告；结算 |
| 垃圾焚烧厂 | 签供货合同（买方）；录入/导入地磅单；上传、确认或驳回检测报告；结算 |
| 平台管理员 | 审核企业注册；停用/恢复企业；维护默认价格模板（`/api/platform/**`） |

企业内账号：**负责人**（全部权限 + 管理账号）、**主管**（合同、确认报告、确认结算）、**操作员**（录入类操作）。司机暂不设账号。

## 定价规则（默认模板，合同内可改）

| 低位热值（大卡） | 供货价 |
| --- | --- |
| < 2200 | 拒收 |
| 2200–2500 | 50 元/吨 |
| 2500–3000 | 60 元/吨 |
| 3000–4000 | 80 元/吨 |
| 4000–5000 | 90 元/吨 |
| ≥ 5000 | 双方议定（结算时人工填价） |

分界值归高一档；含水率 > 46% 单价降 10%，> 60% 拒收；重量取焚烧厂地磅单净重；金额四舍五入到分。收购合同（供应端 → 服务企业）不带默认价格，由双方填写。

检测为**抽检**：关联了已确认检测报告的磅单按报告的热值、含水率套用上表；未抽检的磅单**视为合格**：不拒收、不做含水率扣减，按合同约定的“合格单价”（未抽检车次单价，合同提交和确认时必填）计价。

**结算单**：生成草稿 → 提交（按最新磅单和报告重新计价）→ 双方各自确认。已确认的结算单**不能作废**；修改须一方申请、合同对方同意后回到草稿，改完双方重新确认，全程留操作记录。

## 接口一览

除登录注册外，所有接口需请求头 `Authorization: Bearer <token>`。错误统一返回 `{"code","message","details"}`，`message` 为可直接展示的中文。

| 模块 | 方法与路径 | 说明 |
| --- | --- | --- |
| 认证 | `POST /api/auth/register` | 企业注册（绑定企业角色），进入平台审核 |
| | `POST /api/auth/login` | 登录（所有角色同一入口） |
| | `GET /api/auth/me` · `POST /api/auth/password` | 当前用户 · 改密码 |
| 企业 | `GET/PUT /api/tenant` | 本企业信息 |
| | `GET /api/partners?type=&keyword=` | 合作方目录（签合同时选择） |
| | `GET/POST /api/users` · `PUT /api/users/{id}` · `POST /api/users/{id}/password` | 企业内账号管理（负责人） |
| 价格 | `GET /api/price-template` · `POST /api/price-template/quote` | 默认价格 · 试算 |
| 车辆司机 | `GET/POST /api/vehicles` · `PUT /api/vehicles/{id}` | 车辆 |
| | `GET/POST /api/drivers` · `PUT /api/drivers/{id}` | 司机（雇佣/挂靠） |
| 合同 | `GET/POST /api/contracts` · `GET/PUT /api/contracts/{id}` | 列表、新建、详情、修改（修改后回到草稿） |
| | `POST /api/contracts/{id}/submit` · `/confirm` · `/send-back` · `/terminate` | 提交、对方确认生效、退回、终止 |
| | `PUT /api/contracts/{id}/fleet` · `POST /api/contracts/{id}/quote` | 关联本企业车辆司机 · 按合同价试算 |
| 地磅单 | `GET/POST /api/weighbills` · `PUT/DELETE /api/weighbills/{id}` | 焚烧厂录入；已结算不可改 |
| | `POST /api/weighbills/import`（multipart: file, supplyContractId） · `GET /api/weighbills/import-template` | CSV 导入（UTF-8/GBK 自动识别，整批校验） |
| | `PUT /api/weighbills/purchase-contract` | 服务企业标注货源收购合同 |
| 检测报告 | `GET /api/inspection-reports` · `GET /{id}` · `GET /{id}/file` | 列表、详情、原件 |
| | `POST /api/inspection-reports`（multipart: meta JSON + file） | 上传（PDF/JPG/PNG，≤ 20MB），可同时关联地磅单 |
| | `PUT /{id}/weighbills` · `POST /{id}/confirm` · `POST /{id}/reject` | 关联地磅单 · 焚烧厂确认/驳回 |
| 结算 | `GET/POST /api/settlements` · `GET /api/settlements/{id}` | 按合同 + 期间生成草稿（返回未纳入的地磅单及原因） |
| | `PUT /{id}/lines/{lineId}/price` · `DELETE /{id}/lines/{lineId}` | 草稿中人工填价（改规则价须写原因）· 移除明细 |
| | `POST /{id}/submit` · `/confirm` · `/send-back` · `/cancel` · `GET /{id}/export` | 提交、双方各自确认、退回、作废（仅未确认过的）、导出对账 CSV |
| | `POST /{id}/amendment` · `/amendment/approve` · `/amendment/reject` · `/amendment/withdraw` | 已确认结算单：申请修改、对方同意或不同意、申请方撤回 |
| 报表 | `GET /api/reports/summary?groupBy=COUNTERPARTY\|MONTH\|TIER&from=&to=&direction=SALES\|PURCHASES` | 吨数与金额汇总 |
| 平台 | `GET /api/platform/tenants?status=PENDING_REVIEW` · `POST /{id}/approve` · `POST /{id}/reject` | 企业审核 |
| | `PUT /api/platform/tenants/{id}/status` · `PUT /api/platform/price-template` | 停用/恢复企业 · 默认价格模板 |

## 代码结构

```
src/main/java/com/wastelink/
  auth/ tenant/ platform/     注册登录、企业与账号、平台管理
  security/                   JWT、当前用户上下文、账号状态校验
  pricing/                    定价引擎（纯逻辑）与价格模板
  contract/ fleet/            合同、车辆司机
  weighbill/ inspection/      地磅单、检测报告
  settlement/ report/         结算、报表
  common/                     异常、分页、文件存储、时区
src/main/resources/db/migration/   Flyway 脚本（已上线的脚本不要修改，新增 V2__...）
src/main/resources/static/         官网登录页
```
