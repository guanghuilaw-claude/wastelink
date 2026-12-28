# 伟链 WasteLink 固废供应链协同平台

中文名“伟链”，英文名 WasteLink（作商标用）。

连接产废方（供应端）、收运方（供应链服务企业）和处置利用终端（垃圾焚烧厂）的多租户 SaaS。
依据《WasteLink 需求文档 v2.0》开发，开发计划见 [docs/开发计划.md](docs/开发计划.md)。

技术栈：Java 21 · Spring Boot 3.4 · PostgreSQL 16 · Flyway · 网页端为静态页面（由 Spring Boot 直接提供）· 微信小程序用 uni-app（Vue 3），在 [miniapp/](miniapp/README.md)。

## 已实现功能

| 模块 | 说明 |
| --- | --- |
| 官网与登录 | 简洁首页 + 大登录框；所有角色统一登录入口；平台管理员入口不在官网展示 |
| 企业注册 | 注册即创建企业（租户）并绑定唯一角色：供应端 / 供应链服务企业 / 垃圾焚烧厂；注册人为负责人；平台审核通过后才能登录，不通过须写明原因，可修改后重新注册 |
| 企业内账号 | 负责人、主管、操作员三级；负责人管理账号；负责人看全部合同，主管、操作员只看分配给自己的合同及其下磅单、报告、结算和统计（合同详情页“分配经办人”），主管签的合同自动分配给自己 |
| 合同 | 供应端 ↔ 供应链服务企业、供应链服务企业之间（收购合同，后者签订时选买料或卖料）、供应链服务企业或供应端（直签）↔ 焚烧厂（供货合同）；合格单价必填；供货合同自动带入平台默认价，收购合同由双方填价；修改方自动确认，对方确认后生效 |
| 车辆司机 | 司机不设账号，由企业录入，区分雇佣 / 挂靠；可归属到合同 |
| 地磅单 | 焚烧厂录入或 CSV 批量导入（UTF-8 / GBK 自动识别）；多级供应链：每层买料的供应链服务企业把磅单关联到自己的收购合同，各层分别结算，每家只看得到自己签的合同；卖料合同可设默认上游，新车次自动逐层关联 |
| 检测报告 | 第三方检测报告（抽检）上传（PDF/JPG/PNG）、一份报告可关联多张地磅单；焚烧厂主管或负责人确认后用于结算（他们自己上传的直接生效，操作员上传的也要确认） |
| 结算 | 按合同和期间生成；有报告的按热值分档、含水率扣减自动计价，未抽检车次视为合格、按合同合格单价计价（不拒收、不扣含水率）；双方确认；已确认的不能作废，修改须一方申请、另一方同意后重新确认；改动规则单价须写原因；每步操作留记录，不能改删 |
| 统计报表 | 本月概览；按对方企业 / 月份 / 热值档位汇总吨数和金额 |
| 平台管理 | 注册审核、企业列表、启用 / 停用企业（立即生效）、维护默认价格模板 |
| 微信小程序 | 微信一键登录（首次绑定平台账号）；首页待办、合同、磅单、检测报告、结算、我的；焚烧厂手机录入磅单；拍照上传检测报告；手机上确认合同和结算单。见 [miniapp/README.md](miniapp/README.md) |

## 计价规则（需求文档第 6 节）

- 重量以焚烧厂地磅单净重为准；低位热值和含水率以第三方检测报告为准。
- 默认供货价：低于 2200 大卡拒收；2200–2500 为 50 元/吨；2500–3000 为 60；3000–4000 为 80；4000–5000 为 90；5000 及以上双方议定。
- 分界值归高一档（2500 按 60 元，正好 5000 归“双方议定”）。
- 含水率超过 46% 默认降价 10%（合同里可调）；超过 60% 拒收。
- 单价、金额保留 2 位小数，四舍五入。

规则实现在 `src/main/java/com/wastelink/pricing/PricingEngine.java`，测试见 `PricingEngineTest`。

## 本地运行

需要 JDK 21、Maven 3.9、PostgreSQL 16。

```bash
# 1. 建库
sudo -u postgres psql -c "CREATE USER wastelink WITH PASSWORD 'wastelink';" \
                      -c "CREATE DATABASE wastelink OWNER wastelink;"

# 2. 启动（首次启动会自动建表，并用 ADMIN_PASSWORD 创建平台管理员 admin）
JWT_SECRET=$(openssl rand -hex 32) ADMIN_PASSWORD='至少8位的密码' mvn spring-boot:run

# 3. 打开 http://localhost:8080
```

## 部署（Docker）

```bash
cp .env.example .env      # 填写 DB_PASSWORD、JWT_SECRET、ADMIN_PASSWORD
docker compose up -d --build
```

