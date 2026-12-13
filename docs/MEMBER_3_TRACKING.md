# Nhật ký triển khai M3 — Sinh trắc, chấm công, hiện diện và tiền lương

## Nghiệm thu kỹ thuật M3 ngày 13/12/2026 sau lượt 99 ca

| Hạng mục | Kết quả, phạm vi và giới hạn |
| --- | --- |
| Backend | Người dùng duyệt chạy lại toàn bộ. `mvn -o --batch-mode --no-transfer-progress verify` trên Java 17 và PostgreSQL 16.11 riêng đạt **105/105 ca** trong 22 lớp, không bỏ qua. Có 39 ca PostgreSQL thuộc 4 lớp, 6 ArchUnit, 5 stub và 1 ca xuất OpenAPI. JAR có 73 thư viện, không đóng gói Springdoc, Swagger hay Testcontainers. |
| Testcontainers | Đã nối cả 4 lớp với PostgreSQL 16 qua `mvn "-Dm3.testcontainers=true" "-Dtest=*PostgresTest" test`. Chế độ này dùng container riêng và không chuyển sang DB ngoài khi lỗi. Ca PayrollStoragePostgresTest dừng trước migration do không tìm thấy Docker. Máy không có Docker, Podman hay bản phân phối WSL. **Chưa nghiệm thu Testcontainers.** |
| Hợp đồng | Springdoc 2.6.0 trong phạm vi test xuất 21 endpoint. Spectral 6.15.0 không báo lỗi hoặc cảnh báo. oasdiff 1.43.0 so với mã nguồn `origin/Develop` cục bộ tại `a08e435` bằng cùng bộ xuất, giữ 14 endpoint Biometrics và Attendance, thêm 7 Payroll. Bản gốc chưa có controller Payroll thực. Không dùng stub làm chuẩn. Đây là so sánh cấu trúc API, không xác nhận tương thích nghiệp vụ với client thật. |
| Kiểm tra âm | Trên bản sao tạm, Spectral chặn tên đường dẫn sai, mất phản hồi lỗi mặc định và thiếu retryable. oasdiff chặn xóa heartbeat và đổi kiểu embedding. |
| CI | [Workflow M3](../.github/workflows/m3-backend.yml) giữ PostgreSQL service, thêm lượt Testcontainers độc lập, kiểm tra báo cáo, lint và so với SHA gốc của PR. actionlint 1.7.12 đạt. Hai bước đọc báo cáo đã thử trên kết quả PostgreSQL cục bộ. **Chưa chạy GitHub Actions trên PR.** |
| Quét lại | SpotBugs 4.10.5 trên 196 lớp M3 không có cảnh báo P2 trở lên, lỗi phân tích hoặc lớp thiếu. Trivy không phát hiện bí mật trong backend/src. Chưa giải quyết thay M2 các cảnh báo thư viện trong [bàn giao SCA](M2_BACKEND_SECURITY_HANDOFF.md). |

Bằng chứng cục bộ trong `backend/target` gồm `m3-verify.log`, `m3-testcontainers.log`, `m3-openapi.json`, `m3-base-a08e435/backend/target/m3-openapi.json`, `m3-spotbugs-gate.xml` và `m3-gate-secret.json`. Có thể mất khi dọn build. PostgreSQL tạm đã dừng.

## Kết quả sau xử lý SpotBugs M3 ngày 13/12/2026

**10 → 0 cảnh báo P2 trở lên.** SpotBugs 4.10.5 chạy với `-effort:max -medium` trên Biometrics, Attendance, Payroll và M3PayloadLimit. Báo cáo mới có đủ 194 lớp cũ cùng hai lớp mới Model và Dependencies. Không thiếu lớp, không lỗi phân tích, không tắt quy tắc hay thêm bộ lọc loại trừ. Mốc này thay thế kết quả SpotBugs trước đó trong nhật ký.

| Nhóm | Xử lý và điều kiện được giữ lại |
| --- | --- |
| 6 EI_EXPOSE_REP | Bảo vệ danh sách trả ra của FaceEvidence, Request, Snapshot, Cycle, Run và Policy. Giữ phân biệt null với danh sách rỗng khi xác nhận khoản điều chỉnh. Vector có tọa độ null vẫn đi qua bước kiểm tra dữ liệu sinh trắc. |
| 3 EI_EXPOSE_REP2 | Giới hạn thao tác JDBC qua các interface Spring, dùng cùng kết nối giao dịch cho khóa chấm công và xác thực các phụ thuộc trước khi tạo dịch vụ Payroll. Giữ nguyên đối tượng do Spring cấp và hợp đồng M2. |
| 1 CT_CONSTRUCTOR_THROW | Kiểm tra phiên bản và số chiều trong Model trước khi khởi tạo dịch vụ sinh trắc. Cấu hình sai vẫn bị từ chối. |

Maven ngoại tuyến chạy một lượt **99/99 ca đạt** trong 18 lớp kiểm thử M3 và ArchUnit trên Java 17, PostgreSQL 16.11 cục bộ. Không lỗi hay bỏ qua. M3SnapshotTest và BiometricsStatusTest bổ sung 5 ca. Trivy quét bí mật ngoại tuyến trên `backend/src` không phát hiện bí mật. Bằng chứng cục bộ trong `backend/target` gồm `m3-spotbugs.xml`, `m3-spotbugs-after.xml`, `m3-spotbugs-regression.log` và `m3-secret.json`. Các tệp này có thể mất khi dọn build.

Kết quả giới hạn ở phạm vi M3. Vẫn cần CI toàn dự án và tích hợp M1/M2. [46 cảnh báo thư viện M2](M2_BACKEND_SECURITY_HANDOFF.md) thuộc lượt SCA riêng.

## Rà soát cả ba module ngày 13/12/2026

Kết quả này cập nhật các mốc kiểm thử trước bên dưới. Trên Java 17 và PostgreSQL 16.11 cục bộ, 18 lớp kiểm thử M3 và kiến trúc có **94/94 ca đạt**, không bỏ qua. Tổng hợp theo từng lớp từ báo cáo Surefire mới nhất của các lượt `m3-review.log`, `m3-snapshot.log` và `m3-final.log` trong `backend/target`, không cộng trùng các lượt chạy lại. Lượt cuối chạy 50 ca. Không chạy lại toàn bộ backend ở mốc này.

