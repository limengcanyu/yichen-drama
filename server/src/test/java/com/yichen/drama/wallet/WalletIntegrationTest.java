package com.yichen.drama.wallet;

import com.fasterxml.jackson.databind.JsonNode;
import com.yichen.drama.auth.domain.JwtProvider;
import com.yichen.drama.media.play.service.PlayAccessService;
import com.yichen.drama.wallet.service.WalletService;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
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
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;

import java.util.Map;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.atomic.AtomicReference;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 金币与解锁联调：真库跑，加 -Dyc.it.db=true 才执行。
 * 用 97xx 段避开演示数据（9301-9303）与收藏测试（96xx）。
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
        properties = {"yichen.drama.transcode.enabled=false",
                "yichen.drama.storage.auto-create-bucket=false"})
@ActiveProfiles("local")
@EnabledIfSystemProperty(named = "yc.it.db", matches = "true")
class WalletIntegrationTest {

    private static final long DRAMA_ID = 9701L;
    private static final long UID = 9701001L;
    private static final int PAID_NO = 2;
    private static final int ANOTHER_PAID_NO = 3;

    @Autowired
    private TestRestTemplate http;
    @Autowired
    private JdbcTemplate jdbc;
    @Autowired
    private JwtProvider jwtProvider;
    @Autowired
    private WalletService walletService;
    @Autowired
    private PlayAccessService playAccessService;

    private String token;

    @BeforeEach
    void seed() {
        clean();
        jdbc.update("""
                INSERT INTO drama (id, category_id, title, slug, total_episodes, heat, status, created_at, updated_at)
                VALUES (?, 1, '金币联调剧', 'coin-it', 3, 10, 1, NOW(), NOW())
                """, DRAMA_ID);
        jdbc.update("""
                INSERT INTO episode (drama_id, no, title, duration_sec, free, coin_price, status, created_at, updated_at)
                VALUES (?, 1, '第1集', 60, 1, 0, 1, NOW(), NOW())
                """, DRAMA_ID);
        jdbc.update("""
                INSERT INTO episode (drama_id, no, title, duration_sec, free, coin_price, status, created_at, updated_at)
                VALUES (?, 2, '第2集', 60, 0, 30, 1, NOW(), NOW())
                """, DRAMA_ID);
        jdbc.update("""
                INSERT INTO episode (drama_id, no, title, duration_sec, free, coin_price, status, created_at, updated_at)
                VALUES (?, 3, '第3集', 60, 0, 30, 1, NOW(), NOW())
                """, DRAMA_ID);
        jdbc.update("INSERT INTO app_user (id, phone, nickname, status) VALUES (?, '13900009701', '金币用户', 1)",
                UID);
        jdbc.update("""
                INSERT INTO coin_account (uid, balance, total_earned, total_spent, version, created_at, updated_at)
                VALUES (?, 60, 60, 0, 0, NOW(), NOW())
                """, UID);
        jdbc.update("""
                INSERT INTO coin_flow (uid, biz_type, biz_id, amount, balance_after, remark, created_at)
                VALUES (?, 'REGISTER_GIFT', ?, 60, 60, '新人见面礼', NOW())
                """, UID, String.valueOf(UID));
        token = jwtProvider.issueAccess(UID).value();
    }

    @AfterEach
    void cleanup() {
        clean();
        jdbc.update("DELETE FROM app_user WHERE id = ?", UID);
    }

    private void clean() {
        jdbc.update("DELETE FROM unlock_record WHERE uid = ?", UID);
        jdbc.update("DELETE FROM coin_flow WHERE uid = ?", UID);
        jdbc.update("DELETE FROM coin_account WHERE uid = ?", UID);
        jdbc.update("DELETE FROM episode WHERE drama_id = ?", DRAMA_ID);
        jdbc.update("DELETE FROM drama WHERE id = ?", DRAMA_ID);
    }

    @Test
    @DisplayName("注册赠币只发一次，重复调用不叠加")
    void registerGiftIsIdempotent() {
        jdbc.update("DELETE FROM coin_flow WHERE uid = ?", UID);
        jdbc.update("UPDATE coin_account SET balance = 0, total_earned = 0 WHERE uid = ?", UID);

        assertThat(walletService.grantRegisterGift(UID)).isTrue();
        assertThat(walletService.grantRegisterGift(UID)).isFalse();

        assertThat(balance()).isEqualTo(60);
        assertThat(jdbc.queryForObject(
                "SELECT COUNT(*) FROM coin_flow WHERE uid = ? AND biz_type = 'REGISTER_GIFT'",
                Integer.class, UID)).isEqualTo(1);
    }

