package com.yichen.drama.auth.domain;

import com.yichen.drama.common.error.BizException;
import com.yichen.drama.common.error.ErrorCode;

import java.util.regex.Pattern;

/** 手机号校验与脱敏，收敛在一处，避免各处自己写正则。 */
public final class PhoneNumbers {

    private static final Pattern MAINLAND = Pattern.compile("^1[3-9]\\d{9}$");

    private PhoneNumbers() {
    }

    public static String require(String phone) {
        if (phone == null || !MAINLAND.matcher(phone.trim()).matches()) {
            throw new BizException(ErrorCode.PARAM_INVALID, "手机号格式不正确");
        }
        return phone.trim();
    }

    /** 138****1111 */
    public static String mask(String phone) {
        if (phone == null || phone.length() < 7) {
            return phone;
        }
        return phone.substring(0, 3) + "****" + phone.substring(phone.length() - 4);
    }

    public static String defaultNickname(String phone) {
        return "用户" + phone.substring(phone.length() - 4);
    }
}
