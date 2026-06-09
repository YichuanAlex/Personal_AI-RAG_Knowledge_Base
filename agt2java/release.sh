#!/usr/bin/env bash
# ============================================================
# release.sh — AgentRT 一键打包 / 发布（S1 嵌入式 Starter | S3 独立服务）
#
# 用法（在 agt2java 目录下）:
#   ./release.sh s3              # S3：仅打包 exec JAR + 交付物到 dist/
#   ./release.sh s1              # S1：打包 thin JAR 并 deploy 到 Maven 私服
#   ./release.sh s1 --local      # S1：仅打包 thin JAR 到 dist/（不上传私服）
#   ./release.sh all             # S3 打包 + S1 发布
#
# 环境变量（S1 deploy）:
#   AGENTRT_MAVEN_REPO_URL   Maven 仓库 URL（必填，除非 pom 已配 distributionManagement）
#   AGENTRT_MAVEN_REPO_ID    settings.xml 中 server id（默认 winning-releases）
#
# 示例:
#   AGENTRT_MAVEN_REPO_URL=http://172.16.9.57:8081/repository/maven-releases/ \
#   AGENTRT_MAVEN_REPO_ID=winning-releases \
#   ./release.sh s1
# ============================================================

set -euo pipefail

SCRIPT_DIR="$(cd "$(dirname "$0")" && pwd)"
AGT2JAVA_DIR="$SCRIPT_DIR"
DIST_ROOT="${AGENTRT_DIST_ROOT:-$AGT2JAVA_DIR/dist}"

RED='\033[0;31m'
GREEN='\033[0;32m'
YELLOW='\033[1;33m'
CYAN='\033[0;36m'
NC='\033[0m'

SKIP_TESTS=1
S1_LOCAL=0
EXTRA_MVN_ARGS=()

log_info()  { echo -e "${GREEN}[INFO]${NC}  $1"; }
log_warn()  { echo -e "${YELLOW}[WARN]${NC}  $1"; }
log_error() { echo -e "${RED}[ERROR]${NC} $1"; }
log_step()  { echo -e "${CYAN}[STEP]${NC}  $1"; }

usage() {
    cat <<'EOF'
AgentRT 一键打包 / 发布

用法:
  ./release.sh <mode> [选项]

模式:
  s3          独立服务（Fat JAR）：mvn package，产出 exec JAR + 配置/文档到 dist/s3-*
  s1          嵌入式 Starter：mvn package/deploy，发布 thin JAR 到 Maven 私服
  s1 --local  嵌入式 Starter：仅打包 thin JAR 到 dist/s1-*（不上传私服）
  all         先 s3 打包，再 s1 发布

选项:
  --run-tests       执行 mvn test（默认跳过测试以加快发布）
  --local           同 s1 --local，仅本地 dist 交付
  -o, --output DIR  输出根目录（默认 agt2java/dist）
  -h, --help        显示帮助

S1 发布需配置:
  1. pom.xml 中 distributionManagement（或环境变量 AGENTRT_MAVEN_REPO_URL / AGENTRT_MAVEN_REPO_ID）
  2. ~/.m2/settings.xml 中对应 server 凭据（SNAPSHOT 版用 winning-snapshots，否则 winning-releases）
     401 Unauthorized 即此凭据缺失或错误

产物说明:
  S3  → agentrt-{version}-exec.jar   （java -jar 部署，仅 dist 交付，不上传私服）
  S1  → agentrt-{version}.jar         （deploy:deploy-file 仅上传 thin jar，不上传 exec）

EOF
}

