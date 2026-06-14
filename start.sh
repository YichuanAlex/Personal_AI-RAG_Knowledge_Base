#!/bin/bash
# ============================================================
# start.sh - ihs_agtjava 前后端一键启停脚本
# 仅覆盖 agt2java (后端) + chatmsg (前端)，无 ihsmdt 依赖
# ============================================================

set -e

SCRIPT_DIR="$(cd "$(dirname "$0")" && pwd)"
RUN_ROOT="${SCRIPT_DIR}/.run"
PID_DIR="$RUN_ROOT/hup"
AGT2JAVA_DIR="$SCRIPT_DIR/agt2java"
CHATMSG_DIR="$SCRIPT_DIR/chatmsg"

# 端口与 application.properties / .env.development 保持一致
AGT2JAVA_PORT=5700
CHATMSG_PORT=3700

mkdir -p "$PID_DIR"

# 颜色输出
RED='\033[0;31m'
GREEN='\033[0;32m'
YELLOW='\033[1;33m'
NC='\033[0m'

log_info()  { echo -e "${GREEN}[INFO]${NC}  $1"; }
log_warn()  { echo -e "${YELLOW}[WARN]${NC}  $1"; }
log_error() { echo -e "${RED}[ERROR]${NC} $1"; }

# ----------------------------------------------------------
# 进程工具
# ----------------------------------------------------------
# 获取监听指定端口的 PID（优先 ss，兼容 lsof）
listen_pids() {
    local port="$1"
    # ss 方式（Linux 自带）
    if command -v ss >/dev/null 2>&1; then
        ss -tlnp "sport = :$port" 2>/dev/null | grep -oP 'pid=\K[0-9]+' || true
        return
    fi
    # lsof 方式
    if command -v lsof >/dev/null 2>&1; then
        lsof -tiTCP:"$port" -sTCP:LISTEN 2>/dev/null || true
        return
    fi
}

is_running() {
    local pid_file="$1"
    [[ -f "$pid_file" ]] && kill -0 "$(cat "$pid_file")" 2>/dev/null
}

collect_descendants() {
    local root="$1"
    local children
    children=$(pgrep -P "$root" 2>/dev/null || true)
    for c in $children; do
        echo "$c"
        collect_descendants "$c"
    done
}

kill_tree() {
    local root="$1"
    local sig="${2:-TERM}"
    local flag="-${sig}"
    for pid in $(collect_descendants "$root"); do
        kill "$flag" "$pid" 2>/dev/null || true
    done
    kill "$flag" "$root" 2>/dev/null || true
}

wait_pid_gone() {
    local pid="$1" max="${2:-15}" waited=0
    while kill -0 "$pid" 2>/dev/null && [[ $waited -lt $max ]]; do
        sleep 1; waited=$((waited+1))
    done
    ! kill -0 "$pid" 2>/dev/null
}

# ----------------------------------------------------------
# 停止
# ----------------------------------------------------------
stop_service() {
    local name="$1" pid_file="$2" port="$3" work_dir="$4" patterns="$5"

    if is_running "$pid_file"; then
        local pid; pid=$(cat "$pid_file")
        log_info "正在停止 ${name} (PID: $pid)..."
        kill_tree "$pid" TERM
        if ! wait_pid_gone "$pid" 10; then
            log_warn "优雅关闭超时，强制终止 PID: $pid"
            kill_tree "$pid" KILL; sleep 1
        fi
    else
        log_warn "${name} 未在运行"
    fi
    rm -f "$pid_file"

    # 端口兜底：清理残留监听
    local pids; pids=$(listen_pids "$port")
    for pid in $pids; do
        local cmd; cmd=$(ps -p "$pid" -o command= 2>/dev/null || true)
        if [[ "$cmd" == *"$work_dir"* ]] || echo "$cmd" | grep -qE "$patterns"; then
            log_warn "端口 ${port} 残留监听，清理 PID: $pid"
            kill_tree "$pid" TERM
        else
            log_error "端口 ${port} 被非 ${name} 进程占用 (PID: $pid)，跳过"
        fi
    done
    log_info "${name} 已停止"
}

