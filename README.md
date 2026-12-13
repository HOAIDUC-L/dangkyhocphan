# HỆ THỐNG ĐĂNG KÝ HỌC PHẦN PHÂN TÁN (DISTRIBUTED DUAL-SERVER CLUSTER)

> 🎓 **Đồ án môn học**: Lập trình Mạng (Network Programming)  
> 🏛️ **Kiến trúc**: Cụm 2 Server Cân Bằng Tải (Dual-Server Cluster) / Hybrid **TCP Socket (JSON + tùy chọn TLS/SSL) & Java RMI (PA1)** / Multi-threading / PostgreSQL JDBC / PostgreSQL LISTEN–NOTIFY / Java Swing FlatLaf (Light & Dark) / Apache POI  
> 🔌 **Ràng buộc kiến trúc**: Không sử dụng Spring Boot, Hibernate hay JPA. Luồng sinh viên sử dụng TCP Socket thuần (kèm tùy chọn TLS/SSL), còn quản trị từ xa và đồng bộ RPC liên Node sử dụng **Java RMI (`java.rmi`)** trên nền tảng Java 17 Core.

---

## 1. TỔNG QUAN HỆ THỐNG

Hệ thống mô phỏng cổng thông tin đăng ký tín chỉ học phần đại học theo kiến trúc **hệ phân tán chịu lỗi và cân bằng tải (High Availability & Load Balancing Cluster)** gồm 2 Server Node hoạt động độc lập song song:

* **Cụm 2 Registration Server (`SERVER_NODE_1` & `SERVER_NODE_2`)**:
  - Chạy trên 2 tiến trình / terminal độc lập (mặc định Node 1 cổng `9991`, Node 2 cổng `9992`).
  - Hỗ trợ nạp cấu hình cổng và tên Node linh hoạt qua tham số dòng lệnh CLI (`--port=... --node=...`) hoặc System Properties (`-Dserver.port`, `-Dserver.node`).
  - Cùng trỏ chung vào một CSDL PostgreSQL duy nhất (**Single Source of Truth**).
  - Quản lý hàng trăm phiên kết nối đồng thời thông qua Thread Pool (`ExecutorService`), cơ chế Heartbeat định kỳ (`PING`/`PONG`) và chính sách một phiên duy nhất (**Single-Session Policy**).
* **Đồng bộ thời gian thực liên Server (Cross-Server Sync qua PostgreSQL LISTEN / NOTIFY)**:
  - Mỗi Node sở hữu một tiến trình daemon `PostgresNotificationListener` lắng nghe đồng thời 3 kênh PostgreSQL: `course_channel`, `announcement_channel` và `session_control_channel`.
  - Khi sinh viên ở Node 1 đăng ký/hủy môn hoặc Admin cập nhật lớp/phát thông báo/đóng mở đợt đăng ký/kick tài khoản, PostgreSQL phát tín hiệu `pg_notify` ngay trong hoặc sau giao dịch.
  - Cả 2 Node lập tức nhận được sự kiện và tự động đẩy gói tin TCP Socket (`COURSE_UPDATED`, `ANNOUNCEMENT_PUSH`, `REGISTRATION_STATUS_CHANGED`, `FORCE_LOGOUT`) xuống toàn bộ Client đang kết nối mà không cần Redis hay Message Broker ngoài.
* **Khóa tranh chấp phân tán (Distributed Concurrency Control)**:
  - Bảo vệ số lượng slot học phần bằng giao dịch ACID kết hợp khóa dòng cấp độ CSDL (`SELECT ... FOR UPDATE`).
  - Đảm bảo khi Client ở Node 1 và Client ở Node 2 cùng bấm tranh chấp slot cuối cùng (`remaining_slots = 1`) tại cùng một mili-giây, chỉ đúng 1 sinh viên đăng ký thành công, sinh viên còn lại nhận thông báo hết chỗ. Tuyệt đối không bao giờ xảy ra overbooking hay âm slot.
