## MODULE: Chấm công và hiện diện (attendance) · M3

Phạm vi backend theo docs/TEAM_MODULE_SPLIT.md §Member 3, Slice 2–3. Các đường dẫn nguồn bên dưới tính từ docs/. Nhân viên ghi nhận công theo ca, quản lý xem hiện diện và quyết định giải trình trong phạm vi được giao. M1 sở hữu Android, M2 sở hữu danh tính, lịch, duyệt và audit. Checkbox do người dùng quản lý.

### 1. Danh tính và xác minh

- [ ] 1.1. Nhân viên chỉ đọc và ghi công của chính mình theo tenant và tài khoản đã xác thực, trên thiết bị đang liên kết. (Nguồn: BUSINESS_MODULES.md §EMPLOYEE, BR-003)
- [ ] 1.2. Chỉ nhận check-in cho ca được xếp của nhân viên tại chi nhánh tương ứng. (Nguồn: ARCHITECTURE_MAP.md §2.1, API_CONTRACTS.md §D)
- [ ] 1.3. Check-in, check-out và TEMP_IN phải ở trong bán kính, GPS không giả lập và BSSID hợp lệ. Hai thao tác sau dùng chi nhánh lưu trên phiên. (Nguồn: BUSINESS_MODULES.md §BR-001)
- [ ] 1.4. Cả ba thao tác và TEMP_OUT phải được xác minh bằng bằng chứng ký mới đúng người, thiết bị và thao tác, qua liveness và so khớp 1:1 trên máy chủ đạt ít nhất 0,85. (Nguồn: BUSINESS_MODULES.md §BR-001, API_CONTRACTS.md §B, §D)
- [ ] 1.5. Sự kiện công không lưu ảnh, vector, chữ ký hay điểm do máy khách gửi. Log không lộ dữ liệu nhạy cảm. (Nguồn: BUSINESS_MODULES.md §BR-002, API_CONTRACTS.md §B)
- [ ] 1.6. API M3 giới hạn JSON ở 64 KiB, quá giới hạn trả 413 PAYLOAD_TOO_LARGE. (Nguồn: API_CONTRACTS.md §D)

### 2. Vòng đời phiên và hiện diện

