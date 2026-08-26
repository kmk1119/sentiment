package com.example.sentiment.controller;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

import com.example.sentiment.service.GeminiService; // 👈 추가!
import com.example.sentiment.service.ScrapingService;

@RestController
public class ArticleController {

    private final ScrapingService scrapingService;
    private final GeminiService geminiService; // 👈 추가!

    // 생성자를 통해 두 개의 서비스를 모두 가져옵니다.
    public ArticleController(ScrapingService scrapingService, GeminiService geminiService) {
        this.scrapingService = scrapingService;
        this.geminiService = geminiService;
    }

    @GetMapping("/scrape")
    public String runScraping() {
        scrapingService.scrapeNews(); 
        return "뉴스 스크래핑 명령이 전달되었습니다! VS Code 터미널 창을 확인해보세요 🚀";
    }

    // 👈 테스트용 새 주소 추가!
    @GetMapping("/test-gemini")
    public String testGemini() {
        Double result = geminiService.analyzeSentimentScore("삼성전자 주가 폭등!");
        return "제미나이 테스트 작동 완료: " + result;
    }
}