#!/usr/bin/env python3
"""生成 docs/数据字典.xlsx。

改表结构（新增 Flyway 脚本）后重跑本脚本即可刷新字典：
    python3 scripts/gen_data_dictionary.py
依赖 openpyxl：pip3 install openpyxl
"""

from pathlib import Path

from openpyxl import Workbook
from openpyxl.styles import Alignment, Border, Font, PatternFill, Side
from openpyxl.utils import get_column_letter

ROOT = Path(__file__).resolve().parent.parent
TARGET = ROOT / "docs" / "数据字典.xlsx"

# 表清单：域, 表名, 中文名, 期次, 关键约束, 说明
TABLES = [
    ("用户", "app_user", "用户", "P0 已建 / P2 扩字段", "uk_app_user_phone；deleted 软删", "手机号即账号；P2 增加头像与最近登录"),
    ("内容", "category", "分类", "P2", "uk_category_name", "首页与筛选用的单层分类"),
    ("内容", "drama", "剧", "P2", "uk_drama_slug；idx_drama_status_hot", "剧主数据，热度与排序分在此"),
    ("内容", "episode", "集", "P2", "uk_episode_drama_no", "集与播放状态、解锁价格"),
    ("媒体", "transcode_task", "转码任务", "P1 已建", "idx_transcode_task_status", "Worker 抢占与重试载体"),
    ("用户", "favorite", "收藏", "P3", "uk_favorite_uid_drama", "字段待 P3 定稿"),
    ("用户", "play_record", "播放进度", "P3 已建", "uk_play_record_uid_episode；idx_play_record_uid_updated", "一条记录 = 某用户看某集的最新位置，不做流水"),
    ("交易", "coin_account", "金币账户", "P3", "uk_coin_account_uid；version 乐观锁", "字段待 P3 定稿"),
    ("交易", "coin_flow", "金币流水", "P3", "uk_coin_flow_biz", "只插入，biz_type + biz_id 防重复发币"),
    ("交易", "unlock_record", "解锁记录", "P3", "uk_unlock_uid_episode", "字段待 P3 定稿"),
    ("交易", "recharge_order", "充值订单", "P3", "uk_recharge_order_no", "字段待 P3 定稿"),
    ("运营", "tag", "标签", "P4", "uk_tag_name", "与 drama_tag 多对多"),
    ("运营", "drama_tag", "剧标签关联", "P4", "uk_drama_tag_drama_tag", "字段待 P4 定稿"),
    ("运营", "banner_slot", "运营位", "P4", "idx_banner_slot_position", "首页轮播与推荐位"),
    ("运营", "audit_log", "操作审计", "P4", "只插入", "后台敏感操作留痕"),
    ("埋点", "play_log", "播放明细", "P4", "按月分区，只插入", "完播率与内容分析"),
    ("埋点", "app_event", "前端行为埋点", "P10", "idx_event_name_time 等三条；白名单事件", "曝光与点击，P16 起带专题维度"),
    ("运营", "collection", "专题", "P15", "idx_collection_status_sort", "运营编排的一组剧，与 category 区别见 P15-01"),
    ("运营", "collection_item", "专题成员", "P15", "uk_item_collection_drama；idx_item_collection_sort", "专题内顺序与成员，整表替换"),
]

