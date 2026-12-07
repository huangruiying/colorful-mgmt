-- 数据采集（2026-12-06 用户确认）：新建采集任务表 collect_task 和采集库 collect_item。
--   collect_task 一次采集一条；collect_item 帖子和评论都存，各平台同一种格式，平台特有的数据原样存 raw_data（JSON）。
-- 只新建两张表，不改动已有的表和数据；表已存在时跳过，可重复执行。新库直接使用 001_init.sql，无需执行本脚本。
-- collect_task 的 project_id 外键指向 geo_project_info，项目删除时置空，删除项目的代码不用改。
-- 先执行本脚本再发新代码：没有这两张表时，「采集任务」页面会报错、后台采集执行器领取任务时会记错误日志，其他功能不受影响。
SET NAMES utf8mb4;

-- 数据采集（2026-12-06 用户确认）：采集任务，一次采集一条；平台、方式、排序、时间范围、状态存枚举名
CREATE TABLE IF NOT EXISTS collect_task (
    id BIGINT UNSIGNED NOT NULL AUTO_INCREMENT COMMENT '采集任务ID',
    project_id BIGINT UNSIGNED NULL COMMENT '关联的项目ID，可为空；项目删除时置空',
    platform_type VARCHAR(64) NOT NULL COMMENT '平台枚举名，如 REDDIT',
    collect_method VARCHAR(32) NOT NULL COMMENT '采集方式枚举名，如 KEYWORD_SEARCH',
    keyword VARCHAR(200) NOT NULL COMMENT '搜索关键词',
    search_sort VARCHAR(32) NOT NULL COMMENT '搜索结果排序枚举名',
    search_time_range VARCHAR(32) NOT NULL COMMENT '搜索时间范围枚举名',
    max_posts INT UNSIGNED NOT NULL COMMENT '最多读取几个帖子，1 到 100',
    max_comments_per_post INT UNSIGNED NOT NULL COMMENT '每个帖子最多读取几条评论，0 到 50',
    status VARCHAR(32) NOT NULL COMMENT 'PENDING待执行 RUNNING执行中 SUCCEEDED成功 PARTIAL_FAILED部分失败 FAILED失败',
    found_post_count INT UNSIGNED NULL COMMENT '搜索页上找到的帖子数，还没搜完时为空',
    post_count INT UNSIGNED NOT NULL DEFAULT 0 COMMENT '已保存的帖子数',
    comment_count INT UNSIGNED NOT NULL DEFAULT 0 COMMENT '已保存的评论数',
    failed_post_count INT UNSIGNED NOT NULL DEFAULT 0 COMMENT '读取失败的帖子数，任务结束时写入',
    error_message VARCHAR(500) NULL COMMENT '失败或部分失败的原因，不含账号和页面正文',
    started_at DATETIME(3) NULL COMMENT '开始执行时间',
    finished_at DATETIME(3) NULL COMMENT '结束时间',
    created_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
    updated_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3),
    PRIMARY KEY (id),
    KEY idx_collect_task_status (status, id),
    CONSTRAINT fk_collect_task_project FOREIGN KEY (project_id) REFERENCES geo_project_info(id) ON DELETE SET NULL,
    CONSTRAINT chk_collect_task_status CHECK (status IN ('PENDING','RUNNING','SUCCEEDED','PARTIAL_FAILED','FAILED'))
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='数据采集任务';

-- 数据采集（2026-12-06 用户确认）：采集库，帖子和评论都存这里，各平台同一种格式；平台特有的数据原样存 raw_data
--   评论的上级、所属帖子指向本表的行，不建外键（同一条语句删除互相引用的行会被外键挡住），由同一事务内的保存顺序保证有效
CREATE TABLE IF NOT EXISTS collect_item (
    id BIGINT UNSIGNED NOT NULL AUTO_INCREMENT COMMENT '采集条目ID',
    collect_task_id BIGINT UNSIGNED NOT NULL COMMENT '属于哪次采集',
    item_type VARCHAR(32) NOT NULL COMMENT 'POST帖子 COMMENT评论',
    external_id VARCHAR(128) NOT NULL COMMENT '平台里的ID，同一次采集里不重复',
    parent_item_id BIGINT UNSIGNED NULL COMMENT '上级条目ID：评论挂在帖子或另一条评论下，帖子为空',
    post_item_id BIGINT UNSIGNED NULL COMMENT '所属帖子的条目ID，帖子为空',
    community VARCHAR(200) NULL COMMENT '所在版块，如 r/flashlight',
    author VARCHAR(200) NULL COMMENT '作者',
    title VARCHAR(500) NULL COMMENT '标题，评论没有',
    content LONGTEXT NULL COMMENT '正文',
    url VARCHAR(2048) NULL COMMENT '原文链接',
    published_at DATETIME(3) NULL COMMENT '在平台上的发布时间',
    score INT NULL COMMENT '得分',
    reply_count INT UNSIGNED NULL COMMENT '回复数：帖子是评论数',
    raw_data JSON NULL COMMENT '平台特有的原始数据，业务代码不读',
    created_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) COMMENT '保存时间',
    PRIMARY KEY (id),
    UNIQUE KEY uk_collect_item_task_external (collect_task_id, external_id),
    KEY idx_collect_item_task_type (collect_task_id, item_type, id),
    KEY idx_collect_item_post (post_item_id, id),
    CONSTRAINT fk_collect_item_task FOREIGN KEY (collect_task_id) REFERENCES collect_task(id),
    CONSTRAINT chk_collect_item_type CHECK (item_type IN ('POST','COMMENT'))
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='数据采集库：帖子和评论';