# ----------------------------------------------------------
# 启动
# ----------------------------------------------------------
start_service() {
    local name="$1" pid_file="$2" port="$3" work_dir="$4"
    shift 4
    local cmd="$*"

    if is_running "$pid_file"; then
        log_warn "${name} 已在运行 (PID: $(cat "$pid_file"))"
        return 0
    fi

    # 检查端口是否空闲
    local pids; pids=$(listen_pids "$port")
    if [[ -n "$pids" ]]; then
        log_error "端口 ${port} 已被占用，${name} 无法启动"
        for pid in $pids; do
            log_error "  PID $pid: $(ps -p "$pid" -o command= 2>/dev/null)"
        done
        return 1
    fi

    log_info "正在启动 ${name}..."
    log_info "  工作目录: ${work_dir}"
    log_info "  监听端口: ${port}"

    local log_file="$PID_DIR/${name}.log"
    cd "$work_dir"
    nohup $cmd > "$log_file" 2>&1 &
    local pid=$!
    echo "$pid" > "$pid_file"

    # 等待端口就绪
    local waited=0
    while [[ -z "$(listen_pids "$port")" ]]; do
        sleep 2; waited=$((waited+2))
        if [[ $waited -ge 120 ]]; then
            log_error "${name} 启动超时（120秒内端口 ${port} 未就绪）"
            tail -30 "$log_file"
            kill_tree "$pid" KILL; rm -f "$pid_file"
            return 1
        fi
        if ! kill -0 "$pid" 2>/dev/null; then
            log_error "${name} 进程已意外退出"
            tail -30 "$log_file"; rm -f "$pid_file"
            return 1
        fi
    done

    log_info "${name} 启动成功 ✓  端口 ${port} 就绪 (PID: $pid)"
    log_info "  日志: ${log_file}"
    return 0
}

# ----------------------------------------------------------
# 状态
# ----------------------------------------------------------
show_status() {
    echo "=============================="
    echo " ihs_agtjava 开发环境状态"
    echo "=============================="

    local name pid
    for name_port in "agt2java:$AGT2JAVA_PORT" "chatmsg:$CHATMSG_PORT"; do
        name="${name_port%%:*}"
        local port="${name_port##*:}"
        local pid_file="$PID_DIR/${name}.pid"
        if is_running "$pid_file"; then
            pid=$(cat "$pid_file")
            echo -e "  ${name}  (端口 ${port}): ${GREEN}运行中${NC}  PID: $pid"
        else
            echo -e "  ${name}  (端口 ${port}): ${RED}已停止${NC}"
        fi
    done
    echo "=============================="
}

# ----------------------------------------------------------
# 子命令
# ----------------------------------------------------------
cmd_start() {
    local target="${1:-all}"
    case "$target" in
        agt2java)
            start_service "agt2java" "$PID_DIR/agt2java.pid" "$AGT2JAVA_PORT" \
                "$AGT2JAVA_DIR" \
                mvn spring-boot:run -Dmaven.test.skip=true \
                -Dspring-boot.run.arguments="--spring.profiles.active=local"
            ;;
        chatmsg)
            start_service "chatmsg" "$PID_DIR/chatmsg.pid" "$CHATMSG_PORT" \
                "$CHATMSG_DIR" \
                npx vite --port "$CHATMSG_PORT"
            ;;
        all)
            cmd_start agt2java
            cmd_start chatmsg
            ;;
        *)
            log_error "未知模块: $target (可用: agt2java, chatmsg, all)"
            exit 1
            ;;
    esac
}

cmd_stop() {
    local target="${1:-all}"
    case "$target" in
        agt2java)
            stop_service "agt2java" "$PID_DIR/agt2java.pid" "$AGT2JAVA_PORT" \
                "$AGT2JAVA_DIR" "mvn|spring-boot|agt2java"
            ;;
        chatmsg)
            stop_service "chatmsg" "$PID_DIR/chatmsg.pid" "$CHATMSG_PORT" \
                "$CHATMSG_DIR" "vite|npx|node"
            ;;
        all)
            cmd_stop chatmsg
            cmd_stop agt2java
            ;;
        *)
            log_error "未知模块: $target (可用: agt2java, chatmsg, all)"
            exit 1
            ;;
    esac
}

cmd_restart() {
    local target="${1:-all}"
    cmd_stop "$target"
    sleep 2
    cmd_start "$target"
}

cmd_log() {
    local target="${1:-}"
    case "$target" in
        agt2java|chatmsg)
            tail -f "$PID_DIR/${target}.log"
            ;;
        *)
            log_error "请指定模块: agt2java 或 chatmsg"
            exit 1
            ;;
    esac
}

show_help() {
    echo "用法: ./start.sh <命令> [模块]"
    echo ""
    echo "命令:"
    echo "  start    <模块>   启动模块 (默认 all)"
    echo "  stop     <模块>   停止模块 (默认 all)"
    echo "  restart  <模块>   重启模块 (默认 all)"
    echo "  status            查看状态"
    echo "  log      <模块>   查看日志 (tail -f)"
    echo ""
    echo "模块:"
    echo "  agt2java          Java 后端 (端口 ${AGT2JAVA_PORT})"
    echo "  chatmsg           Vue 前端 (端口 ${CHATMSG_PORT})"
    echo "  all               前端+后端"
    echo ""
    echo "示例:"
    echo "  ./start.sh start              # 一键启动前后端"
    echo "  ./start.sh start agt2java     # 只启动后端"
    echo "  ./start.sh restart chatmsg    # 只重启前端"
    echo "  ./start.sh status             # 查看状态"
    echo "  ./start.sh log agt2java       # 查看后端日志"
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
            show_help; echo ""; show_status
            ;;
        *)
            log_error "未知命令: $command"
            show_help
            exit 1
            ;;
    esac
}

main "$@"