| Phạm vi | Bằng chứng bổ sung |
| --- | --- |
| Biometrics FR002, BR001/002/006 | M3PostgresTest kiểm tra chữ ký, khóa thiết bị, mẫu thu trước khi được duyệt, sai mô hình hoặc số chiều. Hai yêu cầu thay mẫu đồng thời chỉ dùng được quyền duyệt một lần. M3SnapshotTest kiểm tra bảo toàn dữ liệu khi bên gọi sửa mảng và tập hợp. |
| Attendance 1.6, 2.24, 4.4, 4.8, 4.10 | CorrectionDeadlineTest kiểm tra đúng 48 giờ và lệch 1 ms hai phía. M3PostgresTest kiểm tra hai quyết định đồng thời, heartbeat đến muộn và gửi lại. Đơn ngoại lệ quá hạn đang chờ không tự chặn chốt. Sau khi khóa, duyệt đơn chuyển sang điều chỉnh và giữ nguyên 480 phút trong ca thử. Thiếu công hoặc đơn thông thường đang chờ vẫn được xét riêng. |
| Payroll 2.2–2.4, 3.1–3.5, 4.1–4.5 | PayrollEntitlementTest kiểm tra cộng các đoạn ở độ chính xác mili giây, biên 7 phút 30 giây và chuyển sang giờ đêm. Trong PayrollBatchPostgresTest, tám yêu cầu chốt khác khóa cho cùng 20 người chỉ tạo một đợt, 20 phiếu. AttendancePayloadLimitTest kiểm tra ngưỡng 65.536 và 65.537 byte, kể cả luồng không khai báo độ dài. |

Số đo một lượt cục bộ với dữ liệu thử, chưa dùng để kết luận SLA hay p95. 32 lượt check-in trên 8 luồng mất 116 ms và tạo một phiên. Truy vấn hiện diện với 200 cặp phân ca mất 12 ms. Tám yêu cầu chốt đồng thời mất 624 ms. Với 100 người và 200 ca, gán chính sách mất 104 ms, xem trước 111 ms và chốt 307 ms.

Ở mốc 94 ca, SpotBugs ghi nhận 10 cảnh báo M3. Xem kết quả xử lý ở đầu nhật ký.

Chưa nghiệm thu tích hợp với quyền, lịch, audit và thông báo thật của M2 hoặc ứng dụng và thiết bị M1. Các kiểm thử giao dịch dùng PostgreSQL thật cùng các nguồn M2 giả lập. Vẫn cần đối soát trên các nguồn thật và kiểm tra CI trước khi merge.

## Payroll ngày 13/12/2026

Người dùng xác nhận “Tôi duyệt kế hoạch” ngay sau khi được hỏi về [Payroll M3 v1](modules/payroll/plans/2026-12-13-initial-implementation.md). Bản duyệt tại mốc Git `a08e435` có SHA-256 `4B1E58819D1192C635BD427BFBAD42EBD503BA00177548D29086EE0850C5D14D`. [22 yêu cầu](modules/payroll/REQUIREMENTS.md) có SHA-256 `6F12A5AF0D610B26AE849A27EFDCAC43A0B3F256036FD9A38DE65F2303AC9087`. Giữ nguyên cả hai tệp.

| Yêu cầu và việc | Bằng chứng backend | Phạm vi còn phải xác minh |
| --- | --- | --- |
| 1.1–1.4, 4.1, 4.3 · T1, T5 | PayrollContractTest, PayrollHttpTest và PayrollRunPostgresTest kiểm tra vai trò, thiết bị, phạm vi, khóa UUID, phiên bản, gửi lại và DTO hai ngày. | M2 cung cấp PayrollAccess từ phiên đăng nhập thật, không lấy người dùng hoặc tenant từ body. Xác minh 401 và 403 qua chuỗi filter thực. Web Admin còn thiếu khóa. |
| 2.1–2.4 · T2 | JdbcPayrollAttendance đọc mốc, nghỉ, khoảng đã duyệt và phiên bản theo lô. PayrollInputsTest, PayrollCycleTest và M3PostgresTest kiểm tra thiếu mốc, mâu thuẫn ca, chấm công và giải trình. | M2 cung cấp lịch sau đổi ca, phép, FLEXTIME, dung sai, ngày lễ, đơn đang chờ và xác nhận vắng. Cần thử duyệt và check-out đồng thời với chốt bằng adapter thật. |
| 3.1–3.5 · T3 | PayrollCalculationTest, PayrollCycleTest và PayrollRunPostgresTest kiểm tra hai chế độ, OT và đêm, trùng phép, ca qua tuần, dòng tiền và thực lĩnh. | Cần dữ liệu đối chiếu M2 về đổi mức, hợp đồng giữa kỳ, khoán ca gãy, tiền thuế và bảo hiểm. Đối soát TC-006 cho cả hai loại trong một đợt, nhóm chốt bổ sung và tuần vắt tháng. |
| 4.2–4.5, 4.9 · T4, T5 | PayrollStoragePostgresTest nâng V6 lên V7. PayrollRunPostgresTest kiểm tra đổi phiên bản sau xem trước, lỗi audit, hai kết nối cùng khóa, phiếu trùng, khóa ngày và hạn chế replay khi mất quyền. PayrollReadTest kiểm tra sai khóa và sai ngữ cảnh bản mã. | Audit và thông báo dùng mock. Cần kiểm tra audit sáu trường chỉ thêm, hàng đợi bền vững sau commit, tranh chấp khác khóa, lưu giữ biên nhận, mã hóa backup, luân chuyển khóa và phục hồi dữ liệu thật. |
| 4.6–4.8 · T6 | PayrollController trả bốn API cá nhân. PayrollQueryPort giới hạn báo cáo theo phạm vi, ngày và chi nhánh. Phiếu DRAFT không xuất hiện trong lịch sử. Báo cáo một phần chỉ tham chiếu ID phiếu, không cộng lặp tiền cả kỳ. | M1 kiểm tra màn hình, M2 đối soát Excel/PDF và báo cáo TC-007. Xác minh tải, phân trang và chi phí truy vấn theo dữ liệu đại diện trước vận hành. |

### Kiểm chứng T7 · Mốc 59 kiểm thử

Lượt bổ sung ngày 13/12/2026 dùng Java 17, PostgreSQL 16.11 tạm và dữ liệu kiểm thử. Lệnh trong backend là `mvn -o "-Dtest=Payroll*Test,ModuleBoundaryArchitectureTest,M3PostgresTest" test` với biến môi trường M3_TEST_POSTGRES_URL, M3_TEST_POSTGRES_USER và M3_TEST_POSTGRES_PASSWORD trỏ vào DB kiểm thử riêng. **59/59 đạt**, gồm 31 Payroll, 22 hồi quy M3 và 6 ArchUnit. Không chạy thêm toàn bộ suite. Các bằng chứng sau cập nhật những mục còn thiếu trong bảng trên.

