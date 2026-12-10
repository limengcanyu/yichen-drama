package com.yichen.drama.common.auth;

import com.yichen.drama.common.error.BizException;
import com.yichen.drama.common.error.ErrorCode;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.web.method.HandlerMethod;
import org.springframework.web.servlet.HandlerInterceptor;

/** 校验 {@link RequireLogin}：标注了就必须有身份，否则 401。 */
public class LoginInterceptor implements HandlerInterceptor {

    @Override
    public boolean preHandle(HttpServletRequest request, HttpServletResponse response, Object handler) {
        if (!(handler instanceof HandlerMethod method)) {
            return true;
        }
        boolean required = method.hasMethodAnnotation(RequireLogin.class)
                || method.getBeanType().isAnnotationPresent(RequireLogin.class);
        if (!required) {
            return true;
        }
        if (UserContext.uid() == null) {
            throw new BizException(ErrorCode.UNAUTHORIZED);
        }
        return true;
    }
}
