# KIẾN TRÚC HỆ THỐNG ĐĂNG KÝ HỌC PHẦN CLIENT–SERVER PHÂN TÁN

## 1. TỔNG QUAN KIẾN TRÚC

Hệ thống được thiết kế theo mô hình **Client–Server phân tán Hybrid (PA1)** trên nền Java 17 Core (TCP Socket JSON + tùy chọn TLS/SSL, Java RMI cho Remote Admin & Cluster RPC, Multi-threading, PostgreSQL JDBC + HikariCP, PostgreSQL `LISTEN`/`NOTIFY`, Swing FlatLaf, Jackson JSON, Apache POI), **không sử dụng Spring Boot, Hibernate hay JPA**.

* **TCP Socket (tùy chọn TLS/SSL)**: Phục vụ toàn bộ luồng tương tác của sinh viên (đăng nhập, đổi mật khẩu, tra cứu/tìm kiếm/đăng ký/hủy học phần, kiểm tra trạng thái đợt đăng ký) và Server Push thời gian thực (`COURSE_UPDATED`, `ANNOUNCEMENT_PUSH`, `REGISTRATION_STATUS_CHANGED`, `FORCE_LOGOUT`).
* **Java RMI (`java.rmi`)**:
  - `ClusterNodeRemoteService` (mặc định port `1099` cho `9991`, `1100` cho `9992`, hoặc `serverPort + 1000`): Giao tiếp nội bộ giữa các Server Node để kiểm tra Single-Session xuyên cụm, thu thập danh sách phiên/trạng thái toàn cụm và Kick client từ xa.
  - `AdminRemoteService`: Giao diện `RemoteAdminFrame` (`RemoteAdminApplication`) kết nối trực tiếp tới Server qua RMI (xác thực bằng token TTL 2 giờ, không chứa JDBC) để giám sát cụm, quản trị học phần (CRUD), khóa/mở tài khoản, đóng/mở đợt đăng ký và phát thông báo toàn cụm.
* **PostgreSQL `LISTEN` / `NOTIFY`**: Đồng bộ trạng thái tức thời giữa các Server Node trên 3 kênh `course_channel`, `announcement_channel` và `session_control_channel`.

```text
                         ┌─────────────────────────────────────────┐
                         │           PostgreSQL Database           │
                         │               (Port 5432)               │
                         │  users | courses | enrollments          │
                         │  session_logs | system_settings         │
                         │  LISTEN/NOTIFY (3 channels)             │
                         └──────────▲──────────────────▲───────────┘
                                    │ JDBC (HikariCP)  │ LISTEN / pg_notify
                                    │ FOR UPDATE       │ (3 channels)
                   ┌────────────────┴──────────────────┴────────────────┐
                   │                    SERVER NODE                     │
                   │  TcpServer (Port 9999 / 9991 / 9992, Plain/TLS)    │
                   │  ClientThreadPool (maxClients=100) + Heartbeat     │
                   │  ClientHandler (Frame <= 64KB, Rate Limit 60/10s)  │
                   │  ProtocolHandler (Auth & Role: STUDENT / ADMIN)    │
                   │  SessionManager / ClientSession                    │
                   │  AuthService | CourseService | EnrollmentService   │
                   │  BroadcastService | AdminService                   │
                   │  PostgresNotificationListener                      │
                   │  RmiServerManager (1099/1100) <──> ClusterPeerClient│
                   │  AdminDashboardFrame (Swing 5 tabs)                │
                   └────────┬─────────────────┬──────────────────▲──────┘
                            │                 │                  │
                      TCP / TLS Socket  TCP / TLS Socket    Java RMI (RPC)
                      JSON + \n         JSON + \n           AdminRemoteService
                            │                 │                  │
               ┌────────────▼─┐         ┌─────▼────────┐  ┌──────┴────────────┐
               │   CLIENT A   │         │   CLIENT B   │  │ RemoteAdminFrame  │
               │ Swing GUI    │         │ Swing GUI    │  │ (RemoteAdminApp)  │
               │ AutoFailover │         │ AutoFailover │  │ Không dùng JDBC   │
               └──────────────┘         └──────────────┘  └───────────────────┘
```

