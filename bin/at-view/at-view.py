#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""at-view — ATEST 报告的本地只读浏览器。

用法（在项目根执行，或由 `<root>/view.py` 转发）：

    python bin/at-view/at-view.py --dir .
    python bin/at-view/at-view.py --dir . --open
    python bin/at-view/at-view.py --dir . --port 0

默认只绑 `127.0.0.1:7710`；不提供 `--host`，报告与证据不外发。
读取 `<项目>/<root>/report/` 下的 report.json（新布局）与 <ts>.json（旧扁平），
不执行用例、不连实例、不修改任何报告。

依赖同仓库的 `bin/at-report/at-report.py`：用 importlib 按路径加载，复用它的
配置解析、报告发现、上一份与趋势计算——两边的“最新 / 上一份”规则只此一套。

安全边界：
- 只接 GET / HEAD；证据路径 resolve 后必须仍在 report 根内；
- 拒绝 `..`、NUL、反斜杠、盘符、逃逸 symlink；
- 文本一律 HTML 转义；SVG 不内联，按下载返回；
- 不请求外网，不加载 CDN。

退出码：0 正常停止；1 用法错误；2 环境不可用（缺 atest.json / at-report / 端口占用）。
"""

from __future__ import annotations

import argparse
import errno
import html
import importlib.util
import json
import mimetypes
import re
import sys
import threading
import time
import traceback
import urllib.parse
import webbrowser
from dataclasses import dataclass
from datetime import datetime
from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer
from pathlib import Path, PurePosixPath
from typing import Any, Iterable, cast

EXIT_OK = 0
EXIT_USAGE = 1
EXIT_ENV = 2

DEFAULT_HOST = "127.0.0.1"
DEFAULT_PORT = 7710
CONFIG_NAME = "atest.json"
REPORT_DIR_NAME = "report"
LAST_NAME = "last"
ARCHIVE_DIR = "archive"
MAX_TEXT_BYTES = 256 * 1024
#: JSON 证据要保住结构化内容（SQL 不截断），单独放宽到 4 MB
MAX_JSON_BYTES = 4 * 1024 * 1024
MAX_DIFF_CHARS = 4000
IMAGE_EXTS = {".png", ".jpg", ".jpeg", ".webp", ".gif"}
TEXT_EXTS = {".txt", ".log", ".md", ".json", ".xml", ".yaml", ".yml",
             ".ini", ".conf", ".csv", ".out", ".diff", ".sql"}
STATUS_LABEL = {"passed": "✅ passed", "failed": "❌ failed",
                "blocked": "⛔ blocked"}

CSP = ("default-src 'self'; connect-src 'self'; img-src 'self'; "
       "style-src 'self'; script-src 'self'; font-src 'self'; "
       "object-src 'none'; base-uri 'none'; form-action 'none'; "
       "frame-ancestors 'none'")

DESCRIPTION = "at-view — ATEST 报告的本地只读浏览器"
EPILOG = """示例:
  python bin/at-view/at-view.py --dir .
  python bin/at-view/at-view.py --dir . --open
  python bin/at-view/at-view.py --dir . --port 0
  python bin/at-view/at-view.py --dir . --root spec

说明:
  默认绑定 127.0.0.1:7710；--port 0 让系统自动选端口。
  --dir 缺省当前目录，并从该目录逐级向上找 atest.json。
  只读：不跑用例、不连实例、不改报告。
