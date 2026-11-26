#!/bin/sh
set -eu
cd "$(dirname "$0")/.."
java_bin=${JAVA_HOME:+$JAVA_HOME/bin/}

if [ ! -d .relay-signing ]; then
    umask 077
    signing=$(mktemp -d .relay-signing.XXXXXXXX)
    trap 'rm -rf "$signing"' EXIT
    openssl rand -hex 24 > "$signing/password"
    "${java_bin}keytool" -genkeypair -alias relay -keyalg RSA -keysize 3072 -validity 10000 \
        -dname "CN=Relay" -storetype PKCS12 -keystore "$signing/relay.p12" \
        -storepass:file "$signing/password"
    mv "$signing" .relay-signing
    trap - EXIT
fi

exec ./gradlew :TMessagesProj_AppStandalone:assembleAfatStandalone "$@"
