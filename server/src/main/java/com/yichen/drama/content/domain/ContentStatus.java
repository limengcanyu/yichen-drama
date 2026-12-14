package com.yichen.drama.content.domain;

/**
 * 内容状态取值。与 docs/04-数据库设计.md「状态值冻结表」一一对应，新增值只增不改。
 */
public final class ContentStatus {

    private ContentStatus() {
    }

    /** drama.status */
    public static final int DRAMA_DRAFT = 0;
    public static final int DRAMA_ONLINE = 1;
    public static final int DRAMA_OFFLINE = 2;

    /** episode.status */
    public static final int EPISODE_PENDING = 0;
    public static final int EPISODE_READY = 1;
    public static final int EPISODE_FAILED = 2;
    public static final int EPISODE_OFFLINE = 3;

    /** category.status */
    public static final int CATEGORY_ENABLED = 1;
    public static final int CATEGORY_DISABLED = 2;

    /** collection.status */
    public static final int COLLECTION_DRAFT = 0;
    public static final int COLLECTION_PUBLISHED = 1;
}
