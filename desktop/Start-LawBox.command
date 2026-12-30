#!/bin/bash
# macOS 启动器：双击即可。找不到 Java 会提示去装。
cd "$(dirname "$0")" || exit 1
if [ -d "LawBox.app" ]; then
  open "LawBox.app"
  exit 0
fi
echo "[LawBox] 找不到 LawBox.app，请把本文件与 LawBox.app 放在同一目录。"
read -r -p "按回车关闭…" _
