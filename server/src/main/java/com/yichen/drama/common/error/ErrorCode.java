package com.yichen.drama.common.error;

import org.springframework.http.HttpStatus;

/**
 * 错误码分段：10xxx 通用 / 20xxx 认证 / 30xxx 内容 / 40xxx 交易 / 50xxx 媒体 / 60xxx 后台内容运营 / 61xxx 后台账号。
 * 新增码必须同步 docs/05-接口规范.md 的错误码表。
 *
 * 注意：此处不用 HttpStatus 的静态导入，否则会与枚举常量同名（NOT_FOUND、UNAUTHORIZED）产生自引用。
 */
public enum ErrorCode {

    OK(0, "ok", HttpStatus.OK),

    PARAM_INVALID(10001, "参数不正确", HttpStatus.BAD_REQUEST),
    RATE_LIMITED(10002, "操作太频繁，请稍后再试", HttpStatus.TOO_MANY_REQUESTS),
    SYSTEM_ERROR(10003, "系统开小差了，请稍后再试", HttpStatus.INTERNAL_SERVER_ERROR),
    NOT_FOUND(10004, "请求的资源不存在", HttpStatus.NOT_FOUND),

    UNAUTHORIZED(20001, "请先登录", HttpStatus.UNAUTHORIZED),
    TOKEN_EXPIRED(20002, "登录已过期，请重新登录", HttpStatus.UNAUTHORIZED),
    SMS_CODE_INVALID(20003, "验证码不正确", HttpStatus.BAD_REQUEST),
    ACCOUNT_BANNED(20004, "账号已被封禁", HttpStatus.FORBIDDEN),
    FAVORITE_LIMIT(20005, "追剧数量已达上限，请先清理一些", HttpStatus.CONFLICT),
    ADMIN_LOGIN_FAILED(20006, "账号或密码不正确", HttpStatus.UNAUTHORIZED),
    ADMIN_FORBIDDEN(20007, "没有后台访问权限", HttpStatus.FORBIDDEN),
    SMS_SEND_FAILED(20008, "验证码发送失败，请稍后重试", HttpStatus.BAD_GATEWAY),
    USER_PHONE_UNREADABLE(20009, "该用户手机号不可解密", HttpStatus.CONFLICT),

    DRAMA_NOT_FOUND(30001, "剧集不存在", HttpStatus.NOT_FOUND),
    DRAMA_OFFLINE(30002, "剧集已下架", HttpStatus.CONFLICT),
    EPISODE_NOT_FOUND(30003, "分集不存在", HttpStatus.NOT_FOUND),
    EPISODE_OFFLINE(30004, "该集已下架", HttpStatus.NOT_FOUND),
    EPISODE_LOCKED(30005, "该集未解锁", HttpStatus.FORBIDDEN),
    COLLECTION_NOT_FOUND(30006, "专题不存在或已下架", HttpStatus.NOT_FOUND),
    COLLECTION_EMPTY(30007, "专题里还没有剧集，先选几部再上架", HttpStatus.CONFLICT),

    BALANCE_NOT_ENOUGH(40001, "金币不足", HttpStatus.BAD_REQUEST),
    ORDER_NOT_FOUND(40002, "订单不存在", HttpStatus.NOT_FOUND),
    ORDER_ALREADY_PROCESSED(40003, "订单已处理", HttpStatus.CONFLICT),
    ORDER_AMOUNT_MISMATCH(40004, "订单金额不一致", HttpStatus.BAD_REQUEST),
    PAY_SIGNATURE_INVALID(40005, "支付回调验签失败", HttpStatus.FORBIDDEN),
    PAY_CHANNEL_DISABLED(40006, "该支付渠道未开通", HttpStatus.FORBIDDEN),
    ORDER_EXPIRED(40007, "订单已超时关闭，请重新下单", HttpStatus.BAD_REQUEST),

    TRANSCODING(50001, "视频处理中，请稍后再试", HttpStatus.CONFLICT),
    PLAY_URL_FAILED(50002, "播放地址获取失败", HttpStatus.INTERNAL_SERVER_ERROR),
    PLAY_TOKEN_INVALID(50003, "播放凭证已失效，请重新获取", HttpStatus.FORBIDDEN),

    CONTENT_STATE_INVALID(60001, "当前状态不允许该操作", HttpStatus.CONFLICT),
    NO_PLAYABLE_EPISODE(60002, "上架前至少需要一集可播", HttpStatus.BAD_REQUEST),
    NO_FREE_EPISODE(60003, "上架前至少需要一集免费", HttpStatus.BAD_REQUEST),
    EPISODE_NO_DUPLICATE(60004, "该集号已存在", HttpStatus.CONFLICT),
    SOURCE_NOT_UPLOADED(60005, "源文件尚未上传完成", HttpStatus.BAD_REQUEST),
    CONTENT_DELETE_LOCKED(60006, "已有用户解锁记录，只能下架，不能删除", HttpStatus.CONFLICT),

    ADMIN_USERNAME_EXISTS(61001, "该用户名已存在", HttpStatus.CONFLICT),
    ADMIN_MODIFY_SELF(61002, "不能停用或降级自己", HttpStatus.BAD_REQUEST),
    ADMIN_LAST_SUPER(61003, "至少保留一个启用中的超管", HttpStatus.CONFLICT),
    ADMIN_NOT_FOUND(61004, "后台账号不存在", HttpStatus.NOT_FOUND),
    ADMIN_PASSWORD_WEAK(61005, "密码至少 8 位，且同时包含字母和数字", HttpStatus.BAD_REQUEST),
    ADMIN_LOGIN_LOCKED(61006, "登录失败次数过多，请稍后再试", HttpStatus.TOO_MANY_REQUESTS);

    private final int code;
    private final String message;
    private final HttpStatus httpStatus;

    ErrorCode(int code, String message, HttpStatus httpStatus) {
        this.code = code;
        this.message = message;
        this.httpStatus = httpStatus;
    }

    public int code() {
        return code;
    }

    public String message() {
        return message;
    }

    public HttpStatus httpStatus() {
        return httpStatus;
    }
}