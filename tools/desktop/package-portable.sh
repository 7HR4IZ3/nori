#!/usr/bin/env bash
# Builds a ready-to-run Nori for Windows or Linux from any system, Mac included.
#
#   tools/desktop/package-portable.sh windows-x64|linux-x64
#
# jpackage only builds for the system it runs on. The parts it puts together are all in the target's own JDK, though, so
# this does the same by hand: jlink makes a small Java runtime from the target's modules, and the launcher (Nori.exe,
# bin/Nori) is the one jpackage would have copied. The result is a .zip or .tar.gz with nothing to install; the installers
# (.msi, .deb, .rpm) still have to be built on their own systems.
#
# Needs JDK 21 in JAVA_HOME, curl, unzip and tar. With Node.js, Nori.exe also gets its icon.
set -euo pipefail

target="${1:-}"
case "$target" in
  windows-x64) os=windows; task=WindowsX64 ;;
  linux-x64) os=linux; task=LinuxX64 ;;
  *) echo "usage: $0 windows-x64|linux-x64" >&2; exit 2 ;;
esac

root="$(cd "$(dirname "$0")/../.." && pwd)"
: "${JAVA_HOME:?Point JAVA_HOME at a JDK 21}"
java_major="$("$JAVA_HOME/bin/java" -XshowSettings:properties -version 2>&1 | sed -n 's/.*java.specification.version = //p')"
[ "$java_major" = 21 ] || { echo "JAVA_HOME is Java $java_major; this needs 21." >&2; exit 1; }

# The target's JDK, pinned so that a build can be repeated.
jdk_tag='jdk-21.0.13.1%2B2'
jdk_base="https://github.com/adoptium/temurin21-binaries/releases/download/$jdk_tag"
if [ $os = windows ]; then
  jdk_file=OpenJDK21U-jdk_x64_windows_hotspot_21.0.13.1_2.zip
  jdk_sha=bbebea1469996b276683c9299c227b294f85c847039c82633218186a4ad4fbf2
else
  jdk_file=OpenJDK21U-jdk_x64_linux_hotspot_21.0.13.1_2.tar.gz
  jdk_sha=bb8a93f9ae6e7a693b2b721e85dbeff26ae1a77447985a8d7afcdd9c7cf6222e
fi

cd "$root"
./gradlew ":desktopApp:preparePortable$task"

work="$root/desktopApp/build/portable/$target"
setting() { sed -n "s/^$1=//p" "$work/app.properties"; }
version="$(setting version)"

