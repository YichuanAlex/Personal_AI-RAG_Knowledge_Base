#!/bin/bash
# build-chatmsg.sh — Build chatmsg SPA and copy to desktop/resources/chatmsg/
# This produces a standalone SPA (index.html + JS + CSS) that the desktop client
# serves via StaticServer, proxying /agentrt/ requests to the backend.

set -e

SCRIPT_DIR="$(cd "$(dirname "$0")" && pwd)"
DESKTOP_DIR="$(dirname "$SCRIPT_DIR")"
CHATMSG_DIR="$(dirname "$DESKTOP_DIR")/chatmsg"
OUTPUT_DIR="$DESKTOP_DIR/resources/chatmsg"

echo "Building chatmsg SPA..."
echo "  Source: $CHATMSG_DIR"
echo "  Output: $OUTPUT_DIR"

# 1. Build chatmsg SPA (not library mode — we need index.html)
cd "$CHATMSG_DIR"
npm run build

# 2. Copy dist to desktop resources/chatmsg/
rm -rf "$OUTPUT_DIR"
mkdir -p "$OUTPUT_DIR"

# The SPA build outputs to chatmsg/dist/ with index.html, JS chunks, CSS, etc.
# Copy everything
cp -r "$CHATMSG_DIR/dist/"* "$OUTPUT_DIR/"

# Verify
if [ -f "$OUTPUT_DIR/index.html" ]; then
  echo "✅ chatmsg SPA built and copied!"
  echo "   Files:"
  ls -lh "$OUTPUT_DIR/"
  echo ""
  echo "   Total size:"
  du -sh "$OUTPUT_DIR"
else
  echo "❌ chatmsg SPA build failed — no index.html found"
  exit 1
fi

echo ""
echo "Now run: npm run package (or npm run make:mac)"
