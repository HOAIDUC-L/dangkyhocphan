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

# Windows launcher for Friend Machine (Node 2)
cat > "$DIST_DIR/1-Chay-Server-Node2.bat" << 'EOF'
@echo off
chcp 65001 >nul
echo ============================================================
echo   KHOI DONG SERVER NODE 2 (KET NOI DATABASE MAY CHU)
echo ============================================================
set /p HOST_A="Nhap IP may chu giu PostgreSQL & Node 1 (Enter = 10.41.172.209): "
if "%HOST_A%"=="" set HOST_A=10.41.172.209

echo Dang khoi dong SERVER_NODE_2 (TCP 9992 | RMI 1100)...
echo Nho mo Firewall Windows cho cong 9992 va 1100 neu can!
java -jar "%~dp0server-all.jar" --port=9992 --node=SERVER_NODE_2 --rmi-port=1100 --rmi-host=auto --db-host=%HOST_A% --peers=%HOST_A%:1099
pause
EOF

# Windows launcher for Student Client
cat > "$DIST_DIR/2-Chay-Client-SinhVien.bat" << 'EOF'
@echo off
start "" javaw -jar "%~dp0client-all.jar"
EOF

# Windows launcher for Remote Admin RMI Console
cat > "$DIST_DIR/3-Chay-QuanTri-RMI.bat" << 'EOF'
@echo off
start "" javaw -cp "%~dp0client-all.jar" com.course.client.RemoteAdminApplication
EOF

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
