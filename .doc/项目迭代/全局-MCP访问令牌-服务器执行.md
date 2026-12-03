# MCP 访问令牌 - 服务器执行步骤

新建 MCP 访问令牌表 `geo_mcp_access_token`，再发新代码。只新建一张表，不改动已有的表和数据，不用停服务。改库命令里直接带 SQL，不用往服务器传文件；SQL 即同目录 [全局-MCP访问令牌-改库.sql](全局-MCP访问令牌-改库.sql)：表已存在时跳过，可重复执行。本机库尚未执行。

顺序：先改库，再发新代码。没有这张表时，新代码仍能启动，但「MCP 令牌」页面和 `/mcp` 入口会报错；其他功能不受影响。

服务器目录按 `deploy/upload-code-to-server.sh` 的 `REMOTE_DIR`（`/root/colorful-geo-mgmt`）书写。

## 1. 服务器：改库（整段粘贴执行）

```bash
cd /root/colorful-geo-mgmt/deploy && docker compose -f docker-compose.yaml --env-file .env exec -T mysql \
  sh -c 'MYSQL_PWD="$MYSQL_ROOT_PASSWORD" exec mysql -uroot --default-character-set=utf8mb4 colorful_geo' <<'SQL' && echo MCP_TOKEN_MIGRATION_OK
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
SQL
```

看到 `MCP_TOKEN_MIGRATION_OK` 即成功。

## 2. 服务器：核对

```bash
cd /root/colorful-geo-mgmt/deploy && docker compose -f docker-compose.yaml --env-file .env exec -T mysql \
  sh -c 'MYSQL_PWD="$MYSQL_ROOT_PASSWORD" exec mysql -uroot colorful_geo -e "SHOW CREATE TABLE geo_mcp_access_token\G"'
```

能看到表结构、`uk_mcp_access_token_hash` 唯一键即可。

## 3. 发新代码

按平时的发布步骤上传代码并重新构建（`deploy/upload-code-to-server.sh`、`deploy/rebuild.sh`）。发布后在「基础配置 → MCP 令牌」新建令牌，用它连接 `/mcp`。

## 回滚

只回退代码时，这张表留着不影响旧代码。确实要删表时执行 `DROP TABLE geo_mcp_access_token;`，已发出的令牌全部失效。
