#!/usr/bin/env bash
set -euo pipefail

ROOT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
DIST_DIR="$ROOT_DIR/dist"

echo "[1/3] Building shaded executable JARs..."
cd "$ROOT_DIR"
mvn clean install -DskipTests

echo "[2/3] Preparing dist/ folder..."
rm -rf "$DIST_DIR"
mkdir -p "$DIST_DIR"

cp "$ROOT_DIR/server/target/server-all.jar" "$DIST_DIR/server-all.jar"
cp "$ROOT_DIR/client/target/client-all.jar" "$DIST_DIR/client-all.jar"

# Windows launcher for Friend Machine (Node 2) - written with CRLF line endings
python3 - << PYEOF
from pathlib import Path
dist = Path("$DIST_DIR")

node2_bat = """@echo off
title Course Registration Server - NODE 2
echo ============================================================
echo   KHOI DONG SERVER NODE 2 (KET NOI DATABASE MAY CHU)
echo ============================================================
echo.
set "HOST_A="
set /p "HOST_A=Nhap IP may chu PostgreSQL & Node 1 (Enter = 10.41.172.209): "
if not defined HOST_A set "HOST_A=10.41.172.209"
set "HOST_A=%HOST_A: =%"

echo.
echo [INFO] Dang khoi dong SERVER_NODE_2...
echo [INFO] DB Host: %HOST_A%:5432
echo [INFO] Peer RMI: %HOST_A%:1099
echo [INFO] Nho bam Allow Access neu Windows Firewall hoi!
echo.

java -jar "%~dp0server-all.jar" --port=9992 --node=SERVER_NODE_2 --rmi-port=1100 --rmi-host=auto --db-host=%HOST_A% --peers=%HOST_A%:1099
echo.
echo [INFO] Server da dung (Exit Code: %ERRORLEVEL%).
pause
"""

client_bat = """@echo off
where javaw >nul 2>&1
if %ERRORLEVEL% NEQ 0 (
    echo [LOI] Khong tim thay Java 17+. Hay cai JDK 17 tro len!
    pause
    exit /b 1
)
start "" javaw -jar "%~dp0client-all.jar"
"""

admin_bat = """@echo off
where javaw >nul 2>&1
if %ERRORLEVEL% NEQ 0 (
    echo [LOI] Khong tim thay Java 17+. Hay cai JDK 17 tro len!
    pause
    exit /b 1
)
start "" javaw -cp "%~dp0client-all.jar" com.course.client.RemoteAdminApplication
"""

(dist / "1-Chay-Server-Node2.bat").write_bytes(node2_bat.replace("\\r\\n", "\\n").replace("\\n", "\\r\\n").encode("ascii"))
(dist / "2-Chay-Client-SinhVien.bat").write_bytes(client_bat.replace("\\r\\n", "\\n").replace("\\n", "\\r\\n").encode("ascii"))
(dist / "3-Chay-QuanTri-RMI.bat").write_bytes(admin_bat.replace("\\r\\n", "\\n").replace("\\n", "\\r\\n").encode("ascii"))
PYEOF

# Linux launcher for Node 1
cat > "$DIST_DIR/start-node1-linux.sh" << 'EOF'
#!/usr/bin/env bash
cd "$(dirname "$0")"
PEER_IP="${1:-10.41.172.170}"
java -jar server-all.jar --port=9991 --node=SERVER_NODE_1 --rmi-port=1099 --rmi-host=auto --peers="${PEER_IP}:1100"
EOF
chmod +x "$DIST_DIR/start-node1-linux.sh"

# Linux launcher for Client
cat > "$DIST_DIR/start-client-linux.sh" << 'EOF'
#!/usr/bin/env bash
cd "$(dirname "$0")"
java -jar client-all.jar
EOF
chmod +x "$DIST_DIR/start-client-linux.sh"

cat > "$DIST_DIR/HUONG_DAN_NHANH.txt" << 'EOF'
HUONG DAN CHAY NHANH (CHI CAN CAI JAVA / JDK 17+, KHONG CAN MAVEN)

1. Kiem tra may da co Java 17+ chua:
   Mo PowerShell / CMD go:  java -version
   Neu chua co Java 17, cai bang lenh:  winget install EclipseAdoptium.Temurin.17.JDK

2. Chay Server Node 2 tren may Windows (noi ve DB PostgreSQL may ban):
   - Bam dup chuot vao file:  1-Chay-Server-Node2.bat
   - Bam Enter de chon IP mac dinh (10.41.172.209) hoac nhap IP may chu neu doi Wi-Fi.
   - Luu y: Neu Windows Firewall hoi quyen mang, bam Allow access (Private & Public).

3. Chay Client Sinh Vien:
   - Bam dup chuot vao file:  2-Chay-Client-SinhVien.bat
   - Tai man hinh dang nhap:
     + Nhap IP may dang chay Node ma ban muon noi vao (VD: 10.41.172.209 voi Node 1, hoac IP may nay voi Node 2).
     + Tai khoan mau: sv01 / 123456, sv02 / 123456, sv03 / 123456.

4. Chay Quan tri tu xa qua Java RMI:
   - Bam dup vao:  3-Chay-QuanTri-RMI.bat (hoac bam nut Quan Tri Tu Xa tren man hinh Login).
   - Tai khoan Admin: admin / admin123.
EOF

echo "[3/3] Creating CourseReg-RunReady.zip..."
if command -v zip >/dev/null 2>&1; then
  cd "$DIST_DIR"
  rm -f "$DIST_DIR/CourseReg-RunReady.zip"
  zip -r "$DIST_DIR/CourseReg-RunReady.zip" \
    server-all.jar client-all.jar \
    1-Chay-Server-Node2.bat 2-Chay-Client-SinhVien.bat 3-Chay-QuanTri-RMI.bat \
    start-node1-linux.sh start-client-linux.sh HUONG_DAN_NHANH.txt
fi

ls -lh "$DIST_DIR"
