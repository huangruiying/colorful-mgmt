"""
MCP 第 2 步只读工具的真实服务回归：对本机 8010 的 /mcp 逐个调用只读工具，用真实 MySQL 数据核对返回结构。

核心流程：
    插入测试令牌 → 列工具 → 依次调用项目、诊断方案、诊断任务、诊断报告、内容与发布、平台登录的只读工具
    → 核对报告默认篇幅、任务快照与发布正文按约定去掉 → 吊销测试令牌 → 汇总通过与失败。
输入：
    环境变量 BASE_URL（默认 http://127.0.0.1:8010）；依赖本机容器 colorful-geo-mysql。
副作用：
    在 geo_mcp_access_token 插入一条名为“运行回归-MCP只读工具”的测试令牌，结束时吊销并保留，输出其 ID。
不负责：
    不调用会调用大模型的工具（suggest_project_profile、generate_diagnosis_questions、localize_diagnosis_questions），
    只确认它们已注册；不验证管理页的新建与吊销（需要后台登录）。令牌明文只在内存里，不打印。
用法：
    python3 .test/mcp-read-tools-check.py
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
MODEL_TOOLS = {"suggest_project_profile", "generate_diagnosis_questions", "localize_diagnosis_questions"}
DEFAULT_REPORT_SECTIONS = {"dashboard", "sample", "models", "advice", "issues"}
READ_TOOLS = {"list_projects", "suggest_project_profile", "list_diagnosis_plans", "get_diagnosis_plan",
              "generate_diagnosis_questions", "localize_diagnosis_questions", "list_diagnosis_tasks", "get_diagnosis_task",
              "list_diagnosis_task_results", "list_diagnosis_reports", "get_diagnosis_report", "list_optimized_contents",
              "get_optimized_content", "list_publish_platforms", "list_publish_records", "list_platform_login_statuses"}
results = []


def sql(statement):
    """
    功能:
        在本机 MySQL 容器里以 root 执行一条 SQL。
    作用:
        插入与吊销测试令牌、读回令牌 ID；root 密码只在容器内从环境变量读取，不经过本脚本。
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


def call(token, name, arguments=None):
    """
    功能:
        调用一个工具并解析它返回的业务结果。
    作用:
        把工具返回的 JSON 文本解析成对象，同时给出文本长度，用来核对篇幅；失败时记一条失败检查。
    参数:
        token:      令牌明文
        name:       工具名
        arguments:  工具参数，没有时为 None
    返回:
        (结果, 长度):   调用成功，结果是解析后的业务数据，长度是工具返回文本的字数
        (None, 0):      HTTP 失败或工具返回错误结果，已记为失败
    """
    status, response = rpc(token, "tools/call", {"name": name, "arguments": arguments or {}})
    result = (response or {}).get("result", {})
    if status != 200 or result.get("isError"):
        text = (result.get("content") or [{}])[0].get("text", "")
        check(False, f"{name} 调用失败：HTTP {status} {text[:120]}")
        return None, 0
    text = result["content"][0]["text"]
    return json.loads(text), len(text)


def check(condition, message):
    """
    功能:
        记录并打印一条检查结果。
    作用:
        汇总通过与失败数量，决定脚本退出码。
    参数:
        condition:  是否通过
        message:    检查说明
    返回:
        无
    """
    # 条件可能是列表等真值对象（如“列表非空”），统一转成真假再记录，汇总时才能计数
    passed = bool(condition)
    results.append(passed)
    print(("通过：" if passed else "失败：") + message)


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
        f"VALUES ('运行回归-MCP只读工具', '{digest}', '{plain[:12]}')")
    return sql(f"SELECT id FROM geo_mcp_access_token WHERE token_hash='{digest}'"), plain


