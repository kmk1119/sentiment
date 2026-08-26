package com.example.sentiment.controller;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

import com.example.sentiment.service.ScrapingService;

@RestController
public class ArticleController {

    private final ScrapingService scrapingService;

    // 생성자 주입 방식으로 Service를 가져옵니다.
    public ArticleController(ScrapingService scrapingService) {
        this.scrapingService = scrapingService;
    }

    // 브라우저에서 /scrape 주소로 접속하면 이 메서드가 실행됩니다.
    @GetMapping("/scrape")
    public String runScraping() {
        scrapingService.scrapeNews(); // 우리가 만든 스크래핑 로직 실행!
        return "뉴스 스크래핑 명령이 전달되었습니다! VS Code 터미널 창을 확인해보세요 🚀";
    }
}