- [ ] 2.1. Check-in thành công mở một phiên duy nhất cho ca, trả mã phiên và chính sách nghỉ. Hai lượt đồng thời không tạo công trùng. (Nguồn: ARCHITECTURE_MAP.md §2.1, AGENTS.md tại gốc §Peak-Hour Concurrency)
- [ ] 2.2. Nhân viên làm ca gãy được vào ca kế sau khi ra ca trước cùng ngày. Qua nửa đêm vẫn tiếp tục đúng phiên đang mở. (Nguồn: BUSINESS_MODULES.md §TC-003, TC-004)
- [ ] 2.3. Thiết bị mới đã liên kết lấy đúng phiên mở qua active-session, không có phiên trả data null. (Nguồn: API_CONTRACTS.md §D)
- [ ] 2.4. FIXED_WINDOW nhận biết khoảng nghỉ theo lịch. Chỉ FLEXIBLE_DURATION cho phép bắt đầu và kết thúc nghỉ thủ công. (Nguồn: API_CONTRACTS.md §D, ARCHITECTURE_MAP.md §3)
- [ ] 2.5. TEMP_OUT yêu cầu lý do và chuyển sang tạm vắng. TEMP_IN hợp lệ kết thúc tạm vắng. (Nguồn: BUSINESS_MODULES.md §BR-001, ARCHITECTURE_MAP.md §3)
- [ ] 2.6. Khi bật heartbeat, ra ngoài vùng lúc làm việc chuyển sang OUT_OF_BOUNDS và quay lại vùng khôi phục hiện diện. Tắt heartbeat không phát sinh vi phạm. (Nguồn: BUSINESS_MODULES.md §FR-004, ARCHITECTURE_MAP.md §3)
- [ ] 2.7. Heartbeat khi nghỉ cố định, nghỉ linh hoạt hoặc ra ngoài có phép không ghi vi phạm. (Nguồn: BUSINESS_MODULES.md §BR-004)
- [ ] 2.8. Check-out hợp lệ kết thúc đúng phiên. Phiên quên check-out được tự đóng sang PENDING_CORRECTION. (Nguồn: ARCHITECTURE_MAP.md §3)
- [ ] 2.9. Nhân viên xem cảnh báo vi phạm của mình để giải trình qua GET /api/v1/attendance/violations. (Nguồn: API_CONTRACTS.md §F, BUSINESS_MODULES.md §EMPLOYEE)
- [ ] 2.10. Dữ liệu hiện diện theo ca phục vụ MANAGER trong chi nhánh được giao và OWNER trong tổ chức, không lộ dữ liệu ngoài phạm vi. (Nguồn: API_CONTRACTS.md §F, BUSINESS_MODULES.md §MANAGER, OWNER, BR-003)
- [ ] 2.11. Nhân viên đến sau giờ bắt đầu ca vẫn check-in được khi đáp ứng các điều kiện hợp lệ của ca. Hệ thống lưu giờ quét thực tế, kể cả khi sự kiện hợp lệ được đồng bộ sau. (Nguồn: Quyết định của Huy trong trao đổi attendance ngày 13/12/2026 về phương án check-in muộn)
- [ ] 2.12. Doanh nghiệp cấu hình số phút dung sai đi muộn. Check-in vượt ngưỡng so với giờ bắt đầu ca được đánh dấu đi muộn để nhân viên có thể giải trình. Check-in trong hoặc đúng ngưỡng không bị đánh dấu. (Nguồn: Quyết định của Huy trong trao đổi attendance ngày 13/12/2026 về phương án check-in muộn)
- [ ] 2.13. Từ khi bắt đầu ca đã xếp, bảng hiện diện hiển thị Chưa ghi nhận check-in nếu máy chủ chưa nhận check-in hợp lệ. Khi nhận được check-in hợp lệ trong hạn đồng bộ, hệ thống dùng giờ quét để cập nhật hiện diện và xét đi muộn. (Nguồn: Quyết định của Huy trong trao đổi attendance ngày 13/12/2026 về thiếu check-in và vắng mặt)
- [ ] 2.14. Sau khi hết hạn đồng bộ 24 giờ tính từ giờ kết thúc ca theo lịch, ca vẫn được phân, chưa có check-in và không có thông tin nghỉ hoặc đổi ca hợp lệ được đưa vào danh sách Cần xác minh vắng mặt. (Nguồn: Quyết định của Huy trong trao đổi attendance ngày 13/12/2026 về thiếu check-in và vắng mặt)
- [ ] 2.15. Chỉ ghi nhận Vắng mặt khi quản lý có quyền xác nhận. Nhân viên thực tế có làm việc nhưng quên check-in có thể gửi đơn giải trình công cho ca đó. (Nguồn: Quyết định của Huy trong trao đổi attendance ngày 13/12/2026 về thiếu check-in và vắng mặt)
- [ ] 2.16. Với ca có giờ kết thúc cố định, doanh nghiệp cấu hình riêng số phút dung sai về sớm theo ca. Check-out hợp lệ vẫn ghi giờ ra thực tế và chỉ đánh dấu Về sớm khi số phút ra trước giờ kết thúc ca vượt dung sai. Với ca giờ làm linh hoạt, xét quy tắc đủ giờ của ca trước khi kết luận. (Nguồn: Quyết định của Huy trong trao đổi attendance ngày 13/12/2026 về về sớm và quá giờ)
- [ ] 2.17. Với nghỉ linh hoạt, hệ thống cộng thời lượng thực tế của các lượt nghỉ trong cùng ca và đánh dấu Nghỉ quá giờ khi tổng thời lượng vượt số phút nghỉ cấu hình cho ca. (Nguồn: Quyết định của Huy trong trao đổi attendance ngày 13/12/2026 về về sớm và quá giờ)
- [ ] 2.18. Với nghỉ cố định, hệ thống tiếp tục theo dõi hiện diện theo cấu hình ca sau khi hết khung nghỉ. Chỉ hết khung nghỉ chưa đủ căn cứ để đánh dấu Nghỉ quá giờ. (Nguồn: Quyết định của Huy trong trao đổi attendance ngày 13/12/2026 về về sớm và quá giờ, BUSINESS_MODULES.md §BR-004)
- [ ] 2.19. Ca có thể cấu hình số phút tối đa cho mỗi lượt ra ngoài tạm thời. Khi tới mốc mà máy chủ chưa ghi nhận lượt quay lại, app hiển thị thông tin chưa ghi nhận trở về. TEMP_IN hợp lệ vẫn được nhận sau mốc. Khi nhận TEMP_IN, so thời gian thực tế giữa TEMP_OUT và TEMP_IN với giới hạn để đánh dấu số phút vượt. Nếu ca không cấu hình giới hạn, chỉ ghi thời lượng ra ngoài. (Nguồn: Quyết định của Huy trong trao đổi attendance ngày 13/12/2026 về về sớm và quá giờ)
- [ ] 2.20. Với sự kiện hợp lệ được đồng bộ muộn, hệ thống xét về sớm, nghỉ quá giờ và ra ngoài quá giờ theo giờ thực tế của sự kiện. Các cảnh báo hỗ trợ đối chiếu và không tự đổi chính sách tính công của ca. (Nguồn: Quyết định của Huy trong trao đổi attendance ngày 13/12/2026 về về sớm và quá giờ)
- [ ] 2.21. Với ca bật theo dõi, hệ thống dùng chu kỳ heartbeat của cấu hình ca, mặc định 3 phút. (Nguồn: Quyết định của Huy trong trao đổi attendance ngày 13/12/2026 về heartbeat, DATABASE_ERD.md §scheduling)
- [ ] 2.22. Trong thời gian theo dõi hiện diện, tín hiệu ngoài vùng hợp lệ đầu tiên nhắc nhân viên kiểm tra. Hai heartbeat hợp lệ liên tiếp cùng báo ngoài vùng mới ghi một lần vượt vùng. Các tín hiệu ngoài vùng tiếp theo cập nhật lần đó và tín hiệu hợp lệ trong vùng kết thúc cảnh báo. Trong giờ nghỉ hoặc lúc ra ngoài có phép áp dụng 2.7. (Nguồn: Quyết định của Huy trong trao đổi attendance ngày 13/12/2026 về cảnh báo vượt vùng)
- [ ] 2.23. Sau hai chu kỳ dự kiến không nhận được heartbeat trong thời gian theo dõi, bảng quản lý hiển thị Mất tín hiệu và thời điểm cập nhật cuối nếu có. Hệ thống giữ lịch sử vượt vùng đã xác nhận và đánh dấu khoảng thiếu tín hiệu là chưa xác định. (Nguồn: Quyết định của Huy trong trao đổi attendance ngày 13/12/2026 về mất tín hiệu)
- [ ] 2.24. Heartbeat hợp lệ đồng bộ muộn được đối chiếu theo giờ ghi nhận thực tế. Bảng hiện diện dùng tín hiệu mới nhất còn hợp lệ để hiển thị trạng thái hiện tại. (Nguồn: Quyết định của Huy trong trao đổi attendance ngày 13/12/2026 về heartbeat đồng bộ muộn)
- [ ] 2.25. Khi chấm công bị từ chối, ứng dụng hiển thị lý do và hướng xử lý theo lỗi, cho thử lại theo đúng điều kiện xác minh. Nếu giờ công vẫn thiếu, nhân viên có thể mở luồng giải trình. Lượt bị từ chối không tạo giờ công. (Nguồn: Quyết định của Huy trong trao đổi attendance ngày 13/12/2026 về chấm công bị từ chối)
- [ ] 2.26. Cảnh báo vượt vùng, mất tín hiệu hoặc chấm công bị từ chối không tự kết thúc ca, kết luận vắng mặt hoặc trừ công. (Nguồn: Quyết định của Huy trong trao đổi attendance ngày 13/12/2026 về xử lý cảnh báo)

