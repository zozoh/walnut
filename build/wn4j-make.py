#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""
build/wn4j-make.py — Walnut 构建脚本

契约见 wn-doc/public/atest/reference/10-at-build.md。

用法:
    export WN4J_MAKE_JSON=~/git/github/walnut/build/make.json   # 必须先设
    python build/wn4j-make.py            # = --info: 只打印编译配置，不执行任何步骤
    python build/wn4j-make.py --info     # 同上
    python build/wn4j-make.py --git      # 仅拉代码（git pull --ff-only）
    python build/wn4j-make.py --mvn      # 仅编译核心包
    python build/wn4j-make.py --dist     # 仅打包 dist（要求已编译过）
    python build/wn4j-make.py --clear    # 清理 dist 与 target
    python build/wn4j-make.py --docker   # 构建 Docker 镜像（需 Dockerfile_* 与本脚本同目录）
    python build/wn4j-make.py --upload   # 上传镜像到仓库
    python build/wn4j-make.py --push     # = --docker + --upload
    python build/wn4j-make.py --all      # clear + mvn + dist + docker + upload
    python build/wn4j-make.py --all --git  # 加拉代码 = pull + 编译打包 + 推镜像
    步骤开关可叠加，统一按 git → clear → mvn → dist → docker → upload 顺序执行。

    产物同时带 start.cmd/stop.cmd（Windows 测试实例）与 start.sh/stop.sh
    （Linux 镜像：Dockerfile 的 CMD 就是 sbin/start.sh），两边都能用。

