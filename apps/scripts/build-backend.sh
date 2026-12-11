#!/bin/bash
set -euo pipefail

# build-backend.sh
echo "構建後端..."

# 獲取目錄路徑
SCRIPT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
BACKEND_DIR="$SCRIPT_DIR/../SE-form-backend"

# 進入後端目錄
cd "$BACKEND_DIR"

# Maven 構建
echo "Maven 構建中..."
./mvnw --batch-mode --no-transfer-progress clean package

# 檢查構建結果
if [ -f target/SE_form_backend-0.0.1-SNAPSHOT.jar ]; then
    echo "後端構建完成"
    echo "JAR 文件："
    ls -la target/*.jar
else
    echo "後端構建失敗"
    exit 1
fi

echo "完成！"