| Yêu cầu | Bằng chứng mới |
| --- | --- |
| 1.1–1.4, 4.1, 4.3, 4.6–4.8 | PayrollBatchPostgresTest gọi 7 API qua MockMvc, phương thức Spring Security và giao dịch Spring. Kiểm tra 401, sai thiết bị, người quản lý thiếu quyền ở cơ sở thứ hai, khác tenant, bản tạm, phiếu đã khóa, gửi lại chính sách và rollback khi enqueue lỗi. Danh tính, quyền thực tế, nguồn công bổ sung, audit và enqueue do mock M2 cung cấp. Không thử JWT thật. |
| 2.1–2.4, 3.1–3.5 | PayrollEntitlementTest kiểm tra mẫu số cả tháng khi vào hoặc nghỉ việc giữa tháng, thay đổi mức, thiếu hoặc chồng chính sách, khoán ca gãy hai cơ sở và khoản điều chỉnh trùng. PayrollBatchPostgresTest chốt chung hai chế độ, tuần vắt tháng, đối soát hai cơ sở và tránh cấp lại phiếu. Chặn ca còn đơn PENDING dù chưa có phiên, cho phép xét lại sau từ chối. |
| 4.2–4.5 | Hai kết nối tranh khóa attendance khi thay đổi phiên bản công làm hủy chốt theo bản cũ. Chặn kỳ nguồn lặp trước xác nhận. PayrollContractTest xác minh không thể sửa danh sách sau khi tạo bản xem trước. Dọn biên nhận không giải phóng khóa ngày. Chưa thay thế thử nghiệm duyệt đơn, check-out và giao thông báo thật qua M2. |
| 4.9 | PayrollReadTest và PayrollBatchPostgresTest kiểm tra sửa bản mã, đổi khóa, đọc lại phiếu cũ. PayrollStoragePostgresTest kiểm tra khóa ngoại chéo tenant với user và run đều tồn tại. Đã che thông tin ở chuỗi chẩn đoán chính. |

**Đo theo lô.** Một lượt trên máy phát triển với 100 nhân viên, 200 ca, hai chi nhánh, 100 phiếu và 3.100 ngày khóa. Gán chính sách 137 ms, xem trước 145 ms, chốt 340 ms. Dùng cùng chính sách, số lần giải mã trong xem trước và chốt giảm từ 200 xuống 2. JDBC ghi theo lô tối đa 100 phiếu mỗi lô trong cùng giao dịch. Đây là số đo một lượt có mock và spy, chưa phải p95 hoặc chứng nhận tải giờ cao điểm.

**Kiểm tra bảo mật.** Trivy 0.77.0 không báo secret trong backend/src. Quét SCA ngoại tuyến trên CycloneDX dựng từ 73 JAR backend đã đóng gói, đối chiếu 72 JAR với cache Maven và nhận diện spring-boot-jarmode-tools theo tên. Có 96 cảnh báo phiên bản gồm 10 Critical, 36 High, 35 Medium, 15 Low. Tám Critical thuộc tomcat-embed-core 10.1.31, một thuộc spring-webmvc 6.1.14 và một thuộc spring-security-web 6.3.4. Chưa xác minh mức ảnh hưởng trong cấu hình triển khai. Cần nhóm nền tảng xử lý trước phát hành. Không nâng thư viện chung trong phạm vi M3.

SpotBugs 4.10.5 quét Payroll và adapter chấm công, không thiếu lớp. Còn 7 cảnh báo tham chiếu đã rà soát. Bốn trường danh sách có thể null (cycles, adjustments, hai employeeIds) sao chép bất biến khi có dữ liệu. Ba tham chiếu còn lại là hai JDBC template và PayrollContextPort dùng chung do Spring cấp. Không tắt quy tắc. Báo cáo cục bộ trong backend/target gồm payroll-m3-focused.log, payroll-secret.json, payroll-bom.cdx.json, payroll-sca.json và payroll-spotbugs.xml. Chúng có thể mất sau khi dọn build.

**Đổi khóa.** app.payroll.key nhận một hoặc nhiều khóa AES 32 byte Base64 phân cách bằng dấu phẩy qua hệ thống quản lý bí mật. Khóa đầu dùng ghi mới, các khóa còn lại chỉ dùng đọc. Giữ khóa cũ đến khi đã bảo đảm đọc được toàn bộ dữ liệu và bản sao lưu cần giữ. M3 chưa xác minh dịch vụ quản lý khóa, audit đổi khóa hoặc phục hồi backup hạ tầng.

### Bằng chứng của lượt tích hợp trước

- Java 17, PostgreSQL 16.11 tạm trên localhost, Flyway V6 → V7. Maven offline `verify` theo mốc CI chạy 67 kiểm thử, không lỗi, không bỏ qua. Trong đó có 18 kiểm thử Payroll, 22 M3PostgresTest và 6 kiểm tra kiến trúc. Sau lượt này chỉ mở rộng PayrollRunPostgresTest và chạy riêng thành công. Hai người cùng tháng, một người thiếu mốc bị giữ lại, sau khi có mốc thì hai giao dịch khác khóa chỉ tạo thêm một phiếu, tổng cộng 62 ngày khóa. Đã dừng cụm tạm. Chưa chạy qua Testcontainers vì thiếu Docker.
- Review đã sửa và kiểm thử lại trường hợp làm tròn một lần cho ca vắt tuần, giờ linh hoạt trùng phép, loại ngày thiếu, vắng mâu thuẫn với phiên và lọc dòng ngoài kỳ báo cáo. Không sửa bản duyệt, checkbox hay V1–V6.
- Android `testDebugUnitTest lintDebug` thành công với cache Gradle. Web Admin `npm run typecheck` thành công. `npm run lint` thoát 1 do Next.js yêu cầu thiết lập ESLint. Không tự cấu hình thay M2. Chưa chạy Testcontainers do thiếu Docker, chưa có kết quả CI từ xa. Chưa nghiệm thu phát hành.

### Điều kiện tích hợp

Ngoài profile dev-stub, API Payroll trả lỗi 503 khi chưa có dịch vụ. Chỉ đặt `app.payroll.enabled=true` khi có PayrollAccess, PayrollContextPort và khóa AES 32 byte do hệ thống quản lý bí mật cấp qua `app.payroll.key` dạng Base64. Khi bật, thiếu dependency sẽ chặn khởi động. Dùng cùng cơ sở dữ liệu chính và giao dịch Spring cho dữ liệu nguồn, audit và enqueue. Không dùng dữ liệu mẫu thay thế. Cần đối soát phiếu cũ chưa mã hóa trước khi triển khai V7, thống nhất schema và hợp đồng với ba thành viên trước merge.

M2 cần gọi PayrollQueryPort.locked trong giao dịch của checkoutRequiresReview, forwardIfPeriodLocked và forwardIntervalIfPeriodLocked. Các luồng này dùng chung khóa giao dịch attendance theo tenant và nhân viên. Khi đã khóa, chuyển xét duyệt theo TC-010. Cần cung cấp đầy đủ các đoạn của cùng ca khoán hoặc làm tròn khi giao tuần. Bộ phận vận hành xác nhận hạn retry trước khi lên lịch gọi PayrollStore.expire theo lô. Không xóa payroll_locked_days khi hết hạn biên nhận.

## Attendance ngày 13/12/2026

Huy đã duyệt [kế hoạch attendance bản 11](modules/attendance/plans/2026-12-13-initial-implementation.md) trong cuộc trò chuyện này. SHA-256 của bản duyệt là `65CA115A477706F678D5E0FF407FA98AED5051DFCB78C6BCF79CBF8DD20B97C2`. Phần backend kế thừa commit `738c5d8` trên nhánh Huy.

