#!/usr/bin/env bash
# 定位 JDK 与 Android SDK。被 build.sh 通过 source 引用。
# 支持环境变量：JAVA_HOME、ANDROID_HOME、ANDROID_SDK_ROOT

set -euo pipefail

PROJECT_ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"

_find_jdk() {
  local cands=()
  [ -n "${JAVA_HOME:-}" ] && cands+=("$JAVA_HOME")
  local jc
  jc="$(command -v javac || true)"
  [ -n "$jc" ] && cands+=("$(cd "$(dirname "$jc")/.." && pwd)")
  local d
  for d in "$HOME"/jdk* /usr/lib/jvm/* "$PROJECT_ROOT"/.jdk*; do
    cands+=("$d")
  done
  for d in "${cands[@]}"; do
    if [ -x "$d/bin/javac" ]; then
      echo "$d"
      return 0
    fi
  done
  return 1
}

JDK_HOME="$(_find_jdk || true)"
if [ -z "${JDK_HOME:-}" ]; then
  echo "找不到 JDK（需要 javac）。请安装 JDK 17，或设置 JAVA_HOME。" >&2
  exit 1
fi
JAVAC="$JDK_HOME/bin/javac"
JAVA="$JDK_HOME/bin/java"
KEYTOOL="$JDK_HOME/bin/keytool"
export PATH="$JDK_HOME/bin:$PATH"

if [ "${LAWBOX_NO_SDK:-0}" = "1" ]; then
  return 0 2>/dev/null || exit 0
fi

_find_sdk() {
  local cands=("${ANDROID_HOME:-}" "${ANDROID_SDK_ROOT:-}" "$HOME/android-sdk" \
               "$HOME/Android/Sdk" "$PROJECT_ROOT/.android-sdk")
  local d
  for d in "${cands[@]}"; do
    [ -z "$d" ] && continue
    if [ -d "$d/platforms" ] && [ -d "$d/build-tools" ]; then
      echo "$d"
      return 0
    fi
  done
  return 1
}

SDK_HOME="$(_find_sdk || true)"
if [ -z "${SDK_HOME:-}" ]; then
  echo "找不到 Android SDK，请设置 ANDROID_HOME 或装到 ~/android-sdk" >&2
  exit 1
fi
export ANDROID_HOME="$SDK_HOME"

ANDROID_JAR=""
for p in $(ls -1 "$SDK_HOME/platforms" 2>/dev/null | sort -V -r); do
  if [ -f "$SDK_HOME/platforms/$p/android.jar" ]; then
    ANDROID_JAR="$SDK_HOME/platforms/$p/android.jar"
    ANDROID_PLATFORM="$p"
    break
  fi
done
if [ -z "$ANDROID_JAR" ]; then
  echo "SDK 里没有 platforms/android-*/android.jar" >&2
  exit 1
fi

BT_HOME=""
for b in $(ls -1 "$SDK_HOME/build-tools" 2>/dev/null | sort -V -r); do
  if [ -x "$SDK_HOME/build-tools/$b/aapt2" ] && [ -x "$SDK_HOME/build-tools/$b/d8" ]; then
    BT_HOME="$SDK_HOME/build-tools/$b"
    BUILDTOOLS_VERSION="$b"
    break
  fi
done
if [ -z "$BT_HOME" ]; then
  echo "SDK 里没有可用的 build-tools（需要 aapt2、d8）" >&2
  exit 1
fi

AAPT2="$BT_HOME/aapt2"
D8="$BT_HOME/d8"
ZIPALIGN="$BT_HOME/zipalign"
APKSIGNER="$BT_HOME/apksigner"
