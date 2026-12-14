package com.wastelink.auth;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.Map;

import org.junit.jupiter.api.Test;

import com.wastelink.IntegrationTestBase;

class AuthAndTenantIT extends IntegrationTestBase {

    @Test
    void registerBindsRoleAndOwnerCanLogin() throws Exception {
        Session s = register("INCINERATOR", "绿源焚烧发电厂");
        Resp me = get("/api/auth/me", s.token());
        assertThat(me.status()).isEqualTo(200);
        assertThat(me.get("tenantType").asString()).isEqualTo("INCINERATOR");
        assertThat(me.get("tenantTypeLabel").asString()).isEqualTo("垃圾焚烧厂");
        assertThat(me.get("role").asString()).isEqualTo("OWNER");

        String token = login(s.username(), "password123");
        assertThat(get("/api/tenant", token).get("name").asString()).isEqualTo("绿源焚烧发电厂");
    }

    @Test
    void registrationNeedsPlatformReview() throws Exception {
        Object[] reg = submitRegistration("SUPPLIER", "待审核造纸厂");
        String username = (String) reg[0];
        long tenantId = (Long) reg[1];

        Resp pending = post("/api/auth/login", null, Map.of("username", username, "password", "password123"));
        assertThat(pending.status()).isEqualTo(403);
        assertThat(pending.get("message").asString()).isEqualTo("企业资料正在等待平台审核，审核通过后即可登录");

        // 待审核企业不出现在合作方目录
        Session other = register("SERVICE_PROVIDER", "查目录的供应链");
        assertThat(get("/api/partners?keyword=待审核造纸厂", other.token()).body().size()).isZero();

        String admin = adminToken();
        Resp queue = get("/api/platform/tenants?status=PENDING_REVIEW", admin);
        assertThat(queue.get("items").toString()).contains("待审核造纸厂", "待平台审核");

        Resp rejected = post("/api/platform/tenants/" + tenantId + "/reject", admin, Map.of("reason", "营业执照不清晰"));
        assertThat(rejected.get("status").asString()).isEqualTo("REJECTED");
        Resp denied = post("/api/auth/login", null, Map.of("username", username, "password", "password123"));
        assertThat(denied.get("message").asString()).contains("未通过平台审核：营业执照不清晰");

        // 补材料后平台复核通过
        assertThat(post("/api/platform/tenants/" + tenantId + "/approve", admin, Map.of("remark", "已补充材料"))
                .get("status").asString()).isEqualTo("ACTIVE");
        assertThat(login(username, "password123")).isNotBlank();
        assertThat(get("/api/partners?keyword=待审核造纸厂", other.token()).body().size()).isEqualTo(1);

        // 只有平台管理员能审核
        assertThat(post("/api/platform/tenants/" + tenantId + "/approve", other.token(), null).status()).isEqualTo(403);
    }

    @Test
    void wrongPasswordIsRejected() throws Exception {
        Session s = register("SUPPLIER", "某造纸厂");
        Resp r = post("/api/auth/login", null, Map.of("username", s.username(), "password", "wrong-pass"));
        assertThat(r.status()).isEqualTo(401);
        assertThat(r.get("message").asString()).isEqualTo("账号或密码错误");
    }

    @Test
    void invalidRegistrationShowsChineseErrors() throws Exception {
        Resp r = post("/api/auth/register", null, Map.of("companyName", "", "creditCode", "123",
                "tenantType", "SUPPLIER", "contactName", "a", "contactPhone", "1", "username", "abcd",
                "password", "short"));
        assertThat(r.status()).isEqualTo(400);
        assertThat(r.get("details").toString()).contains("统一社会信用代码格式不正确", "密码长度为 8–64 位");
    }

    @Test
    void apiRequiresLogin() throws Exception {
        assertThat(get("/api/tenant", null).status()).isEqualTo(401);
    }

    @Test
    void ownerManagesAccountsWithinOwnTenantOnly() throws Exception {
        Session a = register("SERVICE_PROVIDER", "甲供应链");
        Session b = register("SERVICE_PROVIDER", "乙供应链");

        String opName = "op" + uniq();
        Resp created = post("/api/users", a.token(), Map.of("username", opName, "displayName", "操作员小李",
                "role", "OPERATOR", "password", "password123"));
        assertThat(created.status()).isEqualTo(201);
        long opId = created.id();

        // 操作员不能建账号
        String opToken = login(opName, "password123");
        Resp denied = post("/api/users", opToken, Map.of("username", "x" + uniq(), "displayName", "x",
                "role", "OPERATOR", "password", "password123"));
        assertThat(denied.status()).isEqualTo(403);

        // 乙企业看不到也改不了甲企业的账号
        assertThat(get("/api/users", b.token()).body().toString()).doesNotContain(opName);
        Resp cross = put("/api/users/" + opId, b.token(), Map.of("displayName", "黑", "role", "OWNER",
                "enabled", true));
        assertThat(cross.status()).isEqualTo(404);

        // 停用后旧凭证立即失效
        put("/api/users/" + opId, a.token(), Map.of("displayName", "操作员小李", "role", "OPERATOR",
                "enabled", false));
        assertThat(get("/api/tenant", opToken).status()).isEqualTo(401);
    }

    @Test
    void cannotRemoveLastOwner() throws Exception {
        Session a = register("SUPPLIER", "丙原料场");
        Resp r = put("/api/users/" + a.userId(), a.token(), Map.of("displayName", "张三", "role", "OPERATOR",
                "enabled", true));
        assertThat(r.status()).isEqualTo(400);
        assertThat(r.get("message").asString()).contains("至少需要保留一个启用的负责人");
    }

    @Test
    void platformAdminCanDisableTenant() throws Exception {
        Session s = register("SUPPLIER", "将被停用的企业");
        String admin = adminToken();

        assertThat(get("/api/platform/tenants", s.token()).status()).isEqualTo(403);

        Resp r = put("/api/platform/tenants/" + s.tenantId() + "/status", admin, Map.of("status", "DISABLED"));
        assertThat(r.status()).isEqualTo(200);
        assertThat(get("/api/tenant", s.token()).status()).isEqualTo(401);
        Resp login = post("/api/auth/login", null, Map.of("username", s.username(), "password", "password123"));
        assertThat(login.status()).isEqualTo(401);
        assertThat(login.get("message").asString()).contains("企业已被停用");
    }

    @Test
    void defaultPriceTemplateMatchesSpecAndQuotes() throws Exception {
        Session s = register("SERVICE_PROVIDER", "试算企业");
        Resp tpl = get("/api/price-template", s.token());
        assertThat(tpl.get("rule").get("tiers").size()).isEqualTo(6);
        assertThat(tpl.get("rule").get("moistureDiscountThreshold").decimalValue()).isEqualByComparingTo("46");

        Resp q = post("/api/price-template/quote", s.token(), Map.of("lhvKcal", 2500, "moisturePct", 47,
                "netTon", 30.5));
        assertThat(q.get("outcome").asString()).isEqualTo("PRICED");
        assertThat(q.get("unitPrice").decimalValue()).isEqualByComparingTo("54.00");
        assertThat(q.get("amount").decimalValue()).isEqualByComparingTo("1647.00");
    }

    @Test
    void adminRejectsInvalidTemplate() throws Exception {
        Resp r = put("/api/platform/price-template", adminToken(), Map.of("name", "坏模板", "rule",
                Map.of("tiers", java.util.List.of(Map.of("minKcal", 1000, "type", "PRICED")))));
        assertThat(r.status()).isEqualTo(400);
        assertThat(r.get("details").toString()).contains("第一个档位不能设下限");
    }
}