"""


# ---------------------------------------------------------------- 异常与参数

class EnvError(Exception):
    """环境不可用（退出码 2）。"""


class UsageError(Exception):
    """用法错误（退出码 1）。"""


class _Parser(argparse.ArgumentParser):
    """argparse 默认用退出码 2 报参数错误，与本工具的「2 = 环境问题」冲突。"""

    def error(self, message: str) -> None:
        print("at-view: %s（--help 看用法）" % message, file=sys.stderr)
        raise SystemExit(EXIT_USAGE)


def force_utf8_stdio() -> None:
    """Windows 控制台默认按 cp936 编码；管道里还要行缓冲，启动横幅才会立刻出现。"""
    for stream in (sys.stdout, sys.stderr):
        try:
            stream.reconfigure(encoding="utf-8", line_buffering=True)
        except (AttributeError, ValueError, OSError):
            try:
                stream.reconfigure(encoding="utf-8")
            except (AttributeError, ValueError, OSError):
                pass


# ---------------------------------------------------------------- 数据模型

@dataclass
class Project:
    dir: Path
    config: dict[str, Any]
    config_path: Path
    root: str
    report_dir: Path
    name: str


@dataclass
class Context:
    project: Project
    at_report: Any


@dataclass
class Run:
    run_id: str
    source: Path
    report: dict[str, Any] | None
    error: str = ""
    legacy: bool = False
    current: bool = False

    @property
    def ok(self) -> bool:
        return self.report is not None


@dataclass
class Evidence:
    name: str
    path: Path
    size: int
    is_image: bool


@dataclass
class TextPreview:
    text: str
    truncated: bool
    encoding: str
    binary: bool
    error: str = ""


# ---------------------------------------------------------------- 基础工具

def h(value: Any) -> str:
    """HTML 转义（属性与文本共用）。"""
    return html.escape("" if value is None else str(value), quote=True)


def truncate(text: Any, limit: int) -> str:
    raw = str(text or "").replace("\r", " ").replace("\n", " ")
    return raw if len(raw) <= limit else raw[:limit] + "…"


def fmt_size(size: int) -> str:
    if size < 1024:
        return "%d B" % size
    if size < 1024 * 1024:
        return "%.1f KB" % (size / 1024.0)
    return "%.1f MB" % (size / (1024.0 * 1024.0))


def is_under(path: Path, root: Path) -> bool:
    """path 解析后是否在 root 下；出错按“不在”处理。"""
    try:
        path.resolve().relative_to(root.resolve())
        return True
    except (ValueError, OSError):
        return False


def run_url(run_id: str) -> str:
    return "/r/" + urllib.parse.quote(run_id, safe="")


def case_url(run_id: str, case_id: str) -> str:
    return "%s/c/%s" % (run_url(run_id), urllib.parse.quote(case_id, safe=""))


def file_url(run_id: str, *parts: str) -> str:
    """构造 /f/ 路径；每段分别编码，保留段间的 /。"""
    segments: list[str] = [run_id]
    for part in parts:
        for piece in str(part).replace("\\", "/").split("/"):
            if piece:
                segments.append(piece)
    return "/f/" + "/".join(urllib.parse.quote(s, safe="") for s in segments)


_RUN_ID_TIME_RE = re.compile(r"^(\d{8})T(\d{6})(?:-\d+)?$")
_DATE_PREFIX_RE = re.compile(r"^\d{4}-\d{2}-\d{2}[ T]")


def human_time(value: Any) -> str:
    """把 run id / ISO / 空格日期 / 毫秒 / 时区转成 yyyy-MM-dd HH:mm:ss。

    解析不了（长 SQL、多行文本、非法日期）原样返回；只认明确的时间形状。
    """
    if not isinstance(value, str):
        return str(value)
    text = value.strip()
    if not text or "\n" in text or "\r" in text or len(text) > 64:
        return value
    match = _RUN_ID_TIME_RE.match(text)
    if match:
        try:
            parsed = datetime.strptime(match.group(1) + match.group(2),
                                       "%Y%m%d%H%M%S")
        except ValueError:
            return value
        return parsed.strftime("%Y-%m-%d %H:%M:%S")
    if not _DATE_PREFIX_RE.match(text):
        return value
    candidate = text.replace("Z", "+00:00")
    candidate = re.sub(r"([+-]\d{2})(\d{2})$", r"\1:\2", candidate)
    # Python 3.10 的 fromisoformat() 不认空格分隔；3.11+ 才接受。
    if " " in candidate:
        candidate = candidate.replace(" ", "T", 1)
    try:
        parsed = datetime.fromisoformat(candidate)
    except ValueError:
        return value
    return parsed.strftime("%Y-%m-%d %H:%M:%S")


def run_label(run_id: str) -> str:
    return human_time(run_id)


def report_time(report: dict[str, Any] | None, run_id: str) -> str:
    stamp = report.get("timestamp") if isinstance(report, dict) else None
    if isinstance(stamp, str) and stamp:
        return human_time(stamp)
    return run_label(run_id)


def run_display(run: Run) -> str:
    """展示用时间：当前 last 与历史报告都以报告 timestamp 为准。"""
    return report_time(run.report, run.run_id)


def run_ui_display(run: Run) -> str:
    """界面用当前报告标签：`last · <时间>`；历史报告只显示时间。"""
    label = run_display(run)
    if run.current and label != LAST_NAME:
        return "last · " + label
    return label


# ---------------------------------------------------------------- at-report 复用

def load_at_report() -> Any:
    """按路径加载同仓库的 at-report.py；它本身有 __main__ 保护。"""
    path = Path(__file__).resolve().parents[1] / "at-report" / "at-report.py"
    if not path.is_file():
        raise EnvError(
            "找不到 %s：at-view 依赖同仓库的 at-report 数据层；"
            "请保持 bin/at-view 与 bin/at-report 在一起" % path)
    spec = importlib.util.spec_from_file_location("at_report", str(path))
    if spec is None or spec.loader is None:
        raise EnvError("无法加载 %s" % path)
    module = importlib.util.module_from_spec(spec)
    sys.modules["at_report"] = module
    spec.loader.exec_module(module)
    return module


# ---------------------------------------------------------------- 项目与报告

def find_project(start: Path) -> Path:
    """从 start 逐级向上找 atest.json；找不到给可执行的提示。"""
    current = start.resolve()
    if current.is_file():
        current = current.parent
    for candidate in (current, *current.parents):
        if (candidate / CONFIG_NAME).is_file():
            return candidate
    raise EnvError(
        "从 %s 逐级向上没找到 %s：请在项目根执行，或用 --dir 指定项目目录"
        % (start, CONFIG_NAME))


def build_context(dir_arg: str, root_override: str | None) -> Context:
    start = Path(dir_arg).expanduser()
    if not start.exists():
        raise EnvError("目录不存在：%s" % start)
    if not start.is_dir():
        raise EnvError("不是目录：%s" % start)
    project_dir = find_project(start)
    at_report = load_at_report()
    try:
        config, config_path = at_report.load_config(project_dir)
        root = at_report.resolve_root(config, config_path, root_override)
    except at_report.EnvError as exc:
        raise EnvError(str(exc)) from exc
    except at_report.UsageError as exc:
        raise UsageError(str(exc)) from exc
    report_dir = project_dir / root / REPORT_DIR_NAME
    name = config.get("project")
    if not isinstance(name, str) or not name.strip():
        name = project_dir.name
    return Context(
        project=Project(
            dir=project_dir,
            config=config,
            config_path=config_path,
            root=root,
            report_dir=report_dir,
            name=name.strip(),
        ),
        at_report=at_report,
    )


def discover_runs(ctx: Context) -> list[Run]:
    """发现报告：last/ 当前报告 + <ts>/ 保存报告；旧 latest.json 忽略。"""
    at_report = ctx.at_report
    runs: list[Run] = []
    last_source = ctx.project.report_dir / LAST_NAME / "report.json"
    if last_source.is_file():
        try:
            report = at_report.load_report(last_source)
            error = ""
        except Exception as exc:
            report = None
            error = str(exc)
        runs.append(Run(run_id=LAST_NAME, source=last_source, report=report,
                        error=error, current=True))
    try:
        found = at_report.scan_runs(ctx.project.report_dir)
    except Exception:
        found = {}
    for run_id in sorted(found, reverse=True):
        source = found[run_id]
        legacy = not (source.name == "report.json"
                      and source.parent.name == run_id)
        try:
            report = at_report.load_report(source)
            error = ""
        except Exception as exc:
            report = None
            error = str(exc)
        runs.append(Run(run_id=run_id, source=source, report=report,
                        error=error, legacy=legacy))
    return runs


def latest_id(runs: list[Run]) -> str | None:
    return runs[0].run_id if runs else None


def find_run(runs: list[Run], run_id: str) -> Run | None:
    if run_id == "latest" and runs:
        return runs[0]
    for run in runs:
        if run.run_id == run_id:
            return run
    return None


def find_case(run: Run, case_id: str) -> dict[str, Any] | None:
    if not run.report:
        return None
    for case in run.report.get("cases") or []:
        if isinstance(case, dict) and str(case.get("caseID")) == case_id:
            return case
    return None


def archive_count(ctx: Context) -> int:
    folder = ctx.project.report_dir / ARCHIVE_DIR
    try:
        return sum(1 for p in folder.glob("*.zip") if p.is_file())
    except OSError:
        return 0


def count_for(ctx: Context, report: dict[str, Any] | None) -> tuple[int, int, int]:
    """计数走 at-report 的 counts；它坏了再退回本地同口径统计。"""
    if not isinstance(report, dict):
        return (0, 0, 0)
    try:
        passed, failed, blocked = ctx.at_report.counts(report)
        return (int(passed), int(failed), int(blocked))
    except Exception:
        return ctx_counts(report)


def ctx_counts(report: dict[str, Any]) -> tuple[int, int, int]:
    cases = report.get("cases") or []
    passed = sum(1 for c in cases if isinstance(c, dict)
                 and c.get("status") == "passed")
    failed = sum(1 for c in cases if isinstance(c, dict)
                 and c.get("status") == "failed")
    blocked = sum(1 for c in cases if isinstance(c, dict)
                  and c.get("status") == "blocked")
    return passed, failed, blocked


def total_ms(report: dict[str, Any] | None) -> int:
    if not isinstance(report, dict):
        return 0
    total = 0
    for case in report.get("cases") or []:
        if not isinstance(case, dict):
            continue
        value = case.get("duration_ms", 0)
        if isinstance(value, bool) or not isinstance(value, (int, float)):
            continue
        total += int(value)
    return total


def case_summary(ctx: Context, case: dict[str, Any]) -> str:
    try:
        return str(ctx.at_report.case_summary(ctx.project.dir, case))
    except Exception:
        return "—"


def case_dir(ctx: Context, run: Run, case: dict[str, Any]) -> Path | None:
    """定位一例证据目录：先 <run>/cases/<CASE-ID>，再 project/evidence_dir。"""
    case_id = str(case.get("caseID") or "")
    candidates: list[Path] = []
    if run.source.name == "report.json":
        candidates.append(run.source.parent / "cases" / case_id)
    evidence = case.get("evidence_dir")
    if isinstance(evidence, str) and evidence.strip():
        path = Path(evidence)
        candidates.append(path if path.is_absolute()
                          else ctx.project.dir / path)
    # 旧扁平报告的常见两种证据布局
    candidates.append(ctx.project.report_dir / run.run_id / "cases" / case_id)
    candidates.append(ctx.project.report_dir / run.run_id / case_id)
    root = ctx.project.report_dir
    for candidate in candidates:
        try:
            resolved = candidate.resolve()
        except OSError:
            continue
        if resolved.is_dir() and is_under(resolved, root):
            return resolved
    return None


def _safe_rel(name: Any) -> PurePosixPath | None:
    """证据文件相对名：只接受 report 内的 POSIX 相对路径。"""
    text = str(name or "").replace("\\", "/")
    if not text or "\x00" in text:
        return None
    path = PurePosixPath(text)
    if path.is_absolute():
        return None
    for part in path.parts:
        if part in ("", ".", "..") or ":" in part:
            return None
    return path


def list_evidence(ctx: Context, run: Run, case: dict[str, Any]) -> list[Evidence]:
    base = case_dir(ctx, run, case)
    if base is None:
        return []
    out: list[Evidence] = []
    seen: set[str] = set()

    def add(path: Path) -> None:
        try:
            resolved = path.resolve()
        except OSError:
            return
        if not resolved.is_file() or not is_under(resolved, base):
            return
        try:
            name = resolved.relative_to(base).as_posix()
        except ValueError:
            return
        if name in seen:
            return
        seen.add(name)
        try:
            size = resolved.stat().st_size
        except OSError:
            size = 0
        out.append(Evidence(name=name, path=resolved, size=size,
                            is_image=resolved.suffix.lower() in IMAGE_EXTS))

    names = case.get("evidence")
    if isinstance(names, list):
        for name in names:
            rel = _safe_rel(name)
            if rel is not None:
                add(base.joinpath(*rel.parts))
    if not out:
        try:
            for path in sorted(base.rglob("*")):
                if path.is_file():
                    add(path)
                if len(out) >= 300:
                    break
        except OSError:
            pass
    order = {"summary.txt": 0, "result.json": 1, "stdout.txt": 2,
             "stderr.txt": 3}
    out.sort(key=lambda item: (order.get(item.name, 10), item.name))
    return out


def read_text_lossy(path: Path, limit: int = MAX_TEXT_BYTES) -> TextPreview:
    """UTF-8 → UTF-16 BOM → GB18030 → replace；二进制返回 binary=True。"""
    try:
        size = path.stat().st_size
        with path.open("rb") as handle:
            raw = handle.read(limit + 1)
    except OSError as exc:
        return TextPreview("", False, "", False, str(exc))
    truncated = size > limit or len(raw) > limit
    if len(raw) > limit:
        raw = raw[:limit]
    if raw.startswith(b"\xff\xfe") or raw.startswith(b"\xfe\xff"):
        try:
            return TextPreview(raw.decode("utf-16"), truncated, "utf-16", False)
        except UnicodeDecodeError:
            pass
    if b"\x00" in raw[:8192]:
        return TextPreview("", truncated, "", True)
    for encoding in ("utf-8-sig", "gb18030"):
        try:
            return TextPreview(raw.decode(encoding), truncated, encoding, False)
        except UnicodeDecodeError:
            continue
    return TextPreview(raw.decode("utf-8", errors="replace"), truncated,
                       "utf-8/replace", False)


def report_md_path(ctx: Context, run: Run) -> Path:
    try:
        _, path = ctx.at_report.locate_run(ctx.project.report_dir,
                                           run.source, run.report)
        return Path(path)
    except Exception:
        if run.source.name == "report.json":
            return run.source.parent / "report.md"
        return ctx.project.report_dir / (run.source.stem + ".md")


def extract_suggestions(path: Path) -> str:
    preview = read_text_lossy(path)
    if preview.binary or preview.error:
        return ""
    text = preview.text.replace("\r\n", "\n").replace("\r", "\n")
    match = re.search(r"(?m)^##\s*建议\s*$", text)
    if not match:
        return ""
    tail = text[match.end():]
    nxt = re.search(r"(?m)^##\s", tail)
    if nxt:
        tail = tail[:nxt.start()]
    tail = re.sub(r"^（人/智能体补充；工具不写）\s*", "", tail.strip())
    return tail.strip()


def pretty_value(value: Any) -> str:
    try:
        text = json.dumps(value, ensure_ascii=False, indent=2)
    except (TypeError, ValueError):
        text = str(value)
    if len(text) > MAX_DIFF_CHARS:
        text = text[:MAX_DIFF_CHARS] + "\n…（截断）"
    return text


# ---------------------------------------------------------------- JSON 视图

_MISSING = object()


def json_short(value: Any) -> str:
    try:
        text = json.dumps(value, ensure_ascii=False)
    except (TypeError, ValueError):
        text = str(value)
    return text if len(text) <= 80 else text[:80] + "…"


def copy_button(src: str, label: str = "复制源码") -> str:
    """无 JS 时 CSS 隐藏；JS 加载后由 html.js 显示。"""
    return ('<button type="button" class="copy-btn" data-copy-src="%s"'
            ' data-copy-label="%s">%s</button>'
            % (h(src), h(label), h(label)))


def download_link(src: str) -> str:
    return '<a class="download-link" href="%s" download>下载原文件</a>' % h(src)


def json_inline_value(value: Any) -> str:
    """短字段的单行值：短字符串/日期/null/bool/数字；不套代码块。"""
    if value is None:
        return '<span class="json-null">null</span>'
    if value is True:
        return '<span class="json-bool">true</span>'
    if value is False:
        return '<span class="json-bool">false</span>'
    if isinstance(value, (int, float)):
        return '<span class="json-number">%s</span>' % h(json_short(value))
    if isinstance(value, str):
        text = value if value != "" else '""'
        if value:
            text = human_time(value)
        return ('<span class="json-inline-string" title="%s">%s</span>'
                % (h(value), h(text)))
    return '<span class="json-inline-string">%s</span>' % h(json_short(value))


def is_long_json_string(value: str) -> bool:
    return "\n" in value or "\r" in value or len(value) > 120


def json_scalar_html(value: Any) -> str:
    if isinstance(value, str):
        if is_long_json_string(value):
            return '<pre class="json-string">%s</pre>' % h(value)
        return json_inline_value(value)
    if value is None:
        return '<span class="json-null">null</span>'
    if value is True:
        return '<span class="json-bool">true</span>'
    if value is False:
        return '<span class="json-bool">false</span>'
    if isinstance(value, (int, float)):
        return '<span class="json-number">%s</span>' % h(json_short(value))
    return '<span class="json-string-inline">%s</span>' % h(json_short(value))


def json_kind_summary(value: Any) -> str:
    if isinstance(value, dict):
        return "object · %d 键" % len(value)
    return "array · %d 项" % len(value)


def json_row(key: str | None, value_html: str) -> str:
    if key is None:
        return ('<div class="json-row json-row-root">'
                '<span class="json-value">%s</span></div>' % value_html)
    return ('<div class="json-row"><span class="json-key">%s</span>'
            '<span class="json-value">%s</span></div>' % (h(key), value_html))


def render_json_node(value: Any, depth: int = 0, key: str | None = None,
                     open_default: bool = False) -> str:
    """通用 JSON 树：对象/数组用 details，顶层 open，深层折叠。"""
    if isinstance(value, dict):
        if not value:
            return json_row(key, '<span class="json-empty">{}</span>')
        body = "".join(
            render_json_node(item, depth + 1, str(name), False)
            for name, item in value.items())
        summary = ""
        if key is not None:
            summary += '<span class="json-key">%s</span>' % h(key)
        summary += '<span class="json-type">%s</span>' % h(
            json_kind_summary(value))
        return ('<details class="json-branch"%s><summary>%s</summary>'
                '<div class="json-body">%s</div></details>'
                % (" open" if open_default else "", summary, body))
    if isinstance(value, list):
        if not value:
            return json_row(key, '<span class="json-empty">[]</span>')
        body = "".join(
            render_json_node(item, depth + 1, "[%d]" % index, False)
            for index, item in enumerate(value))
        summary = ""
        if key is not None:
            summary += '<span class="json-key">%s</span>' % h(key)
        summary += '<span class="json-type">%s</span>' % h(
            json_kind_summary(value))
        return ('<details class="json-branch"%s><summary>%s</summary>'
                '<div class="json-body">%s</div></details>'
                % (" open" if open_default else "", summary, body))
    return json_row(key, json_scalar_html(value))


def render_json_field(key: str, value: Any, depth: int = 1) -> str:
    """actual / 其它字段的一级 key：短值一行，长字符串才用代码块。"""
    if isinstance(value, str):
        if is_long_json_string(value):
            return ('<div class="json-field"><h3 class="json-key">%s</h3>'
                    '<pre class="json-string">%s</pre></div>'
                    % (h(key), h(value)))
        return json_row(key, json_inline_value(value))
    if isinstance(value, dict) and not value:
        return json_row(key, '<span class="json-empty">{}</span>')
    if isinstance(value, list) and not value:
        return json_row(key, '<span class="json-empty">[]</span>')
    if isinstance(value, (dict, list)):
        return render_json_node(value, depth, key, True)
    return json_row(key, json_inline_value(value))


def json_head(item: Evidence, preview: TextPreview, actions: str,
              extra: str = "") -> str:
    encoding = preview.encoding or "?"
    return ('<div class="json-head"><div class="json-head-left">'
            '<span class="ev-name">%s</span>%s'
            '<span class="ev-size">%s · %s</span></div>'
            '<div class="json-actions">%s</div></div>'
            % (h(item.name), extra, h(fmt_size(item.size)), h(encoding),
               actions))


def json_raw(preview: TextPreview, actions: str = "") -> str:
    note = ""
    if preview.truncated:
        note = ('<p class="truncated">JSON 文件超过 4 MB，原始视图已截断；'
                '复制/下载会取完整文件。</p>')
    return ('<details class="json-raw"><summary>原始 JSON</summary>%s'
            '<pre>%s</pre>%s</details>'
            % (note, h(preview.text), actions))


def is_result_json(data: Any) -> bool:
    return isinstance(data, dict) and ("ok" in data or "actual" in data)


def ok_badge(value: Any) -> str:
    if value is True:
        return '<span class="badge passed">ok: true</span>'
    if value is False:
        return '<span class="badge failed">ok: false</span>'
    if value is _MISSING:
        return '<span class="badge neutral">ok: —</span>'
    return '<span class="badge neutral">ok: %s</span>' % h(json_short(value))


def render_json_evidence(item: Evidence, preview: TextPreview,
                         raw_url: str) -> str:
    """result.json 按 {ok, actual} 特判；其它 JSON 走通用树。"""
    if preview.binary or preview.error:
        return render_text_evidence(item, preview, raw_url, opened=True)
    try:
        data = json.loads(preview.text)
    except (TypeError, ValueError) as exc:
        note = ('<p class="notice">JSON 解析失败：%s</p>' % h(exc))
        return render_text_evidence(item, preview, raw_url, opened=True,
                                    note=note)
    if is_result_json(data):
        return render_result_json(data, item, preview, raw_url)
    return render_generic_json(data, item, preview, raw_url)


def render_result_json(data: dict[str, Any], item: Evidence,
                       preview: TextPreview, raw_url: str) -> str:
    ok = data.get("ok", _MISSING)
    actions = copy_button(raw_url, "复制 JSON") + download_link(raw_url)
    head = json_head(item, preview, actions, ok_badge(ok))
    parts = ['<div class="json-section-title">actual</div>']
    actual = data.get("actual", _MISSING)
    if actual is _MISSING:
        parts.append('<span class="json-empty">actual 缺失</span>')
    elif isinstance(actual, dict):
        if not actual:
            parts.append('<span class="json-empty">{}</span>')
        else:
            parts.extend(render_json_field(str(key), value, 1)
                         for key, value in actual.items())
    elif isinstance(actual, str):
        parts.append('<pre class="json-string">%s</pre>' % h(actual))
    elif isinstance(actual, list):
        parts.append(render_json_node(actual, 0, None, True))
    else:
        parts.append('<div class="json-value">%s</div>'
                     % json_scalar_html(actual))
    extras = [(str(key), value) for key, value in data.items()
              if key not in ("ok", "actual")]
    if extras:
        parts.append('<div class="json-section-title">其它字段</div>')
        parts.extend(render_json_field(key, value, 1)
                     for key, value in extras)
    view = '<div class="json-view">%s</div>' % "".join(parts)
    raw_actions = ('<div class="json-raw-actions">%s%s</div>'
                   % (download_link(raw_url), copy_button(raw_url)))
    return ('<div class="evidence-text json-evidence">%s%s%s</div>'
            % (head, view, json_raw(preview, raw_actions)))


def render_generic_json(data: Any, item: Evidence, preview: TextPreview,
                        raw_url: str) -> str:
    actions = copy_button(raw_url, "复制源码") + download_link(raw_url)
    head = json_head(item, preview, actions)
    view = '<div class="json-view">%s</div>' % render_json_node(
        data, 0, None, True)
    return ('<div class="evidence-text json-evidence">%s%s%s</div>'
            % (head, view, json_raw(preview)))


def render_text_evidence(item: Evidence, preview: TextPreview,
                         raw_url: str, *, opened: bool = False,
                         note: str = "") -> str:
    if preview.binary:
        return ('<details class="evidence-text"%s>'
                '<summary><span class="ev-name">%s</span>'
                '<span class="ev-size">%s · 二进制</span></summary>'
                '<p class="notice">二进制文件，请下载查看。</p>'
                '<p class="ev-raw">%s</p></details>'
                % (" open" if opened else "", h(item.name),
                   h(fmt_size(item.size)), download_link(raw_url)))
    if preview.error:
        return ('<details class="evidence-text"%s>'
                '<summary><span class="ev-name">%s</span>'
                '<span class="ev-size">读不出来</span></summary>'
                '<p class="notice">%s</p>'
                '<p class="ev-raw">%s</p></details>'
                % (" open" if opened else "", h(item.name),
                   h(preview.error), download_link(raw_url)))
    text = preview.text
    truncated = preview.truncated
    if len(text) > MAX_TEXT_BYTES:
        text = text[:MAX_TEXT_BYTES] + "\n…（截断）"
        truncated = True
    trunc_html = ('<p class="truncated">已截断：只显示前 256 KB，'
                  '下载看全文。</p>' if truncated else "")
    return f"""
