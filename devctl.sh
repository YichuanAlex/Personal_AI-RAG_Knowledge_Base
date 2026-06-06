#!/bin/bash
# ============================================================
# devctl.sh - AgentRT 开发环境控制脚本
# 基于 PID 文件管理进程；端口兜底仅处理 LISTEN 且归属本服务的进程
# ============================================================

set -e

SCRIPT_DIR="$(cd "$(dirname "$0")" && pwd)"
RUN_ROOT="${AGENTRT_RUN_ROOT:-$SCRIPT_DIR/../.run}"
PID_DIR="$RUN_ROOT/hup"
AGT2JAVA_DIR="$SCRIPT_DIR/agt2java"
CHATMSG_DIR="$SCRIPT_DIR/chatmsg"
IHSMDT_DIR="$SCRIPT_DIR/../ihsmdt"
AGT2JAVA_PORT=5600
CHATMSG_PORT=3700
IHSMDT_BACKEND_PORT=8091
IHSMDT_FRONTEND_PORT=5010

mkdir -p "$PID_DIR"

# 颜色输出
RED='\033[0;31m'
GREEN='\033[0;32m'
YELLOW='\033[1;33m'
NC='\033[0m' # No Color

log_info()  { echo -e "${GREEN}[INFO]${NC}  $1"; }
log_warn()  { echo -e "${YELLOW}[WARN]${NC}  $1"; }
log_error() { echo -e "${RED}[ERROR]${NC} $1"; }

# ----------------------------------------------------------
# 进程工具：仅 LISTEN、校验归属、按进程树停止
# ----------------------------------------------------------
# 监听 PID（仅 lsof；port-inspect 为可选排查工具，不作项目依赖）
devctl_listen_pids() {
    local port="$1"
    if ! command -v lsof >/dev/null 2>&1; then
        return 0
    fi
    lsof -tiTCP:"$port" -sTCP:LISTEN 2>/dev/null || true
}

devctl_process_cmdline() {
    local pid="$1"
    ps -p "$pid" -o command= 2>/dev/null || true
}

devctl_process_cwd() {
    local pid="$1"
    if ! command -v lsof >/dev/null 2>&1; then
        return 0
    fi
    lsof -a -p "$pid" -d cwd -Fn 2>/dev/null | awk '/^n/ { print substr($0, 2); exit }'
}

devctl_describe_pid() {
    local pid="$1"
    local cmd cwd
    cmd=$(devctl_process_cmdline "$pid")
    cwd=$(devctl_process_cwd "$pid")
    log_error "  PID ${pid}: ${cmd:-<unknown>}"
    if [[ -n "$cwd" ]]; then
        log_error "         cwd: ${cwd}"
    fi
}

