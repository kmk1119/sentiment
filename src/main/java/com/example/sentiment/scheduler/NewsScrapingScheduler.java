package com.example.sentiment.scheduler;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import com.example.sentiment.dto.ScrapeResult;
import com.example.sentiment.service.ScrapingService;

import lombok.extern.slf4j.Slf4j;

@Slf4j
@Component
public class NewsScrapingScheduler {

    private final ScrapingService scrapingService;

    @Value("${scheduler.scraping.enabled:true}")
    private boolean enabled;

    public NewsScrapingScheduler(ScrapingService scrapingService) {
        this.scrapingService = scrapingService;
    }

    /**
     * 기본 10분마다 자동으로 네이버 뉴스 증권 섹션을 스크래핑하고 AI 분석을 수행합니다.
     * application.properties 에서 주기 및 활성화 여부를 조정할 수 있습니다.
     */
    @Scheduled(cron = "${scheduler.scraping.cron:0 */10 * * * *}")
    public void runScheduledScraping() {
        if (!enabled) {
            log.debug("정기 뉴스 스크래핑 스케줄러가 비활성화되어 있습니다.");
            return;
        }

        log.info(">>> [스케줄러] 정기 뉴스 수집 및 AI 감성 분석 시작 <<<");
        ScrapeResult result = scrapingService.scrapeNews();
        if (result.healthy()) {
            log.info(">>> [스케줄러] 정기 수집 종료: {} - {} <<<", result.status(), result.message());
        } else {
            log.error(">>> [스케줄러] 정기 수집 실패: {} - {} <<<", result.status(), result.message());
        }
    }
}

