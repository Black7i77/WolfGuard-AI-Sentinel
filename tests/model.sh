#!/bin/bash
set -eu
cd "$(dirname "$0")/.."
mkdir -p out/test
java -m jdk.compiler/com.sun.tools.javac.Main -d out/test src/Pulse.java tests/PulseTest.java tests/Guard.java src/TrafficReport.java tests/ReportTest.java
java -cp out/test studio.wolf.sentinel.PulseTest
java -cp out/test studio.wolf.sentinel.ReportTest