*(Ở chế độ cụm 2 node, `SERVER_NODE_1` (TCP `9991`, RMI `1099`) và `SERVER_NODE_2` (TCP `9992`, RMI `1100`) cùng kết nối một PostgreSQL, đồng bộ push qua `PostgresNotificationListener` và gọi RPC ngang hàng qua `ClusterPeerClient` $\leftrightarrow$ `ClusterNodeRemoteService`.)*

---

## 2. NGUYÊN TẮC CỐT LÕI (SOURCE OF TRUTH & BẢO MẬT)

* **Server là Single Source of Truth**:
  - Quyết định tính hợp lệ của mọi yêu cầu đăng ký/hủy học phần (trạng thái đợt đăng ký `registration_open`, giới hạn tối đa `24` tín chỉ, trùng mã môn, trùng lịch học, số slot còn lại).
  - Quản lý số slot còn lại (`remaining_slots`) và khóa dòng bản ghi tại PostgreSQL.
  - Quyết định xác thực BCrypt (Cost 12), phân quyền (`STUDENT` / `ADMIN`), và chính sách một phiên duy nhất (`Single-Session Policy`) cả cục bộ lẫn xuyên cụm qua Java RMI.
  - Duy nhất Server được phép kết nối CSDL PostgreSQL qua `DatabaseManager` (HikariCP) và `PreparedStatement`.
* **Client & Remote Admin chỉ là Presentation & Request**:
  - `client` (`MainFrame`, `RemoteAdminFrame`) tuyệt đối không chứa thông tin cấu hình hay driver JDBC PostgreSQL.
  - Không tự quyết định trừ slot hoặc ghi nhận đăng ký cục bộ; các bộ lọc/cảnh báo tín chỉ trên `CoursePanel` chỉ mang tính hỗ trợ UX trước khi Server xác nhận cuối cùng.
  - Luồng sinh viên giao tiếp với Server 100% qua TCP/TLS Socket theo giao thức JSON framing `\n`; luồng quản trị từ xa giao tiếp qua Java RMI có token xác thực (`AdminRemoteServiceImpl`, TTL 2 giờ).
* **Bảo vệ tầng truyền tải**:
  - Hỗ trợ tùy chọn mã hóa kênh truyền **TLS/SSL** (`TlsUtil` / `SSLSocket` / `SSLServerSocket`).
  - Giới hạn độ dài mỗi khung JSON tối đa `65536` ký tự/bytes (`AppConstants.MAX_FRAME_BYTES`) trong `ClientHandler.readBoundedLine`.
  - Giới hạn tần suất theo kết nối dạng cửa sổ trượt (`rateLimitMaxRequests = 60` trong `rateLimitWindowMs = 10000` ms, miễn trừ gói tin heartbeat `PING`), trả mã lỗi `RATE_LIMIT_EXCEEDED` nếu vượt ngưỡng.

---

## 3. PHÂN TẦNG VÀ DÒNG CHẢY DỮ LIỆU

### 3.1. Luồng TCP/TLS Socket (Sinh viên)
```text
[ Client Swing UI (LoginFrame / MainFrame / CoursePanel / MyEnrollmentsPanel) ]
        ↓ (SwingWorker / Background Thread — không chặn Swing EDT)
[ ClientService (hỗ trợ Auto Failover 9991 <-> 9992) ]
        ↓
[ ClientSocketManager (Plain Socket hoặc SSLSocket + Dedicated Reader Thread) ]
        ↓ (UTF-8 JSON + \n, giới hạn <= 64 KB)
[ TcpServer -> ClientHandler (readBoundedLine + Sliding-Window Rate Limiter) ]
        ↓
[ ProtocolHandler (PING -> LOGIN -> Session & Role Check) ]
        ↓
[ Server Services (AuthService / CourseService / EnrollmentService / AdminService) ]
        ↓ (ACID Transactions, FOR UPDATE trên users & courses, PreparedStatement)
[ Repositories (User, Course, Enrollment, SessionLog, Settings) -> DatabaseManager (HikariCP) ]
        ↓
[ PostgreSQL Database ]
```

