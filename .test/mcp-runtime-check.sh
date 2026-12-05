#!/usr/bin/env bash
# MCP 第 1 步真实服务回归：对本机 8010 发真实请求，令牌校验与最后使用时间核对 MySQL。
# 测试数据：在 geo_mcp_access_token 插入一条名为“运行回归-MCP测试”的令牌，结束时将其吊销并保留，报告列出 ID。
# 令牌明文只写入权限 600 的临时文件，不打印。依赖本机容器 colorful-geo-mysql。
# 用法：BASE_URL=http://127.0.0.1:8010 .test/mcp-runtime-check.sh
set -u
BASE_URL="${BASE_URL:-http://127.0.0.1:8010}"
TOKEN_FILE="$(mktemp)"  # 令牌明文的临时文件，结束时删除，不放进仓库目录
pass=0; fail=0
ok() { echo "通过：$1"; pass=$((pass+1)); }
ng() { echo "失败：$1"; fail=$((fail+1)); }
sql() { docker exec colorful-geo-mysql sh -c "MYSQL_PWD=\"\$MYSQL_ROOT_PASSWORD\" exec mysql -uroot --default-character-set=utf8mb4 -N colorful_geo -e \"$1\"" 2>/dev/null; }
mcp() { # $1 请求体 $2 令牌（可空） $3 额外请求头（可空）；输出 “状态码<TAB>响应体”
  local auth=(); [ -n "${2:-}" ] && auth=(-H "Authorization: Bearer $2")
  local extra=(); [ -n "${3:-}" ] && extra=(-H "$3")
  curl -s --noproxy '*' -o /tmp/mcp_body.$$ -w '%{http_code}' -X POST "$BASE_URL/mcp" \
    -H 'Content-Type: application/json' -H 'Accept: application/json, text/event-stream' -H 'MCP-Protocol-Version: 2025-06-18' \
    ${auth[@]+"${auth[@]}"} ${extra[@]+"${extra[@]}"} --data "$1"
  printf '\t'; cat /tmp/mcp_body.$$; rm -f /tmp/mcp_body.$$
}

# 0. 后台入口不受影响
code=$(curl -s --noproxy '*' -o /dev/null -w '%{http_code}' "$BASE_URL/admin/login.html"); [ "$code" = 200 ] && ok "登录页 200" || ng "登录页 $code"
code=$(curl -s --noproxy '*' -o /dev/null -w '%{http_code}' -H 'Accept: application/json' "$BASE_URL/mcp-access-tokens"); [ "$code" = 401 ] && ok "未登录访问令牌管理接口 401" || ng "未登录访问令牌管理接口 $code"
code=$(curl -s --noproxy '*' -o /dev/null -w '%{http_code}' -H 'Accept: application/json' "$BASE_URL/projects"); [ "$code" = 401 ] && ok "未登录访问项目接口 401" || ng "未登录访问项目接口 $code"

# 1. 无令牌、错误令牌 401
r=$(mcp '{"jsonrpc":"2.0","id":1,"method":"tools/list"}'); [ "${r%%$'\t'*}" = 401 ] && ok "无令牌 401" || ng "无令牌 ${r%%$'\t'*}"
hdr=$(curl -s --noproxy '*' -D - -o /dev/null -X POST "$BASE_URL/mcp" -H 'Content-Type: application/json' --data '{}' | tr -d '\r' | grep -i '^www-authenticate:')
[ "$hdr" = "WWW-Authenticate: Bearer" ] || [ "$hdr" = "www-authenticate: Bearer" ] && ok "401 带 WWW-Authenticate: Bearer" || ng "401 缺 WWW-Authenticate（$hdr）"
r=$(mcp '{"jsonrpc":"2.0","id":1,"method":"tools/list"}' "cmgmt_$(python3 -c 'print("x"*43)')"); [ "${r%%$'\t'*}" = 401 ] && ok "错误令牌 401" || ng "错误令牌 ${r%%$'\t'*}"

# 2. 插入测试令牌（明文不打印）
python3 - "$TOKEN_FILE" <<'PY'
import base64, hashlib, os, sys
plain = "cmgmt_" + base64.urlsafe_b64encode(os.urandom(32)).decode().rstrip("=")
with open(sys.argv[1], "w") as f: f.write(plain)
os.chmod(sys.argv[1], 0o600)
PY
TOKEN=$(cat "$TOKEN_FILE")
HASH=$(printf '%s' "$TOKEN" | shasum -a 256 | cut -d' ' -f1)
sql "INSERT INTO geo_mcp_access_token (token_name, token_hash, token_prefix) VALUES ('运行回归-MCP测试', '$HASH', '${TOKEN:0:12}');"
TOKEN_ID=$(sql "SELECT id FROM geo_mcp_access_token WHERE token_hash='$HASH';")
[ -n "$TOKEN_ID" ] && ok "插入测试令牌 id=$TOKEN_ID" || { ng "插入测试令牌"; exit 1; }