# Only the JDK's jmods folder is kept, outside build/ so that a clean build or a second checkout doesn't download it again.
jdk="${XDG_CACHE_HOME:-$HOME/.cache}/nori-build/$jdk_sha"
jmods="$jdk/jmods"
if [ ! -f "$jdk/ready" ]; then
  mkdir -p "$jdk"
  # Linux has sha256sum; macOS has shasum.
  if command -v sha256sum >/dev/null; then sha=(sha256sum); else sha=(shasum -a 256); fi
  intact() { [ -f "$jdk/archive" ] && echo "$jdk_sha  $jdk/archive" | "${sha[@]}" -c - >/dev/null 2>&1; }
  if ! intact; then
    echo "Downloading the $target JDK (about 200 MB)..."
    curl -fL --retry 3 --progress-bar -o "$jdk/archive" "$jdk_base/$jdk_file"
    intact || { echo "The JDK download is damaged." >&2; exit 1; }
  fi
  rm -rf "$jmods" "$jdk/unpacked"; mkdir -p "$jdk/unpacked"
  if [ $os = windows ]; then unzip -q "$jdk/archive" '*/jmods/*' -d "$jdk/unpacked"
  else tar -xzf "$jdk/archive" -C "$jdk/unpacked" --strip-components=0; fi
  mv "$jdk/unpacked"/*/jmods "$jmods"
  rm -rf "$jdk/archive" "$jdk/unpacked"
  touch "$jdk/ready"
fi

rm -rf "$work/image" "$work/launcher"
mkdir -p "$work/launcher"
"$JAVA_HOME/bin/jmod" extract --dir "$work/launcher" "$jmods/jdk.jpackage.jmod"
launcher="$work/launcher/classes/jdk/jpackage/internal/resources"

app="$work/image/Nori"
if [ $os = windows ]; then
  jars="$app/app"; runtime="$app/runtime"
  mkdir -p "$jars"
  cp "$launcher/jpackageapplauncherw.exe" "$app/Nori.exe"
  if command -v npx >/dev/null; then
    npx --yes resedit-cli@3.1.1 --in "$app/Nori.exe" --out "$app/Nori-icon.exe" --icon "1,$root/desktopApp/icons/nori.ico" \
      --product-name Nori --file-description Nori --product-version "$version.0" --file-version "$version.0"
    mv "$app/Nori-icon.exe" "$app/Nori.exe"
  fi
else
  jars="$app/lib/app"; runtime="$app/lib/runtime"
  mkdir -p "$jars" "$app/bin"
  install -m 755 "$launcher/jpackageapplauncher" "$app/bin/Nori"
  cp "$launcher/libjpackageapplauncheraux.so" "$app/lib/libapplauncher.so"
  cp "$root/desktopApp/icons/nori.png" "$app/lib/Nori.png"
  install -m 755 "$root/tools/desktop/add-to-menu.sh" "$app/add-to-menu.sh"
fi

"$JAVA_HOME/bin/jlink" --module-path "$jmods" --add-modules "$(setting modules)" --output "$runtime" \
  --strip-java-debug-attributes --no-header-files --no-man-pages --compress zip-6
cp "$work/jars"/*.jar "$jars/"

# Java can keep the classes it has read in an archive and start from that the next time, which halves how long Nori takes
# to open. The runtime's own archive has to be made by the runtime itself, so only a build on Linux has it. Nori adds the
# app's classes to a second one (nori.jsa) when it closes for the first time.
fast_start=
if [ $os = linux ] && [ "$(uname -sm)" = "Linux x86_64" ]; then
  "$runtime/bin/java" -Xshare:dump >/dev/null
  fast_start=1
fi

# What the launcher starts. $APPDIR is the folder the jars are in; the launcher fills it in.
{
  echo '[Application]'
  echo "app.mainclass=$(setting mainClass)"
  echo "app.classpath=\$APPDIR/$(setting mainJar)"
  for jar in "$jars"/*.jar; do
    name="$(basename "$jar")"
    [ "$name" = "$(setting mainJar)" ] || echo "app.classpath=\$APPDIR/$name"
  done
  echo
  echo '[JavaOptions]'
  for option in $(setting jvmArgs); do echo "java-options=$option"; done
  echo "java-options=-Djpackage.app-version=$version"
  if [ -n "$fast_start" ]; then
    echo 'java-options=-XX:+AutoCreateSharedArchive'
    echo 'java-options=-XX:SharedArchiveFile=$APPDIR/nori.jsa'
    # In a folder it can't write to it goes without, and needn't say so.
    echo 'java-options=-Xlog:disable'
    echo 'java-options=-Xlog:all=error:stderr'
  fi
} > "$jars/Nori.cfg"

out="$root/desktopApp/build/dist"
mkdir -p "$out"
if [ $os = windows ]; then
  file="$out/Nori-$version-windows-x64.zip"; rm -f "$file"
  # A plain .zip, made with the JDK's own tool.
  "$JAVA_HOME/bin/jar" --create --no-manifest --file "$file" -C "$work/image" Nori
else
  file="$out/Nori-$version-linux-x64.tar.gz"
  # No macOS extras (._files), which Linux would unpack as real files.
  COPYFILE_DISABLE=1 tar -czf "$file" -C "$work/image" Nori
fi
rm -rf "$work/launcher"
echo "$file ($(du -h "$file" | cut -f1))"
