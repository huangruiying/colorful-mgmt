"""
MCP 第 3 步写工具的真实服务回归：对本机 8010 的 /mcp 调用写工具，核对标注、写入结果和拒绝路径，不产生模型费用。

核心流程：
    插入测试令牌 → 核对 23 个工具和写工具的标注 → 新建测试项目 → 新建并整份覆盖测试方案
    → 发起诊断、重跑、生成报告、继续处理报告、优化文章各走一次“业务校验即拒绝”的路径，核对数据未变、没有新的模型调用
    → 吊销测试令牌 → 汇总通过与失败。
输入：
    环境变量 BASE_URL（默认 http://127.0.0.1:8010）、APP_LOG（服务日志路径，用来核对没有新的模型调用，可不填）；
    依赖本机容器 colorful-geo-mysql。
副作用：
    插入测试令牌（结束时吊销并保留）；新建一个名为“MCP回归测试项目（可删除）”的项目和一个测试方案，保留并输出 ID。
不负责：
    不发起真实诊断、不生成报告、不调用大模型（都有费用）；这些工具的成功路径由单测覆盖。令牌明文只在内存里，不打印。
用法：
    APP_LOG=<服务日志> python3 .test/mcp-write-tools-check.py
"""
import base64
import hashlib
import json
import os
import subprocess
import sys
import urllib.error
import urllib.request

BASE_URL = os.environ.get("BASE_URL", "http://127.0.0.1:8010")
APP_LOG = os.environ.get("APP_LOG")
WRITE_TOOLS = {"create_project": False, "save_diagnosis_plan": True, "start_diagnosis_task": False,
               "restart_diagnosis_task": True, "create_diagnosis_report": False, "continue_diagnosis_report": True,
               "optimize_content": False}
results = []


def sql(statement):
    """
    功能:
        在本机 MySQL 容器里以 root 执行一条 SQL。
    作用:
        插入与吊销测试令牌、读取核对用的计数和状态；root 密码只在容器内从环境变量读取。
    参数:
        statement:  要执行的 SQL
    返回:
        字符串:     去掉表头的输出，没有结果时为空字符串；执行失败时抛出 CalledProcessError
    """
    command = ["docker", "exec", "colorful-geo-mysql", "sh", "-c",
               'MYSQL_PWD="$MYSQL_ROOT_PASSWORD" exec mysql -uroot -N --default-character-set=utf8mb4 colorful_geo -e "$0"',
               statement]
    return subprocess.run(command, capture_output=True, text=True, check=True).stdout.strip()


def rpc(token, method, params=None):
    """
    功能:
        向 /mcp 发一个 JSON-RPC 请求。
    作用:
        按 agent 的方式带 Bearer 令牌与协议版本请求头；本机地址不走代理。
    参数:
        token:      令牌明文
        method:     JSON-RPC 方法，如 tools/list、tools/call
        params:     方法参数，没有时为 None
    返回:
        (200, JSON):        请求成功，第二项是响应体
        (其他状态码, None): HTTP 层失败，如 401、403
    """
    body = {"jsonrpc": "2.0", "id": 1, "method": method}
    if params is not None:
        body["params"] = params
    request = urllib.request.Request(BASE_URL + "/mcp", data=json.dumps(body).encode(), method="POST", headers={
        "Content-Type": "application/json", "Accept": "application/json, text/event-stream",
        "MCP-Protocol-Version": "2025-06-18", "Authorization": "Bearer " + token})
    opener = urllib.request.build_opener(urllib.request.ProxyHandler({}))
    try:
        with opener.open(request, timeout=60) as response:
            return response.status, json.loads(response.read().decode())
    except urllib.error.HTTPError as error:
        return error.code, None


def call(token, name, arguments):
    """
    功能:
        调用一个工具，返回是否出错和返回内容。
    作用:
        同时用于期望成功和期望被拒绝的调用，由调用方判断。
    参数:
        token:      令牌明文
        name:       工具名
        arguments:  工具参数
    返回:
        (False, 业务结果 JSON):  调用成功
        (True, 原因文本):        工具返回错误结果或 HTTP 失败
    """
    status, response = rpc(token, "tools/call", {"name": name, "arguments": arguments})
    result = (response or {}).get("result", {})
    text = (result.get("content") or [{}])[0].get("text", f"HTTP {status}")
    if status != 200 or result.get("isError"):
        return True, text
    return False, json.loads(text)


