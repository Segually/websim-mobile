#!/usr/bin/env bash
# Builds an UNSIGNED iOS app (device, Release) and packs it as iosApp/build/websim.ipa for sideloading: a tool such as Sideloadly or
# Impactor signs it with your Apple ID when it installs it. Needs macOS with Xcode and a JDK 21 (the Kotlin framework is built by Gradle
# from an Xcode build phase, see project.yml). Run from anywhere: ./iosApp/build-ipa.sh
set -euo pipefail
cd "$(dirname "$0")"

command -v xcodegen >/dev/null || brew install xcodegen
xcodegen generate

rm -rf build
xcodebuild \
  -project websim.xcodeproj \
  -scheme websim \
  -configuration Release \
  -sdk iphoneos \
  -destination 'generic/platform=iOS' \
  -derivedDataPath build \
  CODE_SIGNING_ALLOWED=NO CODE_SIGNING_REQUIRED=NO CODE_SIGN_IDENTITY="" \
  build

APP=build/Build/Products/Release-iphoneos/websim.app
if [ ! -d "$APP" ]; then echo "::error::$APP was not produced" >&2; exit 1; fi

mkdir -p build/ipa/Payload
cp -R "$APP" build/ipa/Payload/
(cd build/ipa && zip -qry ../websim.ipa Payload)
echo "Built $(pwd)/build/websim.ipa"
