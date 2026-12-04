package com.example.sentiment.dto;

/**
 * 수집 1회 실행의 결과.
 * 예외를 삼키고 항상 "완료"를 돌려주던 이전 방식과 달리, 호출자(컨트롤러·스케줄러·헬스체크)가
 * 실제로 무슨 일이 있었는지 구분할 수 있게 한다.
 */
public record ScrapeResult(Status status, int savedCount, String message) {

    public enum Status {
        /** 신규 기사를 채점·저장하고 지수를 갱신함 */
        COMPLETED,
        /** 목록은 정상적으로 읽었지만 새 기사가 없음 */
        NO_NEW_ARTICLES,
        /** 이미 다른 수집이 실행 중이라 이번 요청은 건너뜀 */
        SKIPPED_ALREADY_RUNNING,
        /** 기사 목록 셀렉터에 아무것도 걸리지 않음: 네이버 페이지 구조 변경 의심 */
        LAYOUT_CHANGED,
        /** 네트워크·DB 등 예외로 실패 */
        FAILED,
        /** 수동 실행 쿨다운에 걸려 실행하지 않음 */
        RATE_LIMITED,
        /** 관리자 토큰이 없거나 틀려 실행하지 않음 */
        UNAUTHORIZED
    }

    public static ScrapeResult completed(int savedCount) {
        return new ScrapeResult(Status.COMPLETED, savedCount, "신규 기사 " + savedCount + "건을 분석해 저장했습니다.");
    }

    public static ScrapeResult noNewArticles() {
        return new ScrapeResult(Status.NO_NEW_ARTICLES, 0, "새 기사가 없습니다.");
    }

    public static ScrapeResult skippedAlreadyRunning() {
        return new ScrapeResult(Status.SKIPPED_ALREADY_RUNNING, 0, "이미 수집이 진행 중입니다.");
    }

    public static ScrapeResult layoutChanged(String location) {
        return new ScrapeResult(Status.LAYOUT_CHANGED, 0, "기사 목록을 찾지 못했습니다. 페이지 구조가 바뀌었을 수 있습니다: " + location);
    }

    public static ScrapeResult failed(String reason) {
        return new ScrapeResult(Status.FAILED, 0, "수집에 실패했습니다: " + reason);
    }

    public static ScrapeResult rateLimited(long retryAfterSeconds) {
        return new ScrapeResult(Status.RATE_LIMITED, 0, "잠시 후 다시 시도하세요. " + retryAfterSeconds + "초 뒤에 실행할 수 있습니다.");
    }

    public static ScrapeResult unauthorized() {
        return new ScrapeResult(Status.UNAUTHORIZED, 0, "관리자 토큰이 없거나 일치하지 않습니다.");
    }

    /** 수집 파이프라인이 정상 동작했는지(새 기사 유무와 무관). 헬스체크 판단에 쓴다. */
    public boolean healthy() {
        return status == Status.COMPLETED || status == Status.NO_NEW_ARTICLES || status == Status.SKIPPED_ALREADY_RUNNING;
    }
}
