package com.yichen.drama.media.playback.domain;

import java.time.YearMonth;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 分区名与分区维护规则，纯函数，便于单测。
 * 分区名固定 pYYYYMM（如 p202612），pmax 为兜底分区。
 */
public final class PlayLogPartitionRules {

    public static final String PMAX = "pmax";
    private static final Pattern NAMED = Pattern.compile("^p(\\d{4})(\\d{2})$");

    private PlayLogPartitionRules() {
    }

    public static String name(YearMonth month) {
        return String.format("p%04d%02d", month.getYear(), month.getMonthValue());
    }

    /** RANGE COLUMNS 的上界：该月下一个月 1 号 0 点 */
    public static String upperBound(YearMonth month) {
        return month.plusMonths(1).atDay(1) + " 00:00:00.000";
    }

    /** 解析分区名；pmax 与非法名返回 null */
    public static YearMonth parse(String partitionName) {
        if (partitionName == null) {
            return null;
        }
        Matcher m = NAMED.matcher(partitionName);
        if (!m.matches()) {
            return null;
        }
        int month = Integer.parseInt(m.group(2));
        if (month < 1 || month > 12) {
            return null;
        }
        return YearMonth.of(Integer.parseInt(m.group(1)), month);
    }

    /** 本月到未来 aheadMonths 个月里，缺哪些分区（按时间升序，插入时要用这个顺序） */
    public static List<YearMonth> missingAhead(Set<String> existing, YearMonth current, int aheadMonths) {
        List<YearMonth> missing = new ArrayList<>();
        for (int i = 0; i <= aheadMonths; i++) {
            YearMonth month = current.plusMonths(i);
            if (!existing.contains(name(month))) {
                missing.add(month);
            }
        }
        return missing;
    }

    /** 分区健康快照：三个条件分别对应「结构坏了」「数据已漏」「未来要漏」。 */
    public record Health(boolean healthy, boolean pmaxPresent, boolean pmaxHasData,
                         List<YearMonth> missing) {
    }

    /**
     * 健康判定。pmax 缺失说明兜底结构被破坏；pmax 有数据说明已经有行漏进来了；
     * missing 非空说明未来某个月开始会漏——三种都要报，不能只报一种。
     */
    public static Health health(Set<String> existing, YearMonth current, int aheadMonths,
                                boolean pmaxHasData) {
        List<YearMonth> missing = missingAhead(existing, current, aheadMonths);
        boolean pmaxPresent = existing.contains(PMAX);
        boolean healthy = pmaxPresent && !pmaxHasData && missing.isEmpty();
        return new Health(healthy, pmaxPresent, pmaxHasData, missing);
    }

    /**
     * 可以整块删掉的分区：整月都早于「当前月往前 retentionMonths 个月」的 1 号。
     * 也就是保留「N 个月历史 + 当月」。例如当前 2026-12、保留 6 个月，cutoff 是 2026-06-01，
     * p202605 可以删，p202606 不行。
     */
    public static List<String> expired(Set<String> existing, YearMonth current, int retentionMonths) {
        String cutoff = current.minusMonths(retentionMonths).atDay(1).toString();
        List<String> droppable = new ArrayList<>();
        for (String name : existing) {
            YearMonth month = parse(name);
            if (month == null) {
                continue;
            }
            if (upperBound(month).compareTo(cutoff + " 00:00:00.000") <= 0) {
                droppable.add(name);
            }
        }
        droppable.sort(String::compareTo);
        return droppable;
    }
}