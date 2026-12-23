#!/usr/bin/env bash
set -euo pipefail
exec bash "$(dirname "$0")/tools/macos/build-dmg.sh" "$@"
