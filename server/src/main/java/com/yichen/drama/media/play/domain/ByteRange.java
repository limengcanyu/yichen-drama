package com.yichen.drama.media.play.domain;

/**
 * 单区间 {@code Range: bytes=a-b}。只支持「一个区间」是刻意的：
 * 多区间响应是 multipart/byteranges，播放器不用，实现了也没人验证。
 */
public record ByteRange(long start, long end) {

    /** 区间闭区间长度。 */
    public long length() {
        return end - start + 1;
    }

    /**
     * 解析 Range 头。无 Range 返回 null；语法不认识抛 {@link IllegalArgumentException}；
     * 起点超出对象大小抛 {@link OutOfBoundsException}（调用方回 416）。
     */
    public static ByteRange parse(String header, long size) {
        if (header == null || header.isBlank()) {
            return null;
        }
        String value = header.trim();
        if (!value.startsWith("bytes=")) {
            throw new IllegalArgumentException("unsupported unit: " + value);
        }
        String spec = value.substring("bytes=".length()).trim();
        if (spec.contains(",")) {
            throw new IllegalArgumentException("multiple ranges not supported");
        }
        int dash = spec.indexOf('-');
        if (dash < 0) {
            throw new IllegalArgumentException("malformed range: " + value);
        }
        String left = spec.substring(0, dash).trim();
        String right = spec.substring(dash + 1).trim();
        if (left.isEmpty()) {
            // bytes=-N：最后 N 字节
            long suffix = parseLong(right, value);
            if (suffix <= 0) {
                throw new OutOfBoundsException(value);
            }
            long start = Math.max(0, size - suffix);
            return new ByteRange(start, size - 1);
        }
        long start = parseLong(left, value);
        long end = right.isEmpty() ? size - 1 : parseLong(right, value);
        if (start < 0 || end < start) {
            throw new IllegalArgumentException("malformed range: " + value);
        }
        if (start >= size) {
            throw new OutOfBoundsException(value);
        }
        // 终点越界不算错：按 HTTP 规范裁到对象末尾
        return new ByteRange(start, Math.min(end, size - 1));
    }

    private static long parseLong(String text, String whole) {
        try {
            return Long.parseLong(text);
        } catch (NumberFormatException e) {
            throw new IllegalArgumentException("malformed range: " + whole);
        }
    }

    /** 起点越界，对应 HTTP 416。 */
    public static class OutOfBoundsException extends RuntimeException {
        public OutOfBoundsException(String range) {
            super("range not satisfiable: " + range);
        }
    }
}
