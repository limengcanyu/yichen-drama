package com.yichen.drama.wallet.reconcile.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.yichen.drama.wallet.reconcile.domain.ReconcileType;
import com.yichen.drama.wallet.reconcile.entity.ReconcileRunEntity;
import com.yichen.drama.wallet.reconcile.mapper.ReconcileRunMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;

/**
 * 三方对账：订单 ↔ 充值流水 ↔ 账户余额。
 * 只读业务表，写入仅限 reconcile_run / reconcile_diff；发现差异不改钱，
 * 补偿必须人工确认后走一笔新的补偿流水（docs/06 第五节）。
 */
@Service
public class ReconcileService {

    private static final Logger log = LoggerFactory.getLogger(ReconcileService.class);

    private static final String UPSERT_DIFF = """
            INSERT INTO reconcile_diff (biz_date, diff_type, ref_key, uid, expected, actual, detail)
            VALUES (?, ?, ?, ?, ?, ?, ?)
            ON DUPLICATE KEY UPDATE uid = VALUES(uid), expected = VALUES(expected),
                                    actual = VALUES(actual), detail = VALUES(detail),
                                    updated_at = CURRENT_TIMESTAMP(3)
            """;

    private final JdbcTemplate jdbc;
    private final ReconcileRunMapper runMapper;

    public ReconcileService(JdbcTemplate jdbc, ReconcileRunMapper runMapper) {
        this.jdbc = jdbc;
        this.runMapper = runMapper;
    }

    /** 对账摘要，给日志与运维接口用。 */
    public record Summary(LocalDate bizDate, int orders, int flows, int accounts, int diffs) {
    }

    /** 对指定业务日跑一次；重跑同一天差异不会翻倍。 */
    public Summary run(LocalDate bizDate) {
        LocalDateTime from = bizDate.atStartOfDay();
        LocalDateTime to = from.plusDays(1);
        ReconcileRunEntity run = new ReconcileRunEntity();
        run.setBizDate(bizDate);
        run.setStartedAt(LocalDateTime.now());
        run.setOrdersChecked(0);
        run.setFlowsChecked(0);
        run.setAccountsChecked(0);
        run.setDiffs(0);
        int before = countDiffs(bizDate);

        int orders = count("""
                SELECT COUNT(*) FROM recharge_order
                WHERE status = 1 AND paid_at >= ? AND paid_at < ?
                """, from, to);
        int flows = count("""
                SELECT COUNT(*) FROM coin_flow
                WHERE biz_type = 'RECHARGE' AND created_at >= ? AND created_at < ?
                """, from, to);
        int accounts = count("SELECT COUNT(*) FROM coin_account");

        int found = 0;
        found += checkOrderWithoutCoin(bizDate, from, to);
        found += checkCoinWithoutOrder(bizDate, from, to);
        found += checkAmountMismatch(bizDate, from, to);
        found += checkBalanceMismatch(bizDate);

        int diffs = countDiffs(bizDate);
        run.setFinishedAt(LocalDateTime.now());
        run.setOrdersChecked(orders);
        run.setFlowsChecked(flows);
        run.setAccountsChecked(accounts);
        run.setDiffs(diffs);
        saveRun(run);
        log.info("reconcile date={} orders={} flows={} accounts={} newDiffs={} totalDiffs={} before={}",
                bizDate, orders, flows, accounts, found, diffs, before);
        return new Summary(bizDate, orders, flows, accounts, diffs);
    }

    private int checkOrderWithoutCoin(LocalDate day, LocalDateTime from, LocalDateTime to) {
        List<Diff> list = jdbc.query("""
                        SELECT o.order_no, o.uid, o.coins
                        FROM recharge_order o
                        LEFT JOIN coin_flow f ON f.biz_type = 'RECHARGE' AND f.biz_id = o.order_no
                        WHERE o.status = 1 AND o.paid_at >= ? AND o.paid_at < ? AND f.id IS NULL
                        """,
                (rs, i) -> new Diff(ReconcileType.ORDER_WITHOUT_COIN, rs.getString(1), rs.getLong(2),
                        rs.getLong(3), 0L, "订单已支付 " + rs.getLong(3) + " 金币但无充值流水"),
                from, to);
        return saveAll(day, list);
    }