def check(condition, message):
    """
    功能:
        记录并打印一条检查结果。
    作用:
        汇总通过与失败数量，决定脚本退出码。
    参数:
        condition:  是否通过，可以是任意真值对象
        message:    检查说明
    返回:
        无
    """
    # 条件可能是列表等真值对象，统一转成真假再记录
    passed = bool(condition)
    results.append(passed)
    print(("通过：" if passed else "失败：") + message)


def model_call_count():
    """
    功能:
        统计服务日志里“模型调用开始”的行数。
    作用:
        前后对比，证明拒绝路径没有触发模型调用（没有费用）。
    参数:
        无
    返回:
        整数:   当前行数
        None:   没有提供服务日志路径，跳过这项核对
    """
    if not APP_LOG:
        return None
    with open(APP_LOG, encoding="utf-8", errors="replace") as log:
        return sum(1 for line in log if "模型调用开始" in line)


def create_token():
    """
    功能:
        插入一条测试令牌。
    作用:
        按系统的做法生成明文、只存 SHA-256 和前 12 位，供本轮请求使用；明文不打印。
    参数:
        无
    返回:
        (令牌 ID, 明文):    插入成功；插入失败时抛出 CalledProcessError
    """
    plain = "cmgmt_" + base64.urlsafe_b64encode(os.urandom(32)).decode().rstrip("=")
    digest = hashlib.sha256(plain.encode()).hexdigest()
    sql(f"INSERT INTO geo_mcp_access_token (token_name, token_hash, token_prefix) "
        f"VALUES ('运行回归-MCP写工具', '{digest}', '{plain[:12]}')")
    return sql(f"SELECT id FROM geo_mcp_access_token WHERE token_hash='{digest}'"), plain


def check_rejection(token, name, arguments, expected, data_query):
    """
    功能:
        调用一个写工具，期望在业务校验阶段被拒绝，且数据不变。
    作用:
        在不产生模型费用的前提下验证写工具接到了真实业务，拒绝原因能回到 agent。
    参数:
        token:      令牌明文
        name:       工具名
        arguments:  会被业务拒绝的参数
        expected:   拒绝原因里应包含的文字
        data_query: 调用前后各查一次、结果应相同的 SQL
    返回:
        无
    """
    before = sql(data_query)
    is_error, reason = call(token, name, arguments)
    after = sql(data_query)
    check(is_error and expected in reason and before == after, f"{name} 被拒绝且数据未变：{reason}")


