package com.wastelink.settlement;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders;

import com.wastelink.IntegrationTestBase;

import tools.jackson.databind.JsonNode;

/**
 * 端到端：造纸厂 →（收购合同）→ 供应链服务企业 →（供货合同）→ 焚烧厂。
 */
class SettlementFlowIT extends IntegrationTestBase {

    Session paper;
    Session sp;
    Session plant;
    long purchaseId;
    long supplyId;

    @BeforeEach
    void setUp() throws Exception {
        paper = register("SUPPLIER", "华南纸业");
        sp = register("SERVICE_PROVIDER", "绿链供应链");
        plant = register("INCINERATOR", "东江焚烧发电厂");

        // 供货合同：默认模板，5000 以上议定
        supplyId = post("/api/contracts", sp.token(), contract("SUPPLY", plant.tenantId(), null)).id();
        post("/api/contracts/" + supplyId + "/submit", sp.token(), null);
        assertThat(post("/api/contracts/" + supplyId + "/confirm", plant.token(), null).get("status").asString())
                .isEqualTo("ACTIVE");

        // 收购合同：统一 30 元/吨（≥2200），含水率规则沿用默认
        Map<String, Object> rule = Map.of(
                "tiers", List.of(Map.of("maxKcal", 2200, "type", "REJECT"),
                        Map.of("minKcal", 2200, "type", "PRICED", "price", 30)),
                "moistureDiscountThreshold", 46, "moistureDiscountRate", 0.1, "moistureRejectThreshold", 60);
        purchaseId = post("/api/contracts", sp.token(), contract("PURCHASE", paper.tenantId(), rule)).id();
        post("/api/contracts/" + purchaseId + "/submit", sp.token(), null);
        post("/api/contracts/" + purchaseId + "/confirm", paper.token(), null);
    }

    Map<String, Object> contract(String type, long counterparty, Object rule) {
        Map<String, Object> m = new HashMap<>();
        m.put("type", type);
        m.put("counterpartyTenantId", counterparty);
        m.put("title", "造纸污泥 " + type);
        m.put("wasteType", "造纸污泥");
        m.put("startDate", "2027-01-01");
        m.put("endDate", "2027-12-31");
        m.put("unsampledUnitPrice", 60);   // 未抽检视为合格，按 60 元/吨
        if (rule != null) {
            m.put("rule", rule);
        }
        return m;
    }

    long weighbill(String billNo, String gross, String tare, String time) throws Exception {
        Resp r = post("/api/weighbills", plant.token(), Map.of("supplyContractId", supplyId, "billNo", billNo,
                "plateNo", "粤B12345", "driverName", "王师傅", "grossTon", gross, "tareTon", tare,
                "weighedAt", time));
        assertThat(r.status()).as(r.body().toString()).isEqualTo(201);
        return r.id();
    }

    Resp uploadReport(Session who, String reportNo, int lhv, String moisture, Set<Long> weighbillIds) throws Exception {
        Map<String, Object> meta = new HashMap<>();
        meta.put("contractId", supplyId);
        meta.put("reportNo", reportNo);
        meta.put("agency", "广东省某检测中心");
        meta.put("sampledAt", "2027-01-15");
        meta.put("lhvKcal", lhv);
        meta.put("moisturePct", moisture);
        meta.put("weighbillIds", weighbillIds);
        var req = MockMvcRequestBuilders.multipart("/api/inspection-reports")
                .file(new MockMultipartFile("meta", "", "application/json", json.writeValueAsBytes(meta)))
                .file(new MockMultipartFile("file", "检测报告.pdf", "application/pdf", "%PDF-1.4 test".getBytes()));
        return exec(req, who.token(), null);
    }