devctl_process_owned_by() {
    local pid="$1"
    local work_dir="$2"
    local patterns="${3:-}"

    if ! kill -0 "$pid" 2>/dev/null; then
        return 1
    fi

    local cmd cwd
    cmd=$(devctl_process_cmdline "$pid")
    cwd=$(devctl_process_cwd "$pid")
    work_dir="${work_dir%/}"

    if [[ -n "$cwd" && ( "$cwd" == "$work_dir" || "$cwd" == "$work_dir"/* ) ]]; then
        return 0
    fi
    if [[ -n "$cmd" && "$cmd" == *"$work_dir"* ]]; then
        return 0
    fi
    if [[ -n "$patterns" && -n "$cmd" ]] && echo "$cmd" | grep -qE "$patterns"; then
        if [[ -n "$cwd" && ( "$cwd" == "$work_dir"/* || "$cwd" == *"$(basename "$work_dir")"* ) ]]; then
            return 0
        fi
        if [[ "$cmd" == *"$work_dir"* ]] || [[ "$cmd" == *"$(basename "$work_dir")"* ]]; then
            return 0
        fi
    fi
    return 1
}

devctl_collect_descendants() {
    local root="$1"
    local children c
    children=$(pgrep -P "$root" 2>/dev/null || true)
    for c in $children; do
        echo "$c"
        devctl_collect_descendants "$c"
    done
}

devctl_kill_tree() {
    local root="$1"
    local signal="$2"
    local sig_flag="-TERM"
    [[ "$signal" == "KILL" ]] && sig_flag="-KILL"

    local descendants pid
    descendants=$(devctl_collect_descendants "$root")
    for pid in $descendants; do
        kill "$sig_flag" "$pid" 2>/dev/null || true
    done
    kill "$sig_flag" "$root" 2>/dev/null || true
}

devctl_wait_pid_gone() {
    local pid="$1"
    local max_wait="${2:-10}"
    local waited=0
    while kill -0 "$pid" 2>/dev/null && [[ $waited -lt $max_wait ]]; do
        sleep 1
        waited=$((waited + 1))
    done
    ! kill -0 "$pid" 2>/dev/null
}

devctl_stop_port_listeners() {
    local name="$1"
    local port="$2"
    local work_dir="$3"
    local patterns="${4:-}"

    local pids pid
    pids=$(devctl_listen_pids "$port")
    if [[ -z "$pids" ]]; then
        return 0
    fi

    local to_kill=() rejected=0
    for pid in $pids; do
        if devctl_process_owned_by "$pid" "$work_dir" "$patterns"; then
            to_kill+=("$pid")
        else
            rejected=1
            log_error "端口 ${port} 仍被非 ${name} 进程监听，拒绝清理:"
            devctl_describe_pid "$pid"
        fi
    done

    if [[ $rejected -eq 1 ]]; then
        exit 1
    fi

    for pid in "${to_kill[@]}"; do
        log_warn "端口 ${port} 仍有本服务残留监听，清理 PID: $pid"
        devctl_kill_tree "$pid" TERM
        if ! devctl_wait_pid_gone "$pid" 10; then
            devctl_kill_tree "$pid" KILL
            sleep 1
        fi
    done
}

devctl_assert_port_available() {
    local name="$1"
    local port="$2"

    local pids pid
    pids=$(devctl_listen_pids "$port")
    if [[ -z "$pids" ]]; then
        return 0
    fi
    log_error "端口 ${port} 已被占用，${name} 无法启动"
    for pid in $pids; do
        devctl_describe_pid "$pid"
    done
    return 1
}

source "$IHSMDT_DIR/devctl.sh"

# ----------------------------------------------------------
# 通用：检查 PID 文件中的进程是否存活
# ----------------------------------------------------------
is_running() {
    local pid_file="$1"
    if [[ ! -f "$pid_file" ]]; then
        return 1
    fi
    local pid
    pid=$(cat "$pid_file" 2>/dev/null)
    if [[ -z "$pid" ]]; then
        return 1
    fi
    kill -0 "$pid" 2>/dev/null
}

# ----------------------------------------------------------
# 通用：停止进程（PID 文件进程树 → 端口 LISTEN 兜底）
# ----------------------------------------------------------
stop_process() {
    local name="$1"
    local pid_file="$2"
    local port="$3"
    local work_dir="$4"
    local patterns="${5:-}"

    if is_running "$pid_file"; then
        local pid
        pid=$(cat "$pid_file")
        log_info "正在停止 ${name} (PID: $pid) 及其子进程..."
        devctl_kill_tree "$pid" TERM
        if ! devctl_wait_pid_gone "$pid" 10; then
            log_warn "优雅关闭超时，强制终止进程树 (根 PID: $pid)"
            devctl_kill_tree "$pid" KILL
            sleep 1
        fi
    else
        log_warn "${name} 未在运行（PID 文件不存在或进程已退出）"
    fi
    rm -f "$pid_file"

    devctl_stop_port_listeners "$name" "$port" "$work_dir" "$patterns"
    log_info "${name} 已停止"
}

# ----------------------------------------------------------
# 通用：启动进程（后台启动，记录 PID，验证端口监听）
# ----------------------------------------------------------
start_process() {
    local name="$1"
    local pid_file="$2"
    local port="$3"
    local work_dir="$4"
    shift 4
    local cmd="$@"

    if is_running "$pid_file"; then
        log_warn "${name} 已在运行 (PID: $(cat "$pid_file"))"
        return 0
    fi

    devctl_assert_port_available "$name" "$port" || return 1

    log_info "正在启动 ${name}..."
    log_info "  工作目录: ${work_dir}"
    log_info "  命令: ${cmd}"

    local log_file="$PID_DIR/${name}.log"
    cd "$work_dir"
    nohup $cmd > "$log_file" 2>&1 &
    local pid=$!
    echo "$pid" > "$pid_file"

    log_info "${name} 已启动 (PID: $pid)，等待端口 ${port} 就绪..."

    local waited=0
    while [[ -z $(devctl_listen_pids "$port") ]]; do
        sleep 2
        waited=$((waited + 2))
        if [[ $waited -ge 60 ]]; then
            log_error "${name} 启动超时（60 秒内端口 ${port} 未就绪）"
            log_error "最近日志:"
            tail -20 "$log_file"
            devctl_kill_tree "$pid" KILL
            rm -f "$pid_file"
            return 1
        fi
        if ! kill -0 "$pid" 2>/dev/null; then
            log_error "${name} 进程已意外退出"
            log_error "最近日志:"
            tail -20 "$log_file"
            rm -f "$pid_file"
            return 1
        fi
    done

    log_info "${name} 启动成功，端口 ${port} 已就绪 (PID: $pid)"
    return 0
}

# ----------------------------------------------------------
# 状态检查
# ----------------------------------------------------------
show_status() {
    echo "=============================="
    echo " AgentRT 开发环境状态"
    echo "=============================="

    # agt2java
    if is_running "$PID_DIR/agt2java.pid"; then
        local pid
        pid=$(cat "$PID_DIR/agt2java.pid")
        echo -e "  agt2java  (端口 ${AGT2JAVA_PORT}): ${GREEN}运行中${NC}  PID: $pid"
    else
        echo -e "  agt2java  (端口 ${AGT2JAVA_PORT}): ${RED}已停止${NC}"
    fi

    # chatmsg
    if is_running "$PID_DIR/chatmsg.pid"; then
        local pid
        pid=$(cat "$PID_DIR/chatmsg.pid")
        echo -e "  chatmsg   (端口 ${CHATMSG_PORT}): ${GREEN}运行中${NC}  PID: $pid"
    else
        echo -e "  chatmsg   (端口 ${CHATMSG_PORT}): ${RED}已停止${NC}"
    fi

    # ihsmdt-backend（PID 写在 monorepo 根 .run/）
    local ihsmdt_be_pid_file="$PID_DIR/ihsmdt_backend.pid"
    if is_running "$ihsmdt_be_pid_file"; then
        local pid
        pid=$(cat "$ihsmdt_be_pid_file")
        echo -e "  ihsmdt-be (端口 ${IHSMDT_BACKEND_PORT}): ${GREEN}运行中${NC}  PID: $pid"
    else
        echo -e "  ihsmdt-be (端口 ${IHSMDT_BACKEND_PORT}): ${RED}已停止${NC}"
    fi

    # ihsmdt-frontend
    local ihsmdt_fe_pid_file="$PID_DIR/ihsmdt_frontend.pid"
    if is_running "$ihsmdt_fe_pid_file"; then
        local pid
        pid=$(cat "$ihsmdt_fe_pid_file")
        echo -e "  ihsmdt-fe (端口 ${IHSMDT_FRONTEND_PORT}): ${GREEN}运行中${NC}  PID: $pid"
    else
        echo -e "  ihsmdt-fe (端口 ${IHSMDT_FRONTEND_PORT}): ${RED}已停止${NC}"
    fi

    echo "=============================="
}

# ----------------------------------------------------------
# 子命令分发
# ----------------------------------------------------------
cmd_start() {
    case "$1" in
        agt2java)
            start_process "agt2java" \
                "$PID_DIR/agt2java.pid" \
                "$AGT2JAVA_PORT" \
                "$AGT2JAVA_DIR" \
                mvn spring-boot:run -Dmaven.test.skip=true -Dspring-boot.run.arguments="--spring.profiles.active=local"
            ;;
        chatmsg)
            start_process "chatmsg" \
                "$PID_DIR/chatmsg.pid" \
                "$CHATMSG_PORT" \
                "$CHATMSG_DIR" \
                npx vite --port "$CHATMSG_PORT"
            ;;
        ihsmdt)
            start_ihsmdt
            ;;
        ihsmdt-backend)
            start_ihsmdt_backend
            ;;
        ihsmdt-frontend)
            start_ihsmdt_frontend
            ;;
        all|"")
            cmd_start agt2java
            cmd_start ihsmdt-backend
            cmd_start ihsmdt-frontend
            cmd_start chatmsg
            ;;
        *)
            log_error "未知模块: $1 (可用: agt2java, chatmsg, ihsmdt, ihsmdt-backend, ihsmdt-frontend, all)"
            exit 1
            ;;
    esac
}

cmd_stop() {
    case "$1" in
        agt2java)
            stop_process "agt2java" "$PID_DIR/agt2java.pid" "$AGT2JAVA_PORT" "$AGT2JAVA_DIR" "mvn|spring-boot|agt2java"
            ;;
        chatmsg)
            stop_process "chatmsg" "$PID_DIR/chatmsg.pid" "$CHATMSG_PORT" "$CHATMSG_DIR" "vite|npx|node"
            ;;
        ihsmdt)
            stop_ihsmdt
            ;;
        ihsmdt-backend)
            stop_ihsmdt_backend
            ;;
        ihsmdt-frontend)
            stop_ihsmdt_frontend
            ;;
        all|"")
            cmd_stop chatmsg
            cmd_stop ihsmdt-frontend
            cmd_stop ihsmdt-backend
            cmd_stop agt2java
            ;;
        *)
            log_error "未知模块: $1 (可用: agt2java, chatmsg, ihsmdt, ihsmdt-backend, ihsmdt-frontend, all)"
            exit 1
            ;;
    esac
}

cmd_restart() {
    case "$1" in
        agt2java)
            cmd_stop agt2java
            sleep 2
            cmd_start agt2java
            ;;
        chatmsg)
            cmd_stop chatmsg
            sleep 2
            cmd_start chatmsg
            ;;
        ihsmdt)
            cmd_stop ihsmdt
            sleep 2
            cmd_start ihsmdt
            ;;
        ihsmdt-backend)
            cmd_stop ihsmdt-backend
            sleep 2
            cmd_start ihsmdt-backend
            ;;
        ihsmdt-frontend)
            cmd_stop ihsmdt-frontend
            sleep 2
            cmd_start ihsmdt-frontend
            ;;
        all|"")
            cmd_stop all
            sleep 2
            cmd_start all
            ;;
        *)
            log_error "未知模块: $1 (可用: agt2java, chatmsg, ihsmdt, ihsmdt-backend, ihsmdt-frontend, all)"
            exit 1
            ;;
    esac
}

cmd_log() {
    case "$1" in
        agt2java)
            tail -f "$PID_DIR/agt2java.log"
            ;;
        chatmsg)
            tail -f "$PID_DIR/chatmsg.log"
            ;;
        ihsmdt-backend)
            tail -f "$PID_DIR/ihsmdt_backend.log"
            ;;
        ihsmdt-frontend)
            tail -f "$PID_DIR/ihsmdt_frontend.log"
            ;;
        *)
            log_error "请指定模块: agt2java, chatmsg, ihsmdt-backend 或 ihsmdt-frontend"
            exit 1
            ;;
    esac
}

# ----------------------------------------------------------
# 帮助信息
# ----------------------------------------------------------
show_help() {
    echo "用法: devctl.sh <命令> [模块]"
    echo ""
    echo "命令:"
    echo "  start    <模块>   启动模块"
    echo "  stop     <模块>   停止模块"
    echo "  restart  <模块>   重启模块"
    echo "  status            查看所有模块状态"
    echo "  log      <模块>   查看模块日志 (tail -f)"
    echo ""
    echo "模块:"
    echo "  agt2java          Java 后端 (端口 5700)"
    echo "  chatmsg           Vue 前端 (端口 3700)"
    echo "  ihsmdt            IHSMDT 后端+前端 (端口 8091+5010)"
    echo "  ihsmdt-backend    IHSMDT 后端 (端口 8091)"
    echo "  ihsmdt-frontend   IHSMDT 前端 (端口 5010)"
    echo "  all               全部模块 (start/stop/restart 的默认值)"
    echo ""
    echo "示例:"
    echo "  ./devctl.sh start                # 启动全部"
    echo "  ./devctl.sh start agt2java       # 只启动后端"
    echo "  ./devctl.sh start ihsmdt         # 启动 IHSMDT 后端+前端"
    echo "  ./devctl.sh stop chatmsg         # 只停止前端"
    echo "  ./devctl.sh restart all          # 重启全部"
    echo "  ./devctl.sh status               # 查看状态"
    echo "  ./devctl.sh log ihsmdt-backend   # 查看 IHSMDT 后端日志"
}

# ----------------------------------------------------------
# 入口
# ----------------------------------------------------------
main() {
    local command="${1:-}"
    local target="${2:-all}"

    case "$command" in
        start)    cmd_start   "$target" ;;
        stop)     cmd_stop    "$target" ;;
        restart)  cmd_restart "$target" ;;
        status)   show_status ;;
        log)      cmd_log     "$target" ;;
        help|--help|-h) show_help ;;
        "")
            show_help
            echo ""
            show_status
            ;;
        *)
            log_error "未知命令: $command"
            show_help
            exit 1
            ;;
    esac
}

main "$@"