### 3.2. Luồng Đồng bộ Cụm & Đẩy Sự kiện Thời gian thực
```text
[ EnrollmentService / AdminService ]
        ├──(1. JDBC pg_notify)──> [ PostgreSQL Channels: course / announcement / session_control ]
        │                                 │
        │                                 ▼ (LISTEN trên mọi Server Node)
        │                         [ PostgresNotificationListener ]
        │                                 │
        │                                 ├──> [ BroadcastService -> SessionManager.broadcast() ]
        │                                 │            └──> Push COURSE_UPDATED / ANNOUNCEMENT_PUSH / REGISTRATION_STATUS_CHANGED
        │                                 └──> [ SessionManager.kickSession() ] (nếu KICK/BLOCK xuyên node)
        │
        └──(2. Java RMI RPC)────> [ ClusterPeerClient (timeout 2.5s) ] ──> [ ClusterNodeRemoteService (Node khác) ]
                                  (kiểm tra Single-Session, lấy DS phiên/trạng thái, Kick xuyên node)
```

---

## 4. MÔ HÌNH ĐA LUỒNG (MULTI-THREADING)

### 4.1. Phía Server
1. **Accept Loop Thread (`TcpServer-AcceptLoop`)**: Chạy vòng lặp `serverSocket.accept()` liên tục đón nhận các kết nối mới, từ chối nếu đạt ngưỡng `maxClients` (mặc định 100).
2. **Client Thread Pool (`ExecutorService`)**: `Executors.newFixedThreadPool(maxClients)`. Mỗi socket kết nối được giao cho một thể hiện `ClientHandler` độc lập.
3. **Heartbeat Watchdog (`ScheduledExecutorService`)**: Định kỳ 10 giây kiểm tra tất cả phiên đang online; các phiên quá `heartbeatTimeoutMs` (mặc định 30.000 ms) không gửi `PING` sẽ bị đóng socket và ghi nhận trạng thái `DISCONNECTED`.
4. **PostgreSQL Notification Listener (`Postgres-NotificationListenerThread`)**: Luồng daemon giữ kết nối riêng tới PostgreSQL để lắng nghe thông báo từ 3 kênh (`getNotifications(500)`), tự kết nối lại sau 3 giây nếu mất kết nối DB.
5. **Java RMI Runtime (`RmiServerManager`)**: Quản lý Registry và phục vụ các lời gọi từ xa cho `ClusterNodeRemoteService` và `AdminRemoteService`.

### 4.2. Phía Client
1. **Swing Event Dispatch Thread (EDT)**: Chỉ xử lý vẽ giao diện và phản hồi tương tác người dùng. **Tuyệt đối không thực hiện Socket I/O trên EDT**.
2. **Background Request Threads (`SwingWorker` / `CompletableFuture`)**: Thực hiện kết nối, gửi request qua mạng, xuất Excel (`ScheduleExcelExporter`) và chạy **Auto Failover** chuyển cổng dự phòng khi mất kết nối giữa phiên.
3. **Dedicated Reader Thread (`Client-DedicatedReaderThread`)**: Một luồng daemon chuyên biệt liên tục đọc từng dòng `\n` từ socket:
   - Nếu thông điệp chứa `requestId` khớp trong `pendingRequests`: Hoàn tất `CompletableFuture<Response>` tương ứng.
   - Nếu là **Server Push**:
     - `COURSE_UPDATED`: Cập nhật trực tiếp số slot trên `JTable` (`CoursePanel`) qua `SwingUtilities.invokeLater`.
     - `ANNOUNCEMENT_PUSH`: Hiển thị banner (và popup nếu mức `URGENT`) trên `MainFrame`.
     - `REGISTRATION_STATUS_CHANGED`: Cập nhật badge trạng thái đóng/mở đợt đăng ký trên `MainFrame`.
     - `FORCE_LOGOUT`: Ngắt kết nối, hiển thị hộp thoại cảnh báo và đưa sinh viên về lại `LoginFrame`.
   - Nếu mất kết nối bất ngờ và `autoFailoverMode` đang bật (`9991` $\leftrightarrow$ `9992`): `MainFrame.onDisconnected` tự động kết nối và đăng nhập lại sang node dự phòng bằng thông tin giữ tạm trong RAM của `ClientService`.
