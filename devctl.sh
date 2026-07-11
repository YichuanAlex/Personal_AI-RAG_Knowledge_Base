#!/bin/bash
# ============================================================
# devctl.sh - AgentRT 开发环境控制脚本
# 覆盖 backend (后端, 5800) + frontend (前端, 5174)
# 覆盖 backend (后端, 5800) + frontend (前端, 5174)
# ============================================================

set -e

SCRIPT_DIR="$(cd "$(dirname "$0")" && pwd)"

# 自动加载 .env（若存在），让环境变量注入 devctl 启动的子进程
if [[ -f "$SCRIPT_DIR/.env" ]]; then
    set -a
    source "$SCRIPT_DIR/.env"
    set +a
fi

RUN_ROOT="${AGENTRT_RUN_ROOT:-$SCRIPT_DIR/.run}"
PID_DIR="$RUN_ROOT/hup"
BACKEND_DIR="$SCRIPT_DIR/backend"
FRONTEND_DIR="$SCRIPT_DIR/frontend"

# 端口与 application.properties / vite.config.ts 保持一致
BACKEND_PORT=5800
FRONTEND_PORT=5174

# ---- RAG 文档解析 OCR 子服务(随 backend 一起启停) ----
# ocr-llama:    llama.cpp server, PaddleOCR-VL 模型做 VL 识别
# ocr-pipeline: Python FastAPI, PP-DocLayout 版面检测 + 图裁切 + 编排
OCR_LLAMA_PORT="${OCR_LLAMA_PORT:-8127}"
OCR_PIPELINE_PORT="${OCR_PIPELINE_PORT:-8128}"
# llama-server 并发槽位：与 python pipeline PAGE_CONCURRENCY(默认3) 对齐，实现多页并行 OCR。
# 单模型单进程，仅 KV cache 随槽位增长；context 相应提高到 24576 保证每槽 ~8192 token。
OCR_LLAMA_PARALLEL="${OCR_LLAMA_PARALLEL:-3}"
# Python pipeline worker 默认 1。多个 worker 会重复加载 0.9B 模型，M4 32GB 下会导致 worker 死亡/空响应。
OCR_PIPELINE_WORKERS="${OCR_PIPELINE_WORKERS:-1}"
OCR_MODEL_DIR="$RUN_ROOT/models/paddleocr-vl"
OCR_VENV="$SCRIPT_DIR/.venv-paddleocr/bin"
OCR_PIPELINE_APPDIR="$SCRIPT_DIR/agentrt-rag/python-pipeline"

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
    if command -v ss >/dev/null 2>&1; then
        ss -tlnp "sport = :$port" 2>/dev/null | grep -oP 'pid=\K[0-9]+' || true
        return
    fi
    if command -v lsof >/dev/null 2>&1; then
        lsof -tiTCP:"$port" -sTCP:LISTEN 2>/dev/null || true
        return
    fi
}

process_cmdline() {
    local pid="$1"
    ps -p "$pid" -o command= 2>/dev/null || true
}

process_cwd() {
    local pid="$1"
    if ! command -v lsof >/dev/null 2>&1; then
        return 0
    fi
    lsof -a -p "$pid" -d cwd -Fn 2>/dev/null | awk '/^n/ { print substr($0, 2); exit }'
}

describe_pid() {
    local pid="$1"
    local cmd cwd
    cmd=$(process_cmdline "$pid")
    cwd=$(process_cwd "$pid")
    log_error "  PID ${pid}: ${cmd:-<unknown>}"
    if [[ -n "$cwd" ]]; then
        log_error "         cwd: ${cwd}"
    fi
}