| Yêu cầu và việc | Hiện trạng M3 | Bằng chứng và giới hạn |
| --- | --- | --- |
| 1.1–1.6, 2.25 · T1 | Giữ kiểm tra danh tính, thiết bị, bằng chứng sinh trắc, chi nhánh và vị trí. Áp dụng giới hạn 64 KiB cả khi bổ sung đơn. | AttendancePayloadLimitTest kiểm tra đúng ngưỡng và vượt một byte. M3PostgresTest kiểm tra API và dữ liệu ghi khi sai thiết bị hoặc bằng chứng. Hướng dẫn thử lại trên điện thoại cần M1. |
| 2.1–2.8, 2.11–2.12, 2.16–2.20 · T2 | V6 lưu chính sách khi mở phiên. Tính thời gian theo mốc quét, cộng nghỉ linh hoạt, xét giới hạn từng lượt ra ngoài và dung sai theo ca. Vượt vùng chỉ giảm phút công qua khoảng đã xác minh và duyệt. | AttendancePolicyTest và M3PostgresTest bao phủ nghỉ cố định, nghỉ linh hoạt, ca qua ngày, nhiều lượt nghỉ, thay đổi chính sách sau check-in và kết quả 540 → 525 phút sau duyệt. Ca cũ thiếu chính sách cần dữ liệu lịch sử từ chủ sở hữu trước khi phân loại theo ngưỡng. |
| 3.1–3.6 · T3 | Giữ biên nhận trước kiểm tra hết hạn, khóa giao dịch người dùng và khóa phiên. Check-out muộn vào kỳ bị khóa chuyển sang xem xét. | Kiểm thử check-in đồng thời cùng hoặc khác eventId, phát lại sau hạn, sự kiện offline trước tự đóng và tranh chấp giữa hai worker tự đóng với check-out. |
| 4.1–4.13 · T4 | Kiểm tra ảnh chính và các tệp bổ trợ qua hợp đồng. Lưu thời điểm thông báo, lý do nộp trễ, yêu cầu bổ sung và quyết định. Áp dụng đủ hai giờ đã xác minh hoặc chuyển kỳ khóa qua M2. | Fixture xác minh đơn chỉ khai giờ ra, bổ sung trên chính đơn, từ chối phiên bản cũ, quyền xem bằng chứng, chống gửi trùng, rollback lỗi audit và chuyển tiếp quyết định kỳ khóa. Chờ dịch vụ bằng chứng, xác nhận hiển thị lần đầu trên Android và quy trình kỳ khóa thật. |
| 2.9–2.10, 2.13–2.15, 2.21–2.24, 2.26 · T5 | API cảnh báo cho nhân viên, truy vấn hiện diện theo nhóm cho M2 và xác nhận vắng mặt trong đúng phạm vi. M3 gửi giai đoạn nhắc và xác nhận qua hợp đồng thông báo trong giao dịch. | Kiểm thử hai giai đoạn, mất tín hiệu, cô lập chi nhánh, xác nhận vắng mặt sau 24 giờ và nâng cấp dữ liệu V5. Việc chuyển thông báo tới người nhận và phân quyền roster đầu vào cần adapter M2 thật. |

**Điều kiện nghiệm thu tích hợp.** Các test PostgreSQL dùng dữ liệu và adapter M2 thử nghiệm. Còn E2E-06–11 và E2E-13 ở mục 5.4, gồm thiết bị thật, chạy nền Android, thông báo khi offline, quyền trên dịch vụ tệp và điều chỉnh kỳ khóa thật. CI trên pull request, lint hợp đồng, SCA, SAST và quét bí mật chưa có kết quả của lần thay đổi này. Bộ Maven có kiểm tra ranh giới module bằng ArchUnit.

**Kết quả chạy cục bộ.** Ngày 13/12/2026, `mvn --batch-mode --no-transfer-progress verify` thành công với Java 17 và PostgreSQL 16.11 trên cluster riêng. Tổng cộng 48 test đạt, gồm 22 test API/PostgreSQL và 5 test ranh giới module, 0 test bỏ qua. Kiểm thử nâng từ V5 có dữ liệu xác nhận mã bằng chứng cũ và lịch sử hai heartbeat ngoài vùng được giữ sau V6. Một lượt truy vấn 200 cặp người–ca với một phiên đang mở mất 8 ms trên máy kiểm thử. Khi cố ý giữ khóa của nhân viên, PostgreSQL ghi nhận truy vấn check-in đang chờ tại thời điểm đo 246 µs. Cả hai số đo thuộc fixture cục bộ. Báo cáo Surefire nằm trong `backend/target/surefire-reports/`. PostgreSQL thử nghiệm đã dừng.

### Nhật ký trước bản 11

**Cập nhật ngày 11/12/2026.** M3 đã triển khai backend sinh trắc và các luồng phiên chấm công trong kế hoạch. Trạng thái demo đầu cuối còn phụ thuộc vào Android của M1 và các hợp đồng nghiệp vụ của M2. [Phân công nhóm](TEAM_MODULE_SPLIT.md) · [Đặc tả nghiệp vụ](BUSINESS_MODULES.md) · [Hợp đồng API](API_CONTRACTS.md)

## 1. Công việc đã thực hiện