配置:
    make.json 的路径只从环境变量 WN4J_MAKE_JSON 取；没设即报错，
    不读脚本目录，也不回退 make-example.json（它只是给人抄的模板）。

    运行时服务（mongo / redis / buck / swap）也在 make.json 里，不再用 build.rs.json。
    主要键：OUT_DIST / JAVA_HOME / MVN_CMD / APP_PORT / APP_MODULE_SYS_LOGIN /
    APP_MODULE_DMN_LOGIN / REDIS_SERVER / WEB_LOCAL_AT / LOG_DIR /
    ROOT_FULL / DEPS_IMAGE / IMG_TAG / UP_HOST / UP_CORE / UP_DEPS / UP_ACC /
    UP_PWD_AT / mongo{} / redis{} / buck / swap
    其它键:
      JAVA_HOME      构建用 JDK；非空 = 只给 mvn 子进程注入 JAVA_HOME（脚本自身环境不变），
                     空 = 不干预，直接用 shell / PATH 里的 JDK
      MVN_CMD        跑哪个 mvn（缺省 mvn；受限环境可给 "mvn -o" 走离线）
      REDIS_SERVER   私有 redis 来源；非空 = 产物生成 start/stop_with_redis.cmd
                     （2/3 级完全数据隔离用），并把来源烘焙进脚本；留空 = 不生成。
                     两种形态:
                       exe 路径     D:/opt/redis/redis-server.exe
                       Docker 镜像  Docker:<镜像名><sha256:...>=<容器名>
                     例 Docker:redis<sha256:bdff...>=wn4j-redis-L2
      APP_PORT       二级启动的默认端口（缺省 7709），经模板 @APP_PORT@ 注入产物 conf。
                     不用 8080：那是开发者 IDE 实例的常用端口，撞车会 BindException
      APP_MODULE_SYS_LOGIN / APP_MODULE_DMN_LOGIN
                     登录模式（缺省 PASSWD_ONLY），经模板占位符注入产物 conf
      WEB_LOCAL_AT   部署用的 web_local.properties；非空 = 直接用它做产物 conf
                     （跳过模板生成）。镜像里的 buck/init-mnt 都是容器内路径，
                     跟构建机绝对路径不同，必须单独给；此时 mongo/redis 不再必需
      LOG_DIR        log4j2 的日志目录；缺省 <工作区根 .at>/walnut/log
                     （Windows 测试实例），镜像里应给 /var/log/walnut
      ROOT_FULL      true = 整份拷 ROOT（jsbin/rs/sys/site_example）。
                     出镜像必须开：部署 conf 会挂 /opt/mnt/walnut/jsbin
                     与 /opt/mnt/walnut/rs/*，缺了静态资源全 404
      DEPS_IMAGE     构建依赖层镜像用的「带 JDK 的基础镜像」—— 连不上 Docker Hub 时
                     指一个内网镜像来替代 openjdk:17，例
                     ccr.ccs.tencentyun.com/site0/wn4jdeps:latest
                     （依赖层仍用本次 dist/deps 重建，旧 jar 先清掉）

约定:
    - 本脚本住在 Walnut 仓库的 build/ 目录里，仓库根 = 本脚本的上一级
    - 不带步骤开关 = 只打印配置（--info）；镜像打包/上传属于显式请求
      （--docker/--upload/--push），智能体标准流程不要带这些参数
    - 产物布局固定（见 DIST_LAYOUT），构建结束逐项校验，缺件非零退出
"""

import json
import os
import platform
import re
import shutil
import subprocess
import sys
import xml.etree.ElementTree as ET
from datetime import datetime
from pathlib import Path

VERSION = "2.2"

# ============================================================
# 定位: 脚本所在目录与其上一级（Walnut 仓库根）
# ============================================================
BIN_FILE = Path(os.path.abspath(sys.argv[0]))
D_BIN = BIN_FILE.parent
D_WN = D_BIN.parent

# ============================================================
# 参数解析（步骤开关）
# ============================================================
IS = {"git": False, "clear": False, "mvn": False, "dist": False, "docker": False, "upload": False}
INFO = False
ARGV = sys.argv[1:]

for arg in ARGV:
    if arg in ("--help", "-h"):
        print(__doc__)
        sys.exit(0)
    elif arg == "--version":
        print(VERSION)
        sys.exit(0)
    elif arg == "--info":
        INFO = True
    elif arg == "--git":
        IS["git"] = True
    elif arg == "--clear":
        IS["clear"] = True
    elif arg == "--mvn":
        IS["mvn"] = True
    elif arg == "--dist":
        IS["dist"] = True
    elif arg == "--docker":
        IS["docker"] = True
    elif arg == "--upload":
        IS["upload"] = True
    elif arg == "--push":
        IS["docker"] = True
        IS["upload"] = True
    elif arg == "--all":
        # --all 不含拉代码：要连 git 一起跑就再给 --git（--all --git）。
        # 注意别把 git 设回 False —— 参数按出现顺序处理，否则 --git --all
        # 会把前面的 --git 冲掉（2026-11-30 实际踩到）
        for k in IS:
            if k != "git":
                IS[k] = True
    else:
        print("!!! 未知参数: %s" % arg)
        print(__doc__)
        sys.exit(1)

# 没有步骤开关 = 只打印配置（老脚本 --info 的语义）
if not any(IS.values()):
    INFO = True

# ============================================================
# 读取配置: 路径只认环境变量 WN4J_MAKE_JSON，没设即报错
# ============================================================
CONF_ENV = "WN4J_MAKE_JSON"
_conf_at = (os.getenv(CONF_ENV) or "").strip()
if not _conf_at:
    print("!!! 未指定 make.json：请先设置环境变量 %s" % CONF_ENV)
    print("!!!   bash : export %s=~/git/github/walnut/build/make.json" % CONF_ENV)
    print('!!!   pwsh : $env:%s = "D:\\workspace\\git\\github\\site-zero\\walnut\\build\\make.json"' % CONF_ENV)
    print("!!!   模板 : build/make-example.json（复制成自己的 make.json 再改）")
    sys.exit(1)

CONF_AT = Path(_conf_at).expanduser()
if not CONF_AT.is_file():
    print("!!! 环境变量 %s 指向的文件不存在: %s" % (CONF_ENV, CONF_AT))
    sys.exit(1)

print("load config:> %s" % CONF_AT)
# utf-8-sig：Windows 记事本另存的 UTF-8 会带 BOM，直接 utf-8 解析会报
# "Unexpected UTF-8 BOM"
with open(CONF_AT, "r", encoding="utf-8-sig") as f:
    Conf = json.load(f)

# 优先级：WN_OUT_DIST（临时换输出目录）> make.json 的 OUT_DIST > 仓库内 dist/wn4j
OUT_DIST = os.getenv("WN_OUT_DIST") or Conf.get("OUT_DIST") or str(D_WN / "dist" / "wn4j")
if not os.path.isabs(OUT_DIST):
    OUT_DIST = str(D_WN / OUT_DIST)
JAVA_HOME = Conf.get("JAVA_HOME", "")
MVN_CMD = Conf.get("MVN_CMD", "mvn")
# 二级启动默认端口：缺省 7709（不用 8080，避开开发者 IDE 实例）。
# 构建时经 conf 模板的 @APP_PORT@ 占位注入产物的 web_local.properties
APP_PORT = int(Conf.get("APP_PORT") or 7709)
# 管理端口 = app-port + 1。模板必须显式声明：内核 web.properties
# 写死了 admin-port=8081，不覆盖时二级实例的管理端口会错落到 8081
ADMIN_PORT = APP_PORT + 1
# 出镜像用的两项（缺省 None = 老行为，Windows 测试实例不受影响）：
#   WEB_LOCAL_AT  部署用 web_local.properties → 直接做产物 conf，跳过模板生成
#   LOG_DIR       日志目录；缺省 <工作区根 .at>/walnut/log
WEB_LOCAL_AT = (Conf.get("WEB_LOCAL_AT") or "").strip()
LOG_DIR_CONF = (Conf.get("LOG_DIR") or "").strip()
# 整份拷 ROOT（含 jsbin/rs/sys/site_example）。测试实例只用到 wn-term 与
# 默认登录页，拷整份没必要；出镜像则必须整份——部署 conf 会把
# /opt/mnt/walnut/jsbin、/opt/mnt/walnut/rs/* 挂出去，缺了静态资源就 404。
ROOT_FULL = bool(Conf.get("ROOT_FULL", False))
# 基础镜像来源：本地没有 wn4jdeps:<tag> 时，从哪个仓库拉（拉完改成本地 tag）。
# 例 ccr.ccs.tencentyun.com/site0/wn4jdeps:latest —— 内网/国内机器连不上
# Docker Hub 时，靠它绕开 openjdk:17 的拉取。留空 = 按 Dockerfile_wn4jdeps 自己构建。
DEPS_IMAGE = (Conf.get("DEPS_IMAGE") or "").strip()

# 同级前端工程的应用挂载（init-mnt）：逐一检查 <walnut仓库同级>/<name>/dist/
# index.html，存在才生成挂载行（别的开发者机器没有这些工程也能正常构建）
APP_REPOS = ["wn-hub", "wn-rich", "wn-code"]


def gen_app_mounts():
    """生成 init-mnt 的应用挂载行（@APP_MOUNTS@ 的展开内容）"""
    lines = []
    for name in APP_REPOS:
        dist_dir = D_WN.parent / name / "dist"
        if (dist_dir / "index.html").is_file():
            lines.append("/app/%s            : file://%s"
                         % (name, dist_dir.as_posix()))
        else:
            print(" -- skip app mount: %s (no %s)" % (name, dist_dir))
    return "\n".join(lines) + ("\n" if lines else "")
# redis-server 来源：非空 = 产物生成 start/stop_with_redis.cmd 测试脚本
# （私有 redis 进程生命周期，供 2/3 级完全数据隔离）；留空 = 不生成。
# 两种形态：
#   1) exe 路径      D:/opt/redis/redis-server.exe
#   2) Docker 镜像   Docker:<image><sha256:...>=<container>
#      例: Docker:redis<sha256:bdff...>=wn4j-redis-L2
RD_SERVER = (Conf.get("REDIS_SERVER", "") or "").strip()
RD_EXE = ""
RD_DOCKER_IMAGE = ""
RD_DOCKER_IMAGE_ID = ""
RD_DOCKER_CONTAINER = ""
if RD_SERVER:
    _m = re.match(r"(?i)^Docker:(.+)<([^<>]+)>=\s*([^=<>]+?)\s*$", RD_SERVER)
    if _m:
        RD_DOCKER_IMAGE = _m.group(1).strip()
        RD_DOCKER_IMAGE_ID = _m.group(2).strip()
        RD_DOCKER_CONTAINER = _m.group(3).strip()
        if not (RD_DOCKER_IMAGE and RD_DOCKER_IMAGE_ID and RD_DOCKER_CONTAINER):
            print("!!! REDIS_SERVER 的 Docker 形态解析失败: %s" % RD_SERVER)
            print("!!! 正确格式: Docker:<镜像名><sha256:...>=<容器名>")
            sys.exit(1)
    elif re.match(r"(?i)^docker:", RD_SERVER):
        print("!!! REDIS_SERVER 的 Docker 形态解析失败: %s" % RD_SERVER)
        print("!!! 正确格式: Docker:<镜像名><sha256:...>=<容器名>")
        sys.exit(1)
    else:
        RD_EXE = RD_SERVER.replace("\\", "/")

# ============================================================
# 运行时服务配置：mongo / redis / buck / swap，全部写在 make.json 里
# （原 build.rs.json 已合并进来）。打包 dist 时必需：值必须与本机其他
# Walnut 实例错开，缺了直接报错，不悄悄用默认值。
# ============================================================
def runtime_services():
    if WEB_LOCAL_AT:
        return {}, {}
    mo, rd = Conf.get("mongo"), Conf.get("redis")
    if not isinstance(mo, dict) or not mo.get("db"):
        print("!!! make.json 缺少 mongo 配置（至少要有 mongo.db，例如 walnut_wn4j）")
        print("!!! 见 build/make-example.json 的 mongo / redis 两节")
        sys.exit(1)
    if not isinstance(rd, dict) or rd.get("db") in (None, ""):
        print("!!! make.json 缺少 redis 配置（至少要有 redis.db，例如 9）")
        print("!!! 见 build/make-example.json 的 mongo / redis 两节")
        sys.exit(1)
    return mo, rd

IMG_TAG = Conf.get("IMG_TAG", "latest")
UP_HOST = Conf.get("UP_HOST", "")
UP_CORE = Conf.get("UP_CORE", "/site0/wn4j")
UP_DEPS = Conf.get("UP_DEPS", "/site0/wn4jdeps")
UP_ACC = Conf.get("UP_ACC", "")
UP_PWD_AT = Conf.get("UP_PWD_AT", str(Path(OUT_DIST) / "pass.txt"))
UP_CORE_URI = "".join([UP_HOST, UP_CORE])
UP_DEPS_URI = "".join([UP_HOST, UP_DEPS])

D_OUT = Path(OUT_DIST)
D_WN_TARGET = D_WN / "target"

# 二级启动（默认 conf）的数据家：工作区根 .at/ 目录（Walnut 仓库的上一级）——
# dist 是程序目录（删了不心疼），持久化数据（桶/swap/redis RDB）
# 全部落在这里，与智能体共享的 instances.json / client/session 同处一份 .at；
# 运行锁与日志仍是可丢状态，留在产物 run/ 下
WALNUT_AT = D_WN.parent / ".at"

# ============================================================
# 产物布局契约: (相对 dist 的路径, 校验方式)
#   file=  必须是非空文件
#   dir=   必须存在且非空目录
#   edir=  必须存在（允许为空，如 run/）
# ============================================================
DIST_LAYOUT = [
    ("deps", "dir"),
    ("conf/web_local.properties", "file"),
    ("conf/log4j2.xml", "file"),
    ("ROOT/app/wn-term/index.html", "file"),
    ("ROOT/etc/hosts.d/default", "edir"),
    ("core/conf/web.properties", "file"),
    ("core/walnut.jar", "file"),
    ("sbin/start.cmd", "file"),
    ("sbin/stop.cmd", "file"),
    ("sbin/start.sh", "file"),
    ("sbin/stop.sh", "file"),
    ("run", "edir"),
    ]

# ============================================================
# 计时
# ============================================================
ms_begin = datetime.now()
ms_mark = ms_begin


def sw(tag):
    global ms_mark
    now = datetime.now()
    print("[%8s] 用时: %s" % (tag.upper(), now - ms_mark))
    ms_mark = now


# ============================================================
# 版本号：从 pom.xml 读
# ============================================================
JAR_VER = None
VERSION_INFO = {"version": None, "alias": "--", "jar": None, "image": IMG_TAG}


def prepare_version():
    """按当前 pom.xml 重算版本号。

    主流程开头读一次（--info 与表头用），git pull 之后再读一次：pull 可能带来
    新的 pom.xml，不重读就会一直用拉取前的旧版本（#519：mvn 按新 pom 出
    walnut-<新>.jar，dist 还去找 walnut-<旧>.jar，必然失败）。"""
    global JAR_VER
    VERSION_INFO["alias"] = "--"  # 重置：新 pom 万一没有 description，别残留旧别名
    pom = D_WN / "pom.xml"
    tree = ET.parse(str(pom))
    root = tree.getroot()
    for child in root:
        if child.tag.endswith("version"):
            JAR_VER = child.text
        elif child.tag.endswith("description"):
            VERSION_INFO["alias"] = child.text
    VERSION_INFO["version"] = JAR_VER
    VERSION_INFO["jar"] = JAR_VER


# ============================================================
# 计算 mnt-file-allow: Walnut 仓库上两级；过浅则 Windows 取盘符根，*nix 取 ~
# ============================================================
def calc_mnt_file_allow():
    repo = Path(D_WN).resolve()
    allow = repo.parent.parent
    if platform.system() == "Windows":
        anchor = Path(repo.anchor)  # 如 D:\
        if len(allow.parts) < 2:
            allow = anchor
    else:
        home = Path.home()
        if len(allow.parts) < len(home.parts):
            allow = home
    return str(allow).replace(os.sep, "/")


# ============================================================
# 拉代码
# ============================================================
def _git_out(args):
    """跑一条只读 git 命令取 stdout；失败返回空串（只用于提示，不影响构建）"""
    r = subprocess.run(["git", "-C", str(D_WN)] + args,
                       capture_output=True, text=True)
    return (r.stdout or "").strip() if r.returncode == 0 else ""


def do_git():
    """拉取本仓库（Walnut）。"""
    head_before = _git_out(["rev-parse", "HEAD"])
    cmd = ["git", "-C", str(D_WN), "pull", "--ff-only"]
    print("git:> %s" % " ".join(cmd))
    r = subprocess.run(cmd)
    if r.returncode != 0:
        print("!!! git pull 失败 (exit=%s)" % r.returncode)
        print("!!! 本地有未提交修改或与远端分叉时，先把工作区处理干净再重试")
        sys.exit(1)
    # pull 也可能更新构建脚本自身：本次进程已加载旧代码（含旧版本号读法），
    # 只能提示再跑一轮，别让人以为新版逻辑已经生效
    head_after = _git_out(["rev-parse", "HEAD"])
    if head_before and head_after and head_before != head_after:
        touched = _git_out(["diff", "--name-only", head_before, head_after, "--", "build/"])
        if any(Path(x.strip()).name == "wn4j-make.py" for x in touched.splitlines()):
            print(" -- 构建脚本自身已随拉取更新，本次仍用旧脚本；跑完后再执行一次以用上新版")


# ============================================================
# 清理
# ============================================================
def clear_directory(path):
    if not path.exists():
        print("> not exists: %s" % path)
        return
    print("> clear dir: %s" % path)
    shutil.rmtree(str(path), ignore_errors=True)


def do_clear():
    # 先确认没有实例正从本产物运行：删到一半撞上 jar 文件锁会留下半毁目录
    # （--all 会先 clear 再 mvn，别让一次手滑把正在跑的测试实例清掉）
    assert_no_running_instance()
    print("清除发布目录: %s" % D_OUT)
    clear_directory(D_OUT)
    print("清除编译目录: %s" % D_WN_TARGET)
    clear_directory(D_WN_TARGET)


# ============================================================
# 编译
# ============================================================
def do_mvn():
    env = dict(os.environ)
    if JAVA_HOME:
        env["JAVA_HOME"] = JAVA_HOME
    cmd = '%s package -DskipTests dependency:copy-dependencies' % MVN_CMD
    print("mvn:> %s  (cwd=%s)" % (cmd, D_WN))
    r = subprocess.run(cmd, shell=True, cwd=str(D_WN), env=env)
    if r.returncode != 0:
        print("!!! Maven 构建失败 (exit=%s)" % r.returncode)
        sys.exit(1)


# ============================================================
# 打包 dist
# ============================================================
def pid_alive(pid):
    if os.name == "nt":
        r = subprocess.run(["tasklist", "/FI", "PID eq %d" % pid],
                           capture_output=True, text=True)
        return str(pid) in r.stdout
    try:
        os.kill(pid, 0)
    except OSError:
        return False
    return True


def assert_no_running_instance():
    """dist/run/ 里存在活着的运行锁 = 有实例正从这个产物目录运行。

    此时重建会先删掉 conf/sbin，然后才撞上 core/walnut.jar 的文件锁
    留下半毁产物（2026-11 真实事故：7709 实例在跑时重建，
    rmtree 删了一半才报 PermissionError）。必须先拒绝。"""
    run_dir = D_OUT / "run"
    if not run_dir.is_dir():
        return
    for lock in run_dir.glob("pid-*.json"):
        try:
            pid = int(json.loads(lock.read_text(encoding="utf-8-sig")).get("pid") or 0)
        except (ValueError, OSError):
            continue
        if pid and pid_alive(pid):
            print("!!! 有实例正在从本产物运行: %s (pid=%d)" % (lock.name, pid))
            print("!!! 请先用 sbin/stop_with_redis.cmd（或 sbin/stop.cmd）停止实例，再重建")
            sys.exit(1)


def do_dist():
    # 先校验运行时配置（make.json 的 mongo/redis），失败立即退出，
    # 避免删空 dist/wn4j 后才发现配置缺失（半毁状态）。
    # 例外：WEB_LOCAL_AT 直接给整份部署 conf 时，构建机这侧的
    # mongo/redis/buck 全都用不上，就不强制这两节。
    mo, rd = runtime_services()
    # 同理：有实例从本产物运行时拒绝重建（运行锁是活的就是证据）
    assert_no_running_instance()

    jar = D_WN_TARGET / ("walnut-%s.jar" % JAR_VER)
    if not jar.exists():
        print("!!! 找不到编译产物: %s" % jar)
        got = sorted(x.name for x in D_WN_TARGET.glob("walnut-*.jar"))
        if got:
            print("!!! target/ 里实际是: %s" % ", ".join(got))
        print("!!! 请先运行: python build/wn4j-make.py --mvn")
        sys.exit(1)

    # 重建产物：dist 是程序目录，整目录删除重建，数据不在里面（见 WALNUT_AT）
    if D_OUT.exists():
        shutil.rmtree(str(D_OUT))
    D_OUT.mkdir(parents=True)
    for d in ["conf", "core", "sbin", "deps", "ROOT", "run"]:
        (D_OUT / d).mkdir()

    # 确保二级启动的数据目录存在（桶/swap/redis RDB/日志）。
    # 部署 conf 自带容器内路径时不需要这些构建机目录。
    if not WEB_LOCAL_AT:
        for d in ["walnut/buck", "walnut/swap", "walnut/log", "redis/data"]:
            (WALNUT_AT / d).mkdir(parents=True, exist_ok=True)

    # --- conf: 两种来源 ---
    #   1) 缺省：模板改写，注入端口 / mongo / redis（Windows 测试实例用）
    #   2) WEB_LOCAL_AT：整份部署 conf 直接上位。镜像里 buck / init-mnt 都是
    #      容器内路径，构建机的绝对路径写进去就是错的，所以不能靠模板生成
    if WEB_LOCAL_AT:
        wit = Path(WEB_LOCAL_AT)
        if not wit.is_file():
            print("!!! WEB_LOCAL_AT 指向的文件不存在: %s" % wit)
            sys.exit(1)
        shutil.copyfile(str(wit), str(D_OUT / "conf" / "web_local.properties"))
        print(" ++ conf/web_local.properties (= %s)" % wit)
    else:
        mnt_allow = calc_mnt_file_allow()
        tpl = (D_BIN / "web_local.properties").read_text(encoding="utf-8")
        gen = (tpl.replace("@DIST_HOME@", str(D_OUT).replace(os.sep, "/"))
                  .replace("@WALNUT_AT@", str(WALNUT_AT).replace(os.sep, "/"))
                  .replace("@MNT_FILE_ALLOW@", mnt_allow)
                  .replace("@APP_PORT@", str(APP_PORT))
                  .replace("@ADMIN_PORT@", str(ADMIN_PORT))
                  .replace("@APP_MOUNTS@", gen_app_mounts())
                  .replace("@APP_MODULE_SYS_LOGIN@", str(Conf.get("APP_MODULE_SYS_LOGIN") or "PASSWD_ONLY"))
                  .replace("@APP_MODULE_DMN_LOGIN@", str(Conf.get("APP_MODULE_DMN_LOGIN") or "PASSWD_ONLY"))
                  .replace("@MONGO_HOST@", str(mo.get("host", "127.0.0.1")))
                  .replace("@MONGO_PORT@", str(mo.get("port", 27017)))
                  .replace("@MONGO_DB@", str(mo.get("db", "walnut_wn4j")))
                  .replace("@REDIS_HOST@", str(rd.get("host", "127.0.0.1")))
                  .replace("@REDIS_PORT@", str(rd.get("port", 6379)))
                  .replace("@REDIS_DB@", str(rd.get("db", 9))))
        # 可选：mongo/redis 认证
        if mo.get("usr"):
            gen += "\nmongo-usr=%s\nmongo-pwd=%s" % (mo["usr"], mo.get("passwd", ""))
        if rd.get("passwd"):
            gen += "\nredis-password=%s" % rd["passwd"]
        # 可选：自定义桶/交换目录（默认 = 工作区根 .at/walnut/ 下，见模板 @WALNUT_AT@）
        if Conf.get("buck") and Conf["buck"] != "auto":
            gen = re.sub(r"^global-bm-bucket=.*$",
                         "global-bm-bucket=%s" % Conf["buck"], gen, flags=re.M)
        if Conf.get("swap") and Conf["swap"] != "auto":
            gen = re.sub(r"^global-bm-swap=.*$",
                         "global-bm-swap=%s" % Conf["swap"], gen, flags=re.M)
        (D_OUT / "conf" / "web_local.properties").write_text(gen, encoding="utf-8")
        print(" ++ conf/ (web_local.properties 已生成, app-port=%s, mnt-file-allow=%s, mongo-db=%s, redis-db=%s)"
              % (APP_PORT, mnt_allow, mo.get("db"), rd.get("db")))

    # log4j2.xml 以模板注入日志目录：二级启动的日志放数据家
    # （<工作区>/.at/walnut/log/），镜像里则给 /var/log/walnut（见 make.json 的 LOG_DIR）
    LOG_DIR = LOG_DIR_CONF or str(WALNUT_AT / "walnut" / "log")
    log_xml = (D_BIN / "log4j2.xml").read_text(encoding="utf-8")
    (D_OUT / "conf" / "log4j2.xml").write_text(
        log_xml.replace("@LOG_DIR@", LOG_DIR.replace(os.sep, "/")),
        encoding="utf-8")
    print(" ++ conf/log4j2.xml (log-dir=%s)" % LOG_DIR)

    # --- core: 内核配置（剔除个人 web_local.properties）+ jar ---
    shutil.copytree(str(D_WN / "conf"), str(D_OUT / "core" / "conf"),
                    ignore=shutil.ignore_patterns("web_local.properties"))
    shutil.copyfile(str(jar), str(D_OUT / "core" / "walnut.jar"))
    print(" ++ core/ (walnut.jar=%s)" % JAR_VER)

    # --- deps ---
    shutil.copytree(str(D_WN_TARGET / "dependency"), str(D_OUT / "deps"),
                    dirs_exist_ok=True)

    # --- ROOT: 测试实例只取 app/wn-term 与 etc/hosts.d/default；
    #     出镜像（ROOT_FULL）取整份，否则 jsbin / rs/* 在容器里是空的 ---
    if ROOT_FULL:
        shutil.copytree(str(D_WN / "ROOT"), str(D_OUT / "ROOT"), dirs_exist_ok=True)
        print(" ++ ROOT/ (整份: app, etc, jsbin, rs, sys, site_example)")
    else:
        (D_OUT / "ROOT" / "app").mkdir()
        shutil.copytree(str(D_WN / "ROOT" / "app" / "wn-term"),
                        str(D_OUT / "ROOT" / "app" / "wn-term"))
        (D_OUT / "ROOT" / "etc" / "hosts.d").mkdir(parents=True)
        shutil.copytree(str(D_WN / "ROOT" / "etc" / "hosts.d" / "default"),
                        str(D_OUT / "ROOT" / "etc" / "hosts.d" / "default"))
        print(" ++ ROOT/ (app/wn-term, etc/hosts.d/default)")

    # --- sbin: 启停脚本模板 ---
    # Windows 测试实例用 .cmd，Linux 镜像用 .sh（Dockerfile 的 CMD 就是
    # sbin/start.sh）。两个平台都产，这样从 Windows 出镜像也不会缺文件。
    shutil.copyfile(str(D_BIN / "start.cmd"), str(D_OUT / "sbin" / "start.cmd"))
    shutil.copyfile(str(D_BIN / "stop.cmd"), str(D_OUT / "sbin" / "stop.cmd"))
    for name in ("start.sh", "stop.sh"):
        dst = D_OUT / "sbin" / name
        shutil.copyfile(str(D_BIN / name), str(dst))
        # 不管谁在哪个平台构建，产物里的 .sh 必须是 LF：
        # Windows 上 core.autocrlf 会把它们签出成 CRLF，进容器就成
        # "bad interpreter: /bin/bash^M"
        dst.write_bytes(dst.read_bytes().replace(b"\r\n", b"\n"))
        dst.chmod(0o755)
    # start/stop_with_redis.cmd 是测试工具（私有 redis 进程生命周期），
    # 仅在 make.json 的 REDIS_SERVER 非空时生成，并把程序路径烘焙进脚本；
    # 留空 = 产物不带私有 redis 能力，直接用 start.cmd 起
    if RD_SERVER:
        swr = (D_BIN / "start_with_redis.cmd").read_text(encoding="utf-8")
        swr = (swr.replace("@REDIS_SERVER@", RD_EXE)
                  .replace("@RD_DOCKER_IMAGE@", RD_DOCKER_IMAGE)
                  .replace("@RD_DOCKER_IMAGE_ID@", RD_DOCKER_IMAGE_ID)
                  .replace("@RD_DOCKER_CONTAINER@", RD_DOCKER_CONTAINER)
                  .replace("@WALNUT_AT@", str(WALNUT_AT).replace(os.sep, "/")))
        (D_OUT / "sbin" / "start_with_redis.cmd").write_text(swr, encoding="utf-8")
        shutil.copyfile(str(D_BIN / "stop_with_redis.cmd"),
                        str(D_OUT / "sbin" / "stop_with_redis.cmd"))
        print(" ++ sbin/ (start/stop, start/stop_with_redis, redis=%s)" % RD_SERVER)
    else:
        print(" ++ sbin/ (start/stop; REDIS_SERVER 为空，不生成 with_redis 脚本)")

    # --- version.json ---
    ver_json = D_OUT / "core" / "conf" / "version.json"
    ver_json.write_text(json.dumps(VERSION_INFO, indent=2), encoding="utf-8")

    # --- 布局校验 ---
    missing = []
    for rel, kind in DIST_LAYOUT:
        p = D_OUT / rel
        if kind == "file" and not (p.is_file() and p.stat().st_size > 0):
            missing.append("%s (缺文件)" % rel)
        elif kind == "dir" and not (p.is_dir() and any(p.iterdir())):
            missing.append("%s (缺目录或为空)" % rel)
        elif kind == "edir" and not p.is_dir():
            missing.append("%s (缺目录)" % rel)
    if missing:
        print("!!! 产物校验失败，缺失项:")
        for m in missing:
            print("  - %s" % m)
        sys.exit(1)
    print(" >> 产物校验通过: %s" % D_OUT)


# ============================================================
# Docker（保留旧逻辑；智能体默认流程不执行）
# ============================================================
def run_checked(cmd, cwd=None, stdin=None):
    """跑一条外部命令；非零退出就打印失败并中止构建。

    2026-11 的真实事故：docker build 因为拉不到 openjdk:17 失败，
    旧代码不看返回码，脚本照样打印「总用时」正常退出 —— 人以为镜像推出去了。
    """
    print("docker:> %s" % cmd)
    r = subprocess.run(cmd, shell=True, cwd=cwd, stdin=stdin)
    if r.returncode != 0:
        print("!!! 命令失败 (exit=%s): %s" % (r.returncode, cmd))
        sys.exit(1)
    return r


def have_image(ref):
    r = subprocess.run(["docker", "image", "inspect", ref],
                       capture_output=True, text=True)
    return r.returncode == 0


def _image_dep_names(ref):
    """镜像 /opt/wn4j/deps 下的文件名集合；镜像不存在或跑不起来返回 None。"""
    r = subprocess.run(["docker", "run", "--rm", "--entrypoint", "sh", ref,
                        "-c", "ls /opt/wn4j/deps"], capture_output=True, text=True)
    if r.returncode != 0:
        return None
    return set(x for x in r.stdout.split() if x)


def deps_image_matches():
    """本地依赖层镜像是否与本次 dist/deps 完全一致（清单对比）。"""
    ref = "wn4jdeps:%s" % IMG_TAG
    if not have_image(ref):
        return False
    got = _image_dep_names(ref)
    want = set(p.name for p in (D_OUT / "deps").iterdir())
    return got is not None and got == want


def do_docker():
    df0 = str(D_BIN / "Dockerfile")
    df1 = str(D_OUT / "Dockerfile")
    for suf in ["_wn4jdeps", "_wn4j"]:
        if not Path(df0 + suf).exists():
            print("!!! 缺少 %s，无法构建镜像" % (df0 + suf))
            sys.exit(1)
        shutil.copyfile(df0 + suf, df1 + suf)

    # 依赖层：本地已有且 jar 清单与本次 dist/deps 完全一致 → 直接复用。
    # 否则重建（复用旧依赖层会出事：2026-11 实测 CCR 上的 wn4jdeps:latest
    # 还停在 Jetty 11，缺 7 个 jetty-12 jar）。
    # 重建时如果连不上 Docker Hub，把 DEPS_IMAGE 当「有 JDK 的基础镜像」用。
    if deps_image_matches():
        print(" -- 复用本地 wn4jdeps:%s（依赖清单与 dist/deps 一致）" % IMG_TAG)
    else:
        base = DEPS_IMAGE or "openjdk:17"
        if DEPS_IMAGE:
            run_checked("docker pull %s" % DEPS_IMAGE)
        run_checked('docker build -t wn4jdeps:%s --build-arg BASE_IMAGE=%s '
                    '-f ./Dockerfile_wn4jdeps ./' % (IMG_TAG, base), cwd=str(D_OUT))
    run_checked("docker build -t wn4j:%s -f ./Dockerfile_wn4j ./" % IMG_TAG,
                cwd=str(D_OUT))


def do_upload():
    pwd_at = Path(UP_PWD_AT)
    if not pwd_at.is_file():
        print("!!! 登录密码文件不存在: %s（make.json 的 UP_PWD_AT）" % pwd_at)
        sys.exit(1)
    # 依赖层镜像只在构建时用。配了 DEPS_IMAGE 时它是从 CCR 拉下来又叠了一层，
    # 再推回去会让它每轮涨一层（实测 651M → 833M），所以跳过，只推运行时镜像。
    if DEPS_IMAGE:
        print(" -- 跳过 wn4jdeps 推送（DEPS_IMAGE 已指定远程基础镜像，推回去只会涨层）")
        core_only = True
    else:
        run_checked("docker tag wn4jdeps:%s %s:%s" % (IMG_TAG, UP_DEPS_URI, IMG_TAG))
        core_only = False
    run_checked("docker tag wn4j:%s %s:%s" % (IMG_TAG, UP_CORE_URI, IMG_TAG))
    with open(pwd_at, "r", encoding="utf-8") as f:
        run_checked("docker login -u %s --password-stdin %s" % (UP_ACC, UP_HOST),
                    stdin=f)
    if not core_only:
        run_checked("docker push %s:%s" % (UP_DEPS_URI, IMG_TAG))
    run_checked("docker push %s:%s" % (UP_CORE_URI, IMG_TAG))
    print(" >> 已推送: %s:%s" % (UP_CORE_URI, IMG_TAG))
    # 顺手补一个版本号 tag：:latest 被覆盖后就找不回旧镜像，
    # 有 :<jar 版本> 才能回滚（同一批层，只多一个 tag，不占空间）
    if JAR_VER:
        run_checked("docker tag wn4j:%s %s:%s" % (IMG_TAG, UP_CORE_URI, JAR_VER))
        run_checked("docker push %s:%s" % (UP_CORE_URI, JAR_VER))
        print(" >> 已推送版本标签: %s:%s（可回滚）" % (UP_CORE_URI, JAR_VER))


# ============================================================
# --info: 打印编译配置（不执行任何步骤）
# ============================================================
def _show(v, dash="(未配置)"):
    return dash if v in (None, "") else str(v)


def print_info():
    hr = "-" * 48
    mo, rd = Conf.get("mongo") or {}, Conf.get("redis") or {}
    mongo_s = "%s:%s/%s" % (mo.get("host", "127.0.0.1"), mo.get("port", 27017),
                            mo.get("db", "(缺)")) if mo else "(缺 mongo 节)"
    redis_s = "%s:%s/db%s" % (rd.get("host", "127.0.0.1"), rd.get("port", 6379),
                             rd.get("db", "(缺)")) if rd else "(缺 redis 节)"
    steps = {k: v for k, v in IS.items() if v}
    print(hr)
    print("Walnut4Java 构建 v%s（--info：只打印配置，不执行步骤）" % VERSION)
    print("> 配置文件 : %s" % CONF_AT)
    print("> 仓库根   : %s" % D_WN)
    print("> 产物目录 : %s" % D_OUT)
    print("> Jar 版本 : %s" % JAR_VER)
    print("> 步骤开关 : %s" % (steps or "无 = 仅 info"))
    print(hr)
    print("  构建: JAVA_HOME=%s  MVN_CMD=%s  APP_PORT=%s（admin=%s）"
          % (_show(JAVA_HOME, "(默认)"), MVN_CMD, APP_PORT, ADMIN_PORT))
    print("  登录: app-module-sys-login=%s  app-module-dmn-login=%s"
          % (_show(Conf.get("APP_MODULE_SYS_LOGIN"), "PASSWD_ONLY"),
             _show(Conf.get("APP_MODULE_DMN_LOGIN"), "PASSWD_ONLY")))
    print("  运行时: mongo=%s  redis=%s" % (mongo_s, redis_s))
    print("          buck=%s  swap=%s" % (_show(Conf.get("buck"), "auto"),
                                          _show(Conf.get("swap"), "auto")))
    print("  测试实例: REDIS_SERVER=%s" % _show(RD_SERVER))
    print("  镜像: IMG_TAG=%s  DEPS_IMAGE=%s" % (IMG_TAG, _show(DEPS_IMAGE)))
    print("  出镜像: WEB_LOCAL_AT=%s" % _show(WEB_LOCAL_AT))
    print("          LOG_DIR=%s  ROOT_FULL=%s"
          % (_show(LOG_DIR_CONF, "(默认 <工作区>/.at/walnut/log)"), ROOT_FULL))
    print("  推送: %s%s  /  %s%s" % (UP_HOST, UP_CORE, UP_HOST, UP_DEPS))
    print("        UP_ACC=%s  UP_PWD_AT=%s" % (_show(UP_ACC), _show(UP_PWD_AT, "(空)")))
    print(hr)


# ============================================================
# 主流程
# ============================================================
prepare_version()
if INFO:
    print_info()
    sys.exit(0)
print(HR := "-" * 48)
print("Walnut4Java 构建 v%s" % VERSION)
print("> D_BIN   : %s" % D_BIN)
print("> D_WN    : %s" % D_WN)
print("> OUT_DIST: %s" % D_OUT)
print("> JAR_VER : %s" % JAR_VER)
print("> 步骤    : %s" % {k: v for k, v in IS.items() if v})
print(HR)

if IS["git"]:
    do_git()
    # pull 可能带来新 pom.xml：版本号必须按拉取后的重算（#519），
    # 后面的 mvn 出的 jar 名、dist 找的 jar、version.json、镜像回滚 tag 都靠它
    ver_before = JAR_VER
    prepare_version()
    if JAR_VER != ver_before:
        print("> 版本号已随拉取更新: %s -> %s" % (ver_before, JAR_VER))
    sw("git")
if IS["clear"]:
    do_clear()
    sw("clear")
if IS["mvn"]:
    do_mvn()
    sw("mvn")
if IS["dist"]:
    do_dist()
    sw("dist")
if IS["docker"]:
    do_docker()
    sw("docker")
if IS["upload"]:
    do_upload()
    sw("upload")

print("总用时: %s" % (datetime.now() - ms_begin))
