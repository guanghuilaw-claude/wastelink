# 伟链 WasteLink 项目约定

品牌：中文名“伟链”，英文名 WasteLink（商标）。中文页面标题用“伟链”，品牌标识中英文并排（伟链 + Waste**Link**，Link 用品牌绿）。

固废供应链多租户 SaaS。需求以《WasteLink 需求文档 v2.0》为准（claude.ai 上的 Claude Doc），开发计划在 `docs/开发计划.md`。

## 运行与测试

- 启动：`JWT_SECRET=... ADMIN_PASSWORD=... mvn spring-boot:run`（`JWT_SECRET` 至少 32 位，没有默认值；同一台机器上固定用一个，换了要重新登录、AI 模型密钥要重填）（需要本机 PostgreSQL，库 `wastelink`）。
- 单元测试：`mvn test`；含集成测试：`mvn verify`（库 `wastelink_test`，每次会被清空）。
- 改了计价规则必须同步改 `PricingEngineTest`；改了业务流程要同步改 `BusinessFlowIT`。

## 约定

- 面向用户的文字一律中文：异常消息（`BizException`）、校验消息、页面文案。
- 多租户隔离在服务层做：每个查询都要以当前企业 `SecurityUtils.tenantId()` 过滤；跨企业数据（合同、地磅单、报告、结算）以“本企业是合同一方”为可见条件，不可见时返回“不存在”（404），不要返回 403 暴露存在性。
- 金额用 `BigDecimal`：单价、金额 2 位，重量（吨）3 位，`HALF_UP`。
- 表结构只通过新增 Flyway 脚本修改（`V2__xxx.sql` …），不要改已发布的脚本。`ddl-auto` 为 `validate`。
- 改合同用 `ContractRepository.findForUpdate` 锁行后再改；改条款要给 `termsVersion` 加 1，确认接口靠它核对对方看到的版本。
- 改账号的角色、启用状态或密码时调用 `AppUser.revokeTokens()`，让旧登录失效。
- 检测报告只有焚烧厂的主管和负责人能确认、退回；操作员上传的也是待确认。已确认的报告只有他们能换成另一份已确认的、能给它加地磅单。
- 一方确认另一方能改的内容时（合同、结算单、检测报告），确认接口要带看到的版本号；改内容时版本号加 1。
- 实体之间不用 JPA 关联（除合同档位、结算明细这类聚合内部），跨模块用 ID 引用。
- 网页端为原生 JS，无构建步骤；拼 HTML 时所有动态值必须经过 `WL.esc()`。
- 分页接口：列表页用 `WL.pager` 翻页；下拉选项、待办清单用 `apiAll` 取全部；合计数由后端按全部结果算，不在页面上累加当前页。
- 不抽检、按合格单价结算是常态，抽检是少数：页面上“未抽检”和“已结算”只用灰色小字，不用标签或弹窗。已结算的车次允许补挂检测报告（不拦截），结算单金额不变；结算单号只给该结算单的双方看。
- 小程序在 `miniapp/`（uni-app + Vue 3）：`npm run build:mp-weixin` 出微信小程序，`npm run build:h5` 出手机网页（可用浏览器测试）。和网页端调同一套接口；视觉规范同 `docs/前端视觉规范.md`。小程序 `wx.uploadFile` 只能传文本字段，所以上传接口另开 `/mp` 变体。
- 时间：数据库存 UTC（timestamptz），业务日期按北京时间（`TicketService.ZONE`）。

## 权限

- 企业类型：供应端和供应链服务企业、供应链服务企业之间签收购合同；供应链服务企业或供应端（直签）和焚烧厂签供货合同；地磅单只有焚烧厂录入；车辆司机只有供应端、供应链服务企业录入。
- 多级供应链：供货合同在 `weighbridge_ticket.contract_id`，往上每层的收购合同在 `ticket_link`，规则集中在 `TicketChain`（每家每车一个上游、同一企业不重复出现、先上游后下游取消）。查“磅单涉及哪些合同”用视图 `ticket_contract`。给前端的磅单和报告只能带当前企业自己签的合同编号，不能透露别的层。
- 账号角色：负责人（全部，含账号管理、终止合同）、主管（签合同、确认合同、结算和检测报告）、操作员（录入、查询）。
- 企业内数据范围（需求 3.1）：负责人看本企业全部合同；主管、操作员只看 `contract_assignment` 分配给自己的合同及其下数据。新增涉及合同数据的查询必须经过 `ContractAccess`（列表用 `scope()`，单条用 `canSee` / `require`），看不到按 404 处理。
- 平台管理员只能访问 `/api/admin/**`，不能调用企业接口。

## 二期

- AI 模型由平台管理员统一配置（`/api/admin/ai`，`ai_model` / `ai_feature`），企业不能自选。调用走 `AiClient.chat(AiFeature, ...)`，兼容 OpenAI 的 `/chat/completions`。模型 API 密钥用 `AiKeyCipher` 加密入库，接口只返回末 4 位，不要在日志或响应里输出明文。
- 报告里的数字一律由系统计算，AI 只写分析文字。
- 对账单（`statement`）：一方生成即本方确认，合同对方确认后锁定；已确认的对账单、明细和操作记录有数据库触发器保护，不能改不能删。
- PDF 用 OpenPDF + `PdfFonts`（中文字体，镜像里装了文泉驿正黑）。
