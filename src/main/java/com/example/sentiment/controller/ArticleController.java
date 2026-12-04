package com.example.sentiment.controller;

import java.util.List;

import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ResponseBody;

import com.example.sentiment.entity.Article;
import com.example.sentiment.entity.FearAndGreedHistory;
import com.example.sentiment.repository.ArticleRepository;
import com.example.sentiment.service.GeminiService;
import com.example.sentiment.service.IndexService;

@Controller
public class ArticleController {

    private final GeminiService geminiService;
    private final IndexService indexService;
    private final ArticleRepository articleRepository;

    public ArticleController(GeminiService geminiService,
                             IndexService indexService,
                             ArticleRepository articleRepository) {
        this.geminiService = geminiService;
        this.indexService = indexService;
        this.articleRepository = articleRepository;
    }

    @GetMapping("/index")
    @ResponseBody
    public String getIndex() {
        double index = indexService.calculateFearAndGreedIndex();
        String status = IndexService.determineStatus(index);
        return String.format("현재 시장 공포·탐욕 지수: %.1f (%s)", index, status);
    }

    @GetMapping("/")
    public String dashboard(Model model) {
        double index = indexService.calculateFearAndGreedIndex();
        String status = IndexService.determineStatus(index);
        List<Article> articles = articleRepository.findTop50ByOrderByCreatedAtDesc();
        List<FearAndGreedHistory> history = indexService.getRecentHistory();

        model.addAttribute("fearGreedIndex", index);
        model.addAttribute("status", status);
        model.addAttribute("articles", articles);
        model.addAttribute("briefing", geminiService.getLatestBriefing());
        model.addAttribute("history", history);

        return "dashboard";
    }
}