    @Test
    void fullFlowWithSampledAndUnsampledWeighbills() throws Exception {
        long w1 = weighbill("BD001", "45.320", "15.100", "2027-01-15T08:30:00+08:00");  // 净重 30.220
        long w2 = weighbill("BD002", "40.000", "14.500", "2027-01-15T10:00:00+08:00");  // 净重 25.500
        long w3 = weighbill("BD003", "42.000", "15.000", "2027-01-16T09:00:00+08:00");  // 净重 27.000
        weighbill("BD004", "41.000", "15.000", "2027-01-20T09:00:00+08:00");             // 净重 26.000，未抽检

        // 抽检批次 1：2600 大卡、含水率 48% → 60 × 0.9 = 54 元/吨
        Resp r1 = uploadReport(sp, "JC-2027-001", 2600, "48.00", Set.of(w1, w2));
        assertThat(r1.status()).as(r1.body().toString()).isEqualTo(201);
        // 抽检批次 2：5200 大卡 → 双方议定
        long r2 = uploadReport(sp, "JC-2027-002", 5200, "40.00", Set.of(w3)).id();

        assertThat(post("/api/inspection-reports/" + r1.id() + "/confirm", sp.token(), null).status()).isEqualTo(403);
        post("/api/inspection-reports/" + r1.id() + "/confirm", plant.token(), null);

        // 报告 2 待确认 → BD003 暂不纳入；BD004 未抽检视为合格，按合格单价 60 元/吨
        Resp s = post("/api/settlements", sp.token(), Map.of("contractId", supplyId,
                "periodStart", "2027-01-01", "periodEnd", "2027-01-31"));
        assertThat(s.status()).as(s.body().toString()).isEqualTo(201);
        assertThat(s.get("lines").size()).isEqualTo(3);
        assertThat(s.get("skipped").toString()).contains("BD003", "检测报告待焚烧厂确认");
        // 30.220 × 54 = 1631.88；25.500 × 54 = 1377.00；26.000 × 60 = 1560.00
        assertThat(s.get("totalAmount").decimalValue()).isEqualByComparingTo("4568.88");
        JsonNode unsampled = s.get("lines").get(2);
        assertThat(unsampled.get("basisLabel").asString()).isEqualTo("未抽检");
        assertThat(unsampled.get("outcome").asString()).isEqualTo("PRICED");
        assertThat(unsampled.get("discountRate").isNull()).isTrue();
        assertThat(unsampled.get("note").asString()).isEqualTo("未抽检，视为合格，按合同约定的合格单价计价");
        long s1 = s.id();

        // 改动按规则算出的价格必须写原因
        long sampledLine = s.get("lines").get(0).get("id").asLong();
        assertThat(put("/api/settlements/" + s1 + "/lines/" + sampledLine + "/price", sp.token(),
                Map.of("unitPrice", 58)).status()).isEqualTo(400);
        Resp priced = put("/api/settlements/" + s1 + "/lines/" + sampledLine + "/price", sp.token(),
                Map.of("unitPrice", 58, "reason", "双方协商"));
        assertThat(priced.get("totalAmount").decimalValue()).isEqualByComparingTo("4689.76");   // 30.22 × 58 = 1752.76

        // 确认报告 2 后生成第二张：BD003 议定档
        post("/api/inspection-reports/" + r2 + "/confirm", plant.token(), null);
        Resp s2 = post("/api/settlements", plant.token(), Map.of("contractId", supplyId,
                "periodStart", "2027-01-01", "periodEnd", "2027-01-31"));
        assertThat(s2.get("lines").size()).isEqualTo(1);
        JsonNode line = s2.get("lines").get(0);
        assertThat(line.get("outcome").asString()).isEqualTo("NEEDS_PRICE");
        put("/api/settlements/" + s2.id() + "/lines/" + line.get("id").asLong() + "/price",
                plant.token(), Map.of("unitPrice", 100));
        post("/api/settlements/" + s2.id() + "/submit", plant.token(), null);
        assertThat(post("/api/settlements/" + s2.id() + "/confirm", plant.token(), null).get("status").asString())
                .isEqualTo("PENDING_CONFIRM");
        Resp done = post("/api/settlements/" + s2.id() + "/confirm", sp.token(), null);
        assertThat(done.get("status").asString()).isEqualTo("CONFIRMED");
        assertThat(done.get("totalAmount").decimalValue()).isEqualByComparingTo("2700.00");

        // 已确认不能作废
        Resp noCancel = post("/api/settlements/" + s2.id() + "/cancel", sp.token(), Map.of("reason", "想重算"));
        assertThat(noCancel.status()).isEqualTo(400);
        assertThat(noCancel.get("message").asString()).contains("已确认的结算单不能作废");

        // 从未确认过的草稿可以作废，作废后磅单释放
        assertThat(post("/api/settlements/" + s1 + "/cancel", sp.token(), Map.of("reason", "重新生成"))
                .get("status").asString()).isEqualTo("CANCELLED");
        Resp again = post("/api/settlements", sp.token(), Map.of("contractId", supplyId,
                "periodStart", "2027-01-01", "periodEnd", "2027-01-31"));
        assertThat(again.get("lines").size()).isEqualTo(3);
        assertThat(again.get("totalAmount").decimalValue()).isEqualByComparingTo("4568.88");

        var csv = mvc.perform(MockMvcRequestBuilders.get("/api/settlements/" + again.id() + "/export")
                .header("Authorization", "Bearer " + sp.token())).andReturn().getResponse();
        assertThat(csv.getContentAsString(StandardCharsets.UTF_8))
                .contains("BD001", "抽检", "1631.88", "BD004", "未抽检", "1560.00", "合计金额(元),4568.88");

        // 报表：默认只统计已确认（2700）；含未确认再加 4568.88，未抽检单列
        Resp byTier = get("/api/reports/summary?groupBy=TIER&from=2027-01-01&to=2027-01-31", sp.token());
        assertThat(byTier.get("total").get("amount").decimalValue()).isEqualByComparingTo("2700.00");
        assertThat(byTier.get("rows").get(0).get("label").asString()).isEqualTo("5000 大卡及以上");
        Resp all = get("/api/reports/summary?groupBy=TIER&from=2027-01-01&to=2027-01-31&includePending=true",
                sp.token());
        assertThat(all.get("total").get("amount").decimalValue()).isEqualByComparingTo("7268.88");
        assertThat(all.get("rows").get(0).get("label").asString()).isEqualTo("2500–3000 大卡（不含 3000）");
        assertThat(all.get("rows").get(2).get("label").asString()).isEqualTo("未抽检");
        Resp plantView = get("/api/reports/summary?groupBy=COUNTERPARTY&direction=PURCHASES&from=2027-01-01"
                + "&to=2027-01-31", plant.token());
        assertThat(plantView.get("rows").get(0).get("label").asString()).isEqualTo("绿链供应链");
        assertThat(plantView.get("rows").get(0).get("netTon").decimalValue()).isEqualByComparingTo("27.000");
    }

