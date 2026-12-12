package com.yichen.drama.common.security;

import org.springframework.core.env.Environment;

import java.nio.charset.StandardCharsets;
import java.util.Arrays;

/**
 * 启动期密钥校验的统一规则。
 *
 * <p>为什么单独抽出来：JWT、播放凭证、支付回调、字段加密四类密钥由不同模块各自持有配置，
 * 但「本地随便、生产必须换」的判据必须一致。以前只有字段加密做了这件事，另外三处漏了，
 * 结果是非 local 忘了注入环境变量也能正常启动，用的还是仓库里公开的默认值——
 * 这类故障不报错、只资损，必须在启动时炸掉。
 *
 * <p>规则刻意不对称：local 只要求非空（保证 clone 下来就能跑），非 local 要求
 * 非空 + 不以 {@code dev-only} 开头 + 达到长度下限。
 */
public final class SecretGuards {

    /** 仓库里所有默认密钥的前缀，见 application.yml 与各 Properties 的字段初值。 */
    public static final String DEV_PREFIX = "dev-only";

    /**
     * 常见占位词。除了 dev-only，还拦 change-me 这类：.env.example 里就有一个
     * {@code change-me-in-real-env-please-32bytes-min}，长度够、看着像真密钥，
     * 复制粘贴到生产就是事故。随机密钥（base64 / hex）不会包含这些词。
     */
    private static final String[] PLACEHOLDER_MARKERS = {"dev-only", "change-me", "changeme", "replace-me"};

    private SecretGuards() {
    }

    public static boolean isLocal(Environment env) {
        return Arrays.asList(env.getActiveProfiles()).contains("local");
    }

    /** 长度下限，任何环境都校验：长度不够在本地也解不出来，早炸早改。 */
    public static void requireMinBytes(String key, String value, int minBytes) {
        int bytes = value == null ? 0 : value.getBytes(StandardCharsets.UTF_8).length;
        if (bytes < minBytes) {
            throw new IllegalStateException(
                    key + " 至少需要 " + minBytes + " 字节，当前 " + bytes);
        }
    }

    /**
     * 密钥必须存在；非 local 环境还要求不是仓库默认值。
     *
     * @param key   报错里显示的配置名（带环境变量名，方便运维直接照着改）
     * @param value 实际值
     * @param local 是否 local profile
     */
    public static void requireInjected(String key, String value, boolean local) {
        if (value == null || value.isBlank()) {
            throw new IllegalStateException(key + " 未配置：必须注入，空值等同于没有防护");
        }
        if (local) {
            return;
        }
        String lower = value.toLowerCase();
        for (String marker : PLACEHOLDER_MARKERS) {
            if (lower.contains(marker)) {
                throw new IllegalStateException(
                        key + " 仍是占位值（含 " + marker + "）：非 local 环境必须注入真实密钥");
            }
        }
    }

    /**
     * 非 local 环境要求「注入 + 足够长」。local 只看非空，不卡长度，
     * 免得本地默认值一改就要重签所有令牌。
     */
    public static void requireStrong(String key, String value, boolean local, int minBytes) {
        requireInjected(key, value, local);
        if (!local) {
            requireMinBytes(key, value, minBytes);
        }
    }
}