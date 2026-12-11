package com.yichen.drama.admin.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.metadata.IPage;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.yichen.drama.admin.api.AdminAuditLogResp;
import com.yichen.drama.admin.domain.AdminAuditActions;
import com.yichen.drama.admin.domain.AdminRole;
import com.yichen.drama.admin.entity.AdminAuditLogEntity;
import com.yichen.drama.admin.mapper.AdminAuditLogMapper;
import com.yichen.drama.common.api.PageResult;
import com.yichen.drama.common.auth.AdminContext;
import com.yichen.drama.common.error.BizException;
import com.yichen.drama.common.error.ErrorCode;
import org.springframework.stereotype.Service;

import java.time.LocalDate;
import java.time.ZoneId;
import java.time.format.DateTimeParseException;
import java.util.List;

/**
 * 操作日志只读查询，仅超管。
 * 日志是追责材料，不放给运营看彼此与管理动作。
 */
@Service
public class AdminAuditQueryService {

    private static final int MAX_SIZE = 100;
    private static final ZoneId ZONE = ZoneId.of("Asia/Shanghai");

    private final AdminAuditLogMapper auditLogMapper;

    public AdminAuditQueryService(AdminAuditLogMapper auditLogMapper) {
        this.auditLogMapper = auditLogMapper;
    }

    public PageResult<AdminAuditLogResp> list(Long adminId, String action, String targetType,
                                             String keyword, String dateFrom, String dateTo,
                                             int page, int size) {
        requireSuperAdmin();
        if (page < 1 || size < 1 || size > MAX_SIZE) {
            throw new BizException(ErrorCode.PARAM_INVALID);
        }

        LambdaQueryWrapper<AdminAuditLogEntity> query = new LambdaQueryWrapper<>();
        if (adminId != null) {
            query.eq(AdminAuditLogEntity::getAdminId, adminId);
        }
        if (action != null && !action.isBlank()) {
            query.eq(AdminAuditLogEntity::getAction, action.trim());
        }
        if (targetType != null && !targetType.isBlank()) {
            query.eq(AdminAuditLogEntity::getTargetType, targetType.trim());
        }
        if (keyword != null && !keyword.isBlank()) {
            String like = "%" + keyword.trim().replace("|", "||").replace("%", "|%").replace("_", "|_") + "%";
            query.apply("(detail LIKE {0} ESCAPE '|' OR target_id LIKE {0} ESCAPE '|' "
                    + "OR admin_name LIKE {0} ESCAPE '|')", like);
        }
        LocalDate from = parseDate(dateFrom);
        if (from != null) {
            query.ge(AdminAuditLogEntity::getCreatedAt, from.atStartOfDay());
        }
        LocalDate to = parseDate(dateTo);
        if (to != null) {
            // 含端点整日：用 < 次日 0 点，避免 23:59:59.999 漏掉
            query.lt(AdminAuditLogEntity::getCreatedAt, to.plusDays(1).atStartOfDay());
        }
        query.orderByDesc(AdminAuditLogEntity::getCreatedAt).orderByDesc(AdminAuditLogEntity::getId);

        IPage<AdminAuditLogEntity> result = auditLogMapper.selectPage(Page.of(page, size), query);
        List<AdminAuditLogResp> list = result.getRecords().stream().map(this::toResp).toList();
        return PageResult.of(list, result.getTotal(), page, size);
    }

    private AdminAuditLogResp toResp(AdminAuditLogEntity log) {
        return new AdminAuditLogResp(
                log.getId(),
                log.getAdminId(),
                log.getAdminName(),
                log.getAction(),
                AdminAuditActions.label(log.getAction()),
                log.getTargetType(),
                AdminAuditActions.targetLabel(log.getTargetType()),
                log.getTargetId(),
                log.getDetail(),
                log.getIp(),
                log.getCreatedAt() == null ? 0L : log.getCreatedAt().atZone(ZONE).toInstant().toEpochMilli());
    }

    private LocalDate parseDate(String raw) {
        if (raw == null || raw.isBlank()) {
            return null;
        }
        try {
            return LocalDate.parse(raw.trim());
        } catch (DateTimeParseException e) {
            throw new BizException(ErrorCode.PARAM_INVALID);
        }
    }

    private void requireSuperAdmin() {
        AdminContext.Principal actor = AdminContext.require();
        if (actor.role() != AdminRole.SUPER_ADMIN) {
            throw new BizException(ErrorCode.ADMIN_FORBIDDEN);
        }
    }
}