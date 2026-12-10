package com.yichen.drama.media.play.service;

import java.util.ArrayList;
import java.util.List;

/**
 * HLS 清单重写。只改 URI 行，保留所有 {@code #EXT-*} 标签原样——
 * 标签里的参数（BANDWIDTH、RESOLUTION）是播放器选档的依据，动它等于毁掉自适应。
 */
public final class PlaylistRewriter {

    private PlaylistRewriter() {
    }

    /** 从 master 解析实际产出的档位，顺序与清单一致。 */
    public static List<String> parseProfiles(String master) {
        List<String> profiles = new ArrayList<>();
        if (master == null) {
            return profiles;
        }
        for (String raw : master.split("\n")) {
            String line = raw.trim();
            if (line.isEmpty() || line.startsWith("#")) {
                continue;
            }
            int slash = line.indexOf('/');
            profiles.add(slash > 0 ? line.substring(0, slash) : line);
        }
        return profiles;
    }

    public static String rewriteMaster(String master, String baseUrl, long dramaId, int episodeNo, String token) {
        StringBuilder out = new StringBuilder();
        for (String raw : master.split("\n", -1)) {
            if (raw.isEmpty()) {
                continue;
            }
            String line = raw.trim();
            if (line.isEmpty() || line.startsWith("#")) {
                out.append(raw).append('\n');
                continue;
            }
            String file = line.substring(line.lastIndexOf('/') + 1);
            String profile = file.equals(line) ? line : line.substring(0, line.indexOf('/'));
            out.append(baseUrl).append("/api/v1/play/hls/").append(dramaId).append('/').append(episodeNo)
                    .append('/').append(profile).append('/').append(file)
                    .append("?token=").append(token).append('\n');
        }
        return out.toString();
    }

    public static String rewriteMedia(String media, String baseUrl, long dramaId, int episodeNo,
                                      String profile, String token) {
        StringBuilder out = new StringBuilder();
        for (String raw : media.split("\n", -1)) {
            if (raw.isEmpty()) {
                continue;
            }
            String line = raw.trim();
            if (line.isEmpty() || line.startsWith("#")) {
                out.append(raw).append('\n');
                continue;
            }
            out.append(baseUrl).append("/api/v1/play/hls/").append(dramaId).append('/').append(episodeNo)
                    .append('/').append(profile).append('/').append(line)
                    .append("?token=").append(token).append('\n');
        }
        return out.toString();
    }
}