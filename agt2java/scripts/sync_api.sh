#!/usr/bin/env bash
# 从 Consul 同步 REST Swagger Catalog 到 dgspace/system/rest
#
# 用法:
#   ./scripts/sync_api.sh                 # 发现分区 + 全量同步（默认 profile=local）
#   ./scripts/sync_api.sh --no-discover   # 仅同步已有 partition.yaml（更快）
#   ./scripts/sync_api.sh --profile lxl   # 指定 Spring profile
#
# 环境变量:
#   SPRING_PROFILES_ACTIVE   同 --profile，默认 local
#   JAVA_OPTS                附加 JVM 参数
#   REST_AUTH_USERNAME       可选：sync-gateway-prefix=true 时用于 nginx 路由同步
#   REST_AUTH_PASSWORD       可选：同上
#
# Catalog 同步（Consul → Swagger）不需要登录凭据。
# gatewayPrefix 为可选步骤，需同时设置 REST_AUTH_* 与 -Dagentrt.rest.sync.sync-gateway-prefix=true
# 输出目录见 application-{profile}.properties 中 agentrt.dgspace.repo-root/system/rest
set -euo pipefail

SCRIPT_DIR="$(cd "$(dirname "$0")" && pwd)"
AGT2JAVA_DIR="$(cd "$SCRIPT_DIR/.." && pwd)"
MAIN_CLASS="com.winning.ihs.agentrt.rest.sync.RestCatalogSyncRunner"

PROFILE="${SPRING_PROFILES_ACTIVE:-local}"
DISCOVER="true"

usage() {
  cat <<'EOF'
用法: sync_api.sh [选项]

选项:
  --no-discover    跳过 Consul 分区发现，仅同步磁盘上已有 partition.yaml
  --discover       同步前先发现分区（默认）
  --profile NAME   Spring profile，默认 local
  -h, --help       显示帮助

示例:
  ./scripts/sync_api.sh
  ./scripts/sync_api.sh --no-discover
  ./scripts/sync_api.sh --profile lxl
EOF
}

while [[ $# -gt 0 ]]; do
  case "$1" in
    --no-discover)
      DISCOVER="false"
      shift
      ;;
    --discover)
      DISCOVER="true"
      shift
      ;;
    --profile)
      if [[ $# -lt 2 ]]; then
        echo "错误: --profile 需要参数" >&2
        exit 1
      fi
      PROFILE="$2"
      shift 2
      ;;
    --profile=*)
      PROFILE="${1#--profile=}"
      shift
      ;;
    -h|--help)
      usage
      exit 0
      ;;
    *)
      echo "未知参数: $1" >&2
      usage >&2
      exit 1
      ;;
  esac
done

CP_FILE="$(mktemp "${TMPDIR:-/tmp}/agt2java-sync-api-cp.XXXXXX")"
trap 'rm -f "$CP_FILE"' EXIT

echo "==> REST API Catalog 同步"
echo "    模块:     $AGT2JAVA_DIR"
echo "    profile:  $PROFILE"
echo "    discover: $DISCOVER"
echo ""

cd "$AGT2JAVA_DIR"

echo "==> 编译并构建 classpath ..."
mvn -q compile dependency:build-classpath -Dmdep.outputFile="$CP_FILE"

echo "==> 开始同步（约 5–10 分钟，视分区数量与网络而定）..."
set +e
java ${JAVA_OPTS:-} \
  -Dspring.profiles.active="$PROFILE" \
  -Dagentrt.rest.sync.discover-partitions="$DISCOVER" \
  -cp "target/classes:$(cat "$CP_FILE")" \
  "$MAIN_CLASS"
status=$?
set -e

if [[ "$status" -eq 0 ]]; then
  echo ""
  echo "==> 同步完成"
else
  echo ""
  echo "==> 同步失败 (exit $status)" >&2
  exit "$status"
fi
