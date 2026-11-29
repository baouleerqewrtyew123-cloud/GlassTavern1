#!/bin/sh
# Загрузчик Gradle 8.9 без gradle-wrapper.jar: скачивает дистрибутив в ~/.gradle/gt-dist и запускает его.
set -e
DIR="$(cd "$(dirname "$0")" && pwd)"
URL=$(sed -n 's/^distributionUrl=//p' "$DIR/gradle/wrapper/gradle-wrapper.properties" | sed 's/\\//g')
NAME=$(basename "$URL" .zip)
BASE="${GRADLE_USER_HOME:-$HOME/.gradle}/gt-dist"
if [ ! -x "$BASE/${NAME%-bin}/bin/gradle" ]; then
  mkdir -p "$BASE"
  echo "Скачиваю $URL"
  if command -v curl >/dev/null 2>&1; then curl -fL "$URL" -o "$BASE/$NAME.zip"; else wget -O "$BASE/$NAME.zip" "$URL"; fi
  unzip -q -o "$BASE/$NAME.zip" -d "$BASE"
fi
exec "$BASE/${NAME%-bin}/bin/gradle" -p "$DIR" "$@"