    @Test
    void confirmedSettlementCanOnlyBeAmendedWithBothParties() throws Exception {
        // 合同约定未抽检（视为合格）单价 55 元/吨
        Map<String, Object> m = contract("SUPPLY", plant.tenantId(), null);
        m.put("unsampledUnitPrice", 55);
        long cid = post("/api/contracts", sp.token(), m).id();
        post("/api/contracts/" + cid + "/submit", sp.token(), null);
        post("/api/contracts/" + cid + "/confirm", plant.token(), null);

        Resp wb = post("/api/weighbills", plant.token(), Map.of("supplyContractId", cid, "billNo", "AM001",
                "plateNo", "粤B12345", "grossTon", "40.000", "tareTon", "10.000",
                "weighedAt", "2027-06-01T08:00:00+08:00"));
        long w = wb.id();

        Resp s = post("/api/settlements", sp.token(), Map.of("contractId", cid,
                "periodStart", "2027-06-01", "periodEnd", "2027-06-30"));
        long id = s.id();
        assertThat(s.get("lines").get(0).get("note").asString()).contains("视为合格");
        assertThat(s.get("totalAmount").decimalValue()).isEqualByComparingTo("1650.00");   // 30 × 55
        post("/api/settlements/" + id + "/submit", sp.token(), null);
        post("/api/settlements/" + id + "/confirm", sp.token(), null);
        assertThat(post("/api/settlements/" + id + "/confirm", plant.token(), null).get("status").asString())
                .isEqualTo("CONFIRMED");

        // 已确认：磅单锁定、不能作废
        Map<String, Object> fix = new HashMap<>(Map.of("supplyContractId", cid, "billNo", "AM001",
                "plateNo", "粤B12345", "grossTon", "41.000", "tareTon", "10.000",
                "weighedAt", "2027-06-01T08:00:00+08:00"));
        assertThat(put("/api/weighbills/" + w, plant.token(), fix).status()).isEqualTo(400);
        assertThat(post("/api/settlements/" + id + "/cancel", plant.token(), Map.of("reason", "x")).status())
                .isEqualTo(400);

        // 焚烧厂申请修改；自己不能批准；供应链不同意 → 恢复已确认
        Resp req = post("/api/settlements/" + id + "/amendment", plant.token(), Map.of("reason", "毛重录错，应为 41 吨"));
        assertThat(req.get("status").asString()).isEqualTo("AMENDMENT_REQUESTED");
        assertThat(post("/api/settlements/" + id + "/amendment/approve", plant.token(), null).status()).isEqualTo(403);
        Resp no = post("/api/settlements/" + id + "/amendment/reject", sp.token(), Map.of("reason", "请先提供磅房记录"));
        assertThat(no.get("status").asString()).isEqualTo("CONFIRMED");
        assertThat(no.get("sellerConfirmedAt").isNull()).isFalse();

        // 再次申请，供应链同意 → 回到草稿，双方确认清空
        post("/api/settlements/" + id + "/amendment", plant.token(), Map.of("reason", "已附磅房记录"));
        Resp yes = post("/api/settlements/" + id + "/amendment/approve", sp.token(), null);
        assertThat(yes.get("status").asString()).isEqualTo("DRAFT");
        assertThat(yes.get("sellerConfirmedAt").isNull()).isTrue();
        assertThat(yes.get("canCancel").asBoolean()).isFalse();

        // 草稿中可以修正磅单；提交时按最新净重重算：31 × 55 = 1705
        assertThat(put("/api/weighbills/" + w, plant.token(), fix).status()).isEqualTo(200);
        Resp resubmitted = post("/api/settlements/" + id + "/submit", plant.token(), null);
        assertThat(resubmitted.get("totalAmount").decimalValue()).isEqualByComparingTo("1705.00");
        assertThat(post("/api/settlements/" + id + "/cancel", plant.token(), Map.of("reason", "x")).status())
                .isEqualTo(400);
        post("/api/settlements/" + id + "/confirm", plant.token(), null);
        Resp final_ = post("/api/settlements/" + id + "/confirm", sp.token(), null);
        assertThat(final_.get("status").asString()).isEqualTo("CONFIRMED");
        assertThat(final_.get("amendmentCount").asInt()).isEqualTo(1);
        assertThat(final_.get("logs").toString()).contains("申请修改", "不同意修改", "请先提供磅房记录",
                "同意修改", "毛重录错，应为 41 吨");
    }

