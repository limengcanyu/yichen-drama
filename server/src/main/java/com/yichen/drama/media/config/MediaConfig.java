package com.yichen.drama.media.config;

import com.yichen.drama.infra.ffmpeg.FfmpegExecutor;
import com.yichen.drama.media.playback.config.PlayLogProperties;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.EnableScheduling;

import jakarta.annotation.PostConstruct;

@Configuration
@EnableScheduling
@EnableConfigurationProperties({TranscodeProperties.class, PlayLogProperties.class})
public class MediaConfig {

    private static final Logger log = LoggerFactory.getLogger(MediaConfig.class);

    private final TranscodeProperties props;

    public MediaConfig(TranscodeProperties props) {
        this.props = props;
    }

    /** 启动时只提示不失败：没有 ffmpeg 时接口仍可用，只是转码跑不动。 */
    @PostConstruct
    void checkFfmpeg() {
        if (!props.isEnabled()) {
            log.warn("transcode disabled (yichen.drama.transcode.enabled=false)");
            return;
        }
        boolean ok = FfmpegExecutor.available(props.getFfmpegPath());
        if (ok) {
            log.info("ffmpeg available, profiles={}", props.getProfiles());
        } else {
            log.warn("ffmpeg not found at '{}', transcode tasks will fail until it is installed",
                    props.getFfmpegPath());
        }
    }
}