* **Client Sinh viên (Swing GUI) & Tự động chuyển vùng (Auto Failover)**:
  - Giao diện Swing hiện đại (FlatLaf hỗ trợ Light/Dark Mode), giao tiếp với Server hoàn toàn bằng JSON UTF-8 framing qua ký tự `\n` (kèm tùy chọn mã hóa TLS/SSL).
  - Có sẵn menu lựa chọn Server Node linh hoạt (Node 1, Node 2 hoặc chế độ **Auto Failover** tự động chuyển vùng sang Node 2 nếu Node 1 gặp sự cố cả lúc đăng nhập lẫn giữa phiên).
  - Hỗ trợ kiểm tra giới hạn **12–24 tín chỉ/học kỳ**, đổi mật khẩu, lọc nhanh lớp không trùng lịch, xem ma trận Thời khóa biểu tuần 10 Tiết $\times$ 7 Ngày trực quan và xuất Thời khóa biểu ra Excel `.xlsx` (2 sheet) bằng Apache POI.

---

## 2. KIẾN TRÚC & CÔNG NGHỆ

```text
                                    +--------------------------------+
                                    |     POSTGRESQL DATABASE        |
                                    |    (Single Source of Truth)    |
                                    |   - users, courses (FOR UPDATE)|
                                    |   - enrollments, session_logs  |
                                    |   - system_settings            |
                                    |   - LISTEN / NOTIFY (3 kênh)   |
                                    +---------------+----------------+
                                                    |
                    +-------------------------------+-------------------------------+
                    | (PG LISTEN / NOTIFY)                          | (PG LISTEN / NOTIFY)
                    v                                               v
     +------------------------------+   Java RMI RPC   +------------------------------+
     |        SERVER NODE 1         |<---------------->|        SERVER NODE 2         |
     |  - TCP/TLS Port: 9991        |  (1099 <-> 1100) |  - TCP/TLS Port: 9992        |
     |  - RMI Port: 1099            |  Single-Session  |  - RMI Port: 1100            |
     |  - Admin Dashboard Frame     |  & Cross-Kick    |  - Admin Dashboard Frame     |
     +-------+--------------+-------+                  +--------------+---------------+
             |              |                                         |
     (Java RMI)       (TCP / TLS)                               (TCP / TLS)
             v              v                                         v
+-------------------+ +----------------------+         +----------------------+
| Remote Admin GUI  | |      CLIENT A        |         |      CLIENT B        |
| (RemoteAdminFrame)| | - Kết nối Node 1     |         | - Kết nối Node 2     |
| AdminRemoteService| | - Auto Failover      |         | - Auto Failover      |
+-------------------+ +----------------------+         +----------------------+
```

### Chi tiết Stack Công nghệ:
* **Ngôn ngữ**: Java 17 LTS (Java Core).
* **Quản lý dự án**: Maven Multi-Module (`common`, `server`, `client`).
* **Truyền thông mạng (Networking - Hybrid PA1)**:
  - **TCP Socket thuần (`ServerSocket` / `Socket`) + Tùy chọn TLS/SSL (`SSLServerSocket` / `SSLSocket`)**: Giao tiếp sinh viên theo khung JSON `\n`, giới hạn gói tin 64 KB và rate-limit theo kết nối.
  - **Java RMI (`AdminRemoteService`, `ClusterNodeRemoteService`)**: Quản trị từ xa qua `RemoteAdminFrame` và đồng bộ kiểm tra Single-Session / Kick xuyên Node (`1099` cho Node 1, `1100` cho Node 2).
  - Đa luồng: Thread Pool (`FixedThreadPool`), `ScheduledExecutorService` (Watchdog Heartbeat), Client Dedicated Reader Thread.
* **Cơ sở dữ liệu**:
  - PostgreSQL 14+, JDBC Driver thuần (`org.postgresql.Driver`) & `HikariCP`.
  - Đồng bộ cụm phân tán: PostgreSQL `LISTEN` / `pg_notify` trên 3 kênh (`course_channel`, `announcement_channel`, `session_control_channel`).
* **Giao diện & Tiện ích**:
  - Swing GUI + FlatLaf (hỗ trợ chuyển đổi **Light / Dark Mode**, lọc nhanh lớp không trùng lịch, đánh dấu trùng TKB).
  - `jackson-databind`, `jbcrypt` (Cost 12), `apache-poi`, `junit-jupiter`.

---

## 3. CẤU TRÚC THƯ MỤC DỰ ÁN