- 数据库数据在卷 `pgdata`，检测报告文件在卷 `appdata`，备份时两者都要备份。
- 平台管理员创建后，可以把 `.env` 里的 `ADMIN_PASSWORD` 删掉。
- 对外提供服务时请在前面加 HTTPS 反向代理（如 Nginx），只暴露 443。

### 环境变量

| 变量 | 说明 | 默认值 |
| --- | --- | --- |
| `DB_URL` | 数据库连接 | `jdbc:postgresql://localhost:5432/wastelink` |
| `DB_USERNAME` / `DB_PASSWORD` | 数据库账号 | `wastelink` / `wastelink` |
| `JWT_SECRET` | 登录令牌签名密钥，**必须设置**，至少 32 位随机字符；换了它所有人要重新登录 | 无，不设则启动失败 |
| `FORWARD_HEADERS` | 反向代理传来的客户端地址：`native` 信任内网代理的 `X-Forwarded-For`（nginx 要设置这个头），`none` 不信任 | `native` |
| `JWT_TTL_HOURS` | 登录有效期（小时） | 12 |
| `ADMIN_USERNAME` / `ADMIN_PASSWORD` | 首次启动时创建的平台管理员 | `admin` / 空（不创建） |
| `REPORT_DIR` | 检测报告文件目录 | `./data/reports` |
| `SERVER_PORT` | 端口 | 8080 |
| `WX_APPID` / `WX_SECRET` | 微信小程序 AppID、AppSecret（小程序后台 → 开发管理 → 开发设置） | 空（小程序不能用微信登录，只能账号密码登录） |
| `WX_MOCK` | 只用于开发测试：不调微信接口 | `false` |
| `AI_KEY_SECRET` | 加密保存 AI 模型 API 密钥的主密钥，**生产环境建议单独设置**，设好后不要再改（改了要在平台管理里重填模型密钥） | 同 `JWT_SECRET` |
| `PDF_FONT` | 对账单 PDF 用的中文字体文件（TTC 在路径后写 `,序号`）。Docker 镜像已装文泉驿正黑，一般不用设 | 自动查找文泉驿正黑、Noto Sans CJK |

### 大客户私有部署

同一套代码、同一个镜像，单独部署一份（独立数据库）即可。数据按企业行级隔离，私有部署时库里只有该客户和它的合作方。

## 测试

```bash
mvn test        # 单元测试：计价引擎、CSV 编码识别
mvn verify      # 另跑端到端集成测试，需要本机 PostgreSQL 的 wastelink_test 库
```

建测试库：`sudo -u postgres psql -c "CREATE DATABASE wastelink_test OWNER wastelink;"`。集成测试每次运行会清空该库。

## 接口一览

所有接口返回 `{ code, message, data }`，`code = 0` 为成功；除登录注册外都需要请求头 `Authorization: Bearer <token>`。

| 路径 | 用途 |
| --- | --- |
| `POST /api/auth/register`、`/login`；`GET /me`；`POST /password` | 注册、登录、当前账号、改密码（返回新令牌，其他设备的登录失效） |
| `POST /api/auth/wx-login`、`/wx-bind`、`/wx-unbind` | 小程序微信登录、绑定账号、解除绑定 |
| `/api/users` | 企业内账号管理 |
| `/api/tenants/me`、`/directory` | 本企业资料、企业名录（签合同选对方） |
| `/api/contracts` | 合同：列表、新建、修改、`/confirm?termsVersion=`（须带上看到的条款版本）、`/terminate`、`/fleet`、`/default-upstream` 默认上游合同 |
| `/api/fleet/vehicles`、`/drivers` | 车辆、司机 |
| `/api/tickets` | 地磅单；`/import` CSV 导入；`/{id}/source-contract` 关联本企业的上游收购合同 |
| `/api/quality-reports` | 检测报告：上传、`/mp` 小程序拍照上传、`/pending` 待我确认、`/review` 确认或退回、`/tickets` 关联磅单、`/file` 下载 |
| `/api/settlements` | 结算：生成、`/items/{id}/price` 填写或改价、`/confirm?revision=`（须带上看到的版本）、`/cancel`、`/change-request`（`/approve`、`/reject`）、`/logs` 操作记录 |
| `/api/pricing/default-template`、`/trial` | 查看默认价、试算 |
| `/api/stats/overview`、`/settlement` | 统计 |
| `/api/admin/**` | 平台管理（仅平台管理员） |

## 项目结构

```
src/main/java/com/wastelink/
  common/       统一返回、业务异常、编号生成、枚举
  security/     JWT、当前用户、权限工具
  tenant/ user/ admin/
  pricing/      计价引擎、价格模板
  contract/ fleet/ weighbridge/ quality/ settlement/ report/
src/main/resources/
  db/migration/ Flyway 迁移脚本
  static/       官网、工作台（app.html）、平台管理（admin.html）
miniapp/        微信小程序（uni-app + Vue 3），说明见 miniapp/README.md
```