parse_args() {
    MODE=""
    local positional=()
    while [[ $# -gt 0 ]]; do
        case "$1" in
            s1|s3|all)
                MODE="$1"
                shift
                ;;
            --local)
                S1_LOCAL=1
                shift
                ;;
            --run-tests)
                SKIP_TESTS=0
                shift
                ;;
            --skip-tests)
                SKIP_TESTS=1
                shift
                ;;
            -o|--output)
                DIST_ROOT="$2"
                shift 2
                ;;
            -h|--help|help)
                usage
                exit 0
                ;;
            --)
                shift
                EXTRA_MVN_ARGS+=("$@")
                break
                ;;
            -*)
                log_error "未知选项: $1"
                usage
                exit 1
                ;;
            *)
                positional+=("$1")
                shift
                ;;
        esac
    done

    if [[ -z "$MODE" && ${#positional[@]} -gt 0 ]]; then
        MODE="${positional[0]}"
    fi

    if [[ -z "$MODE" ]]; then
        usage
        exit 1
    fi
}

read_project_version() {
    cd "$AGT2JAVA_DIR"
    mvn help:evaluate -Dexpression=project.version -q -DforceStdout
}

read_project_artifact() {
    cd "$AGT2JAVA_DIR"
    mvn help:evaluate -Dexpression=project.artifactId -q -DforceStdout
}

mvn_build() {
    cd "$AGT2JAVA_DIR"
    local mvn_cmd=(mvn -P!dev "$@")
    if [[ "$SKIP_TESTS" -eq 1 ]]; then
        mvn_cmd+=(-DskipTests)
    fi
    if [[ ${#EXTRA_MVN_ARGS[@]} -gt 0 ]]; then
        mvn_cmd+=("${EXTRA_MVN_ARGS[@]}")
    fi
    log_step "执行: ${mvn_cmd[*]}"
    "${mvn_cmd[@]}"
}

assert_jars_after_package() {
    local version="$1"
    local thin="$AGT2JAVA_DIR/target/${ARTIFACT_ID}-${version}.jar"
    local exec_jar="$AGT2JAVA_DIR/target/${ARTIFACT_ID}-${version}-exec.jar"

    if [[ ! -f "$thin" ]]; then
        log_error "未找到 thin JAR: $thin"
        exit 1
    fi
    if [[ ! -f "$exec_jar" ]]; then
        log_error "未找到 exec JAR: $exec_jar"
        exit 1
    fi
    THIN_JAR="$thin"
    EXEC_JAR="$exec_jar"
    log_info "thin JAR: $(basename "$THIN_JAR") ($(du -h "$THIN_JAR" | cut -f1))"
    log_info "exec JAR: $(basename "$EXEC_JAR") ($(du -h "$EXEC_JAR" | cut -f1))"
}

copy_docs_bundle() {
    local dest="$1"
    mkdir -p "$dest/docs"
    local docs=(
        "docs/设计方案/集成方案.md"
        "docs/设计方案/S1-S3单模块集成方案.md"
        "docs/设计方案/对接标准.md"
        "docs/testcase/s1-s3-integration.md"
    )
    for f in "${docs[@]}"; do
        if [[ -f "$AGT2JAVA_DIR/$f" ]]; then
            cp "$AGT2JAVA_DIR/$f" "$dest/docs/"
        fi
    done
}

copy_config_examples() {
    local dest="$1"
    mkdir -p "$dest/config"
    local examples=(
        "config/agentrt.properties.example"
        "config/agentrt-standalone.properties.example"
        "config/agentrt-embedded.properties.example"
    )
    for f in "${examples[@]}"; do
        if [[ -f "$AGT2JAVA_DIR/$f" ]]; then
            cp "$AGT2JAVA_DIR/$f" "$dest/config/"
        fi
    done
}

write_s3_readme() {
    local dest="$1"
    local version="$2"
    cat > "$dest/README.txt" <<EOF
AgentRT S3 独立服务交付包
版本: ${version}
构建时间: $(date '+%Y-%m-%d %H:%M:%S')

【启动】
  mkdir -p config
  cp config/agentrt-standalone.properties.example config/agentrt.properties
  # 编辑 config/agentrt.properties 填写 DB/LLM/dgspace

  java -jar $(basename "$EXEC_JAR") \\
    --spring.profiles.active=standalone \\
    --AGENTRT_CONFIG_HOME=./config

【配置】
  外置 Properties：config/agentrt.properties（见 config/*.example）
  不再使用 legacy bundles；资源根由 agentrt.dgspace.repo-root 指定。

【网关】
  Nginx 将 /agentrt/ 代理到本服务根路径（strip 前缀），SSE 需 proxy_buffering off。

【文档】
  见 docs/ 目录。

【注意】
  本包为 S3 形态，勿将 *-exec.jar 作为 Maven 依赖嵌入宿主（S1 请用 thin jar）。
EOF
}

write_s1_readme() {
    local dest="$1"
    local version="$2"
    cat > "$dest/README.txt" <<EOF
AgentRT S1 嵌入式 Starter 交付包
版本: ${version}
构建时间: $(date '+%Y-%m-%d %H:%M:%S')

【Maven 依赖】
  <dependency>
    <groupId>com.winning.ihs</groupId>
    <artifactId>${ARTIFACT_ID}</artifactId>
    <version>${version}</version>
  </dependency>

【配置】
  classpath 默认由 AgentRT EnvironmentPostProcessor 加载 META-INF/agentrt/*.properties。
  外置覆盖：复制 config/agentrt-embedded.properties.example → config/agentrt.properties，
  并设置 AGENTRT_CONFIG_HOME=./config（或等价路径）。
  关键项: agentrt.mode=embedded, agentrt.web.base-path=/agentrt

【验证】
  curl http://宿主:端口/agentrt/ping

【注意】
  仅依赖 $(basename "$THIN_JAR")，禁止依赖 *-exec.jar。
  不再使用 legacy bundles。
EOF
}

release_s3() {
    local version
    version="$(read_project_version)"
    local stamp
    stamp="$(date '+%Y%m%d-%H%M%S')"
    local out_dir="$DIST_ROOT/s3-${ARTIFACT_ID}-${version}-${stamp}"

    log_info "========== S3 独立服务：仅打包 =========="
    mvn_build clean package
    assert_jars_after_package "$version"

    log_step "组装交付目录: $out_dir"
    mkdir -p "$out_dir/conf"
    cp "$EXEC_JAR" "$out_dir/"
    copy_config_examples "$out_dir"
    copy_docs_bundle "$out_dir"
    write_s3_readme "$out_dir" "$version"

    log_info "S3 打包完成: $out_dir"
    log_info "启动示例: java -jar $out_dir/$(basename "$EXEC_JAR") --spring.profiles.active=standalone"
}

release_s1_local_bundle() {
    local version="$1"
    local stamp
    stamp="$(date '+%Y%m%d-%H%M%S')"
    local out_dir="$DIST_ROOT/s1-${ARTIFACT_ID}-${version}-${stamp}"

    log_step "组装 S1 本地交付目录: $out_dir"
    mkdir -p "$out_dir/conf"
    cp "$THIN_JAR" "$out_dir/"
    cp "$AGT2JAVA_DIR/pom.xml" "$out_dir/${ARTIFACT_ID}-${version}.pom"
    copy_config_examples "$out_dir"
    copy_docs_bundle "$out_dir"
    write_s1_readme "$out_dir" "$version"

    log_info "S1 本地交付包: $out_dir"
    log_info "离线安装: mvn install:install-file -Dfile=$out_dir/$(basename "$THIN_JAR") \\"
    log_info "  -DpomFile=$out_dir/${ARTIFACT_ID}-${version}.pom"
}

pom_has_distribution_management() {
    grep -q '<distributionManagement>' "$AGT2JAVA_DIR/pom.xml" 2>/dev/null
}

# 解析 deploy 目标仓库（SNAPSHOT → snapshotRepository，否则 → repository）
resolve_deploy_repository() {
    local version="$1"
    cd "$AGT2JAVA_DIR"

    if [[ -n "${AGENTRT_MAVEN_REPO_URL:-}" && -n "${AGENTRT_MAVEN_REPO_ID:-}" ]]; then
        DEPLOY_REPO_URL="$AGENTRT_MAVEN_REPO_URL"
        DEPLOY_REPO_ID="$AGENTRT_MAVEN_REPO_ID"
        return 0
    fi

    if ! pom_has_distribution_management; then
        return 1
    fi

    if [[ "$version" == *-SNAPSHOT ]]; then
        DEPLOY_REPO_ID="$(mvn help:evaluate -Dexpression=project.distributionManagement.snapshotRepository.id -q -DforceStdout 2>/dev/null | tr -d '\r')"
        DEPLOY_REPO_URL="$(mvn help:evaluate -Dexpression=project.distributionManagement.snapshotRepository.url -q -DforceStdout 2>/dev/null | tr -d '\r')"
    else
        DEPLOY_REPO_ID="$(mvn help:evaluate -Dexpression=project.distributionManagement.repository.id -q -DforceStdout 2>/dev/null | tr -d '\r')"
        DEPLOY_REPO_URL="$(mvn help:evaluate -Dexpression=project.distributionManagement.repository.url -q -DforceStdout 2>/dev/null | tr -d '\r')"
    fi

    if [[ -z "$DEPLOY_REPO_ID" || "$DEPLOY_REPO_ID" == "null" || -z "$DEPLOY_REPO_URL" || "$DEPLOY_REPO_URL" == "null" ]]; then
        return 1
    fi
}

has_maven_server_credentials() {
    local repo_id="$1"
    for settings in "${HOME}/.m2/settings.xml" "${MAVEN_HOME:-}/conf/settings.xml"; do
        [[ -f "$settings" ]] || continue
        if grep -q "<id>${repo_id}</id>" "$settings" 2>/dev/null; then
            return 0
        fi
    done
    return 1
}

deploy_thin_jar_only() {
    local version="$1"
    log_step "发布 thin JAR 到 Maven 私服（不上传 *-exec.jar）"
    log_info "仓库: id=$DEPLOY_REPO_ID url=$DEPLOY_REPO_URL"
    log_info "坐标: com.winning.ihs:${ARTIFACT_ID}:${version}"

    if ! has_maven_server_credentials "$DEPLOY_REPO_ID"; then
        log_warn "未在 ~/.m2/settings.xml 或 \$MAVEN_HOME/conf/settings.xml 找到 server id=\"${DEPLOY_REPO_ID}\" 的凭据"
        log_warn "401 时请配置: <server><id>${DEPLOY_REPO_ID}</id><username>...</username><password>...</password></server>"
    fi

    mvn deploy:deploy-file \
        -DgroupId=com.winning.ihs \
        -DartifactId="$ARTIFACT_ID" \
        -Dversion="$version" \
        -Dpackaging=jar \
        -Dfile="$THIN_JAR" \
        -DpomFile="$AGT2JAVA_DIR/pom.xml" \
        -Durl="$DEPLOY_REPO_URL" \
        -DrepositoryId="$DEPLOY_REPO_ID"
}

release_s1_deploy() {
    local version
    version="$(read_project_version)"

    log_info "========== S1 嵌入式 Starter：打包并发布 =========="
    mvn_build clean package
    assert_jars_after_package "$version"

    release_s1_local_bundle "$version"

    if [[ "$S1_LOCAL" -eq 1 ]]; then
        log_warn "S1 --local：已跳过 Maven deploy，仅生成本地 dist 交付包"
        return 0
    fi

    cd "$AGT2JAVA_DIR"
    if ! resolve_deploy_repository "$version"; then
        log_error "S1 发布失败: 未配置 Maven 仓库"
        log_error "请任选其一:"
        log_error "  1) 在 pom.xml 添加 distributionManagement，并在 ~/.m2/settings.xml 配置对应 server 凭据"
        log_error "  2) 设置 AGENTRT_MAVEN_REPO_URL 与 AGENTRT_MAVEN_REPO_ID"
        log_error "  3) 使用 --local 仅生成本地 dist 包"
        exit 1
    fi

    deploy_thin_jar_only "$version"

    log_info "S1 已发布 Maven 坐标: com.winning.ihs:${ARTIFACT_ID}:${version}"
    log_info "宿主依赖 thin JAR，勿使用 classifier=exec"
}

main() {
    parse_args "$@"
    ARTIFACT_ID="$(read_project_artifact)"

    case "$MODE" in
        s3)
            release_s3
            ;;
        s1)
            release_s1_deploy
            ;;
        all)
            release_s3
            release_s1_deploy
            ;;
        *)
            log_error "未知模式: $MODE"
            usage
            exit 1
            ;;
    esac

    log_info "全部完成."
}

main "$@"