```text
course-registration-system/
├── pom.xml                                   # Root Maven POM
├── common/                                   # Module dùng chung (DTO, Model, Protocol, RMI)
│   ├── pom.xml
│   └── src/
│       ├── main/java/com/course/common/
│       │   ├── constants/AppConstants.java   # Hằng số hệ thống, RMI port, giới hạn tín chỉ & frame
│       │   ├── protocol/                     # Giao thức truyền tin (Action, ErrorCode, Request, Response)
│       │   ├── model/                        # Thực thể (User, Course, Enrollment, SessionLog, Role)
│       │   ├── dto/                          # Các đối tượng trao đổi dữ liệu JSON & RMI
│       │   ├── rmi/                          # Hợp đồng Java RMI (AdminRemoteService, ClusterNodeRemoteService)
│       │   └── util/                         # JsonUtil, TlsUtil (tạo SSLContext / SocketFactory)
│       └── test/java/...
├── server/                                   # Module Máy chủ & Admin Dashboard
│   ├── pom.xml
│   └── src/
│       ├── main/
│       │   ├── java/com/course/server/
│       │   │   ├── ServerApplication.java    # Điểm chạy chính (CLI & GUI, khởi động TCP + RMI)
│       │   │   ├── ServerContext.java        # Ngữ cảnh quản lý vòng đời dịch vụ & RMI
│       │   │   ├── config/ServerConfig.java  # Đọc application.properties & CLI (--port, --rmi-*, --tls)
│       │   │   ├── database/DatabaseManager.java # HikariCP Connection Pool
│       │   │   ├── exception/                # Các ngoại lệ nghiệp vụ (CourseFull, ScheduleConflict, CreditLimit...)
│       │   │   ├── network/
│       │   │   │   ├── TcpServer.java        # ServerSocket / SSLServerSocket accept loop & heartbeat
│       │   │   │   ├── ClientHandler.java    # Giới hạn frame 64 KB, Rate Limiter & điều phối request
│       │   │   │   ├── ProtocolHandler.java  # Xác thực, phân quyền & định tuyến Request -> Response
│       │   │   │   └── PostgresNotificationListener.java # Đồng bộ PG LISTEN (3 kênh)
│       │   │   ├── repository/               # User, Course, Enrollment, SessionLog, SettingsRepository
│       │   │   ├── rmi/                      # RmiServerManager, AdminRemoteServiceImpl, ClusterNodeRemoteServiceImpl, ClusterPeerClient
│       │   │   ├── service/                  # AuthService, CourseService, EnrollmentService, AdminService, BroadcastService
│       │   │   ├── session/                  # SessionManager, ClientSession (bảo toàn KICKED/LOGOUT)
│       │   │   └── ui/
│       │   │       ├── AdminDashboardFrame.java # Bảng điều khiển Admin 5 tab + Light/Dark Theme
│       │   │       ├── AdminCoursesPanel.java   # Tab CRUD học phần & xem DS sinh viên
│       │   │       ├── AdminUsersPanel.java     # Tab tìm kiếm & khóa/mở tài khoản
│       │   │       └── ServerLogAppender.java   # Bộ thu log có lọc mức độ & từ khóa
│       │   └── resources/
│       │       ├── application.properties
│       │       └── application-example.properties
│       └── test/java/...                     # Race condition, Credit limit, RMI cluster, Rate limiter, SQL compatibility
├── client/                                   # Module Máy trạm Sinh viên & Remote Admin RMI
│   ├── pom.xml
│   └── src/
│       ├── main/
│       │   ├── java/com/course/client/
│       │   │   ├── ClientApplication.java    # Điểm chạy Client Sinh viên
│       │   │   ├── RemoteAdminApplication.java # Điểm chạy độc lập Bảng Quản Trị Từ Xa (Java RMI)
│       │   │   ├── config/ClientConfig.java  # Cấu hình Client (Host, Port, TLS, RMI Port)
│       │   │   ├── network/
│       │   │   │   ├── ClientSocketManager.java # Socket / SSLSocket & Dedicated Reader Thread
│       │   │   │   └── ServerPushListener.java  # Callback sự kiện đẩy từ máy chủ
│       │   │   ├── service/                  # ClientService (hỗ trợ Auto Failover), ScheduleExcelExporter
│       │   │   ├── state/ClientState.java    # Lưu trạng thái user, cache học phần & số tín chỉ trên Client
│       │   │   └── ui/
│       │   │       ├── LoginFrame.java       # Đăng nhập (nhập Host/IP, chọn Node, TLS, mở Remote Admin)
│       │   │       ├── MainFrame.java        # Cổng sinh viên (badge trạng thái, đổi MK, Light/Dark, Failover)
│       │   │       ├── CoursePanel.java      # Tìm kiếm (Enter), sắp xếp cột, lọc nhanh & cảnh báo trùng lịch
│       │   │       ├── MyEnrollmentsPanel.java # Môn đã ĐK, hủy môn & xuất Excel nền (SwingWorker)
│       │   │       ├── ScheduleMatrixPanel.java # Ma trận Thời khóa biểu 10x7 trực quan
│       │   │       ├── RemoteAdminFrame.java # Giao diện Quản trị từ xa hoàn toàn qua Java RMI
│       │   │       └── util/UiUtil.java      # Tiện ích giao diện FlatLaf Light/Dark & thông báo
│       │   └── resources/application.properties
│       └── test/java/...
├── database/                                 # Kịch bản cơ sở dữ liệu
│   ├── schema.sql                            # DDL tạo 5 bảng, ràng buộc và chỉ mục
│   ├── seed.sql                              # Dữ liệu tài khoản, môn học & system_settings mẫu
│   └── test-data.sql                         # Dữ liệu kịch bản kiểm thử nâng cao
├── docs/                                     # Tài liệu thiết kế & hình ảnh kiến trúc
│   ├── architecture.md
│   ├── protocol.md
│   ├── database.md
│   ├── test-scenarios.md
│   └── images/
│       ├── hinh-giao-thuc-tcp-7-tang.jpg
│       └── hinh-mo-hinh-hinh-sao-client-server.jpg
├── package-dist.sh                           # Script đóng gói shaded JAR (server-all.jar, client-all.jar) ra dist/
└── README.md
```

