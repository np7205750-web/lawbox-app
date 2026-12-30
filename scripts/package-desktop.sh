#!/usr/bin/env bash
# 打三平台桌面包：Windows zip / macOS zip（.app 包）/ Linux tar.gz
# 用法：scripts/package-desktop.sh <version>
# 产物在仓库根目录：lawbox-desktop-<version>-windows.zip
#                   lawbox-desktop-<version>-macos.zip
#                   lawbox-desktop-<version>-linux.tar.gz
set -euo pipefail

V="${1:?用法: scripts/package-desktop.sh <version>}"
ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
cd "$ROOT"

echo "== 编译桌面版 $V"
rm -rf desktop/build desktop/lawbox-desktop.jar "$ROOT/distpkg"
mkdir -p desktop/build
javac -encoding UTF-8 --release 8 -d desktop/build desktop/src/LawBoxDesktop.java
jar cfe desktop/lawbox-desktop.jar LawBoxDesktop -C desktop/build .
ls -l desktop/lawbox-desktop.jar

PKG="$ROOT/distpkg"
JAR="desktop/lawbox-desktop.jar"
DATA1="assets/clauses.tsv.gz"
DATA2="assets/laws.tsv"

# ---------------------------------------------------------------- Windows
echo "== Windows 包"
WIN="$PKG/win/lawbox-desktop"
mkdir -p "$WIN/data"
cp "$JAR" "$WIN/"
cp "desktop/dist/启动.bat" "desktop/dist/使用说明.txt" "$WIN/"
cp "$DATA1" "$DATA2" "$WIN/data/"
( cd "$PKG/win" && zip -q -9 -r "$ROOT/lawbox-desktop-$V-windows.zip" lawbox-desktop )

# ---------------------------------------------------------------- Linux
echo "== Linux 包"
LIN="$PKG/linux/lawbox-desktop"
mkdir -p "$LIN/data"
cp "$JAR" "$LIN/"
cp "desktop/run.sh" "$LIN/"
chmod 755 "$LIN/run.sh"
cp "desktop/dist/使用说明.txt" "$LIN/"
cp "$DATA1" "$DATA2" "$LIN/data/"
( cd "$PKG/linux" && tar czf "$ROOT/lawbox-desktop-$V-linux.tar.gz" lawbox-desktop )

# ---------------------------------------------------------------- macOS
echo "== macOS 包"
MAC="$PKG/macos/LawBox.app"
mkdir -p "$MAC/Contents/MacOS" "$MAC/Contents/Resources/data"
cp "$JAR" "$MAC/Contents/Resources/"
cp "$DATA1" "$DATA2" "$MAC/Contents/Resources/data/"

cat > "$MAC/Contents/MacOS/LawBox" <<'LAUNCHER'
#!/bin/sh
HERE="$(cd "$(dirname "$0")/../Resources" && pwd)"
cd "$HERE" || exit 1
if ! command -v java >/dev/null 2>&1; then
  osascript -e 'display dialog "没找到 Java。请先安装 Java 8 或更新版本（adoptium.net），再回到这里打开。" buttons {"好"} default button 1'
  exit 1
fi
exec java -Xms64m -Xmx256m -jar "$HERE/lawbox-desktop.jar" "$@"
LAUNCHER
chmod 755 "$MAC/Contents/MacOS/LawBox"

cat > "$MAC/Contents/Info.plist" <<PLIST
<?xml version="1.0" encoding="UTF-8"?>
<!DOCTYPE plist PUBLIC "-//Apple//DTD PLIST 1.0//EN" "http://www.apple.com/DTDs/PropertyList-1.0.dtd">
<plist version="1.0">
<dict>
  <key>CFBundleName</key><string>LawBox</string>
  <key>CFBundleDisplayName</key><string>法典检索</string>
  <key>CFBundleIdentifier</key><string>com.lawbox.desktop</string>
  <key>CFBundleVersion</key><string>$V</string>
  <key>CFBundleShortVersionString</key><string>$V</string>
  <key>CFBundlePackageType</key><string>APPL</string>
  <key>CFBundleExecutable</key><string>LawBox</string>
  <key>CFBundleInfoDictionaryVersion</key><string>6.0</string>
  <key>LSMinimumSystemVersion</key><string>10.13</string>
  <key>NSHighResolutionCapable</key><true/>
  <key>LSApplicationCategoryType</key><string>public.app-category.reference</string>
</dict>
</plist>
PLIST

cp "desktop/Start-LawBox.command" "$PKG/macos/"
chmod 755 "$PKG/macos/Start-LawBox.command"
cp "desktop/dist/使用说明.txt" "$PKG/macos/使用说明.txt"
( cd "$PKG/macos" && zip -q -9 -ry "$ROOT/lawbox-desktop-$V-macos.zip" "LawBox.app" "Start-LawBox.command" "使用说明.txt" )

# ---------------------------------------------------------------- 自检
echo "== 自检（Linux 包内直接跑 --selftest）"
( cd "$PKG/linux/lawbox-desktop" && java -jar lawbox-desktop.jar --selftest 善意取得 )

echo
ls -lh "$ROOT/lawbox-desktop-$V-windows.zip" "$ROOT/lawbox-desktop-$V-macos.zip" "$ROOT/lawbox-desktop-$V-linux.tar.gz"
echo "== 内容抽查"
unzip -l "$ROOT/lawbox-desktop-$V-macos.zip" | head -12
tar tzf "$ROOT/lawbox-desktop-$V-linux.tar.gz" | head -8
