#!/bin/bash
# bundle-jre.sh — Download and bundle a JRE for local mode packaging.
# Usage: ./scripts/bundle-jre.sh [platform] [--local-jdk <path>]
#   platform: mac-arm64 | mac-x64 | win-x64 | linux-x64 | linux-arm64
#   Default: mac-arm64 (current platform)
#   --local-jdk <path>: Use a local JDK/JRE instead of downloading from Adoptium

set -e

PLATFORM=""
LOCAL_JDK_PATH=""

# Parse arguments
for arg in "$@"; do
  case "$arg" in
    --local-jdk)
      # Next argument is the path — read it with shift in a separate loop below
      NEED_JDK_PATH=true
      ;;
    mac-arm64|mac-x64|win-x64|linux-x64|linux-arm64)
      PLATFORM="$arg"
      ;;
    *)
      if [ "$NEED_JDK_PATH" = true ]; then
        LOCAL_JDK_PATH="$arg"
        NEED_JDK_PATH=false
      else
        echo "Unknown argument: $arg"; exit 1
      fi
      ;;
  esac
done
unset NEED_JDK_PATH

# Auto-detect current platform if not specified
if [ -z "$PLATFORM" ]; then
  ARCH=$(uname -m)
  OS=$(uname -s)
  if [ "$OS" = "Darwin" ]; then
    if [ "$ARCH" = "arm64" ]; then PLATFORM="mac-arm64"; else PLATFORM="mac-x64"; fi
  elif [ "$OS" = "Linux" ]; then
    if [ "$ARCH" = "aarch64" ]; then PLATFORM="linux-arm64"; else PLATFORM="linux-x64"; fi
  elif [ "$OS" = "MINGW"* ] || [ "$OS" = "CYGWIN"* ]; then
    PLATFORM="win-x64"
  else
    echo "Unsupported OS: $OS"; exit 1
  fi
fi

echo "Bundling JRE for platform: $PLATFORM"

SCRIPT_DIR="$(cd "$(dirname "$0")" && pwd)"
DESKTOP_DIR="$(dirname "$SCRIPT_DIR")"
RESOURCES_DIR="$DESKTOP_DIR/resources/backend"
JRE_DIR="$RESOURCES_DIR/jre"

# Adoptium (Eclipse Temurin) JRE 17 — the same major version agt2java uses
JRE_VERSION="17.0.13+11"
JRE_MAJOR="17"

# Map platform to Adoptium download info
case "$PLATFORM" in
  mac-arm64)  ADOPT_OS="mac";     ADOPT_ARCH="aarch64"; EXT=".tar.gz"; JAVA_BIN="bin/java";   ;;
  mac-x64)    ADOPT_OS="mac";     ADOPT_ARCH="x64";     EXT=".tar.gz"; JAVA_BIN="bin/java";   ;;
  win-x64)    ADOPT_OS="windows"; ADOPT_ARCH="x64";     EXT=".zip";    JAVA_BIN="bin/java.exe"; ;;
  linux-x64)  ADOPT_OS="linux";   ADOPT_ARCH="x64";     EXT=".tar.gz"; JAVA_BIN="bin/java";   ;;
  linux-arm64) ADOPT_OS="linux";  ADOPT_ARCH="aarch64";  EXT=".tar.gz"; JAVA_BIN="bin/java";   ;;
  *) echo "Unknown platform: $PLATFORM"; exit 1 ;;
esac

# Construct download URL
# Adoptium API: https://api.adoptium.net/v3/binary/latest/${JRE_MAJOR}/${ADOPT_OS}/${ADOPT_ARCH}/jre/hotspot/normal/eclipse
URL="https://api.adoptium.net/v3/binary/latest/${JRE_MAJOR}/${ADOPT_OS}/${ADOPT_ARCH}/jre/hotspot/normal/eclipse?project=jdk"

# ── Local JDK mode ──────────────────────────────────────────────────────