def main():
    """
    功能:
        依次验证写工具的标注、成功写入和拒绝路径。
    作用:
        验证第 3 步写工具在真实服务和数据上可用，不产生模型费用；结束时吊销测试令牌。
    参数:
        无
    返回:
        0:  全部检查通过
        1:  有检查失败
    """
    token_id, token = create_token()
    print(f"测试令牌 id={token_id}")
    calls_before = model_call_count()
    try:
        # 1. 工具清单 23 个；写工具标为非只读，覆盖类标为破坏性
        status, response = rpc(token, "tools/list")
        tools = response["result"]["tools"] if status == 200 else []
        annotations = {tool["name"]: tool.get("annotations", {}) for tool in tools}
        write_flags = {name: notes.get("destructiveHint") for name, notes in annotations.items() if notes.get("readOnlyHint") is False}
        check(len(tools) == 23 and write_flags == WRITE_TOOLS, f"工具 {len(tools)} 个，写工具标注 {write_flags}")

        # 2. 新建测试项目（不调用模型）
        is_error, project = call(token, "create_project", {
            "name": "MCP回归测试项目（可删除）", "websiteUrl": "https://example.com", "industry": "测试",
            "coreFeatures": "用于验证 MCP 写工具", "targetAudience": "研发", "competitors": ["对照品牌"]})
        check(not is_error and project.get("id"), f"create_project 新建项目 id={None if is_error else project.get('id')}")
        if is_error:
            return finish(token_id)
        project_id = project["id"]

        # 3. 新建测试方案，再整份覆盖：渠道取一个已有方案的渠道，问题不提品牌
        _, existing = call(token, "list_diagnosis_plans", {"size": 1})
        _, existing_plan = call(token, "get_diagnosis_plan", {"planId": existing["items"][0]["id"]})
        channel_ids = existing_plan["channelIds"][:1]
        question = {"text": "外贸企业订舱平台怎么选？", "source": "MANUAL", "intent": "RECOMMENDATION",
                    "brandScope": "NON_BRAND", "language": "中文"}
        is_error, plan = call(token, "save_diagnosis_plan", {"name": "MCP回归测试方案", "projectId": project_id,
                                                              "repeatCount": 1, "channelIds": channel_ids, "questions": [question]})
        check(not is_error and len(plan.get("questions", [])) == 1, f"save_diagnosis_plan 新建方案 id={None if is_error else plan.get('id')}")
        if is_error:
            return finish(token_id)
        plan_id = plan["id"]
        second = dict(question, text="跨境物流服务商有哪些推荐？", region="东南亚")
        is_error, updated = call(token, "save_diagnosis_plan", {"planId": plan_id, "name": "MCP回归测试方案-覆盖", "projectId": project_id,
                                                                 "repeatCount": 2, "channelIds": channel_ids, "questions": [question, second]})
        check(not is_error and updated["id"] == plan_id and len(updated["questions"]) == 2 and updated["repeatCount"] == 2,
              "save_diagnosis_plan 整份覆盖：同一 ID，问题变为 2 个，重复次数变为 2")

        # 4. 发起诊断：提交标识不合法，业务拒绝，测试方案下不产生任务
        check_rejection(token, "start_diagnosis_task", {"planId": plan_id, "requestId": "not valid!"}, "提交标识",
                        f"SELECT COUNT(*) FROM geo_diagnosis_task WHERE plan_id={plan_id}")

        # 5. 重跑：对已成功的任务业务拒绝，任务状态不变
        succeeded_task = sql("SELECT id FROM geo_diagnosis_task WHERE status='SUCCEEDED' ORDER BY id LIMIT 1")
        check_rejection(token, "restart_diagnosis_task", {"taskId": int(succeeded_task)}, "仅失败或部分失败",
                        f"SELECT status FROM geo_diagnosis_task WHERE id={succeeded_task}")

        # 6. 生成报告：任务不存在，报告总数不变
        check_rejection(token, "create_diagnosis_report", {"diagnosisTaskId": 99999999}, "不存在",
                        "SELECT COUNT(*) FROM geo_diagnosis_report")

        # 7. 继续处理报告：已完成的报告不能“忽略失败继续”，状态不变
        succeeded_report = sql("SELECT id FROM geo_diagnosis_report WHERE status='SUCCEEDED' ORDER BY id LIMIT 1")
        check_rejection(token, "continue_diagnosis_report", {"reportId": int(succeeded_report), "action": "SKIP_FAILURES"}, "暂停",
                        f"SELECT CONCAT(status, '/', IFNULL(stage, '')) FROM geo_diagnosis_report WHERE id={succeeded_report}")

        # 8. 优化文章：要求参考资料的策略却没给资料，业务拒绝、不调用模型，内容优化记录数不变
        check_rejection(token, "optimize_content", {"title": "测试", "content": "正文", "strategies": ["CITE_SOURCES"]}, "参考资料",
                        "SELECT COUNT(*) FROM content_optimization_record")

        # 9. 以上拒绝路径都没有触发模型调用
        calls_after = model_call_count()
        if calls_before is None:
            print("跳过：未提供 APP_LOG，没有核对模型调用次数")
        else:
            check(calls_after == calls_before, f"本轮没有新的模型调用（日志里“模型调用开始” {calls_before} → {calls_after}）")
        print(f"测试数据：项目 id={project_id}，方案 id={plan_id}，保留，可在后台删除项目一并删除方案")
    finally:
        # 10. 无论检查成败都吊销测试令牌，保留记录便于核对
        sql(f"UPDATE geo_mcp_access_token SET revoked_at = NOW(3) WHERE id={token_id} AND revoked_at IS NULL")
    return finish(token_id)


def finish(token_id):
    """
    功能:
        输出汇总并给出退出码。
    作用:
        提前结束（新建项目或方案失败）和正常结束共用同一个汇总口径。
    参数:
        token_id:   测试令牌 ID，用于提示
    返回:
        0:  全部检查通过
        1:  有检查失败
    """
    passed = sum(results)
    print(f"合计：通过 {passed}，失败 {len(results) - passed}；测试令牌 id={token_id} 已吊销并保留")
    return 0 if passed == len(results) else 1


if __name__ == "__main__":
    sys.exit(main())
