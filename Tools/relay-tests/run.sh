#!/bin/sh
set -eu
cd "$(dirname "$0")/../.."
export PYTHONDONTWRITEBYTECODE=1
export PYTHONPATH="$PWD/TMessagesProj/src/main/python"
exec "${PYTHON:-python3.10}" Tools/relay-tests/test_local_proxy.py
