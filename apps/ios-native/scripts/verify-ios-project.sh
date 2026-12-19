#!/usr/bin/env bash
set -euo pipefail

ROOT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
APPLE_CORE_DIR="$(cd "$ROOT_DIR/../apple-core" && pwd)"
echo "==> Verifying apps/ios-native project contract in $ROOT_DIR"

# 1. Verify XcodeGen project.yml and version/bundle contracts
grep -q 'PRODUCT_BUNDLE_IDENTIFIER: app.ottline' "$ROOT_DIR/project.yml"
grep -q 'PRODUCT_BUNDLE_IDENTIFIER: app.ottline.QuickLogWidget' "$ROOT_DIR/project.yml"
grep -q 'PRODUCT_BUNDLE_IDENTIFIER: app.ottline.ShareExtension' "$ROOT_DIR/project.yml"
MARKETING_VER="$(awk -F'"' '/MARKETING_VERSION:/ {print $2; exit}' "$ROOT_DIR/project.yml")"
if [[ ! "$MARKETING_VER" =~ ^2\.[0-9]+\.[0-9]+$ ]]; then
  echo "ERROR: MARKETING_VERSION must be 2.x.y (got: '${MARKETING_VER:-empty}')"
  exit 1
fi
BUILD_NUM="$(awk -F'"' '/CURRENT_PROJECT_VERSION:/ {print $2; exit}' "$ROOT_DIR/project.yml")"
if [[ ! "$BUILD_NUM" =~ ^[0-9]+$ ]] || (( BUILD_NUM < 28 )); then
  echo "ERROR: CURRENT_PROJECT_VERSION must be an integer >= 28 (got: '${BUILD_NUM:-empty}')"
  exit 1
fi

# 2. Verify Info.plist & Entitlements
grep -q '<key>ITSAppUsesNonExemptEncryption</key>' "$ROOT_DIR/Sources/OttlineApp/Info.plist"
grep -q '<string>group.app.ottline</string>' "$ROOT_DIR/Sources/OttlineApp/OttlineApp.entitlements"
# Data Protection Keychain access group shared by iPhone, iPad, and Mac for reinstall/device recovery (#237)
grep -q '<key>keychain-access-groups</key>' "$ROOT_DIR/Sources/OttlineApp/OttlineApp.entitlements"
grep -q '<string>$(AppIdentifierPrefix)app.ottline</string>' "$ROOT_DIR/Sources/OttlineApp/OttlineApp.entitlements"
test -s "$APPLE_CORE_DIR/Sources/OttlineCore/Data/Local/AppleKeychainVault.swift"
grep -q 'kSecUseDataProtectionKeychain' "$APPLE_CORE_DIR/Sources/OttlineCore/Data/Local/AppleKeychainVault.swift"
grep -q '<string>group.app.ottline</string>' "$ROOT_DIR/Sources/OttlineWidget/OttlineWidget.entitlements"
grep -q '<string>group.app.ottline</string>' "$ROOT_DIR/Sources/OttlineShare/OttlineShare.entitlements"

# 3. Verify Pretendard OTF fonts exist
for font in Pretendard-Regular.otf Pretendard-Medium.otf Pretendard-SemiBold.otf Pretendard-Bold.otf Pretendard-ExtraBold.otf; do
  if [[ ! -s "$ROOT_DIR/Sources/OttlineApp/Resources/Fonts/$font" ]]; then
    echo "ERROR: Missing font $font"
    exit 1
  fi
done

# 4. Verify AppIcon-1024.png exists and is 1024x1024 RGB (no alpha channel for App Store Connect)
ICON_FILE="$ROOT_DIR/Sources/OttlineApp/Resources/Assets.xcassets/AppIcon.appiconset/AppIcon-1024.png"
if [[ ! -s "$ICON_FILE" ]]; then
  echo "ERROR: Missing AppIcon-1024.png"
  exit 1
fi
if command -v file >/dev/null 2>&1; then
  FILE_INFO="$(file "$ICON_FILE")"
  echo "AppIcon info: $FILE_INFO"
  if [[ "$FILE_INFO" != *"1024 x 1024"* ]] || [[ "$FILE_INFO" == *"RGBA"* ]]; then
    echo "ERROR: AppIcon-1024.png must be 1024x1024 RGB without alpha channel"
    exit 1
  fi
fi

# 5. Verify 6 Storybook Persona Avatars exist
for persona in cinema_keeper book_drifter deep_watcher midnight_logger weekend_curator archive_collector; do
  AVATAR_PNG="$ROOT_DIR/Sources/OttlineApp/Resources/Assets.xcassets/avatar_${persona}.imageset/avatar_${persona}.png"
  if [[ ! -s "$AVATAR_PNG" ]]; then
    echo "ERROR: Missing persona avatar $AVATAR_PNG"
    exit 1
  fi
done

# 6. Verify Analytics platform constraint ("ios_native") in shared OttlineCore repository
grep -q 'platform: "ios_native"' "$APPLE_CORE_DIR/Sources/OttlineCore/Data/OttlineRepository.swift"

# 7. Verify retired AI Curator endpoint/UI references are removed
if grep -rnE 'curated-contents|getCuratedContents|CuratedContentItem' "$APPLE_CORE_DIR/Sources" "$ROOT_DIR/Sources"; then
  echo "ERROR: Retired curator references must be removed from Apple sources"
  exit 1
fi

# 8. Verify Korean brand Spotlight aliases (`오티티라인`, `오티티 라인`), localized InfoPlist.strings, and unlaunched ChatGPT exclusion (#187, #32)
grep -q '"오티티라인"' "$APPLE_CORE_DIR/Sources/OttlineCore/Notifications/SpotlightIndexManager.swift"
grep -q '"오티티 라인"' "$APPLE_CORE_DIR/Sources/OttlineCore/Notifications/SpotlightIndexManager.swift"
grep -q 'CoreSpotlightContinuation' "$ROOT_DIR/Sources/OttlineApp/Info.plist"
for lang in ko en; do
  STR="$ROOT_DIR/Sources/OttlineApp/Resources/${lang}.lproj/InfoPlist.strings"
  test -s "$STR"
  grep -q '오티티라인' "$STR"
  grep -q '"CFBundleDisplayName" = "ottline";' "$STR"
done
if grep -rn 'ChatGPT' "$ROOT_DIR/Sources"; then
  echo "ERROR: Unlaunched ChatGPT channel must not appear in iOS/iPadOS UI"
  exit 1
fi

echo "==> All static iOS Native v2 checks passed!"
