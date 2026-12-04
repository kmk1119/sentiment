package com.example.sentiment.monitoring;

import org.springframework.boot.health.contributor.AbstractHealthIndicator;
import org.springframework.boot.health.contributor.Health;
import org.springframework.stereotype.Component;

import com.example.sentiment.dto.ScrapeResult;
import com.example.sentiment.service.ScrapingService;

/**
 * 마지막 수집 결과를 /actuator/health 의 "scraping" 항목으로 노출한다.
 * 크롤러가 페이지 구조 변경으로 멈춰도 로그를 뒤지기 전에 헬스체크에서 바로 드러나게 하는 것이 목적이다.
 */
@Component("scraping")
public class ScrapingHealthIndicator extends AbstractHealthIndicator {

    private final ScrapingService scrapingService;

    public ScrapingHealthIndicator(ScrapingService scrapingService) {
        this.scrapingService = scrapingService;
    }

    @Override
    protected void doHealthCheck(Health.Builder builder) {
        ScrapeResult last = scrapingService.getLastResult();
        builder.withDetail("running", scrapingService.isRunning());

        if (last == null) {
            builder.unknown().withDetail("lastResult", "아직 실행된 적 없음");
            return;
        }

        (last.healthy() ? builder.up() : builder.down())
                .withDetail("lastStatus", last.status())
                .withDetail("lastMessage", last.message())
                .withDetail("lastFinishedAt", String.valueOf(scrapingService.getLastFinishedAt()));
    }
}
