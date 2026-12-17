package com.yichen.drama.wallet.config;

import com.yichen.drama.common.security.SecretGuards;
import jakarta.annotation.PostConstruct;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.env.Environment;

@Configuration
@EnableConfigurationProperties({PayProperties.class, ReconcileProperties.class, AlipayProperties.class})
public class PayConfig {

    private static final int MIN_SECRET_BYTES = 32;

    private final PayProperties props;
    private final Environment env;

    public PayConfig(PayProperties props, Environment env) {
        this.props = props;
        this.env = env;
    }

    /**
     * 回调密钥泄露 = 任何人都能给「已支付」背书，直接发币。非 local 必须换掉仓库默认值。
     * Mock 渠道同理：它跳过验签直接置成功，只能在本地与测试出现。
     */
    @PostConstruct
    void checkPaySettings() {
        boolean local = SecretGuards.isLocal(env);
        SecretGuards.requireStrong("yichen.drama.pay.callback-secret（YC_PAY_CALLBACK_SECRET）",
                props.getCallbackSecret(), local, MIN_SECRET_BYTES);
        if (!local && props.isMockEnabled()) {
            throw new IllegalStateException(
                    "非 local 环境必须关闭 Mock 支付（yichen.drama.pay.mock-enabled=false）："
                            + "Mock 渠道跳过验签直接置成功，等于免费发币");
        }
    }
}