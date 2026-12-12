package com.yichen.drama.insight.admin.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.yichen.drama.auth.domain.PhoneNumbers;
import com.yichen.drama.common.api.PageResult;
import com.yichen.drama.common.error.BizException;
import com.yichen.drama.common.error.ErrorCode;
import com.yichen.drama.content.entity.DramaEntity;
import com.yichen.drama.content.mapper.DramaMapper;
import com.yichen.drama.insight.admin.api.AdminPlayLogResp;
import com.yichen.drama.insight.admin.domain.PlayLogQueryRules;
import com.yichen.drama.media.playback.entity.PlayLogEntity;
import com.yichen.drama.media.playback.mapper.PlayLogMapper;
import com.yichen.drama.user.entity.AppUserEntity;
import com.yichen.drama.user.mapper.AppUserMapper;
import org.springframework.stereotype.Service;

import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * 后台播放明细查询与导出。只读，不改任何数据。
 * 日期范围是硬约束：分区表不带 started_at 条件会扫全部分区。
 */
@Service
public class AdminPlayLogQueryService {

    private static final ZoneId ZONE = ZoneId.of("Asia/Shanghai");
    private static final int MAX_SIZE = 100;
    private static final DateTimeFormatter STAMP = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");
    /** 导出时一次性取回的最大行数，比上限多一点用于判断「是否超限」 */
    private static final int EXPORT_PROBE = PlayLogQueryRules.MAX_EXPORT_ROWS + 1;

    private final PlayLogMapper playLogMapper;
    private final DramaMapper dramaMapper;
    private final AppUserMapper userMapper;

    public AdminPlayLogQueryService(PlayLogMapper playLogMapper, DramaMapper dramaMapper,
                                    AppUserMapper userMapper) {
        this.playLogMapper = playLogMapper;
        this.dramaMapper = dramaMapper;
        this.userMapper = userMapper;
    }

    /** 导出结果：内容与下载文件名。 */
    public record ExportFile(byte[] body, String filename) {
    }

    public PageResult<AdminPlayLogResp> list(Long dramaId, Long uid, Integer finished,
                                             LocalDate dateFrom, LocalDate dateTo, int page, int size) {
        PlayLogQueryRules.requireRange(dateFrom, dateTo);
        if (page < 1 || size < 1 || size > MAX_SIZE) {
            throw new BizException(ErrorCode.PARAM_INVALID);
        }
        Page<PlayLogEntity> result = playLogMapper.selectPage(new Page<>(page, size),
                query(dramaId, uid, finished, dateFrom, dateTo));
        List<PlayLogEntity> rows = result.getRecords();
        Map<Long, String> titles = dramaTitles(rows.stream().map(PlayLogEntity::getDramaId).toList());
        Map<Long, String> phones = phones(rows.stream().map(PlayLogEntity::getUid).toList());
        List<AdminPlayLogResp> list = rows.stream()
                .map(row -> toResp(row, titles, phones))
                .toList();
        return PageResult.of(list, result.getTotal(), page, size);
    }

    public ExportFile export(Long dramaId, Long uid, Integer finished,
                             LocalDate dateFrom, LocalDate dateTo) {
        PlayLogQueryRules.requireRange(dateFrom, dateTo);
        // 先多取一行用于判断超限，不直接按 1 万截断：宁可报错也不给半份文件
        Page<PlayLogEntity> probe = playLogMapper.selectPage(new Page<>(1, EXPORT_PROBE, false),
                query(dramaId, uid, finished, dateFrom, dateTo));
        List<PlayLogEntity> rows = probe.getRecords();
        PlayLogQueryRules.requireExportable(rows.size());

        Map<Long, String> titles = dramaTitles(rows.stream().map(PlayLogEntity::getDramaId).toList());
        Map<Long, String> phones = phones(rows.stream().map(PlayLogEntity::getUid).toList());
        StringBuilder csv = new StringBuilder("\uFEFF");
        csv.append("会话ID,用户ID,手机号,剧名,集号,开始时间,最近上报,最远位置(秒),时长(秒),完播\r\n");
        for (PlayLogEntity row : rows) {
            csv.append(row.getId()).append(',')
                    .append(row.getUid()).append(',')
                    .append(cell(phones.getOrDefault(row.getUid(), ""))).append(',')
                    .append(cell(titles.getOrDefault(row.getDramaId(), "已删除剧 #" + row.getDramaId()))).append(',')
                    .append(row.getEpisodeNo()).append(',')
                    .append(stamp(row.getStartedAt())).append(',')
                    .append(stamp(row.getLastAt())).append(',')
                    .append(nz(row.getMaxPositionSec())).append(',')
                    .append(nz(row.getDurationSec())).append(',')
                    .append(nz(row.getFinished()) == 1 ? "是" : "否")
                    .append("\r\n");
        }
        String filename = "play-logs-" + dateFrom + "_" + dateTo + ".csv";
        return new ExportFile(csv.toString().getBytes(StandardCharsets.UTF_8), filename);
    }

