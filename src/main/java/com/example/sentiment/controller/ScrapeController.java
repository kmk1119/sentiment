package com.example.sentiment.controller;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.Duration;
import java.util.Optional;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RestController;

import com.example.sentiment.dto.ScrapeResult;
import com.example.sentiment.service.ScrapingService;

/**
 * 수동 수집 트리거.
 *
 * <ul>
 *   <li>상태를 바꾸고 비용(Gemini 호출)이 드는 작업이라 GET이 아닌 POST로만 받는다.
 *       GET이면 링크 미리보기·크롤러·브라우저 프리페치만으로도 실행된다.</li>
 *   <li>{@code scrape.admin-token}이 설정돼 있으면 {@code X-Admin-Token} 헤더가 일치해야 한다.
 *       로컬 개발처럼 비어 있으면 인증 없이 열어 둔다.</li>
 *   <li>전역 쿨다운으로 수동 실행 빈도를 제한하고, 이미 수집 중이면 409로 알린다.</li>
 * </ul>
 */
@RestController
public class ScrapeController {

    static final String TOKEN_HEADER = "X-Admin-Token";

    private final ScrapingService scrapingService;
    private final ManualScrapeLimiter limiter;
    private final byte[] adminToken;

    public ScrapeController(ScrapingService scrapingService,
                            ManualScrapeLimiter limiter,
                            @Value("${scrape.admin-token:}") String adminToken) {
        this.scrapingService = scrapingService;
        this.limiter = limiter;
        this.adminToken = adminToken.isBlank() ? null : adminToken.getBytes(StandardCharsets.UTF_8);
    }

    @PostMapping("/scrape")
    public ResponseEntity<ScrapeResult> scrape(
            @RequestHeader(value = TOKEN_HEADER, required = false) String token) {

        if (!authorized(token)) {
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED)
                    .body(ScrapeResult.unauthorized());
        }

        // 쿨다운을 소모하기 전에 실행 중인지 먼저 본다(스케줄러가 돌고 있을 때 쿨다운만 날리지 않도록)
        if (scrapingService.isRunning()) {
            return ResponseEntity.status(HttpStatus.CONFLICT).body(ScrapeResult.skippedAlreadyRunning());
        }

        Optional<Duration> retryAfter = limiter.tryAcquire();
        if (retryAfter.isPresent()) {
            long seconds = Math.max(1, (retryAfter.get().toMillis() + 999) / 1000);
            return ResponseEntity.status(HttpStatus.TOO_MANY_REQUESTS)
                    .header(HttpHeaders.RETRY_AFTER, String.valueOf(seconds))
                    .body(ScrapeResult.rateLimited(seconds));
        }

        ScrapeResult result = scrapingService.scrapeNews();
        return ResponseEntity.status(toHttpStatus(result)).body(result);
    }

    private boolean authorized(String token) {
        if (adminToken == null) return true;
        if (token == null) return false;
        // 길이·내용 비교 시간을 일정하게 해 타이밍으로 토큰을 추측하지 못하게 한다
        return MessageDigest.isEqual(adminToken, token.getBytes(StandardCharsets.UTF_8));
    }

    private static HttpStatus toHttpStatus(ScrapeResult result) {
        return switch (result.status()) {
            case COMPLETED, NO_NEW_ARTICLES -> HttpStatus.OK;
            case SKIPPED_ALREADY_RUNNING -> HttpStatus.CONFLICT;
            // 외부(네이버·Gemini) 의존성 실패
            case LAYOUT_CHANGED, FAILED -> HttpStatus.BAD_GATEWAY;
            case RATE_LIMITED -> HttpStatus.TOO_MANY_REQUESTS;
            case UNAUTHORIZED -> HttpStatus.UNAUTHORIZED;
        };
    }
}
