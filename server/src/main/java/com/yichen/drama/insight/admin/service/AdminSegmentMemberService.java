package com.yichen.drama.insight.admin.service;

import com.yichen.drama.common.api.PageResult;
import com.yichen.drama.common.error.BizException;
import com.yichen.drama.common.error.ErrorCode;
import com.yichen.drama.insight.admin.api.SegmentMember;
import com.yichen.drama.insight.admin.mapper.SegmentMemberMapper;
import com.yichen.drama.insight.admin.mapper.SegmentMemberMapper.MemberRow;
import com.yichen.drama.user.service.UserService;
import org.springframework.stereotype.Service;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 分群下钻的名单查询（P12-02）。只读，口径与 {@link AdminSegmentService} 共用同一套
 * 时间窗口与分桶 CASE，保证「点开名单的人数 = 分群页那一行的人数」。
 *
 * <p>手机号只回脱敏值；查不到明文的行（历史脏数据、已注销）留 null，前端显示「—」。
 */
@Service
public class AdminSegmentMemberService {

    private static final ZoneId ZONE = ZoneId.of("Asia/Shanghai");
    private static final int MAX_DAYS = 365;
    private static final int MAX_SIZE = 100;

    /** 分群页上可点的 10 个 key，与 P10-03 / P12-01 的桶名一致。 */
    static final Set<String> SEGMENTS = Set.of(
            "free", "t1", "t2", "t3", "t4",
            "silent", "free_viewer", "topup_idle", "light_payer", "heavy_payer");

    private final SegmentMemberMapper memberMapper;
    private final UserService userService;

    public AdminSegmentMemberService(SegmentMemberMapper memberMapper, UserService userService) {
        this.memberMapper = memberMapper;
        this.userService = userService;
    }

    public PageResult<SegmentMember> load(String segment, Integer days, int page, int size) {
        if (segment == null || !SEGMENTS.contains(segment)) {
            throw new BizException(ErrorCode.PARAM_INVALID, "segment 不在可选分群内");
        }
        int span = days == null ? 0 : days;
        if (span < 0 || span > MAX_DAYS) {
            throw new BizException(ErrorCode.PARAM_INVALID, "days 需在 0–365 之间");
        }
        if (size < 1 || size > MAX_SIZE) {
            throw new BizException(ErrorCode.PARAM_INVALID, "size 需在 1–100 之间");
        }
        int current = Math.max(page, 1);
        long offset = (long) (current - 1) * size;

        long total;
        List<MemberRow> rows;
        if (span == 0) {
            total = memberMapper.countAll(segment);
            rows = total == 0 ? List.of() : memberMapper.allMembers(segment, size, offset);
        } else {
            LocalDate today = LocalDate.now(ZONE);
            LocalDateTime from = today.minusDays(span - 1L).atStartOfDay();
            LocalDateTime to = today.plusDays(1).atStartOfDay();
            total = memberMapper.countWindow(segment, from, to);
            rows = total == 0 ? List.of() : memberMapper.windowMembers(segment, from, to, size, offset);
        }

        List<Long> uids = rows.stream().map(MemberRow::getUid).toList();
        Map<Long, String> masked = userService.maskedPhones(uids);
        List<SegmentMember> list = new ArrayList<>(rows.size());
        for (MemberRow row : rows) {
            list.add(new SegmentMember(
                    row.getUid(),
                    row.getNickname(),
                    masked.get(row.getUid()),
                    row.getStatus() == null ? 1 : row.getStatus(),
                    row.getRegisteredAt(),
                    nz(row.getWindowCents()),
                    nz(row.getTotalCents()),
                    nz(row.getWindowUnlocks()),
                    nz(row.getTotalUnlocks()),
                    row.getLastPlayAt()));
        }
        return PageResult.of(list, total, current, size);
    }

    private static long nz(Long value) {
        return value == null ? 0L : value;
    }
}