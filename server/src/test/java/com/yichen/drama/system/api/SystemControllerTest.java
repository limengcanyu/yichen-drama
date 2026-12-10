package com.yichen.drama.system.api;

import com.yichen.drama.common.error.BizException;
import com.yichen.drama.common.error.ErrorCode;
import com.yichen.drama.common.error.GlobalExceptionHandler;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.mock.env.MockEnvironment;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** 不启动 Spring 上下文，只验证接口契约与异常映射，避免 P0 阶段依赖数据库。 */
class SystemControllerTest {

    private final MockMvc mvc = MockMvcBuilders
            .standaloneSetup(new SystemController("yichen-drama-server", "0.1.0", new MockEnvironment()))
            .setControllerAdvice(new GlobalExceptionHandler())
            .build();

    @Test
    @DisplayName("系统信息接口返回统一响应体")
    void info_shouldReturnUnifiedResult() throws Exception {
        mvc.perform(get("/api/v1/system/info"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(0))
                .andExpect(jsonPath("$.message").value("ok"))
                .andExpect(jsonPath("$.data.application").value("yichen-drama-server"))
                .andExpect(jsonPath("$.data.version").value("0.1.0"))
                .andExpect(jsonPath("$.data.serverTime").isNumber());
    }

    @Test
    @DisplayName("业务异常按错误码映射为对应 HTTP 状态")
    void bizException_shouldMapToErrorCodeStatus() throws Exception {
        MockMvc failing = MockMvcBuilders
                .standaloneSetup(new FailingController())
                .setControllerAdvice(new GlobalExceptionHandler())
                .build();

        failing.perform(get("/boom"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value(ErrorCode.BALANCE_NOT_ENOUGH.code()))
                .andExpect(jsonPath("$.data").doesNotExist());
    }

    @RestController
    static class FailingController {

        @GetMapping("/boom")
        public String boom() {
            throw new BizException(ErrorCode.BALANCE_NOT_ENOUGH);
        }
    }
}