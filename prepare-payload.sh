#!/bin/bash
# Assembles the on-device payload (assets/payload.zip) from the pristine
# upstream build. Packaging only — NO upstream code is modified:
#   - server/dist + client/dist are the exact `npm run build` outputs
#   - dependencies are reinstalled production-only with `npm ci --omit=dev`
#     (the earlier `npm prune` attempt was broken with workspaces: it left
#     dev packages in place AND the trim step deleted server/node_modules,
#     which holds the server's real ajv@8 / zod copies — boot test caught
#     it as ERR_MODULE_NOT_FOUND 'ajv'. npm ci rebuilds the exact lockfile
#     tree, including workspace-local server/node_modules.)
#   - the two native modules upstream itself treats as optional on Android
#     are dropped (better-sqlite3 — the server uses node:sqlite when
#     process.platform === 'android'; sharp — documented no-sharp fallback)
#   - the ONLY content change anywhere: phone-fit.css is added to
#     client/dist and one <link> to it is injected into index.html
#     (the additive phone-fit layer Ahmed authorized)
set -e
cd "$(dirname "$0")"
STAGE=payload-stage
rm -rf "$STAGE"
mkdir -p "$STAGE"

echo "Copying upstream tree…"
# tar pipe instead of cp -a: cp -a floods "failed to preserve ownership"
# errors on this filesystem and previously killed the run via output drain.
(cd upstream && tar cf - --exclude=.git .) | (cd "$STAGE" && tar xf - --no-same-owner)
rm -rf "$STAGE/.git"

echo "Reinstalling production dependencies (npm ci --omit=dev)…"
(cd "$STAGE" && rm -rf node_modules server/node_modules client/node_modules cli/node_modules shared/node_modules)
(cd "$STAGE" && npm ci --omit=dev --ignore-scripts --no-audit --no-fund > ../npm-ci-payload.log 2>&1)
tail -3 npm-ci-payload.log

echo "Trimming to runtime files…"
rm -rf "$STAGE/client/src" "$STAGE/client/scripts" "$STAGE/client/public" \
       "$STAGE/shared" "$STAGE/cli" "$STAGE/desktop" \
       "$STAGE/docs" "$STAGE/examples" "$STAGE/scripts" "$STAGE/.github" \
       "$STAGE/repo-assets" "$STAGE/docker" "$STAGE/.claude" \
       "$STAGE/node_modules/@freellmapi" "$STAGE/node_modules/.bin" \
       "$STAGE/node_modules/better-sqlite3" "$STAGE/node_modules/sharp" \
       "$STAGE/node_modules/@img" \
       "$STAGE/server/node_modules/better-sqlite3" "$STAGE/server/node_modules/sharp"
# Client/cli workspace leftovers are not runtime files (client/dist is
# static; the server never resolves modules from client/ or cli/).
find "$STAGE/client" -mindepth 1 -maxdepth 1 ! -name dist -exec rm -rf {} +
# KEEP server/node_modules: it holds version-conflicted prod deps (ajv@8, zod).
find "$STAGE/server" -mindepth 1 -maxdepth 1 ! -name dist ! -name package.json ! -name node_modules -exec rm -rf {} +

echo "Verifying runtime dependency resolution from server/dist…"
(cd "$STAGE" && node -e "
const { createRequire } = require('module');
const r = createRequire(process.cwd() + '/server/dist/index.js');
for (const p of ['ajv','express','cors','compression','dotenv','helmet','multer','openid-client','undici','zod']) {
  r.resolve(p);
}
const ajvPkg = r('ajv/package.json');
if (!ajvPkg.version.startsWith('8.')) throw new Error('ajv version wrong: ' + ajvPkg.version);
console.log('deps resolve OK; ajv', ajvPkg.version);
")

echo "Injecting phone-fit.css (sole UI deviation)…"
cp phone-fit.css "$STAGE/client/dist/phone-fit.css"
python3 - <<'EOF'
p = "payload-stage/client/dist/index.html"
html = open(p, encoding="utf-8").read()
link = '<link rel="stylesheet" href="/phone-fit.css" />'
assert link not in html
assert "</head>" in html
open(p, "w", encoding="utf-8").write(html.replace("</head>", link + "\n</head>", 1))
print("index.html: phone-fit link injected")
EOF

echo "Zipping payload…"
mkdir -p app/src/main/assets
rm -f app/src/main/assets/payload.zip
(cd "$STAGE" && zip -r -9 -q ../app/src/main/assets/payload.zip . -x "*.test.*" -x "*/__tests__/*")
ls -la app/src/main/assets/payload.zip
du -sh "$STAGE"
