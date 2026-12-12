# ADR-002 — Bằng chứng khuôn mặt có chữ ký thiết bị

## 1. Context & Problem Statement

SmartAttendance xác thực khuôn mặt 1:1 trên máy chủ và cho phép chấm công khi Android mất kết nối. Máy chủ cần phân biệt một lượt quét mới, một yêu cầu gửi lại và một lượt quét bị gắn vào thao tác khác. Mẫu khuôn mặt là dữ liệu nhạy cảm. Đăng ký lại và chấm công cần giữ tính toàn vẹn khi có yêu cầu đồng thời hoặc mất phản hồi.

## 2. Considered Options

- Gửi điểm so khớp do thiết bị tính. Android có thể làm việc ngoại tuyến nhưng máy chủ thiếu căn cứ để xác minh 1:1 và chống sửa điểm.
- Tạo thử thách từ máy chủ trước mỗi lượt quét. Máy chủ nắm được thời gian phát hành thử thách nhưng thiết bị không thể bắt đầu quét khi mất kết nối.
- Android ký bằng chứng bằng khóa gắn với thiết bị. Máy chủ xác minh chữ ký, so khớp embedding, đối chiếu tài khoản, thao tác và mã yêu cầu, rồi lưu biên nhận trong cùng giao dịch.

## 3. Decision Outcome

**Add** bằng chứng ECDSA P-256/SHA-256 có các trường được chuẩn hóa theo hợp đồng M3. Backend nhận khóa công khai đang có hiệu lực qua hợp đồng M2. Backend dùng cosine với ngưỡng `0.85` của `BR-001`. Phiên bản mô hình và kích thước vector được khai báo bằng cấu hình.

**Add** AES-256-GCM với nonce ngẫu nhiên, khóa có mã phiên bản và dữ liệu xác thực bổ sung gồm tenant, người dùng, hồ sơ, mô hình và phiên bản hồ sơ. Dùng khóa theo phiên giao dịch PostgreSQL, ràng buộc duy nhất và biên nhận để tuần tự hóa ghi cho cùng tài khoản. Quyền đăng ký lại dùng một lần cho phiên bản mẫu đã được duyệt. [Hợp đồng API](../API_CONTRACTS.md)

## 4. Rationale

Thiết bị có thể tạo và lưu bằng chứng trước khi có mạng. Chữ ký khóa các trường về danh tính, thiết bị, thao tác, mã yêu cầu, lượt quét, thời điểm và vector. Máy chủ tính điểm từ mẫu đang hoạt động. Việc ghi biên nhận cùng giao dịch với thay đổi bảo đảm retry trả kết quả đã chấp nhận, kể cả khi Android mất phản hồi.

## 5. Consequences & Trade-offs

- M1 cần ký từ khóa thiết bị và lưu nguyên bằng chứng đã ký khi retry. M2 cần xác lập khóa tin cậy, kiểm tra thiết bị còn hiệu lực và thu hồi đúng khi đổi máy. Chữ ký chứng minh sự ràng buộc với khóa. Chất lượng liveness, đồng hồ thiết bị và tín hiệu cảm biến vẫn phụ thuộc vào quá trình thu thập trên Android.
- Gói bằng chứng có mã hóa ở thiết bị thuộc M1. Backend giữ mẫu AES-GCM và biên nhận tối thiểu. Cần giữ khóa đọc cũ khi chuyển khóa ghi. Xóa dữ liệu theo tenant phải xử lý biên nhận, quyền đăng ký lại và hồ sơ trong cùng quy trình quản trị dữ liệu.
- Bằng chứng chưa gửi được xác minh với mẫu hiện hành khi tới máy chủ. Nếu đã thay phiên bản mô hình hoặc mẫu không còn khớp, nhân viên có thể gửi giải trình. Bằng chứng đã được máy chủ xác nhận lấy kết quả cũ theo mã yêu cầu.
- Có thể tắt route thực bằng cờ cấu hình khi cần rollback ứng dụng. Migration chỉ thêm bảng, cột và chỉ mục. Giữ schema và dữ liệu trong lúc rollback ứng dụng để bật lại an toàn. Mẫu lịch sử chưa có mã khóa cần quyền đăng ký lại để thay bằng mẫu có thể xác minh.
- Thay định dạng chữ ký hoặc mô hình cần phối hợp M1 và M2. Chỉ bật môi trường chạy thật sau khi đã kết nối quyền thiết bị, ghi audit và kiểm chứng trên điện thoại.

## 6. Status & Lifecycle

**Proposed — 2026-12-11.** Backend và các test dùng dữ liệu giả đã triển khai. Chuyển sang Accepted sau khi nhóm chốt hợp đồng khóa thiết bị, mô hình, phiên bản tiền xử lý và tiêu chí liveness, đồng thời nghiệm thu trên hai điện thoại. Giữ ngưỡng nghiệp vụ `0.85` cho đến khi có số liệu và đặc tả đã cập nhật.
