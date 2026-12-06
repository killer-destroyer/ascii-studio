#!/bin/bash
set -euo pipefail
cd "$(dirname "$0")"

APP_NAME="ASCII Studio"
BUILD="build"
VERSION="$(/usr/libexec/PlistBuddy -c "Print CFBundleShortVersionString" packaging/Info.plist 2>/dev/null || echo 1.0)"

MAKE_ZIP=0
MAKE_DMG=0
MAKE_INSTALL=0
for arg in "$@"; do
  case "$arg" in
    --zip) MAKE_ZIP=1 ;;
    --dmg) MAKE_DMG=1 ;;
    --install) MAKE_INSTALL=1 ;;
    -h|--help)
      echo "Использование: ./build.sh [--zip] [--dmg] [--install]"
      echo "  без флагов  build/ascii-studio.jar и build/$APP_NAME.app"
      echo "  --zip       ещё архив .app для GitHub Releases"
      echo "  --dmg       ещё .dmg со встроенной Java (нужен jpackage)"
      echo "  --install   поставить в /Applications вместо старой версии;"
      echo "              старая уходит в Корзину, других копий в системе не остаётся"
      exit 0 ;;
    *) echo "Неизвестный флаг: $arg" >&2; exit 1 ;;
  esac
done

for tool in javac jar; do
  command -v "$tool" >/dev/null || { echo "Не найден $tool — нужна JDK 17+ (brew install openjdk)" >&2; exit 1; }
done

echo "==> Компиляция"
rm -rf "$BUILD"
mkdir -p "$BUILD/classes"
javac --release 17 -encoding UTF-8 -d "$BUILD/classes" src/*.java

echo "==> ascii-studio.jar"
printf 'Main-Class: AsciiStudio\n' > "$BUILD/MANIFEST.MF"
jar --create --file "$BUILD/ascii-studio.jar" --manifest "$BUILD/MANIFEST.MF" -C "$BUILD/classes" .

echo "==> $APP_NAME.app"
APP="$BUILD/$APP_NAME.app"
mkdir -p "$APP/Contents/MacOS" "$APP/Contents/Resources"
cp packaging/Info.plist "$APP/Contents/Info.plist"
cp packaging/ascii-studio "$APP/Contents/MacOS/ascii-studio"
chmod +x "$APP/Contents/MacOS/ascii-studio"
cp "$BUILD/ascii-studio.jar" packaging/icon.icns packaging/icon.png "$APP/Contents/Resources/"

if [ "$MAKE_ZIP" = 1 ]; then
  ZIP="$BUILD/ASCII-Studio-$VERSION-macOS.zip"
  echo "==> $ZIP"
  ditto -c -k --norsrc --noextattr --keepParent "$APP" "$ZIP"
fi

if [ "$MAKE_DMG" = 1 ]; then
  if command -v jpackage >/dev/null; then
    echo "==> .dmg через jpackage"
    mkdir -p "$BUILD/jpackage-input"
    cp "$BUILD/ascii-studio.jar" "$BUILD/jpackage-input/"
    jpackage --type dmg \
      --name "$APP_NAME" \
      --app-version "$VERSION" \
      --input "$BUILD/jpackage-input" \
      --main-jar ascii-studio.jar \
      --main-class AsciiStudio \
      --icon packaging/icon.icns \
      --mac-package-identifier ru.arsen.asciistudio \
      --add-modules java.desktop \
      --java-options "-Xmx2g" \
      --dest "$BUILD"
  else
    echo "jpackage не найден — .dmg пропущен" >&2
  fi
fi

if [ "$MAKE_INSTALL" = 1 ]; then
  DEST="/Applications/$APP_NAME.app"
  LSR=/System/Library/Frameworks/CoreServices.framework/Frameworks/LaunchServices.framework/Support/lsregister
  echo "==> Установка в $DEST"
  if [ -e "$DEST" ]; then
    OLD="$HOME/.Trash/$APP_NAME (старая $(date +%Y-%m-%d_%H%M%S)).app"
    mv "$DEST" "$OLD"
    "$LSR" -u "$OLD" 2>/dev/null || true
  fi
  ditto "$APP" "$DEST"
  rm -rf "$APP"
  "$LSR" -gc 2>/dev/null || true
  "$LSR" -dump 2>/dev/null | sed -n 's/^path: *\(.*\) (0x[0-9a-f]*)$/\1/p' | grep -F "$APP_NAME" | sort -u |
    while IFS= read -r p; do
      [ "$p" = "$DEST" ] || "$LSR" -u "$p" 2>/dev/null || true
    done
  "$LSR" -f "$DEST"
  if pgrep -f "ascii-studio.jar" >/dev/null; then
    echo "ASCII Studio сейчас открыта — закрой её и открой заново из «Программ»"
  fi
  echo "Готово: $DEST"
else
  echo "Готово: $APP"
fi