    @Test
    void purchaseSettlementUsesSameWeighbillsWithPurchasePrice() throws Exception {
        long w1 = weighbill("PB001", "40.000", "10.000", "2027-02-01T08:00:00+08:00");  // 30 吨
        long w2 = weighbill("PB002", "40.000", "20.000", "2027-02-01T09:00:00+08:00");  // 20 吨，含水率 62% 拒收
        long r1 = uploadReport(plant, "JC-P-1", 3200, "47.00", Set.of(w1)).id();
        long r2 = uploadReport(plant, "JC-P-2", 3200, "62.00", Set.of(w2)).id();
        post("/api/inspection-reports/" + r1 + "/confirm", plant.token(), null);
        post("/api/inspection-reports/" + r2 + "/confirm", plant.token(), null);

        // 供应端在关联前看不到这些地磅单和报告
        assertThat(get("/api/weighbills", paper.token()).get("total").asLong()).isZero();
        assertThat(get("/api/inspection-reports/" + r1, paper.token()).status()).isEqualTo(404);

        // 只有供应链服务企业能标注货源
        assertThat(put("/api/weighbills/purchase-contract", plant.token(), Map.of("weighbillIds", Set.of(w1, w2),
                "purchaseContractId", purchaseId)).status()).isEqualTo(403);
        Resp linked = put("/api/weighbills/purchase-contract", sp.token(), Map.of("weighbillIds", Set.of(w1, w2),
                "purchaseContractId", purchaseId));
        assertThat(linked.status()).as(linked.body().toString()).isEqualTo(200);

        assertThat(get("/api/weighbills", paper.token()).get("total").asLong()).isEqualTo(2);
        assertThat(get("/api/inspection-reports/" + r1, paper.token()).get("lhvKcal").asInt()).isEqualTo(3200);

        // 收购结算（供应端发起）：30 吨 × 30 × 0.9 = 810；20 吨拒收
        Resp s = post("/api/settlements", paper.token(), Map.of("contractId", purchaseId,
                "periodStart", "2027-02-01", "periodEnd", "2027-02-28"));
        assertThat(s.status()).as(s.body().toString()).isEqualTo(201);
        assertThat(s.get("totalAmount").decimalValue()).isEqualByComparingTo("810.00");
        assertThat(s.get("totalNetTon").decimalValue()).isEqualByComparingTo("30.000");
        assertThat(s.get("rejectedNetTon").decimalValue()).isEqualByComparingTo("20.000");

        // 同一批地磅单仍可按供货合同结算一次：30 × 80 × 0.9 = 2160
        Resp supply = post("/api/settlements", sp.token(), Map.of("contractId", supplyId,
                "periodStart", "2027-02-01", "periodEnd", "2027-02-28"));
        assertThat(supply.get("totalAmount").decimalValue()).isEqualByComparingTo("2160.00");

        // 焚烧厂看不到收购结算单
        assertThat(get("/api/settlements/" + s.id(), plant.token()).status()).isEqualTo(404);
    }

