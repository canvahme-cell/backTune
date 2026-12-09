#!/usr/bin/env bash
# SessionStart hook: installs the Android SDK in Claude Code on the web so the
# cloud session can build the APK. Does nothing on the laptop.
# - installs only what this project's build needs (platform-tools, platforms;android-35,
#   build-tools;34.0.0), so AGP does not have to fetch anything mid-build
# - verifies the command-line tools download against Google's published SHA-1
# - writes local.properties (gitignored) and exports ANDROID_HOME for the session
# It always exits 0: a failed install must never block the session.

[ "${CLAUDE_CODE_REMOTE:-}" = "true" ] || exit 0

log() { echo "[android-sdk] $*"; }

PROJECT="${CLAUDE_PROJECT_DIR:-$(pwd)}"
SDK="${ANDROID_HOME:-$HOME/android-sdk}"
PACKAGES=("platform-tools" "platforms;android-35" "build-tools;34.0.0")

# Pinned command-line tools 19.0 (works with JDK 17 and 21).
TOOLS_ZIP="commandlinetools-linux-13114758_latest.zip"
TOOLS_SHA1="5fdcc763663eefb86a5b8879697aa6088b041e70"

if ! command -v java >/dev/null 2>&1; then
  log "No Java found; the Android build needs JDK 17 or newer. SDK not installed."
  exit 0
fi

have_all() {
  [ -d "$SDK/platform-tools" ] && [ -d "$SDK/platforms/android-35" ] && [ -d "$SDK/build-tools/34.0.0" ]
}

if have_all; then
  log "SDK already present at $SDK."
else
  log "Installing Android SDK into $SDK (first run takes a few minutes)."
  SDKMANAGER="$SDK/cmdline-tools/latest/bin/sdkmanager"
  if [ ! -x "$SDKMANAGER" ]; then
    tmp=$(mktemp -d)
    if ! curl -fsSL --retry 3 -o "$tmp/$TOOLS_ZIP" "https://dl.google.com/android/repository/$TOOLS_ZIP"; then
      log "Download of the command-line tools failed (is dl.google.com allowed by the environment's network settings?)."
      rm -rf "$tmp"; exit 0
    fi
    if ! echo "$TOOLS_SHA1  $tmp/$TOOLS_ZIP" | sha1sum -c --quiet - >/dev/null 2>&1; then
      log "Checksum mismatch on $TOOLS_ZIP; refusing to install it."
      rm -rf "$tmp"; exit 0
    fi
    mkdir -p "$SDK/cmdline-tools"
    rm -rf "$SDK/cmdline-tools/latest" "$tmp/cmdline-tools"
    if command -v unzip >/dev/null 2>&1; then
      unzip -q "$tmp/$TOOLS_ZIP" -d "$tmp"
    elif command -v python3 >/dev/null 2>&1; then
      python3 -m zipfile -e "$tmp/$TOOLS_ZIP" "$tmp"
    else
      (cd "$tmp" && jar xf "$TOOLS_ZIP")
    fi
    if [ ! -d "$tmp/cmdline-tools/bin" ]; then
      log "Could not unpack $TOOLS_ZIP."
      rm -rf "$tmp"; exit 0
    fi
    mv "$tmp/cmdline-tools" "$SDK/cmdline-tools/latest"
    chmod +x "$SDK/cmdline-tools/latest/bin/"*
    rm -rf "$tmp"
  fi
  yes 2>/dev/null | "$SDKMANAGER" --sdk_root="$SDK" --licenses >/dev/null 2>&1
  if "$SDKMANAGER" --sdk_root="$SDK" "${PACKAGES[@]}" >/tmp/android-sdk-install.log 2>&1 && have_all; then
    log "Installed ${PACKAGES[*]}."
  else
    log "sdkmanager failed; see /tmp/android-sdk-install.log (last lines below)."
    tail -5 /tmp/android-sdk-install.log | sed 's/^/[android-sdk]   /'
    exit 0
  fi
fi

# Point Gradle at the SDK: local.properties is per machine and not in git.
if ! grep -qs '^sdk.dir=' "$PROJECT/local.properties"; then
  echo "sdk.dir=$SDK" >> "$PROJECT/local.properties"
fi
# Make ANDROID_HOME available to the session's later commands.
if [ -n "${CLAUDE_ENV_FILE:-}" ]; then
  echo "export ANDROID_HOME=\"$SDK\"" >> "$CLAUDE_ENV_FILE"
fi
log "Ready. Build with: ./gradlew :app:assembleDebug :app:testDebugUnitTest --console=plain"
exit 0
