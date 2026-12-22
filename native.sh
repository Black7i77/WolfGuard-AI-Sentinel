#!/bin/bash
set -eu
cd "$(dirname "$0")/engine"
build() {
 mkdir -p "../out/lib/$1"
 GOOS=android GOARCH=$2 CGO_ENABLED=1 CC="$NDK/bin/$3-linux-android29-clang" go build -buildvcs=false -trimpath -buildmode=c-shared -ldflags '-s -w -extldflags=-Wl,-z,max-page-size=16384' -o "../out/lib/$1/libsentinel.so" .
}
build x86_64 amd64 x86_64
build arm64-v8a arm64 aarch64
