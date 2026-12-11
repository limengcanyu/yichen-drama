package com.yichen.drama.admin.api;

import com.yichen.drama.admin.service.AdminAuditQueryService;
import com.yichen.drama.common.api.PageResult;
import com.yichen.drama.common.api.Result;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** 后台操作日志查询：整组只对超管开放，越权由 service 判定。 */
@RestController
@RequestMapping("/api/v1/admin/audit-logs")
public class AdminAuditLogController {

    private final AdminAuditQueryService auditQueryService;

    public AdminAuditLogController(AdminAuditQueryService auditQueryService) {
        this.auditQueryService = auditQueryService;
    }

    @GetMapping
    public Result<PageResult<AdminAuditLogResp>> list(
            @RequestParam(required = false) Long adminId,
            @RequestParam(required = false) String action,
            @RequestParam(required = false) String targetType,
            @RequestParam(required = false) String keyword,
            @RequestParam(required = false) String dateFrom,
            @RequestParam(required = false) String dateTo,
            @RequestParam(defaultValue = "1") int page,
            @RequestParam(defaultValue = "20") int size) {
        return Result.ok(auditQueryService.list(adminId, action, targetType, keyword,
                dateFrom, dateTo, page, size));
    }
}