---

## 4. TÀI KHOẢN MẪU DÙNG THỬ (TEST ACCOUNTS)

| Tên đăng nhập | Mật khẩu | MSSV | Họ và tên | Vai trò / Ghi chú |
| :--- | :--- | :--- | :--- | :--- |
| **`sv01`** | `123456` | `SV001` | Nguyễn Văn A | Sinh viên (Lớp D21CQCN01-B) |
| **`sv02`** | `123456` | `SV002` | Trần Thị B | Sinh viên (Lớp D21CQCN02-B) |
| **`sv03`** | `123456` | `SV003` | Lê Văn C | Sinh viên (Lớp D21CQCN01-B) |
| **`sv_locked`** | `123456` | `SV_LOCKED` | Sinh Viên Bị Khóa | Tài khoản đã bị vô hiệu hóa (`is_active = FALSE`) |
| **`admin`** | `admin123` | `ADMIN01` | Quản Trị Viên Hệ Thống | Quản trị viên (`ADMIN`) |

*(Toàn bộ mật khẩu trong `seed.sql` đã được mã hóa bảo mật bằng thuật toán BCrypt Cost 12).*

---

## 5. HƯỚNG DẪN THIẾT LẬP & BIÊN DỊCH

### Yêu cầu môi trường:
* **JDK 17 trở lên** (`java -version`).
* **Apache Maven 3.8+** (`mvn -version`).
* **PostgreSQL 14+** chạy cổng 5432 trên máy chủ.

### Bước 1: Khởi tạo hoặc Nạp lại Cơ sở dữ liệu PostgreSQL
Mở Terminal tại thư mục gốc dự án (`GiuaKyM-main`).

**Nếu cài đặt mới lần đầu** (tạo database `course_registration`):
```bash
sudo systemctl start postgresql
sudo -u postgres psql -c "CREATE DATABASE course_registration;"
```

**Nạp (hoặc nạp lại từ đầu) cấu trúc bảng & dữ liệu mẫu PostgreSQL** *(lưu ý `schema.sql` sẽ `DROP` và tạo lại toàn bộ 5 bảng: `users`, `courses`, `enrollments`, `session_logs`, `system_settings`)*:
```bash
# Cách 1: Kết nối qua TCP localhost với user postgres (mật khẩu 123456)
PGPASSWORD=123456 psql -h localhost -U postgres -d course_registration -f database/schema.sql
PGPASSWORD=123456 psql -h localhost -U postgres -d course_registration -f database/seed.sql
PGPASSWORD=123456 psql -h localhost -U postgres -d course_registration -f database/test-data.sql

# Hoặc Cách 2: Chạy bằng tài khoản hệ thống postgres (Linux)
# sudo -u postgres psql -d course_registration -f database/schema.sql
# sudo -u postgres psql -d course_registration -f database/seed.sql
# sudo -u postgres psql -d course_registration -f database/test-data.sql
```

