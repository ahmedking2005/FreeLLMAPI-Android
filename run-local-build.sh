#!/bin/bash
# Local build for FreeLLMAPI-Android — same proven recipe as Mersal
# (checklist §هـ): JAVA_TOOL_OPTIONS carries preferIPv4Stack + explicit
# proxy props extracted from $https_proxy at runtime (credentials are
# never written to any file); GRADLE_USER_HOME reuses the warm cache that
# already holds AGP 8.9.3, Kotlin 2.1.21 and androidx.core 1.16.0.
set -e
cd "$(dirname "$0")"
export JAVA_HOME="$HOME/workspace/jdk17"
export PATH="$JAVA_HOME/bin:$HOME/build-tools-env/gradle-9.0.0/bin:$PATH"
export ANDROID_HOME="$HOME/workspace/android-sdk"
export ANDROID_SDK_ROOT="$ANDROID_HOME"
export GRADLE_USER_HOME="$HOME/workspace/mersal-app/.gradle-user-home"
echo "sdk.dir=$ANDROID_HOME" > local.properties

PROXY_PROPS=$(python3 - <<'PYEOF'
import os, urllib.parse
u = urllib.parse.urlparse(os.environ.get("https_proxy", ""))
if u.hostname:
    parts = [f"-Dhttp.proxyHost={u.hostname}", f"-Dhttps.proxyHost={u.hostname}"]
    if u.port:
        parts += [f"-Dhttp.proxyPort={u.port}", f"-Dhttps.proxyPort={u.port}"]
    if u.username:
        parts += [f"-Dhttp.proxyUser={urllib.parse.unquote(u.username)}",
                  f"-Dhttps.proxyUser={urllib.parse.unquote(u.username)}"]
    if u.password:
        parts += [f"-Dhttp.proxyPassword={urllib.parse.unquote(u.password)}",
                  f"-Dhttps.proxyPassword={urllib.parse.unquote(u.password)}"]
    print(" ".join(parts))
PYEOF
)
export JAVA_TOOL_OPTIONS="-Djava.net.preferIPv4Stack=true $PROXY_PROPS"
export GRADLE_OPTS="-Djava.net.preferIPv4Stack=true"

# Import the egress proxy CA into this JDK's cacerts if the current
# on-disk fingerprint is not there yet (CA rotates; checklist §هـ).
if [ -f /etc/ssl/certs/hatch-egress-ca.pem ]; then
  CA_FP=$(keytool -printcert -file /etc/ssl/certs/hatch-egress-ca.pem 2>/dev/null | grep -i 'SHA256:' | head -1 | sed 's/.*SHA256: *//')
  if [ -n "$CA_FP" ] && ! keytool -list -cacerts -storepass changeit -v 2>/dev/null | grep -qiF "$CA_FP"; then
    for alias in hatch-egress-cur hatch-egress-2 hatch-egress-3 hatch-egress-4 hatch-egress-5; do
      if keytool -importcert -noprompt -cacerts -storepass changeit \
          -alias "$alias" -file /etc/ssl/certs/hatch-egress-ca.pem 2>/dev/null; then
        echo "Imported current egress CA as $alias"
        break
      fi
    done
  fi
fi

gradle :app:testDebugUnitTest :app:assembleRelease --no-daemon --max-workers=2 "$@"
