#!/usr/bin/env bash
# Downloads the pinned Ferocast server OpenAPI contract and records its source.
# Usage: bash scripts/update-contract.sh <tag-or-commit>
set -euo pipefail

ref="${1:?usage: update-contract.sh <tag-or-commit>}"
root="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
tmp="$(mktemp)"
trap 'rm -f "$tmp"' EXIT

curl -fsSL \
  "https://raw.githubusercontent.com/loopthread/ferocast/${ref}/openapi.json" \
  -o "$tmp"

mkdir -p "$root/contract"
mv "$tmp" "$root/contract/openapi.json"

api_version="$(
  sed -n 's/^[[:space:]]*"version": "\([^"]*\)".*/\1/p' "$root/contract/openapi.json" \
    | head -n 1
)"
if [ -z "$api_version" ]; then
  echo "error: could not read info.version from openapi.json" >&2
  exit 1
fi

cat > "$root/contract/SOURCE.md" <<EOF
Source: https://github.com/loopthread/ferocast
Pinned ref: ${ref}
API version: ${api_version}
Updated: $(date -u +%Y-%m-%d)
EOF

echo "Pinned contract ${ref} (API ${api_version}) in contract/openapi.json"
