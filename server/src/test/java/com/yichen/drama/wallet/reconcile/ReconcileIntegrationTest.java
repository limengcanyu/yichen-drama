package com.yichen.drama.wallet.reconcile;

import com.yichen.drama.wallet.reconcile.service.ReconcileService;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.test.context.ActiveProfiles;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 对账三方比对。用固定的历史业务日，避开真实数据；
 * BALANCE_MISMATCH 是全局扫描，所以断言只针对本用例造的用户，不断言全库为 0。
 */
@SpringBootTest
@ActiveProfiles("local")
@EnabledIfSystemProperty(named = "yc.it.db", matches = "true")
@DisplayName("P4-04 对账：订单 ↔ 流水 ↔ 余额")
class ReconcileIntegrationTest {

    private static final LocalDate DAY = LocalDate.of(2026, 1, 15);
    private static final long UID = 9803101L;
    private static final long UID2 = 9803102L;

    @Autowired
    private ReconcileService reconcileService;
    @Autowired
    private JdbcTemplate jdbc;

    @BeforeEach
    void seed() {
        clean();
        LocalDateTime at = DAY.atTime(10, 0);

        // 1) 已支付但没有流水 → ORDER_WITHOUT_COIN
        order("YC20260115000000000001", UID, 1200, at);

        // 2) 有流水没有订单 → COIN_WITHOUT_ORDER
        flow(UID, "YC20260115000000000002", 600, at);

        // 3) 订单 600 金币，流水只发 500 → AMOUNT_MISMATCH
        order("YC20260115000000000003", UID, 600, at);
        flow(UID, "YC20260115000000000003", 500, at);

        // 4) 账户余额 900，流水合计 1100 → BALANCE_MISMATCH
        jdbc.update("INSERT INTO coin_account (uid, balance, total_earned, total_spent) VALUES (?, 900, 900, 0)", UID);
        jdbc.update("INSERT INTO coin_account (uid, balance, total_earned, total_spent) VALUES (?, 700, 700, 0)", UID2);
        order("YC20260115000000000004", UID2, 700, at);
        flow(UID2, "YC20260115000000000004", 700, at);
    }

    @AfterEach
    void cleanup() {
        clean();
    }

    private void clean() {
        jdbc.update("DELETE FROM reconcile_diff WHERE biz_date = ?", DAY);
        jdbc.update("DELETE FROM reconcile_run WHERE biz_date = ?", DAY);
        jdbc.update("DELETE FROM recharge_order WHERE uid IN (?, ?)", UID, UID2);
        jdbc.update("DELETE FROM coin_flow WHERE uid IN (?, ?)", UID, UID2);
        jdbc.update("DELETE FROM coin_account WHERE uid IN (?, ?)", UID, UID2);
    }

    private void order(String orderNo, long uid, long coins, LocalDateTime paidAt) {
        jdbc.update("""
                INSERT INTO recharge_order (order_no, uid, package_id, coins, amount_cents, channel, status, paid_at)
                VALUES (?, ?, 1, ?, ?, 'MOCK', 1, ?)
                """, orderNo, uid, coins, coins, paidAt);
    }

    private void flow(long uid, String bizId, long amount, LocalDateTime at) {
        jdbc.update("""
                INSERT INTO coin_flow (uid, biz_type, biz_id, amount, balance_after, remark, created_at)
                VALUES (?, 'RECHARGE', ?, ?, ?, '充值', ?)
                """, uid, bizId, amount, amount, at);
    }

    private List<String> diffsOf(String refKey) {
        return jdbc.queryForList(
                "SELECT diff_type FROM reconcile_diff WHERE biz_date = ? AND ref_key = ?",
                String.class, DAY, refKey);
    }

    private int runCount() {
        Integer n = jdbc.queryForObject(
                "SELECT COUNT(*) FROM reconcile_run WHERE biz_date = ?", Integer.class, DAY);
        return n == null ? 0 : n;
    }

    @Test
    @DisplayName("四类差异都能抓到，expected/actual 正确")
    void catchesAllTypes() {
        ReconcileService.Summary summary = reconcileService.run(DAY);

        assertThat(diffsOf("YC20260115000000000001")).containsExactly("ORDER_WITHOUT_COIN");
        assertThat(diffsOf("YC20260115000000000002")).containsExactly("COIN_WITHOUT_ORDER");
        assertThat(diffsOf("YC20260115000000000003")).containsExactly("AMOUNT_MISMATCH");
        assertThat(diffsOf(String.valueOf(UID))).containsExactly("BALANCE_MISMATCH");

        assertThat(summary.diffs()).isEqualTo(4);
        assertThat(summary.orders()).isEqualTo(3);
        assertThat(summary.flows()).isEqualTo(3);
        assertThat(runCount()).isEqualTo(1);

        Long expected = jdbc.queryForObject(
                "SELECT expected FROM reconcile_diff WHERE biz_date = ? AND ref_key = ? AND diff_type = 'AMOUNT_MISMATCH'",
                Long.class, DAY, "YC20260115000000000003");
        Long actual = jdbc.queryForObject(
                "SELECT actual FROM reconcile_diff WHERE biz_date = ? AND ref_key = ? AND diff_type = 'AMOUNT_MISMATCH'",
                Long.class, DAY, "YC20260115000000000003");
        assertThat(expected).isEqualTo(600);
        assertThat(actual).isEqualTo(500);
    }

    @Test
    @DisplayName("重跑同一天差异不翻倍，运行记录仍只有一条")
    void rerunIsIdempotent() {
        reconcileService.run(DAY);
        reconcileService.run(DAY);

        Integer count = jdbc.queryForObject(
                "SELECT COUNT(*) FROM reconcile_diff WHERE biz_date = ?", Integer.class, DAY);
        assertThat(count).isEqualTo(4);
        assertThat(runCount()).isEqualTo(1);
    }

    @Test
    @DisplayName("账对平的用户不产生差异")
    void cleanUserHasNoDiff() {
        reconcileService.run(DAY);

        assertThat(diffsOf(String.valueOf(UID2))).isEmpty();
    }

    @Test
    @DisplayName("对账不改任何业务数据")
    void reconcileNeverWritesMoney() {
        reconcileService.run(DAY);

        Long balance = jdbc.queryForObject(
                "SELECT balance FROM coin_account WHERE uid = ?", Long.class, UID);
        Long flowSum = jdbc.queryForObject(
                "SELECT SUM(amount) FROM coin_flow WHERE uid = ?", Long.class, UID);
        assertThat(balance).isEqualTo(900);
        assertThat(flowSum).isEqualTo(1100);
    }
}