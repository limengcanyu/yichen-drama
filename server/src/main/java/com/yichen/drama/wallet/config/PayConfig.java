package com.yichen.drama.wallet.config;

import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Configuration;

@Configuration
@EnableConfigurationProperties({PayProperties.class, ReconcileProperties.class})
public class PayConfig {
}
