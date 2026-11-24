package com.sharedledger.global.error;

import org.springframework.http.HttpStatus;

import lombok.Getter;
import lombok.RequiredArgsConstructor;

/**
 * API 오류 코드. 코드 문자열(enum 이름)은 프론트엔드와의 계약이므로 변경 시 docs/API.md 를 함께 갱신한다.
 * 도메인별 코드는 해당 STEP 에서 추가한다.
 */
@Getter
@RequiredArgsConstructor
public enum ErrorCode {

    // 공통
    INVALID_REQUEST(HttpStatus.BAD_REQUEST, "잘못된 요청입니다."),
    VALIDATION_FAILED(HttpStatus.BAD_REQUEST, "입력값을 확인해 주세요."),
    UNAUTHORIZED(HttpStatus.UNAUTHORIZED, "로그인이 필요합니다."),
    FORBIDDEN(HttpStatus.FORBIDDEN, "이 작업을 수행할 권한이 없습니다."),
    NOT_FOUND(HttpStatus.NOT_FOUND, "요청한 정보를 찾을 수 없습니다."),
    METHOD_NOT_ALLOWED(HttpStatus.METHOD_NOT_ALLOWED, "지원하지 않는 요청 방식입니다."),
    CONCURRENT_MODIFICATION(HttpStatus.CONFLICT, "다른 사용자가 먼저 수정했습니다. 새로고침 후 다시 시도해 주세요."),
    DATA_INTEGRITY_VIOLATION(HttpStatus.CONFLICT, "데이터 제약 조건에 위배되어 처리할 수 없습니다."),
    INTERNAL_ERROR(HttpStatus.INTERNAL_SERVER_ERROR, "일시적인 오류가 발생했습니다. 잠시 후 다시 시도해 주세요."),
    TOO_MANY_REQUESTS(HttpStatus.TOO_MANY_REQUESTS, "요청이 너무 많습니다. 잠시 후 다시 시도해 주세요."),
    LOGIN_TEMPORARILY_LOCKED(HttpStatus.TOO_MANY_REQUESTS, "로그인 실패가 반복되어 잠시 로그인이 제한되었습니다."),

    // 인증·회원 (STEP 3)
    INVALID_CREDENTIALS(HttpStatus.UNAUTHORIZED, "이메일 또는 비밀번호가 올바르지 않습니다."),
    INVALID_REFRESH_TOKEN(HttpStatus.UNAUTHORIZED, "로그인이 만료되었습니다. 다시 로그인해 주세요."),
    /** 다른 탭·요청이 방금 같은 토큰을 회전시킴. 브라우저에는 이미 새 쿠키가 있으므로 쿠키를 지우지 않고 재시도시킨다. */
    REFRESH_TOKEN_ROTATED(HttpStatus.UNAUTHORIZED, "로그인 정보가 방금 갱신되었습니다. 다시 시도해 주세요."),
    DUPLICATE_EMAIL(HttpStatus.CONFLICT, "이미 가입된 이메일입니다."),
    PASSWORD_MISMATCH(HttpStatus.BAD_REQUEST, "현재 비밀번호가 올바르지 않습니다."),
    SAME_AS_CURRENT_PASSWORD(HttpStatus.BAD_REQUEST, "새 비밀번호가 현재 비밀번호와 같습니다."),
    PASSWORD_RESET_TOKEN_INVALID(HttpStatus.BAD_REQUEST, "링크가 만료되었거나 이미 사용되었습니다. 비밀번호 재설정을 다시 요청해 주세요."),
    ADMIN_TRANSFER_REQUIRED(HttpStatus.CONFLICT, "다른 구성원이 있는 공유 가계부의 관리자 권한을 먼저 넘겨주세요."),
    PASSWORD_NOT_SET(HttpStatus.BAD_REQUEST, "비밀번호가 없는 계정입니다. 비밀번호를 먼저 만들어 주세요."),
    PASSWORD_ALREADY_SET(HttpStatus.CONFLICT, "이미 비밀번호가 있습니다. 비밀번호 변경을 이용해 주세요."),
    PASSWORD_REQUIRES_EMAIL(HttpStatus.BAD_REQUEST, "이메일이 없는 계정은 비밀번호로 로그인할 수 없어 비밀번호를 만들 수 없습니다."),

