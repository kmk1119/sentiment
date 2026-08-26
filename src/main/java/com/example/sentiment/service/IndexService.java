package com.example.sentiment.service;

import java.util.List;

import org.springframework.stereotype.Service;

import com.example.sentiment.entity.Article;
import com.example.sentiment.repository.ArticleRepository;

@Service
public class IndexService {

    private final ArticleRepository articleRepository;

    public IndexService(ArticleRepository articleRepository) {
        this.articleRepository = articleRepository;
    }

    public double calculateFearAndGreedIndex() {
        // 💡 1. DB에서 가장 최신 기사 50개만 가져오기
        List<Article> articles = articleRepository.findTop50ByOrderByCreatedAtDesc();

        if (articles.isEmpty()) {
            return 50.0; // 기사가 없으면 기본 중립 50점
        }

        double totalScore = 0.0;
        int count = 0;

        // 2. 최신 기사들의 점수 합산
        for (Article article : articles) {
            if (article.getSentimentScore() != null) {
                totalScore += article.getSentimentScore();
                count++;
            }
        }

        if (count == 0) {
            return 50.0;
        }

        // 3. 평균 점수 계산 (-1.0 ~ 1.0)
        double averageScore = totalScore / count;

        // 4. 0 ~ 100 점 스케일로 환산
        double index = (averageScore + 1.0) * 50;

        return Math.round(index * 10.0) / 10.0;
    }
}