> **Cách kiểm tra CSDL sau khi nạp:**
> ```bash
> PGPASSWORD=123456 psql -h localhost -U postgres -d course_registration -c "\dt" -c "SELECT setting_key, setting_value FROM system_settings;"
> ```
> Kết quả phải thấy đủ 5 bảng (`users`, `courses`, `enrollments`, `session_logs`, `system_settings`) và `registration_open = true`.

### Bước 2: Cấu hình thông số kết nối
* **Server**: Kiểm tra file `server/src/main/resources/application.properties`:
  ```properties
  db.url=jdbc:postgresql://localhost:5432/course_registration
  db.username=postgres
  db.password=123456
  server.port=9999
  server.max-clients=100

  # Java RMI (mặc định tự gán: TCP 9991 -> RMI 1099, TCP 9992 -> RMI 1100)
  rmi.enabled=true

  # Tùy chọn TLS/SSL & chống spam request
  server.tls.enabled=false
  server.rate-limit.max-requests=60
  server.rate-limit.window-ms=10000
  ```
* **Client**: File `client/src/main/resources/application.properties` (chỉ chứa cấu hình mạng, tuyệt đối không chứa mật khẩu CSDL):
  ```properties
  server.host=127.0.0.1
  server.port=9999
  client.tls.enabled=false
  rmi.port=1099
  ```

*(Tùy chọn) Nếu muốn bật **TLS/SSL** để thử nghiệm mã hóa Socket, tạo keystore tự ký bằng JDK `keytool`:*
```bash
keytool -genkeypair -alias server-tls -keyalg RSA -keysize 2048 -storetype PKCS12 \
  -keystore server-keystore.p12 -validity 365 -storepass changeit -dname "CN=localhost"
```
Sau đó cấu hình `server.tls.enabled=true`, `server.tls.keystore-path=server-keystore.p12`, `server.tls.keystore-password=changeit` (hoặc truyền `--tls=true`) và tích chọn **Mã hóa TLS/SSL Socket** trên `LoginFrame`.

### Bước 3: Biên dịch, Chạy kiểm thử và Đóng gói
Tại thư mục gốc dự án:
```bash
mvn clean install
```
*(Dùng `mvn clean install` để biên dịch toàn bộ 3 module, chạy bộ kiểm thử JUnit 5 và cài đặt module `common` mới nhất vào `~/.m2/repository`, giúp các lệnh `mvn -pl server exec:java` và `mvn -pl client exec:java` nạp đúng phiên bản mới. Nếu chỉ muốn chạy test nhanh: `mvn test`, hoặc theo module: `mvn -pl server -am test` — lưu ý các bài test có kết nối DB như `ConcurrencyRaceConditionTest` yêu cầu PostgreSQL đã khởi tạo sẵn).*

*(Tùy chọn) Để đóng gói bộ **shaded JAR** (`server-all.jar`, `client-all.jar`) kèm script khởi chạy Linux/Windows vào thư mục `dist/` để chạy trực tiếp bằng `java -jar` mà không cần Maven trên máy đích:*
```bash
./package-dist.sh
```

---

## 6. HƯỚNG DẪN CHẠY THỬ NGHIỆM

Bạn có thể chạy thử nghiệm theo 2 mô hình bên dưới:

---

### Mô Hình A: Chạy Cụm 2 Server Cân Bằng Tải (Dual-Server Cluster) ⭐ *(Khuyên dùng)*

Mở **4 cửa sổ Terminal riêng biệt** tại thư mục gốc:

#### 1. Terminal 1: Khởi động Server Node 1 (Cổng 9991)
```bash
mvn -pl server exec:java -Dexec.args="--port=9991 --node=SERVER_NODE_1"
```
*(Hoặc thêm cờ `--cli` nếu muốn chạy chế độ Terminal không bật GUI Dashboard).*

#### 2. Terminal 2: Khởi động Server Node 2 (Cổng 9992)
```bash
mvn -pl server exec:java -Dexec.args="--port=9992 --node=SERVER_NODE_2"
```