    // 가입 이메일 인증 (D-50)
    EMAIL_NOT_VERIFIED(HttpStatus.FORBIDDEN, "이메일 인증을 마쳐야 쓸 수 있어요. 메일함의 인증 링크를 눌러 주세요."),
    EMAIL_VERIFICATION_TOKEN_INVALID(HttpStatus.BAD_REQUEST, "링크가 만료되었거나 이미 사용되었습니다. 인증 메일을 다시 받아 주세요."),
    EMAIL_VERIFICATION_TOO_SOON(HttpStatus.TOO_MANY_REQUESTS, "인증 메일을 방금 보냈어요."),

    // 간편 로그인 (V2, D-37·D-38). 콜백 오류는 /oauth/result?code=... 로 프론트에 전달된다
    OAUTH_PROVIDER_DISABLED(HttpStatus.NOT_FOUND, "지금은 사용할 수 없는 로그인 방법입니다."),
    OAUTH_STATE_INVALID(HttpStatus.BAD_REQUEST, "로그인 요청이 만료되었거나 올바르지 않습니다. 처음부터 다시 시도해 주세요."),
    OAUTH_CANCELLED(HttpStatus.BAD_REQUEST, "로그인을 취소했어요."),
    OAUTH_PROVIDER_ERROR(HttpStatus.BAD_GATEWAY, "로그인 서비스와 연결하지 못했습니다. 잠시 후 다시 시도해 주세요."),
    /** 확인된 이메일이 이미 다른 계정의 이메일 — 자동으로 합치지 않는다 (D-37) */
    OAUTH_EMAIL_IN_USE(HttpStatus.CONFLICT, "이 이메일로 가입한 계정이 있어요. 이메일로 로그인한 뒤 설정 > 로그인 수단에서 연결해 주세요."),
    OAUTH_ALREADY_LINKED(HttpStatus.CONFLICT, "이미 다른 계정에 연결된 소셜 계정입니다."),
    OAUTH_PROVIDER_ALREADY_LINKED(HttpStatus.CONFLICT, "같은 서비스의 다른 계정이 이미 연결되어 있습니다. 먼저 연결을 해제해 주세요."),
    OAUTH_SIGNUP_EXPIRED(HttpStatus.BAD_REQUEST, "가입 시간이 지났습니다. 처음부터 다시 시도해 주세요."),
    SOCIAL_ACCOUNT_NOT_FOUND(HttpStatus.NOT_FOUND, "연결된 로그인 수단을 찾을 수 없습니다."),
    LAST_LOGIN_METHOD(HttpStatus.CONFLICT, "마지막 로그인 수단은 해제할 수 없습니다. 비밀번호를 만들거나 다른 로그인 수단을 먼저 연결해 주세요."),

    // 가계부·구성원·초대 (STEP 4)
    /** 존재하지 않거나 접근 권한이 없는 가계부 — 존재 여부를 노출하지 않기 위해 둘 다 404 */
    BOOK_NOT_FOUND(HttpStatus.NOT_FOUND, "가계부를 찾을 수 없습니다."),
    PERSONAL_BOOK_RESTRICTED(HttpStatus.BAD_REQUEST, "개인 가계부에서는 할 수 없는 작업입니다."),
    MEMBER_NOT_FOUND(HttpStatus.NOT_FOUND, "구성원을 찾을 수 없습니다."),
    LAST_ADMIN(HttpStatus.CONFLICT, "마지막 관리자입니다. 다른 구성원에게 관리자 권한을 먼저 넘겨주세요."),
    CANNOT_TARGET_SELF(HttpStatus.BAD_REQUEST, "자기 자신에게는 할 수 없는 작업입니다."),
    ALREADY_MEMBER(HttpStatus.CONFLICT, "이미 참여 중인 가계부입니다."),
    ALREADY_INVITED(HttpStatus.CONFLICT, "이미 초대한 사용자입니다."),
    INVITEE_NOT_FOUND(HttpStatus.NOT_FOUND, "해당 이메일로 가입한 사용자를 찾을 수 없습니다."),
    INVITATION_NOT_FOUND(HttpStatus.NOT_FOUND, "초대를 찾을 수 없습니다."),
    INVITATION_EXPIRED(HttpStatus.GONE, "만료되었거나 더 이상 사용할 수 없는 초대입니다."),

