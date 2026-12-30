#!/usr/bin/env bash
# Formats and lints the Kotlin files given as arguments with ktlint, or every
# one with none. It rewrites what it can and fails on what it cannot fix.
#
# The first run on a machine downloads ktlint from GitHub and checks it. To
# change the version, change both lines below: the checksum is the `digest` of
# the file `ktlint` in that release.
set -euo pipefail

VERSION=2.0.0
SHA256=863fb449dff3d682a28eef9d00efec86e7da80228a413a11d235eda7472478e5

jar="${XDG_CACHE_HOME:-$HOME/.cache}/ktlint/ktlint-$VERSION"

if [ ! -f "$jar" ]; then
  mkdir -p "$(dirname "$jar")"
  part="$(mktemp "$jar.XXXXXX")"
  trap 'rm -f "$part"' EXIT
  curl -sSfL -o "$part" \
    "https://github.com/pinterest/ktlint/releases/download/$VERSION/ktlint"
  echo "$SHA256  $part" | sha256sum --check --quiet
  mv "$part" "$jar"
fi

[ "$#" -gt 0 ] || set -- '**/*.kt' '**/*.kts' '!**/build/**'

# stderr carries only the JVM's own warnings unless ktlint fails to run.
exec java -Xmx1g -jar "$jar" --format --relative --log-level=error "$@"
