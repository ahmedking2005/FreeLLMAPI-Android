#!/bin/bash
# Fetches the Termux Node.js runtime packages so prepare-runtime.sh can
# stage them. Used by CI (the repo carries no .so binaries — the largest,
# libnodebin.so at 46MB, exceeds GitHub's web-upload limits and binary
# blobs do not belong in git history anyway). Locally it reproduces
# exactly the tools/ tree the first build was verified against.
#
# Source of truth: the official Termux apt repository index
# (dists/stable/main/binary-aarch64/Packages) — each package's Filename
# is read from the index, so version bumps in the repo need no edits here.
set -e
cd "$(dirname "$0")"
TOOLS_DIR="${TOOLS_DIR:-tools}"
BASE="https://packages.termux.dev/apt/termux-main"
mkdir -p "$TOOLS_DIR/debs" "$TOOLS_DIR/termux-root"

echo "Downloading Termux package index…"
curl -fsSL "$BASE/dists/stable/main/binary-aarch64/Packages" -o "$TOOLS_DIR/Packages-aarch64.txt"

# Resolve the current .deb path for each package from the index.
python3 - "$TOOLS_DIR" <<'PYEOF'
import re, sys
tools = sys.argv[1]
txt = open(f"{tools}/Packages-aarch64.txt", encoding="utf-8", errors="replace").read()
want = ["nodejs-lts", "libc++", "openssl", "c-ares", "libicu", "libsqlite", "zlib", "ca-certificates"]
found = {}
for block in txt.split("\n\n"):
    name = re.search(r"^Package: (.+)$", block, re.M)
    fn = re.search(r"^Filename: (.+)$", block, re.M)
    if name and fn and name.group(1) in want:
        found[name.group(1)] = fn.group(1)
missing = [w for w in want if w not in found]
if missing:
    sys.exit(f"Packages missing from Termux index: {missing}")
with open(f"{tools}/deb-paths.txt", "w") as f:
    for w in want:
        f.write(found[w] + "\n")
print("Resolved:", ", ".join(f"{w}={found[w].split('/')[-1]}" for w in want))
PYEOF

while read -r path; do
    deb="$TOOLS_DIR/debs/$(basename "$path")"
    if [ ! -f "$deb" ]; then
        echo "Downloading $path"
        curl -fsSL "$BASE/$path" -o "$deb"
    fi
    echo "Extracting $(basename "$deb")"
    if command -v dpkg-deb >/dev/null 2>&1; then
        dpkg-deb -x "$deb" "$TOOLS_DIR/termux-root"
    else
        tmp=$(mktemp -d)
        (cd "$tmp" && ar x "$OLDPWD/$deb" && tar -xf data.tar.* -C "$OLDPWD/$TOOLS_DIR/termux-root")
        rm -rf "$tmp"
    fi
done < "$TOOLS_DIR/deb-paths.txt"

NODE="$TOOLS_DIR/termux-root/data/data/com.termux/files/usr/bin/node"
[ -f "$NODE" ] || { echo "node binary missing after extraction"; exit 1; }
echo "Termux runtime ready: $NODE"
