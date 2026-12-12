package com.yichen.drama.common.observe;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.yichen.drama.media.domain.TranscodeStatus;
import com.yichen.drama.media.entity.TranscodeTaskEntity;
import com.yichen.drama.media.mapper.TranscodeTaskMapper;
import com.yichen.drama.wallet.reconcile.entity.ReconcileRunEntity;
import com.yichen.drama.wallet.reconcile.mapper.ReconcileRunMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import java.time.Instant;
import java.time.LocalDateTime;

/**
 * 汇总当前系统状态。查库失败不让接口崩：指标接口挂掉比指标不准更糟，所以各段独立 try。
 */
@Service
public class SystemMetricsService {

    private static final Logger log = LoggerFactory.getLogger(SystemMetricsService.class);

    private final RequestStats requestStats;
    private final TranscodeTaskMapper transcodeTaskMapper;
    private final ReconcileRunMapper reconcileRunMapper;
    private final ObserveProperties props;

    public SystemMetricsService(RequestStats requestStats,
                                TranscodeTaskMapper transcodeTaskMapper,
                                ReconcileRunMapper reconcileRunMapper,
                                ObserveProperties props) {
        this.requestStats = requestStats;
        this.transcodeTaskMapper = transcodeTaskMapper;
        this.reconcileRunMapper = reconcileRunMapper;
        this.props = props;
    }

    public MetricsSnapshot snapshot() {
        RequestStats.Snapshot http = requestStats.window(props.getHttpWindowMinutes());

        long transcodeTotal = 0;
        long transcodeFailed = 0;
        LocalDateTime from = LocalDateTime.now().minusMinutes(props.getTranscodeWindowMinutes());
        try {
            transcodeTotal = transcodeTaskMapper.selectCount(new LambdaQueryWrapper<TranscodeTaskEntity>()
                    .ge(TranscodeTaskEntity::getCreatedAt, from));
            transcodeFailed = transcodeTaskMapper.selectCount(new LambdaQueryWrapper<TranscodeTaskEntity>()
                    .ge(TranscodeTaskEntity::getCreatedAt, from)
                    .eq(TranscodeTaskEntity::getStatus, TranscodeStatus.FAILED.code()));
        } catch (RuntimeException e) {
            log.warn("collect transcode metrics failed: {}", e.toString());
        }

        Integer diffs = null;
        java.time.LocalDate bizDate = null;
        try {
            ReconcileRunEntity last = reconcileRunMapper.selectOne(new LambdaQueryWrapper<ReconcileRunEntity>()
                    .orderByDesc(ReconcileRunEntity::getBizDate)
                    .last("limit 1"));
            if (last != null) {
                diffs = last.getDiffs();
                bizDate = last.getBizDate();
            }
        } catch (RuntimeException e) {
            log.warn("collect reconcile metrics failed: {}", e.toString());
        }

        return new MetricsSnapshot(http.total(), http.errors(), http.slow(), props.getHttpWindowMinutes(),
                transcodeTotal, transcodeFailed, props.getTranscodeWindowMinutes(),
                diffs, bizDate, Instant.now());
    }
}