<details class="evidence-text"{" open" if opened else ""}>
  <summary><span class="ev-name">{h(item.name)}</span>
    <span class="ev-size">{h(fmt_size(item.size))} · {h(preview.encoding)}</span></summary>
  {note}
  {trunc_html}
  <pre>{h(text)}</pre>
  <p class="ev-raw">{download_link(raw_url)}{copy_button(raw_url)}</p>
</details>"""


# ---------------------------------------------------------------- 渲染：公共

def status_badge(status: Any) -> str:
    key = str(status or "")
    label = STATUS_LABEL.get(key, key or "?")
    return '<span class="badge %s">%s</span>' % (h(key), h(label))


def counts_html(ctx: Context, report: dict[str, Any] | None) -> str:
    passed, failed, blocked = count_for(ctx, report)
    return ('<span class="count ok" title="passed">%d</span>'
            '<span class="count bad" title="failed">%d</span>'
            '<span class="count warn" title="blocked">%d</span>'
            % (passed, failed, blocked))


def render_counts_summary(ctx: Context, report: dict[str, Any] | None) -> str:
    passed, failed, blocked = count_for(ctx, report)
    return "%d 绿 / %d 红 / %d blocked" % (passed, failed, blocked)


def render_sidebar(ctx: Context, runs: list[Run],
                   selected_id: str | None) -> str:
    project = ctx.project
    latest = runs[0] if runs else None
    has_current = any(run.current for run in runs)
    latest_line = "还没有报告"
    latest_title = ""
    if latest is not None:
        latest_title = ' title="%s"' % h(latest.run_id)
        if latest.ok:
            latest_line = "%s %s · %s" % (
                "当前" if latest.current else "最新",
                run_ui_display(latest),
                render_counts_summary(ctx, latest.report))
        else:
            latest_line = "%s %s · 报告读不出来" % (
                "当前" if latest.current else "最新", run_ui_display(latest))
    archive = archive_count(ctx)
    cards = "\n".join(render_run_card(ctx, run, latest_id(runs), selected_id,
                                      has_current)
                      for run in runs)
    if not cards:
        cards = (
            '<div class="empty-list">'
            '<p>还没有报告。</p>'
            '<p>先在项目根跑：</p>'
            '<code>python %s/run.py</code>'
            '</div>' % h(project.root)
        )
    archive_line = ""
    if archive:
        archive_line = ('<div class="archive-note">归档 %d 份'
                        '（archive/*.zip，暂不支持在线预览）</div>' % archive)
    rel_report = ctx.at_report.rel(project.dir, project.report_dir)
    return f"""
<header class="sidebar-head">
  <div class="brand"><span class="brand-mark">AT</span> ATEST 报告</div>
  <div class="project">{h(project.name)}</div>
  <div class="sub">根 {h(project.root)} · {len(runs)} 份报告</div>
  <div class="latest-line"{latest_title}>{h(latest_line)}</div>
</header>
<nav class="runs" aria-label="报告列表">
{cards}
</nav>
<footer class="sidebar-foot">
  {archive_line}
  <div class="foot-row"><a href="/" data-refresh>刷新列表</a>
    <span class="muted">只读 · 本机</span></div>
  <div class="foot-path" title="{h(rel_report)}">{h(rel_report)}</div>
</footer>
"""


def render_run_card(ctx: Context, run: Run, latest: str | None,
                    selected: str | None, has_current: bool) -> str:
    is_latest = run.run_id == latest
    classes = ["run-card"]
    if run.run_id == selected:
        classes.append("selected")
    if run.current:
        classes.append("current")
    if not run.ok:
        classes.append("broken")
    aria = ' aria-current="page"' if run.run_id == selected else ""
    data_latest = ' data-latest="1"' if is_latest else ' data-latest="0"'
    badges = []
    if run.current:
        badges.append('<span class="badge current">当前</span>')
    elif is_latest and not has_current:
        badges.append('<span class="badge latest">最新</span>')
    if run.legacy:
        badges.append('<span class="badge legacy">旧布局</span>')
    if not run.ok:
        badges.append('<span class="badge broken">坏报告</span>')
    if run.ok:
        passed, failed, blocked = count_for(ctx, run.report)
        duration = ctx.at_report.fmt_duration(total_ms(run.report))
        images = count_images(ctx, run)
        shots = ('<span class="shots">🖼 %d</span>' % images) if images else ""
        body = f"""
  <div class="run-card-top">
    <span class="run-id" title="{h(run.run_id)}">{h(run_ui_display(run))}</span>
    <span class="badges">{''.join(badges)}</span>
  </div>
  <div class="run-meta">
    <span>{h(run.report.get("instance") or "?")}</span>
    <span>{h(duration)}</span></div>
  <div class="run-counts">{counts_html(ctx, run.report)}{shots}</div>