# 3. 握手、列工具、调用 list_projects
r=$(mcp '{"jsonrpc":"2.0","id":1,"method":"initialize","params":{"protocolVersion":"2025-06-18","capabilities":{},"clientInfo":{"name":"runtime-check","version":"0"}}}' "$TOKEN")
[ "${r%%$'\t'*}" = 200 ] && echo "${r#*$'\t'}" | python3 -c 'import json,sys; d=json.load(sys.stdin); assert d["result"]["serverInfo"]["name"]=="colorful-mgmt"' && ok "握手 200，服务名 colorful-mgmt" || ng "握手 ${r:0:200}"
r=$(mcp '{"jsonrpc":"2.0","id":2,"method":"tools/list"}' "$TOKEN")
names=$(echo "${r#*$'\t'}" | python3 -c 'import json,sys; print(",".join(t["name"] for t in json.load(sys.stdin)["result"]["tools"]))' 2>/dev/null)
case ",$names," in *,list_projects,*) ok "工具列表含 list_projects（共 $(echo "$names" | tr ',' '\n' | wc -l | tr -d ' ') 个）";; *) ng "工具列表：${names:-解析失败}";; esac
LAST1=$(sql "SELECT IFNULL(last_used_at,'NULL') FROM geo_mcp_access_token WHERE id=$TOKEN_ID;")
[ "$LAST1" != "NULL" ] && ok "最后使用时间已记录（MySQL 条件更新生效）" || ng "最后使用时间未记录"
r=$(mcp '{"jsonrpc":"2.0","id":3,"method":"tools/call","params":{"name":"list_projects","arguments":{"size":2}}}' "$TOKEN")
summary=$(echo "${r#*$'\t'}" | python3 -c '
import json,sys
res=json.load(sys.stdin)["result"]; page=json.loads(res["content"][0]["text"])
print("isError=%s total=%s items=%d page=%s size=%s" % (res["isError"], page["total"], len(page["items"]), page["page"], page["size"]))' 2>/dev/null)
case "$summary" in isError=False*size=2) ok "list_projects：$summary";; *) ng "list_projects：${summary:-解析失败 ${r:0:200}}";; esac
LAST2=$(sql "SELECT IFNULL(last_used_at,'NULL') FROM geo_mcp_access_token WHERE id=$TOKEN_ID;")
[ "$LAST1" = "$LAST2" ] && ok "一分钟内再次调用不重复写最后使用时间" || ng "一分钟内重复写了最后使用时间（$LAST1 → $LAST2）"
r=$(mcp '{"jsonrpc":"2.0","id":4,"method":"tools/call","params":{"name":"list_projects","arguments":{"size":500}}}' "$TOKEN")
echo "${r#*$'\t'}" | python3 -c 'import json,sys; assert json.load(sys.stdin)["result"]["isError"] is True' 2>/dev/null && ok "超出入参格式返回错误结果" || ng "超出入参格式：${r:0:200}"

# 4. 带 Origin 的浏览器请求 403
r=$(mcp '{"jsonrpc":"2.0","id":5,"method":"tools/list"}' "$TOKEN" 'Origin: https://evil.example'); [ "${r%%$'\t'*}" = 403 ] && ok "带 Origin 请求 403" || ng "带 Origin 请求 ${r%%$'\t'*}"

# 5. 令牌访问后台接口不放行
code=$(curl -s --noproxy '*' -o /dev/null -w '%{http_code}' -H "Authorization: Bearer $TOKEN" -H 'Accept: application/json' "$BASE_URL/projects"); [ "$code" = 401 ] && ok "MCP 令牌访问后台接口 401" || ng "MCP 令牌访问后台接口 $code"

# 6. 吊销后立即失效（吊销用 SQL 写入，管理接口的吊销需登录，另由页面验证）
sql "UPDATE geo_mcp_access_token SET revoked_at = NOW(3) WHERE id=$TOKEN_ID AND revoked_at IS NULL;"
r=$(mcp '{"jsonrpc":"2.0","id":6,"method":"tools/list"}' "$TOKEN"); [ "${r%%$'\t'*}" = 401 ] && ok "吊销后 401" || ng "吊销后 ${r%%$'\t'*}"

rm -f "$TOKEN_FILE"
echo "合计：通过 ${pass}，失败 ${fail}；测试令牌 id=${TOKEN_ID} 已吊销并保留"
[ "$fail" = 0 ]
