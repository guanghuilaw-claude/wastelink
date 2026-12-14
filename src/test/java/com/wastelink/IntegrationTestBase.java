package com.wastelink;


import java.nio.charset.StandardCharsets;
import java.util.Map;
import java.util.concurrent.ThreadLocalRandom;
import java.util.concurrent.atomic.AtomicLong;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.flyway.autoconfigure.FlywayMigrationStrategy;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.request.AbstractMockHttpServletRequestBuilder;
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * 集成测试基类：真实 PostgreSQL（wastelink_test 库），启动时清库重建。
 * 每个测试用随机企业和账号，互不干扰。
 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Import(IntegrationTestBase.CleanDb.class)
public abstract class IntegrationTestBase {

    private static final AtomicLong SEQ = new AtomicLong(System.nanoTime() % 1_000_000);

    @Autowired
    protected MockMvc mvc;

    protected final JsonMapper json = JsonMapper.builder().build();

    @TestConfiguration
    static class CleanDb {
        @Bean
        FlywayMigrationStrategy cleanMigrate() {
            return flyway -> {
                flyway.clean();
                flyway.migrate();
            };
        }
    }

    /** 一个已登录的企业账号。 */
    public record Session(String token, long tenantId, long userId, String username) {
    }

    public record Resp(int status, JsonNode body) {
        public JsonNode get(String field) {
            return body.get(field);
        }

        public long id() {
            return body.get("id").asLong();
        }
    }

    protected static String uniq() {
        return Long.toString(SEQ.incrementAndGet());
    }

    protected static String creditCode() {
        long n = ThreadLocalRandom.current().nextLong(1_000_000_000L, 9_999_999_999L);
        return "91440300" + n;
    }

    protected Session register(String type, String name) throws Exception {
        String username = "u" + uniq();
        Resp r = post("/api/auth/register", null, Map.of(
                "companyName", name,
                "creditCode", creditCode(),
                "tenantType", type,
                "contactName", "张三",
                "contactPhone", "13800000000",
                "username", username,
                "password", "password123"));
        if (r.status() != 201) {
            throw new IllegalStateException("注册失败: " + r.body());
        }
        JsonNode p = r.get("profile");
        return new Session(r.get("token").asString(), p.get("tenantId").asLong(), p.get("userId").asLong(), username);
    }

    protected String login(String username, String password) throws Exception {
        Resp r = post("/api/auth/login", null, Map.of("username", username, "password", password));
        if (r.status() != 200) {
            throw new IllegalStateException("登录失败: " + r.body());
        }
        return r.get("token").asString();
    }

    protected String adminToken() throws Exception {
        return login("admin", "admin-password-123");
    }

    protected Resp get(String url, String token) throws Exception {
        return exec(MockMvcRequestBuilders.get(url), token, null);
    }

    protected Resp post(String url, String token, Object body) throws Exception {
        return exec(MockMvcRequestBuilders.post(url), token, body);
    }

    protected Resp put(String url, String token, Object body) throws Exception {
        return exec(MockMvcRequestBuilders.put(url), token, body);
    }

    protected Resp exec(AbstractMockHttpServletRequestBuilder<?> req, String token, Object body) throws Exception {
        if (token != null) {
            req.header("Authorization", "Bearer " + token);
        }
        if (body != null) {
            req.contentType(MediaType.APPLICATION_JSON).content(json.writeValueAsString(body));
        }
        MvcResult res = mvc.perform(req).andReturn();
        String text = res.getResponse().getContentAsString(StandardCharsets.UTF_8);
        JsonNode node = text.isBlank() ? json.createObjectNode() : json.readTree(text);
        return new Resp(res.getResponse().getStatus(), node);
    }
}