"""
    else:
        body = f"""
  <div class="run-card-top">
    <span class="run-id" title="{h(run.run_id)}">{h(run_ui_display(run))}</span>
    <span class="badges">{''.join(badges)}</span>
  </div>
  <div class="run-error">{h(truncate(run.error, 160))}</div>
"""
    return (f'<a class="{" ".join(classes)}" href="{run_url(run.run_id)}"'
            f' data-pane="run" data-run="{h(run.run_id)}"{data_latest}{aria}>'
            f'{body}</a>')


def count_images(ctx: Context, run: Run) -> int:
    if not run.report:
        return 0
    total = 0
    for case in run.report.get("cases") or []:
        if not isinstance(case, dict):
            continue
        base = case_dir(ctx, run, case)
        if base is None:
            continue
        try:
            for path in base.rglob("*"):
                if path.is_file() and path.suffix.lower() in IMAGE_EXTS:
                    total += 1
                if total >= 999:
                    return total
        except OSError:
            continue
    return total


def render_page(ctx: Context, runs: list[Run], selected_id: str | None,
                view: str, title: str, detail: str) -> str:
    return """<!doctype html>
<html lang="zh-CN">
<head>
<meta charset="utf-8">
<meta name="viewport" content="width=device-width, initial-scale=1">
<title>%s</title>
<link rel="stylesheet" href="/static/app.css">
</head>
<body class="view-%s">
<div class="layout">
<aside class="sidebar">
%s
</aside>
<main class="detail" id="detail">%s</main>
</div>
<script src="/static/app.js" defer></script>
</body>
</html>
""" % (h(title), h(view), render_sidebar(ctx, runs, selected_id), detail)


def detail_open(view: str, title: str, run_id: str = "") -> str:
    return ('<div class="detail-content" data-view="%s" data-run-id="%s"'
            ' data-title="%s">' % (h(view), h(run_id), h(title)))


# ---------------------------------------------------------------- 渲染：列表 / 详情

def render_empty_index(ctx: Context) -> str:
    archive = archive_count(ctx)
    notice = ""
    if archive:
        notice = ('<p class="notice">archive/ 里有 %d 份归档（zip），'
                  '暂不支持在线预览。</p>' % archive)
    if not ctx.project.report_dir.is_dir():
        notice += ('<p class="notice">报告目录还不存在：'
                   '<code>%s</code>。先跑一次测试。</p>'
                   % h(ctx.at_report.rel(ctx.project.dir,
                                         ctx.project.report_dir)))
    return (detail_open("index", "ATEST · %s" % ctx.project.name) + f"""
<section class="empty-state">
  <div class="eyebrow">ATEST</div>
  <h1>还没有报告</h1>
  <p>在项目根跑一次集成测试，报告会出现在
     <code>{h(ctx.project.root)}/report/</code>。</p>
  <pre class="command">python {h(ctx.project.root)}/run.py</pre>
  {notice}
  <p class="muted">这个页面只读报告与证据，不执行用例、不连接实例。</p>
</section>
</div>""")


def render_error_detail(view: str, title: str, message: str,
                        run_id: str = "", link: str = "/",
                        link_text: str = "返回报告列表") -> str:
    return (detail_open(view, title, run_id) + f"""
<section class="empty-state error-card">
  <div class="eyebrow">at-view</div>
  <h1>{h(title)}</h1>
  <p>{h(message)}</p>
  <p><a href="{h(link)}">{h(link_text)}</a></p>
  <p class="muted">只读报告浏览器；不执行用例、不连接实例。</p>
</section>
</div>""")


def render_run_detail(ctx: Context, run: Run, runs: list[Run],
                      view: str) -> str:
    is_latest = run.run_id == latest_id(runs)
    has_current = any(item.current for item in runs)
    display_run = run_ui_display(run)
    title = ("ATEST · %s" % ctx.project.name
             if view == "index"
             else "%s · ATEST · %s" % (display_run, ctx.project.name))
    if not run.ok:
        return render_error_detail(
            view, "报告读不出来", run.error or "报告 JSON 无法解析",
            run_id=run.run_id, link="/", link_text="返回报告列表")
    report = run.report
    assert report is not None
    passed, failed, blocked = count_for(ctx, report)
    duration = ctx.at_report.fmt_duration(total_ms(report))
    instance = report.get("instance") or "?"
    source = ctx.at_report.fmt_source(ctx.project.dir,
                                      report.get("instance_source"))
    domain = ctx.project.config.get("test_domain") or "?"
    raw_time = report.get("timestamp") or run.run_id
    time_label = report_time(report, run.run_id)
    exit_code = EXIT_OK if failed == 0 else EXIT_USAGE
    badges = []
    if run.current:
        badges.append('<span class="badge current">当前</span>')
    elif is_latest and not has_current:
        badges.append('<span class="badge latest">最新</span>')
    if run.legacy:
        badges.append('<span class="badge legacy">旧布局</span>')
    if report.get("mode") == "record":
        badges.append('<span class="badge record">record</span>')

    cases = [c for c in (report.get("cases") or []) if isinstance(c, dict)]
    rows = []
    for case in cases:
        case_id = str(case.get("caseID") or "?")
        status = str(case.get("status") or "?")
        rows.append(
            '<tr><td><a href="%s" data-pane="case">%s</a></td>'
            '<td>%s</td><td>%s</td><td>%s</td><td>%d</td></tr>' % (
                h(case_url(run.run_id, case_id)), h(case_id),
                status_badge(status),
                h(ctx.at_report.fmt_duration(case.get("duration_ms", 0))),
                h(case_summary(ctx, case)),
                len([n for n in (case.get("evidence") or []) if n])))
    case_table = ""
    if rows:
        case_table = f"""
<section class="section">
  <h2>用例 <span class="section-count">{len(cases)}</span></h2>
  <table class="case-table">
    <thead><tr><th>CASE-ID</th><th>状态</th><th>耗时</th><th>摘要</th><th>证据</th></tr></thead>
    <tbody>{''.join(rows)}</tbody>
  </table>
</section>"""
    else:
        case_table = ('<section class="section"><h2>用例</h2>'
                      '<p class="notice">报告里没有用例。</p></section>')

    reds = [c for c in cases if c.get("status") == "failed"]
    red_html = render_reds(ctx, run, reds) if reds else ""
    repro_html = render_repros(ctx, run, cases)
    trend = compute_trend(ctx, run)
    trend_html = render_trend(ctx, run, trend)
    suggestions = render_suggestions(ctx, run)
    md_path = report_md_path(ctx, run)
    raw_links = ['<a href="%s">报告 JSON</a>'
                 % h(file_url(run.run_id, "report.json"))]
    if md_path.is_file():
        raw_links.append('<a href="%s">report.md</a>'
                         % h(file_url(run.run_id, "report.md")))
    actual = (run.source.parent / "actual.json"
              if run.source.name == "report.json"
              else ctx.project.report_dir / run.run_id / "actual.json")
    if actual.is_file():
        raw_links.append('<a href="%s">actual.json</a>'
                         % h(file_url(run.run_id, "actual.json")))
    tags = ""
    if run.legacy:
        tags += '<span class="tag">旧扁平报告</span>'
    return (detail_open(view, title, run.run_id) + f"""
<a class="back" href="/" data-pane="index">← 返回列表</a>
<header class="run-header">
  <div>
    <div class="eyebrow">ATEST 报告</div>
    <h1 class="run-title" title="{h(run.run_id)}">{h(display_run)} {''.join(badges)}</h1>
    <div class="run-sub">实例 {h(instance)}
      （来源 {h(source)}） · 域 {h(domain)}</div>
    {tags}
  </div>
  <div class="run-score">
    <div class="score-main">{passed}<span class="score-sep">/</span>{failed}<span class="score-sep">/</span>{blocked}</div>
    <div class="score-label">绿 / 红 / blocked</div>
  </div>
</header>
<dl class="meta-grid">
  <div><dt>时间</dt><dd title="{h(raw_time)}">{h(time_label)}</dd></div>
  <div><dt>实例</dt><dd>{h(instance)}（{h(source)}）</dd></div>
  <div><dt>测试域</dt><dd>{h(domain)}</dd></div>
  <div><dt>根目录</dt><dd>{h(ctx.project.root)}</dd></div>
  <div><dt>耗时</dt><dd>{h(duration)}</dd></div>
  <div><dt>退出码</dt><dd>{exit_code}</dd></div>
  <div><dt>用例</dt><dd>{len(cases)} 例</dd></div>
</dl>
{case_table}
{red_html}
{repro_html}
{trend_html}
{suggestions}
<footer class="run-foot">
  <div class="raw-links">{' · '.join(raw_links)}</div>
  <div class="muted">只读视图；建议由人补充在 report.md 的「## 建议」下。</div>
</footer>
</div>""")


def render_reds(ctx: Context, run: Run,
                reds: list[dict[str, Any]]) -> str:
    assert run.report is not None
    blocks = []
    for case in reds:
        case_id = str(case.get("caseID") or "?")
        diffs = [d for d in (case.get("diff") or []) if isinstance(d, dict)]
        diff_html = ""
        if diffs:
            rows = "".join(
                '<tr><td><code>%s</code></td><td><pre>%s</pre></td>'
                '<td><pre>%s</pre></td></tr>' % (
                    h(d.get("path") or "$"),
                    h(pretty_value(d.get("expected"))),
                    h(pretty_value(d.get("actual"))))
                for d in diffs)
            diff_html = (
                '<table class="diff-table"><thead><tr><th>path</th>'
                '<th>expected</th><th>actual</th></tr></thead>'
                '<tbody>%s</tbody></table>' % rows)
        else:
            diff_html = ('<p class="notice">没有 diff；结论：%s</p>'
                         % h(case_summary(ctx, case)))
        try:
            repro = ctx.at_report.repro_command(
                run.report, ctx.project.config, ctx.project.root, case_id)
        except Exception:
            repro = ""
        evidence = render_evidence_links(ctx, run, case)
        repro_html = ('<p class="repro"><span>复现：</span><code>%s</code></p>'
                      % h(repro)) if repro else ""
        blocks.append(f"""
<article class="red-case">
  <h3><a href="{h(case_url(run.run_id, case_id))}" data-pane="case">{h(case_id)}</a>
      {status_badge("failed")}</h3>
  {diff_html}
  {repro_html}
  <p class="evidence-line">证据：{evidence or "—"}</p>
