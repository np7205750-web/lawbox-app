#!/bin/sh
# Linux 启动器：sh run.sh 或双击（视文件管理器而定）
DIR="$(cd "$(dirname "$0")" && pwd)"
cd "$DIR" || exit 1
if ! command -v java >/dev/null 2>&1; then
  echo "[LawBox] 没找到 java，请先安装 Java 8+（例如 sudo apt install openjdk-17-jre）"
  exit 1
fi
exec java -Xms64m -Xmx256m -jar "$DIR/lawbox-desktop.jar" "$@"