> 🔔 **Kiểm tra trạng thái:** Cả 2 Server khởi động sẽ in log thông báo:  
> `[SERVER_NODE_1] Successfully listening on PostgreSQL channels 'course_channel', 'announcement_channel', 'session_control_channel'. Real-time cluster sync ACTIVE.`  
> `Java RMI Registry active on port 1099 (Bound: ClusterNodeRemoteService, AdminRemoteService)`  
> *(Và tương ứng `SERVER_NODE_2` trên TCP `9992` / RMI `1100`).*

#### 3. Terminal 3: Khởi động Client A (Kết nối vào Node 1)
```bash
mvn -pl client exec:java
```
- Tên đăng nhập: `sv01` / Mật khẩu: `123456`.
- Cụm Máy Chủ: Chọn **Server Node 1 (Cổng 9991)** $\rightarrow$ Bấm **ĐĂNG NHẬP**.

#### 4. Terminal 4: Khởi động Client B (Kết nối vào Node 2)
```bash
mvn -pl client exec:java
```
- Tên đăng nhập: `sv02` / Mật khẩu: `123456`.
- Cụm Máy Chủ: Chọn **Server Node 2 (Cổng 9992)** $\rightarrow$ Bấm **ĐĂNG NHẬP**.

#### 5. (Tùy chọn) Mở Bảng Điều Khiển Quản Trị Từ Xa qua Java RMI
Có thể bấm nút **"Quản Trị Từ Xa (Java RMI)"** ngay trên màn hình đăng nhập, hoặc chạy độc lập:
```bash
mvn -pl client exec:java -Dexec.mainClass="com.course.client.RemoteAdminApplication" -Dexec.args="--host=127.0.0.1 --port=1099"
```

> 💡 **Khi chạy qua 2 máy LAN/Wi-Fi với Java RMI**, truyền thêm `--rmi-host=<IP_SERVER>` khi khởi động Server (ví dụ `--port=9991 --node=SERVER_NODE_1 --rmi-port=1099 --rmi-host=192.168.1.15 --peers=192.168.1.16:1100`) và mở thêm cổng RMI (`sudo ufw allow 1099/tcp`).

---

### Mô Hình B: Chạy 1 Server Đơn Lẻ (Single Node Legacy)

- **Chạy Server:**
  ```bash
  mvn -pl server exec:java
  ```
  *(Server lắng nghe trên cổng mặc định `9999`).*
- **Chạy Client:**
  ```bash
  mvn -pl client exec:java
  ```
  *(Tại màn hình đăng nhập, chọn mục "Mặc định (Cổng 9999)").*

---

## 7. CÁC KỊCH BẢN DEMO ĐỒ ÁN (LIVE DEMO CHECKLIST)

### Kịch bản 1: Đồng bộ Real-Time giữa 2 Server (PostgreSQL LISTEN / NOTIFY)
1. Đặt 2 cửa sổ **Client A** (nối Node 1) và **Client B** (nối Node 2) cạnh nhau trên màn hình.
2. Tại Client A, tìm môn `INT104_01` (45 slot), bấm **[ĐĂNG KÝ HỌC PHẦN]**.
3. **Hiện tượng quan sát được**: Tại màn hình Client B (dù đang nối vào một Server khác hoàn toàn), số slot còn lại của môn `INT104_01` **tự động nhảy về 44 ngay trong tích tắc** mà không cần người dùng bấm làm mới.

### Kịch bản 2: Khóa Tranh Chấp Slot Cuối Cùng Phân Tán (Distributed Race Condition)
1. Chọn môn học `COURSE_RACE_01` (trong database thiết lập chỉ còn đúng **1 slot duy nhất**).
2. Cho cả Client A (Node 1) và Client B (Node 2) cùng bấm nút Đăng ký tại cùng thời điểm.
3. **Kết quả**:
   - Nhờ câu lệnh `SELECT ... FOR UPDATE` trong transaction PostgreSQL, chỉ duy nhất 1 Client thành công.
   - Client còn lại lập tức nhận thông báo từ chối: `Lớp học phần đã hết chỗ đăng ký`.
   - Số slot còn lại tại Database và 2 Server chốt chính xác ở mức `0` (không bao giờ xảy ra tình trạng âm slot).