    private int checkCoinWithoutOrder(LocalDate day, LocalDateTime from, LocalDateTime to) {
        List<Diff> list = jdbc.query("""
                        SELECT f.biz_id, f.uid, f.amount, o.status
                        FROM coin_flow f
                        LEFT JOIN recharge_order o ON o.order_no = f.biz_id
                        WHERE f.biz_type = 'RECHARGE' AND f.created_at >= ? AND f.created_at < ?
                          AND (o.id IS NULL OR o.status <> 1)
                        """,
                (rs, i) -> {
                    int orderStatus = rs.getInt(4);
                    String detail = rs.wasNull()
                            ? "充电流水无对应订单"
                            : "订单状态为 " + orderStatus + " 但已发币 " + rs.getLong(3) + " 金币";
                    return new Diff(ReconcileType.COIN_WITHOUT_ORDER, rs.getString(1), rs.getLong(2),
                            0L, rs.getLong(3), detail);
                },
                from, to);
        return saveAll(day, list);
    }

    private int checkAmountMismatch(LocalDate day, LocalDateTime from, LocalDateTime to) {
        List<Diff> list = jdbc.query("""
                        SELECT o.order_no, o.uid, o.coins, f.amount
                        FROM recharge_order o
                        JOIN coin_flow f ON f.biz_type = 'RECHARGE' AND f.biz_id = o.order_no
                        WHERE o.status = 1 AND o.paid_at >= ? AND o.paid_at < ? AND f.amount <> o.coins
                        """,
                (rs, i) -> new Diff(ReconcileType.AMOUNT_MISMATCH, rs.getString(1), rs.getLong(2),
                        rs.getLong(3), rs.getLong(4),
                        "订单 " + rs.getLong(3) + " 金币，流水 " + rs.getLong(4) + " 金币"),
                from, to);
        return saveAll(day, list);
    }

    private int checkBalanceMismatch(LocalDate day) {
        List<Diff> list = jdbc.query("""
                        SELECT a.uid, a.balance, COALESCE(SUM(f.amount), 0) AS flow_sum
                        FROM coin_account a
                        LEFT JOIN coin_flow f ON f.uid = a.uid
                        GROUP BY a.uid, a.balance
                        HAVING a.balance <> COALESCE(SUM(f.amount), 0)
                        """,
                (rs, i) -> new Diff(ReconcileType.BALANCE_MISMATCH, String.valueOf(rs.getLong(1)),
                        rs.getLong(1), rs.getLong(3), rs.getLong(2),
                        "流水合计 " + rs.getLong(3) + "，账户余额 " + rs.getLong(2)));
        return saveAll(day, list);
    }

    private void saveRun(ReconcileRunEntity run) {
        ReconcileRunEntity existing = runMapper.selectOne(
                new LambdaQueryWrapper<ReconcileRunEntity>()
                        .eq(ReconcileRunEntity::getBizDate, run.getBizDate()));
        if (existing == null) {
            runMapper.insert(run);
            return;
        }
        existing.setOrdersChecked(run.getOrdersChecked());
        existing.setFlowsChecked(run.getFlowsChecked());
        existing.setAccountsChecked(run.getAccountsChecked());
        existing.setDiffs(run.getDiffs());
        existing.setStartedAt(run.getStartedAt());
        existing.setFinishedAt(run.getFinishedAt());
        runMapper.updateById(existing);
    }

    private int saveAll(LocalDate day, List<Diff> diffs) {
        for (Diff diff : diffs) {
            jdbc.update(UPSERT_DIFF, day, diff.type().name(), diff.refKey(), diff.uid(),
                    diff.expected(), diff.actual(), diff.detail());
        }
        return diffs.size();
    }

    private int count(String sql, Object... args) {
        Integer value = jdbc.queryForObject(sql, Integer.class, args);
        return value == null ? 0 : value;
    }

    private int countDiffs(LocalDate day) {
        Integer value = jdbc.queryForObject(
                "SELECT COUNT(*) FROM reconcile_diff WHERE biz_date = ?", Integer.class, day);
        return value == null ? 0 : value;
    }

    private record Diff(ReconcileType type, String refKey, Long uid,
                        Long expected, Long actual, String detail) {
    }
}