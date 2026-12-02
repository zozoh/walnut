#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""at-view 自测：临时项目 + 本机 HTTP 检查，纯标准库。

用法（在仓库根或本目录执行）：

    python bin/at-view/at-view-selftest.py

临时项目建在工作区根的 `.tmp/at-view-selftest-<pid>/`，结束后删除。
覆盖 last 当前报告 + <ts> 保存报告、结构化 JSON、短字段/日期/长 SQL、
复制按钮、旧扁平报告、坏报告、越界路径；不访问外网；端口用 0 自动选。
"""

from __future__ import annotations

import base64
import importlib.util
import json
import os
import shutil
import sys
import threading
import traceback
import urllib.error
import urllib.request
from pathlib import Path
from typing import Any

HERE = Path(__file__).resolve().parent
WORKSPACE = HERE.parents[2]
TMP_ROOT = WORKSPACE / ".tmp"

PNG_1PX = base64.b64decode(
    "iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAQAAAC1HAwCAAAAC0lEQVR42mP8"
    "/x8AAusB9Y9ZlWQAAAAASUVORK5CYII=")


def load_module() -> Any:
    path = HERE / "at-view.py"
    spec = importlib.util.spec_from_file_location("at_view", str(path))
    if spec is None or spec.loader is None:
        raise RuntimeError("无法加载 %s" % path)
    module = importlib.util.module_from_spec(spec)
    sys.modules["at_view"] = module
    spec.loader.exec_module(module)
    return module


def write_text(path: Path, text: str) -> None:
    path.parent.mkdir(parents=True, exist_ok=True)
    path.write_text(text, encoding="utf-8", newline="\n")


def write_bytes(path: Path, data: bytes) -> None:
    path.parent.mkdir(parents=True, exist_ok=True)
    path.write_bytes(data)


def make_config(base: Path, name: str = "selftest") -> None:
    write_text(base / "atest.json", json.dumps({
        "version": 1,
        "project": name,
        "root": "atest",
        "instance": "L1",
        "test_domain": "selftest",
        "report_keep": 3,
    }, ensure_ascii=False, indent=2) + "\n")


def new_report(prefix: str, timestamp: str) -> dict[str, Any]:
    return {
        "schema": "atest-report/2",
        "timestamp": timestamp,
        "instance": "L1",
        "instance_source": "atest.json",
        "reset": True,
        "cleanup": "ok",
        "total": 2,
        "passed": 1,
        "failed": 1,
        "blocked": 0,
        "cases": [
            {
                "caseID": "CASE-001",
                "status": "passed",
                "duration_ms": 123,
                "evidence_dir": prefix + "/cases/CASE-001",
                "diff": [],
                "evidence": ["summary.txt", "stdout.txt", "result.json",
                             "nested.json", "empty.json", "empty-array.json",
                             "list.json", "scalar.json", "objects/snap.json"],
            },
            {
                "caseID": "CASE-002",
                "status": "failed",
                "duration_ms": 456,
                "evidence_dir": prefix + "/cases/CASE-002",
                "diff": [{"path": "items[0].nm", "expected": "A",
                          "actual": "B"}],
                "evidence": ["summary.txt", "stdout.txt", "result.json",
                             "01-checked.png", "evil.svg"],
            },
        ],
    }


def write_case_files(run: Path, full: bool) -> None:
    case1 = run / "cases" / "CASE-001"
    write_text(case1 / "summary.txt", "CASE-001 passed —— 与期望一致（123ms）\n")
    write_text(case1 / "stdout.txt", "hello\n")
    write_text(case1 / "result.json",
               '{"ok": false, "actual": {"nm": "A"}, "error": "boom"}\n')
    if full:
        write_text(case1 / "nested.json", json.dumps({
            "name": "nested",
            "items": [{"id": 1, "tags": ["a", "b"]}, {"id": 2}],
            "empty": {},
            "flag": False,
            "none": None,
        }, ensure_ascii=False, indent=2) + "\n")
        write_text(case1 / "empty.json", "{}\n")
        write_text(case1 / "empty-array.json", "[]\n")
        write_text(case1 / "list.json", "[1, 2]\n")
        write_text(case1 / "scalar.json", "42\n")
        write_text(case1 / "objects" / "snap.json", '{"nm": "A"}\n')

    case2 = run / "cases" / "CASE-002"
    write_text(case2 / "summary.txt",
               "CASE-002 failed —— diff: items[0].nm（456ms）\n")
    write_text(case2 / "stdout.txt", "expected A, got B\n")
    long_sql = "SELECT " + "x" * 3000
    write_text(case2 / "result.json", json.dumps({
        "ok": True,
        "actual": {
            "select": long_sql,
            "c1_disc_eta": "2026-09-20 00:00:00.000",
            "c1_disc_ata": "2026-09-20T00:00:00.000+08:00",
            "r1_disc_confirm": True,
            "short_text": "hello",
            "empty": {},
            "empty_list": [],
            "none": None,
            "filters": {"code": "^ATEST"},
            "rows": [1, 2],
        },
    }, ensure_ascii=False, indent=2) + "\n")
    if full:
        write_bytes(case2 / "01-checked.png", PNG_1PX)
        write_text(case2 / "evil.svg",
                   '<svg xmlns="http://www.w3.org/2000/svg"><script>alert(1)</script></svg>\n')


def report_md(title: str, suggestion: str = "") -> str:
    tail = ("\n## 建议\n\n%s\n" % suggestion) if suggestion else ""
    return ("# ATEST 报告 · %s\n\n- 结果：1 绿 / 1 红 / 0 blocked\n%s"
            % (title, tail))


def build_project(base: Path) -> None:
    make_config(base)
    report_dir = base / "atest" / "report"

    last = report_dir / "last"
    last_prefix = "atest/report/last"
    write_text(last / "report.json", json.dumps(
        new_report(last_prefix, "2026-01-02T02:02:02+08:00"),
        ensure_ascii=False, indent=2) + "\n")
    write_text(last / "report.md",
               report_md("last", "先看 CASE-002 的 01-checked.png，确认弹窗顺序。"))
    write_text(last / "actual.json", json.dumps(
        {"_meta": {"schema": "atest-actual/1",
                   "report": last_prefix + "/report.json"},
         "CASE-001": {"ok": True}}, ensure_ascii=False, indent=2) + "\n")
    write_case_files(last, full=True)

    saved_id = "20260101T010101"
    saved = report_dir / saved_id
    saved_prefix = "atest/report/" + saved_id
    write_text(saved / "report.json", json.dumps(
        new_report(saved_prefix, "2026-01-01T01:01:01+08:00"),
        ensure_ascii=False, indent=2) + "\n")
    write_text(saved / "report.md", report_md(saved_id, "保存报告的建议"))
    write_case_files(saved, full=False)

    legacy = {
        "schema": "atest-report/2",
        "timestamp": "2025-12-31T23:59:59+08:00",
        "instance": "L1",
        "total": 1,
        "passed": 1,
        "failed": 0,
        "blocked": 0,
        "cases": [{
            "caseID": "CASE-009",
            "status": "passed",
            "duration_ms": 10,
            "evidence_dir": "atest/report/20251231T235959/cases/CASE-009",
            "diff": [],
            "evidence": ["summary.txt"],
        }],
    }
    write_text(report_dir / "20251231T235959.json",
               json.dumps(legacy, ensure_ascii=False, indent=2) + "\n")
    write_text(report_dir / "20251231T235959" / "cases" / "CASE-009"
               / "summary.txt", "CASE-009 passed\n")

    write_text(report_dir / "20251230T000000" / "report.json", "{broken json\n")
    # 旧 latest.json 必须被忽略（它是上一代文件，不是当前报告）。
    write_text(report_dir / "latest.json", json.dumps(
        new_report("atest/report/latest", "2026-01-03T03:03:03+08:00"),
        ensure_ascii=False, indent=2) + "\n")
    write_bytes(report_dir / "archive" / "20250101T000000.zip", b"PK\x03\x04stub")
    write_text(base / "big.txt", "x" * (300 * 1024))


def build_last_only(base: Path) -> None:
    make_config(base, "last-only")
    report_dir = base / "atest" / "report"
    last = report_dir / "last"
    write_text(last / "report.json", json.dumps(
        new_report("atest/report/last", "2026-01-02T02:02:02+08:00"),
        ensure_ascii=False, indent=2) + "\n")
    write_case_files(last, full=False)


def build_saved_only(base: Path) -> None:
    make_config(base, "saved-only")
    report_dir = base / "atest" / "report"
    saved = report_dir / "20260101T010101"
    write_text(saved / "report.json", json.dumps(
        new_report("atest/report/20260101T010101", "2026-01-01T01:01:01+08:00"),
        ensure_ascii=False, indent=2) + "\n")
    write_case_files(saved, full=False)


def build_empty(base: Path) -> None:
    make_config(base, "empty")
    write_bytes(base / "atest" / "report" / "archive" / "old.zip", b"PK")


class Client:
    def __init__(self, port: int):
        self.base = "http://127.0.0.1:%d" % port
        self.opener = urllib.request.build_opener(
            urllib.request.ProxyHandler({}))

    def request(self, path: str, method: str = "GET") -> tuple[int, dict, bytes]:
        request = urllib.request.Request(self.base + path, method=method,
                                         data=b"" if method == "POST" else None)
        try:
            with self.opener.open(request, timeout=15) as response:
                return (response.status, dict(response.headers),
                        response.read())
        except urllib.error.HTTPError as exc:
            return (exc.code, dict(exc.headers), exc.read())


def check(condition: bool, message: str) -> None:
    if not condition:
        raise AssertionError(message)


def body_text(body: bytes) -> str:
    return body.decode("utf-8", errors="replace")


def run_http_checks(at_view: Any, base: Path) -> None:
    ctx = at_view.build_context(str(base), None)
    server = at_view.make_server(ctx, 0)
    server.quiet = True
    thread = threading.Thread(target=server.serve_forever,
                              kwargs={"poll_interval": 0.05}, daemon=True)
    thread.start()
    client = Client(int(server.server_address[1]))
    try:
        status, headers, body = client.request("/")
        check(status == 200, status)
        text = body_text(body)
        for needle in ("当前", "last · 2026-01-02 02:02:02",
                       "2026-01-01 01:01:01", "2025-12-31 23:59:59",
                       "20251231T235959", "坏报告", "归档"):
            check(needle in text, "index 缺少 %s" % needle)
        check('title="last"' in text, "列表缺 last 原始 ID title")
        check('title="20260101T010101"' in text, "列表缺保存报告原始 ID title")
        check("2026-01-03 03:03:03" not in text, "旧 latest.json 不应被显示")
        check(headers.get("Content-Security-Policy"), "缺 CSP")
        check(headers.get("X-Content-Type-Options") == "nosniff", "缺 nosniff")

        status, _, body = client.request("/?fragment=1")
        check(status == 200, status)
        check(body_text(body).startswith('<div class="detail-content"'),
              "fragment 不是右栏内容")
        check("<!doctype" not in body_text(body).lower(), "fragment 含整页")

        status, _, body = client.request("/r/last")
        text = body_text(body)
        check(status == 200, status)
        for needle in ("CASE-002", "items[0].nm", "先看 CASE-002",
                       "01-checked.png", "复现", "当前",
                       "last · 2026-01-02 02:02:02"):
            check(needle in text, "last detail 缺少 %s" % needle)
        check('title="last"' in text, "last 详情缺原始 ID title")
        check('title="2026-01-02T02:02:02+08:00"' in text,
              "last 详情缺原始 timestamp title")
        check('title="20260101T010101"' in text, "趋势缺上一份原始 ID title")
        check("2026-01-01 01:01:01" in text, "趋势上一份没格式化")

        status, _, body = client.request("/r/latest")
        check(status == 200, status)
        check("CASE-002" in body_text(body), "/r/latest 没指向 last")

        status, _, body = client.request("/r/last?fragment=1")
        check(status == 200, status)
        check(body_text(body).startswith('<div class="detail-content"'),
              "run fragment 不是右栏内容")
        check("<!doctype" not in body_text(body).lower(), "run fragment 含整页")

        status, _, body = client.request("/r/last/c/CASE-002?fragment=1")
        check(status == 200, status)
        check(body_text(body).startswith('<div class="detail-content"'),
              "case fragment 不是右栏内容")
        check("<!doctype" not in body_text(body).lower(), "case fragment 含整页")

        status, _, body = client.request("/r/last/c/CASE-002")
        text = body_text(body)
        check(status == 200, status)
        for needle in ("<img", "01-checked.png", "summary.txt", "复现",
                       "json-view", "ok: true", "json-section-title\">actual",
                       "json-key\">select", "json-string", "复制 JSON",
                       "原始 JSON", "c1_disc_eta", "c1_disc_ata",
                       "r1_disc_confirm", "short_text", "2026-09-20 00:00:00",
                       "json-inline-string",
                       "json-field\"><h3 class=\"json-key\">select"):
            check(needle in text, "last case 缺少 %s" % needle)
        check('title="2026-09-20 00:00:00.000"' in text,
              "日期原始值没进 title")
        check('title="2026-09-20T00:00:00.000+08:00"' in text,
              "ISO 原始值没进 title")
        check('json-field"><h3 class="json-key">c1_disc_eta'
              not in text, "短日期不应占代码块")
        check('json-key">short_text' in text, "短字符串没走单行")
        check('json-key">none' in text, "null 没走单行")
        check('json-key">empty</span>' in text, "空对象没走单行")
        check('json-key">empty_list' in text, "空数组没走单行")
        check('<details class="json-raw" open' not in text,
              "原始 JSON 不应默认展开")
        check('data-copy-label="复制 JSON"' in text, "缺少复制 JSON")
        check('data-copy-label="复制源码"' in text, "缺少复制源码")
        check('data-copy-src="/f/last/CASE-002/result.json"' in text,
              "result.json 缺复制地址")
        check('data-copy-src="/f/last/CASE-002/stdout.txt"' in text,
              "stdout.txt 缺复制地址")
        check('class="json-raw-actions"' in text,
              "原始 JSON 区缺复制/下载动作")
        check(("SELECT " + "x" * 3000) in text, "SQL 被截断")
        check('data-copy-src="/f/last/CASE-002/01-checked.png"'
              not in text, "图片不应有复制按钮")
        check('data-copy-src="/f/last/CASE-002/evil.svg"'
              not in text, "SVG 不应有复制按钮")

        status, _, body = client.request("/r/last/c/CASE-001")
        text = body_text(body)
        check(status == 200, status)
        for needle in ("objects/snap.json", "nested.json", "empty.json",
                       "empty-array.json", "list.json", "scalar.json",
                       "json-view", "json-branch", "json-empty",
                       "array · 2 项", "json-number\">42", "tags",
                       "ok: false", "badge failed", "boom",
                       "last · 2026-01-02 02:02:02"):
            check(needle in text, "last CASE-001 缺少 %s" % needle)
        check('title="last"' in text, "case 页缺原始 ID title")

        status, headers, body = client.request(
            "/f/last/CASE-002/01-checked.png")
        check(status == 200, status)
        check((headers.get("Content-Type") or "").startswith("image/png"),
              "图片 Content-Type 不对：%r" % headers.get("Content-Type"))
        check(body.startswith(b"\x89PNG"), "图片字节不对")

        status, headers, body = client.request("/f/last/CASE-002/evil.svg")
        check(status == 200, status)
        check(headers.get("Content-Type") == "application/octet-stream",
              "SVG 不应内联：%r" % headers.get("Content-Type"))
        check("attachment" in (headers.get("Content-Disposition") or ""),
              "SVG 应按附件下载")

        status, headers, body = client.request("/f/last/report.json")
        check(status == 200, status)
        check(json.loads(body_text(body))["schema"] == "atest-report/2",
              "raw report.json 不对")

        status, headers, body = client.request("/f/last/report.json",
                                               method="HEAD")
        check(status == 200, status)
        check(body == b"", "HEAD 文件不应有 body")
        check(int(headers.get("Content-Length") or 0) > 0,
              "HEAD 文件缺 Content-Length")

        status, _, body = client.request("/f/last/report.md")
        check(status == 200, status)
        check("先看 CASE-002" in body_text(body), "raw report.md 不对")

        status, _, body = client.request("/r/20260101T010101")
        check(status == 200, status)
        check("CASE-001" in body_text(body), "保存报告没渲染")

        status, _, body = client.request("/r/20251231T235959")
        check(status == 200, status)
        check("CASE-009" in body_text(body), "旧扁平报告没渲染")

        status, _, body = client.request("/r/20251230T000000")
        check(status == 200, status)
        check("报告读不出来" in body_text(body), "坏报告没有错误页")

        status, _, _ = client.request(
            "/f/last/CASE-002/%2e%2e/%2e%2e/atest.json")
        check(status == 404, ".. 越界应 404，实际 %d" % status)
        status, _, _ = client.request(
            "/f/last/CASE-002/%2e%2e%5creport.json")
        check(status == 404, "反斜杠越界应 404，实际 %d" % status)
        status, _, _ = client.request("/f/last/nope.txt")
        check(status == 404, "缺失文件应 404")

        status, _, body = client.request("/api/runs")
        check(status == 200, status)
        payload = json.loads(body_text(body))
        check(payload["latest"] == "last", payload.get("latest"))
        check(len(payload["reports"]) >= 4, "API 报告数不足")
        check(payload["reports"][0]["run"] == "last",
              "API 第一条应为 last")
        check(payload["reports"][0]["current"] is True,
              "API last current 应为 true")
        check(payload["reports"][0]["label"] == "2026-01-02 02:02:02",
              "API last label 应为格式化时间")
        check(payload["reports"][1]["current"] is False,
              "API 保存报告 current 应为 false")

        status, headers, body = client.request("/", method="HEAD")
        check(status == 200, status)
        check(body == b"", "HEAD 不应有 body")
        check(int(headers.get("Content-Length") or 0) > 0,
              "HEAD 缺 Content-Length")

        status, _, _ = client.request("/", method="POST")
        check(status == 405, "POST 应 405，实际 %d" % status)

        status, headers, body = client.request("/static/app.css")
        check(status == 200, status)
        check("text/css" in (headers.get("Content-Type") or ""), "CSS 类型不对")
        check(body.startswith(b":root"), "CSS 内容开头不对")
        css = body_text(body)
        check("max-height:240px" in css, "SQL pre 缺 240px 上限")
        check(".json-inline-string" in css, "短字段缺 inline 样式")
        check("html.js .copy-btn" in css, "复制按钮缺无 JS 隐藏规则")
        status, headers, body = client.request("/static/app.js")
        check(status == 200, status)
        check("javascript" in (headers.get("Content-Type") or ""), "JS 类型不对")
        check(body.startswith(b"(function"), "JS 内容开头不对")

        status, _, _ = client.request("/r/nope")
        check(status == 404, "未知报告应 404")

        preview = at_view.read_text_lossy(base / "big.txt")
        check(preview.truncated, "超过 256KB 应标 truncated")
        check(len(preview.text) <= at_view.MAX_TEXT_BYTES, "预览超过上限")
        check(at_view.read_text_lossy(
            base / "atest" / "report" / "last" / "cases" / "CASE-002"
            / "01-checked.png").binary, "PNG 应判为二进制")
        gbk = base / "gbk.txt"
        write_bytes(gbk, "中文".encode("gbk"))
        check(at_view.read_text_lossy(gbk).text == "中文", "GBK 兜底失败")

        check(at_view.human_time("20261202T234452") ==
              "2026-12-02 23:44:52", "run id 时间格式化失败")
        check(at_view.human_time("2026-09-20 00:00:00.000") ==
              "2026-09-20 00:00:00", "毫秒时间格式化失败")
        check(at_view.human_time("2026-09-20T00:00:00.000+08:00") ==
              "2026-09-20 00:00:00", "ISO 时区格式化失败")
        check(at_view.human_time("2026-09-20T00:00:00Z") ==
              "2026-09-20 00:00:00", "Z 时间格式化失败")
        check(at_view.human_time("SELECT " + "x" * 200) ==
              "SELECT " + "x" * 200, "长 SQL 不应被当成时间")
        check(at_view.human_time("2026-02-30 00:00:00") ==
              "2026-02-30 00:00:00", "非法日期应原样返回")
    finally:
        server.shutdown()
        server.server_close()
        thread.join(timeout=5)


def run_last_only_checks(at_view: Any, base: Path) -> None:
    ctx = at_view.build_context(str(base), None)
    runs = at_view.discover_runs(ctx)
    check(len(runs) == 1, "last-only 应该只有 1 个当前报告")
    check(runs[0].run_id == "last" and runs[0].current,
          "last-only 条目应是 current")
    server = at_view.make_server(ctx, 0)
    server.quiet = True
    thread = threading.Thread(target=server.serve_forever,
                              kwargs={"poll_interval": 0.05}, daemon=True)
    thread.start()
    client = Client(int(server.server_address[1]))
    try:
        status, _, body = client.request("/")
        text = body_text(body)
        check(status == 200, status)
        check("当前" in text, "last-only 缺当前标记")
        status, _, body = client.request("/r/last")
        check(status == 200, status)
        check("CASE-001" in body_text(body), "last-only 详情缺失")
        status, _, body = client.request("/r/latest")
        check(status == 200, status)
        check("CASE-001" in body_text(body), "/r/latest 没指向 last")
        status, _, body = client.request("/api/runs")
        payload = json.loads(body_text(body))
        check(payload["latest"] == "last", "last-only API latest 应为 last")
        check(payload["reports"][0]["current"] is True,
              "last-only API current 应为 true")
    finally:
        server.shutdown()
        server.server_close()
        thread.join(timeout=5)


def run_saved_only_checks(at_view: Any, base: Path) -> None:
    ctx = at_view.build_context(str(base), None)
    runs = at_view.discover_runs(ctx)
    check(len(runs) == 1, "saved-only 应该只有 1 个保存报告")
    check(runs[0].run_id == "20260101T010101" and not runs[0].current,
          "saved-only 条目不应是 current")
    server = at_view.make_server(ctx, 0)
    server.quiet = True
    thread = threading.Thread(target=server.serve_forever,
                              kwargs={"poll_interval": 0.05}, daemon=True)
    thread.start()
    client = Client(int(server.server_address[1]))
    try:
        status, _, body = client.request("/")
        text = body_text(body)
        check(status == 200, status)
        check("最新" in text, "saved-only 缺最新标记")
        check("当前" not in text, "saved-only 不应有当前标记")
        status, _, body = client.request("/r/latest")
        check(status == 200, status)
        check("CASE-001" in body_text(body), "/r/latest 没退回最近保存报告")
        status, _, _ = client.request("/r/last")
        check(status == 404, "没有 last 时 /r/last 应 404")
        status, _, body = client.request("/api/runs")
        payload = json.loads(body_text(body))
        check(payload["latest"] == "20260101T010101",
              "saved-only API latest 应指向保存报告")
    finally:
        server.shutdown()
        server.server_close()
        thread.join(timeout=5)


def run_empty_checks(at_view: Any, base: Path) -> None:
    ctx = at_view.build_context(str(base), None)
    server = at_view.make_server(ctx, 0)
    server.quiet = True
    thread = threading.Thread(target=server.serve_forever,
                              kwargs={"poll_interval": 0.05}, daemon=True)
    thread.start()
    client = Client(int(server.server_address[1]))
    try:
        status, _, body = client.request("/")
        text = body_text(body)
        check(status == 200, status)
        check("还没有报告" in text, "空项目缺少空状态")
        check("归档" in text, "空项目没有归档提示")
        status, _, body = client.request("/api/runs")
        check(status == 200, status)
        check(json.loads(body_text(body))["reports"] == [], "空项目 API 应为空")
    finally:
        server.shutdown()
        server.server_close()
        thread.join(timeout=5)


def main() -> int:
    tmp = TMP_ROOT / ("at-view-selftest-%d" % os.getpid())
    shutil.rmtree(tmp, ignore_errors=True)
    TMP_ROOT.mkdir(parents=True, exist_ok=True)
    try:
        at_view = load_module()
        project = tmp / "project"
        build_project(project)
        run_http_checks(at_view, project)

        last_only = tmp / "last-only"
        build_last_only(last_only)
        run_last_only_checks(at_view, last_only)

        saved_only = tmp / "saved-only"
        build_saved_only(saved_only)
        run_saved_only_checks(at_view, saved_only)

        empty = tmp / "empty"
        build_empty(empty)
        run_empty_checks(at_view, empty)

        print("at-view-selftest: OK")
        return 0
    except Exception:
        traceback.print_exc()
        print("at-view-selftest: FAIL（临时目录 %s）" % tmp, file=sys.stderr)
        return 1
    finally:
        shutil.rmtree(tmp, ignore_errors=True)


if __name__ == "__main__":
    sys.exit(main())
