#!/usr/bin/env bash
set -euo pipefail
SCRIPT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
ROOT="$(cd "$SCRIPT_DIR/../.." && pwd)"
bash "$SCRIPT_DIR/build-frontend.sh"
cd "$ROOT/apps/SE-form-backend"
sh ./mvnw --batch-mode --no-transfer-progress -Pfrontend "-Dsevote.build-directory=$ROOT/apps/SE-form-backend/target/package" clean package
echo "JAR: apps/SE-form-backend/target/package/SE_form_backend-0.0.1-SNAPSHOT.jar"
