#!/usr/bin/env bash
# Rebuilds app/libs/libv2ray.aar (Xray-core for Android, by 2dust/AndroidLibXrayLite, LGPL-3.0).
# Needs: Go, Android SDK + NDK (ANDROID_HOME / ANDROID_NDK_HOME set), git.
set -euo pipefail
ROOT="$(cd "$(dirname "$0")/.." && pwd)"
WORK="$(mktemp -d)"
trap 'rm -rf "$WORK"' EXIT

git clone --depth 1 https://github.com/2dust/AndroidLibXrayLite "$WORK/lib"
cd "$WORK/lib"
go install golang.org/x/mobile/cmd/gomobile@latest
go install golang.org/x/mobile/cmd/gobind@latest
export PATH="$PATH:$(go env GOPATH)/bin"
gomobile init
go mod download
gomobile bind -androidapi 24 -target android/arm64,android/arm,android/amd64 -trimpath \
  -ldflags='-s -w -buildid= -checklinkname=0' -o "$ROOT/app/libs/libv2ray.aar" ./
echo "Done: $ROOT/app/libs/libv2ray.aar"