    @Test
    void rejectedReportReleasesWeighbills() throws Exception {
        long w1 = weighbill("RJ001", "40.000", "10.000", "2027-03-01T08:00:00+08:00");
        long r = uploadReport(sp, "JC-R-1", 3000, "40", Set.of(w1)).id();
        Resp rej = post("/api/inspection-reports/" + r + "/reject", plant.token(), Map.of("reason", "报告编号与样品不符"));
        assertThat(rej.get("status").asString()).isEqualTo("REJECTED");
        assertThat(rej.get("weighbills").size()).isZero();
        assertThat(uploadReport(sp, "JC-R-2", 3000, "40", Set.of(w1)).status()).isEqualTo(201);
    }

    @Test
    void weighbillValidation() throws Exception {
        Resp outOfPeriod = post("/api/weighbills", plant.token(), Map.of("supplyContractId", supplyId,
                "billNo", "X1", "plateNo", "粤B1", "grossTon", "40", "tareTon", "10",
                "weighedAt", "2028-01-01T08:00:00+08:00"));
        assertThat(outOfPeriod.status()).isEqualTo(400);
        assertThat(outOfPeriod.get("message").asString()).contains("不在合同期");

        Resp badWeight = post("/api/weighbills", plant.token(), Map.of("supplyContractId", supplyId,
                "billNo", "X2", "plateNo", "粤B1", "grossTon", "10", "tareTon", "10",
                "weighedAt", "2027-05-01T08:00:00+08:00"));
        assertThat(badWeight.get("message").asString()).isEqualTo("毛重必须大于皮重");

        // 供应链不能录磅单
        assertThat(post("/api/weighbills", sp.token(), Map.of("supplyContractId", supplyId, "billNo", "X3",
                "plateNo", "粤B1", "grossTon", "40", "tareTon", "10",
                "weighedAt", "2027-05-01T08:00:00+08:00")).status()).isEqualTo(403);
    }

    @Test
    void csvImportIsAllOrNothingAndAcceptsGbk() throws Exception {
        String bad = "磅单号,车牌号,司机,毛重(吨),皮重(吨),过磅时间\n"
                + "C001,粤B11111,李师傅,40.5,15.2,2027-04-01 08:30\n"
                + "C002,粤B22222,,10,20,2027-04-01 09:00\n"
                + "C001,粤B33333,,40,15,2027-04-01 10:00\n";
        Resp r = importCsv(bad.getBytes(StandardCharsets.UTF_8));
        assertThat(r.get("imported").asInt()).isZero();
        assertThat(r.get("errors").toString()).contains("\"row\":3", "毛重必须大于皮重", "\"row\":4", "磅单号在文件中重复");

        String good = "磅单号,车牌号,司机,毛重(吨),皮重(吨),过磅时间\n"
                + "C001,粤B11111,李师傅,40.5,15.2,2027-04-01 08:30\n"
                + "C002,粤B22222,,38,14,2027/4/1 9:05\n";
        Resp ok = importCsv(good.getBytes(Charset.forName("GBK")));
        assertThat(ok.get("imported").asInt()).as(ok.body().toString()).isEqualTo(2);
        JsonNode items = get("/api/weighbills?contractId=" + supplyId, plant.token()).get("items");
        assertThat(items.toString()).contains("李师傅", "\"netTon\":25.3");
    }

    Resp importCsv(byte[] bytes) throws Exception {
        var req = MockMvcRequestBuilders.multipart("/api/weighbills/import")
                .file(new MockMultipartFile("file", "磅单.csv", "text/csv", bytes))
                .param("supplyContractId", Long.toString(supplyId));
        return exec(req, plant.token(), null);
    }
}