- [ ] 2.27. Nhân viên thấy chính sách nghỉ của ca, khung giờ cố định hoặc thời lượng nghỉ linh hoạt đã dùng và còn lại. Các nút nghỉ chỉ khả dụng khi phiên cho phép. (Nguồn: duyệt giao diện M3 ngày 18/12/2026 và 2.4, 2.17–2.18)
- [ ] 2.28. Nhân viên thấy số lượt ra ngoài đã dùng, còn lại, giới hạn mỗi lượt, giờ đi và hạn trở về nếu có. Hết lượt chặn lượt ra ngoài tiếp theo và vẫn cho phép trở về. (Nguồn: duyệt giao diện M3 ngày 18/12/2026 và 2.19)
- [ ] 2.29. Ứng dụng hiển thị và gửi nhắc nhở trước khi hết giờ nghỉ 5 phút, trước hạn trở về 2 phút, khi đến hạn và khi quá giờ theo chính sách của phiên. (Nguồn: duyệt giao diện và mốc thông báo M3 ngày 18/12/2026 và 2.17–2.19)
- [ ] 2.30. Khi mở lại ứng dụng trong ca, nhân viên tiếp tục thấy thời gian và trạng thái giám sát. Nhân viên được thông báo khi ra khỏi vùng, quay lại hoặc mất tín hiệu theo cấu hình giám sát. (Nguồn: duyệt giao diện và API phiên đang mở M3 ngày 18/12/2026 và 2.21–2.24)