def main():
    """
    功能:
        逐个调用只读工具并核对返回结构。
    作用:
        验证第 2 步只读工具在真实服务和数据上可用；结束时吊销测试令牌。
    参数:
        无
    返回:
        0:  全部检查通过
        1:  有检查失败
    """
    token_id, token = create_token()
    print(f"测试令牌 id={token_id}")
    try:
        # 1. 工具清单：16 个只读工具都在且标为只读，含三个调模型的工具（只确认注册，不调用）；只收集标为只读的工具名
        status, response = rpc(token, "tools/list")
        tools = response["result"]["tools"] if status == 200 else []
        read_only = {tool["name"] for tool in tools if tool.get("annotations", {}).get("readOnlyHint") is True}
        check(read_only == READ_TOOLS and MODEL_TOOLS <= read_only, f"只读工具 {len(read_only)} 个（共 {len(tools)} 个工具），含调模型的三个")

        # 2. 项目、诊断方案
        projects, _ = call(token, "list_projects", {"size": 3})
        check(projects is not None and "total" in projects, f"list_projects total={projects and projects['total']}")
        plans, _ = call(token, "list_diagnosis_plans", {"size": 3})
        check(plans is not None and plans["items"], f"list_diagnosis_plans total={plans and plans['total']}")
        if plans and plans["items"]:
            plan, _ = call(token, "get_diagnosis_plan", {"planId": plans["items"][0]["id"]})
            check(plan is not None and "questions" in plan, f"get_diagnosis_plan 问题 {plan and len(plan['questions'])} 个")

        # 3. 诊断任务：详情默认不带快照，要时才带
        tasks, _ = call(token, "list_diagnosis_tasks", {"size": 3})
        check(tasks is not None and tasks["items"], f"list_diagnosis_tasks total={tasks and tasks['total']}")
        if tasks and tasks["items"]:
            task_id = tasks["items"][0]["id"]
            task, task_size = call(token, "get_diagnosis_task", {"taskId": task_id})
            check(task is not None and "snapshot" not in task, f"get_diagnosis_task 默认不带快照（{task_size} 字）")
            full, full_size = call(token, "get_diagnosis_task", {"taskId": task_id, "includeSnapshot": True})
            check(full is not None and "snapshot" in full, f"get_diagnosis_task 要快照时带上（{full_size} 字）")
            task_results, _ = call(token, "list_diagnosis_task_results", {"taskId": task_id, "size": 2})
            check(task_results is not None and "items" in task_results,
                  f"list_diagnosis_task_results total={task_results and task_results['total']}")

        # 4. 诊断报告：默认只给大盘、概览和优化建议，篇幅受控；按部分读取
        reports, _ = call(token, "list_diagnosis_reports", {"status": "SUCCEEDED", "size": 3})
        check(reports is not None and reports["items"], f"list_diagnosis_reports（已完成）total={reports and reports['total']}")
        if reports and reports["items"]:
            report_id = reports["items"][0]["id"]
            report, size = call(token, "get_diagnosis_report", {"reportId": report_id})
            keys = set((report or {}).get("summary", {}).keys())
            check(report is not None and keys <= DEFAULT_REPORT_SECTIONS and size < 40000,
                  f"get_diagnosis_report 默认部分 {sorted(keys)}，{size} 字")
            brand, brand_size = call(token, "get_diagnosis_report", {"reportId": report_id, "sections": ["brand"]})
            check(brand is not None and set(brand.get("summary", {}).keys()) <= {"brand"},
                  f"get_diagnosis_report 只取 brand，{brand_size} 字")

        # 5. 内容与发布：发布记录列表的每一项都不能带正文
        contents, _ = call(token, "list_optimized_contents", {"size": 3})
        check(contents is not None and "items" in contents, f"list_optimized_contents total={contents and contents['total']}")
        if contents and contents["items"]:
            content, content_size = call(token, "get_optimized_content", {"contentId": contents["items"][0]["id"]})
            check(content is not None, f"get_optimized_content（{content_size} 字）")
        platforms, _ = call(token, "list_publish_platforms")
        check(platforms is not None and len(platforms) > 0, f"list_publish_platforms {platforms and len(platforms)} 个平台")
        records, records_size = call(token, "list_publish_records", {"size": 5})
        check(records is not None and all(item.get("publicationContent") is None for item in records["items"]),
              f"list_publish_records 不带正文（{records_size} 字，total={records and records['total']}）")

        # 6. 平台登录状态：每个平台都要有状态
        statuses, _ = call(token, "list_platform_login_statuses")
        check(statuses is not None and all("status" in item for item in statuses),
              f"list_platform_login_statuses {statuses and len(statuses)} 个平台")
    finally:
        # 7. 无论检查成败都吊销测试令牌，保留记录便于核对
        sql(f"UPDATE geo_mcp_access_token SET revoked_at = NOW(3) WHERE id={token_id} AND revoked_at IS NULL")
    passed = sum(results)
    print(f"合计：通过 {passed}，失败 {len(results) - passed}；测试令牌 id={token_id} 已吊销并保留")
    return 0 if passed == len(results) else 1


if __name__ == "__main__":
    sys.exit(main())
