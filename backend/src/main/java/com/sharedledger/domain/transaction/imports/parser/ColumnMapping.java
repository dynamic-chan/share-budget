package com.sharedledger.domain.transaction.imports.parser;

/**
 * 명세서 열 지정. 열 번호는 0부터, 없으면 null.
 *
 * @param headerRow  머리글 행 번호 (없으면 -1 — 첫 행부터 자료)
 * @param date       날짜 (필수)
 * @param title      내용·가맹점 (필수)
 * @param amount     금액 한 열 (카드). withdrawal·deposit 과 함께 쓰지 않는다
 * @param withdrawal 출금 (은행, 지출)
 * @param deposit    입금 (은행, 수입)
 * @param status     취소 여부·상태 (자동 인식만, "취소"가 들어 있으면 취소 행)
 * @param kind       입금/출금 구분 (자동 인식만, 금액 한 열과 함께)
 */
public record ColumnMapping(int headerRow, Integer date, Integer title, Integer amount,
                            Integer withdrawal, Integer deposit, Integer status, Integer kind) {

    /** 필수 열이 다 있고, 금액은 한 열 또는 출금/입금 중 한 방식만 */
    public boolean isComplete() {
        boolean single = amount != null && withdrawal == null && deposit == null;
        boolean split = amount == null && (withdrawal != null || deposit != null);
        return date != null && title != null && (single || split);
    }

    /** 사용자가 고른 열이 표 범위 안인지 */
    public boolean fitsWithin(int columnCount, int rowCount) {
        return headerRow >= -1 && headerRow < rowCount
                && inRange(date, columnCount) && inRange(title, columnCount) && inRange(amount, columnCount)
                && inRange(withdrawal, columnCount) && inRange(deposit, columnCount)
                && inRange(status, columnCount) && inRange(kind, columnCount);
    }

    private static boolean inRange(Integer column, int count) {
        return column == null || (column >= 0 && column < count);
    }
}