if [ -n "$LOCAL_JDK_PATH" ]; then
  echo "Using local JDK/JRE from: $LOCAL_JDK_PATH"

  # Validate: must contain a java binary
  LOCAL_JAVA=""
  if [ -f "$LOCAL_JDK_PATH/bin/java" ]; then
    LOCAL_JAVA="$LOCAL_JDK_PATH/bin/java"
  elif [ -f "$LOCAL_JDK_PATH/bin/java.exe" ]; then
    LOCAL_JAVA="$LOCAL_JDK_PATH/bin/java.exe"
  else
    echo "❌ No java binary found in $LOCAL_JDK_PATH/bin/"
    exit 1
  fi

  # Verify it works and is Java 17+
  JAVA_VER=$("$LOCAL_JAVA" -version 2>&1 | head -1)
  echo "   Version: $JAVA_VER"
  JAVA_MAJOR=$("$LOCAL_JAVA" -version 2>&1 | grep -oE '[0-9]+' | head -1)
  # Java 8 reports "1.8.x" — extract the real major version
  if [ "$JAVA_MAJOR" = "1" ]; then
    JAVA_MAJOR=$("$LOCAL_JAVA" -version 2>&1 | grep -oE '1\.([0-9]+)' | grep -oE '[0-9]+' | tail -1)
  fi
  if [ "$JAVA_MAJOR" -lt 17 ] 2>/dev/null; then
    echo "⚠️  Warning: Java version is $JAVA_MAJOR, agt2java requires 17+"
    echo "   Packaging will continue, but local mode may not work correctly"
  fi

  # Clean up existing JRE
  rm -rf "$JRE_DIR"
  mkdir -p "$JRE_DIR"

  # Copy JDK — use rsync to skip huge JDK-only dirs (jmods, man, demo) that a JRE doesn't need
  echo "Copying JDK (stripping JDK-only artifacts)..."
  rsync -a --exclude='jmods' --exclude='man' --exclude='demo' --exclude='sample' \
        "$LOCAL_JDK_PATH/" "$JRE_DIR/"

  # Fix permissions — JDK files may be read-only, which blocks macOS xattr clearing later
  chmod -R u+w "$JRE_DIR/"

  # Verify
  JAVA_PATH="$JRE_DIR/$JAVA_BIN"
  if [ -f "$JAVA_PATH" ]; then
    chmod +x "$JAVA_PATH"
    echo "✅ Local JDK bundled successfully!"
    echo "   Java binary: $JAVA_PATH"
    "$JAVA_PATH" -version
  else
    echo "❌ Bundling failed — java binary not found at $JAVA_PATH"
    exit 1
  fi

  echo ""
  echo "JRE size:"
  du -sh "$JRE_DIR"
  echo ""
  echo "Now run: npm run package (or npm run make:mac / make:win / make:linux)"
  exit 0
fi

# ── Download mode ──────────────────────────────────────────────────────

echo "Downloading JRE from: $URL"
echo "Target directory: $JRE_DIR"

# Clean up existing JRE
rm -rf "$JRE_DIR"
mkdir -p "$JRE_DIR"

# Download
TMP_FILE="/tmp/agentrt-jre-download${EXT}"
echo "Downloading to: $TMP_FILE"
curl -L -o "$TMP_FILE" "$URL"

# Extract
echo "Extracting..."
cd "$JRE_DIR"
if [ "$EXT" = ".tar.gz" ]; then
  tar -xzf "$TMP_FILE" --strip-components=1
elif [ "$EXT" = ".zip" ]; then
  unzip -q "$TMP_FILE"
  # Adoptium zip has a subdirectory like jdk-17.0.13+11-jre
  SUBDIR=$(ls -d jdk-*jre 2>/dev/null || ls -d jdk-* 2>/dev/null || echo "")
  if [ -n "$SUBDIR" ]; then
    mv "$SUBDIR"/{bin,lib,conf,legal,include,release,NOTICE} . 2>/dev/null || true
    rm -rf "$SUBDIR"
  fi
fi
rm -f "$TMP_FILE"

# Verify
JAVA_PATH="$JRE_DIR/$JAVA_BIN"
if [ -f "$JAVA_PATH" ]; then
  chmod +x "$JAVA_PATH"
  echo "✅ JRE bundled successfully!"
  echo "   Java binary: $JAVA_PATH"
  "$JAVA_PATH" -version
else
  echo "❌ JRE bundling failed — java binary not found at $JAVA_PATH"
  exit 1
fi

echo ""
echo "JRE size:"
du -sh "$JRE_DIR"
echo ""
echo "Now run: npm run package (or npm run make:mac / make:win / make:linux)"