</article>""")
    return ('<section class="section"><h2>红灯 <span class="section-count">%d</span></h2>%s</section>'
            % (len(reds), "".join(blocks)))


def render_evidence_links(ctx: Context, run: Run,
                          case: dict[str, Any]) -> str:
    names = [str(n) for n in (case.get("evidence") or []) if n]
    links = []
    for name in names[:8]:
        links.append('<a href="%s" download>%s</a>'
                     % (h(file_url(run.run_id, str(case.get("caseID")), name)),
                        h(name)))
    if len(names) > 8:
        links.append("… 共 %d 个" % len(names))
    return "、".join(links)


def render_repros(ctx: Context, run: Run,
                  cases: list[dict[str, Any]]) -> str:
    """每例的复现命令（折叠）；红灯区另有展开的一份。"""
    items = []
    for case in cases:
        case_id = str(case.get("caseID") or "?")
        try:
            command = ctx.at_report.repro_command(
                run.report or {}, ctx.project.config, ctx.project.root, case_id)
        except Exception:
            continue
        if not command:
            continue
        items.append(
            '<details class="evidence-text"><summary>'
            '<span class="ev-name">%s</span>'
            '<span class="ev-size">复现</span></summary>'
            '<pre>%s</pre></details>'
            % (h(case_id), h(command)))
    if not items:
        return ""
    return ('<section class="section"><h2>复现命令 '
            '<span class="section-count">%d</span></h2>%s</section>'
            % (len(items), "".join(items)))


def compute_trend(ctx: Context, run: Run) -> dict[str, Any] | None:
    if not run.report:
        return None
    try:
        return ctx.at_report.compute_trend(
            run.source, run.run_id, run.report, ctx.project.report_dir)
    except Exception as exc:
        return {"previous": None, "error": str(exc), "new_red": [],
                "fixed": [], "still_red": [], "added": [], "removed": []}


def _case_links(ctx: Context, run_id: str, ids: Iterable[str]) -> str:
    items = []
    for case_id in ids:
        items.append('<a class="chip" href="%s" data-pane="case">%s</a>'
                     % (h(case_url(run_id, case_id)), h(case_id)))
    return "".join(items)


def render_trend(ctx: Context, run: Run,
                 trend: dict[str, Any] | None) -> str:
    if trend is None:
        return ""
    previous = trend.get("previous")
    if trend.get("error"):
        body = ('<p class="notice">上一份报告不可用：%s</p>'
                % h(trend.get("error")))
    elif not previous:
        body = '<p class="muted">无上一份报告可比（首份）。</p>'
    else:
        prev_raw = str(previous)
        prev_url = run_url(prev_raw)
        rows = []
        for label, key, target in (
                ("新红", "new_red", "case"),
                ("修好", "fixed", "case"),
                ("仍红", "still_red", "case"),
                ("新增", "added", "case"),
                ("消失", "removed", "prev")):
            ids = [str(x) for x in (trend.get(key) or [])]
            if target == "prev":
                links = "".join(
                    '<a class="chip" href="%s" data-pane="case">%s</a>'
                    % (h(case_url(str(previous), case_id)), h(case_id))
                    for case_id in ids)
            else:
                links = _case_links(ctx, run.run_id, ids)
            rows.append('<div class="trend-item"><span class="trend-label">%s</span>'
                        '<span class="trend-values">%s</span></div>'
                        % (h(label), links or '<span class="muted">无</span>'))
        body = ('<p class="muted">对比上一份：<a href="%s" data-pane="run"'
                ' title="%s">%s</a></p>%s'
                % (h(prev_url), h(prev_raw), h(run_label(prev_raw)),
                   "".join(rows)))
    return ('<section class="section"><h2>趋势</h2>%s</section>' % body)


def render_suggestions(ctx: Context, run: Run) -> str:
    path = report_md_path(ctx, run)
    if not path.is_file():
        return ""
    text = extract_suggestions(path)
    if not text:
        return ""
    return ('<section class="section"><h2>建议</h2>'
            '<pre class="suggestions">%s</pre></section>' % h(text))


def render_case_detail(ctx: Context, run: Run, case: dict[str, Any]) -> str:
    case_id = str(case.get("caseID") or "?")
    status = str(case.get("status") or "?")
    duration = ctx.at_report.fmt_duration(case.get("duration_ms", 0))
    display_run = run_ui_display(run)
    title = "%s · %s · ATEST · %s" % (case_id, display_run,
                                      ctx.project.name)
    base = case_dir(ctx, run, case)
    evidence = list_evidence(ctx, run, case)
    images = [item for item in evidence if item.is_image]
    texts = [item for item in evidence if not item.is_image
             and item.path.suffix.lower() in TEXT_EXTS]
    others = [item for item in evidence if item not in images
              and item not in texts]
    diffs = [d for d in (case.get("diff") or []) if isinstance(d, dict)]
    diff_html = ""
    if diffs:
        rows = "".join(
            '<tr><td><code>%s</code></td><td><pre>%s</pre></td>'
            '<td><pre>%s</pre></td></tr>' % (
                h(d.get("path") or "$"),
                h(pretty_value(d.get("expected"))),
                h(pretty_value(d.get("actual"))))
            for d in diffs)
        diff_html = ('<section class="section"><h2>diff</h2>'
                     '<table class="diff-table"><thead><tr><th>path</th>'
                     '<th>expected</th><th>actual</th></tr></thead>'
                     '<tbody>%s</tbody></table></section>' % rows)

    image_html = ""
    if images:
        figures = "".join(
            '<figure><a href="%s" target="_blank" rel="noopener">'
            '<img src="%s" alt="%s" loading="lazy"></a>'
            '<figcaption>%s · %s</figcaption></figure>' % (
                h(file_url(run.run_id, case_id, item.name)),
                h(file_url(run.run_id, case_id, item.name)),
                h(item.name), h(item.name), h(fmt_size(item.size)))
            for item in images)
        image_html = ('<section class="section"><h2>截图 <span class="section-count">%d</span></h2>'
                      '<div class="shots-grid">%s</div></section>'
                      % (len(images), figures))

    text_blocks = []
    for index, item in enumerate(texts):
        raw_url = file_url(run.run_id, case_id, item.name)
        if item.path.suffix.lower() == ".json":
            preview = read_text_lossy(item.path, limit=MAX_JSON_BYTES)
            text_blocks.append(render_json_evidence(item, preview, raw_url))
            continue
        preview = read_text_lossy(item.path)
        text_blocks.append(render_text_evidence(
            item, preview, raw_url, opened=index < 2))
    if not text_blocks:
        text_blocks.append('<p class="notice">没有可预览的文本证据。</p>')
    text_html = ('<section class="section"><h2>文本证据 <span class="section-count">%d</span></h2>%s</section>'
                 % (len(texts), "".join(text_blocks)))

    others_html = ""
    if others:
        links = "、".join(
            '<a href="%s" download>%s</a>' % (
                h(file_url(run.run_id, case_id, item.name)), h(item.name))
            for item in others)
        others_html = ('<section class="section"><h2>其他文件</h2>'
                       '<p>%s</p></section>' % links)
    missing = ""
    if base is None:
        missing = ('<p class="notice">证据目录不存在（报告可能来自别的机器，'
                   '或报告目录被搬动）。</p>')
    try:
        repro = ctx.at_report.repro_command(
            run.report, ctx.project.config, ctx.project.root, case_id)
    except Exception:
        repro = ""
    repro_html = ('<p class="repro"><span>复现：</span><code>%s</code></p>'
                  % h(repro)) if repro else ""
    return (detail_open("case", title, run.run_id) + f"""
<a class="back" href="{h(run_url(run.run_id))}" data-pane="run"
   title="{h(run.run_id)}">← 返回报告 {h(display_run)}</a>
<header class="run-header">
  <div>
    <div class="eyebrow">用例证据</div>
    <h1 class="run-title">{h(case_id)} {status_badge(status)}</h1>
    <div class="run-sub"><span title="{h(run.run_id)}">{h(display_run)}</span>
      · 耗时 {h(duration)} ·
      证据目录 {h(ctx.at_report.rel(ctx.project.dir, base) if base else "（缺失）")}</div>
  </div>
</header>
{repro_html}
{missing}
{diff_html}
{image_html}
{text_html}
{others_html}
<footer class="run-foot">
  <div class="raw-links"><a href="{h(file_url(run.run_id, "report.json"))}">报告 JSON</a></div>