| Hạng mục | Nội dung đã triển khai |
| --- | --- |
| Đăng ký lần đầu | `GET /biometrics/status` và `POST /biometrics/enroll` dưới `/api/v1`. Kiểm tra tài khoản, tenant, khóa của thiết bị đang liên kết, liveness, góc mặt, thời điểm, phiên bản mô hình và độ dài vector. Một hồ sơ cho mỗi cặp tenant và người dùng. Gửi lại cùng mã và bằng chứng đã ký trả kết quả cũ và không tạo hồ sơ thứ hai. |
| Trạng thái hồ sơ cũ | `GET /biometrics/status` trả `REENROLLMENT_REQUIRED` cho hồ sơ đã tồn tại nhưng thiếu mã khóa mã hóa, khác phiên bản mô hình hiện tại hoặc đã bị thu hồi. Phản hồi giữ thông tin hồ sơ và cờ `reenrollmentApproved` để phân biệt đang chờ phê duyệt với đã được phép quét lại. `NOT_ENROLLED` dành cho tài khoản chưa có hồ sơ. |
| Bảo vệ dữ liệu | AES-256-GCM với nonce mới mỗi lần ghi, khóa phiên bản, dữ liệu xác thực bổ sung ràng buộc với định danh và phiên bản hồ sơ. Yêu cầu JSON giới hạn 64 KiB. Kết quả chấm công giữ mã, kết quả và thời gian nghiệp vụ. Biên nhận sinh trắc giữ hash chữ ký. Máy chủ không lưu ảnh khuôn mặt, vector xác minh hoặc điểm do Android gửi. |
| Xác minh 1:1 | `BiometricVerificationPort` xác minh chữ ký và tính cosine trên máy chủ theo `BR-001`. Bằng chứng ký gắn với tài khoản, tenant, thiết bị, lượt quét, thời điểm, loại thao tác và mã sự kiện. Dấu vết lượt quét đã dùng ngăn tái sử dụng cho thao tác khác. |
| Thay mẫu sau duyệt | `BiometricReenrollmentPort` nhận quyết định từ M2, kiểm tra phạm vi phê duyệt qua hợp đồng nền tảng và cấp quyền dùng một lần cho phiên bản hồ sơ. Lưu mẫu, tiêu thụ quyền và ghi audit cùng giao dịch. Lỗi ghi audit hoàn tác thay mẫu và giữ quyền chưa dùng. |
| Phiên chấm công | Check-in, check-out, `TEMP_OUT` và `TEMP_IN` gọi hợp đồng sinh trắc. Điều kiện GPS/Wi-Fi dựa trên chi nhánh của ca hoặc chi nhánh đã lưu trên phiên. `TEMP_OUT` cần lý do. Break và heartbeat kiểm tra thiết bị và phiên, tôn trọng nghỉ cố định, nghỉ linh hoạt, cấu hình heartbeat và trạng thái ra ngoài có phép. |
| Đồng bộ và tự đóng | Backend lưu một kết quả cho mỗi `eventId` và dùng `clientSessionId` để ghép sự kiện phụ thuộc. Hạn 24 giờ tính từ giờ ca kết thúc theo lịch. Retry sự kiện đã được ghi nhận trả lại kết quả cũ kể cả sau hạn. Tác vụ tự đóng ca có khóa giao dịch theo tenant. Khi check-out hợp lệ đến sau tự đóng, hệ thống cập nhật theo giờ quét hoặc tạo mục xem xét cho quản lý qua hợp đồng M2. |
| Đổi máy và giải trình | Thiết bị mới được duyệt đọc phiên đang mở bằng `GET /attendance/active-session`. Đơn giải trình có thể tham chiếu trực tiếp đến ca, kể cả khi thiếu phiên. Ngoại lệ không ảnh áp dụng khi quá hạn đồng bộ hoặc khi hệ thống xác nhận đã đổi máy. Giao dịch duyệt dùng phiên bản, kiểm tra quyền và gọi cập nhật giờ công qua hợp đồng tích hợp. |
| Chất lượng | Thêm bộ test luồng API, giao dịch PostgreSQL, ngưỡng so khớp, GPS/Wi-Fi, giới hạn thời gian, bảo vệ dữ liệu và ranh giới module. Workflow M3 cấu hình PostgreSQL 16 khi chạy kiểm thử trên pull request. |

## 2. Danh mục tệp thêm và sửa

Các package Java bên dưới tính từ `backend/src/main/java/com/smartattendance/`.

| Tệp hoặc thư mục | Thay đổi |
| --- | --- |
| `modules/biometrics/contracts/` | Thêm `BiometricVerificationPort.java`, `BiometricReenrollmentPort.java`, `BiometricPlatformPort.java`, `BiometricFailure.java`, `FaceEvidence.java`. |
| `modules/biometrics/internal/domain/` | Thêm `FaceSamples.java` để kiểm tra vector và so khớp cosine. |
| `modules/biometrics/internal/application/` | Thêm `BiometricsService.java`, `BiometricLedger.java`, `CaptureSignature.java`, `FaceEncryption.java`. |
| `modules/biometrics/internal/infrastructure/` | Thêm `AesFaceEncryption.java`, `JdbcBiometricLedger.java`, `BiometricsConfiguration.java`. |
| `modules/biometrics/internal/presentation/` | Thêm `BiometricsController.java`, `BiometricErrors.java`, `BiometricPayloadLimit.java`. |
| `modules/attendance/contracts/` | Thêm `AttendanceQueryPort.java`, `AttendanceContextPort.java`, `AttendanceCorrectionPort.java`, `AttendanceCorrectionWorkflow.java`. |
| `modules/attendance/internal/domain/` | Thêm `AttendanceSession.java`, `AttendanceChecks.java`, `AttendanceFailure.java`. |
| `modules/attendance/internal/application/` | Thêm `AttendanceService.java`, `AttendanceLedger.java`, `AttendanceCorrections.java`. |
| `modules/attendance/internal/infrastructure/` | Thêm `JdbcAttendanceLedger.java`, `JdbcCorrectionsLedger.java`, `AttendanceConfiguration.java`, `AttendanceAutoCloseJob.java`. |
| `modules/attendance/internal/presentation/` | Thêm `AttendanceController.java`, `AttendanceErrors.java`. |
| `shared/TimeOrderedUuid.java` | Thêm hàm sinh UUIDv7 cho hồ sơ, phiên, sự kiện và đơn giải trình M3 trên Java 17. |
| `V4__biometrics_profile_and_capture_receipts.sql` | Thêm mã khóa, phiên bản hồ sơ, biên nhận lượt quét và quyền đăng ký lại trong schema sinh trắc. |
| `V5__attendance_biometric_sync.sql` | Thêm dữ liệu lịch ca tại thời điểm check-in, biên nhận, các ràng buộc tránh ghi trùng và trường nối đơn giải trình với ca đã xếp. |
| `M3PostgresTest.java`, `AttendancePolicyTest.java`, `FaceProtectionTest.java` | Thêm test tích hợp API/PostgreSQL và unit test nghiệp vụ. |
| `BiometricsStatusTest.java` | Thêm kiểm thử hồi quy cho tài khoản chưa có hồ sơ, mẫu tương thích, mẫu thiếu mã khóa, mẫu khác phiên bản, mẫu đã thu hồi và hồ sơ cũ đã được cấp quyền đăng ký lại. |
| `ModuleBoundaryArchitectureTest.java` | Bổ sung kiểm tra package nội bộ M3, phụ thuộc vòng và domain độc lập framework. |
| `.github/workflows/m3-backend.yml` | Thêm cổng kiểm thử backend M3 trên pull request bằng Java 17, Maven và PostgreSQL 16. |
| `BUSINESS_MODULES.md`, `API_CONTRACTS.md`, `DATABASE_ERD.md` | Bổ sung yêu cầu sinh trắc, luồng check-out đến muộn, ngoại lệ có thể nộp giải trình không ảnh, hợp đồng chữ ký và schema. |
| `04-ARCHITECTURE_DECISION_RECORDS/ADR-002-signed-face-evidence.md` | Ghi quyết định kỹ thuật về chữ ký, mã hóa, đồng thời, idempotency và cách rollback. |
| `MEMBER_3_TRACKING.md` | Ghi phạm vi, thay đổi, kết quả kiểm thử và phần còn chờ tích hợp. |

## 3. Nghiệm thu kỹ thuật

