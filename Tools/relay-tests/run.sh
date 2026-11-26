#!/bin/sh
set -eu
cd "$(dirname "$0")/../.."
classes=$(mktemp -d)
trap 'rm -rf "$classes"' EXIT
java_bin=${JAVA_HOME:+$JAVA_HOME/bin/}
"${java_bin}javac" -d "$classes" \
    TMessagesProj/src/main/java/org/telegram/utils/proxy/RelayProxyCatalog.java \
    Tools/relay-tests/RelayProxyCatalogTest.java
"${java_bin}java" -cp "$classes" org.telegram.utils.proxy.RelayProxyCatalogTest
