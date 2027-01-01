package com.erg.ergspringboot.authorization.internal.access;

import com.erg.ergspringboot.exception.ApiException;
import org.springframework.http.HttpStatus;

/** A refused write of the access console; {@code errors} in the envelope carries the stable code. */
public final class AccessException extends ApiException {

    public enum Code {
        ROLE_LOCKED(HttpStatus.CONFLICT, "Vai trò này bị khoá, không ai sửa được"),
        ROLE_NOT_CUSTOM(HttpStatus.CONFLICT, "Chỉ xoá được vai trò tự tạo"),
        ROLE_NOT_BUILT_IN(HttpStatus.CONFLICT, "Chỉ vai trò có sẵn mới khôi phục được mặc định"),
        ROLE_VERSION_CONFLICT(HttpStatus.CONFLICT, "Vai trò vừa được người khác sửa. Hãy tải lại rồi sửa tiếp"),
        ROLE_IN_USE(HttpStatus.CONFLICT, "Vẫn còn người hoặc nhóm giữ vai trò này"),
        ROLE_LABEL_TAKEN(HttpStatus.CONFLICT, "Đã có vai trò tên này"),
        UNKNOWN_ACTION(HttpStatus.UNPROCESSABLE_ENTITY, "Có công tắc quyền không tồn tại"),
        SCOPE_TYPE_INVALID(HttpStatus.UNPROCESSABLE_ENTITY, "Loại phạm vi không hợp lệ"),
        SCOPE_NOT_ALLOWED_FOR_ROLE(HttpStatus.UNPROCESSABLE_ENTITY, "Vai trò này không được cấp ở loại phạm vi đã chọn"),
        SCOPE_NOT_FOUND(HttpStatus.UNPROCESSABLE_ENTITY, "Không tìm thấy trung tâm, trường hoặc lớp đã chọn"),
        EXPIRY_IN_PAST(HttpStatus.UNPROCESSABLE_ENTITY, "Ngày hết hạn phải ở sau hiện tại"),
        EXPIRY_REQUIRED_FOR_EXTERNAL(HttpStatus.UNPROCESSABLE_ENTITY, "Người ngoài công ty phải có ngày hết hạn"),
        WRITE_ROLE_FOR_EXTERNAL(HttpStatus.UNPROCESSABLE_ENTITY,
                "Vai trò này sửa được dữ liệu; cấp cho người ngoài công ty cần Admin hệ thống xác nhận"),
        ROLE_HELD_BY_EXTERNAL(HttpStatus.UNPROCESSABLE_ENTITY,
                "Vai trò này đang có người ngoài công ty giữ nên chỉ được xem. Hãy thu hồi của họ trước khi bật quyền sửa"),
        ROLE_NOT_FOR_GROUPS(HttpStatus.UNPROCESSABLE_ENTITY,
                "Giáo viên và Học sinh phải cấp cho từng người, không cấp qua nhóm"),
        GRANT_EXCEEDS_OWN_ACCESS(HttpStatus.FORBIDDEN, "Bạn không thể cấp quyền mà chính bạn không có"),
        SELF_GRANT_NOT_ALLOWED(HttpStatus.FORBIDDEN, "Bạn không thể tự đổi quyền của mình"),
        EXCLUSIVE_ROLE_CONFLICT(HttpStatus.CONFLICT, "Vai trò này không được kèm vai trò khác"),
        DUPLICATE_GRANT(HttpStatus.CONFLICT, "Người hoặc nhóm này đã có vai trò đó ở phạm vi đó"),
        GRANT_NOT_EDITABLE(HttpStatus.CONFLICT, "Quyền này không đặt được ngày hết hạn. Hãy thu hồi rồi cấp lại"),
        LAST_ADMIN(HttpStatus.CONFLICT, "Phải còn ít nhất một Admin hệ thống đang hoạt động"),
        GROUP_NAME_TAKEN(HttpStatus.CONFLICT, "Đã có nhóm tên này");

        private final HttpStatus status;
        private final String text;

        Code(HttpStatus status, String text) {
            this.status = status;
            this.text = text;
        }
    }

    private final Code reason;

    public AccessException(Code reason) {
        super(reason.status, reason.name(), "Access rule", reason.text);
        this.reason = reason;
    }

    public Code reason() {
        return reason;
    }
}