    private LambdaQueryWrapper<PlayLogEntity> query(Long dramaId, Long uid, Integer finished,
                                                    LocalDate dateFrom, LocalDate dateTo) {
        LambdaQueryWrapper<PlayLogEntity> query = new LambdaQueryWrapper<>();
        if (dramaId != null) {
            query.eq(PlayLogEntity::getDramaId, dramaId);
        }
        if (uid != null) {
            query.eq(PlayLogEntity::getUid, uid);
        }
        if (finished != null) {
            query.eq(PlayLogEntity::getFinished, finished == 1 ? 1 : 0);
        }
        // 左闭右开：结束日当天的记录要算进来
        query.ge(PlayLogEntity::getStartedAt, dateFrom.atStartOfDay())
                .lt(PlayLogEntity::getStartedAt, dateTo.plusDays(1).atStartOfDay());
        query.orderByDesc(PlayLogEntity::getStartedAt).orderByDesc(PlayLogEntity::getId);
        return query;
    }

    private AdminPlayLogResp toResp(PlayLogEntity row, Map<Long, String> titles, Map<Long, String> phones) {
        return new AdminPlayLogResp(
                row.getId(),
                row.getUid(),
                phones.get(row.getUid()),
                row.getDramaId(),
                titles.getOrDefault(row.getDramaId(), "已删除剧 #" + row.getDramaId()),
                nz(row.getEpisodeNo()),
                millis(row.getStartedAt()),
                millis(row.getLastAt()),
                nz(row.getMaxPositionSec()),
                nz(row.getDurationSec()),
                nz(row.getFinished()) == 1);
    }

    private Map<Long, String> dramaTitles(Collection<Long> ids) {
        Set<Long> unique = ids.stream().filter(Objects::nonNull).collect(Collectors.toSet());
        if (unique.isEmpty()) {
            return Map.of();
        }
        return dramaMapper.selectBatchIds(unique).stream()
                .collect(Collectors.toMap(DramaEntity::getId, DramaEntity::getTitle, (a, b) -> a));
    }

    /** 已注销用户查不到（逻辑删过滤），返回空串，由前端显示占位。 */
    private Map<Long, String> phones(Collection<Long> uids) {
        Set<Long> unique = uids.stream().filter(Objects::nonNull).collect(Collectors.toSet());
        if (unique.isEmpty()) {
            return Map.of();
        }
        return userMapper.selectBatchIds(unique).stream()
                .filter(user -> user.getPhone() != null && !user.getPhone().startsWith("del:"))
                .collect(Collectors.toMap(AppUserEntity::getId,
                        user -> PhoneNumbers.mask(user.getPhone()), (a, b) -> a));
    }

    private long millis(LocalDateTime time) {
        return time == null ? 0L : time.atZone(ZONE).toInstant().toEpochMilli();
    }

    private String stamp(LocalDateTime time) {
        return time == null ? "" : time.atZone(ZONE).format(STAMP);
    }

    private int nz(Integer value) {
        return value == null ? 0 : value;
    }

    /** RFC 4180：含逗号/引号/换行时整体加引号，内部引号双写。 */
    private String cell(String raw) {
        String value = raw == null ? "" : raw;
        if (value.contains(",") || value.contains("\"") || value.contains("\n") || value.contains("\r")) {
            return "\"" + value.replace("\"", "\"\"") + "\"";
        }
        return value;
    }
}