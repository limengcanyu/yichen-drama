package com.yichen.drama.common.observe;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.client.TestRestTemplate;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.test.context.ActiveProfiles;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 指标接口打到真库（默认不跑）：
 * ./mvnw test -Dyc.it.db=true -Dtest=SystemMetricsApiTest
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT, properties = {
        "yichen.drama.transcode.enabled=false",
        "yichen.drama.storage.auto-create-bucket=false"
})
@ActiveProfiles("local")
@EnabledIfSystemProperty(named = "yc.it.db", matches = "true")
class SystemMetricsApiTest {

    private static final String PATH = "/api/v1/system/metrics";

    @Autowired
    private TestRestTemplate http;

    private final ObjectMapper json = new ObjectMapper();

    @Test
    @DisplayName("不带密钥 403")
    void rejectsWithoutKey() {
        assertThat(http.getForEntity(PATH, String.class).getStatusCode()).isEqualTo(HttpStatus.FORBIDDEN);
    }

    @Test
    @DisplayName("密钥错误 403")
    void rejectsWrongKey() {
        ResponseEntity<String> resp = http.exchange(PATH, HttpMethod.GET,
                new HttpEntity<>(headers("wrong-key")), String.class);
        assertThat(resp.getStatusCode()).isEqualTo(HttpStatus.FORBIDDEN);
    }

    @Test
    @DisplayName("密钥正确返回快照，且上一次请求已被计入 httpTotal")
    void returnsSnapshot() throws Exception {
        // 先打两次，让过滤器的计数非零
        http.exchange(PATH, HttpMethod.GET, new HttpEntity<>(headers("dev-metrics-key")), String.class);
        ResponseEntity<String> resp = http.exchange(PATH, HttpMethod.GET,
                new HttpEntity<>(headers("dev-metrics-key")), String.class);

        assertThat(resp.getStatusCode()).isEqualTo(HttpStatus.OK);
        JsonNode data = json.readTree(resp.getBody()).path("data");
        assertThat(data.path("httpTotal").asLong()).isGreaterThanOrEqualTo(1);
        assertThat(data.path("httpWindowMinutes").asInt()).isEqualTo(10);
        assertThat(data.path("transcodeWindowMinutes").asInt()).isEqualTo(60);
        assertThat(data.path("alerts").isArray()).isTrue();
        assertThat(data.path("at").asText()).isNotBlank();
    }

    private HttpHeaders headers(String key) {
        HttpHeaders headers = new HttpHeaders();
        headers.set("X-Yc-Admin-Key", key);
        return headers;
    }
}