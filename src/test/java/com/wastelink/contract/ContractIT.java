package com.wastelink.contract;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

import org.junit.jupiter.api.Test;

import com.wastelink.IntegrationTestBase;

import tools.jackson.databind.JsonNode;

class ContractIT extends IntegrationTestBase {

    Map<String, Object> newContract(String type, long counterparty) {
        Map<String, Object> m = new HashMap<>();
        m.put("type", type);
        m.put("counterpartyTenantId", counterparty);
        m.put("title", "2027 年造纸污泥供货");
        m.put("wasteType", "造纸污泥");
        m.put("startDate", "2027-01-01");
        m.put("endDate", "2027-12-31");
        m.put("unsampledUnitPrice", 60);
        return m;
    }

    @Test
    void supplyContractGetsDefaultTemplateAndNeedsCounterpartyConfirm() throws Exception {
        Session sp = register("SERVICE_PROVIDER", "合同测试供应链");
        Session plant = register("INCINERATOR", "合同测试焚烧厂");

        Resp created = post("/api/contracts", sp.token(), newContract("SUPPLY", plant.tenantId()));
        assertThat(created.status()).isEqualTo(201);
        long id = created.id();
        assertThat(created.get("myRole").asString()).isEqualTo("SELLER");
        JsonNode tiers = created.get("rule").get("tiers");
        assertThat(tiers.size()).isEqualTo(6);
        assertThat(tiers.get(2).get("price").decimalValue()).isEqualByComparingTo("60");
        assertThat(created.get("rule").get("moistureDiscountRate").decimalValue()).isEqualByComparingTo("0.1");

        // 焚烧厂能看到合同
        Resp plantView = get("/api/contracts/" + id, plant.token());
        assertThat(plantView.get("myRole").asString()).isEqualTo("BUYER");

        // 提交方不能自己确认
        assertThat(post("/api/contracts/" + id + "/submit", sp.token(), null).get("status").asString())
                .isEqualTo("PENDING_CONFIRM");
        assertThat(post("/api/contracts/" + id + "/confirm", sp.token(), null).status()).isEqualTo(400);

        // 焚烧厂改了价格 → 回到草稿，需重新提交给供应链确认
        Map<String, Object> rule = json.convertValue(plantView.get("rule"), Map.class);
        @SuppressWarnings("unchecked")
        List<Map<String, Object>> t = (List<Map<String, Object>>) rule.get("tiers");
        t.get(2).put("price", 58);
        Resp edited = put("/api/contracts/" + id, plant.token(), Map.of("title", "改价", "startDate", "2027-01-01",
                "endDate", "2027-12-31", "unsampledUnitPrice", 60, "rule", rule));
        assertThat(edited.get("status").asString()).isEqualTo("DRAFT");
        post("/api/contracts/" + id + "/submit", plant.token(), null);
        Resp active = post("/api/contracts/" + id + "/confirm", sp.token(), null);
        assertThat(active.get("status").asString()).isEqualTo("ACTIVE");

        // 生效后按合同价试算：2500 大卡、含水率 50% → 58 × 0.9 = 52.20
        Resp q = post("/api/contracts/" + id + "/quote", sp.token(), Map.of("lhvKcal", 2500, "moisturePct", 50,
                "netTon", 10));
        assertThat(q.get("unitPrice").decimalValue()).isEqualByComparingTo("52.20");
        assertThat(q.get("amount").decimalValue()).isEqualByComparingTo("522.00");

        // 生效后不能再改
        assertThat(put("/api/contracts/" + id, plant.token(), Map.of("title", "x", "startDate", "2027-01-01",
                "endDate", "2027-12-31", "rule", rule)).status()).isEqualTo(400);
    }

    @Test
    void qualifiedPriceIsRequiredBeforeSubmit() throws Exception {
        Session sp = register("SERVICE_PROVIDER", "合格价供应链");
        Session plant = register("INCINERATOR", "合格价焚烧厂");
        Map<String, Object> m = newContract("SUPPLY", plant.tenantId());
        m.remove("unsampledUnitPrice");
        long id = post("/api/contracts", sp.token(), m).id();
        Resp r = post("/api/contracts/" + id + "/submit", sp.token(), null);
        assertThat(r.status()).isEqualTo(400);
        assertThat(r.get("message").asString()).isEqualTo("请填写未抽检车次的合格单价（未抽检视为合格，按此单价结算）");
    }

    @Test
    void purchaseContractHasNoDefaultPrices() throws Exception {
        Session supplier = register("SUPPLIER", "收购测试造纸厂");
        Session sp = register("SERVICE_PROVIDER", "收购测试供应链");
        Resp c = post("/api/contracts", sp.token(), newContract("PURCHASE", supplier.tenantId()));
        assertThat(c.status()).isEqualTo(201);
        assertThat(c.get("myRole").asString()).isEqualTo("BUYER");
        JsonNode tiers = c.get("rule").get("tiers");
        assertThat(tiers.get(0).get("type").asString()).isEqualTo("REJECT");
        for (int i = 1; i < tiers.size(); i++) {
            assertThat(tiers.get(i).get("type").asString()).isEqualTo("NEGOTIATED");
            assertThat(tiers.get(i).get("price").isNull()).isTrue();
        }
    }

