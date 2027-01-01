#!/usr/bin/env bash
# Run after XcodeGen for device builds only. The ML Kit binaries exclude arm64 simulators.
set -euo pipefail
cd "$(dirname "$0")"
if ! command -v pod >/dev/null; then
    brew install cocoapods
fi
COCOAPODS_DISABLE_STATS=true pod install --deployment
