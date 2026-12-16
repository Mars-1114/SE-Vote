#!/usr/bin/env bash
set -euo pipefail
SCRIPT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
ROOT="$(cd "$SCRIPT_DIR/../.." && pwd)"
IMAGE="${IMAGE_REPOSITORY:?Set IMAGE_REPOSITORY to your authorized registry/repository}:latest"
docker build -f "$ROOT/Dockerfile" -t "$IMAGE" "$ROOT"
docker push "$IMAGE"