    @Test
    @DisplayName("解锁付费集扣一次币，再点一次不重复扣")
    void unlockPaidEpisode() {
        JsonNode first = unlock(PAID_NO, HttpStatus.OK);
        assertThat(first.path("unlocked").asBoolean()).isTrue();
        assertThat(first.path("alreadyUnlocked").asBoolean()).isFalse();
        assertThat(first.path("cost").asLong()).isEqualTo(30);
        assertThat(first.path("balance").asLong()).isEqualTo(30);

        JsonNode again = unlock(PAID_NO, HttpStatus.OK);
        assertThat(again.path("alreadyUnlocked").asBoolean()).isTrue();
        assertThat(again.path("cost").asLong()).isZero();
        assertThat(again.path("balance").asLong()).isEqualTo(30);

        assertThat(balance()).isEqualTo(30);
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM unlock_record WHERE uid = ?",
                Integer.class, UID)).isEqualTo(1);
        assertThat(jdbc.queryForObject(
                "SELECT amount FROM coin_flow WHERE uid = ? AND biz_type = 'EPISODE_UNLOCK'",
                Long.class, UID)).isEqualTo(-30L);
    }

    @Test
    @DisplayName("免费集解锁不扣币，也不写解锁记录")
    void freeEpisodeUnlock() {
        JsonNode body = unlock(1, HttpStatus.OK);
        assertThat(body.path("unlocked").asBoolean()).isTrue();
        assertThat(body.path("alreadyUnlocked").asBoolean()).isTrue();
        assertThat(body.path("cost").asLong()).isZero();
        assertThat(balance()).isEqualTo(60);
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM unlock_record WHERE uid = ?",
                Integer.class, UID)).isZero();
    }

    @Test
    @DisplayName("余额不足报 40001，且不留解锁记录与流水")
    void insufficientBalance() {
        jdbc.update("UPDATE coin_account SET balance = 10 WHERE uid = ?", UID);

        JsonNode body = unlock(PAID_NO, HttpStatus.BAD_REQUEST);
        assertThat(body.path("code").asInt()).isEqualTo(40001);
        assertThat(balance()).isEqualTo(10);
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM unlock_record WHERE uid = ?",
                Integer.class, UID)).isZero();
        assertThat(jdbc.queryForObject(
                "SELECT COUNT(*) FROM coin_flow WHERE uid = ? AND biz_type = 'EPISODE_UNLOCK'",
                Integer.class, UID)).isZero();
    }

    @Test
    @DisplayName("并发解锁同一集只扣一次，两笔都返回已解锁")
    void concurrentUnlockChargesOnce() throws Exception {
        CountDownLatch start = new CountDownLatch(1);
        AtomicReference<Throwable> error = new AtomicReference<>();
        Thread[] threads = new Thread[2];
        for (int i = 0; i < threads.length; i++) {
            threads[i] = new Thread(() -> {
                try {
                    start.await();
                    unlock(PAID_NO, HttpStatus.OK);
                } catch (Throwable t) {
                    error.set(t);
                }
            });
            threads[i].start();
        }
        start.countDown();
        for (Thread t : threads) {
            t.join(10_000);
        }

        assertThat(error.get()).isNull();
        assertThat(balance()).isEqualTo(30);
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM unlock_record WHERE uid = ?",
                Integer.class, UID)).isEqualTo(1);
        assertThat(jdbc.queryForObject(
                "SELECT COUNT(*) FROM coin_flow WHERE uid = ? AND biz_type = 'EPISODE_UNLOCK'",
                Integer.class, UID)).isEqualTo(1);
    }

    @Test
    @DisplayName("解锁后播放判定放行，详情页该集不再显示锁")
    void accessAfterUnlock() {
        unlock(PAID_NO, HttpStatus.OK);

        assertThat(playAccessService.check(DRAMA_ID, PAID_NO, UID).unlocked()).isTrue();
        assertThat(playAccessService.check(DRAMA_ID, ANOTHER_PAID_NO, UID).unlocked()).isFalse();
        assertThat(playAccessService.check(DRAMA_ID, PAID_NO, null).unlocked()).isFalse();

        JsonNode episodes = get("/api/v1/content/dramas/" + DRAMA_ID, token, HttpStatus.OK)
                .path("data").path("episodes");
        for (JsonNode ep : episodes) {
            boolean shouldLock = ep.path("no").asInt() == ANOTHER_PAID_NO;
            assertThat(ep.path("locked").asBoolean()).isEqualTo(shouldLock);
        }
    }

    @Test
    @DisplayName("账户与流水接口：余额、累计值与倒序流水")
    void accountAndFlows() {
        unlock(PAID_NO, HttpStatus.OK);

        JsonNode account = get("/api/v1/wallet/account", token, HttpStatus.OK).path("data");
        assertThat(account.path("balance").asLong()).isEqualTo(30);
        assertThat(account.path("totalEarned").asLong()).isEqualTo(60);
        assertThat(account.path("totalSpent").asLong()).isEqualTo(30);

        JsonNode flows = get("/api/v1/wallet/flows?page=1&size=20", token, HttpStatus.OK).path("data");
        assertThat(flows.path("total").asLong()).isEqualTo(2);
        assertThat(flows.path("list").get(0).path("bizType").asText()).isEqualTo("EPISODE_UNLOCK");
        assertThat(flows.path("list").get(1).path("bizType").asText()).isEqualTo("REGISTER_GIFT");
    }

    @Test
    @DisplayName("剧不存在、集不存在分别报 30001、30003")
    void unlockValidatesTarget() {
        ResponseEntity<JsonNode> noDrama = post("/api/v1/wallet/unlock", token,
                Map.of("dramaId", 9799L, "episodeNo", 1));
        assertThat(noDrama.getStatusCode()).isEqualTo(HttpStatus.NOT_FOUND);
        assertThat(noDrama.getBody().path("code").asInt()).isEqualTo(30001);

        ResponseEntity<JsonNode> noEpisode = post("/api/v1/wallet/unlock", token,
                Map.of("dramaId", DRAMA_ID, "episodeNo", 9));
        assertThat(noEpisode.getStatusCode()).isEqualTo(HttpStatus.NOT_FOUND);
        assertThat(noEpisode.getBody().path("code").asInt()).isEqualTo(30003);
    }

    @Test
    @DisplayName("未登录访问金币接口一律 401")
    void anonymousRejected() {
        assertThat(get("/api/v1/wallet/account", null, HttpStatus.UNAUTHORIZED)
                .path("code").asInt()).isEqualTo(20001);
        assertThat(get("/api/v1/wallet/flows", null, HttpStatus.UNAUTHORIZED)
                .path("code").asInt()).isEqualTo(20001);
        assertThat(post("/api/v1/wallet/unlock", null, Map.of("dramaId", DRAMA_ID, "episodeNo", 2))
                .getStatusCode()).isEqualTo(HttpStatus.UNAUTHORIZED);
    }

    private long balance() {
        Long balance = jdbc.queryForObject("SELECT balance FROM coin_account WHERE uid = ?",
                Long.class, UID);
        return balance == null ? -1 : balance;
    }

    private JsonNode unlock(int episodeNo, HttpStatus expect) {
        ResponseEntity<JsonNode> resp = post("/api/v1/wallet/unlock", token,
                Map.of("dramaId", DRAMA_ID, "episodeNo", episodeNo));
        assertThat(resp.getStatusCode()).isEqualTo(expect);
        JsonNode body = resp.getBody();
        return expect.is2xxSuccessful() ? body.path("data") : body;
    }

    private ResponseEntity<JsonNode> post(String path, String bearer, Map<String, ?> body) {
        HttpHeaders headers = new HttpHeaders();
        headers.setContentType(MediaType.APPLICATION_JSON);
        if (bearer != null) {
            headers.setBearerAuth(bearer);
        }
        return http.exchange(path, HttpMethod.POST, new HttpEntity<>(body, headers), JsonNode.class);
    }

    private JsonNode get(String path, String bearer, HttpStatus expect) {
        HttpHeaders headers = new HttpHeaders();
        if (bearer != null) {
            headers.setBearerAuth(bearer);
        }
        ResponseEntity<JsonNode> resp = http.exchange(path, HttpMethod.GET,
                new HttpEntity<>(headers), JsonNode.class);
        assertThat(resp.getStatusCode()).isEqualTo(expect);
        return resp.getBody();
    }
}