# 字段明细：表名, 字段, 类型, 允许空, 默认值, 中文含义, 索引/约束, 备注
FIELDS = [
    # app_event（P10-02 建，P16-01 加 collection_id）
    ("app_event", "id", "BIGINT UNSIGNED", "否", "自增", "主键", "PK", ""),
    ("app_event", "uid", "BIGINT UNSIGNED", "否", "0", "用户 ID", "idx_event_uid_time", "0 = 未登录也上报"),
    ("app_event", "name", "VARCHAR(32)", "否", "-", "事件名", "idx_event_name_time", "白名单 7 个，见 EventService.ALLOWED"),
    ("app_event", "drama_id", "BIGINT UNSIGNED", "否", "0", "剧 ID", "idx_event_drama_time", "0 = 与剧无关"),
    ("app_event", "collection_id", "BIGINT UNSIGNED", "否", "0", "专题 ID", "idx_event_collection_time", "P16-01 新增；0 = 与专题无关"),
    ("app_event", "episode_no", "INT", "否", "0", "集号", "", "0 = 不在具体集上"),
    ("app_event", "page", "VARCHAR(32)", "否", "", "上报页面", "", "home / theater / detail / play / collection / wallet"),
    ("app_event", "created_at", "DATETIME(3)", "否", "CURRENT_TIMESTAMP(3)", "发生时间", "三条 idx_event_*_time 的次列", "不分区，量级远小于 play_log"),
    # collection（P15-01）
    ("collection", "id", "BIGINT UNSIGNED", "否", "自增", "主键", "PK", ""),
    ("collection", "name", "VARCHAR(32)", "否", "-", "专题名", "", "如「先婚后爱」"),
    ("collection", "summary", "VARCHAR(120)", "是", "NULL", "一句话文案", "", "H5 专题页副标题"),
    ("collection", "cover_drama_id", "BIGINT UNSIGNED", "是", "NULL", "封面取哪部剧", "", "空则取排第一的成员"),
    ("collection", "sort", "INT", "否", "0", "专题间顺序", "idx_collection_status_sort", "小的在前"),
    ("collection", "status", "TINYINT", "否", "0", "状态", "idx_collection_status_sort", "0 草稿 1 上架"),
    ("collection", "created_at", "DATETIME(3)", "否", "当前时间", "创建时间", "", ""),
    ("collection", "updated_at", "DATETIME(3)", "否", "当前时间", "更新时间", "", "ON UPDATE 自动刷新"),
    # collection_item（P15-01）
    ("collection_item", "id", "BIGINT UNSIGNED", "否", "自增", "主键", "PK", ""),
    ("collection_item", "collection_id", "BIGINT UNSIGNED", "否", "-", "专题 ID", "uk_item_collection_drama", ""),
    ("collection_item", "drama_id", "BIGINT UNSIGNED", "否", "-", "剧 ID", "uk_item_collection_drama", "同一专题内不重复"),
    ("collection_item", "sort", "INT", "否", "0", "专题内顺序", "idx_item_collection_sort", "整表替换时按 10 递增"),
    ("collection_item", "created_at", "DATETIME(3)", "否", "当前时间", "入列时间", "", ""),
    # app_user
    # play_record（P3-01）
    ("play_record", "id", "BIGINT UNSIGNED", "否", "自增", "主键", "PK", ""),
    ("play_record", "uid", "BIGINT UNSIGNED", "否", "-", "用户 ID", "uk_play_record_uid_episode", ""),
    ("play_record", "drama_id", "BIGINT UNSIGNED", "否", "-", "剧 ID", "", "冗余，历史列表免 join"),
    ("play_record", "episode_id", "BIGINT UNSIGNED", "否", "-", "集 ID", "uk_play_record_uid_episode", ""),
    ("play_record", "episode_no", "INT", "否", "-", "集号", "", "冗余，前端跳转直接用"),
    ("play_record", "position_sec", "INT", "否", "0", "已看到第几秒", "", "只增不减"),
    ("play_record", "duration_sec", "INT", "否", "0", "该集时长（秒）", "", "上报时带"),
    ("play_record", "finished", "TINYINT", "否", "0", "是否看完", "", ">= 时长 90% 记 1，不回退"),
    ("play_record", "created_at", "DATETIME(3)", "否", "CURRENT_TIMESTAMP(3)", "创建时间", "", ""),
    ("play_record", "updated_at", "DATETIME(3)", "否", "CURRENT_TIMESTAMP(3)", "最近观看时间", "idx_play_record_uid_updated", "历史列表按此倒序"),
    ("app_user", "id", "BIGINT UNSIGNED", "否", "自增", "主键", "PK", ""),
    ("app_user", "phone", "VARCHAR(20)", "否", "-", "手机号", "uk_app_user_phone", "展示层脱敏为 138****1234"),
    ("app_user", "nickname", "VARCHAR(32)", "是", "NULL", "昵称", "", ""),
    ("app_user", "avatar_key", "VARCHAR(255)", "是", "NULL", "头像对象 key", "", "P2 新增"),
    ("app_user", "status", "TINYINT", "否", "1", "状态", "", "1 正常 2 封禁"),
    ("app_user", "last_login_at", "DATETIME(3)", "是", "NULL", "最近登录时间", "", "P2 新增"),
    ("app_user", "deleted", "TINYINT", "否", "0", "软删标记", "", "0 未删 1 已删；删号不释放手机号"),
    ("app_user", "created_at", "DATETIME(3)", "否", "当前时间", "创建时间", "", ""),
    ("app_user", "updated_at", "DATETIME(3)", "否", "当前时间", "更新时间", "", "ON UPDATE 自动刷新"),
    # category
    ("category", "id", "BIGINT UNSIGNED", "否", "自增", "主键", "PK", ""),
    ("category", "name", "VARCHAR(32)", "否", "-", "分类名", "uk_category_name", "如 都市 / 逆袭"),
    ("category", "sort", "INT", "否", "0", "展示顺序", "idx_category_status_sort", "小的在前"),
    ("category", "status", "TINYINT", "否", "1", "状态", "idx_category_status_sort", "1 启用 2 停用"),
    ("category", "created_at", "DATETIME(3)", "否", "当前时间", "创建时间", "", ""),
    ("category", "updated_at", "DATETIME(3)", "否", "当前时间", "更新时间", "", ""),
    # drama
    ("drama", "id", "BIGINT UNSIGNED", "否", "自增", "主键", "PK", "接口直接暴露"),
    ("drama", "title", "VARCHAR(64)", "否", "-", "剧名", "", ""),
    ("drama", "slug", "VARCHAR(64)", "否", "-", "英文短标识", "uk_drama_slug", "URL 与排查用"),
    ("drama", "subtitle", "VARCHAR(128)", "是", "NULL", "一句话卖点", "", ""),
    ("drama", "category_id", "BIGINT UNSIGNED", "是", "NULL", "分类 ID", "idx_drama_category", ""),
    ("drama", "cover_key", "VARCHAR(255)", "是", "NULL", "封面对象 key", "", "由 StorageKey.cover 生成"),
    ("drama", "description", "VARCHAR(2000)", "是", "NULL", "简介", "", ""),
    ("drama", "total_episodes", "INT", "否", "0", "总集数", "", "运营维护"),
    ("drama", "heat", "BIGINT", "否", "0", "累计热度", "", "Redis 增量定时回刷"),
    ("drama", "hot_score", "INT", "否", "0", "排序分", "idx_drama_status_hot", "热度 + 时间衰减"),
    ("drama", "status", "TINYINT", "否", "0", "状态", "idx_drama_status_hot", "0 草稿 1 上线 2 下线"),
    ("drama", "published_at", "DATETIME(3)", "是", "NULL", "首次上线时间", "", ""),
    ("drama", "created_at", "DATETIME(3)", "否", "当前时间", "创建时间", "", ""),
    ("drama", "updated_at", "DATETIME(3)", "否", "当前时间", "更新时间", "", ""),
    # episode
    ("episode", "id", "BIGINT UNSIGNED", "否", "自增", "主键", "PK", ""),
    ("episode", "drama_id", "BIGINT UNSIGNED", "否", "-", "所属剧 ID", "uk_episode_drama_no", ""),
    ("episode", "no", "INT", "否", "-", "集号", "uk_episode_drama_no", "从 1 开始"),
    ("episode", "title", "VARCHAR(64)", "是", "NULL", "集标题", "", ""),
    ("episode", "duration_sec", "INT", "否", "0", "时长（秒）", "", "转码完成后回填"),
    ("episode", "free", "TINYINT", "否", "0", "是否免费", "", "1 免费 0 需解锁"),
    ("episode", "coin_price", "BIGINT", "否", "0", "解锁单价（金币）", "", ""),
    ("episode", "source_key", "VARCHAR(255)", "是", "NULL", "源片对象 key", "", "由 StorageKey.source 生成"),
    ("episode", "status", "TINYINT", "否", "0", "状态", "idx_episode_drama_status", "0 待转码 1 可播 2 转码失败 3 已下架"),
    ("episode", "created_at", "DATETIME(3)", "否", "当前时间", "创建时间", "", ""),
    ("episode", "updated_at", "DATETIME(3)", "否", "当前时间", "更新时间", "", ""),
    # transcode_task
    ("transcode_task", "id", "BIGINT UNSIGNED", "否", "自增", "主键", "PK", ""),
    ("transcode_task", "drama_id", "BIGINT UNSIGNED", "否", "-", "剧 ID", "idx_transcode_task_drama", ""),
    ("transcode_task", "episode_no", "INT", "否", "-", "集号", "idx_transcode_task_drama", ""),
    ("transcode_task", "source_key", "VARCHAR(255)", "否", "-", "源文件对象 key", "", ""),
    ("transcode_task", "status", "TINYINT", "否", "0", "状态", "idx_transcode_task_status", "0 待处理 1 处理中 2 成功 3 失败"),
    ("transcode_task", "retry_count", "INT", "否", "0", "已重试次数", "", "上限 3"),
    ("transcode_task", "error_msg", "VARCHAR(500)", "是", "NULL", "最后一次失败原因", "", "截断 480 字"),
    ("transcode_task", "started_at", "DATETIME(3)", "是", "NULL", "开始处理时间", "", ""),
    ("transcode_task", "finished_at", "DATETIME(3)", "是", "NULL", "结束时间", "", ""),
    ("transcode_task", "created_at", "DATETIME(3)", "否", "当前时间", "创建时间", "", ""),
    ("transcode_task", "updated_at", "DATETIME(3)", "否", "当前时间", "更新时间", "", ""),
]