process_owned_by() {
    local pid="$1"
    local work_dir="$2"
    local patterns="${3:-}"

    if ! kill -0 "$pid" 2>/dev/null; then
        return 1
    fi

    local cmd cwd
    cmd=$(process_cmdline "$pid")
    cwd=$(process_cwd "$pid")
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

collect_descendants() {
    local root="$1"
    local children c
    children=$(pgrep -P "$root" 2>/dev/null || true)
    for c in $children; do
        echo "$c"
        collect_descendants "$c"
    done
}

kill_tree() {
    local root="$1"
    local signal="$2"
    local sig_flag="-TERM"
    [[ "$signal" == "KILL" ]] && sig_flag="-KILL"

    local descendants pid
    descendants=$(collect_descendants "$root")
    for pid in $descendants; do
        kill "$sig_flag" "$pid" 2>/dev/null || true
    done
    kill "$sig_flag" "$root" 2>/dev/null || true
}

wait_pid_gone() {
    local pid="$1"
    local max_wait="${2:-10}"
    local waited=0
    while kill -0 "$pid" 2>/dev/null && [[ $waited -lt $max_wait ]]; do
        sleep 1
        waited=$((waited + 1))
    done
    ! kill -0 "$pid" 2>/dev/null
}

# 等待端口不再有 LISTEN（仅关心监听态，TIME_WAIT 不影响启动）
wait_port_free() {
    local port="$1"
    local max_wait="${2:-20}"
    local waited=0
    while [[ -n "$(listen_pids "$port")" ]]; do
        if [[ $waited -ge $max_wait ]]; then
            return 1
        fi
        sleep 1
        waited=$((waited + 1))
    done
    return 0
}

# 整树清理：spring-boot:run 派生 perl→bash→mvn→java 进程树同属一个会话/进程组
# （setsid 使启动包装进程成为组首）。按进程组发信号可一次清空整棵树，
# 避免只杀 JVM 监听 PID 而遗留 mvn 父进程。禁止误杀自身所在进程组。
kill_group() {
    local pid="$1"
    local signal="${2:-TERM}"
    local sig_flag="-TERM"
    [[ "$signal" == "KILL" ]] && sig_flag="-KILL"

    local pgid
    pgid=$(ps -p "$pid" -o pgid= 2>/dev/null | tr -d ' ')
    if [[ -z "$pgid" || "$pgid" == "1" ]]; then
        kill "$sig_flag" "$pid" 2>/dev/null || true
        return
    fi

    local my_pgid
    my_pgid=$(ps -p "$$" -o pgid= 2>/dev/null | tr -d ' ')

    if [[ -n "$my_pgid" && "$pgid" == "$my_pgid" ]]; then
        kill_tree "$pid" "$signal"
        return
    fi

    kill "$sig_flag" "-$pgid" 2>/dev/null || kill_tree "$pid" "$signal"
}

# 端口兜底：清理归属本服务的残留监听，拒绝清理非本服务进程
stop_port_listeners() {
    local name="$1"
    local port="$2"
    local work_dir="$3"
    local patterns="${4:-}"

    local pids pid
    pids=$(listen_pids "$port")
    if [[ -z "$pids" ]]; then
        return 0
    fi

    local to_kill=() rejected=0
    for pid in $pids; do
        if process_owned_by "$pid" "$work_dir" "$patterns"; then
            to_kill+=("$pid")
        else
            rejected=1
            log_error "端口 ${port} 仍被非 ${name} 进程监听，拒绝清理:"
            describe_pid "$pid"
        fi
    done

    if [[ $rejected -eq 1 ]]; then
        exit 1
    fi

    for pid in "${to_kill[@]}"; do
        log_warn "端口 ${port} 仍有本服务残留监听，清理进程组 (根 PID: $pid)"
        kill_group "$pid" TERM
        if ! wait_pid_gone "$pid" 10; then
            log_warn "优雅关闭超时，对进程组强杀 (根 PID: $pid)"
            kill_group "$pid" KILL
        fi
        if ! wait_pid_gone "$pid" 5; then
            log_warn "进程 (PID: $pid) 仍存活，二次强杀"
            kill_group "$pid" KILL
            sleep 1
        fi
    done

    # 关键修复：轮询端口直到真正无 LISTEN，避免僵尸 mvn/java 仍占端口
    # 导致后续 start 的 assert_port_available 失败（连续 restart 崩溃根因）。
    if ! wait_port_free "$port" 20; then
        log_error "等待端口 ${port} 释放超时，仍存在以下监听:"
        for pid in $(listen_pids "$port"); do
            describe_pid "$pid"
        done
        exit 1
    fi
    log_info "端口 ${port} 已确认释放"
}

assert_port_available() {
    local name="$1"
    local port="$2"

    local pids pid
    pids=$(listen_pids "$port")
    if [[ -z "$pids" ]]; then
        return 0
    fi
    log_error "端口 ${port} 已被占用，${name} 无法启动"
    for pid in $pids; do
        describe_pid "$pid"
    done
    return 1
}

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
    local name="$1" pid_file="$2" port="$3" work_dir="$4" patterns="${5:-}"

    if is_running "$pid_file"; then
        local pid
        pid=$(cat "$pid_file")
        log_info "正在停止 ${name} (PID: $pid)..."
        kill_group "$pid" TERM
        if ! wait_pid_gone "$pid" 10; then
            log_warn "优雅关闭超时，强制终止进程树 (根 PID: $pid)"
            kill_group "$pid" KILL
            sleep 1
        fi
    else
        log_warn "${name} 未在运行（PID 文件不存在或进程已退出）"
    fi
    rm -f "$pid_file"

    stop_port_listeners "$name" "$port" "$work_dir" "$patterns"
    log_info "${name} 已停止"
}