    @Test
    void supplierCanSupplyIncineratorDirectly() throws Exception {
        Session supplier = register("SUPPLIER", "直供造纸厂");
        Session plant = register("INCINERATOR", "直供焚烧厂");
        Resp c = post("/api/contracts", plant.token(), newContract("SUPPLY", supplier.tenantId()));
        assertThat(c.status()).isEqualTo(201);
        assertThat(c.get("seller").get("tenantId").asLong()).isEqualTo(supplier.tenantId());
    }

    @Test
    void wrongPartyTypesAreRejected() throws Exception {
        Session supplier = register("SUPPLIER", "错配造纸厂");
        Session plant = register("INCINERATOR", "错配焚烧厂");
        Resp r = post("/api/contracts", plant.token(), newContract("PURCHASE", supplier.tenantId()));
        assertThat(r.status()).isEqualTo(400);
        assertThat(r.get("message").asString()).contains("收购合同不能在垃圾焚烧厂和供应端之间签订");
    }

    @Test
    void outsidersCannotSeeContract() throws Exception {
        Session sp = register("SERVICE_PROVIDER", "隔离供应链");
        Session plant = register("INCINERATOR", "隔离焚烧厂");
        Session other = register("INCINERATOR", "无关焚烧厂");
        long id = post("/api/contracts", sp.token(), newContract("SUPPLY", plant.tenantId())).id();
        assertThat(get("/api/contracts/" + id, other.token()).status()).isEqualTo(404);
        assertThat(get("/api/contracts", other.token()).get("total").asLong()).isZero();
    }

    @Test
    void invalidRuleIsRejectedWithDetails() throws Exception {
        Session supplier = register("SUPPLIER", "未填价造纸厂");
        Session sp = register("SERVICE_PROVIDER", "未填价供应链");
        long id = post("/api/contracts", sp.token(), newContract("PURCHASE", supplier.tenantId())).id();
        Map<String, Object> rule = Map.of("tiers", List.of(
                Map.of("maxKcal", 2200, "type", "REJECT"),
                Map.of("minKcal", 2200, "type", "PRICED")));
        Resp r = put("/api/contracts/" + id, sp.token(), Map.of("title", "x", "startDate", "2027-01-01",
                "endDate", "2027-12-31", "rule", rule));
        assertThat(r.status()).isEqualTo(400);
        assertThat(r.get("details").toString()).contains("第 2 档为计价档，必须填写单价");
        // 原合同不受影响
        assertThat(get("/api/contracts/" + id, sp.token()).get("rule").get("tiers").size()).isEqualTo(6);
    }

    @Test
    void fleetAssignmentOnlyTouchesOwnVehicles() throws Exception {
        Session supplier = register("SUPPLIER", "车辆造纸厂");
        Session sp = register("SERVICE_PROVIDER", "车辆供应链");
        long id = post("/api/contracts", sp.token(), newContract("PURCHASE", supplier.tenantId())).id();

        long v1 = post("/api/vehicles", sp.token(), Map.of("plateNo", "粤B12345")).id();
        long d1 = post("/api/drivers", sp.token(), Map.of("name", "王师傅", "employmentType", "AFFILIATED",
                "idCardNo", "440301199001011234")).id();
        long v2 = post("/api/vehicles", supplier.token(), Map.of("plateNo", "粤B67890")).id();

        put("/api/contracts/" + id + "/fleet", sp.token(), Map.of("vehicleIds", Set.of(v1), "driverIds", Set.of(d1)));
        Resp r = put("/api/contracts/" + id + "/fleet", supplier.token(), Map.of("vehicleIds", Set.of(v2),
                "driverIds", Set.of()));
        assertThat(r.get("vehicles").size()).isEqualTo(2);
        assertThat(r.get("drivers").get(0).get("employmentTypeLabel").asString()).isEqualTo("挂靠");

        // 不能关联别人的车
        Resp bad = put("/api/contracts/" + id + "/fleet", supplier.token(), Map.of("vehicleIds", Set.of(v1),
                "driverIds", Set.of()));
        assertThat(bad.status()).isEqualTo(400);

        // 身份证号打码
        assertThat(get("/api/drivers", sp.token()).body().get(0).get("idCardNo").asString())
                .isEqualTo("440***********1234");
        // 焚烧厂不管车辆
        Session plant = register("INCINERATOR", "车辆焚烧厂");
        assertThat(get("/api/vehicles", plant.token()).status()).isEqualTo(403);
    }

    @Test
    void operatorCannotCreateContract() throws Exception {
        Session sp = register("SERVICE_PROVIDER", "操作员供应链");
        Session plant = register("INCINERATOR", "操作员焚烧厂");
        String op = "op" + uniq();
        post("/api/users", sp.token(), Map.of("username", op, "displayName", "小王", "role", "OPERATOR",
                "password", "password123"));
        Resp r = post("/api/contracts", login(op, "password123"), newContract("SUPPLY", plant.tenantId()));
        assertThat(r.status()).isEqualTo(403);
        assertThat(r.get("message").asString()).isEqualTo("只有负责人或主管可以新建合同");
    }
}