</footer>
</div>""")


# ---------------------------------------------------------------- HTTP

class AtViewServer(ThreadingHTTPServer):
    daemon_threads = True
    allow_reuse_address = True

    def __init__(self, address: tuple[str, int], ctx: Context):
        self.ctx = ctx
        self.quiet = False
        super().__init__(address, AtViewHandler)


class AtViewHandler(BaseHTTPRequestHandler):
    server_version = "at-view/1.0"
    protocol_version = "HTTP/1.1"

    _status = 0
    _headers_sent = False
    _started = 0.0

    @property
    def ctx(self) -> Context:
        return cast(AtViewServer, self.server).ctx

    def log_message(self, fmt: str, *args: Any) -> None:
        """默认日志太吵；由 _handle 统一打一行。"""
        return

    def send_response(self, code: int, message: str | None = None) -> None:
        self._status = code
        super().send_response(code, message)

    def end_headers(self) -> None:
        self._headers_sent = True
        super().end_headers()

    def _security_headers(self) -> None:
        self.send_header("X-Content-Type-Options", "nosniff")
        self.send_header("Referrer-Policy", "no-referrer")
        self.send_header("X-Frame-Options", "DENY")
        self.send_header("Content-Security-Policy", CSP)

    def _send_bytes(self, status: int, body: bytes, content_type: str,
                    *, head: bool = False, cache: str = "no-store",
                    extra: dict[str, str] | None = None) -> None:
        self.send_response(status)
        self.send_header("Content-Type", content_type)
        self.send_header("Content-Length", str(len(body)))
        self.send_header("Cache-Control", cache)
        self._security_headers()
        for key, value in (extra or {}).items():
            self.send_header(key, value)
        self.end_headers()
        if not head and body:
            try:
                self.wfile.write(body)
            except (BrokenPipeError, ConnectionResetError):
                pass

    def _send_html(self, status: int, text: str, *, head: bool = False) -> None:
        self._send_bytes(status, text.encode("utf-8"),
                         "text/html; charset=utf-8", head=head)

    def _send_json(self, status: int, payload: dict[str, Any],
                   *, head: bool = False) -> None:
        body = json.dumps(payload, ensure_ascii=False, indent=2).encode("utf-8")
        self._send_bytes(status, body, "application/json; charset=utf-8",
                         head=head)

    def _send_file(self, path: Path, *, head: bool = False) -> None:
        try:
            if not path.is_file():
                self._file_not_found(head)
                return
            stat = path.stat()
        except OSError:
            self._file_not_found(head)
            return
        content_type, attachment = mime_for(path.name)
        self.send_response(200)
        self.send_header("Content-Type", content_type)
        self.send_header("Content-Length", str(stat.st_size))
        self.send_header("Cache-Control", "private, max-age=60")
        self.send_header("Last-Modified",
                         self.date_time_string(stat.st_mtime))
        if attachment:
            quoted = urllib.parse.quote(path.name, safe="")
            self.send_header("Content-Disposition",
                             "attachment; filename*=UTF-8''%s" % quoted)
        self._security_headers()
        self.end_headers()
        if head:
            return
        try:
            with path.open("rb") as handle:
                while True:
                    chunk = handle.read(64 * 1024)
                    if not chunk:
                        break
                    self.wfile.write(chunk)
        except (BrokenPipeError, ConnectionResetError):
            pass
        except OSError as exc:
            sys.stderr.write("at-view: 读取 %s 失败：%s\n" % (path, exc))

    def _file_not_found(self, head: bool = False) -> None:
        self._send_bytes(404, b"not found\n", "text/plain; charset=utf-8",
                         head=head)

    def do_GET(self) -> None:
        self._handle(head=False)

    def do_HEAD(self) -> None:
        self._handle(head=True)

    def do_POST(self) -> None:
        self._method_not_allowed()

    def do_PUT(self) -> None:
        self._method_not_allowed()

    def do_DELETE(self) -> None:
        self._method_not_allowed()

    def do_PATCH(self) -> None:
        self._method_not_allowed()

    def _method_not_allowed(self) -> None:
        self._started = time.time()
        self._headers_sent = False
        self._status = 0
        self.close_connection = True
        self._send_bytes(405, b"method not allowed\n",
                         "text/plain; charset=utf-8",
                         extra={"Allow": "GET, HEAD",
                                "Connection": "close"})
        if not cast(AtViewServer, self.server).quiet:
            self._log()

    def _handle(self, head: bool) -> None:
        self._started = time.time()
        self._headers_sent = False
        self._status = 0
        try:
            parsed = urllib.parse.urlsplit(self.path)
            parts: list[str] = []
            for raw in parsed.path.split("/"):
                if not raw:
                    continue
                part = urllib.parse.unquote(raw)
                if "\x00" in part:
                    self._not_found(head, "路径包含 NUL")
                    return
                parts.append(part)
            query = urllib.parse.parse_qs(parsed.query, keep_blank_values=True)
            fragment = (query.get("fragment") or ["0"])[0].lower() in (
                "1", "true", "yes")
            self._route(parts, fragment, head)
        except (BrokenPipeError, ConnectionResetError):
            pass
        except Exception as exc:
            traceback.print_exc(file=sys.stderr)
            if not self._headers_sent:
                try:
                    self._send_html(
                        500,
                        render_page(self.ctx, discover_runs(self.ctx), None,
                                    "error", "at-view 错误",
                                    render_error_detail(
                                        "error", "服务器错误", str(exc))),
                        head=head)
                except (BrokenPipeError, ConnectionResetError):
                    pass
        finally:
            if not cast(AtViewServer, self.server).quiet:
                self._log()

    def _log(self) -> None:
        try:
            ms = int((time.time() - self._started) * 1000)
            sys.stderr.write("[%s] %s %s %d %dms\n" % (
                time.strftime("%H:%M:%S"), self.address_string(),
                self.path, self._status, ms))
        except Exception:
            pass

    def _route(self, parts: list[str], fragment: bool, head: bool) -> None:
        ctx = self.ctx
        if not parts:
            runs = discover_runs(ctx)
            run = runs[0] if runs else None
            if run is not None:
                detail = render_run_detail(ctx, run, runs, "index")
                title = "ATEST · %s" % ctx.project.name
            else:
                detail = render_empty_index(ctx)
                title = "ATEST · %s" % ctx.project.name
            if fragment:
                self._send_html(200, detail, head=head)
            else:
                self._send_html(200, render_page(
                    ctx, runs, run.run_id if run else None,
                    "index", title, detail), head=head)
            return

        if parts == ["api", "runs"]:
            runs = discover_runs(ctx)
            self._send_json(200, render_api(ctx, runs), head=head)
            return

        if parts[0] == "static" and len(parts) == 2:
            if parts[1] == "app.css":
                self._send_bytes(200, APP_CSS.encode("utf-8"),
                                 "text/css; charset=utf-8", head=head,
                                 cache="no-cache")
                return
            if parts[1] == "app.js":
                self._send_bytes(200, APP_JS.encode("utf-8"),
                                 "application/javascript; charset=utf-8",
                                 head=head, cache="no-cache")
                return
            self._not_found(head, "静态文件不存在")
            return

        if parts[0] == "r" and len(parts) in (2, 4):
            runs = discover_runs(ctx)
            run = find_run(runs, parts[1])
            if run is None:
                self._not_found(head, "报告不存在：%s" % parts[1])
                return
            if len(parts) == 2:
                detail = render_run_detail(ctx, run, runs, "run")
                title = "%s · ATEST · %s" % (run_ui_display(run),
                                             ctx.project.name)
                if fragment:
                    self._send_html(200, detail, head=head)
                else:
                    self._send_html(200, render_page(
                        ctx, runs, run.run_id, "run", title, detail),
                        head=head)
                return
            if parts[2] == "c":
                case = find_case(run, parts[3])
                if case is None:
                    self._not_found(head, "用例不存在：%s" % parts[3])
                    return
                detail = render_case_detail(ctx, run, case)
                title = "%s · %s · ATEST" % (parts[3],
                                             run_ui_display(run))
                if fragment:
                    self._send_html(200, detail, head=head)
                else:
                    self._send_html(200, render_page(
                        ctx, runs, run.run_id, "case", title, detail),
                        head=head)
                return
            self._not_found(head, "未知路由")
            return

        if parts[0] == "f":
            self._serve_file(parts[1:], head)
            return

        self._not_found(head, "未知路由")

    def _not_found(self, head: bool, message: str) -> None:
        ctx = self.ctx
        runs = discover_runs(ctx)
        detail = render_error_detail("error", "找不到", message)
        self._send_html(404, render_page(ctx, runs, None, "error",
                                         "at-view · 找不到", detail),
                        head=head)

    def _serve_file(self, parts: list[str], head: bool) -> None:
        if len(parts) < 2:
            self._file_not_found(head)
            return
        ctx = self.ctx
        runs = discover_runs(ctx)
        run = find_run(runs, parts[0])
        if run is None:
            self._file_not_found(head)
            return
        if len(parts) == 2:
            path = run_level_file(ctx, run, parts[1])
            if path is None:
                self._file_not_found(head)
                return
            self._send_file(path, head=head)
            return
        case_id = parts[1]
        case = find_case(run, case_id)
        if case is None:
            self._file_not_found(head)
            return
        base = case_dir(ctx, run, case)
        if base is None:
            self._file_not_found(head)
            return
        rel_parts = safe_parts(parts[2:])
        if rel_parts is None:
            self._file_not_found(head)
            return
        try:
            target = base.joinpath(*rel_parts).resolve()
        except OSError:
            self._file_not_found(head)
            return
        if not is_under(target, base) or not is_under(target, ctx.project.report_dir) \
                or not target.is_file():
            self._file_not_found(head)
            return
        self._send_file(target, head=head)


def safe_parts(parts: list[str]) -> list[str] | None:
    out: list[str] = []
    for part in parts:
        if not part or part in (".", ".."):
            return None
        if "\x00" in part or "\\" in part or "/" in part or ":" in part:
            return None
        out.append(part)
    return out or None


def run_level_file(ctx: Context, run: Run, name: str) -> Path | None:
    candidates: list[Path] = []
    if name == "report.json":
        candidates.append(run.source)
    elif name == "report.md":
        candidates.append(report_md_path(ctx, run))
    elif name == "actual.json":
        if run.source.name == "report.json":
            candidates.append(run.source.parent / "actual.json")
        candidates.append(ctx.project.report_dir / run.run_id / "actual.json")
    else:
        return None
    for candidate in candidates:
        try:
            resolved = candidate.resolve()
        except OSError:
            continue
        if resolved.is_file() and is_under(resolved, ctx.project.report_dir):
            return resolved
    return None


def mime_for(name: str) -> tuple[str, bool]:
    """返回 (Content-Type, 是否按附件下载)。SVG/HTML 一律不内联。"""
    suffix = Path(name).suffix.lower()
    if suffix in IMAGE_EXTS:
        guessed = mimetypes.guess_type(name)[0] or "application/octet-stream"
        return guessed, False
    if suffix in (".svg", ".html", ".htm", ".xhtml"):
        return "application/octet-stream", True
    if suffix == ".json":
        return "application/json; charset=utf-8", False
    if suffix in TEXT_EXTS or suffix in (".text", ".sql"):
        return "text/plain; charset=utf-8", False
    guessed = mimetypes.guess_type(name)[0]
    if guessed and guessed.startswith("text/"):
        return "text/plain; charset=utf-8", False
    return "application/octet-stream", True


def render_api(ctx: Context, runs: list[Run]) -> dict[str, Any]:
    reports = []
    latest = latest_id(runs)
    for run in runs:
        item: dict[str, Any] = {
            "run": run.run_id,
            "label": run_display(run),
            "timestamp": (run.report or {}).get("timestamp") if run.report
                         else None,
            "url": run_url(run.run_id),
            "latest": run.run_id == latest,
            "current": run.current,
            "legacy": run.legacy,
        }
        if run.ok and run.report:
            passed, failed, blocked = count_for(ctx, run.report)
            item.update({
                "instance": run.report.get("instance"),
                "instance_source": run.report.get("instance_source"),
                "total": len(run.report.get("cases") or []),
                "passed": passed,
                "failed": failed,
                "blocked": blocked,
                "duration_ms": total_ms(run.report),
                "images": count_images(ctx, run),
            })
        else:
            item["error"] = run.error
        reports.append(item)
    return {
        "ok": True,
        "project": ctx.project.name,
        "root": ctx.project.root,
        "report_dir": ctx.at_report.rel(ctx.project.dir,
                                        ctx.project.report_dir),
        "latest": latest,
        "archive": archive_count(ctx),
        "reports": reports,
    }


# ---------------------------------------------------------------- 静态资源

APP_CSS = """\
:root{
  --bg:#f6f7f9; --panel:#fff; --panel-2:#fbfcfd; --text:#1f2328;
  --muted:#667085; --line:#e4e7ec; --hover:#f2f4f7; --selected:#eef4ff;
  --accent:#2563eb; --accent-weak:#bfd3ff; --code:#f3f4f6;
  --ok:#15803d; --ok-bg:#ecfdf3; --bad:#b42318; --bad-bg:#fef3f2;
  --warn:#b54708; --warn-bg:#fffaeb;
  --shadow:0 1px 2px rgba(16,24,40,.06),0 1px 3px rgba(16,24,40,.1);
}
@media (prefers-color-scheme:dark){
  :root{
    --bg:#0f1115; --panel:#161a20; --panel-2:#1b2028; --text:#e6e8eb;
    --muted:#98a2b3; --line:#2a303a; --hover:#1e242d; --selected:#1b2a44;
    --accent:#7aa2ff; --accent-weak:#2d4a7a; --code:#1e242d;
    --ok:#6ce9a6; --ok-bg:#0d2a1c; --bad:#ff9b9b; --bad-bg:#3a1717;
    --warn:#fdb022; --warn-bg:#33230a;
    --shadow:0 1px 2px rgba(0,0,0,.4),0 1px 3px rgba(0,0,0,.5);
  }
}
*{box-sizing:border-box}
html,body{margin:0;padding:0}
body{font-family:-apple-system,BlinkMacSystemFont,"Segoe UI",Roboto,"Helvetica Neue",
  "PingFang SC","Microsoft YaHei",sans-serif;background:var(--bg);color:var(--text);
  font-size:14px;line-height:1.6}
a{color:var(--accent);text-decoration:none}
a:hover{text-decoration:underline}
code,pre,.run-id{font-family:ui-monospace,SFMono-Regular,Menlo,Consolas,
  "Liberation Mono",monospace}
.layout{display:grid;grid-template-columns:340px minmax(0,1fr)}
.sidebar{position:sticky;top:0;height:100vh;overflow:auto;background:var(--panel);
  border-right:1px solid var(--line);display:flex;flex-direction:column}
