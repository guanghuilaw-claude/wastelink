package com.wastelink.flow;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.wastelink.TestDbConfig;
import org.junit.jupiter.api.MethodOrderer;
import org.junit.jupiter.api.Order;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestInstance;
import org.junit.jupiter.api.TestMethodOrder;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;

/**
 * 主业务流程：注册三方 → 签合同 → 车辆司机 → 地磅单 → 检测报告 → 结算 → 统计；以及租户隔离和权限。
 * 需要本机 PostgreSQL（库 wastelink_test）。
 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Import(TestDbConfig.class)
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
@TestMethodOrder(MethodOrderer.OrderAnnotation.class)
class BusinessFlowIT {
    @Autowired
    MockMvc mvc;
    @Autowired
    ObjectMapper om;
    @Autowired
    org.springframework.jdbc.core.JdbcTemplate jdbc;

    String supplier, chain, plant, admin, operator;
    long supplierId, chainId, plantId;
    long supplyContract, purchaseContract;
    long t1, t2, t3;
    long supplySettlement;

    // ---------- helpers ----------

    JsonNode call(MockHttpServletRequestBuilder req, String token, Object body, int expectStatus) throws Exception {
        if (token != null) {
            req.header("Authorization", "Bearer " + token);
        }
        if (body != null) {
            req.contentType(MediaType.APPLICATION_JSON).content(om.writeValueAsString(body));
        }
        var res = mvc.perform(req).andReturn().getResponse();
        String text = res.getContentAsString(StandardCharsets.UTF_8);
        assertThat(res.getStatus()).as("HTTP 状态，响应：" + text).isEqualTo(expectStatus);
        return text.isEmpty() ? null : om.readTree(text);
    }

    JsonNode ok(MockHttpServletRequestBuilder req, String token, Object body) throws Exception {
        return call(req, token, body, 200).get("data");
    }

    JsonNode register(String user, String company, String type, String code) throws Exception {
        JsonNode r = ok(post("/api/auth/register"), null, Map.of(
                "company", Map.of("name", company, "type", type, "creditCode", code),
                "username", user, "password", "password123", "displayName", user + "负责人"));
        assertThat(r.get("status").asText()).isEqualTo("PENDING_REVIEW");
        return r;
    }

    /** 注册 → 平台审核通过 → 登录，返回登录结果 */
    JsonNode registerApproved(String user, String company, String type, String code) throws Exception {
        long id = register(user, company, type, code).get("tenantId").asLong();
        ok(post("/api/admin/tenants/" + id + "/approve"), admin, null);
        return ok(post("/api/auth/login"), null, Map.of("username", user, "password", "password123"));
    }

    /** 按当前条款版本确认合同（页面上看到什么版本就带什么版本） */
    MockHttpServletRequestBuilder confirmContract(long id) {
        return post("/api/contracts/" + id + "/confirm")
                .param("termsVersion", "" + jdbc.queryForObject("SELECT terms_version FROM contract WHERE id = ?",
                        Integer.class, id));
    }

    MockHttpServletRequestBuilder confirmSettlement(long id) {
        return post("/api/settlements/" + id + "/confirm")
                .param("revision", "" + jdbc.queryForObject("SELECT revision FROM settlement WHERE id = ?",
                        Integer.class, id));
    }

    /** 按检测报告当前版本确认 */
    Map<String, Object> approval(long reportId) {
        return Map.of("approve", true, "revision",
                jdbc.queryForObject("SELECT revision FROM quality_report WHERE id = ?", Integer.class, reportId));
    }

    // ---------- flow ----------

    @Test
    @Order(1)
    void 注册三方企业_平台审核后统一登录() throws Exception {
        // 平台管理员走同一个登录入口
        admin = ok(post("/api/auth/login"), null, Map.of("username", "admin", "password", "admin-test-pass"))
                .get("token").asText();

        // 注册后待审核，不能登录
        long sid = register("supplier1", "某某造纸厂", "SUPPLIER", "91330000000000001A").get("tenantId").asLong();
        JsonNode denied = call(post("/api/auth/login"), null,
                Map.of("username", "supplier1", "password", "password123"), 401);
        assertThat(denied.get("message").asText()).contains("审核中");
        assertThat(ok(get("/api/admin/tenants/pending-count"), admin, null).asLong()).isEqualTo(1);
        JsonNode pending = ok(get("/api/admin/tenants?status=PENDING_REVIEW"), admin, null);
        assertThat(pending.get("total").asLong()).isEqualTo(1);
        // 审核中不能重复注册
        call(post("/api/auth/register"), null, Map.of(
                "company", Map.of("name", "重复", "type", "SUPPLIER", "creditCode", "91330000000000001A"),
                "username", "dup1", "password", "password123", "displayName", "x"), 409);

        // 不通过必须写原因；企业登录时看到原因
        call(post("/api/admin/tenants/" + sid + "/reject"), admin, Map.of("reason", " "), 400);
        ok(post("/api/admin/tenants/" + sid + "/reject"), admin, Map.of("reason", "营业执照名称与填写不一致"));
        JsonNode rejected = call(post("/api/auth/login"), null,
                Map.of("username", "supplier1", "password", "password123"), 401);
        assertThat(rejected.get("message").asText()).contains("营业执照名称与填写不一致");
        // 已处理的不能再审；未审核通过的不能直接启用
        call(post("/api/admin/tenants/" + sid + "/approve"), admin, null, 409);
        call(post("/api/admin/tenants/" + sid + "/status"), admin, Map.of("status", "ACTIVE"), 409);

        // 修改资料后用同一信用代码重新注册，审核通过后登录
        JsonNode s = registerApproved("supplier1", "某某造纸厂", "SUPPLIER", "91330000000000001A");
        supplier = s.get("token").asText();
        supplierId = s.at("/account/tenantId").asLong();
        assertThat(s.at("/account/role").asText()).isEqualTo("OWNER");

        JsonNode c = registerApproved("chain1", "某某供应链服务公司", "SUPPLY_CHAIN", "91330000000000002B");
        chain = c.get("token").asText();
        chainId = c.at("/account/tenantId").asLong();

        JsonNode p = registerApproved("plant1", "某某垃圾焚烧发电厂", "INCINERATOR", "91330000000000003C");
        plant = p.get("token").asText();
        plantId = p.at("/account/tenantId").asLong();
        assertThat(p.at("/account/tenantTypeLabel").asText()).isEqualTo("垃圾焚烧厂");
        call(post("/api/auth/login"), null, Map.of("username", "plant1", "password", "wrong-pass"), 401);

        // 信用代码重复不能再注册
        call(post("/api/auth/register"), null, Map.of(
                "company", Map.of("name", "重复", "type", "SUPPLIER", "creditCode", "91330000000000001A"),
                "username", "dup1", "password", "password123", "displayName", "x"), 409);
    }

    @Test
    @Order(2)
    void 企业内账号_操作员不能签合同() throws Exception {
        ok(post("/api/users"), chain, Map.of("username", "chain_op", "password", "password123",
                "displayName", "调度员", "role", "OPERATOR"));
        operator = ok(post("/api/auth/login"), null, Map.of("username", "chain_op", "password", "password123"))
                .get("token").asText();
        call(post("/api/contracts"), operator, Map.of("counterpartyTenantId", plantId, "name", "x",
                "wasteType", "造纸污泥", "qualifiedPrice", 40, "startDate", "2026-12-01", "endDate", "2027-12-31"), 403);
        // 操作员不能管理账号
        call(post("/api/users"), operator, Map.of("username", "x_op", "password", "password123",
                "displayName", "x", "role", "OPERATOR"), 403);
    }

    @Test
    @Order(3)
    void 供货合同自动带入平台默认价格_双方确认后生效() throws Exception {
        // 合格单价必填：检测为抽检，未抽检车次视为合格，按合格单价结算
        JsonNode missing = call(post("/api/contracts"), chain, Map.of("counterpartyTenantId", plantId,
                "name", "2027 年度造纸污泥供货合同", "wasteType", "造纸污泥",
                "startDate", "2026-12-01", "endDate", "2027-12-31"), 400);
        assertThat(missing.get("message").asText()).contains("合格单价");
        call(post("/api/contracts"), chain, Map.of("counterpartyTenantId", plantId,
                "name", "x", "wasteType", "造纸污泥", "qualifiedPrice", -1,
                "startDate", "2026-12-01", "endDate", "2027-12-31"), 400);
        JsonNode c = ok(post("/api/contracts"), chain, Map.of("counterpartyTenantId", plantId,
                "name", "2027 年度造纸污泥供货合同", "wasteType", "造纸污泥", "qualifiedPrice", 40,
                "startDate", "2026-12-01", "endDate", "2027-12-31"));
        assertThat(c.get("qualifiedPrice").decimalValue()).isEqualByComparingTo("40.00");
        supplyContract = c.get("id").asLong();
        assertThat(c.get("type").asText()).isEqualTo("SUPPLY");
        assertThat(c.at("/seller/tenantId").asLong()).isEqualTo(chainId);
        assertThat(c.get("tiers")).hasSize(6);
        assertThat(c.at("/tiers/2/unitPrice").decimalValue()).isEqualByComparingTo("60");
        assertThat(c.get("status").asText()).isEqualTo("PENDING");
        assertThat(c.at("/seller/confirmed").asBoolean()).isTrue();
        assertThat(c.at("/buyer/confirmed").asBoolean()).isFalse();

        // 供应端看不到供应链公司与焚烧厂的合同
        call(get("/api/contracts/" + supplyContract), supplier, null, 404);

        // 未生效时焚烧厂不能录地磅单
        call(post("/api/tickets"), plant, ticket("X-0", 20, 10, "2026-12-10T08:00:00"), 400);

        JsonNode confirmed = ok(confirmContract(supplyContract), plant, null);
        assertThat(confirmed.get("status").asText()).isEqualTo("ACTIVE");
    }

    @Test
    @Order(4)
    void 收购合同不带默认单价_由双方填写() throws Exception {
        JsonNode blank = ok(post("/api/contracts"), chain, Map.of("counterpartyTenantId", supplierId,
                "name", "污泥收购合同", "wasteType", "造纸污泥", "qualifiedPrice", 15,
                "startDate", "2026-12-01", "endDate", "2027-12-31"));
        assertThat(blank.get("type").asText()).isEqualTo("PURCHASE");
        assertThat(blank.at("/seller/tenantId").asLong()).isEqualTo(supplierId);
        assertThat(blank.at("/tiers/2/unitPrice").isNull()).isTrue();
        purchaseContract = blank.get("id").asLong();

        // 供应端修改价格后，供应链公司需要重新确认
        var rules = Map.of("tiers", new Object[]{
                        Map.of("minCalorific", 0, "maxCalorific", 2200, "rejected", true),
                        Map.of("minCalorific", 2200, "unitPrice", 20, "rejected", false)},
                "moistureThreshold", 46, "moistureDeductionRate", 0.10, "moistureRejectThreshold", 60);
        // 修改时同样必填合格单价
        call(put("/api/contracts/" + purchaseContract), supplier, Map.of(
                "name", "污泥收购合同", "wasteType", "造纸污泥", "startDate", "2026-12-01",
                "endDate", "2027-12-31", "rules", rules), 400);
        JsonNode edited = ok(put("/api/contracts/" + purchaseContract), supplier, Map.of(
                "name", "污泥收购合同", "wasteType", "造纸污泥", "startDate", "2026-12-01",
                "endDate", "2027-12-31", "rules", rules, "qualifiedPrice", 18));
        assertThat(edited.get("qualifiedPrice").decimalValue()).isEqualByComparingTo("18.00");
        assertThat(edited.at("/seller/confirmed").asBoolean()).isTrue();
        assertThat(edited.at("/buyer/confirmed").asBoolean()).isFalse();
        assertThat(ok(confirmContract(purchaseContract), chain, null).get("status").asText())
                .isEqualTo("ACTIVE");

        // 不允许的组合（如供应链公司对供应链公司）不能签约
        call(post("/api/contracts"), chain, Map.of("counterpartyTenantId", chainId, "name", "x",
                "wasteType", "x", "qualifiedPrice", 20, "startDate", "2026-12-01", "endDate", "2027-12-31"), 400);
    }

    @Test
    @Order(5)
    void 车辆司机登记并归属合同() throws Exception {
        long v = ok(post("/api/fleet/vehicles"), chain, Map.of("plateNo", "浙a 12345", "enabled", true))
                .get("id").asLong();
        long d = ok(post("/api/fleet/drivers"), chain, Map.of("name", "张师傅", "employmentType", "AFFILIATED",
                "idCardNo", "330102199001011234", "enabled", true)).get("id").asLong();
        JsonNode c = ok(put("/api/contracts/" + supplyContract + "/fleet"), chain,
                Map.of("vehicleIds", new long[]{v}, "driverIds", new long[]{d}));
        assertThat(c.at("/vehicles/0/label").asText()).isEqualTo("浙A12345");
        assertThat(c.at("/drivers/0/label").asText()).isEqualTo("张师傅（挂靠）");
        // 焚烧厂不能登记车辆
        call(post("/api/fleet/vehicles"), plant, Map.of("plateNo", "浙B00000", "enabled", true), 403);
    }

    Map<String, Object> ticket(String no, double gross, double tare, String at) {
        return Map.of("ticketNo", no, "contractId", supplyContract, "plateNo", "浙A12345", "driverName", "张师傅",
                "grossWeight", gross, "tareWeight", tare, "weighedAt", at);
    }

    @Test
    @Order(6)
    void 焚烧厂录入和导入地磅单() throws Exception {
        JsonNode t = ok(post("/api/tickets"), plant, ticket("BD-001", 30.5, 10.5, "2026-12-10T08:30:00"));
        t1 = t.get("id").asLong();
        assertThat(t.get("netWeight").decimalValue()).isEqualByComparingTo("20.000");
        assertThat(t.get("vehicleId").isNull()).isFalse();
        assertThat(t.get("driverId").isNull()).isFalse();

        call(post("/api/tickets"), plant, ticket("BD-001", 30, 10, "2026-12-10T09:00:00"), 409);
        call(post("/api/tickets"), plant, ticket("BD-BAD", 10, 20, "2026-12-10T09:00:00"), 400);
        call(post("/api/tickets"), plant, ticket("BD-OLD", 30, 10, "2026-11-30T09:00:00"), 400);
        call(post("/api/tickets"), chain, ticket("BD-X", 30, 10, "2026-12-10T09:00:00"), 403);

        // CSV：有错误整批不导入
        String bad = "磅单号,车牌号,司机,毛重,皮重,过磅时间,备注\nBD-002,浙A12345,张师傅,25,10,2026-12-11 10:00,\n"
                + "BD-003,浙A12345,张师傅,abc,10,2026-12-11 11:00,\n";
        JsonNode r = ok(multipart("/api/tickets/import").file(csv(bad)).param("contractId", "" + supplyContract),
                plant, null);
        assertThat(r.get("imported").asInt()).isZero();
        assertThat(r.at("/errors/0/line").asInt()).isEqualTo(3);

        String good = "磅单号,车牌号,司机,毛重,皮重,过磅时间,备注\nBD-002,浙A12345,张师傅,25,10,2026-12-11 10:00,\n"
                + "BD-003,浙A12345,张师傅,22.5,10,2026/12/12 11:00,夜班\n";
        r = ok(multipart("/api/tickets/import").file(csv(good)).param("contractId", "" + supplyContract), plant, null);
        assertThat(r.get("imported").asInt()).isEqualTo(2);

        JsonNode list = ok(get("/api/tickets").param("contractId", "" + supplyContract), chain, null);
        assertThat(list.get("total").asInt()).isEqualTo(3);
        for (JsonNode n : list.get("items")) {
            switch (n.get("ticketNo").asText()) {
                case "BD-002" -> t2 = n.get("id").asLong();
                case "BD-003" -> t3 = n.get("id").asLong();
                default -> { }
            }
        }
        // 供应端暂时看不到（还没关联收购合同）
        assertThat(ok(get("/api/tickets"), supplier, null).get("total").asInt()).isZero();
    }

    MockMultipartFile csv(String content) {
        return new MockMultipartFile("file", "t.csv", "text/csv", content.getBytes(StandardCharsets.UTF_8));
    }

    MockMultipartFile reportData(Map<String, Object> data) throws Exception {
        return new MockMultipartFile("data", "", MediaType.APPLICATION_JSON_VALUE, om.writeValueAsBytes(data));
    }

    @Test
    @Order(7)
    void 第三方检测报告上传与确认() throws Exception {
        // 焚烧厂上传：直接确认。热值 2500（分界值归高一档 60 元），含水率 47%（降 10%）
        JsonNode r1 = ok(multipart("/api/quality-reports")
                .file(reportData(Map.of("reportNo", "JC-001", "contractId", supplyContract, "labName", "某检测中心",
                        "reportedOn", "2026-12-11", "calorificValue", 2500, "moisture", 47,
                        "ticketIds", new long[]{t1})))
                .file(new MockMultipartFile("file", "报告.pdf", "application/pdf", "%PDF-1.4".getBytes())), plant, null);
        assertThat(r1.get("status").asText()).isEqualTo("CONFIRMED");
        assertThat(r1.get("hasFile").asBoolean()).isTrue();
        long r1Id = r1.get("id").asLong();
        var file = mvc.perform(get("/api/quality-reports/" + r1Id + "/file").header("Authorization", "Bearer " + chain))
                .andReturn().getResponse();
        assertThat(file.getStatus()).isEqualTo(200);

        // 供应链公司上传：待焚烧厂确认。热值正好 5000 → 双方议定档
        JsonNode r2 = ok(multipart("/api/quality-reports")
                .file(reportData(Map.of("reportNo", "JC-002", "contractId", supplyContract, "labName", "某检测中心",
                        "reportedOn", "2026-12-12", "calorificValue", 5000, "moisture", 40,
                        "ticketIds", new long[]{t2, t3}))), chain, null);
        assertThat(r2.get("status").asText()).isEqualTo("PENDING");
        long r2Id = r2.get("id").asLong();
        call(post("/api/quality-reports/" + r2Id + "/review"), chain, Map.of("approve", true), 403);

        // 未确认的报告不能用于结算：只结算 t1，t2/t3 被跳过
        JsonNode s = ok(post("/api/settlements"), plant, Map.of("contractId", supplyContract,
                "periodStart", "2026-12-01", "periodEnd", "2026-12-31"));
        assertThat(s.get("items")).hasSize(1);
        assertThat(s.get("skipped")).hasSize(2);
        ok(post("/api/settlements/" + s.get("id").asLong() + "/cancel"), plant, null);

        assertThat(ok(post("/api/quality-reports/" + r2Id + "/review"), plant, approval(r2Id))
                .get("status").asText()).isEqualTo("CONFIRMED");
    }

    @Test
    @Order(8)
    void 生成结算单_议价_双方确认() throws Exception {
        JsonNode s = ok(post("/api/settlements"), plant, Map.of("contractId", supplyContract,
                "periodStart", "2026-12-01", "periodEnd", "2026-12-31"));
        supplySettlement = s.get("id").asLong();
        assertThat(s.get("items")).hasSize(3);
        JsonNode i1 = find(s, "BD-001");
        assertThat(i1.get("unitPrice").decimalValue()).isEqualByComparingTo("54.00");   // 60 × 90%
        assertThat(i1.get("amount").decimalValue()).isEqualByComparingTo("1080.00");    // 54 × 20 吨
        assertThat(find(s, "BD-002").get("result").asText()).isEqualTo("NEGOTIATION");
        assertThat(s.get("negotiationCount").asInt()).isEqualTo(2);
        assertThat(s.get("buyerConfirmed").asBoolean()).isFalse();

        // 同一张磅单不能重复结算
        call(post("/api/settlements"), chain, Map.of("contractId", supplyContract,
                "periodStart", "2026-12-01", "periodEnd", "2026-12-31"), 400);
        // 已结算的地磅单不能修改
        call(put("/api/tickets/" + t1), plant, ticket("BD-001", 31, 10, "2026-12-10T08:30:00"), 400);

        call(confirmSettlement(supplySettlement), plant, null, 400);
        for (String no : new String[]{"BD-002", "BD-003"}) {
            s = ok(put("/api/settlements/" + supplySettlement + "/items/" + find(s, no).get("id").asLong() + "/price"),
                    chain, Map.of("basePrice", 100));
        }
        // 15 吨 × 100 + 12.5 吨 × 100 + 1080 = 3830
        assertThat(s.get("totalAmount").decimalValue()).isEqualByComparingTo("3830.00");
        assertThat(s.get("totalNetWeight").decimalValue()).isEqualByComparingTo("47.500");
        assertThat(s.get("sellerConfirmed").asBoolean()).isTrue();
        // 两个请求同时确认同一张单，后到者必须看到已生效的状态。
        String url = "/api/settlements/" + supplySettlement;
        var barrier = new java.util.concurrent.CyclicBarrier(2);
        try (var pool = java.util.concurrent.Executors.newFixedThreadPool(2)) {
            java.util.concurrent.Callable<Integer> confirm = () -> {
                barrier.await(10, java.util.concurrent.TimeUnit.SECONDS);
                return mvc.perform(confirmSettlement(supplySettlement).header("Authorization", "Bearer " + plant))
                        .andReturn().getResponse().getStatus();
            };
            var first = pool.submit(confirm);
            var second = pool.submit(confirm);
            assertThat(List.of(first.get(), second.get())).containsExactlyInAnyOrder(200, 400);
        }
        s = ok(get(url), plant, null);
        assertThat(s.get("status").asText()).isEqualTo("CONFIRMED");
        call(post("/api/settlements/" + supplySettlement + "/cancel"), plant, null, 400);
    }

    JsonNode find(JsonNode settlement, String ticketNo) {
        for (JsonNode i : settlement.get("items")) {
            if (i.get("ticketNo").asText().equals(ticketNo)) {
                return i;
            }
        }
        throw new AssertionError("没有明细 " + ticketNo);
    }

    @Test
    @Order(9)
    void 关联收购合同后与供应端结算() throws Exception {
        // 焚烧厂、供应端都不能关联
        call(put("/api/tickets/" + t1 + "/source-contract"), plant, Map.of("sourceContractId", purchaseContract), 403);
        ok(put("/api/tickets/" + t1 + "/source-contract"), chain, Map.of("sourceContractId", purchaseContract));

        JsonNode list = ok(get("/api/tickets"), supplier, null);
        assertThat(list.get("total").asInt()).isEqualTo(1);
        // 供应端可以查看检测依据
        ok(get("/api/quality-reports/" + list.at("/items/0/qualityReportId").asLong()), supplier, null);

        JsonNode s = ok(post("/api/settlements"), supplier, Map.of("contractId", purchaseContract,
                "periodStart", "2026-12-01", "periodEnd", "2026-12-31"));
        // 收购价 20 元/吨，含水率 47% 降 10% → 18 × 20 吨 = 360
        assertThat(s.get("totalAmount").decimalValue()).isEqualByComparingTo("360.00");
        ok(confirmSettlement(s.get("id").asLong()), chain, null);

        // 焚烧厂看不到收购结算单
        call(get("/api/settlements/" + s.get("id").asLong()), plant, null, 404);
    }

    @Test
    @Order(10)
    void 统计报表() throws Exception {
        JsonNode o = ok(get("/api/stats/overview").param("from", "2026-12-01").param("to", "2026-12-31"), chain, null);
        assertThat(o.get("receivable").decimalValue()).isEqualByComparingTo("3830.00");
        assertThat(o.get("payable").decimalValue()).isEqualByComparingTo("360.00");

        JsonNode tiers = ok(get("/api/stats/settlement").param("groupBy", "TIER")
                .param("from", "2026-12-01").param("to", "2026-12-31"), plant, null);
        assertThat(tiers).hasSize(2);
        JsonNode months = ok(get("/api/stats/settlement").param("groupBy", "MONTH")
                .param("from", "2026-12-01").param("to", "2026-12-31"), plant, null);
        assertThat(months.at("/0/key").asText()).isEqualTo("2026-12");
        assertThat(months.at("/0/amount").decimalValue()).isEqualByComparingTo("3830.00");
    }

    @Test
    @Order(11)
    void 平台管理员_企业接口互不通用_停用企业后立即失效() throws Exception {
        call(get("/api/admin/tenants"), chain, null, 403);
        call(get("/api/contracts"), admin, null, 403);
        JsonNode tpl = ok(get("/api/admin/price-template"), admin, null);
        assertThat(tpl.get("tiers")).hasSize(6);

        ok(post("/api/admin/tenants/" + supplierId + "/status"), admin, Map.of("status", "DISABLED"));
        call(get("/api/contracts"), supplier, null, 401);
        call(post("/api/auth/login"), null, Map.of("username", "supplier1", "password", "password123"), 401);
        ok(post("/api/admin/tenants/" + supplierId + "/status"), admin, Map.of("status", "ACTIVE"));
        ok(get("/api/contracts"), supplier, null);
    }

    @Test
    @Order(12)
    void 微信小程序_绑定账号后一键登录() throws Exception {
        // 未绑定：拿到绑定凭证；绑定凭证不能当登录令牌用
        JsonNode r = ok(post("/api/auth/wx-login"), null, Map.of("code", "plant-phone"));
        assertThat(r.get("bound").asBoolean()).isFalse();
        String ticket = r.get("bindTicket").asText();
        call(get("/api/contracts"), ticket, null, 401);

        // 密码错误不能绑定；平台管理员不能绑定
        call(post("/api/auth/wx-bind"), null, Map.of("bindTicket", ticket, "username", "plant1", "password", "bad"), 401);
        call(post("/api/auth/wx-bind"), null, Map.of("bindTicket", ticket, "username", "admin", "password", "admin-test-pass"), 400);
        call(post("/api/auth/wx-bind"), null, Map.of("bindTicket", "x.y.z", "username", "plant1", "password", "password123"), 400);

        JsonNode b = ok(post("/api/auth/wx-bind"), null, Map.of("bindTicket", ticket, "username", "plant1", "password", "password123"));
        String mpToken = b.get("token").asText();
        assertThat(b.at("/account/wxBound").asBoolean()).isTrue();
        assertThat(ok(get("/api/auth/me"), mpToken, null).get("wxBound").asBoolean()).isTrue();

        // 再次进入小程序：直接登录
        r = ok(post("/api/auth/wx-login"), null, Map.of("code", "plant-phone"));
        assertThat(r.get("bound").asBoolean()).isTrue();
        assertThat(r.at("/login/account/username").asText()).isEqualTo("plant1");
        assertThat(r.path("bindTicket").asText(null)).as("已绑定的微信不再发绑定凭证").isNull();

        // 同一个微信不能同时绑定两个账号：凭证拿到后被 chain1 先绑了，plant1 再用就冲突
        String shared = bindTicketFor("shared-phone");
        ok(post("/api/auth/wx-bind"), null, Map.of("bindTicket", shared, "username", "chain1", "password", "password123"));
        call(post("/api/auth/wx-bind"), null, Map.of("bindTicket", shared, "username", "plant1", "password", "password123"), 409);

        // 账号换绑到新微信后，旧微信不能再登录
        ok(post("/api/auth/wx-bind"), null, Map.of("bindTicket", bindTicketFor("plant-phone-2"), "username", "plant1", "password", "password123"));
        assertThat(ok(post("/api/auth/wx-login"), null, Map.of("code", "plant-phone")).get("bound").asBoolean()).isFalse();
        assertThat(ok(post("/api/auth/wx-login"), null, Map.of("code", "plant-phone-2")).at("/login/account/username").asText())
                .isEqualTo("plant1");

        // 小程序拍照上传检测报告：data 为 JSON 字符串字段
        JsonNode rep = ok(multipart("/api/quality-reports/mp")
                .file(new MockMultipartFile("file", "photo.jpg", "image/jpeg", new byte[]{(byte) 0xFF, (byte) 0xD8, 1}))
                .param("data", om.writeValueAsString(Map.of("reportNo", "JC-MP-1", "contractId", supplyContract,
                        "labName", "某检测中心", "reportedOn", "2026-12-13", "calorificValue", 3100, "moisture", 41))),
                mpToken, null);
        assertThat(rep.get("status").asText()).isEqualTo("CONFIRMED");
        assertThat(rep.get("hasFile").asBoolean()).isTrue();
        call(multipart("/api/quality-reports/mp").file(new MockMultipartFile("file", "p.jpg", "image/jpeg", new byte[]{1}))
                .param("data", "{\"reportNo\":\"JC-MP-2\"}"), mpToken, null, 400);

        // 解除绑定
        ok(post("/api/auth/wx-unbind"), mpToken, null);
        assertThat(ok(get("/api/auth/me"), mpToken, null).get("wxBound").asBoolean()).isFalse();
    }

    @Test
    @Order(13)
    void 供应端直签焚烧厂_供货合同与结算() throws Exception {
        JsonNode c = ok(post("/api/contracts"), supplier, Map.of("counterpartyTenantId", plantId,
                "name", "造纸污泥直供合同", "wasteType", "造纸污泥", "qualifiedPrice", 45,
                "startDate", "2026-12-01", "endDate", "2027-12-31"));
        long direct = c.get("id").asLong();
        assertThat(c.get("type").asText()).isEqualTo("SUPPLY");
        assertThat(c.at("/seller/tenantId").asLong()).isEqualTo(supplierId);
        assertThat(c.at("/buyer/tenantId").asLong()).isEqualTo(plantId);
        assertThat(c.at("/tiers/2/unitPrice").decimalValue()).isEqualByComparingTo("60");
        assertThat(c.get("qualifiedPrice").decimalValue()).isEqualByComparingTo("45.00");
        // 供应链公司看不到别人的直签合同
        call(get("/api/contracts/" + direct), chain, null, 404);
        ok(confirmContract(direct), plant, null);

        JsonNode t = ok(post("/api/tickets"), plant, Map.of("ticketNo", "ZQ-001", "contractId", direct,
                "plateNo", "浙B66666", "driverName", "李师傅", "grossWeight", 30, "tareWeight", 10,
                "weighedAt", "2026-12-14T08:00:00"));
        ok(multipart("/api/quality-reports")
                .file(reportData(Map.of("reportNo", "ZQ-JC-1", "contractId", direct, "labName", "某检测中心",
                        "reportedOn", "2026-12-14", "calorificValue", 2800, "moisture", 40,
                        "ticketIds", new long[]{t.get("id").asLong()}))), plant, null);
        // 未抽检车次：视为合格，按合同合格单价 45 元，含水率不扣
        ok(post("/api/tickets"), plant, Map.of("ticketNo", "ZQ-002", "contractId", direct,
                "plateNo", "浙B66666", "driverName", "李师傅", "grossWeight", 20, "tareWeight", 10,
                "weighedAt", "2026-12-14T10:00:00"));
        // 供应端作为卖方可以看到地磅单并生成结算
        assertThat(ok(get("/api/tickets").param("contractId", "" + direct), supplier, null).get("total").asInt())
                .isEqualTo(2);
        JsonNode s = ok(post("/api/settlements"), supplier, Map.of("contractId", direct,
                "periodStart", "2026-12-01", "periodEnd", "2026-12-31"));
        assertThat(s.get("items")).hasSize(2);
        JsonNode un = find(s, "ZQ-002");
        assertThat(un.get("tierLabel").asText()).isEqualTo("未抽检");
        assertThat(un.get("result").asText()).isEqualTo("PRICED");
        assertThat(un.get("unitPrice").decimalValue()).isEqualByComparingTo("45.00");
        assertThat(s.get("totalAmount").decimalValue()).isEqualByComparingTo("1650.00");   // 60 × 20 + 45 × 10
        ok(confirmSettlement(s.get("id").asLong()), plant, null);

        // 焚烧厂不能和焚烧厂签
        JsonNode other = registerApproved("plant2", "另一家焚烧厂", "INCINERATOR", "91330000000000009P");
        call(post("/api/contracts"), other.get("token").asText(), Map.of("counterpartyTenantId", plantId,
                "name", "x", "wasteType", "x", "qualifiedPrice", 40, "startDate", "2026-12-01",
                "endDate", "2027-12-31"), 400);
    }

    @Test
    @Order(14)
    void 未抽检车次_视为合格按合格单价_待确认报告暂不结算() throws Exception {
        long a = ok(post("/api/tickets"), plant, ticket("BD-101", 25, 10, "2026-12-14T08:00:00")).get("id").asLong();
        long b = ok(post("/api/tickets"), plant, ticket("BD-102", 22, 10, "2026-12-14T09:00:00")).get("id").asLong();
        long c = ok(post("/api/tickets"), plant, ticket("BD-103", 21, 10, "2026-12-14T10:00:00")).get("id").asLong();
        long rejected = ok(multipart("/api/quality-reports")
                .file(reportData(Map.of("reportNo", "JC-102", "contractId", supplyContract, "labName", "某检测中心",
                        "reportedOn", "2026-12-14", "calorificValue", 3500, "moisture", 40,
                        "ticketIds", new long[]{b}))), chain, null).get("id").asLong();
        ok(post("/api/quality-reports/" + rejected + "/review"), plant, Map.of("approve", false));
        ok(multipart("/api/quality-reports")
                .file(reportData(Map.of("reportNo", "JC-103", "contractId", supplyContract, "labName", "某检测中心",
                        "reportedOn", "2026-12-14", "calorificValue", 3500, "moisture", 40,
                        "ticketIds", new long[]{c}))), chain, null);

        // 未抽检即视为合格：BD-101（无报告）、BD-102（报告退回）按合同合格单价 40 元计价，不拒收、不扣含水率；
        // BD-103 报告待确认，暂不结算
        JsonNode s = ok(post("/api/settlements"), plant, Map.of("contractId", supplyContract,
                "periodStart", "2026-12-01", "periodEnd", "2026-12-31"));
        long id = s.get("id").asLong();
        assertThat(s.get("items")).hasSize(2);
        assertThat(s.at("/skipped/0/ticketNo").asText()).isEqualTo("BD-103");
        for (String no : new String[]{"BD-101", "BD-102"}) {
            JsonNode i = find(s, no);
            assertThat(i.get("tierLabel").asText()).isEqualTo("未抽检");
            assertThat(i.get("result").asText()).isEqualTo("PRICED");
            assertThat(i.get("unitPrice").decimalValue()).isEqualByComparingTo("40.00");
            assertThat(i.get("deductionRate").decimalValue()).isEqualByComparingTo("0");
            assertThat(i.get("note").asText()).isEqualTo("未抽检，视为合格，按合格单价计价");
        }
        assertThat(s.get("negotiationCount").asInt()).isZero();
        // 15 吨 × 40 + 12 吨 × 40
        assertThat(s.get("totalAmount").decimalValue()).isEqualByComparingTo("1080.00");

        // 早先创建、没填合格单价的合同：补填前不能确认生效
        long legacy = ok(post("/api/contracts"), chain, Map.of("counterpartyTenantId", plantId, "name", "旧合同",
                "wasteType", "造纸污泥", "qualifiedPrice", 40, "startDate", "2026-12-01", "endDate", "2027-12-31"))
                .get("id").asLong();
        jdbc.update("UPDATE contract SET qualified_price = NULL WHERE id = ?", legacy);
        assertThat(call(confirmContract(legacy), plant, null, 400).get("message").asText())
                .contains("合格单价");
        ok(post("/api/contracts/" + legacy + "/terminate"), chain, null);
        ok(confirmSettlement(id), chain, null);
        assertThat(ok(get("/api/settlements/" + id), plant, null).get("status").asText()).isEqualTo("CONFIRMED");
        assertThat(a).isPositive();
    }

    @Test
    @Order(15)
    void 已确认结算单_申请修改_对方同意后重新确认_全程留痕() throws Exception {
        String base = "/api/settlements/" + supplySettlement;
        call(post(base + "/change-request"), chain, Map.of("reason", " "), 400);
        call(post(base + "/change-request"), operator, Map.of("reason", "x"), 403);

        // 第一次申请：对方不同意，结算单保持已确认
        JsonNode s = ok(post(base + "/change-request"), chain, Map.of("reason", "BD-001 热值复检结果有误"));
        assertThat(s.at("/changeRequest/byMe").asBoolean()).isTrue();
        call(post(base + "/change-request"), chain, Map.of("reason", "重复"), 409);
        call(post(base + "/change-request/approve"), chain, null, 400);
        s = ok(post(base + "/change-request/reject"), plant, Map.of("reason", "以原报告为准"));
        assertThat(s.get("status").asText()).isEqualTo("CONFIRMED");
        assertThat(s.get("changeRequest").isNull()).isTrue();

        // 第二次申请：对方同意，回到待确认，双方确认清空；确认过的结算单仍不能作废
        ok(post(base + "/change-request"), chain, Map.of("reason", "补充复检报告，BD-001 单价调整"));
        s = ok(post(base + "/change-request/approve"), plant, null);
        assertThat(s.get("status").asText()).isEqualTo("PENDING");
        assertThat(s.get("sellerConfirmed").asBoolean()).isFalse();
        assertThat(s.get("buyerConfirmed").asBoolean()).isFalse();
        assertThat(s.get("confirmedOnce").asBoolean()).isTrue();
        call(post(base + "/cancel"), plant, null, 400);

        // 改动规则算出的单价须写原因
        String item = base + "/items/" + find(s, "BD-001").get("id").asLong() + "/price";
        call(put(item), plant, Map.of("basePrice", 70), 400);
        s = ok(put(item), plant, Map.of("basePrice", 70, "reason", "按复检报告 3100 大卡，双方商定 70 元"));
        assertThat(find(s, "BD-001").get("unitPrice").decimalValue()).isEqualByComparingTo("63.00");   // 70 × 90%
        assertThat(find(s, "BD-001").get("note").asText()).isEqualTo("人工改价");
        assertThat(s.get("totalAmount").decimalValue()).isEqualByComparingTo("4010.00");   // 3830 - 1080 + 63 × 20
        assertThat(s.get("buyerConfirmed").asBoolean()).isTrue();
        call(put(item), plant, Map.of("basePrice", 70.005, "reason", "精度超限"), 400);
        call(put(item), plant, Map.of("basePrice", 71), 400);
        call(put(item), plant, Map.of("basePrice", 71, "reason", "  "), 400);
        assertThat(find(ok(get(base), plant, null), "BD-001").get("basePrice").decimalValue())
                .isEqualByComparingTo("70.00");
        s = ok(confirmSettlement(supplySettlement), chain, null);
        assertThat(s.get("status").asText()).isEqualTo("CONFIRMED");

        // 操作记录：合同双方可看，按顺序完整记录；对方以外的企业看不到
        JsonNode logs = ok(get(base + "/logs"), plant, null);
        List<String> actions = new java.util.ArrayList<>();
        logs.forEach(l -> actions.add(l.get("action").asText()));
        assertThat(actions).containsSubsequence("GENERATED", "PRICED", "PRICED", "CONFIRMED", "CHANGE_REQUESTED",
                "CHANGE_REJECTED", "CHANGE_REQUESTED", "CHANGE_APPROVED", "OVERRIDDEN", "CONFIRMED");
        JsonNode override = logs.get(actions.lastIndexOf("OVERRIDDEN"));
        assertThat(override.get("reason").asText()).contains("复检报告");
        assertThat(override.get("detail").asText()).contains("54.00 → 63.00");
        assertThat(override.get("detail").asText()).endsWith("本方视为已确认");
        assertThat(override.get("operator").asText()).contains("plant1");
        call(get(base + "/logs"), supplier, null, 404);

        // 操作记录在数据库层也不能改、不能删
        assertThatThrownBy(() -> jdbc.update("UPDATE settlement_log SET reason = 'x'"))
                .hasMessageContaining("不能修改或删除");
        assertThatThrownBy(() -> jdbc.update("DELETE FROM settlement_log"))
                .hasMessageContaining("不能修改或删除");
    }

    @Test
    @Order(16)
    void 企业内按分配看数据_负责人全看_主管操作员只看分配的合同() throws Exception {
        // 操作员还没被分配任何合同：合同、磅单、结算、统计都看不到，单条访问按不存在处理
        assertThat(ok(get("/api/contracts"), operator, null).get("total").asInt()).isZero();
        call(get("/api/contracts/" + supplyContract), operator, null, 404);
        assertThat(ok(get("/api/tickets"), operator, null).get("total").asInt()).isZero();
        assertThat(ok(get("/api/settlements"), operator, null).get("total").asInt()).isZero();
        call(get("/api/settlements/" + supplySettlement), operator, null, 404);
        assertThat(ok(get("/api/stats/overview").param("from", "2026-12-01").param("to", "2026-12-31"), operator, null)
                .get("ticketCount").asLong()).isZero();
        // 负责人照常全看
        assertThat(ok(get("/api/contracts"), chain, null).get("total").asInt()).isGreaterThanOrEqualTo(2);

        // 只有负责人能分配；只能分配本企业的主管、操作员
        call(get("/api/contracts/" + supplyContract + "/members"), operator, null, 403);
        JsonNode members = ok(get("/api/contracts/" + supplyContract + "/members"), chain, null);
        long opId = -1;
        for (JsonNode m : members) {
            if (m.get("username").asText().equals("chain_op")) {
                opId = m.get("userId").asLong();
                assertThat(m.get("assigned").asBoolean()).isFalse();
            }
        }
        assertThat(opId).isPositive();
        long plantOwner = ok(get("/api/auth/me"), plant, null).get("userId").asLong();
        call(put("/api/contracts/" + supplyContract + "/members"), chain, Map.of("userIds", List.of(plantOwner)), 400);
        ok(put("/api/contracts/" + supplyContract + "/members"), chain, Map.of("userIds", List.of(opId)));

        // 分配后：只看到这份供货合同及其下数据，收购合同仍看不到
        JsonNode cs = ok(get("/api/contracts"), operator, null);
        assertThat(cs.get("total").asInt()).isEqualTo(1);
        assertThat(cs.at("/items/0/id").asLong()).isEqualTo(supplyContract);
        assertThat(ok(get("/api/contracts/" + supplyContract), operator, null).get("assignees").toString())
                .contains("调度员");
        call(get("/api/contracts/" + purchaseContract), operator, null, 404);
        assertThat(ok(get("/api/tickets").param("contractId", "" + supplyContract), operator, null)
                .get("total").asInt()).isPositive();
        ok(get("/api/settlements/" + supplySettlement), operator, null);
        assertThat(ok(get("/api/stats/overview").param("from", "2026-12-01").param("to", "2026-12-31"), operator, null)
                .get("ticketCount").asLong()).isPositive();

        // 主管签的合同自动分配给自己
        ok(post("/api/users"), chain, Map.of("username", "chain_sup", "password", "password123",
                "displayName", "业务主管", "role", "SUPERVISOR"));
        String sup = ok(post("/api/auth/login"), null, Map.of("username", "chain_sup", "password", "password123"))
                .get("token").asText();
        assertThat(ok(get("/api/contracts"), sup, null).get("total").asInt()).isZero();
        long mine = ok(post("/api/contracts"), sup, Map.of("counterpartyTenantId", supplierId, "name", "主管签的收购合同",
                "wasteType", "造纸污泥", "qualifiedPrice", 15, "startDate", "2026-12-01", "endDate", "2027-12-31")).get("id").asLong();
        JsonNode supList = ok(get("/api/contracts"), sup, null);
        assertThat(supList.get("total").asInt()).isEqualTo(1);
        assertThat(supList.at("/items/0/id").asLong()).isEqualTo(mine);

        // 取消分配后立即看不到
        ok(put("/api/contracts/" + supplyContract + "/members"), chain, Map.of("userIds", List.of()));
        call(get("/api/contracts/" + supplyContract), operator, null, 404);
    }

    @Test
    @Order(17)
    void 对账单_生成后对方在线确认锁定_异议撤回_导出PDF() throws Exception {
        Map<String, Object> req = Map.of("contractId", supplyContract, "periodStart", "2026-12-01",
                "periodEnd", "2026-12-31", "remark", "12 月对账");
        // 操作员不能生成；非合同方看不到合同
        call(post("/api/statements"), operator, req, 403);
        call(post("/api/statements"), supplier, req, 404);
        call(post("/api/statements"), chain, Map.of("contractId", supplyContract, "periodStart", "2026-12-31",
                "periodEnd", "2026-12-01"), 400);
        call(post("/api/statements"), chain, Map.of("contractId", supplyContract, "periodStart", "2026-01-01",
                "periodEnd", "2026-01-31"), 400);

        // 第一次：供应链企业生成，焚烧厂提出异议
        JsonNode st = ok(post("/api/statements"), chain, req);
        long first = st.get("id").asLong();
        assertThat(st.get("status").asText()).isEqualTo("PENDING");
        assertThat(st.get("createdByMe").asBoolean()).isTrue();
        assertThat(st.get("sellerConfirmedAt").isNull()).isFalse();
        // 期间重叠的对账单不能再生成
        call(post("/api/statements"), plant, req, 409);
        call(post("/api/statements/" + first + "/confirm"), chain, null, 400);
        call(post("/api/statements/" + first + "/dispute"), plant, Map.of("reason", " "), 400);
        st = ok(post("/api/statements/" + first + "/dispute"), plant, Map.of("reason", "BD-103 报告未确认，下月再对"));
        assertThat(st.get("status").asText()).isEqualTo("DISPUTED");
        call(post("/api/statements/" + first + "/confirm"), plant, null, 400);

        // 第二次：重新生成后生成方可撤回
        long second = ok(post("/api/statements"), chain, req).get("id").asLong();
        call(post("/api/statements/" + second + "/cancel"), plant, null, 400);
        assertThat(ok(post("/api/statements/" + second + "/cancel"), chain, null).get("status").asText())
                .isEqualTo("CANCELLED");

        // 第三次：焚烧厂生成，供应链企业确认，锁定
        st = ok(post("/api/statements"), plant, req);
        long id = st.get("id").asLong();
        assertThat(st.get("buyerConfirmedAt").isNull()).isFalse();
        assertThat(st.get("sellerConfirmedAt").isNull()).isTrue();
        assertThat(ok(get("/api/statements/" + id), chain, null).get("awaitingMyConfirmation").asBoolean()).isTrue();
        // 金额与已确认结算单一致；报告待确认的 BD-103 列为未结算
        java.math.BigDecimal expected = jdbc.queryForObject("""
                SELECT COALESCE(SUM(si.amount), 0) FROM settlement_item si JOIN settlement s ON s.id = si.settlement_id
                WHERE si.contract_id = ? AND si.active AND s.status = 'CONFIRMED'""", java.math.BigDecimal.class,
                supplyContract);
        assertThat(st.get("settledAmount").decimalValue()).isEqualByComparingTo(expected);
        assertThat(st.get("settledAmount").decimalValue()).isPositive();
        assertThat(st.get("ticketCount").asInt()).isEqualTo(st.get("settledCount").asInt() + st.get("unsettledCount").asInt());
        boolean bd103Unsettled = false;
        for (JsonNode l : st.get("lines")) {
            if (l.get("ticketNo").asText().equals("BD-103")) {
                bd103Unsettled = !l.get("settled").asBoolean() && l.get("amount").isNull();
            }
        }
        assertThat(bd103Unsettled).isTrue();

        st = ok(post("/api/statements/" + id + "/confirm"), chain, null);
        assertThat(st.get("status").asText()).isEqualTo("CONFIRMED");
        assertThat(st.get("sellerConfirmedAt").isNull()).isFalse();
        call(post("/api/statements/" + id + "/cancel"), plant, null, 400);
        call(post("/api/statements/" + id + "/dispute"), chain, Map.of("reason", "x"), 400);

        // 列表、操作记录；无关企业和未分配合同的操作员看不到
        assertThat(ok(get("/api/statements").param("contractId", "" + supplyContract), plant, null)
                .get("total").asInt()).isEqualTo(3);
        call(get("/api/statements/" + id), supplier, null, 404);
        call(get("/api/statements/" + id), operator, null, 404);
        assertThat(ok(get("/api/statements"), operator, null).get("total").asInt()).isZero();
        JsonNode logs = ok(get("/api/statements/" + id + "/logs"), chain, null);
        assertThat(logs).hasSize(2);
        assertThat(logs.at("/0/action").asText()).isEqualTo("GENERATED");
        assertThat(logs.at("/1/action").asText()).isEqualTo("CONFIRMED");
        assertThat(ok(get("/api/statements/" + first + "/logs"), chain, null).at("/1/reason").asText())
                .contains("BD-103");

        // 导出 PDF
        var pdf = mvc.perform(get("/api/statements/" + id + "/pdf").header("Authorization", "Bearer " + plant))
                .andReturn().getResponse();
        assertThat(pdf.getStatus()).isEqualTo(200);
        assertThat(pdf.getContentType()).startsWith("application/pdf");
        assertThat(new String(pdf.getContentAsByteArray(), 0, 5, StandardCharsets.US_ASCII)).isEqualTo("%PDF-");
        assertThat(pdf.getHeader("Content-Disposition")).contains("filename*=UTF-8''");
        assertThat(mvc.perform(get("/api/statements/" + id + "/pdf").header("Authorization", "Bearer " + supplier))
                .andReturn().getResponse().getStatus()).isEqualTo(404);

        // 已确认的对账单和明细在数据库层也不能改、不能删
        assertThatThrownBy(() -> jdbc.update("UPDATE statement SET remark = 'x' WHERE id = ?", id))
                .hasMessageContaining("已锁定");
        assertThatThrownBy(() -> jdbc.update("DELETE FROM statement_line WHERE statement_id = ?", id))
                .hasMessageContaining("不能修改或删除");
        assertThatThrownBy(() -> jdbc.update("UPDATE statement_log SET reason = 'x'"))
                .hasMessageContaining("不能修改或删除");
    }

    // ---------- 代码审查问题的回归 ----------

    String tokenOf(String username, String password) throws Exception {
        return ok(post("/api/auth/login"), null, Map.of("username", username, "password", password))
                .get("token").asText();
    }

    /** 供应链企业与对方新签一份 2026 全年起的合同（用独立合同，不影响前面的数据） */
    long newContract(long counterparty) throws Exception {
        return ok(post("/api/contracts"), chain, Map.of("counterpartyTenantId", counterparty, "name", "回归合同",
                "wasteType", "造纸污泥", "qualifiedPrice", 40, "startDate", "2026-01-01", "endDate", "2027-12-31"))
                .get("id").asLong();
    }

    long newTicket(long contractId, String no, String day) throws Exception {
        return ok(post("/api/tickets"), plant, Map.of("ticketNo", no, "contractId", contractId, "plateNo", "浙A00001",
                "grossWeight", 30, "tareWeight", 10, "weighedAt", day + "T08:00:00")).get("id").asLong();
    }

    /** 两个请求同时发出，返回各自的 HTTP 状态 */
    List<Integer> race(java.util.function.Supplier<MockHttpServletRequestBuilder> a, String tokenA, Object bodyA,
                       java.util.function.Supplier<MockHttpServletRequestBuilder> b, String tokenB, Object bodyB)
            throws Exception {
        var barrier = new java.util.concurrent.CyclicBarrier(2);
        java.util.function.BiFunction<MockHttpServletRequestBuilder, Map.Entry<String, Object>,
                java.util.concurrent.Callable<Integer>> run = (req, x) -> () -> {
            req.header("Authorization", "Bearer " + x.getKey());
            if (x.getValue() != null) {
                req.contentType(MediaType.APPLICATION_JSON).content(om.writeValueAsString(x.getValue()));
            }
            barrier.await(10, java.util.concurrent.TimeUnit.SECONDS);
            return mvc.perform(req).andReturn().getResponse().getStatus();
        };
        try (var pool = java.util.concurrent.Executors.newFixedThreadPool(2)) {
            var first = pool.submit(run.apply(a.get(), new java.util.AbstractMap.SimpleEntry<>(tokenA, bodyA)));
            var second = pool.submit(run.apply(b.get(), new java.util.AbstractMap.SimpleEntry<>(tokenB, bodyB)));
            return List.of(first.get(), second.get());
        }
    }

    @Test
    @Order(18)
    void 改角色_改密码_重置密码后旧登录失效() throws Exception {
        long id = ok(post("/api/users"), chain, Map.of("username", "owner2", "password", "password123",
                "displayName", "第二负责人", "role", "OWNER")).get("id").asLong();
        String old = tokenOf("owner2", "password123");

        // 只改姓名不影响登录
        ok(put("/api/users/" + id), chain, Map.of("displayName", "改名", "role", "OWNER", "enabled", true));
        ok(get("/api/auth/me"), old, null);

        // 降为操作员：旧令牌立即作废，不能再以负责人身份建账号
        ok(put("/api/users/" + id), chain, Map.of("displayName", "改名", "role", "OPERATOR", "enabled", true));
        call(post("/api/users"), old, Map.of("username", "backdoor", "password", "password123",
                "displayName", "x", "role", "OWNER"), 401);
        String asOperator = tokenOf("owner2", "password123");
        call(post("/api/users"), asOperator, Map.of("username", "backdoor", "password", "password123",
                "displayName", "x", "role", "OWNER"), 403);

        // 本人改密码：当前设备换发新令牌，其他登录失效
        String other = tokenOf("owner2", "password123");
        String fresh = ok(post("/api/auth/password"), asOperator,
                Map.of("oldPassword", "password123", "newPassword", "password456")).get("token").asText();
        ok(get("/api/auth/me"), fresh, null);
        call(get("/api/auth/me"), asOperator, null, 401);
        call(get("/api/auth/me"), other, null, 401);

        // 负责人重置密码：旧令牌失效
        ok(post("/api/users/" + id + "/reset-password"), chain, Map.of("password", "password789"));
        call(get("/api/auth/me"), fresh, null, 401);
        ok(get("/api/auth/me"), tokenOf("owner2", "password789"), null);
        // 其他人的登录不受影响
        ok(get("/api/auth/me"), chain, null);
    }

    @Test
    @Order(19)
    void 焚烧厂确认过的检测报告不能被对方替换() throws Exception {
        long sc = newContract(plantId);
        ok(confirmContract(sc), plant, null);
        long pc = newContract(supplierId);
        ok(confirmContract(pc), supplier, null);
        long ticket = newTicket(sc, "RF-1", "2026-05-01");

        ok(multipart("/api/quality-reports").file(reportData(Map.of("reportNo", "RF-ORIG", "contractId", sc,
                "labName", "检测中心", "reportedOn", "2026-05-02", "calorificValue", 2000, "moisture", 30,
                "ticketIds", new long[]{ticket}))), plant, null);
        JsonNode denied = call(multipart("/api/quality-reports").file(reportData(Map.of("reportNo", "RF-SELLER",
                "contractId", sc, "labName", "检测中心", "reportedOn", "2026-05-02", "calorificValue", 3500,
                "moisture", 30, "ticketIds", new long[]{ticket}))), chain, null, 400);
        assertThat(denied.get("message").asText()).contains("不能替换").contains("RF-ORIG");

        // 经收购合同能看到报告的供应端：只能看，不能给供货合同的磅单挂报告
        ok(put("/api/tickets/" + ticket + "/source-contract"), chain, Map.of("sourceContractId", pc));
        long orig = jdbc.queryForObject("SELECT id FROM quality_report WHERE report_no = 'RF-ORIG'", Long.class);
        long another = newTicket(sc, "RF-2", "2026-05-01");
        ok(get("/api/quality-reports/" + orig), supplier, null);
        call(post("/api/quality-reports/" + orig + "/tickets"), supplier, Map.of("ticketIds", new long[]{another}), 403);

        // 焚烧厂自己发现报告有误，上传正确的可以替换
        ok(multipart("/api/quality-reports").file(reportData(Map.of("reportNo", "RF-FIX", "contractId", sc,
                "labName", "检测中心", "reportedOn", "2026-05-03", "calorificValue", 2600, "moisture", 30,
                "ticketIds", new long[]{ticket}))), plant, null);
        assertThat(jdbc.queryForObject("""
                SELECT r.report_no FROM weighbridge_ticket t JOIN quality_report r ON r.id = t.quality_report_id
                WHERE t.id = ?""", String.class, ticket)).isEqualTo("RF-FIX");
    }

    @Test
    @Order(20)
    void 合同确认须核对版本_并发修改确认与并发对账不出错() throws Exception {
        long id = newContract(plantId);
        Map<String, Object> change = updateBody(id, 55);
        ok(put("/api/contracts/" + id), chain, change);
        // 对方页面停在旧版本上点确认：拒绝
        call(post("/api/contracts/" + id + "/confirm").param("termsVersion", "0"), plant, null, 409);
        call(post("/api/contracts/" + id + "/confirm"), plant, null, 409);
        assertThat(ok(confirmContract(id), plant, null).get("status").asText()).isEqualTo("ACTIVE");

        // 修改与确认同时提交：只能有一个成功，结果与成功的那个一致
        for (int i = 0; i < 8; i++) {
            long c = newContract(plantId);
            Map<String, Object> body = updateBody(c, 99);
            List<Integer> r = race(() -> put("/api/contracts/" + c), chain, body,
                    () -> post("/api/contracts/" + c + "/confirm").param("termsVersion", "0"), plant, null);
            JsonNode now = ok(get("/api/contracts/" + c), chain, null);
            if (now.get("status").asText().equals("ACTIVE")) {
                assertThat(r).containsExactly(400, 200);
                assertThat(now.get("qualifiedPrice").decimalValue()).isEqualByComparingTo("40");
            } else {
                assertThat(r).containsExactly(200, 409);
                assertThat(now.get("qualifiedPrice").decimalValue()).isEqualByComparingTo("99");
                assertThat(now.at("/buyer/confirmed").asBoolean()).isFalse();
            }
        }

        // 双方同时生成同一期间的对账单：只能成一张
        for (int i = 1; i <= 5; i++) {
            String day = "2026-06-0" + i;
            newTicket(id, "DZ-RACE-" + i, day);
            Map<String, Object> req = Map.of("contractId", id, "periodStart", day, "periodEnd", day);
            assertThat(race(() -> post("/api/statements"), chain, req, () -> post("/api/statements"), plant, req))
                    .containsExactlyInAnyOrder(200, 409);
        }
    }

    Map<String, Object> updateBody(long contractId, int qualifiedPrice) throws Exception {
        JsonNode c = ok(get("/api/contracts/" + contractId), chain, null);
        return Map.of("name", c.get("name").asText(), "wasteType", "造纸污泥", "startDate", "2026-01-01",
                "endDate", "2027-12-31", "qualifiedPrice", qualifiedPrice, "rules", Map.of(
                        "tiers", c.get("tiers"), "moistureThreshold", c.get("moistureThreshold"),
                        "moistureDeductionRate", c.get("moistureDeductionRate"),
                        "moistureRejectThreshold", c.get("moistureRejectThreshold")));
    }

    @Test
    @Order(21)
    void 供应链企业概览同一张磅单只算一次() throws Exception {
        long sc = newContract(plantId);
        ok(confirmContract(sc), plant, null);
        long pc = newContract(supplierId);
        ok(confirmContract(pc), supplier, null);
        long ticket = newTicket(sc, "OV-1", "2026-04-10");
        ok(put("/api/tickets/" + ticket + "/source-contract"), chain, Map.of("sourceContractId", pc));
        for (String token : List.of(chain, plant, supplier)) {
            JsonNode o = ok(get("/api/stats/overview?from=2026-04-10&to=2026-04-10"), token, null);
            assertThat(o.get("ticketCount").asInt()).isEqualTo(1);
            assertThat(o.get("netWeight").decimalValue()).isEqualByComparingTo("20");
            assertThat(o.get("unsettledTicketCount").asInt()).isEqualTo(1);
        }
    }

    @Test
    @Order(22)
    void 已确认报告只能由焚烧厂加车次_确认须核对版本() throws Exception {
        long sc = newContract(plantId);
        ok(confirmContract(sc), plant, null);
        long a = newTicket(sc, "RV-A", "2026-07-01");
        long b = newTicket(sc, "RV-B", "2026-07-01");

        // 卖方上传、挂 A 车；焚烧厂打开页面（版本记为 seen）后，卖方又把 B 车挂上去
        JsonNode r = ok(multipart("/api/quality-reports").file(reportData(Map.of("reportNo", "RV-1", "contractId", sc,
                "labName", "检测中心", "reportedOn", "2026-07-02", "calorificValue", 4500, "moisture", 30,
                "ticketIds", new long[]{a}))), chain, null);
        long id = r.get("id").asLong();
        int seen = r.get("revision").asInt();
        ok(post("/api/quality-reports/" + id + "/tickets"), chain, Map.of("ticketIds", new long[]{b}));
        call(post("/api/quality-reports/" + id + "/review"), plant, Map.of("approve", true, "revision", seen), 409);
        call(post("/api/quality-reports/" + id + "/review"), plant, Map.of("approve", true), 409);
        ok(post("/api/quality-reports/" + id + "/review"), plant, approval(id));

        // 确认后卖方不能再往上挂车次，焚烧厂可以
        long c = newTicket(sc, "RV-C", "2026-07-01");
        JsonNode denied = call(post("/api/quality-reports/" + id + "/tickets"), chain,
                Map.of("ticketIds", new long[]{c}), 400);
        assertThat(denied.get("message").asText()).contains("只能由焚烧厂的主管或负责人关联");
        ok(post("/api/quality-reports/" + id + "/tickets"), plant, Map.of("ticketIds", new long[]{c}));

        // 结算单：焚烧厂页面停在旧金额时点确认，卖方已改价 → 拒绝
        JsonNode s = ok(post("/api/settlements"), chain, Map.of("contractId", sc,
                "periodStart", "2026-07-01", "periodEnd", "2026-07-01"));
        long sid = s.get("id").asLong();
        int old = s.get("revision").asInt();
        long item = s.at("/items/0/id").asLong();
        ok(put("/api/settlements/" + sid + "/items/" + item + "/price"), chain,
                Map.of("basePrice", 150, "reason", "协商调整"));
        call(post("/api/settlements/" + sid + "/confirm").param("revision", "" + old), plant, null, 409);
        call(post("/api/settlements/" + sid + "/confirm"), plant, null, 409);
        assertThat(ok(get("/api/settlements/" + sid), plant, null).get("status").asText()).isEqualTo("PENDING");
        assertThat(ok(confirmSettlement(sid), plant, null).get("status").asText()).isEqualTo("CONFIRMED");
    }

    @Test
    @Order(23)
    void CSV引号字段与超限数值按行报错() throws Exception {
        long sc = newContract(plantId);
        ok(confirmContract(sc), plant, null);
        String head = "磅单号,车牌号,司机,毛重,皮重,过磅时间,备注\n";
        String bad = head + "CQ-1,浙A00001,张师傅,30,10,2026-03-01 08:00,\n"
                + "CQ-2," + "浙".repeat(21) + ",张师傅,30,10,2026-03-01 08:00,\n"
                + "CQ-3,浙A00001,张师傅,30,-1,2026-03-01 08:00,\n"
                + "CQ-4,浙A00001,张师傅,9999999,10,2026-03-01 08:00,\n";
        JsonNode r = ok(multipart("/api/tickets/import").file(csv(bad)).param("contractId", "" + sc), plant, null);
        assertThat(r.get("imported").asInt()).isZero();
        assertThat(r.get("errors")).extracting(e -> e.get("line").asInt() + " " + e.get("message").asText())
                .containsExactly("3 车牌号最多 20 个字", "4 皮重不能为负", "5 毛重数值过大");

        String good = head + "CQ-1,浙A00001,张师傅,30,10,2026-03-01 08:00,\"夜班,含\"\"杂物\"\"\"\n,,,,,,\n";
        r = ok(multipart("/api/tickets/import").file(csv(good)).param("contractId", "" + sc), plant, null);
        assertThat(r.get("imported").asInt()).isEqualTo(1);
        assertThat(ok(get("/api/tickets").param("contractId", "" + sc), plant, null).at("/items/0/remark").asText())
                .isEqualTo("夜班,含\"杂物\"");
    }

    @Test
    @Order(24)
    void 收购合同有效期之外的磅单不能关联_合计按全部结果算() throws Exception {
        long sc = newContract(plantId);
        ok(confirmContract(sc), plant, null);
        long pc = ok(post("/api/contracts"), chain, Map.of("counterpartyTenantId", supplierId, "name", "短期收购",
                "wasteType", "造纸污泥", "qualifiedPrice", 20, "startDate", "2026-03-01", "endDate", "2026-03-31"))
                .get("id").asLong();
        ok(confirmContract(pc), supplier, null);
        long in = newTicket(sc, "VP-1", "2026-03-10");
        long out = newTicket(sc, "VP-2", "2026-04-10");

        JsonNode denied = call(put("/api/tickets/" + out + "/source-contract"), chain,
                Map.of("sourceContractId", pc), 400);
        assertThat(denied.get("message").asText()).contains("不在该收购合同有效期");
        ok(put("/api/tickets/" + in + "/source-contract"), chain, Map.of("sourceContractId", pc));
        // 焚烧厂把过磅日期改到收购合同期外，关联随之解除
        JsonNode moved = ok(put("/api/tickets/" + in), plant, Map.of("ticketNo", "VP-1", "contractId", sc,
                "plateNo", "浙A00001", "grossWeight", 30, "tareWeight", 10, "weighedAt", "2026-04-11T08:00:00"));
        assertThat(moved.get("sourceContractId").isNull()).isTrue();
        assertThat(ticketSeenBy(chain, in).get("sourceContractId").isNull()).isTrue();

        JsonNode page = ok(get("/api/tickets").param("contractId", "" + sc).param("size", "1"), plant, null);
        assertThat(page.get("items").size()).isEqualTo(1);
        assertThat(page.get("total").asInt()).isEqualTo(2);
        assertThat(page.get("netWeight").decimalValue()).isEqualByComparingTo("40");
        JsonNode none = ok(get("/api/tickets").param("contractId", "" + sc).param("plateNo", "没有这个车"), plant, null);
        assertThat(none.get("netWeight").decimalValue()).isEqualByComparingTo("0");
    }

    @Test
    @Order(25)
    void 密码连续输错后锁定_负责人重置密码后解除() throws Exception {
        long id = ok(post("/api/users"), chain, Map.of("username", "locked1", "password", "password123",
                "displayName", "x", "role", "OPERATOR")).get("id").asLong();
        Map<String, String> wrong = Map.of("username", "locked1", "password", "wrong-pass");
        for (int i = 0; i < 5; i++) {
            call(post("/api/auth/login"), null, wrong, 401);
        }
        // 锁定后即使密码正确也要等；小程序绑定用同一套计数
        JsonNode blocked = call(post("/api/auth/login"), null,
                Map.of("username", "locked1", "password", "password123"), 429);
        assertThat(blocked.get("message").asText()).contains("分钟后再试");
        call(post("/api/auth/wx-bind"), null, Map.of("bindTicket", bindTicketFor("locked-phone"),
                "username", "locked1", "password", "password123"), 429);
        // 别人不受影响
        tokenOf("chain1", "password123");

        ok(post("/api/users/" + id + "/reset-password"), chain, Map.of("password", "password456"));
        tokenOf("locked1", "password456");
    }

    @Test
    @Order(26)
    void 已按未抽检结算的车次_补挂报告允许但有提示_只提示结算单的双方() throws Exception {
        long sc = newContract(plantId);
        ok(confirmContract(sc), plant, null);
        long pc = newContract(supplierId);
        ok(confirmContract(pc), supplier, null);
        long ticket = newTicket(sc, "US-1", "2026-08-01");
        ok(put("/api/tickets/" + ticket + "/source-contract"), chain, Map.of("sourceContractId", pc));
        Map<String, Object> period = Map.of("periodStart", "2026-08-01", "periodEnd", "2026-08-01");
        JsonNode sale = ok(post("/api/settlements"), chain, Map.of("contractId", sc,
                "periodStart", period.get("periodStart"), "periodEnd", period.get("periodEnd")));
        JsonNode buy = ok(post("/api/settlements"), chain, Map.of("contractId", pc,
                "periodStart", period.get("periodStart"), "periodEnd", period.get("periodEnd")));
        String saleNo = sale.get("settlementNo").asText(), buyNo = buy.get("settlementNo").asText();

        // 焚烧厂只看到自己参与的供货结算单，看不到收购结算单
        assertThat(unsampledNos(sc, plant)).containsExactly(saleNo);
        assertThat(unsampledNos(sc, chain)).containsExactlyInAnyOrder(saleNo, buyNo);

        JsonNode r = ok(multipart("/api/quality-reports").file(reportData(Map.of("reportNo", "US-R", "contractId", sc,
                "labName", "检测中心", "reportedOn", "2026-08-02", "calorificValue", 4500, "moisture", 30,
                "ticketIds", new long[]{ticket}))), plant, null);
        assertThat(r.get("settledUnsampled")).extracting(x -> x.get("settlementNo").asText()).containsExactly(saleNo);
        JsonNode seenByChain = ok(get("/api/quality-reports/" + r.get("id").asLong()), chain, null);
        assertThat(seenByChain.get("settledUnsampled")).hasSize(2);
        // 金额不变
        assertThat(ok(get("/api/settlements/" + sale.get("id").asLong()), plant, null).get("totalAmount").decimalValue())
                .isEqualByComparingTo(sale.get("totalAmount").decimalValue());

        // 作废后不再提示
        ok(post("/api/settlements/" + sale.get("id").asLong() + "/cancel"), chain, null);
        assertThat(unsampledNos(sc, plant)).isEmpty();
    }

    List<String> unsampledNos(long contractId, String token) throws Exception {
        List<String> nos = new java.util.ArrayList<>();
        ok(get("/api/tickets").param("contractId", "" + contractId), token, null)
                .at("/items/0/unsampledSettlementNos").forEach(n -> nos.add(n.asText()));
        return nos;
    }

    @Test
    @Order(27)
    void 检测报告只有焚烧厂主管和负责人能确认_操作员上传也要确认() throws Exception {
        long sc = newContract(plantId);
        ok(confirmContract(sc), plant, null);
        long opId = ok(post("/api/users"), plant, Map.of("username", "plant_op27", "password", "password123",
                "displayName", "过磅员", "role", "OPERATOR")).get("id").asLong();
        long supId = ok(post("/api/users"), plant, Map.of("username", "plant_sup27", "password", "password123",
                "displayName", "主管", "role", "SUPERVISOR")).get("id").asLong();
        String op = tokenOf("plant_op27", "password123"), sup = tokenOf("plant_sup27", "password123");
        long a = newTicket(sc, "RP-A", "2026-09-01");
        long b = newTicket(sc, "RP-B", "2026-09-01");
        Map<String, Object> data = new java.util.HashMap<>(Map.of("reportNo", "RP-1", "contractId", sc,
                "labName", "检测中心", "reportedOn", "2026-09-02", "calorificValue", 4500, "moisture", 30,
                "ticketIds", new long[]{a}));

        // 没分配到这份合同的主管看不到
        ok(put("/api/contracts/" + sc + "/members"), plant, Map.of("userIds", List.of(opId)));
        JsonNode r = ok(multipart("/api/quality-reports").file(reportData(data)), op, null);
        long id = r.get("id").asLong();
        assertThat(r.get("status").asText()).isEqualTo("PENDING");
        call(post("/api/quality-reports/" + id + "/review"), sup, approval(id), 404);

        JsonNode denied = call(post("/api/quality-reports/" + id + "/review"), op, approval(id), 403);
        assertThat(denied.get("message").asText()).contains("主管或负责人");
        call(post("/api/quality-reports/" + id + "/review"), op, Map.of("approve", false), 403);

        ok(put("/api/contracts/" + sc + "/members"), plant, Map.of("userIds", List.of(opId, supId)));
        assertThat(ok(post("/api/quality-reports/" + id + "/review"), sup, approval(id)).get("status").asText())
                .isEqualTo("CONFIRMED");
        // 往已确认的报告上加车次等于再确认一次
        call(post("/api/quality-reports/" + id + "/tickets"), op, Map.of("ticketIds", new long[]{b}), 400);
        ok(post("/api/quality-reports/" + id + "/tickets"), sup, Map.of("ticketIds", new long[]{b}));

        data.put("reportNo", "RP-2");
        data.remove("ticketIds");
        assertThat(ok(multipart("/api/quality-reports").file(reportData(data)), sup, null).get("status").asText())
                .isEqualTo("CONFIRMED");
    }

    @Test
    @Order(28)
    void 待确认检测报告只出现在能确认的账号首页() throws Exception {
        long sc = newContract(plantId);
        ok(confirmContract(sc), plant, null);
        long ticket = newTicket(sc, "PD-1", "2026-10-01");
        long id = ok(multipart("/api/quality-reports").file(reportData(Map.of("reportNo", "PD-R", "contractId", sc,
                "labName", "检测中心", "reportedOn", "2026-10-02", "calorificValue", 4500, "moisture", 30,
                "ticketIds", new long[]{ticket}))), chain, null).get("id").asLong();

        JsonNode mine = pendingReport(plant, id);
        assertThat(mine.get("contractId").asLong()).isEqualTo(sc);
        assertThat(mine.get("ticketCount").asInt()).isEqualTo(1);
        // 操作员、没分配到合同的主管、上传方都没有这条待办
        String op = tokenOf("plant_op27", "password123"), sup = tokenOf("plant_sup27", "password123");
        assertThat(pendingReport(op, id)).isNull();
        assertThat(pendingReport(sup, id)).isNull();
        assertThat(ok(get("/api/quality-reports/pending"), chain, null)).isEmpty();
        long supId = ok(get("/api/auth/me"), sup, null).get("userId").asLong();
        ok(put("/api/contracts/" + sc + "/members"), plant, Map.of("userIds", List.of(supId)));
        assertThat(pendingReport(sup, id)).isNotNull();

        ok(post("/api/quality-reports/" + id + "/review"), plant, approval(id));
        assertThat(pendingReport(plant, id)).isNull();
    }

    JsonNode pendingReport(String token, long reportId) throws Exception {
        for (JsonNode n : ok(get("/api/quality-reports/pending"), token, null)) {
            if (n.get("id").asLong() == reportId) {
                return n;
            }
        }
        return null;
    }

    // ---------- 多级供应链：供应端 Y → C → B → A（chain）→ 焚烧厂 P ----------

    String scmB, scmC;
    long scmBId, scmCId;

    @Test
    @Order(29)
    void 三家供应链企业嵌套_逐层关联结算_各看各的合同() throws Exception {
        JsonNode b = registerApproved("scmb", "供应链B", "SUPPLY_CHAIN", "91330000000000029B");
        JsonNode c = registerApproved("scmc", "供应链C", "SUPPLY_CHAIN", "91330000000000029C");
        scmB = b.get("token").asText();
        scmC = c.get("token").asText();
        scmBId = ok(get("/api/tenants/me"), scmB, null).get("id").asLong();
        scmCId = ok(get("/api/tenants/me"), scmC, null).get("id").asLong();

        // 两家都是供应链企业，必须说明谁卖谁买；不能和自己签
        Map<String, Object> body = new java.util.HashMap<>(contractBody(scmBId, 58, "2026-01-01", "2027-12-31"));
        assertThat(call(post("/api/contracts"), chain, body, 400).get("message").asText()).contains("买料还是卖料");
        body.put("counterpartyTenantId", chainId);
        call(post("/api/contracts"), chain, body, 400);

        long ap = signed(chain, plant, contractBody(plantId, 60, "2026-01-01", "2027-12-31"), null);
        long ba = signed(chain, scmB, contractBody(scmBId, 58, "2026-01-01", "2027-12-31"), "BUYER");
        long cb = signed(scmC, scmB, contractBody(scmBId, 55, "2026-01-01", "2027-12-31"), "SELLER");
        long yc = signed(scmC, supplier, contractBody(supplierId, 52, "2026-01-01", "2027-12-31"), null);
        JsonNode v = ok(get("/api/contracts/" + ba), scmB, null);
        assertThat(v.get("mySide").asText()).isEqualTo("SELLER");
        assertThat(v.get("type").asText()).isEqualTo("PURCHASE");

        long t = truck(ap, "CH-1", "2026-11-02");
        // 还没轮到 B：链还没挂到它这层，看不到也不能关联
        call(put("/api/tickets/" + t + "/source-contract"), scmB, Map.of("sourceContractId", cb), 404);
        ok(put("/api/tickets/" + t + "/source-contract"), chain, Map.of("sourceContractId", ba));
        ok(put("/api/tickets/" + t + "/source-contract"), scmB, Map.of("sourceContractId", cb));
        // 不能成环：C 不能再向链上的 A 买
        long ac = signed(scmC, chain, contractBody(chainId, 50, "2026-01-01", "2027-12-31"), "BUYER");
        assertThat(call(put("/api/tickets/" + t + "/source-contract"), scmC, Map.of("sourceContractId", ac), 400)
                .get("message").asText()).contains("已经在这一车的买卖链里");
        ok(put("/api/tickets/" + t + "/source-contract"), scmC, Map.of("sourceContractId", yc));

        // 各家只看到自己这层的合同，合同筛选也不能拿别家的合同来试
        assertSees(plant, t, ap, null);
        assertSees(chain, t, ap, ba);
        assertSees(scmB, t, ba, cb);
        assertSees(scmC, t, cb, yc);
        assertSees(supplier, t, yc, null);
        for (long other : new long[]{ap, ba, cb}) {
            assertThat(ok(get("/api/tickets").param("contractId", "" + other), supplier, null).get("total").asInt()).isZero();
            call(get("/api/contracts/" + other), supplier, null, 404);
        }
        call(get("/api/contracts/" + ap), scmB, null, 404);

        // 每层按自己的单价结算，重量都是焚烧厂过磅净重 30 吨
        assertThat(settle(yc, supplier)).isEqualByComparingTo("1560");
        assertThat(settle(cb, scmC)).isEqualByComparingTo("1650");
        assertThat(settle(ba, scmB)).isEqualByComparingTo("1740");
        assertThat(settle(ap, chain)).isEqualByComparingTo("1800");
        for (String token : List.of(plant, chain, scmB, scmC, supplier)) {
            JsonNode o = ok(get("/api/stats/overview?from=2026-11-02&to=2026-11-02"), token, null);
            assertThat(o.get("ticketCount").asInt()).isEqualTo(1);
            assertThat(o.get("netWeight").decimalValue()).isEqualByComparingTo("30");
        }
        JsonNode mid = ok(get("/api/stats/overview?from=2026-11-01&to=2026-11-30"), scmB, null);
        assertThat(mid.get("receivable").decimalValue()).isEqualByComparingTo("1740");
        assertThat(mid.get("payable").decimalValue()).isEqualByComparingTo("1650");

        // 已结算的不能改
        assertThat(call(put("/api/tickets/" + t + "/source-contract"), scmC, java.util.Collections.singletonMap(
                "sourceContractId", null), 400).get("message").asText()).contains("已在收购合同下结算");
    }

    @Test
    @Order(30)
    void 多级供应链_检测报告按层计价_上游只看到自己的车次_先上游后下游取消() throws Exception {
        long ap = signed(chain, plant, contractBody(plantId, 60, "2026-01-01", "2027-12-31"), null);
        long ba = signed(chain, scmB, contractBody(scmBId, 58, "2026-01-01", "2027-12-31"), "BUYER");
        long cb = signed(scmC, scmB, contractBody(scmBId, 55, "2026-01-01", "2027-12-31"), "SELLER");
        long t = truck(ap, "CR-1", "2026-11-03"), other = truck(ap, "CR-2", "2026-11-03");
        ok(put("/api/tickets/" + t + "/source-contract"), chain, Map.of("sourceContractId", ba));
        ok(put("/api/tickets/" + t + "/source-contract"), scmB, Map.of("sourceContractId", cb));
        long rid = ok(multipart("/api/quality-reports").file(reportData(Map.of("reportNo", "CR-R", "contractId", ap,
                "labName", "检测中心", "reportedOn", "2026-11-04", "calorificValue", 2000, "moisture", 30,
                "ticketIds", new long[]{t, other}))), plant, null).get("id").asLong();

        for (String token : List.of(scmB, scmC)) {
            JsonNode r = ok(get("/api/quality-reports/" + rid), token, null);
            assertThat(r.get("ticketNos")).extracting(JsonNode::asText).containsExactly("CR-1");
            assertThat(r.get("contractId").isNull()).isTrue();
        }
        assertThat(ok(get("/api/quality-reports/" + rid), chain, null).get("ticketNos")).hasSize(2);
        call(get("/api/quality-reports/" + rid), supplier, null, 404);
        // 热值 2000 拒收：各层都不计价
        assertThat(settle(cb, scmC)).isEqualByComparingTo("0");

        // C 那层已结算，B 不能改；A 要改须 B 先取消
        assertThat(call(put("/api/tickets/" + t + "/source-contract"), chain, java.util.Collections.singletonMap(
                "sourceContractId", null), 400).get("message").asText()).contains("须由上游先取消");
        call(put("/api/tickets/" + t + "/source-contract"), scmB, java.util.Collections.singletonMap(
                "sourceContractId", null), 400);
    }

    @Test
    @Order(31)
    void 默认上游_新车次逐层自动关联_改日期改合同后重算() throws Exception {
        long ap = signed(chain, plant, contractBody(plantId, 60, "2026-01-01", "2027-12-31"), null);
        long ap2 = signed(chain, plant, contractBody(plantId, 61, "2026-01-01", "2027-12-31"), null);
        long ba = signed(chain, scmB, contractBody(scmBId, 58, "2026-01-01", "2026-11-30"), "BUYER");
        long cb = signed(scmC, scmB, contractBody(scmBId, 55, "2026-01-01", "2027-12-31"), "SELLER");
        long ab = signed(chain, scmB, contractBody(scmBId, 30, "2026-01-01", "2027-12-31"), "SELLER");

        // 只有卖方能设，只能选自己买料的合同；不能向买方买了又卖回去
        call(put("/api/contracts/" + ap + "/default-upstream"), plant, Map.of("contractId", ba), 403);
        call(put("/api/contracts/" + ba + "/default-upstream"), chain, Map.of("contractId", ba), 400);
        call(put("/api/contracts/" + ap + "/default-upstream"), chain, Map.of("contractId", cb), 404);
        call(put("/api/contracts/" + ab + "/default-upstream"), chain, Map.of("contractId", ba), 400);
        assertThat(ok(put("/api/contracts/" + ap + "/default-upstream"), chain, Map.of("contractId", ba))
                .at("/defaultUpstream/contractId").asLong()).isEqualTo(ba);
        ok(put("/api/contracts/" + ba + "/default-upstream"), scmB, Map.of("contractId", cb));
        // 买方看不到
        assertThat(ok(get("/api/contracts/" + ap), plant, null).get("defaultUpstream").isNull()).isTrue();
        assertThat(ok(get("/api/contracts/" + ba), chain, null).get("defaultUpstream").isNull()).isTrue();

        long t = truck(ap, "DU-1", "2026-11-05");
        assertSees(chain, t, ap, ba);
        assertSees(scmB, t, ba, cb);
        assertSees(scmC, t, cb, null);
        ok(multipart("/api/tickets/import").file(csv("磅单号,车牌号,司机,毛重,皮重,过磅时间,备注\n"
                + "DU-2,浙A00001,张师傅,30,10,2026-11-05 08:00,\nDU-3,浙A00001,张师傅,30,10,2026-12-05 08:00,\n"))
                .param("contractId", "" + ap), plant, null);
        long in = ticketId("DU-2"), out = ticketId("DU-3");
        assertSees(scmC, in, cb, null);
        assertSees(chain, out, ap, null);   // 过了 A-B 合同有效期，不自动关联
        assertThat(ticketSeenBy(scmB, out)).isNull();

        // 日期改到 A-B 合同期外：这一层断开，更上游的也解除；改回来又自动关联
        ok(put("/api/tickets/" + t), plant, truckBody(ap, "DU-1", "2026-12-06"));
        assertSees(chain, t, ap, null);
        assertThat(ticketSeenBy(scmB, t)).isNull();
        assertThat(ticketSeenBy(scmC, t)).isNull();
        ok(put("/api/tickets/" + t), plant, truckBody(ap, "DU-1", "2026-11-06"));
        assertSees(scmC, t, cb, null);
        // 换成没设默认上游的供货合同
        ok(put("/api/tickets/" + t), plant, truckBody(ap2, "DU-1", "2026-11-06"));
        assertSees(chain, t, ap2, null);
        assertThat(ticketSeenBy(scmC, t)).isNull();
        // A 手工关联时，B 的默认上游接着往上挂
        ok(put("/api/tickets/" + t + "/source-contract"), chain, Map.of("sourceContractId", ba));
        assertSees(scmC, t, cb, null);
        ok(put("/api/tickets/" + t + "/source-contract"), scmB, java.util.Collections.singletonMap("sourceContractId", null));
        ok(put("/api/tickets/" + t + "/source-contract"), chain, java.util.Collections.singletonMap("sourceContractId", null));
        assertThat(ticketSeenBy(scmB, t)).isNull();
        ok(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete("/api/tickets/" + in), plant, null);
    }

    @Test
    @Order(32)
    void 多级供应链_没分配到收购合同的操作员不能改掉已有关联() throws Exception {
        long ap = signed(chain, plant, contractBody(plantId, 60, "2026-01-01", "2027-12-31"), null);
        long ba = signed(chain, scmB, contractBody(scmBId, 58, "2026-01-01", "2027-12-31"), "BUYER");
        long ba2 = signed(chain, scmB, contractBody(scmBId, 57, "2026-01-01", "2027-12-31"), "BUYER");
        long uid = ok(post("/api/users"), chain, Map.of("username", "chain_op32", "password", "password123",
                "displayName", "业务员", "role", "SUPERVISOR")).get("id").asLong();
        String op = tokenOf("chain_op32", "password123");
        ok(put("/api/contracts/" + ap + "/members"), chain, Map.of("userIds", List.of(uid)));
        ok(put("/api/contracts/" + ba2 + "/members"), chain, Map.of("userIds", List.of(uid)));
        ok(put("/api/contracts/" + ap + "/default-upstream"), chain, Map.of("contractId", ba));
        long t = truck(ap, "SC-1", "2026-11-07");

        JsonNode seen = ticketSeenBy(op, t);
        assertThat(seen.get("sourceContractId").asLong()).isEqualTo(ba);
        assertThat(seen.get("sourceContractNo").isNull()).isTrue();
        assertThat(ok(get("/api/contracts/" + ap), op, null).at("/defaultUpstream/contractNo").isNull()).isTrue();
        assertThat(call(put("/api/tickets/" + t + "/source-contract"), op, Map.of("sourceContractId", ba2), 400)
                .get("message").asText()).contains("没有分配给你");
        call(put("/api/contracts/" + ap + "/default-upstream"), op, Map.of("contractId", ba2), 400);
        ok(put("/api/tickets/" + t + "/source-contract"), chain, Map.of("sourceContractId", ba2));
        assertThat(ticketSeenBy(op, t).get("sourceContractNo").isNull()).isFalse();
    }

    Map<String, Object> contractBody(long other, int price, String from, String to) {
        return Map.of("counterpartyTenantId", other, "name", "链路合同" + price, "wasteType", "造纸污泥",
                "qualifiedPrice", price, "startDate", from, "endDate", to);
    }

    /** creator 发起、other 确认，返回合同 ID；mySide 只在双方都是供应链企业时传 */
    long signed(String creator, String other, Map<String, Object> body, String mySide) throws Exception {
        Map<String, Object> b = new java.util.HashMap<>(body);
        if (mySide != null) {
            b.put("mySide", mySide);
        }
        long id = ok(post("/api/contracts"), creator, b).get("id").asLong();
        assertThat(ok(confirmContract(id), other, null).get("status").asText()).isEqualTo("ACTIVE");
        return id;
    }

    /** 一车净重 30 吨 */
    Map<String, Object> truckBody(long supplyId, String no, String day) {
        return Map.of("ticketNo", no, "contractId", supplyId, "plateNo", "浙B10001", "grossWeight", 45,
                "tareWeight", 15, "weighedAt", day + "T08:00:00");
    }

    long truck(long supplyId, String no, String day) throws Exception {
        return ok(post("/api/tickets"), plant, truckBody(supplyId, no, day)).get("id").asLong();
    }

    long ticketId(String no) {
        return jdbc.queryForObject("SELECT id FROM weighbridge_ticket WHERE ticket_no = ?", Long.class, no);
    }

    JsonNode ticketSeenBy(String token, long id) throws Exception {
        for (JsonNode n : ok(get("/api/tickets").param("size", "200"), token, null).get("items")) {
            if (n.get("id").asLong() == id) {
                return n;
            }
        }
        return null;
    }

    void assertSees(String token, long ticket, long contract, Long source) throws Exception {
        JsonNode n = ticketSeenBy(token, ticket);
        assertThat(n).isNotNull();
        assertThat(n.get("contractId").asLong()).isEqualTo(contract);
        assertThat(n.get("contractNo").asText()).isEqualTo(
                jdbc.queryForObject("SELECT contract_no FROM contract WHERE id = ?", String.class, contract));
        assertThat(n.get("sourceContractId").isNull() ? null : (Long) n.get("sourceContractId").asLong()).isEqualTo(source);
    }

    java.math.BigDecimal settle(long contractId, String token) throws Exception {
        return ok(post("/api/settlements"), token, Map.of("contractId", contractId, "periodStart", "2026-11-01",
                "periodEnd", "2026-11-30")).get("totalAmount").decimalValue();
    }

    String bindTicketFor(String code) throws Exception {
        return ok(post("/api/auth/wx-login"), null, Map.of("code", code)).get("bindTicket").asText();
    }
}
