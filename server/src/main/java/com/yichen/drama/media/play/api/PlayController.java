package com.yichen.drama.media.play.api;

import com.yichen.drama.common.api.Result;
import com.yichen.drama.common.error.BizException;
import com.yichen.drama.common.error.ErrorCode;
import com.yichen.drama.infra.storage.ObjectStorage;
import com.yichen.drama.common.auth.UserContext;
import com.yichen.drama.infra.storage.StorageKey;
import com.yichen.drama.media.domain.Profile;
import com.yichen.drama.media.play.service.PlayAccessService;
import com.yichen.drama.media.play.service.PlayTokenService;
import com.yichen.drama.media.play.service.PlaylistRewriter;
import com.yichen.drama.media.playback.service.PlaybackService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.servlet.mvc.method.annotation.StreamingResponseBody;
import org.springframework.web.servlet.support.ServletUriComponentsBuilder;

import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;

/**
 * 播放网关：签发凭证、重写清单、转发切片。
 * 桶保持私有，前端永远拿不到存储原始地址（见 ADR-0002）。
 */
@RestController
@RequestMapping("/api/v1/play")
public class PlayController {

    private static final Logger log = LoggerFactory.getLogger(PlayController.class);

    private static final String M3U8 = "application/vnd.apple.mpegurl";
    private static final String TS = "video/mp2t";
    private static final String SEGMENT_PATTERN = "seg_\\d{3}\\.ts";

    private final ObjectStorage storage;
    private final PlayTokenService tokens;
    private final PlayAccessService access;
    private final PlaybackService playback;

    public PlayController(ObjectStorage storage, PlayTokenService tokens, PlayAccessService access,
                          PlaybackService playback) {
        this.storage = storage;
        this.tokens = tokens;
        this.access = access;
        this.playback = playback;
    }

    /**
     * 免费集匿名可播；付费集必须登录，未解锁时只回报锁定与价格，不签发凭证。
     */
    @GetMapping("/{dramaId}/episodes/{episodeNo}")
    public Result<PlayInfoResp> info(@PathVariable long dramaId, @PathVariable int episodeNo) {
        Long uid = UserContext.uid();
        PlayAccessService.PlayAccess checked = access.check(dramaId, episodeNo, uid);

        if (checked.locked()) {
            if (uid == null) {
                throw new BizException(ErrorCode.UNAUTHORIZED);
            }
            return Result.ok(new PlayInfoResp(dramaId, episodeNo, true, checked.coinPrice(),
                    null, null, null, java.util.List.of(), 0));
        }

        String masterKey = StorageKey.hlsMaster(dramaId, episodeNo);
        if (!storage.exists(masterKey)) {
            // 集状态已就绪但产物缺失，多半是转码上传中断，按处理中对外
            throw new BizException(ErrorCode.TRANSCODING);
        }
        String master = readText(masterKey);
        PlayTokenService.PlayToken token = tokens.issue(dramaId, episodeNo);
        String base = ServletUriComponentsBuilder.fromCurrentContextPath().toUriString();
        String masterUrl = base + "/api/v1/play/hls/" + dramaId + "/" + episodeNo
                + "/master.m3u8?token=" + token.value();
        int resumeAt = playback.resumeAt(uid, dramaId, episodeNo);
        return Result.ok(new PlayInfoResp(dramaId, episodeNo, false, 0L, masterUrl, token.value(),
                token.expiresAt().toEpochMilli(), PlaylistRewriter.parseProfiles(master), resumeAt));
    }

    @GetMapping(value = "/hls/{dramaId}/{episodeNo}/master.m3u8", produces = M3U8)
    public ResponseEntity<String> master(@PathVariable long dramaId, @PathVariable int episodeNo,
                                         @RequestParam String token) {
        tokens.verify(token, dramaId, episodeNo);
        String key = StorageKey.hlsMaster(dramaId, episodeNo);
        if (!storage.exists(key)) {
            throw new BizException(ErrorCode.TRANSCODING);
        }
        String base = ServletUriComponentsBuilder.fromCurrentContextPath().toUriString();
        String body = PlaylistRewriter.rewriteMaster(readText(key), base, dramaId, episodeNo, token);
        return playlistResponse(body);
    }

    @GetMapping(value = "/hls/{dramaId}/{episodeNo}/{profile}/index.m3u8", produces = M3U8)
    public ResponseEntity<String> media(@PathVariable long dramaId, @PathVariable int episodeNo,
                                        @PathVariable String profile, @RequestParam String token) {
        tokens.verify(token, dramaId, episodeNo);
        String key = profileKey(dramaId, episodeNo, profile);
        if (!storage.exists(key)) {
            throw new BizException(ErrorCode.TRANSCODING);
        }
        String base = ServletUriComponentsBuilder.fromCurrentContextPath().toUriString();
        String body = PlaylistRewriter.rewriteMedia(readText(key), base, dramaId, episodeNo, profile, token);
        return playlistResponse(body);
    }

    @GetMapping("/hls/{dramaId}/{episodeNo}/{profile}/{file}")
    public ResponseEntity<StreamingResponseBody> segment(@PathVariable long dramaId, @PathVariable int episodeNo,
                                                         @PathVariable String profile, @PathVariable String file,
                                                         @RequestParam String token) {
        tokens.verify(token, dramaId, episodeNo);
        if (!file.matches(SEGMENT_PATTERN)) {
            throw new BizException(ErrorCode.PARAM_INVALID);
        }
        String key = StorageKey.hlsFile(dramaId, episodeNo, requireProfile(profile), file);
        if (!storage.exists(key)) {
            throw new BizException(ErrorCode.NOT_FOUND);
        }
        StreamingResponseBody body = outputStream -> {
            try (InputStream in = storage.getStream(key)) {
                in.transferTo(outputStream);
            } catch (IOException e) {
                log.warn("segment stream broken key={}", key, e);
                throw new UncheckedIOException(e);
            }
        };
        return ResponseEntity.ok()
                .contentType(MediaType.parseMediaType(TS))
                .cacheControl(CacheControl.noCache().cachePrivate())
                .header(HttpHeaders.ACCEPT_RANGES, "none")
                .body(body);
    }

    private ResponseEntity<String> playlistResponse(String body) {
        return ResponseEntity.ok()
                .contentType(MediaType.parseMediaType(M3U8))
                // 清单里嵌了 token，禁止任何中间层缓存
                .cacheControl(CacheControl.noStore())
                .body(body);
    }

    private String profileKey(long dramaId, int episodeNo, String profile) {
        return StorageKey.hlsFile(dramaId, episodeNo, requireProfile(profile), "index.m3u8");
    }

    private String requireProfile(String profile) {
        try {
            return Profile.require(profile).key();
        } catch (IllegalArgumentException e) {
            throw new BizException(ErrorCode.PARAM_INVALID);
        }
    }

    private String readText(String key) {
        try (InputStream in = storage.getStream(key)) {
            return new String(in.readAllBytes(), StandardCharsets.UTF_8);
        } catch (IOException e) {
            log.error("read playlist failed key={}", key, e);
            throw new BizException(ErrorCode.PLAY_URL_FAILED);
        }
    }
}