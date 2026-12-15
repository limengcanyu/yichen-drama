package com.yichen.drama.content.domain;

/**
 * 剧场聚合查询的结果行：剧的基本字段 + 所属分类 + 窗口函数算出的名次与分类总数。
 * 不用 record 是为了让 MyBatis 按属性名自动映射（record 需构造器参数名匹配，容易踩坑）。
 */
public class TheaterDramaRow {

    private Long id;
    private String title;
    private String slug;
    private String subtitle;
    private String coverKey;
    private Integer totalEpisodes;
    private Long heat;
    /** 排序分，对外的热度就用它 */
    private Long hotScore;
    private Long categoryId;
    /** 该行在本分类内的名次，1 起 */
    private Integer rn;
    /** 本分类的上线剧总数 */
    private Long cnt;

    public Long getId() {
        return id;
    }

    public void setId(Long id) {
        this.id = id;
    }

    public String getTitle() {
        return title;
    }

    public void setTitle(String title) {
        this.title = title;
    }

    public String getSlug() {
        return slug;
    }

    public void setSlug(String slug) {
        this.slug = slug;
    }

    public String getSubtitle() {
        return subtitle;
    }

    public void setSubtitle(String subtitle) {
        this.subtitle = subtitle;
    }

    public String getCoverKey() {
        return coverKey;
    }

    public void setCoverKey(String coverKey) {
        this.coverKey = coverKey;
    }

    public Integer getTotalEpisodes() {
        return totalEpisodes;
    }

    public void setTotalEpisodes(Integer totalEpisodes) {
        this.totalEpisodes = totalEpisodes;
    }

    public Long getHeat() {
        return heat;
    }

    public void setHeat(Long heat) {
        this.heat = heat;
    }

    public Long getHotScore() {
        return hotScore;
    }

    public void setHotScore(Long hotScore) {
        this.hotScore = hotScore;
    }

    public Long getCategoryId() {
        return categoryId;
    }

    public void setCategoryId(Long categoryId) {
        this.categoryId = categoryId;
    }

    public Integer getRn() {
        return rn;
    }

    public void setRn(Integer rn) {
        this.rn = rn;
    }

    public Long getCnt() {
        return cnt;
    }

    public void setCnt(Long cnt) {
        this.cnt = cnt;
    }
}