- `mvn verify` đạt **36/36 test** với Java 17 và PostgreSQL 16.11 tạm sau khi sửa trạng thái hồ sơ cũ. Kết quả gồm 11 test tích hợp, 15 unit test, 5 kiểm tra kiến trúc và 5 test stub. Flyway áp dụng thành công V1–V5 trên cơ sở dữ liệu sạch. PostgreSQL thử nghiệm đã dừng sau khi chạy bộ test.
- Test API xác minh đúng và sai người, sai thiết bị và tenant, check-out sai chi nhánh, chữ ký bị thay đổi, tái dùng lượt quét, idempotency khi mất phản hồi và hai yêu cầu đăng ký đồng thời.
- Test PostgreSQL bao phủ thay mẫu có quyền duyệt và hoàn tác khi ghi audit lỗi, tự đóng ca, nghỉ gửi bù trước thời điểm tự đóng, hai nhánh nhận check-out đến muộn, giữ kết quả sau hạn, phiên từ trước migration và giải trình theo ca chưa có phiên. Test đơn vị bao phủ biên đúng 24 giờ, ca đêm, ngưỡng cosine, vector không hợp lệ, GPS/Wi-Fi, nghỉ giữa ca và khóa đọc cũ.
- Cổng kiểm thử kiến trúc và các test `dev-stub` hiện hữu nằm trong cùng lượt Maven. Workflow trên pull request sẽ lặp lại phép kiểm thử với PostgreSQL 16.

### Sửa trạng thái hồ sơ cũ

- Trước khi sửa, hồ sơ `ACTIVE` thiếu `encryption_key_id` được báo `ENROLLED` trong khi xác minh trả `FACE_MODEL_MISMATCH`. `BiometricsService` nay dùng cùng điều kiện tương thích về mã khóa và phiên bản mô hình khi trả trạng thái và khi xác minh.
- Quyền đăng ký lại vẫn gắn với phiên bản hồ sơ và chỉ được dùng khi đã có phê duyệt. `API_CONTRACTS.md` bổ sung trạng thái mới trong mục sinh trắc. Lần sửa này chỉ đụng đến mã và kiểm thử của `biometrics` cùng tài liệu liên quan.

## 4. Cấu hình và phần còn phụ thuộc

### Backend và vận hành

- Route thực bật bằng `APP_BIOMETRICS_ENABLED=true` trên profile có PostgreSQL. Cần cấu hình `APP_BIOMETRICS_KEY_ID` và `APP_BIOMETRICS_KEYS`. Giá trị mặc định của `APP_BIOMETRICS_MODEL` và `APP_BIOMETRICS_DIMENSIONS` là `sface-2021dec-mlkit5-v1` và `128`. Keyring dùng định dạng `id:base64,id2:base64`. Mỗi khóa là 32 byte và được cấp qua quản lý bí mật môi trường chạy.
- Tác vụ tự đóng chạy mặc định mỗi 60 giây. `APP_ATTENDANCE_AUTO_CLOSE_GRACE_MINUTES` mặc định 0, tính từ giờ kết thúc ca theo lịch và có thể được nhóm điều chỉnh. Mốc 24 giờ giữ nguyên theo kế hoạch. Tolerance giờ quét đi trước máy chủ là 2 phút.
- Phiên từ schema cũ sẽ lấy mốc lịch qua ca đã xếp ở lượt cập nhật đầu tiên nếu vẫn có thông tin lịch, đồng thời giữ chi nhánh check-in đã lưu. Mẫu cũ thiếu mã khóa cần đăng ký lại có phê duyệt. Hồ sơ và biên nhận mới dùng schema V4/V5. Rollback ứng dụng có thể tắt cờ chạy thực và giữ dữ liệu.
- Khi review trước merge, đối chiếu `Standards` gồm TLS, quản lý secret, audit append-only, kiểm soát lạm dụng, SCA/secret scan và quy trình review hợp đồng của nhóm. Đối chiếu `Spec` gồm đúng chi nhánh của phiên, giới hạn 24 giờ, không ghi công hai lần và xem xét lại khi bảng công đã chốt. Migration là thay đổi schema lưu dữ liệu nhạy cảm. Đổi định dạng khóa hoặc bỏ cột cần kế hoạch chuyển đổi và kiểm thử phục hồi. Mức tải thiết kế theo Level 2 của dự án.

### Tích hợp M1 và M2

Android đã tích hợp OpenCV Zoo SFace chạy offline qua ONNX Runtime. App căn chỉnh ảnh RGB 112×112 theo năm điểm mốc từ ML Kit và tạo vector 128 chiều với mã `sface-2021dec-mlkit5-v1`. Backend giữ ngưỡng cosine `0.85` theo BR-001. Việc nghiệm thu ngưỡng và thử thách quay đầu còn cần kết quả trên điện thoại thật. [Giấy phép Apache 2.0 của SFace](../mobile/app/src/main/assets/sface/LICENSE)

| Chủ trì | Hạng mục còn cần để chạy luồng đầu cuối |
| --- | --- |
| M1 + M3 | Đo chất lượng cấu hình SFace đã tích hợp. Thử đúng người, sai người, hai điện thoại, ảnh in, ảnh màn hình và video. Dữ liệu test backend là vector giả, chưa đo sai số của mô hình hoặc chất lượng liveness. |
| M1 | Nghiệm thu lượt quét liên tục, chữ ký thiết bị, check-out và vòng đời dữ liệu hàng đợi đã mã hóa trên điện thoại. Thử đóng/mở app sau khi mất mạng, mất phản hồi và đổi máy. Màn giải trình hiện nhận mã ảnh đã có, còn thiếu API tải ảnh mới. |
| M2 | Triển khai `BiometricPlatformPort` với JWT, khóa công khai đã xác thực, kiểm tra thiết bị còn hiệu lực, phạm vi duyệt theo tổ chức/chi nhánh và audit sáu trường. Khi cấp quyền đăng ký lại, gọi `BiometricReenrollmentPort` trong giao dịch quyết định. |
| M2 + M3 | Cấp dữ liệu lịch/chi nhánh/snapshot qua `AttendanceContextPort`, phối hợp khóa quyết định với bảng công, đẩy checkout đến hàng đợi xét duyệt, cung cấp `AttendanceCorrectionWorkflow` và gọi `AttendanceCorrectionPort` sau quyết định. Thử phân quyền, xử lý bảng công và phiên thu hồi bằng các module thật. |

*Các test backend sử dụng adapter tích hợp giả cho dữ liệu do M2 sở hữu. Nhánh làm việc và các ref Git có sẵn tại thời điểm kiểm tra chưa có adapter backend M2 cung cấp khóa ký và các quyết định cần dùng. Điều kiện phát hành cần xác nhận TLS, phiên JWT, chính sách giữ/xóa dữ liệu, audit append-only và cơ chế chống lạm dụng ở môi trường ghép thật.* [ADR-002](04-ARCHITECTURE_DECISION_RECORDS/ADR-002-signed-face-evidence.md)

## 5. Tự demo sinh trắc với vai trò nhân viên

### 5.1. Chuẩn bị demo đầu cuối

