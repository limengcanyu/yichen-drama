package com.yichen.drama.admin.domain;

/**
 * 后台按钮级权限的能力位。
 *
 * <p>只收「现在真有接口校验」的项：每一个枚举值都能在 service 里找到一个
 * {@code AdminGuard.require(...)}，接口下发给前端之后，前端才能放心地按它隐藏按钮。
 * 不预留「以后可能会用」的能力位——挂着没人校验的位，迟早被当成已经生效。
 */
public enum AdminCapability {

    /** 剧与分集：新建、编辑、上下架、转码重试、上传。 */
    CONTENT_WRITE("内容编辑"),
    /** 删除剧，连带分集、转码任务、观看进度与存储文件。 */
    CONTENT_DELETE("内容删除"),
    /** 专题：新建、编辑、上下架、成员排序。 */
    COLLECTION_WRITE("专题编辑"),
    /** 删除专题。 */
    COLLECTION_DELETE("专题删除"),
    /** 后台账号增改、重置密码，以及查看观众手机号。 */
    ACCOUNT_MANAGE("账号管理"),
    /** 操作日志查询。 */
    AUDIT_VIEW("操作日志"),
    /** 播放日志分区补建与清理，会跑 DDL。 */
    PARTITION_MAINTAIN("分区维护");

    private final String label;

    AdminCapability(String label) {
        this.label = label;
    }

    public String label() {
        return label;
    }
}