    // 거래·카테고리·결제 수단 (STEP 5)
    /** 없거나, 삭제됐거나, 남의 PRIVATE 거래 — 존재 여부를 노출하지 않는다 */
    TRANSACTION_NOT_FOUND(HttpStatus.NOT_FOUND, "거래를 찾을 수 없습니다."),
    TRANSACTION_LOCKED_BY_SETTLEMENT(HttpStatus.CONFLICT, "정산에 포함된 거래는 수정하거나 삭제할 수 없습니다. 정산을 취소한 뒤 다시 시도해 주세요."),
    INVALID_AMOUNT(HttpStatus.BAD_REQUEST, "금액은 1원 이상 10억 원 이하의 원 단위로 입력해 주세요."),
    INVALID_SHARES(HttpStatus.BAD_REQUEST, "부담자 정보를 확인해 주세요."),
    SHARE_AMOUNT_MISMATCH(HttpStatus.BAD_REQUEST, "부담 금액의 합계가 거래 금액과 같아야 합니다."),
    SHARE_RATIO_MISMATCH(HttpStatus.BAD_REQUEST, "부담 비율의 합계가 100%여야 합니다."),
    INVALID_PARTICIPANT(HttpStatus.BAD_REQUEST, "결제자와 부담자는 이 가계부의 구성원이어야 합니다."),
    INVALID_CATEGORY(HttpStatus.BAD_REQUEST, "사용할 수 없는 카테고리입니다."),
    INVALID_PAYMENT_METHOD(HttpStatus.BAD_REQUEST, "사용할 수 없는 결제 수단입니다."),
    INVALID_DATE_RANGE(HttpStatus.BAD_REQUEST, "조회 기간을 확인해 주세요. (최대 1년)"),
    CATEGORY_NOT_FOUND(HttpStatus.NOT_FOUND, "카테고리를 찾을 수 없습니다."),
    PAYMENT_METHOD_NOT_FOUND(HttpStatus.NOT_FOUND, "결제 수단을 찾을 수 없습니다."),
    DUPLICATE_NAME(HttpStatus.CONFLICT, "같은 이름이 이미 있습니다."),

    // 예산·정산 (STEP 7)
    BUDGET_NOT_FOUND(HttpStatus.NOT_FOUND, "예산을 찾을 수 없습니다."),
    BUDGET_ALREADY_EXISTS(HttpStatus.CONFLICT, "이미 예산이 설정된 달입니다."),
    NOTHING_TO_SETTLE(HttpStatus.BAD_REQUEST, "기간 안에 정산할 공유 지출이 없습니다."),
    SETTLEMENT_NOT_FOUND(HttpStatus.NOT_FOUND, "정산을 찾을 수 없습니다."),
    INVALID_SETTLEMENT_STATUS(HttpStatus.CONFLICT, "현재 상태에서는 할 수 없는 작업입니다."),

    // 명세서 가져오기 (V2.0 2단계, D-35·D-36). 파일 내용은 메시지에 담지 않는다
    IMPORT_FILE_EMPTY(HttpStatus.BAD_REQUEST, "빈 파일입니다. 내려받은 명세서 파일을 다시 확인해 주세요."),
    IMPORT_FILE_TOO_LARGE(HttpStatus.BAD_REQUEST, "파일이 너무 큽니다. 5MB 이하 파일만 올릴 수 있어요. 기간을 나눠 내려받아 주세요."),
    IMPORT_FILE_UNSUPPORTED(HttpStatus.BAD_REQUEST, "읽을 수 없는 형식입니다. 엑셀(xlsx·xls) 또는 CSV 파일을 올려 주세요."),
    IMPORT_FILE_UNREADABLE(HttpStatus.BAD_REQUEST, "파일을 읽지 못했습니다. 파일이 손상되지 않았는지 확인해 주세요."),
    IMPORT_FILE_TOO_MUCH_DATA(HttpStatus.BAD_REQUEST, "파일에 내용이 너무 많아요. 필요한 시트만 남기거나 기간을 나눠 내려받아 주세요."),
    IMPORT_FILE_ENCRYPTED(HttpStatus.BAD_REQUEST, "비밀번호가 걸린 파일입니다. 엑셀에서 비밀번호를 해제하고 저장한 뒤 다시 올려 주세요."),
    IMPORT_INVALID_MAPPING(HttpStatus.BAD_REQUEST, "날짜·내용·금액 열을 확인해 주세요."),
    IMPORT_NO_ROWS(HttpStatus.BAD_REQUEST, "가져올 내역이 없습니다."),
    IMPORT_TOO_MANY_ROWS(HttpStatus.BAD_REQUEST, "한 번에 500건까지 가져올 수 있어요. 기간을 나눠 주세요."),
    IMPORT_NOT_FOUND(HttpStatus.NOT_FOUND, "가져오기 기록을 찾을 수 없습니다."),
    IMPORT_ALREADY_REVERTED(HttpStatus.CONFLICT, "이미 되돌린 가져오기입니다.");

    private final HttpStatus status;
    private final String message;
}
