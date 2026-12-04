package com.example.sentiment.service;

import java.util.List;

import org.springframework.cache.annotation.CacheEvict;
import org.springframework.cache.annotation.Cacheable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.example.sentiment.entity.Article;
import com.example.sentiment.entity.FearAndGreedHistory;
import com.example.sentiment.repository.ArticleRepository;
import com.example.sentiment.repository.FearAndGreedHistoryRepository;

import lombok.extern.slf4j.Slf4j;

@Slf4j
@Service
public class IndexService {

    private final ArticleRepository articleRepository;
    private final FearAndGreedHistoryRepository historyRepository;

    public IndexService(ArticleRepository articleRepository, FearAndGreedHistoryRepository historyRepository) {
        this.articleRepository = articleRepository;
        this.historyRepository = historyRepository;
    }

    /**
     * 최신 50개 기사를 바탕으로 공포·탐욕 지수를 계산합니다.
     * 조회 성능 최적화를 위해 캐시를 적용합니다.
     */
    @Cacheable(value = "fearGreedIndex")
    @Transactional(readOnly = true)
    public double calculateFearAndGreedIndex() {
        return currentSnapshot().index();
    }

    /**
     * 새로운 수집 작업 후 지수를 계산하고 시계열 히스토리 테이블에 영속화합니다.
     * 기존 캐시를 갱신합니다.
     */
    @CacheEvict(value = {"fearGreedIndex", "recentArticles"}, allEntries = true)
    @Transactional
    public double calculateAndRecordIndex() {
        FearGreedCalculator.Snapshot snapshot = currentSnapshot();
        historyRepository.save(new FearAndGreedHistory(snapshot.index(), snapshot.status(), snapshot.articleCount()));

        log.info("공포·탐욕 지수 산출 및 히스토리 기록 완료: score={}, status={}, articleCount={}",
                snapshot.index(), snapshot.status(), snapshot.articleCount());
        return snapshot.index();
    }

    private FearGreedCalculator.Snapshot currentSnapshot() {
        List<Article> articles = articleRepository.findTop50ByOrderByCreatedAtDesc();
        return FearGreedCalculator.fromArticles(articles);
    }

    @Transactional(readOnly = true)
    public List<FearAndGreedHistory> getRecentHistory() {
        return historyRepository.findTop30ByOrderByCreatedAtDesc();
    }

    public static String determineStatus(double index) {
        return FearGreedCalculator.determineStatus(index);
    }
}