### 3. Đồng bộ và chống ghi trùng

- [ ] 3.1. Mỗi sự kiện có eventId UUID. Nếu gửi Idempotency-Key cho sự kiện thì phải khớp eventId. Gửi lại cùng sự kiện chỉ ghi một lần. (Nguồn: API_CONTRACTS.md §D, BUSINESS_MODULES.md §BR-005)
- [ ] 3.2. Check-in đi trước, sự kiện sau nối đúng phiên bằng sessionId hoặc clientSessionId. Các sự kiện trước tự đóng gửi bù đúng thứ tự bổ sung lịch sử mà không mở lại ca. (Nguồn: API_CONTRACTS.md §D, BUSINESS_MODULES.md §TC-005)
- [ ] 3.3. Kiểm soát lệch giờ quét theo đồng hồ máy chủ. Check-in/out mới nhận đúng hạn kết thúc ca cộng 24 giờ vẫn được xét, quá hạn trả 422 OFFLINE_SYNC_EXPIRED. (Nguồn: TEAM_MODULE_SPLIT.md §Slice 2, API_CONTRACTS.md §D)
- [ ] 3.4. Gửi lại sự kiện đã ghi nhận đúng hạn nhận kết quả cũ cả khi đã hết hạn. (Nguồn: BUSINESS_MODULES.md §BR-005, TC-010)
- [ ] 3.5. Check-out hợp lệ đến sau tự đóng trong hạn cập nhật theo giờ quét nếu còn được sửa. (Nguồn: BUSINESS_MODULES.md §TC-010)
- [ ] 3.6. Nếu đã duyệt điều chỉnh hoặc chốt, giữ nguyên giờ công và chuyển quản lý xem xét với PENDING_REVIEW, không buộc nhân viên nộp đơn. (Nguồn: BUSINESS_MODULES.md §TC-010, API_CONTRACTS.md §D)

### 4. Giải trình và kiểm toán