### Kịch bản 3: Tự Động Chuyển Vùng Chịu Lỗi (Auto Failover)
1. Nhấn `Ctrl + C` tại Terminal của **Server Node 1** để giả lập sự cố sập máy chủ 1.
2. Mở một Client mới, tại ô Cụm Máy Chủ chọn: **`Tự động (Auto Failover: 9991 -> 9992)`**.
3. Nhập tài khoản và bấm **ĐĂNG NHẬP**.
4. **Hiện tượng quan sát được**: Client nhận thấy Node 1 không phản hồi, tự động chuyển vùng sang Node 2 (9992) và đăng nhập thành công mượt mà.

### Kịch bản 4: Nghiệp Vụ Xung Đột & Ràng Buộc Đăng Ký
1. **Trùng lịch học (`SCHEDULE_CONFLICT`)**: Đã đăng ký môn `INT101_01` (Thứ 2, tiết 1-3). Tiếp tục đăng ký `INT102_01` (Thứ 2, tiết 2-4) $\rightarrow$ Server từ chối và báo chi tiết trùng tiết 2-3.
2. **Trùng môn học (`DUPLICATE_SUBJECT`)**: Đã đăng ký `INT101_01` (Lập trình mạng ca 1). Thử đăng ký lớp `INT101_02` (Lập trình mạng ca 2) $\rightarrow$ Server từ chối vì đã đăng ký môn này trước đó.
3. **Đăng nhập một phiên (`Single-Session Policy`)**: Đang đăng nhập `sv01` trên Client A, mở Client khác cố tình nhập `sv01` $\rightarrow$ Server từ chối cho phép đăng nhập trùng lặp.

### Kịch bản 5: Quản Trị Viên Giám Sát & Điều Khiển
1. Mở Admin Dashboard trên Server Node 1: Quan sát thấy bảng Online Clients cập nhật số lượng kết nối trực tiếp.
2. Bấm chọn một Client $\rightarrow$ nhấn **[KICK CLIENT ĐÃ CHỌN]**: Client tương ứng lập tức bị đóng phiên và đẩy về màn hình đăng nhập.
3. Nhập mã tài khoản $\rightarrow$ nhấn **[KHÓA TÀI KHOẢN (BLOCK)]**: Sinh viên bị ngắt kết nối ngay lập tức và tài khoản chuyển sang trạng thái bị vô hiệu hóa.

### Kịch bản 6: Xuất Thời Khóa Biểu Ra Excel (.xlsx)
1. Tại Client sinh viên, chuyển sang tab **"Học Phần Đã Đăng Ký"**.
2. Nhấn nút **[Xuất Thời Khóa Biểu Ra Excel]** và chọn nơi lưu file.
3. Mở file `.xlsx` kiểm tra kết quả: Gồm 2 sheet được định dạng chuyên nghiệp (Sheet 1: Ma trận Thời khóa biểu 10 tiết $\times$ 7 ngày có kẻ ô, tô màu; Sheet 2: Danh sách chi tiết các môn học và số tín chỉ).

### Kịch bản 7: Quản Trị Từ Xa & Đồng Bộ Xuyên Node qua Java RMI (`PA1`)
1. Từ `LoginFrame` bấm **[Quản Trị Từ Xa (Java RMI)]** (hoặc chạy `RemoteAdminApplication`), nhập Host `127.0.0.1`, Port `1099`, tài khoản `admin` / `admin123` $\rightarrow$ **[Kết Nối RMI]**.
2. Quan sát tab **Cụm Server & Phiên Online** hiển thị thẻ sức khỏe của cả `SERVER_NODE_1` và `SERVER_NODE_2` cùng danh sách sinh viên online toàn cụm; thử **Kick Client** một sinh viên đang nối ở Node 2 từ Node 1.
3. Thử đăng nhập trùng tài khoản `sv01` ở Node 2 khi `sv01` đang online tại Node 1 $\rightarrow$ bị từ chối nhờ kiểm tra RMI xuyên Node.

