package com.yichen.drama.auth.api;

import com.yichen.drama.auth.domain.PhoneNumbers;
import com.yichen.drama.auth.service.AuthService;
import com.yichen.drama.auth.service.SmsCodeService;
import com.yichen.drama.common.api.Result;
import com.yichen.drama.common.auth.RequireLogin;
import com.yichen.drama.common.auth.UserContext;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** 登录相关接口，全部公开，只有 /logout 需要身份。 */
@RestController
@RequestMapping("/api/v1/auth")
public class AuthController {

    private final SmsCodeService smsCodeService;
    private final AuthService authService;

    public AuthController(SmsCodeService smsCodeService, AuthService authService) {
        this.smsCodeService = smsCodeService;
        this.authService = authService;
    }

    @PostMapping("/sms-code")
    public Result<SmsCodeResp> smsCode(@Valid @RequestBody SmsCodeReq req) {
        String phone = PhoneNumbers.require(req.phone());
        String code = smsCodeService.issue(phone);
        return Result.ok(new SmsCodeResp(
                smsCodeService.codeTtl().toSeconds(),
                smsCodeService.returnCodeToClient() ? code : null));
    }

    @PostMapping("/login")
    public Result<LoginResp> login(@Valid @RequestBody LoginReq req) {
        return Result.ok(authService.login(req.phone(), req.code()));
    }

    @PostMapping("/refresh")
    public Result<LoginResp> refresh(@Valid @RequestBody RefreshReq req) {
        return Result.ok(authService.refresh(req.refreshToken()));
    }

    @RequireLogin
    @PostMapping("/logout")
    public Result<Void> logout() {
        authService.logout(UserContext.requireUid());
        return Result.ok();
    }
}
