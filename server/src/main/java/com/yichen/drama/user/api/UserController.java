package com.yichen.drama.user.api;

import com.yichen.drama.auth.api.SmsCodeResp;
import com.yichen.drama.auth.service.SmsCodeService;
import com.yichen.drama.common.api.Result;
import com.yichen.drama.common.auth.RequireLogin;
import com.yichen.drama.common.auth.UserContext;
import com.yichen.drama.user.service.UserDeletionService;
import com.yichen.drama.user.service.UserService;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/user")
public class UserController {

    private final UserService userService;
    private final UserDeletionService deletionService;
    private final SmsCodeService smsCodeService;

    public UserController(UserService userService, UserDeletionService deletionService,
                          SmsCodeService smsCodeService) {
        this.userService = userService;
        this.deletionService = deletionService;
        this.smsCodeService = smsCodeService;
    }

    @RequireLogin
    @GetMapping("/me")
    public Result<UserResp> me() {
        return Result.ok(userService.toResp(userService.requireById(UserContext.requireUid())));
    }

    /** 注销前发码：只能发给当前登录账号绑定的手机号，不接受前端传号。 */
    @RequireLogin
    @PostMapping("/delete-code")
    public Result<SmsCodeResp> deleteCode() {
        String code = deletionService.issueCode(UserContext.requireUid());
        return Result.ok(new SmsCodeResp(
                smsCodeService.codeTtl().toSeconds(),
                smsCodeService.returnCodeToClient() ? code : null));
    }

    @RequireLogin
    @PostMapping("/delete")
    public Result<Void> delete(@Valid @RequestBody DeleteAccountReq req) {
        deletionService.deleteAccount(UserContext.requireUid(), req.code(), req.confirm());
        return Result.ok();
    }
}