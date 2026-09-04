package com.example.sentiment.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.Collections;
import java.util.List;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import com.example.sentiment.entity.Article;
import com.example.sentiment.entity.FearAndGreedHistory;
import com.example.sentiment.repository.ArticleRepository;
import com.example.sentiment.repository.FearAndGreedHistoryRepository;

@ExtendWith(MockitoExtension.class)
class IndexServiceTest {

    @Mock
    private ArticleRepository articleRepository;

    @Mock
    private FearAndGreedHistoryRepository historyRepository;

    private IndexService indexService;

    @BeforeEach
    void setUp() {
        indexService = new IndexService(articleRepository, historyRepository);
    }

    @Test
    void calculateFearAndGreedIndex_emptyArticles_returnsDefault50() {
        when(articleRepository.findTop50ByOrderByCreatedAtDesc()).thenReturn(Collections.emptyList());

        double index = indexService.calculateFearAndGreedIndex();
        assertEquals(50.0, index);
    }

    @Test
    void calculateFearAndGreedIndex_withScores_calculatesCorrectIndex() {
        // Average score: (1.0 + 0.5) / 2 = 0.75
        // Scaled to 0~100: (0.75 + 1.0) * 50 = 87.5
        List<Article> articles = List.of(
                new Article("상승 호재", "http://example.com/1", 1.0),
                new Article("실적 개선", "http://example.com/2", 0.5)
        );
        when(articleRepository.findTop50ByOrderByCreatedAtDesc()).thenReturn(articles);

        double index = indexService.calculateFearAndGreedIndex();
        assertEquals(87.5, index);
    }

    @Test
    void calculateAndRecordIndex_savesHistory() {
        List<Article> articles = List.of(
                new Article("하락 악재", "http://example.com/3", -0.8)
        );
        when(articleRepository.findTop50ByOrderByCreatedAtDesc()).thenReturn(articles);

        double index = indexService.calculateAndRecordIndex();
        // (-0.8 + 1.0) * 50 = 10.0 -> 극단적 공포
        assertEquals(10.0, index);
        verify(historyRepository, times(1)).save(any(FearAndGreedHistory.class));
    }

    @Test
    void determineStatus_correctLabels() {
        assertEquals("극단적 공포", IndexService.determineStatus(20.0));
        assertEquals("공포", IndexService.determineStatus(35.0));
        assertEquals("중립", IndexService.determineStatus(50.0));
        assertEquals("탐욕", IndexService.determineStatus(65.0));
        assertEquals("극단적 탐욕", IndexService.determineStatus(85.0));
    }
}