# ----------------------------------------------------------
# 通用：启动进程（后台启动，记录 PID，验证端口监听）
# ----------------------------------------------------------
start_process() {
    local name="$1" pid_file="$2" port="$3" work_dir="$4"
    shift 4
    local cmd="$*"

    if is_running "$pid_file"; then
        log_warn "${name} 已在运行 (PID: $(cat "$pid_file"))"
        return 0
    fi

    assert_port_available "$name" "$port" || return 1

    log_info "正在启动 ${name}..."
    log_info "  工作目录: ${work_dir}"
    log_info "  监听端口: ${port}"

    local log_file="$PID_DIR/${name}.log"
    cd "$work_dir"
    # macOS 无 setsid，用 perl 调 POSIX::setsid 让进程脱离终端会话，
    # 避免 nohup 仍被 shell 进程组清理（Cursor shell 命令结束时杀整个进程组）。
    # 用 bash -c 包裹 cmd，支持 && 串联等多语句命令。
    if command -v perl >/dev/null 2>&1; then
        nohup perl -e 'use POSIX qw(setsid); setsid(); exec @ARGV' bash -c "$cmd" > "$log_file" 2>&1 &
    else
        nohup bash -c "$cmd" > "$log_file" 2>&1 &
    fi
    local pid=$!
    echo "$pid" > "$pid_file"

    log_info "${name} 已启动 (PID: $pid)，等待端口 ${port} 就绪..."

    local waited=0
    while [[ -z "$(listen_pids "$port")" ]]; do
        sleep 2
        waited=$((waited + 2))
        if [[ $waited -ge 120 ]]; then
            log_error "${name} 启动超时（120秒内端口 ${port} 未就绪）"
            log_error "最近日志:"
            tail -30 "$log_file"
            kill_tree "$pid" KILL
            rm -f "$pid_file"
            return 1
        fi
        if ! kill -0 "$pid" 2>/dev/null; then
            log_error "${name} 进程已意外退出"
            log_error "最近日志:"
            tail -30 "$log_file"
            rm -f "$pid_file"
            return 1
        fi
    done

    log_info "${name} 启动成功  端口 ${port} 就绪 (PID: $pid)"

    # nohup mvn spring-boot:run 会 fork JVM 子进程才是真正监听端口的进程；
    # mvn 父进程可能先退出，导致 pid 文件记录的 PID 失效。用 listen_pids 取真实监听 PID 覆盖。
    local listen_pid
    listen_pid=$(listen_pids "$port" | head -1)
    if [[ -n "$listen_pid" ]] && [[ "$listen_pid" != "$pid" ]]; then
        echo "$listen_pid" > "$pid_file"
        log_info "  实际监听 PID: ${listen_pid}（mvn 父进程 ${pid} 已由 JVM 接管）"
    fi

    log_info "  日志: ${log_file}"
    return 0
}

# ----------------------------------------------------------
# 状态检查
# ----------------------------------------------------------
show_status() {
    echo "=============================="
    echo " AgentRT 开发环境状态"
    echo "=============================="

    if is_running "$PID_DIR/backend.pid"; then
        local pid
        pid=$(cat "$PID_DIR/backend.pid")
        echo -e "  backend   (端口 ${BACKEND_PORT}): ${GREEN}运行中${NC}  PID: $pid"
    else
        echo -e "  backend   (端口 ${BACKEND_PORT}): ${RED}已停止${NC}"
    fi

    if is_running "$PID_DIR/frontend.pid"; then
        local pid
        pid=$(cat "$PID_DIR/frontend.pid")
        echo -e "  frontend  (端口 ${FRONTEND_PORT}): ${GREEN}运行中${NC}  PID: $pid"
    else
        echo -e "  frontend  (端口 ${FRONTEND_PORT}): ${RED}已停止${NC}"
    fi

    if is_running "$PID_DIR/ocr-llama.pid"; then
        echo -e "  ocr-llama (端口 ${OCR_LLAMA_PORT}): ${GREEN}运行中${NC}  PID: $(cat "$PID_DIR/ocr-llama.pid")"
    else
        echo -e "  ocr-llama (端口 ${OCR_LLAMA_PORT}): ${RED}已停止${NC}"
    fi

    if is_running "$PID_DIR/ocr-pipeline.pid"; then
        echo -e "  ocr-pipe  (端口 ${OCR_PIPELINE_PORT}): ${GREEN}运行中${NC}  PID: $(cat "$PID_DIR/ocr-pipeline.pid")"
    else
        echo -e "  ocr-pipe  (端口 ${OCR_PIPELINE_PORT}): ${RED}已停止${NC}"
    fi

    echo "=============================="
}

