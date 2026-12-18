#!/usr/bin/env bash
# jmcp-forge 安装脚本：从 GitHub Release 下载 shade jar 并生成 jmcpforge 命令。
# 用法见 README「快速开始」。
set -euo pipefail

REPO="AlanKSorata/jmcp-forge"
VERSION="${1:-latest}"
PREFIX="${JMCPFORGE_PREFIX:-$HOME/.local}"
SHARE_DIR="$PREFIX/share/jmcpforge"
BIN_DIR="$PREFIX/bin"

command -v java >/dev/null 2>/dev/null || {
  echo "[错误] 未找到 java（需要 JDK 17+）。SDKMAN 用户：sdk install java 17.0.18-tem" >&2
  exit 1
}

if [ "$VERSION" = "latest" ]; then
  # 免认证解析 latest 标签（GitHub API 未认证限流会导致 TAG 为空 → 下载 404）
  FINAL_URL=$(curl -fsSL -o /dev/null -w '%{url_effective}' "https://github.com/$REPO/releases/latest")
  TAG=$(echo "$FINAL_URL" | grep -oP 'tag/\K[^/]+$')
  URL="https://github.com/$REPO/releases/download/$TAG/jmcp-forge-cli-${TAG#v}.jar"
else
  TAG="${VERSION#v}"
  TAG="v$TAG"
  URL="https://github.com/$REPO/releases/download/$TAG/jmcp-forge-cli-${TAG#v}.jar"
fi

echo "[安装] jmcp-forge $TAG → $SHARE_DIR"
mkdir -p "$SHARE_DIR" "$BIN_DIR"
curl -fSL --progress-bar "$URL" -o "$SHARE_DIR/jmcp-forge-cli.jar"

cat > "$BIN_DIR/jmcpforge" <<EOF
#!/usr/bin/env bash
exec java -jar "$SHARE_DIR/jmcp-forge-cli.jar" "\$@"
EOF
chmod +x "$BIN_DIR/jmcpforge"

case ":$PATH:" in
  *":$BIN_DIR:"*) ;;
  *) echo "[提示] $BIN_DIR 不在 PATH 中，请执行：export PATH=\"$BIN_DIR:\$PATH\"" ;;
esac

echo "[完成] 运行试试：jmcpforge --help"
