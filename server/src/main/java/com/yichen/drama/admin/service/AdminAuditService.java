package com.yichen.drama.admin.service;

import com.yichen.drama.admin.entity.AdminAuditLogEntity;
import com.yichen.drama.admin.mapper.AdminAuditLogMapper;
import com.yichen.drama.common.auth.AdminContext;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.stereotype.Service;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;

/** 后台操作日志：业务动作成功后调用，失败不阻塞主流程。 */
@Service
public class AdminAuditService {

    private final AdminAuditLogMapper auditLogMapper;

    public AdminAuditService(AdminAuditLogMapper auditLogMapper) {
        this.auditLogMapper = auditLogMapper;
    }

    public void record(String action, String targetType, String targetId, String detail) {
        AdminContext.Principal principal = AdminContext.principal();
        if (principal == null) {
            return;
        }
        AdminAuditLogEntity log = new AdminAuditLogEntity();
        log.setAdminId(principal.id());
        log.setAdminName(principal.displayName().isBlank() ? principal.username() : principal.displayName());
        log.setAction(action);
        log.setTargetType(targetType == null ? "" : targetType);
        log.setTargetId(targetId == null ? "" : targetId);
        log.setDetail(detail == null ? "" : truncate(detail));
        log.setIp(clientIp());
        auditLogMapper.insert(log);
    }

    private String truncate(String detail) {
        return detail.length() <= 500 ? detail : detail.substring(0, 500);
    }

    private String clientIp() {
        if (RequestContextHolder.getRequestAttributes() instanceof ServletRequestAttributes attributes) {
            HttpServletRequest request = attributes.getRequest();
            String forwarded = request.getHeader("X-Forwarded-For");
            if (forwarded != null && !forwarded.isBlank()) {
                return forwarded.split(",")[0].trim();
            }
            return request.getRemoteAddr();
        }
        return "";
    }
}