# ----------------------------------------------------------
# 子命令分发
# ----------------------------------------------------------
cmd_start() {
    case "$1" in
        ocr-llama)
            # llama.cpp server: PaddleOCR-VL 模型(VL 识别)。首次加载模型约 20s。
            if [[ ! -f "$OCR_MODEL_DIR/PaddleOCR-VL-1.6.gguf" ]]; then
                log_warn "OCR 模型缺失: $OCR_MODEL_DIR/PaddleOCR-VL-1.6.gguf，跳过 ocr-llama 启动"
                return 0
            fi
            if ! command -v llama-server >/dev/null 2>&1; then
                log_warn "未找到 llama-server 命令(brew install llama.cpp)，跳过 ocr-llama 启动"
                return 0
            fi
            start_process "ocr-llama" \
                "$PID_DIR/ocr-llama.pid" \
                "$OCR_LLAMA_PORT" \
                "$OCR_MODEL_DIR" \
                "llama-server -m PaddleOCR-VL-1.6.gguf --mmproj PaddleOCR-VL-1.6-mmproj.gguf --host 127.0.0.1 --port $OCR_LLAMA_PORT --temp 0 -ngl 99 --jinja -c 24576 --parallel ${OCR_LLAMA_PARALLEL:-3}"
            ;;
        ocr-pipeline)
            # Python FastAPI: 版面检测 + 图裁切 + 编排。首次请求懒加载 layout+VL 模型。
            if [[ ! -x "$OCR_VENV/uvicorn" ]]; then
                log_warn "未找到 $OCR_VENV/uvicorn(.venv-paddleocr 未建)，跳过 ocr-pipeline 启动"
                return 0
            fi
            start_process "ocr-pipeline" \
                "$PID_DIR/ocr-pipeline.pid" \
                "$OCR_PIPELINE_PORT" \
                "$OCR_PIPELINE_APPDIR" \
                "OCR_OUTPUT_DIR='$RUN_ROOT/data/rag-parse' OCR_VL_SERVER_URL='http://127.0.0.1:$OCR_LLAMA_PORT/v1' PADDLE_PDX_MODEL_SOURCE=huggingface '$OCR_VENV/uvicorn' server:app --host 127.0.0.1 --port $OCR_PIPELINE_PORT --workers ${OCR_PIPELINE_WORKERS:-1}"
            ;;
        backend)
            # OCR 子服务随 backend 一起起(不阻断 backend:子服务缺失仅告警)
            cmd_start ocr-llama || true
            cmd_start ocr-pipeline || true
            # 先 install backend reactor（更新 backend + agt2java + agentrt-rag），再只在 backend 跑 spring-boot:run
            start_process "backend" \
                "$PID_DIR/backend.pid" \
                "$BACKEND_PORT" \
                "$SCRIPT_DIR" \
                "mvn -pl backend -am -DskipTests install -q && mvn -pl backend -DskipTests spring-boot:run -Dspring-boot.run.profiles=\${SPRING_PROFILES_ACTIVE:-dev,local}"
            ;;
        frontend)
            # frontend 宿主应用（agentrt/frontend）+ 代理到 backend(5800)；端口 5173
            start_process "frontend" \
                "$PID_DIR/frontend.pid" \
                "$FRONTEND_PORT" \
                "$FRONTEND_DIR" \
                npm run dev
            ;;
        all|"")
            cmd_start backend
            cmd_start frontend
            ;;
        *)
            log_error "未知模块: $1 (可用: backend, frontend, all)"
            exit 1
            ;;
    esac
}

