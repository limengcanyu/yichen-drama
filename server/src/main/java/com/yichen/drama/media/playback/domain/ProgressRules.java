package com.yichen.drama.media.playback.domain;

/**
 * 进度合并规则。纯函数，便于把「只前进不后退」「看完不回退」这两条口径测死。
 * 放在这里而不是 service 里，是因为前端也有同样的判断（本地先乐观更新），
 * 两边口径必须能对照着看。
 */
public final class ProgressRules {

    /** 看完的阈值：90%，与 docs/06 的完播口径一致。 */
    private static final double FINISH_RATIO = 0.90;

    private ProgressRules() {
    }

    public record Merged(int positionSec, boolean finished) {
    }

    /**
     * @param oldPosition 已存位置，没有记录传 0
     * @param oldFinished 已存完成标记
     * @param newPosition 本次上报位置（秒）
     * @param durationSec 本次上报的时长，<=0 表示未知
     */
    public static Merged merge(int oldPosition, boolean oldFinished, int newPosition, int durationSec) {
        int duration = Math.max(durationSec, 0);
        int incoming = clamp(newPosition, duration);

        // 只前进：回看、重复、乱序上报都不能把进度改小
        int position = Math.max(oldPosition, incoming);

        boolean finished = oldFinished || isFinished(position, duration);

        return new Merged(position, finished);
    }

    /** 单次判定：这次看到的比例是否已到完播线（明细用它记「本场是否看完」） */
    public static boolean isFinished(int positionSec, int durationSec) {
        int duration = Math.max(durationSec, 0);
        int position = clamp(positionSec, duration);
        return duration > 0 && position >= duration * FINISH_RATIO;
    }

    /** 看完的记录从头播，否则从上次位置继续。 */
    public static int resumeAt(int positionSec, int durationSec, boolean finished) {
        if (finished) {
            return 0;
        }
        int duration = Math.max(durationSec, 0);
        if (duration > 0 && positionSec >= duration * FINISH_RATIO) {
            return 0;
        }
        return Math.max(positionSec, 0);
    }

    private static int clamp(int position, int duration) {
        int value = Math.max(position, 0);
        if (duration > 0) {
            value = Math.min(value, duration);
        }
        return value;
    }
}