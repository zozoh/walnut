#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""ATEST 报告浏览器入口：在项目与 walnut 工具之间做一层薄转发。

用法（在项目根执行）：

    python atest/view.py                 # 打开 http://127.0.0.1:7710/
    python atest/view.py --open          # 启动后打开浏览器
    python atest/view.py --port 0        # 自动选端口
    python atest/view.py --root spec     # 指定集成测试根目录

所有参数原样转给 `bin/at-view/at-view.py`（`--help` 看全集），并补
`--dir <项目根>`。工具位置查找顺序：`$WALNUT_HOME` → 本项目目录 →
同级 `walnut/` → 各级父目录（找 `bin/at-view/at-view.py`）。

零依赖：只用 Python 标准库。代码约定见 `walnut/bin/README.md`。
"""

import os
import subprocess
import sys
from pathlib import Path
from typing import Optional

HERE = Path(__file__).resolve().parent      # <项目>/<root>
PROJECT = HERE.parent                       # <项目>


def find_viewer() -> Optional[Path]:
    """找 walnut 仓库里的 at-view.py。"""
    bases: list[Path] = []
    env = os.environ.get("WALNUT_HOME")
    if env:
        bases.append(Path(env))
    bases.append(PROJECT)
    bases.append(PROJECT.parent / "walnut")
    bases.extend(PROJECT.parents)
    for base in bases:
        cand = base / "bin" / "at-view" / "at-view.py"
        if cand.is_file():
            return cand
    return None


def main() -> int:
    viewer = find_viewer()
    if viewer is None:
        print("找不到 bin/at-view/at-view.py。\n"
              "请设置环境变量 WALNUT_HOME 指向你的 walnut 仓库，例如：\n"
              "  $env:WALNUT_HOME = 'D:/work/walnut'      # PowerShell\n"
              "  export WALNUT_HOME=/work/walnut          # bash",
              file=sys.stderr)
        return 2
    argv = [sys.executable, str(viewer), "--dir", str(PROJECT)] + sys.argv[1:]
    return subprocess.call(argv)


if __name__ == "__main__":
    sys.exit(main())
