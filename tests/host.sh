#!/bin/bash
set -eu
cd "$(dirname "$0")/.."
mkdir -p out/host
java -m jdk.compiler/com.sun.tools.javac.Main -d out/host tests/Guard.java tests/ReportTest.java src/TrafficReport.java
java -cp out/host studio.wolf.sentinel.ReportTest
cp engine/{go.mod,go.sum,health.go,main.go,monitor.go,check.go,bridge_android.c} out/host/
cp "$NDK/sysroot/usr/include/jni.h" out/host/
cd out/host
sed '1,2d' ../../engine/android.go > exports.go
mv bridge_android.c bridge.c
go build -buildvcs=false -buildmode=c-shared -o libhost.so .
python3 - <<'PY'
import socket,subprocess,os
a,b=socket.socketpair(type=socket.SOCK_DGRAM)
subprocess.run(['java','-cp','.','studio.wolf.sentinel.Guard',os.path.abspath('libhost.so'),str(a.fileno())],pass_fds=[a.fileno()],check=True,timeout=30)
PY