1. Dùng backend nối PostgreSQL, bật `APP_BIOMETRICS_ENABLED=true` và cấu hình keyring theo mục 4. Luồng đầu cuối cần adapter M2 để xác thực JWT, kiểm tra trạng thái thiết bị và khóa công khai, ghi audit, cấp quyền đăng ký lại và xử lý phê duyệt.
2. Build Android cho điện thoại với `-PattendanceApiUrl=<địa chỉ API kết thúc bằng /api/v1/>`. Đăng nhập bằng tài khoản nhân viên đã được cấp, trên thiết bị đã liên kết và có lịch ca tại chi nhánh thử.
3. Cấp quyền camera và vị trí. Vào **Hồ sơ → Khuôn mặt mẫu**, sau đó dùng **Trang chủ → Vào ca làm việc** để thử chấm công.

### 5.2. Trình tự demo và kết quả mong đợi

| Mã | Thao tác | Kết quả mong đợi |
| --- | --- | --- |
| DEMO-01 | Bắt đầu quét liên tục. Thử thiếu mặt, nhiều mặt, ảnh mờ, góc quá 30° hoặc ngắt lượt quét. | Lượt quét chưa đạt không tạo hồ sơ. |
| DEMO-02 | Quét đủ, ngắt mạng ở bước gửi, đóng và mở lại app. Thử thêm trường hợp backend đã lưu nhưng mất phản hồi. | App gửi lại mẫu đã mã hóa với cùng mã yêu cầu hoặc đọc trạng thái đã đăng ký. Máy chủ có đúng một hồ sơ và app xóa mẫu chờ sau xác nhận. |
| DEMO-03 | Tại chi nhánh hợp lệ, thử người khác rồi thử đúng người. | Máy chủ tự đối chiếu 1:1. Chỉ lượt đúng người và đủ điều kiện mở phiên. |
| DEMO-04 | Quét mặt mới để check-out offline tại chi nhánh check-in. Nối mạng và thử gửi lại. Thử thêm check-out tại chi nhánh khác. | Giữ giờ quét và gắn đúng phiên, chỉ ghi công một lần. Sai chi nhánh bị từ chối. |
| DEMO-05 | Gửi check-out hợp lệ trong hạn 24 giờ kể từ kết thúc ca theo lịch, sau khi máy chủ tự đóng. | Bảng công còn sửa được tự cập nhật giờ ra. Bảng công đã duyệt điều chỉnh hoặc đã chốt chuyển quản lý xem xét. Luồng tự xử lý dùng sự kiện check-out. |
| DEMO-06 | Duyệt đổi máy giữa ca. Thử phiên đã xác nhận và ca chỉ lưu check-in trên máy cũ. | Máy mới lấy phiên đã xác nhận để check-out. Ca chỉ lưu trên máy cũ đi qua giải trình theo ca. Máy cũ bị thu hồi quyền. |
| DEMO-07 | Nộp đơn theo ca quá hạn hoặc mất máy cũ, kèm lý do và giờ đề nghị. Sau đó duyệt quyền đăng ký lại và thử lưu mẫu mới. | Hai trường hợp giải trình này cho phép thiếu ảnh. Chỉ cập nhật bảng công sau duyệt. Chỉ thay mẫu sau khi có quyền và lưu thành công, kèm audit. |

Kết quả trong bảng là tiêu chí nghiệm thu. Với check-out đến trong hạn sau khi tự đóng ca, cả hai nhánh ở DEMO-05 đều được xử lý từ sự kiện đã gửi và nhân viên không cần lập đơn. Bộ kiểm thử backend hiện có và các ca cần chạy trên điện thoại được ghi ở hai mục tiếp theo.

### 5.3. Ca backend M3 đã có thể chạy

Từ thư mục `backend`, chạy hai nhóm unit test. Để chạy thêm tích hợp, dùng PostgreSQL riêng cho kiểm thử và đặt ba biến kết nối theo môi trường của bạn.

```powershell
mvn "-Dtest=FaceProtectionTest,BiometricsStatusTest" test

$env:M3_TEST_POSTGRES_URL = "jdbc:postgresql://localhost:55432/m3_test"
$env:M3_TEST_POSTGRES_USER = "<user PostgreSQL kiểm thử>"
$env:M3_TEST_POSTGRES_PASSWORD = "<mật khẩu PostgreSQL kiểm thử>"
mvn "-Dtest=M3PostgresTest" test
```

Thay cổng và tên database theo cấu hình thực tế. Flyway tạo schema và test thêm dữ liệu mẫu. Kiểm tra `Failures: 0`, `Errors: 0` và `Skipped: 0` ở nhóm tích hợp. Nếu thiếu biến URL, Maven có thể báo thành công dù bỏ qua nhóm PostgreSQL.

| Nhóm | Ca đã có và kết quả mong đợi |
| --- | --- |
| `FaceProtectionTest` | Vector trùng và điểm khoảng `0.85` đạt. `0.849`, vector vuông góc và ngược hướng không đạt. Vector 0, `NaN`, liveness trượt và góc `31°` bị từ chối. Mã hóa cùng mẫu hai lần cho bản mã khác nhau. Khóa đọc cũ còn dùng được, sai tenant hoặc phiên bản hồ sơ thì giải mã thất bại. |
| `BiometricsStatusTest` | Chưa có mẫu trả `NOT_ENROLLED`. Mẫu tương thích trả `ENROLLED`. Mẫu bị thu hồi, thiếu mã khóa hoặc khác mô hình trả `REENROLLMENT_REQUIRED`. Hồ sơ cũ đã được duyệt vẫn cần quét lại, với `reenrollmentApproved=true`. |
| `M3PostgresTest` · đăng ký và thay mẫu | Gửi lại cùng yêu cầu chỉ tạo một hồ sơ mã hóa. Hai yêu cầu đăng ký đồng thời chỉ có một yêu cầu thắng. Thay mẫu cần đúng quyền. Lỗi audit giữ nguyên mẫu và phiên bản cũ. Lượt thay thành công tăng phiên bản hồ sơ. |
| `M3PostgresTest` · xác minh và check-in | Sai mẫu trả `FACE_NOT_MATCHED`. Ngữ cảnh tenant/thiết bị không phù hợp bị từ chối. Mẫu đúng mở phiên. Sai chi nhánh check-out hoặc tái sử dụng mã lượt quét bị từ chối. Thiết bị mới được liên kết lấy lại đúng phiên. Bằng chứng sai chữ ký và yêu cầu check-in quá hạn bị từ chối, không ghi sự kiện công trong ca kiểm thử tương ứng. |
| `M3PostgresTest` · các luồng phụ thuộc | Bao phủ tự đóng ca, check-out đến muộn khi bảng công còn sửa được hoặc cần xét duyệt, lấy lại kết quả đã nhận sau hạn, check-out phiên cũ, nghỉ giữa ca và giải trình theo ca chưa có phiên. Kết quả chi tiết ở mục 3. |

### 5.4. Ca nghiệm thu chờ tích hợp M1/M2

Chuẩn bị hai điện thoại có camera, hai nhân viên đồng ý tham gia thử, một quản lý có quyền duyệt, tài khoản hoặc thiết bị thuộc tổ chức khác, và ca được phân ở chi nhánh có GPS/Wi-Fi hợp lệ. Đặt lại dữ liệu phù hợp trước từng ca để có thể so sánh số hồ sơ, phiên và sự kiện trước và sau.