.sidebar-head{padding:20px 18px 14px;border-bottom:1px solid var(--line)}
.brand{display:flex;align-items:center;gap:8px;font-weight:700;letter-spacing:.02em}
.brand-mark{display:inline-grid;place-items:center;width:24px;height:24px;
  border-radius:6px;background:var(--accent);color:#fff;font-size:11px;font-weight:800}
.project{font-size:21px;font-weight:700;margin:8px 0 2px;overflow-wrap:anywhere}
.sub{color:var(--muted);font-size:12px}
.latest-line{margin-top:8px;font-size:12px;color:var(--muted)}
.runs{padding:10px;display:flex;flex-direction:column;gap:6px;flex:1}
.run-card{display:block;padding:10px 12px;border:1px solid transparent;
  border-radius:8px;color:inherit;overflow-wrap:anywhere}
.run-card:hover{background:var(--hover);text-decoration:none}
.run-card.selected{background:var(--selected);border-color:var(--accent-weak)}
.run-card.broken{background:var(--bad-bg);border-color:transparent}
.run-card-top{display:flex;justify-content:space-between;gap:8px;align-items:center}
.run-id{font-size:12.5px;font-weight:600}
.run-meta{display:flex;gap:8px;flex-wrap:wrap;color:var(--muted);font-size:11.5px;margin-top:3px}
.run-counts{display:flex;gap:5px;align-items:center;margin-top:6px;font-size:11.5px}
.count{padding:0 6px;border-radius:999px;font-weight:700;line-height:1.6}
.count.ok{background:var(--ok-bg);color:var(--ok)}
.count.bad{background:var(--bad-bg);color:var(--bad)}
.count.warn{background:var(--warn-bg);color:var(--warn)}
.shots{margin-left:4px;color:var(--muted)}
.badges{display:inline-flex;gap:4px;flex-wrap:wrap}
.badge{display:inline-block;padding:0 6px;border-radius:999px;font-size:11px;
  font-weight:600;line-height:1.7;white-space:nowrap}
.badge.passed{background:var(--ok-bg);color:var(--ok)}
.badge.failed{background:var(--bad-bg);color:var(--bad)}
.badge.blocked{background:var(--warn-bg);color:var(--warn)}
.badge.latest{background:var(--accent);color:#fff}
.badge.current{background:var(--ok);color:#fff}
.badge.record{background:var(--code);color:var(--muted)}
.badge.legacy{background:var(--code);color:var(--muted)}
.badge.broken{background:var(--bad);color:#fff}
.run-error{color:var(--bad);font-size:12px;margin-top:5px}
.empty-list{padding:18px 10px;color:var(--muted);font-size:13px}
.empty-list code{display:inline-block;margin-top:4px;padding:2px 6px;
  background:var(--code);border-radius:4px}
.sidebar-foot{border-top:1px solid var(--line);padding:12px 18px 16px;
  color:var(--muted);font-size:11.5px}
.foot-row{display:flex;justify-content:space-between;gap:8px;align-items:center}
.foot-path{margin-top:6px;overflow-wrap:anywhere;opacity:.85}
.archive-note{margin-bottom:8px;color:var(--warn)}
.detail{min-width:0;height:100vh;overflow:auto}
.detail-content{max-width:1120px;padding:28px 32px 64px}
.back{display:inline-block;margin-bottom:14px;font-size:13px;color:var(--muted)}
.eyebrow{font-size:11px;letter-spacing:.12em;text-transform:uppercase;color:var(--muted)}
.run-header{display:flex;justify-content:space-between;gap:24px;align-items:flex-start;
  padding-bottom:18px;border-bottom:1px solid var(--line)}
.run-title{font-size:25px;line-height:1.3;margin:4px 0 6px;overflow-wrap:anywhere}
.run-sub{color:var(--muted);font-size:13px}
.run-score{text-align:right;min-width:120px}
.score-main{font-size:28px;font-weight:800;letter-spacing:.02em}
.score-sep{color:var(--muted);font-weight:400;margin:0 2px}
.score-label{color:var(--muted);font-size:11px}
.meta-grid{display:grid;grid-template-columns:repeat(auto-fit,minmax(180px,1fr));
  gap:10px 18px;margin:18px 0 4px;padding:14px 16px;background:var(--panel);
  border:1px solid var(--line);border-radius:10px;box-shadow:var(--shadow)}
.meta-grid div{margin:0}
.meta-grid dt{color:var(--muted);font-size:11px}
.meta-grid dd{margin:1px 0 0;font-size:13px;overflow-wrap:anywhere}
.section{margin-top:26px}
.section h2{font-size:16px;margin:0 0 10px;display:flex;align-items:center;gap:8px}
.section-count{font-size:11px;color:var(--muted);background:var(--code);
  border-radius:999px;padding:0 7px;font-weight:600}
.case-table,.diff-table{width:100%;border-collapse:collapse;background:var(--panel);
  border:1px solid var(--line);border-radius:10px;overflow:hidden;
  box-shadow:var(--shadow)}
.case-table th,.case-table td,.diff-table th,.diff-table td{
  text-align:left;padding:9px 12px;border-bottom:1px solid var(--line);
  vertical-align:top}
.case-table th,.diff-table th{font-size:11px;color:var(--muted);
  text-transform:uppercase;letter-spacing:.06em;background:var(--panel-2)}
.case-table tr:last-child td,.diff-table tr:last-child td{border-bottom:0}
.case-table tbody tr:hover{background:var(--hover)}
.diff-table td{width:33%}
.diff-table pre,.value{margin:0;white-space:pre-wrap;overflow-wrap:anywhere;
  font-size:12px;max-height:320px;overflow:auto}
.red-case{background:var(--panel);border:1px solid var(--line);
  border-left:3px solid var(--bad);border-radius:10px;padding:14px 16px;
  margin-bottom:12px;box-shadow:var(--shadow)}
.red-case h3{margin:0 0 8px;font-size:14px}
.repro{margin:10px 0 0;font-size:12px;color:var(--muted);overflow-wrap:anywhere}
.repro code{background:var(--code);padding:2px 5px;border-radius:4px;color:var(--text)}
.evidence-line{font-size:12px;color:var(--muted);overflow-wrap:anywhere}
.trend-item{display:flex;gap:12px;align-items:flex-start;padding:6px 0;
  border-bottom:1px dashed var(--line)}
.trend-item:last-child{border-bottom:0}
.trend-label{min-width:42px;color:var(--muted);font-size:12px}
.trend-values{display:flex;gap:5px;flex-wrap:wrap}
.chip{display:inline-block;padding:0 7px;border-radius:999px;background:var(--code);
  font-size:11.5px;font-family:ui-monospace,Menlo,Consolas,monospace}
.suggestions{white-space:pre-wrap;overflow-wrap:anywhere;background:var(--panel);
  border:1px solid var(--line);border-radius:10px;padding:14px 16px;margin:0;
  font-size:13px;box-shadow:var(--shadow)}
.run-foot{margin-top:32px;padding-top:14px;border-top:1px solid var(--line);
  font-size:12px;color:var(--muted)}
.raw-links{display:flex;gap:14px;flex-wrap:wrap;margin-bottom:6px}
.notice{background:var(--warn-bg);border:1px solid var(--line);border-radius:8px;
  padding:10px 12px;color:var(--text);font-size:13px}
.empty-state{background:var(--panel);border:1px solid var(--line);border-radius:12px;
  padding:32px;box-shadow:var(--shadow);margin-top:16px}
.empty-state h1{margin:6px 0 10px;font-size:24px}
.empty-state.error-card{border-left:4px solid var(--bad)}
.command{background:var(--code);padding:10px 12px;border-radius:8px;
  overflow:auto;font-size:12.5px}
.muted{color:var(--muted)}
.shots-grid{display:grid;grid-template-columns:repeat(auto-fill,minmax(240px,1fr));
  gap:12px}
.shots-grid figure{margin:0;background:var(--panel);border:1px solid var(--line);
  border-radius:10px;overflow:hidden;box-shadow:var(--shadow)}
.shots-grid img{display:block;width:100%;height:auto;max-height:260px;object-fit:contain;
  background:var(--panel-2)}
.shots-grid figcaption{padding:6px 9px;font-size:11px;color:var(--muted);
  overflow-wrap:anywhere}
.json-evidence{overflow:hidden}
.json-head{display:flex;justify-content:space-between;gap:12px;
  align-items:flex-start;padding:10px 12px;border-bottom:1px solid var(--line);
  flex-wrap:wrap}
.json-head-left{display:flex;gap:8px;align-items:center;flex-wrap:wrap;min-width:0}
.json-actions{display:flex;gap:8px;align-items:center;flex-wrap:wrap}
.json-view{padding:12px}
.json-section-title{font-size:11px;letter-spacing:.08em;text-transform:uppercase;
  color:var(--muted);margin:12px 0 6px;font-weight:700}
.json-section-title:first-child{margin-top:0}
.json-field{margin:0 0 14px}
.json-field h3{margin:0 0 5px}
.json-key{font-family:ui-monospace,Menlo,Consolas,monospace;font-size:12px;
  font-weight:600;overflow-wrap:anywhere}
.json-type{color:var(--muted);font-size:11px;font-weight:400}
.json-string{white-space:pre-wrap;overflow-wrap:anywhere;background:var(--panel-2);
  border:1px solid var(--line);border-radius:8px;padding:10px 12px;margin:0;
  max-height:240px;overflow:auto;font-size:12px;line-height:1.55}
.json-string-inline{font-family:ui-monospace,Menlo,Consolas,monospace;
  font-size:12px;white-space:pre-wrap;overflow-wrap:anywhere;color:var(--text)}
.json-inline-string{font-family:ui-monospace,Menlo,Consolas,monospace;
  font-size:12px;white-space:pre-wrap;overflow-wrap:anywhere;color:var(--text)}
.json-null,.json-bool,.json-number,.json-empty{
  font-family:ui-monospace,Menlo,Consolas,monospace;font-size:12px}
.json-null,.json-empty{color:var(--muted)}
.json-bool{color:var(--accent)}
.json-number{color:var(--warn)}
.json-value{min-width:0;overflow-wrap:anywhere}
.json-row{display:grid;grid-template-columns:minmax(120px,220px) minmax(0,1fr);
  gap:10px;padding:4px 0;border-bottom:1px dashed var(--line);align-items:start}
.json-row:last-child{border-bottom:0}
.json-row-root{display:block}
.json-branch{background:var(--panel-2);border:1px solid var(--line);
  border-radius:8px;margin:6px 0;overflow:hidden}
.json-branch>summary{cursor:pointer;padding:7px 10px;display:flex;gap:8px;
  align-items:center;flex-wrap:wrap;justify-content:flex-start}
.json-body{padding:0 10px 8px;border-top:1px solid var(--line)}
.json-raw{margin:0 12px 12px;padding-top:10px;border-top:1px dashed var(--line)}
.json-raw>summary{cursor:pointer;color:var(--muted);font-size:12px;
  padding:0;display:block;justify-content:flex-start}
.json-raw pre{margin:8px 0 0;padding:10px 12px;background:var(--panel-2);
  border:1px solid var(--line);border-radius:8px;max-height:320px;overflow:auto;
  font-size:12px;white-space:pre-wrap;overflow-wrap:anywhere}
.json-raw-actions{display:flex;gap:10px;align-items:center;flex-wrap:wrap;
  margin-top:8px;font-size:12px}
.badge.neutral{background:var(--code);color:var(--muted)}
.copy-btn{display:none;align-items:center;justify-content:center;cursor:pointer;
  font:inherit;font-size:12px;line-height:1.6;padding:2px 8px;border-radius:6px;
  border:1px solid var(--line);background:var(--panel-2);color:var(--accent);
  white-space:nowrap}
html.js .copy-btn{display:inline-flex}
.copy-btn:hover{border-color:var(--accent-weak);background:var(--selected)}
.copy-btn:disabled{cursor:wait;opacity:.7}
.copy-btn.copy-ok{color:var(--ok);border-color:var(--ok)}
.copy-btn.copy-fail{color:var(--bad);border-color:var(--bad)}
.copy-helper{position:fixed;left:-9999px;top:0;opacity:0}
.download-link{white-space:nowrap}
.evidence-text{background:var(--panel);border:1px solid var(--line);
  border-radius:10px;margin-bottom:10px;box-shadow:var(--shadow)}
.evidence-text summary{cursor:pointer;padding:9px 12px;display:flex;
  justify-content:space-between;gap:12px;align-items:center;font-size:13px}
.ev-name{font-family:ui-monospace,Menlo,Consolas,monospace;overflow-wrap:anywhere}
.ev-size{color:var(--muted);font-size:11px;white-space:nowrap}
.evidence-text>pre{margin:0;padding:12px;border-top:1px solid var(--line);
  max-height:420px;overflow:auto;font-size:12px;white-space:pre-wrap;
  overflow-wrap:anywhere;background:var(--panel-2)}
.ev-raw{padding:0 12px 10px;margin:0;font-size:12px;display:flex;gap:10px;
  align-items:center;flex-wrap:wrap}
.truncated{color:var(--warn);padding:0 12px;margin:8px 0 0;font-size:12px}
.tag{display:inline-block;margin-right:6px;padding:0 6px;border-radius:4px;
  background:var(--code);color:var(--muted);font-size:11px}
@media (min-width:960px){
  .layout{height:100vh;overflow:hidden}
}
@media (max-width:959px){
  .layout{display:block}
  .sidebar{position:static;height:auto;border-right:0;border-bottom:1px solid var(--line)}
  .detail{height:auto;overflow:visible}
  .detail-content{padding:18px 16px 48px}
  body.view-index .detail{display:none}
  body.view-run .sidebar,body.view-case .sidebar,body.view-error .sidebar{display:none}
  body.view-run .detail,body.view-case .detail,body.view-error .detail{display:block}
  .run-header{flex-direction:column;gap:10px}
  .run-score{text-align:left}
  .case-table,.diff-table{display:block;overflow-x:auto}
  .json-head{padding:10px}
  .json-view{padding:10px}
}
@media (max-width:480px){
  .json-row{grid-template-columns:1fr;gap:2px}
}
"""


APP_JS = r"""(function () {
  'use strict';
  document.documentElement.classList.add('js');

  function decodeBytes(bytes) {
    if (bytes.length >= 2 &&
        ((bytes[0] === 0xFF && bytes[1] === 0xFE) ||
         (bytes[0] === 0xFE && bytes[1] === 0xFF))) {
      try {
        return new TextDecoder('utf-16').decode(bytes);
      } catch (e) { /* fall through */ }
    }
    try {
      return new TextDecoder('utf-8', { fatal: true }).decode(bytes);
    } catch (e) { /* fall through */ }
    try {
      return new TextDecoder('gb18030').decode(bytes);
    } catch (e) { /* fall through */ }
    return new TextDecoder('utf-8').decode(bytes);
  }

  function fallbackCopy(text) {
    var helper = null;
    try {
      helper = document.createElement('textarea');
      helper.className = 'copy-helper';
      helper.value = text;
      helper.setAttribute('readonly', 'readonly');
      document.body.appendChild(helper);
      helper.focus();
      helper.select();
      return !!document.execCommand('copy');
    } catch (e) {
      return false;
    } finally {
      if (helper && helper.parentNode) helper.parentNode.removeChild(helper);
    }
  }

  function copyText(text) {
    if (navigator.clipboard && navigator.clipboard.writeText) {
      try {
        return navigator.clipboard.writeText(text).then(
          function () { return true; },
          function () { return fallbackCopy(text); });
      } catch (e) {
        return Promise.resolve(fallbackCopy(text));
      }
    }
    return Promise.resolve(fallbackCopy(text));
  }

  function copyFromButton(button) {
    var src = button.getAttribute('data-copy-src');
    if (!src || !window.fetch) return;
    var label = button.getAttribute('data-copy-label') || '复制源码';
    button.disabled = true;
    button.classList.remove('copy-ok', 'copy-fail');
    fetch(src, { cache: 'no-store' }).then(function (response) {
      if (!response.ok) throw new Error('HTTP ' + response.status);
      return response.arrayBuffer();
    }).then(function (buffer) {
      return copyText(decodeBytes(new Uint8Array(buffer)));
    }).then(function (ok) {
      if (!ok) throw new Error('copy failed');
      finish(true);
    }).catch(function () {
      finish(false);
    });

    function finish(ok) {
      button.textContent = ok ? '已复制' : '复制失败';
      button.classList.toggle('copy-ok', ok);
      button.classList.toggle('copy-fail', !ok);
      window.setTimeout(function () {
        button.textContent = label;
        button.classList.remove('copy-ok', 'copy-fail');
        button.disabled = false;
      }, 1500);
    }
  }

  document.addEventListener('click', function (event) {
    var target = event.target;
    if (!target || !target.closest) return;
    var button = target.closest('button.copy-btn');
    if (!button) return;
    event.preventDefault();
    copyFromButton(button);
  });

  var detail = document.getElementById('detail');
  if (!detail) return;
  if (!window.matchMedia) return;
  var mq = window.matchMedia('(min-width: 960px)');
  var views = ['view-index', 'view-run', 'view-case', 'view-error'];
  var canSwap = !!(window.fetch && window.URL && window.history &&
                   window.history.pushState);

  function setView(view) {
    views.forEach(function (name) { document.body.classList.remove(name); });
    if (view) document.body.classList.add('view-' + view);
  }

  function setSelected(pathname) {
    var match = pathname.match(/^\/r\/([^\/]+)/);
    var runId = null;
    if (match) {
      try { runId = decodeURIComponent(match[1]); } catch (e) { runId = match[1]; }
    }
    var cards = document.querySelectorAll('a.run-card');
    Array.prototype.forEach.call(cards, function (card) {
      var on = runId ? card.getAttribute('data-run') === runId
                     : card.getAttribute('data-latest') === '1';
      card.classList.toggle('selected', on);
      if (on) card.setAttribute('aria-current', 'page');
      else card.removeAttribute('aria-current');
    });
  }

  function swap(href, push) {
    var target = new URL(href, window.location.href);
    target.searchParams.set('fragment', '1');
    fetch(target.toString(), {
      headers: { 'X-Requested-With': 'at-view' },
      cache: 'no-store'
    }).then(function (response) {
      if (!response.ok) throw new Error('HTTP ' + response.status);
      return response.text();
    }).then(function (html) {
      detail.innerHTML = html;
      var root = detail.firstElementChild;
      if (root) {
        if (root.getAttribute('data-title')) {
          document.title = root.getAttribute('data-title');
        }
        if (root.getAttribute('data-view')) setView(root.getAttribute('data-view'));
        if (root.getAttribute('data-run-id')) {
          detail.setAttribute('data-run-id', root.getAttribute('data-run-id'));
        }
      }
      setSelected(target.pathname);
      if (push) history.pushState({ atView: true }, '', href);
      detail.scrollTop = 0;
      var heading = detail.querySelector('h1');
      if (heading) {
        heading.setAttribute('tabindex', '-1');
        heading.focus({ preventScroll: true });
      }
    }).catch(function () {
      window.location.href = href;
    });
  }

  document.addEventListener('click', function (event) {
    if (!canSwap || !mq.matches || event.defaultPrevented) return;
    if (event.button !== 0 || event.metaKey || event.ctrlKey ||
        event.shiftKey || event.altKey) return;
    var link = event.target.closest('a[data-pane]');
    if (!link || link.target === '_blank' || link.hasAttribute('download')) return;
    event.preventDefault();
    swap(link.getAttribute('href'), true);
  });

  document.addEventListener('click', function (event) {
    var refresh = event.target.closest('a[data-refresh]');
    if (refresh) {
      event.preventDefault();
      window.location.reload();
    }
  });

  window.addEventListener('popstate', function () {
    if (!canSwap || !mq.matches) return;
    swap(window.location.href, false);
  });
})();
"""


# ---------------------------------------------------------------- 入口

def make_server(ctx: Context, port: int, host: str = DEFAULT_HOST) -> AtViewServer:
    try:
        return AtViewServer((host, port), ctx)
    except OSError as exc:
        winerror = getattr(exc, "winerror", None)
        if exc.errno in (errno.EADDRINUSE, 10048) or winerror in (10013, 10048):
            raise EnvError(
                "端口 %d 已被占用（或当前用户无权绑定）：换 --port，"
                "或用 --port 0 自动选" % port) from exc
        raise EnvError("无法监听 %s:%d：%s" % (host, port, exc)) from exc


def main(argv: list[str] | None = None) -> int:
    force_utf8_stdio()
    parser = _Parser(prog="at-view", description=DESCRIPTION, epilog=EPILOG,
                     formatter_class=argparse.RawDescriptionHelpFormatter)
    parser.add_argument("--dir", default=".", metavar="DIR",
                        help="项目目录（默认当前目录；向上找 atest.json）")
    parser.add_argument("--root", metavar="NAME",
                        help="集成测试根目录名（缺省读 atest.json 的 root）")
    parser.add_argument("--port", type=int, default=DEFAULT_PORT, metavar="N",
                        help="监听端口（默认 %d；0 = 自动选）" % DEFAULT_PORT)
    parser.add_argument("--open", action="store_true",
                        help="启动后打开浏览器")
    args = parser.parse_args(argv)
    if not 0 <= args.port <= 65535:
        print("at-view: --port 必须在 0..65535 之间", file=sys.stderr)
        return EXIT_USAGE
    try:
        ctx = build_context(args.dir, args.root)
        server = make_server(ctx, args.port)
        runs = discover_runs(ctx)
        port = int(server.server_address[1])
        url = "http://%s:%d/" % (DEFAULT_HOST, port)
        print("at-view: 项目   %s" % ctx.project.dir)
        print("at-view: 报告   %s（%d 份）"
              % (ctx.project.report_dir, len(runs)))
        print("at-view: 地址   %s" % url)
        print("at-view: Ctrl+C 停止（只读，不跑用例、不连实例）")
        if args.open:
            timer = threading.Timer(0.25, webbrowser.open, args=[url])
            timer.daemon = True
            timer.start()
        try:
            server.serve_forever(poll_interval=0.5)
        except KeyboardInterrupt:
            print("\nat-view: 已停止")
        finally:
            server.server_close()
        return EXIT_OK
    except UsageError as exc:
        print("at-view: %s" % exc, file=sys.stderr)
        return EXIT_USAGE
    except EnvError as exc:
        print("at-view: %s" % exc, file=sys.stderr)
        return EXIT_ENV
    except OSError as exc:
        print("at-view: 文件操作失败：%s" % exc, file=sys.stderr)
        return EXIT_ENV


if __name__ == "__main__":
    sys.exit(main())