4. **Heartbeat Sender (`ScheduledExecutorService`)**: Gửi gói tin `PING` định kỳ theo `client.ping.interval-ms` (mặc định 10.000 ms).

---

## 5. XỬ LÝ CONCURRENCY, RACE CONDITION & RÀNG BUỘC GIAO DỊCH

Khi nhiều sinh viên cùng đăng ký 1 lớp học phần chỉ còn **1 slot duy nhất** (`remaining_slots = 1`) — kể cả trên cùng 1 node hay khác node trong cụm — hoặc khi 1 sinh viên gửi đồng thời nhiều request đăng ký từ cùng tài khoản, hệ thống đảm bảo tính nhất quán tuyệt đối trong `EnrollmentService.registerCourse`:

### Cơ chế kỹ thuật:
1. **Kiểm tra trạng thái đợt đăng ký**: Kiểm tra `settingsRepository.isRegistrationOpen()`; nếu đang đóng, từ chối ngay với `REGISTRATION_CLOSED`.
2. **Mở giao dịch ACID trên 1 Connection duy nhất**: `conn.setAutoCommit(false)`.
3. **Khóa dòng sinh viên (`users`)**:
   ```sql
   SELECT student_id, email, username, password, full_name, class_name, role, is_active, created_at
   FROM users
   WHERE student_id = ?
   FOR UPDATE;
   ```
   Tuần tự hóa các yêu cầu đăng ký đồng thời của chính sinh viên đó và xác thực tài khoản còn `is_active = TRUE`.
4. **Khóa dòng lớp học phần (`courses`)**:
   ```sql
   SELECT course_id, subject_code, course_name, lecturer_name,
          day_of_week, start_period, end_period, room, max_slots, remaining_slots, credits, created_at
   FROM courses
   WHERE course_id = ?
   FOR UPDATE;
   ```
5. **Kiểm tra tuần tự các ràng buộc nghiệp vụ**:
   - Đã đăng ký chính lớp này chưa (`ALREADY_ENROLLED`).
   - Đã đăng ký lớp khác cùng `subject_code` chưa (`DUPLICATE_SUBJECT`).
   - Trùng lịch học (`Course.conflictsWith`: cùng `dayOfWeek` và giao khoảng tiết) (`SCHEDULE_CONFLICT`).
   - Tổng tín chỉ vượt quá `AppConstants.MAX_CREDITS` (24 tín chỉ) (`CREDIT_LIMIT_EXCEEDED`).
   - Còn chỗ trống `remaining_slots > 0` (`COURSE_FULL`).
6. **Cập nhật và phát thông báo trong cùng Transaction**:
   - Giảm `remaining_slots = remaining_slots - 1` và `INSERT INTO enrollments(student_id, course_id)`.
   - Gọi `SELECT pg_notify('course_channel', payload)` trước khi `conn.commit()`.
   - Nếu có bất kỳ ngoại lệ `CourseRegistrationException` hoặc `SQLException` nào, thực hiện `conn.rollback()` và trả mã lỗi tương ứng.
   - Luồng đến sau khi nhận được khóa dòng sẽ đọc dữ liệu mới nhất với `remaining_slots = 0`, bị ném `CourseFullException` và nhận `COURSE_FULL`.
7. **Bất biến CSDL được bảo toàn**:
   $$0 \le remaining\_slots \le max\_slots$$

---

## 6. SƠ ĐỒ TRÌNH TỰ (SEQUENCE DIAGRAMS)

### 6.1. Đăng ký học phần liên Node & Real-time Broadcast (`pg_notify`)

