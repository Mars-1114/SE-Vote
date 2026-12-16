#!/usr/bin/env bash
set -euo pipefail
SCRIPT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
cd "$SCRIPT_DIR/../react-app"
npm ci --no-audit --no-fund
npm test
npm run lint
VITE_API_BASE=/ npm run build
echo "Frontend ready in apps/react-app/dist; package with build-backend.sh."