HEADER_FILL = PatternFill("solid", fgColor="1F3864")
HEADER_FONT = Font(color="FFFFFF", bold=True, size=11)
THIN = Side(style="thin", color="D9D9D9")
BORDER = Border(left=THIN, right=THIN, top=THIN, bottom=THIN)


def style_sheet(ws, widths, freeze="A2"):
    for index, width in enumerate(widths, start=1):
        ws.column_dimensions[get_column_letter(index)].width = width
    for cell in ws[1]:
        cell.fill = HEADER_FILL
        cell.font = HEADER_FONT
        cell.alignment = Alignment(horizontal="center", vertical="center")
    for row in ws.iter_rows(min_row=1, max_row=ws.max_row, max_col=len(widths)):
        for cell in row:
            cell.border = BORDER
            if cell.row > 1:
                cell.alignment = Alignment(vertical="center", wrap_text=True)
    ws.freeze_panes = freeze
    ws.auto_filter.ref = f"A1:{get_column_letter(len(widths))}{ws.max_row}"


def main():
    wb = Workbook()

    overview = wb.active
    overview.title = "总览"
    overview.append(["域", "表名", "中文名", "期次", "关键约束", "说明"])
    for row in TABLES:
        overview.append(list(row))
    style_sheet(overview, [10, 20, 16, 22, 38, 46])

    detail = wb.create_sheet("字段明细")
    detail.append(["表名", "中文表名", "字段", "类型", "允许空", "默认值", "中文含义", "索引/约束", "备注"])
    cn_names = {t[1]: t[2] for t in TABLES}
    for row in FIELDS:
        detail.append([row[0], cn_names.get(row[0], ""), *row[1:]])
    style_sheet(detail, [18, 12, 16, 18, 8, 12, 20, 30, 32])

    TARGET.parent.mkdir(parents=True, exist_ok=True)
    wb.save(TARGET)
    print(f"written: {TARGET}  tables={len(TABLES)} fields={len(FIELDS)}")


if __name__ == "__main__":
    main()