cmd_stop() {
    case "$1" in
        ocr-llama)
            stop_process "ocr-llama" "$PID_DIR/ocr-llama.pid" "$OCR_LLAMA_PORT" "$OCR_MODEL_DIR" "llama-server"
            ;;
        ocr-pipeline)
            stop_process "ocr-pipeline" "$PID_DIR/ocr-pipeline.pid" "$OCR_PIPELINE_PORT" "$OCR_PIPELINE_APPDIR" "uvicorn|python|server:app"
            ;;
        backend)
            stop_process "backend" "$PID_DIR/backend.pid" "$BACKEND_PORT" "$SCRIPT_DIR" "mvn|spring-boot|backend|AgentRTApplication"
            cmd_stop ocr-pipeline
            cmd_stop ocr-llama
            ;;
        frontend)
            stop_process "frontend" "$PID_DIR/frontend.pid" "$FRONTEND_PORT" "$FRONTEND_DIR" "vite|npx|node"
            ;;
        all|"")
            cmd_stop frontend
            cmd_stop backend
            ;;
        *)
            log_error "未知模块: $1 (可用: backend, frontend, all)"
            exit 1
            ;;
    esac
}

cmd_restart() {
    case "$1" in
        ocr-llama)
            cmd_stop ocr-llama; sleep 2; cmd_start ocr-llama
            ;;
        ocr-pipeline)
            cmd_stop ocr-pipeline; sleep 2; cmd_start ocr-pipeline
            ;;
        ocr)
            cmd_stop ocr-pipeline; cmd_stop ocr-llama; sleep 2
            cmd_start ocr-llama; cmd_start ocr-pipeline
            ;;
        backend)
            cmd_stop backend
            sleep 2
            cmd_start backend
            ;;
        frontend)
            cmd_stop frontend
            sleep 2
            cmd_start frontend
            ;;
        all|"")
            cmd_stop all
            sleep 2
            cmd_start all
            ;;
        *)
            log_error "未知模块: $1 (可用: backend, frontend, all)"
            exit 1
            ;;
    esac
}

cmd_log() {
    case "$1" in
        backend)      tail -f "$PID_DIR/backend.log" ;;
        frontend)     tail -f "$PID_DIR/frontend.log" ;;
        ocr-llama)    tail -f "$PID_DIR/ocr-llama.log" ;;
        ocr-pipeline) tail -f "$PID_DIR/ocr-pipeline.log" ;;
        *)
            log_error "请指定模块: backend / frontend / ocr-llama / ocr-pipeline"
            exit 1
            ;;
    esac
}

# ----------------------------------------------------------
# 帮助信息
# ----------------------------------------------------------
show_help() {
    echo "用法: ./devctl.sh <命令> [模块]"
    echo ""
    echo "命令:"
    echo "  start    <模块>   启动模块 (默认 all)"
    echo "  stop     <模块>   停止模块 (默认 all)"
    echo "  restart  <模块>   重启模块 (默认 all)"
    echo "  status            查看状态"
    echo "  log      <模块>   查看日志 (tail -f)"
    echo ""
    echo "模块:"
    echo "  backend           Java 后端 (端口 ${BACKEND_PORT}) + 自动带起 ocr-llama/ocr-pipeline"
    echo "  frontend          Vue 前端 (端口 ${FRONTEND_PORT}, 代理到 backend ${BACKEND_PORT})"
    echo "  ocr-llama         PaddleOCR-VL llama-server (端口 ${OCR_LLAMA_PORT}, VL 识别)"
    echo "  ocr-pipeline      版面解析 Python 服务 (端口 ${OCR_PIPELINE_PORT}, layout+图裁切)"
    echo "  ocr               ocr-llama + ocr-pipeline (仅 restart 支持)"
    echo "  all               前端+后端 (backend 会自动带起 ocr 子服务)"
    echo ""
    echo "ihsmdt 服务请使用: ../ihsmdt/devctl.sh start-ihsmdt"
    echo ""
    echo "示例:"
    echo "  ./devctl.sh start                # 一键启动 backend + frontend"
    echo "  ./devctl.sh start backend        # 只启动后端"
    echo "  ./devctl.sh restart frontend     # 只重启前端"
    echo "  ./devctl.sh status               # 查看状态"
    echo "  ./devctl.sh log backend          # 查看后端日志"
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
