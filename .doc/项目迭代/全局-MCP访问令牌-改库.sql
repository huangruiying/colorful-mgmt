-- MCP 访问令牌（2026-12-03 用户确认）：新增令牌表 geo_mcp_access_token，agent 调用 /mcp 时在请求头携带令牌。
--   可建多个、各自吊销，永不过期；表里只存令牌的 SHA-256 和前 12 位，明文只在创建时显示一次。
-- 只新建一张表，不改动已有的表和数据；表已存在时跳过，可重复执行。新库直接使用 001_init.sql，无需执行本脚本。
-- 先执行本脚本再发新代码：没有这张表时，「MCP 令牌」页面和 /mcp 入口会报错，其他功能不受影响。
SET NAMES utf8mb4;

CREATE TABLE IF NOT EXISTS geo_mcp_access_token (
    id BIGINT UNSIGNED NOT NULL AUTO_INCREMENT COMMENT '令牌 ID',
    token_name VARCHAR(64) NOT NULL COMMENT '令牌名称，写明给谁用，如“本机 Cursor”',
    token_hash CHAR(64) NOT NULL COMMENT '令牌明文的 SHA-256（十六进制小写），不保存明文',
    token_prefix VARCHAR(16) NOT NULL COMMENT '令牌明文的前 12 位，列表里辨认用',
    last_used_at DATETIME(3) NULL COMMENT '最后一次通过校验的时间，同一令牌一分钟内最多更新一次',
    revoked_at DATETIME(3) NULL COMMENT '吊销时间，非空表示已吊销；令牌不过期，只能手动吊销',
    created_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
    PRIMARY KEY (id),
    UNIQUE KEY uk_mcp_access_token_hash (token_hash)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='MCP 访问令牌：agent 调用 /mcp 时携带，只存哈希';
