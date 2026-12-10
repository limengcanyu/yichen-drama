package com.yichen.drama.infra.storage;

import java.util.Set;

/**
 * 对象 key 的唯一生成入口，禁止业务代码手拼字符串（见 docs/12-命名规范.md）。
 * 只用 ID 与编号，不含中文与标题，避免编码问题。
 */
public final class StorageKey {

    private static final Set<String> PROFILES = Set.of("360p", "540p", "720p", "1080p");

    private StorageKey() {
    }

    public static String cover(long dramaId, String ext) {
        return "drama/" + dramaId + "/cover/" + java.util.UUID.randomUUID() + "." + safeExt(ext);
    }

    public static String source(long dramaId, int episodeNo, String ext) {
        requirePositive(episodeNo, "episodeNo");
        return "drama/" + dramaId + "/ep" + episodeNo + "/src/" + java.util.UUID.randomUUID() + "." + safeExt(ext);
    }

    /** 返回 master 之外的单档切片入口；profile 只允许固定四档。 */
    public static String hls(long dramaId, int episodeNo, String profile) {
        requirePositive(episodeNo, "episodeNo");
        if (!PROFILES.contains(profile)) {
            throw new IllegalArgumentException("unsupported profile: " + profile);
        }
        return "drama/" + dramaId + "/ep" + episodeNo + "/hls/" + profile + "/index.m3u8";
    }

    public static String hlsMaster(long dramaId, int episodeNo) {
        requirePositive(episodeNo, "episodeNo");
        return "drama/" + dramaId + "/ep" + episodeNo + "/hls/master.m3u8";
    }

    /** HLS 目录下的任意文件（切片、单档 m3u8），文件名做白名单校验防路径穿越。 */
    public static String hlsFile(long dramaId, int episodeNo, String profile, String fileName) {
        requirePositive(episodeNo, "episodeNo");
        if (!PROFILES.contains(profile)) {
            throw new IllegalArgumentException("unsupported profile: " + profile);
        }
        if (fileName == null || !fileName.matches("[A-Za-z0-9._-]{1,64}")) {
            throw new IllegalArgumentException("illegal file name: " + fileName);
        }
        return "drama/" + dramaId + "/ep" + episodeNo + "/hls/" + profile + "/" + fileName;
    }

    private static String safeExt(String ext) {
        if (ext == null || !ext.matches("[a-zA-Z0-9]{1,5}")) {
            throw new IllegalArgumentException("illegal extension: " + ext);
        }
        return ext.toLowerCase();
    }

    private static void requirePositive(int value, String name) {
        if (value <= 0) {
            throw new IllegalArgumentException(name + " must be positive");
        }
    }
}