| Mã | Thao tác | Kết quả mong đợi | Phụ thuộc |
| --- | --- | --- | --- |
| E2E-01 | Đăng nhập trên máy đã liên kết, xem trạng thái rồi đăng ký một lượt quét hợp lệ. Mở lại app sau khi đăng ký. | Trạng thái chuyển từ chưa đăng ký sang đã đăng ký. Backend có đúng một hồ sơ mã hóa của nhân viên. | M1, M2 |
| E2E-02 | Thử riêng không có mặt, nhiều mặt, ánh sáng kém, góc trong giới hạn và vượt 30°. Thử ảnh in, ảnh trên màn hình và video của người đã đăng ký, cả lúc đăng ký lẫn xác minh. | Lượt không đạt chất lượng hoặc liveness bị từ chối và không tạo hồ sơ hay phiên công. Lượt người thật đủ điều kiện có thể tiếp tục. | M1 + M3 |
| E2E-03 | Quét đủ, ngắt mạng trước khi gửi, đóng hẳn rồi mở lại app. Thử thêm lần mạng rớt sau khi backend đã lưu nhưng trước khi app nhận phản hồi. | App khôi phục và gửi lại cùng mẫu bằng cùng mã hoặc đọc được trạng thái đã đăng ký. Backend vẫn chỉ có một hồ sơ, bản chờ được xóa sau xác nhận. | M1, M2 |
| E2E-04 | A đăng ký. Tại đúng chi nhánh, dùng tài khoản và máy của A nhưng để B quét trước. Sau đó A tự quét, check-in và check-out bằng lượt quét mới. Lặp lại với cùng người trên điện thoại thứ hai đã được liên kết. | B bị từ chối và không có phiên công. A mở đúng một phiên và đóng đúng phiên. Ghi kết quả trên từng điện thoại. | M1 + M3, M2 |
| E2E-05 | Trong môi trường thử tích hợp, chạy dữ liệu so khớp đã biết tại và dưới ngưỡng. Thử bằng chứng không hợp lệ, mẫu khác phiên bản mô hình và dùng lại mã lượt quét cho thao tác khác. | `0.85` đạt điều kiện điểm, dưới `0.85` trượt. Bằng chứng sai, mô hình không tương thích và lượt quét tái sử dụng bị từ chối, không ghi thêm sự kiện công. | M1 + M3, M2 |
| E2E-06 | Thử check-in khi chưa có hồ sơ. Thử máy chưa liên kết, máy đã bị thu hồi, tài khoản khác tenant và phiên đăng nhập đã bị thu hồi. | App hướng dẫn đăng ký khi thiếu hồ sơ. Các yêu cầu trái quyền bị từ chối và không tạo phiên công hoặc làm lộ hồ sơ. | M1, M2 |
| E2E-07 | Check-in tại A rồi thử check-out hoặc quay lại từ ra ngoài tạm thời tại B. Ở A, thử sai GPS hoặc Wi-Fi. Thử tiếp lượt đúng điều kiện ở A, và ra ngoài tạm thời với lý do và lượt quét mới. | Sai chi nhánh hoặc điều kiện vị trí bị chặn. Lượt hợp lệ cập nhật đúng phiên. Ra ngoài tạm thời dùng lý do và lượt quét mới theo đặc tả. | M1, M2 + M3 |
| E2E-08 | Mất mạng ở chi nhánh khi quét check-in rồi check-out. Khôi phục mạng và thử cả trường hợp mất phản hồi sau khi backend đã nhận. Lặp lại với ca qua nửa đêm và ở ngay trước, đúng và sau hạn 24 giờ tính từ kết thúc ca theo lịch. | App hiển thị trạng thái chờ, gửi check-in trước và nối check-out vào cùng phiên. Giữ giờ quét, ghi công một lần. Sự kiện mới quá hạn bị từ chối. Sự kiện đã nhận đúng hạn giữ kết quả khi gửi lại sau hạn. | M1, M2 + M3 |
| E2E-09 | Gửi một lượt check-out hợp lệ trong hạn sau khi ca đã tự đóng. Thử riêng với bảng công còn sửa được và bảng công đã duyệt điều chỉnh hoặc chốt. | Bảng công còn sửa được tự cập nhật giờ ra. Trường hợp đã duyệt hoặc chốt chuyển quản lý xem xét. Nhân viên không phải tự gửi đơn trong hai nhánh. | M1, M2 + M3 |
| E2E-10 | Nhờ quản lý duyệt đổi máy giữa ca. Thử một ca đã check-in trên máy chủ và một ca check-in chỉ nằm trên máy cũ. Thử dùng lại máy cũ. | Máy mới lấy đúng phiên đã xác nhận và có thể check-out ở đúng chi nhánh. Ca chỉ có trên máy cũ đi qua giải trình theo ca. Máy cũ bị thu hồi quyền. | M1, M2 + M3 |
| E2E-11 | Với ca quá hạn hoặc mất máy cũ sau khi đã được duyệt đổi máy, gửi giải trình theo ca đã xếp với lý do và giờ đề nghị, không đính kèm ảnh. Thử riêng check-in bị từ chối khi vẫn còn máy và còn hạn. | Hai ngoại lệ cho phép gửi dù chưa có phiên. Ca bị từ chối ngoài hai ngoại lệ cần ảnh. Bảng công chỉ cập nhật sau quyết định hợp lệ. | M1, M2 + M3 |
| E2E-12 | Thử thay mẫu khi chưa được duyệt. Sau khi quản lý duyệt, thử một lần lưu lỗi và một lần lưu thành công. Lặp lại với hồ sơ cũ cần đăng ký lại. | Chưa duyệt thì từ chối. Lưu lỗi giữ mẫu cũ và quyền chưa dùng. Lưu thành công thay mẫu, dùng hết quyền một lần và có audit phê duyệt/thay mẫu. | M1, M2 + M3 |
| E2E-13 | Kiểm tra ảnh tạm, bản chờ trên máy, dữ liệu backend và log sau lượt thành công, lượt lỗi, lượt quá hạn và lượt chuyển giải trình. Kiểm tra với cả bản debug và release. | Mẫu gốc và dữ liệu chờ được mã hóa khi lưu. Ảnh tạm và dữ liệu chờ được xóa đúng lúc. Không có ảnh thô được lưu khi tắt chính sách lưu ảnh. Log không chứa ảnh, vector hay token. | M1, M2 + M3 |

Khi chạy, ghi mỗi dòng theo mẫu `Mã ca | thiết bị/bản build | điều kiện | kết quả thực tế | Đạt / Không đạt / Bị chặn | bằng chứng`. Với lượt bị từ chối, quan sát cả thông báo và việc phiên hoặc sự kiện có được tạo hay không. Dùng kết quả E2E-04 và E2E-06 để chốt TC-001 trên bản tích hợp.
