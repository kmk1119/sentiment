package com.example.sentiment.controller;

import java.util.List;
import java.util.Map;

import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.example.sentiment.dto.AiBriefingResponseDto;
import com.example.sentiment.entity.Article;
import com.example.sentiment.entity.FearAndGreedHistory;
import com.example.sentiment.repository.ArticleRepository;
import com.example.sentiment.service.GeminiService;
import com.example.sentiment.service.IndexService;

@RestController
@RequestMapping("/api/v1/market")
public class MarketApiController {

    private final IndexService indexService;
    private final GeminiService geminiService;
    private final ArticleRepository articleRepository;

    public MarketApiController(IndexService indexService,
                               GeminiService geminiService,
                               ArticleRepository articleRepository) {
        this.indexService = indexService;
        this.geminiService = geminiService;
        this.articleRepository = articleRepository;
    }

    @GetMapping("/index")
    public ResponseEntity<Map<String, Object>> getIndex() {
        double index = indexService.calculateFearAndGreedIndex();
        String status = IndexService.determineStatus(index);
        return ResponseEntity.ok(Map.of(
                "index", index,
                "status", status
        ));
    }

    @GetMapping("/briefing")
    public ResponseEntity<AiBriefingResponseDto> getBriefing() {
        return ResponseEntity.ok(geminiService.getLatestBriefing());
    }

    @GetMapping("/history")
    public ResponseEntity<List<FearAndGreedHistory>> getHistory() {
        return ResponseEntity.ok(indexService.getRecentHistory());
    }

    @GetMapping("/articles")
    public ResponseEntity<List<Article>> getArticles() {
        return ResponseEntity.ok(articleRepository.findTop50ByOrderByCreatedAtDesc());
    }
}

