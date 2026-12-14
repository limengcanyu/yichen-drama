package com.yichen.drama.insight.admin.api;

/**
 * 专题效果一览表的一行。
 * users 是「对本题做过三个动作之一」的去重人数，用来看入口有没有把人带进来；
 * 播放人数这里不出——它是每部剧一次聚合，放到单专题页里看更合适。
 */
public record CollectionOverviewResp(
        long id,
        String name,
        int status,
        int memberCount,
        long shows,
        long views,
        long clicks,
        long users,
        double viewToClick) {
}
