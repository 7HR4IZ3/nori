#!/bin/sh
# Adds this copy of Nori to your applications menu. Run it again after moving the folder; "add-to-menu.sh remove" undoes it.
set -eu
here="$(cd "$(dirname "$0")" && pwd)"
menu="${XDG_DATA_HOME:-$HOME/.local/share}/applications"
entry="$menu/nori.desktop"
if [ "${1:-}" = remove ]; then rm -f "$entry"; echo "Removed."; exit 0; fi
mkdir -p "$menu"
cat > "$entry" <<END
[Desktop Entry]
Type=Application
Name=Nori
Comment=A quiet, icon-first manga reader
Exec="$here/bin/Nori"
Icon=$here/lib/Nori.png
Categories=Graphics;Viewer;
StartupWMClass=app-thraize-nori-desktop-MainKt
END
echo "Nori is in your applications menu."
