#!/usr/bin/env bash
# Восстанавливает отсутствующие подмодули re:gram по ревизиям, закреплённым в
# upstream-коммите exteraless 13ffa838d (ci-13ffa83, 13.4.6).
# Работает также с архивом исходников без .git: git init + fetch по SHA.
set -uo pipefail

ROOT="${1:-.}"
cd "$ROOT" || exit 1

fetch_one() {
  local path="$1" url="$2" sha="$3"
  if [ -e "$path/.git" ]; then
    local actual
    actual="$(git -C "$path" rev-parse HEAD 2>/dev/null)" || return 1
    if [ "$actual" != "$sha" ]; then
      echo "FAIL  $path: ревизия $actual, ожидалась $sha" >&2
      return 1
    fi
    echo "SKIP  $path (закреплённая ревизия $sha)"
    return 0
  fi
  if [ -d "$path" ] && [ -n "$(ls -A "$path" 2>/dev/null)" ]; then
    echo "FAIL  $path: непустой каталог без .git; закреплённая ревизия не проверена. Сохраните его отдельно и восстановите подмодуль в пустой каталог." >&2
    return 1
  fi
  echo "FETCH $path <- $url @ $sha"
  mkdir -p "$path" || return 1
  git -C "$path" init -q || return 1
  git -C "$path" remote add origin "$url" 2>/dev/null
  if git -C "$path" fetch -q --depth 1 origin "$sha"; then
    git -C "$path" checkout -q FETCH_HEAD || return 1
  else
    echo "FAIL  $path: fetch by SHA не удался, пробую полную историю"
    git -C "$path" fetch -q origin || return 1
    git -C "$path" checkout -q "$sha" || return 1
  fi
  echo "OK    $path $(git -C "$path" rev-parse HEAD)"
}

failures=0
fetch_one TMessagesProj/jni/twidget/twidget https://github.com/TelegramMessenger/twidget.git 21f54c13d1764ffacfdb7c528603c73d16cf43af || failures=$((failures + 1))
fetch_one TMessagesProj/jni/twidget/widget-sandbox https://github.com/TelegramMessenger/widget-sandbox.git 8cc07581e844581059269dac79a04144f729117c || failures=$((failures + 1))
fetch_one TMessagesProj/jni/tinyasr https://github.com/dkaraush/tinyasr.git 5144cc9dc6251fc6f451d59f3431e1664ab07fc3 || failures=$((failures + 1))
fetch_one TMessagesProj/jni/tinylid https://github.com/dkaraush/tinylid.git 5fea3f090665ecec763589a5b1c5af43595e3e6d || failures=$((failures + 1))
fetch_one TMessagesProj/jni/tgcalls https://github.com/TelegramMessenger/tgcalls.git acbf59f0b6108af3afff0d64c7125ac25a27884a || failures=$((failures + 1))
fetch_one TMessagesProj/jni/wallet-engine https://github.com/dkaraush/wallet-engine.git 5c65e47cb8d68727c20d89382d0bc51292486b9a || failures=$((failures + 1))
fetch_one TMessagesProj/jni/third_party/boost-regex https://github.com/boostorg/regex.git 4cbcd3078e6ae10d05124379623a1bf03fcb9350 || failures=$((failures + 1))
fetch_one TMessagesProj/jni/third_party/libprisma https://github.com/TelegramMessenger/libprisma.git 94640c63c20eacdf70e37e23198d9ab53c802ebd || failures=$((failures + 1))
fetch_one TMessagesProj/chaquopy            https://github.com/exteraless/chaquopy.git         eab341a401913ac50254ff20e9efeebeaae872ef || failures=$((failures + 1))
fetch_one TMessagesProj_Modules/media        https://github.com/Arseny271/media.git            393837e1b6f2591d0fa943c176fefeb5952955ad || failures=$((failures + 1))
fetch_one TMessagesProj_Modules/jlatexmath   https://github.com/dkaraush/jlatexmath-android.git 7f5bf74af829081093b01155dbdd85acd2ee7c90 || failures=$((failures + 1))
fetch_one TMessagesProj/jni/tlottie          https://github.com/dkaraush/tlottie.git            31f1b542f88e7b4be9a01e749920d857535fc715 || failures=$((failures + 1))
fetch_one TMessagesProj/jni/third_party/absl https://github.com/abseil/abseil-cpp.git           d9b93ccc244c39cb02fc9a3413dbeeed0ac95e70 || failures=$((failures + 1))
fetch_one TMessagesProj/jni/third_party/openh264 https://github.com/cisco/openh264.git 1bca62311e447fd9c39fc93de2c4b96cd5ce971c || failures=$((failures + 1))
fetch_one TMessagesProj/jni/third_party/libsrtp https://chromium.googlesource.com/chromium/deps/libsrtp cd5d177bf1fde755ddb4c7f0d9ff7693f8b49e5e || failures=$((failures + 1))
fetch_one TMessagesProj/jni/third_party/sframe https://github.com/cisco/sframe 6a37f061f4eda0c6594c91ecf99b5ff498c8c124 || failures=$((failures + 1))
fetch_one TMessagesProj/jni/voip/webrtc https://github.com/ali-fareed/webrtc.git f52456fd658c01de0551d23a44ebfffe0f35c128 || failures=$((failures + 1))
fetch_one TMessagesProj/jni/third_party/dav1d https://github.com/videolan/dav1d.git             54706fc6bc0cdecab7e9593974a4039cc038fca7 || failures=$((failures + 1))
fetch_one TMessagesProj/jni/third_party/xiph/ogg https://github.com/xiph/ogg.git                be05b13e98b048f0b5a0f5fa8ce514d56db5f822 || failures=$((failures + 1))
fetch_one TMessagesProj/jni/third_party/xiph/opus https://github.com/xiph/opus.git              22244de5a79bd1d6d623c32e72bf1954b56235be || failures=$((failures + 1))
fetch_one TMessagesProj/jni/third_party/xiph/opusfile https://github.com/xiph/opusfile.git      a55c164e9891a9326188b7d4d216ec9a88373739 || failures=$((failures + 1))
fetch_one TMessagesProj/jni/third_party/libvpx https://github.com/webmproject/libvpx.git        1024874c5919305883187e2953de8fcb4c3d7fa6 || failures=$((failures + 1))
fetch_one TMessagesProj/jni/third_party/ffmpeg https://github.com/FFmpeg/FFmpeg.git             45f1910444f34b02621f9f0426ea1a538a613c41 || failures=$((failures + 1))
# widget-sandbox retains its nested QuickJS sources for tooling/conformance.
# Android's engine is now the prebuilt Nova archive, not this QuickJS checkout.
if [ -e TMessagesProj/jni/twidget/widget-sandbox/.git ]; then
  git -C TMessagesProj/jni/twidget/widget-sandbox submodule update --init --depth 1 -- \
    packages/ios/Sources/CQuickJS/quickjs || failures=$((failures + 1))
fi
if (( failures )); then
  echo "Не удалось восстановить подмодули: $failures" >&2
  exit 1
fi