### Kịch bản 8: Đóng/Mở Đợt Đăng Ký, Lọc Nhanh & Live Auto Failover
1. Trên Admin Dashboard hoặc Remote Admin RMI, bấm **[Đợt ĐK: ĐANG MỞ]** để chuyển sang **ĐÃ ĐÓNG** $\rightarrow$ toàn bộ Client tự động cập nhật badge `Đợt ĐK: ĐÃ ĐÓNG (Chỉ xem)` và từ chối đăng ký/hủy mới (`REGISTRATION_CLOSED`).
2. Trên tab **Đăng Ký Học Phần**, bật bộ lọc **Chỉ lớp còn chỗ** / **Không trùng lịch TKB** và quan sát cột **Trạng thái** (`Đã ĐK`, `Trùng môn`, `Trùng lịch`, `Có thể ĐK`).
3. Chọn chế độ **Auto Failover** lúc đăng nhập; khi đang ở màn hình chính mà Node 1 tắt đột ngột, Client tự động chuyển vùng sang Node 2 mà không phải đăng nhập lại thủ công.

### Kịch bản 9: Kiểm soát Tín chỉ (12–24 TC), Đổi mật khẩu & Bảo vệ Rate Limit
1. Khi sinh viên đăng ký vượt quá **24 tín chỉ** trong học kỳ, cả phía Client (`CoursePanel`) và Server (`EnrollmentService`) đều từ chối với thông báo giới hạn tín chỉ (`CREDIT_LIMIT_EXCEEDED`); dưới **12 tín chỉ**, thanh tiến độ trên header và khi xuất Excel sẽ hiển thị cảnh báo chưa đạt mức tối thiểu.
2. Trên `MainFrame`, sinh viên bấm **[Đổi mật khẩu]** $\rightarrow$ Server xác thực mật khẩu cũ và băm mật khẩu mới bằng BCrypt Cost 12.
3. Trên mỗi kết nối TCP, `ClientHandler` giới hạn tối đa **60 request / 10 giây** (mặc định, miễn trừ `PING`) và frame tối đa **64 KB**, trả về `RATE_LIMIT_EXCEEDED` hoặc `INVALID_REQUEST` nếu vi phạm.

---

## 8. LƯU Ý KHI CHẠY TRÊN 2 MÁY THỰC TẾ (MÁY UBUNTU SERVER & MÁY WINDOWS CLIENT)

Nếu bạn chạy Server trên 1 máy (Ubuntu) và Client trên 1 máy khác (Windows) qua mạng Wi-Fi / LAN:

1. **Lấy địa chỉ IP máy Server (Ubuntu):**
   ```bash
   hostname -I
   ```
   *(Ví dụ IP nhận được: `192.168.1.15`).*
2. **Mở cổng Firewall trên máy Ubuntu Server (bao gồm cả cổng TCP & RMI):**
   ```bash
   sudo ufw allow 9991/tcp
   sudo ufw allow 9992/tcp
   sudo ufw allow 1099/tcp
   sudo ufw allow 1100/tcp
   ```
3. **Khởi động Server với `--rmi-host` để RMI trả về đúng IP LAN:**
   ```bash
   mvn -pl server exec:java -Dexec.args="--port=9991 --node=SERVER_NODE_1 --rmi-port=1099 --rmi-host=192.168.1.15"
   ```
4. **Trên máy Client (Windows):**
   - Bạn có thể nhập trực tiếp IP `192.168.1.15` vào ô **Địa chỉ Server (Host / IP)** ngay trên màn hình đăng nhập `LoginFrame` (hoặc đặt mặc định trong `client/src/main/resources/application.properties`).
5. **Lưu ý về Wi-Fi trường học / công cộng (AP Isolation):**
   - Một số router Wi-Fi trường học bật tính năng cách ly thiết bị (*Client Isolation*), khiến 2 laptop không ping thấy nhau.
   - **Khắc phục:** Hãy bật **Điểm phát sóng di động (Mobile Hotspot từ điện thoại)**, cho cả máy Ubuntu và máy Windows cùng kết nối vào mạng Wi-Fi đó để kiểm thử thông suốt 100%.

---

## 9. TÀI LIỆU KÈM THEO TRONG DỰ ÁN

* [Đặc tả Kiến trúc Hệ thống Phân tán](docs/architecture.md)
* [Đặc tả Giao thức JSON TCP Socket](docs/protocol.md)
* [Từ điển Dữ liệu CSDL PostgreSQL](docs/database.md)
* [Quy trình Kiểm thử Chi tiết](docs/test-scenarios.md)
* Hình minh họa sơ đồ mạng: [Giao thức TCP 7 tầng](docs/images/hinh-giao-thuc-tcp-7-tang.jpg) | [Mô hình hình sao Client–Server](docs/images/hinh-mo-hinh-hinh-sao-client-server.jpg)
