# BÀN GIAO M2 — 46 cảnh báo bảo mật thư viện backend

**M3 đề nghị M2 chủ trì xử lý 10 Critical và 36 High trên 12 thư viện dùng chung.** Ưu tiên Tomcat, Spring Security Web và Spring Web MVC vì ba thư viện này chứa toàn bộ cảnh báo Critical. Theo [quy định Java Spring](rules/profiles/backend-java-spring.md#L125), CVE High hoặc Critical chặn merge.

Bản quét ngày 13/12/2026 ghi nhận phiên bản thư viện trùng với dữ liệu cảnh báo của Trivy. Nhóm chưa xác nhận từng CVE có thể ảnh hưởng đến cấu hình đang triển khai. M3 đã tổng hợp kết quả và chưa thay đổi phiên bản thư viện.

## Phạm vi phối hợp

Theo [phân công dự án](TEAM_MODULE_SPLIT.md#L13), M2 phụ trách nền tảng backend, M3 phụ trách Biometrics, Attendance và Payroll. Đề xuất phân công đợt xử lý này như sau.

1. **M2** kiểm tra cây phụ thuộc từ [backend/pom.xml](../backend/pom.xml), xác định thư viện trực tiếp, gián tiếp và các phiên bản do Spring Boot quản lý. Đánh giá cấu hình thực tế cho từng cảnh báo Critical trước.
2. **M2** chọn bộ phiên bản tương thích, cập nhật và đóng gói lại backend. Chạy lại kiểm thử và quét bản đóng gói mới. Đối chiếu cả 46 mã bên dưới và các cảnh báo mới phát sinh.
3. **M3** kiểm thử hồi quy Biometrics, Attendance và Payroll trên bản cập nhật. Hai bên lưu kết quả CI, báo cáo quét mới và đối chiếu [quy định bảo mật](rules/domains/security-and-auth.md#L85) trước khi merge.

## Tổng hợp theo thư viện

| Thư viện Maven | Bản đã quét | Critical | High | Tổng |
|---|---|---:|---:|---:|
| `org.apache.tomcat.embed:tomcat-embed-core` | 10.1.31 | 8 | 16 | 24 |
| `org.springframework:spring-webmvc` | 6.1.14 | 1 | 2 | 3 |
| `org.springframework.security:spring-security-web` | 6.3.4 | 1 | 0 | 1 |
| `com.fasterxml.jackson.core:jackson-databind` | 2.17.2 | 0 | 5 | 5 |
| `com.fasterxml.jackson.core:jackson-core` | 2.17.2 | 0 | 3 | 3 |
| `org.postgresql:postgresql` | 42.7.4 | 0 | 3 | 3 |
| `org.springframework.boot:spring-boot` | 3.3.5 | 0 | 2 | 2 |
| `io.micrometer:micrometer-core` | 1.13.6 | 0 | 1 | 1 |
| `org.springframework:spring-core` | 6.1.14 | 0 | 1 | 1 |
| `org.springframework:spring-expression` | 6.1.14 | 0 | 1 | 1 |
| `org.springframework.data:spring-data-commons` | 3.3.5 | 0 | 1 | 1 |
| `org.springframework.security:spring-security-crypto` | 6.3.4 | 0 | 1 | 1 |
| **Tổng** | | **10** | **36** | **46** |

## Danh sách đối chiếu

Mỗi mã CVE dẫn đến liên kết do Trivy cung cấp. Cột **Bản sửa theo Trivy** giữ nguyên trường `FixedVersion` của lần quét. Các số phân cách bằng dấu phẩy có thể thuộc những nhánh phát hành khác nhau. Cần kiểm tra khả năng tương thích của cả bộ thư viện trước khi chọn phiên bản.

### tomcat-embed-core · 10.1.31

| Mức | Mã CVE | Tóm tắt cảnh báo | Bản sửa theo Trivy |
|---|---|---|---|
| CRITICAL | [CVE-2025-24813](https://avd.aquasec.com/nvd/cve-2025-24813) | PUT từng phần có nguy cơ lộ, hỏng dữ liệu hoặc thực thi mã | 11.0.3, 10.1.35, 9.0.99 |
| CRITICAL | [CVE-2026-41293](https://avd.aquasec.com/nvd/cve-2026-41293) | Thiếu kiểm tra tiêu đề yêu cầu HTTP/2 | 9.0.118, 10.1.55, 11.0.22 |
| CRITICAL | [CVE-2026-43512](https://avd.aquasec.com/nvd/cve-2026-43512) | Có thể vượt xác thực Digest | 9.0.118, 10.1.55, 11.0.22 |
| CRITICAL | [CVE-2026-43515](https://avd.aquasec.com/nvd/cve-2026-43515) | Kiểm tra quyền không đúng có thể làm mất hiệu lực kiểm soát truy cập | 9.0.118, 10.1.55, 11.0.22 |
| CRITICAL | [CVE-2026-55276](https://avd.aquasec.com/nvd/cve-2026-55276) | Luồng xử lý sai khiến nhật ký bảo mật gây hiểu nhầm | 11.0.23, 10.1.56, 9.0.119 |
| CRITICAL | [CVE-2026-65182](https://avd.aquasec.com/nvd/cve-2026-65182) | Có thể vượt ràng buộc bảo mật khi kiểm soát truy cập sai | 11.0.25, 10.1.58, 9.0.121 |
| CRITICAL | [CVE-2026-65905](https://avd.aquasec.com/nvd/cve-2026-65905) | Có thể vượt xác thực DIGEST khi phát lại thông tin xác thực | 11.0.25, 10.1.58, 9.0.121 |
| CRITICAL | [CVE-2026-68525](https://avd.aquasec.com/nvd/cve-2026-68525) | Có thể truy cập tài nguyên trái phép qua xác thực FORM | 11.0.25, 10.1.58, 9.0.121 |
| HIGH | [CVE-2024-50379](https://avd.aquasec.com/nvd/cve-2024-50379) | Tranh chấp thời điểm kiểm tra và sử dụng khi biên dịch JSP, có nguy cơ thực thi mã | 11.0.2, 10.1.34, 9.0.98 |
| HIGH | [CVE-2024-56337](https://avd.aquasec.com/nvd/cve-2024-56337) | Bản sửa lỗi tranh chấp khi biên dịch JSP chưa đầy đủ | 11.0.2, 10.1.34, 9.0.98 |
| HIGH | [CVE-2025-48988](https://avd.aquasec.com/nvd/cve-2025-48988) | Tải tệp multipart có thể gây từ chối dịch vụ | 11.0.8, 10.1.42, 9.0.106 |
| HIGH | [CVE-2025-48989](https://avd.aquasec.com/nvd/cve-2025-48989) | Khung điều khiển HTTP/2 có thể gây từ chối dịch vụ | 11.0.10, 10.1.44, 9.0.108 |
| HIGH | [CVE-2025-52520](https://avd.aquasec.com/nvd/cve-2025-52520) | Từ chối dịch vụ trong Apache Tomcat | 11.0.9, 10.1.43, 9.0.107 |
| HIGH | [CVE-2025-53506](https://avd.aquasec.com/nvd/cve-2025-53506) | Từ chối dịch vụ trong Apache Tomcat | 9.0.107, 10.1.43, 11.0.9 |
| HIGH | [CVE-2025-55752](https://avd.aquasec.com/nvd/cve-2025-55752) | Quy tắc viết lại đường dẫn có thể cho phép vượt thư mục và thực thi mã | 11.0.11, 10.1.45, 9.0.109 |
| HIGH | [CVE-2026-24734](https://avd.aquasec.com/nvd/cve-2026-24734) | Kiểm tra phản hồi OCSP sai có thể bỏ qua trạng thái thu hồi chứng chỉ | 11.0.18, 10.1.52, 9.0.115 |
| HIGH | [CVE-2026-24880](https://avd.aquasec.com/nvd/cve-2026-24880) | Phần mở rộng chunk không hợp lệ có thể khiến yêu cầu hoặc phản hồi HTTP bị diễn giải sai | 9.0.116, 10.1.52, 11.0.20 |
| HIGH | [CVE-2026-34483](https://avd.aquasec.com/nvd/cve-2026-34483) | Mã hóa dữ liệu trong JsonAccessLogValve không đúng có thể làm lộ thông tin | 9.0.116, 10.1.54, 11.0.21 |
| HIGH | [CVE-2026-34487](https://avd.aquasec.com/nvd/cve-2026-34487) | Thông tin nhạy cảm có thể xuất hiện trong nhật ký | 9.0.117, 10.1.54, 11.0.21 |
| HIGH | [CVE-2026-41284](https://avd.aquasec.com/nvd/cve-2026-41284) | Cấp phát tài nguyên không giới hạn gây từ chối dịch vụ | 9.0.118, 10.1.55, 11.0.22 |
| HIGH | [CVE-2026-42498](https://avd.aquasec.com/nvd/cve-2026-42498) | Có thể lộ tiêu đề xác thực HTTP khi xác thực WebSocket | 9.0.118, 10.1.55, 11.0.22 |
| HIGH | [CVE-2026-43513](https://avd.aquasec.com/nvd/cve-2026-43513) | LockOutRealm xử lý chữ hoa và chữ thường không nhất quán | 9.0.118, 10.1.55, 11.0.22 |
| HIGH | [CVE-2026-53404](https://avd.aquasec.com/nvd/cve-2026-53404) | RewriteValve có thể xử lý quy tắc ngoài dự kiến | 11.0.23, 10.1.56, 9.0.119 |
| HIGH | [CVE-2026-55957](https://avd.aquasec.com/nvd/cve-2026-55957) | Cấu hình GSSAPI của JNDIRealm thiếu bước kiểm tra xác thực | 11.0.5, 10.1.37, 9.0.101 |

### spring-webmvc · 6.1.14

| Mức | Mã CVE | Tóm tắt cảnh báo | Bản sửa theo Trivy |
|---|---|---|---|
| CRITICAL | [CVE-2026-47884](https://avd.aquasec.com/nvd/cve-2026-47884) | Giới hạn đường dẫn không đúng trong XsltView có nguy cơ thực thi mã từ xa | 7.0.9 |
| HIGH | [CVE-2026-41842](https://avd.aquasec.com/nvd/cve-2026-41842) | Phân giải tài nguyên tĩnh có thể gây từ chối dịch vụ | 7.0.8, 6.2.19 |
| HIGH | [CVE-2026-41845](https://avd.aquasec.com/nvd/cve-2026-41845) | Xử lý ký tự đặc biệt trong JavaScript không đúng có nguy cơ XSS | 7.0.8, 6.2.19 |

### spring-security-web · 6.3.4

| Mức | Mã CVE | Tóm tắt cảnh báo | Bản sửa theo Trivy |
|---|---|---|---|
| CRITICAL | [CVE-2026-22732](https://avd.aquasec.com/nvd/cve-2026-22732) | Thiếu tiêu đề HTTP có thể làm mất hiệu lực chính sách bảo mật và lộ thông tin | 6.5.9, 7.0.4 |

### jackson-databind · 2.17.2

| Mức | Mã CVE | Tóm tắt cảnh báo | Bản sửa theo Trivy |
|---|---|---|---|
| HIGH | [CVE-2026-54512](https://avd.aquasec.com/nvd/cve-2026-54512) | Bỏ qua PolymorphicTypeValidator có thể dẫn đến thực thi mã | 2.18.8, 3.1.4, 2.21.4 |
| HIGH | [CVE-2026-54513](https://avd.aquasec.com/nvd/cve-2026-54513) | Vượt kiểm tra bảo mật khi giải tuần tự, có nguy cơ thực thi mã | 2.18.8, 2.21.4, 3.1.4 |
| HIGH | [CVE-2026-68497](https://avd.aquasec.com/nvd/cve-2026-68497) | Phân tích số không giới hạn gây quá tải CPU | 2.18.10, 2.21.6, 2.22.2 |
| HIGH | [CVE-2026-91776](https://avd.aquasec.com/nvd/cve-2026-91776) | Bộ nhớ đệm TypeDeserializerBase tăng không giới hạn | 2.18.11, 2.21.7, 2.22.3 |
| HIGH | [CVE-2026-91777](https://avd.aquasec.com/nvd/cve-2026-91777) | Xử lý tham chiếu trước có độ phức tạp bậc hai | 2.21.7, 2.18.11, 2.22.3 |

### jackson-core · 2.17.2

| Mức | Mã CVE | Tóm tắt cảnh báo | Bản sửa theo Trivy |
|---|---|---|---|
| HIGH | [CVE-2026-68494](https://avd.aquasec.com/nvd/cve-2026-68494) | Bộ phân tích JSON bất đồng bộ có thể gây từ chối dịch vụ | 2.18.8, 2.21.4 |
| HIGH | [CVE-2026-89407](https://avd.aquasec.com/nvd/cve-2026-89407) | Xử lý biểu thức chính quy gây tiêu tốn tài nguyên | 2.18.11, 2.21.7, 2.22.3 |
| HIGH | [CVE-2026-89425](https://avd.aquasec.com/nvd/cve-2026-89425) | Bộ đệm tăng không giới hạn khi xử lý token sai định dạng | 2.21.7, 2.22.3, 2.18.11 |

### postgresql · 42.7.4

| Mức | Mã CVE | Tóm tắt cảnh báo | Bản sửa theo Trivy |
|---|---|---|---|
| HIGH | [CVE-2025-49146](https://avd.aquasec.com/nvd/cve-2025-49146) | Xác thực liên kết kênh của trình điều khiển JDBC thiếu an toàn | 42.7.7 |
| HIGH | [CVE-2026-42198](https://avd.aquasec.com/nvd/cve-2026-42198) | Xác thực SCRAM-SHA-256 có thể gây từ chối dịch vụ phía máy khách | 42.7.11 |
| HIGH | [CVE-2026-54291](https://avd.aquasec.com/nvd/cve-2026-54291) | Hạ cấp SCRAM-SHA-256-PLUS có thể làm mất bảo vệ chống can thiệp kết nối | 42.7.12 |

### spring-boot · 3.3.5

| Mức | Mã CVE | Tóm tắt cảnh báo | Bản sửa theo Trivy |
|---|---|---|---|
| HIGH | [CVE-2025-22235](https://avd.aquasec.com/nvd/cve-2025-22235) | EndpointRequest.to() có thể khớp sai khi endpoint Actuator không được công bố | 3.3.11, 3.4.5 |
| HIGH | [CVE-2026-40973](https://avd.aquasec.com/nvd/cve-2026-40973) | Thư mục tạm dễ dự đoán có nguy cơ thực thi mã hoặc chiếm phiên | 4.0.6, 3.5.14 |

### micrometer-core · 1.13.6

| Mức | Mã CVE | Tóm tắt cảnh báo | Bản sửa theo Trivy |
|---|---|---|---|
| HIGH | [CVE-2026-40984](https://avd.aquasec.com/nvd/cve-2026-40984) | Xử lý yêu cầu HTTP có thể gây từ chối dịch vụ | 1.16.6, 1.15.12 |

### spring-core · 6.1.14

| Mức | Mã CVE | Tóm tắt cảnh báo | Bản sửa theo Trivy |
|---|---|---|---|
| HIGH | [CVE-2025-41249](https://avd.aquasec.com/nvd/cve-2025-41249) | Phát hiện annotation không chính xác trong Spring Framework | 6.2.11 |

### spring-expression · 6.1.14

| Mức | Mã CVE | Tóm tắt cảnh báo | Bản sửa theo Trivy |
|---|---|---|---|
| HIGH | [CVE-2026-41850](https://avd.aquasec.com/nvd/cve-2026-41850) | Xử lý biểu thức SpEL có thể gây từ chối dịch vụ | 7.0.8, 6.2.19 |

### spring-data-commons · 3.3.5

| Mức | Mã CVE | Tóm tắt cảnh báo | Bản sửa theo Trivy |
|---|---|---|---|
| HIGH | [CVE-2026-41716](https://avd.aquasec.com/nvd/cve-2026-41716) | Bộ nhớ đệm có thể cạn kiệt khi xử lý chuỗi đầu vào | 4.0.6, 3.5.12 |

### spring-security-crypto · 6.3.4

| Mức | Mã CVE | Tóm tắt cảnh báo | Bản sửa theo Trivy |
|---|---|---|---|
| HIGH | [CVE-2025-22228](https://avd.aquasec.com/nvd/cve-2025-22228) | BCryptPasswordEncoder không kiểm soát độ dài mật khẩu tối đa | 6.3.8, 6.4.4, 6.2.10, 6.1.14, 6.0.16, 5.8.18, 5.7.16 |

## Nguồn và giới hạn

- Trivy 0.77.0 quét ngoại tuyến lúc 22:22:18 ngày 13/12/2026 (UTC+7). Mốc Git của workspace là `a08e435`, có thay đổi M3 chưa commit.
- Danh mục CycloneDX được lập từ 73 JAR trong gói backend. M3 đối chiếu SHA-256 của 72 JAR với cache Maven và nhận diện `spring-boot-jarmode-tools` theo tên tệp. Trivy cảnh báo danh mục lập bên ngoài có thể ảnh hưởng độ chính xác.
- Báo cáo gốc có 96 cảnh báo. Tệp này chỉ bao gồm 46 CVE Critical và High theo phạm vi bàn giao. Còn 35 Medium và 15 Low ngoài danh sách.
- Tệp cục bộ `backend/target/payroll-bom.cdx.json` và `backend/target/payroll-sca.json` có thể mất khi dọn build. Danh sách trên đủ để đối chiếu từng mã khi M2 nhận riêng tệp Markdown này. Xem thêm [nhật ký kiểm chứng M3](MEMBER_3_TRACKING.md#L15).
- SHA-256 của `payroll-sca.json` là `56E02FA2744CA7BF9F6DBC1D600D34B0B5B49AD52A685DFBF3485B66B26AEFC2`.
