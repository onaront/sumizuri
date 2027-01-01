#!/usr/bin/env bash
# Run after XcodeGen for device builds only. The ML Kit binaries exclude arm64 simulators.
set -euo pipefail
cd "$(dirname "$0")"
if ! command -v pod >/dev/null; then
    brew install cocoapods
fi
# Deployment mode compares the generator version too. Keep all dependencies
# and checksums locked when the runner updates CocoaPods.
export COCOAPODS_DISABLE_STATS=true
version=$(pod --version)
[[ "$version" =~ ^[0-9]+\.[0-9]+\.[0-9]+$ ]]
original=$(mktemp)
cp Podfile.lock "$original"
trap 'cat "$original" > Podfile.lock; rm -f "$original"' EXIT
sed "s/^COCOAPODS: .*/COCOAPODS: $version/" "$original" > Podfile.lock
pod install --deployment
# Xcode compares the two files byte for byte. Only restore the generator
# metadata in the manifest after verifying the entire deployment lock.
cmp Podfile.lock Pods/Manifest.lock
cp "$original" Pods/Manifest.lock
