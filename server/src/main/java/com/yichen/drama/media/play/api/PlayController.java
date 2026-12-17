package com.yichen.drama.media.play.api;

import com.yichen.drama.common.api.Result;
import com.yichen.drama.common.error.BizException;
import com.yichen.drama.common.error.ErrorCode;
import com.yichen.drama.infra.storage.ObjectStorage;
import com.yichen.drama.common.auth.UserContext;
import com.yichen.drama.infra.storage.StorageKey;
import com.yichen.drama.media.domain.Profile;
import com.yichen.drama.media.play.config.PlayCdnProperties;
import com.yichen.drama.media.play.domain.ByteRange;
import com.yichen.drama.media.play.service.CdnUrlSigner;
import com.yichen.drama.media.play.service.PlayAccessService;
import com.yichen.drama.media.play.service.PlayTokenService;
import com.yichen.drama.media.play.service.PlaylistRewriter;
import com.yichen.drama.media.playback.service.PlaybackService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.servlet.mvc.method.annotation.StreamingResponseBody;
import org.springframework.web.servlet.support.ServletUriComponentsBuilder;

import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.time.Duration;

/**
 * 播放网关：签发凭证、重写清单、转发切片。
 * 桶保持私有，前端永远拿不到存储原始地址（见 ADR-0002）。
 *
 * <p>两种出流方式二选一：CDN 关闭时清单里嵌 token、切片由本服务逐段转发（直出）；
 * CDN 打开时清单里嵌的是 CDN 侧可校验的签名地址，本服务只作为回源（P19-04）。
 * 回源请求必须带 {@code X-Yc-Origin}，否则等同于绕过 CDN 直连源站。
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
    private final PlayCdnProperties cdn;
    private final CdnUrlSigner signer;
    private final PlayCdnGuard guard;

    public PlayController(ObjectStorage storage, PlayTokenService tokens, PlayAccessService access,
                          PlaybackService playback, PlayCdnProperties cdn, CdnUrlSigner signer,
                          PlayCdnGuard guard) {
        this.storage = storage;
        this.tokens = tokens;
        this.access = access;
        this.playback = playback;
        this.cdn = cdn;
        this.signer = signer;
        this.guard = guard;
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
        String masterUrl;
        long expiresAt;
        if (cdn.isEnabled()) {
            // token 仍签发只为兼容字段（H5 只读 masterUrl）；CDN 地址的凭证是 exp+sig
            masterUrl = signer.signedUrl(cdnPath(dramaId, episodeNo, "master.m3u8"));
            expiresAt = System.currentTimeMillis() + cdn.getSignTtl().toMillis();
        } else {
            String base = ServletUriComponentsBuilder.fromCurrentContextPath().toUriString();
            masterUrl = base + "/api/v1/play/hls/" + dramaId + "/" + episodeNo
                    + "/master.m3u8?token=" + token.value();
            expiresAt = token.expiresAt().toEpochMilli();
        }
        int resumeAt = playback.resumeAt(uid, dramaId, episodeNo);
        return Result.ok(new PlayInfoResp(dramaId, episodeNo, false, 0L, masterUrl, token.value(),
                expiresAt, PlaylistRewriter.parseProfiles(master), resumeAt));
    }

    @GetMapping(value = "/hls/{dramaId}/{episodeNo}/master.m3u8", produces = M3U8)
    public ResponseEntity<String> master(@PathVariable long dramaId, @PathVariable int episodeNo,
                                         @RequestParam(required = false) String token,
                                         @RequestHeader(name = PlayCdnGuard.ORIGIN_HEADER, required = false)
                                         String origin) {
        authorize(token, dramaId, episodeNo, origin);
        String key = StorageKey.hlsMaster(dramaId, episodeNo);
        if (!storage.exists(key)) {
            throw new BizException(ErrorCode.TRANSCODING);
        }
        String body;
        if (cdn.isEnabled()) {
            body = PlaylistRewriter.rewriteMasterCdn(readText(key), dramaId, episodeNo, this::cdnUrl);
        } else {
            String base = ServletUriComponentsBuilder.fromCurrentContextPath().toUriString();
            body = PlaylistRewriter.rewriteMaster(readText(key), base, dramaId, episodeNo, token);
        }
        return playlistResponse(body);
    }

    @GetMapping(value = "/hls/{dramaId}/{episodeNo}/{profile}/index.m3u8", produces = M3U8)
    public ResponseEntity<String> media(@PathVariable long dramaId, @PathVariable int episodeNo,
                                        @PathVariable String profile,
                                        @RequestParam(required = false) String token,
                                        @RequestHeader(name = PlayCdnGuard.ORIGIN_HEADER, required = false)
                                        String origin) {
        authorize(token, dramaId, episodeNo, origin);
        String key = profileKey(dramaId, episodeNo, profile);
        if (!storage.exists(key)) {
            throw new BizException(ErrorCode.TRANSCODING);
        }
        String body;
        if (cdn.isEnabled()) {
            body = PlaylistRewriter.rewriteMediaCdn(readText(key), dramaId, episodeNo,
                    requireProfile(profile), this::cdnUrl);
        } else {
            String base = ServletUriComponentsBuilder.fromCurrentContextPath().toUriString();
            body = PlaylistRewriter.rewriteMedia(readText(key), base, dramaId, episodeNo, profile, token);
        }
        return playlistResponse(body);
    }

    /**
     * 切片。支持单区间 Range：播放器拖进度条时按区间从桶里取，CDN 也能按区间缓存；
     * 不支持 Range 只会让拖动重拉整段，看不出错但会卡。
     */
    @GetMapping("/hls/{dramaId}/{episodeNo}/{profile}/{file}")
    public ResponseEntity<StreamingResponseBody> segment(@PathVariable long dramaId, @PathVariable int episodeNo,
                                                         @PathVariable String profile, @PathVariable String file,
                                                         @RequestParam(required = false) String token,
                                                         @RequestHeader(name = PlayCdnGuard.ORIGIN_HEADER, required = false)
                                                         String origin,
                                                         @RequestHeader(name = HttpHeaders.RANGE, required = false)
                                                         String rangeHeader) {
        authorize(token, dramaId, episodeNo, origin);
        if (!file.matches(SEGMENT_PATTERN)) {
            throw new BizException(ErrorCode.PARAM_INVALID);
        }
        String key = StorageKey.hlsFile(dramaId, episodeNo, requireProfile(profile), file);
        if (!storage.exists(key)) {
            throw new BizException(ErrorCode.NOT_FOUND);
        }
        long size = storage.size(key);
        ByteRange range;
        try {
            range = ByteRange.parse(rangeHeader, size);
        } catch (ByteRange.OutOfBoundsException e) {
            return ResponseEntity.status(HttpStatus.REQUESTED_RANGE_NOT_SATISFIABLE)
                    .header(HttpHeaders.CONTENT_RANGE, "bytes */" + size)
                    .build();
        } catch (IllegalArgumentException e) {
            // 语法不认识就当没带 Range，回整段：比 400 宽容，播放器也不依赖多区间
            log.debug("ignore malformed range {} key={}", rangeHeader, key);
            range = null;
        }
        long length = range == null ? size : range.length();
        ByteRange slice = range;
        StreamingResponseBody body = outputStream -> {
            try (InputStream in = slice == null
                    ? storage.getStream(key)
                    : storage.getStream(key, slice.start(), slice.length())) {
                in.transferTo(outputStream);
            } catch (IOException e) {
                log.warn("segment stream broken key={}", key, e);
                throw new UncheckedIOException(e);
            }
        };
        ResponseEntity.BodyBuilder builder = range == null
                ? ResponseEntity.ok()
                : ResponseEntity.status(HttpStatus.PARTIAL_CONTENT)
                        .header(HttpHeaders.CONTENT_RANGE,
                                "bytes " + range.start() + "-" + range.end() + "/" + size);
        return builder
                .contentType(MediaType.parseMediaType(TS))
                .contentLength(length)
                .cacheControl(segmentCache())
                .header(HttpHeaders.ACCEPT_RANGES, "bytes")
                .body(body);
    }

    /** CDN 模式下只认回源头；直出模式仍校验 token。两条链路各用一个凭证，不混。 */
    private void authorize(String token, long dramaId, int episodeNo, String origin) {
        if (cdn.isEnabled()) {
            guard.requireOrigin(origin);
        } else {
            tokens.verify(token, dramaId, episodeNo);
        }
    }

    private String cdnUrl(String path) {
        return signer.signedUrl(path);
    }

    /** 与 deploy/cdn 的 location /hls/ 映射一致；签名按这个路径算。 */
    private String cdnPath(long dramaId, int episodeNo, String file) {
        return "/hls/" + dramaId + "/" + episodeNo + "/" + file;
    }

    /**
     * 切片内容由地址唯一确定、永不变：CDN 模式可长缓存。
     * 直出模式 URL 里带 token，只能私有不缓存，否则同一浏览器换账号会读到旧地址。
     */
    private CacheControl segmentCache() {
        return cdn.isEnabled()
                ? CacheControl.maxAge(Duration.ofDays(365)).cachePublic().immutable()
                : CacheControl.noCache().cachePrivate();
    }

    private ResponseEntity<String> playlistResponse(String body) {
        return ResponseEntity.ok()
                .contentType(MediaType.parseMediaType(M3U8))
                // 清单里嵌了凭证，禁止任何中间层缓存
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