- [ ] 4.1. Nộp theo ca đã xếp kể cả khi thiếu phiên, có lý do, loại, ít nhất một giờ vào hoặc ra đề nghị. Phiên nếu có phải thuộc đúng ca. (Nguồn: BUSINESS_MODULES.md §FR-005, API_CONTRACTS.md §D)
- [ ] 4.2. Chỉ miễn ảnh khi đồng bộ đã quá hạn hoặc mất máy cũ và đã được duyệt đổi máy. Ảnh gửi kèm phải thuộc người nộp. (Nguồn: API_CONTRACTS.md §D)
- [ ] 4.3. Nộp với Idempotency-Key UUID nhận correctionId và PENDING, gửi lại cùng yêu cầu không tạo đơn thứ hai. (Nguồn: API_CONTRACTS.md §D)
- [ ] 4.4. Chỉ quyết định đúng quyền và đúng phiên bản mới có hiệu lực. Hai quyết định cạnh tranh chỉ một được áp dụng. (Nguồn: BUSINESS_MODULES.md §MANAGER, BR-007, API_CONTRACTS.md §D–E)
- [ ] 4.5. Chỉ duyệt mới cập nhật bảng công. Phiên chờ giải trình được kết thúc khi duyệt hoàn tất, từ chối giữ nguyên công. (Nguồn: BUSINESS_MODULES.md §FR-005, ARCHITECTURE_MAP.md §3)
- [ ] 4.6. Ghi audit bất biến gồm actor, action, resource, timestamp, result, context khi mở phiên, duyệt hoặc sửa công. Lỗi ghi audit phải hoàn tác thay đổi liên quan. (Nguồn: ARCHITECTURE_MAP.md §2.1, BUSINESS_MODULES.md §BR-006, rules/domains/security-and-auth.md §REQ-LOG-03)
- [ ] 4.7. Khi hệ thống phát hiện ca thiếu check-out, nhân viên nhận thông báo trong app có thông tin ca, hạn nộp và lối vào màn hình giải trình. (Nguồn: Quyết định của Huy trong trao đổi attendance ngày 13/12/2026 về hạn nộp và ngoại lệ)
- [ ] 4.8. Luồng nộp thông thường mở trong 48 giờ kể từ lúc thông báo giải trình xuất hiện trong app. Sau mốc này, nhân viên có thể yêu cầu xem xét quá hạn trên cùng màn hình và phải ghi cả lý do sai công lẫn lý do nộp trễ. Hạn đồng bộ offline áp dụng riêng theo 3.3. (Nguồn: Quyết định của Huy trong trao đổi attendance ngày 13/12/2026 về hạn nộp và ngoại lệ)
- [ ] 4.9. Người có quyền xem giờ công hiện có, giờ đề nghị, thời điểm thông báo và thời điểm nộp, rồi xem xét lý do nộp trễ và căn cứ sửa công trong cùng một quyết định. Khi từ chối ngoại lệ, giữ nguyên dữ liệu công và trả lý do cho nhân viên. (Nguồn: Quyết định của Huy trong trao đổi attendance ngày 13/12/2026 về hạn nộp và ngoại lệ)
- [ ] 4.10. Ngoại lệ đang chờ duyệt không tự giữ lại kỳ chốt công. Nếu ngoại lệ được duyệt khi kỳ công đã khóa, xử lý theo quy trình điều chỉnh kỳ đã khóa. (Nguồn: Quyết định của Huy trong trao đổi attendance ngày 13/12/2026 về hạn nộp và ngoại lệ)
- [ ] 4.11. Khi lập đơn giải trình quá hạn, nhân viên có thể đính kèm nhiều bằng chứng liên quan trong cùng đơn để làm rõ giờ công đề nghị sửa hoặc lý do nộp trễ. Người có quyền duyệt xem được các bằng chứng của đơn. Quy tắc ảnh bắt buộc và miễn ảnh theo 4.2 vẫn áp dụng. (Nguồn: Yêu cầu của Huy trong trao đổi attendance ngày 13/12/2026 về việc nhân viên có thể bổ sung bằng chứng để giải trình)
- [ ] 4.12. Nếu máy chủ đã có một mốc chấm công thực tế, nhân viên có thể đề nghị bổ sung riêng mốc còn thiếu. Nếu chưa có cả hai mốc, nhân viên vẫn có thể nộp đơn với một mốc và bổ sung mốc còn lại trên cùng đơn khi quản lý có quyền yêu cầu. Áp dụng cho cả đơn trong hạn và đơn quá hạn. (Nguồn: Quyết định của Huy trong trao đổi attendance ngày 13/12/2026 về đơn thiếu giờ vào hoặc giờ ra)
- [ ] 4.13. Với đơn bổ sung mốc giờ còn thiếu, quản lý có quyền xác minh các mốc giờ công trước khi duyệt ghi công. Nếu chưa đủ hai mốc giờ thực tế đã được ghi nhận hoặc xác minh thì bảng công giữ nguyên. Hệ thống không tự dùng giờ theo lịch để điền mốc còn thiếu. (Nguồn: Quyết định của Huy trong trao đổi attendance ngày 13/12/2026 về đơn thiếu giờ vào hoặc giờ ra)