```mermaid
sequenceDiagram
    autonumber
    actor StudentA as Client A (Node 1)
    actor StudentB as Client B (Node 2)
    participant Node1 as Server Node 1 (EnrollmentService)
    participant DB as PostgreSQL (Single Source of Truth)
    participant PGListen as PostgresNotificationListener (Node 1 & 2)

    StudentA->>Node1: REGISTER_COURSE (REQ-01, INT101_01)
    Node1->>DB: BEGIN (setAutoCommit = false)
    Node1->>DB: SELECT ... FROM users WHERE student_id = 'SV001' FOR UPDATE
    Node1->>DB: SELECT ... FROM courses WHERE course_id = 'INT101_01' FOR UPDATE
    DB-->>Node1: User active + Course data (remaining_slots = 1)
    Node1->>Node1: Check enrolled, subject, schedule, credits <= 24, slots > 0 (OK)
    Node1->>DB: UPDATE courses SET remaining_slots = 0
    Node1->>DB: INSERT INTO enrollments(student_id, course_id)
    Node1->>DB: SELECT pg_notify('course_channel', payload)
    Node1->>DB: COMMIT
    Node1-->>StudentA: REGISTER_COURSE_RESPONSE (success: true, remainingSlots: 0)
    Note over DB, StudentB: PostgreSQL NOTIFY đẩy sự kiện tới mọi Server Node
    DB--)PGListen: Notification on course_channel
    PGListen-)StudentA: PUSH: COURSE_UPDATED (INT101_01, 0)
    PGListen-)StudentB: PUSH: COURSE_UPDATED (INT101_01, 0)
```

### 6.2. Kiểm tra Single-Session & Kick Client xuyên Node qua Java RMI

```mermaid
sequenceDiagram
    autonumber
    actor Admin as Admin (Dashboard / RemoteAdminFrame)
    participant Node1 as Server Node 1 (AdminService / ClusterPeerClient)
    participant Node2 as Server Node 2 (ClusterNodeRemoteService)
    participant Sess2 as SessionManager (Node 2)
    actor Student as Client (SV001 trên Node 2)

    Admin->>Node1: Kick Client (SV001)
    Node1->>Node1: sessionManager.kickSession("SV001") -> false (không có ở Node 1)
    Node1->>Node2: RMI: kickLocalSession("SV001", reason)
    Node2->>Sess2: kickSession("SV001", reason)
    Sess2-)Student: TCP PUSH: FORCE_LOGOUT ("Bạn đã bị quản trị viên ngắt kết nối.")
    Sess2->>Sess2: Close Socket, set status = KICKED, update session_logs
    Student->>Student: Hiển thị thông báo, xóa ClientState, mở lại LoginFrame
    Node2-->>Node1: true
    Node1-->>Admin: Kick thành công toàn cụm
```

### 6.3. Quản trị Từ xa qua Java RMI (`RemoteAdminFrame`)

```mermaid
sequenceDiagram
    autonumber
    actor Admin as RemoteAdminFrame
    participant RMI as AdminRemoteServiceImpl (Node 1)
    participant AdminSvc as AdminService
    participant DB as PostgreSQL
    participant Broadcast as PG NOTIFY -> All Nodes

    Admin->>RMI: authenticateAdmin("admin", "admin123")
    RMI->>DB: Verify BCrypt & Role.ADMIN
    RMI-->>Admin: Admin Session Token (TTL 2 giờ)
    Admin->>RMI: setRegistrationOpen(token, false) / broadcastAnnouncement(token, dto)
    RMI->>RMI: requireValidToken(token)
    RMI->>AdminSvc: Thực thi nghiệp vụ & lưu CSDL
    AdminSvc->>DB: UPDATE system_settings / SELECT pg_notify(...)
    DB--)Broadcast: Đẩy sự kiện tới các Node đang LISTEN
    Broadcast-)AdminSvc: Push REGISTRATION_STATUS_CHANGED / ANNOUNCEMENT_PUSH tới tất cả Client
    RMI-->>Admin: OperationResultDto (success: true)
```
