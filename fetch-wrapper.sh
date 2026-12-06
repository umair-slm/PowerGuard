#!/usr/bin/env bash
# Downloads the official Gradle wrapper jar so the project can bootstrap
# without a pre-bundled binary. Run once from the repo root:
#   ./fetch-wrapper.sh && ./gradlew assembleDebug
set -euo pipefail

JAR_URL="https://repo.maven.apache.org/maven2/org/gradle/gradle-wrapper/8.9/gradle-wrapper-8.9.jar"
TARGET="gradle/wrapper/gradle-wrapper.jar"

if [ -f "$TARGET" ]; then
  echo "gradle-wrapper.jar already present"
  exit 0
fi

mkdir -p "$(dirname "$TARGET")"
curl -fsSL "$JAR_URL" -o "$TARGET"
echo "Downloaded $TARGET"
