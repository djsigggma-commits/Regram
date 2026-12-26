#!/usr/bin/env bash
# Build the embedded TgWsProxy runtime with the same NDK as the main module.
set -euo pipefail
abi=$1
out=$2
ndk=$3
case "$abi" in
    arm64-v8a) export GOARCH=arm64; triple=aarch64-linux-android ;;
    armeabi-v7a) export GOARCH=arm GOARM=7; triple=armv7a-linux-androideabi ;;
    x86_64) export GOARCH=amd64; triple=x86_64-linux-android ;;
    x86) export GOARCH=386; triple=i686-linux-android ;;
    *) echo "Unsupported TgWsProxy ABI: $abi" >&2; exit 1 ;;
esac
case "$(uname -s)" in
    Linux) host=linux-x86_64 ;;
    Darwin) host=darwin-x86_64 ;;
    *) echo 'TgWsProxy needs a Linux or macOS NDK host' >&2; exit 1 ;;
esac
export GOOS=android CGO_ENABLED=1 GOWORK=off
export CC="$ndk/toolchains/llvm/prebuilt/$host/bin/${triple}24-clang"
export CGO_LDFLAGS='-Wl,-z,max-page-size=16384 -Wl,-soname,libtgwsproxy.so'
mkdir -p "$out/$abi"
cd "$(dirname "$0")"
go build -mod=readonly -buildvcs=false -trimpath -buildmode=c-shared -ldflags='-s -w' -o "$out/$abi/libtgwsproxy.so" .
rm -f "$out/$abi/libtgwsproxy.h"
