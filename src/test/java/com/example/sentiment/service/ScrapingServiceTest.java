package com.example.sentiment.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import java.io.IOException;
import java.net.SocketTimeoutException;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import org.jsoup.nodes.Document;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;

import com.example.sentiment.crawler.HtmlFixtures;
import com.example.sentiment.crawler.NaverNewsParser;
import com.example.sentiment.crawler.NewsPageFetcher;
import com.example.sentiment.dto.ScrapeResult;
import com.example.sentiment.dto.ScrapeResult.Status;
import com.example.sentiment.dto.ScrapedNewsItem;
import com.example.sentiment.entity.Article;
import com.example.sentiment.repository.ArticleRepository;

@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class ScrapingServiceTest {

    @Mock ArticleRepository articleRepository;
    @Mock GeminiService geminiService;
    @Mock IndexService indexService;

    /** 테스트마다 돌려줄 HTML을 바꿔 끼우는 가짜 fetcher */
    private Document page;
    private final NewsPageFetcher fixtureFetcher = new NewsPageFetcher() {
        @Override public Document fetch() { return page; }
        @Override public String sourceUrl() { return HtmlFixtures.BASE_URI; }
    };

    private ScrapingService service;

    @BeforeEach
    void setUp() {
        service = new ScrapingService(articleRepository, geminiService, indexService, fixtureFetcher, new NaverNewsParser());
        page = HtmlFixtures.load("section-258.html");
    }

    @Test
    @SuppressWarnings("unchecked")
    void 신규_기사를_채점해_저장하고_지수와_브리핑을_갱신한다() {
        when(geminiService.analyzeSentimentScoresBatch(anyList())).thenReturn(Map.of(1, 0.8, 2, -0.4, 3, 0.5));

        ScrapeResult result = service.scrapeNews();

        assertThat(result.status()).isEqualTo(Status.COMPLETED);
        assertThat(result.savedCount()).isEqualTo(3);
        ArgumentCaptor<List<Article>> saved = ArgumentCaptor.forClass(List.class);
        verify(articleRepository).saveAll(saved.capture());
        assertThat(saved.getValue()).extracting(Article::getSentimentScore).containsExactly(0.8, -0.4, 0.5);
        verify(indexService).calculateAndRecordIndex();
    }

    @Test
    void 이미_저장된_URL은_Gemini에_보내지_않는다() {
        when(articleRepository.existsByUrl("https://n.news.naver.com/mnews/article/001/0000000001")).thenReturn(true);
        when(geminiService.analyzeSentimentScoresBatch(anyList())).thenReturn(Map.of(1, 0.1, 2, 0.2));

        service.scrapeNews();

        @SuppressWarnings("unchecked")
        ArgumentCaptor<List<ScrapedNewsItem>> sent = ArgumentCaptor.forClass(List.class);
        verify(geminiService).analyzeSentimentScoresBatch(sent.capture());
        assertThat(sent.getValue()).extracting(ScrapedNewsItem::getTitle)
                .containsExactly("반도체株 약세…환율 급등 부담", "2차전지 수주 공시에 관련주 강세");
    }

    @Test
    void 배치_응답에서_빠진_기사만_단건으로_다시_채점한다() {
        when(geminiService.analyzeSentimentScoresBatch(anyList())).thenReturn(Map.of(1, 0.3, 3, 0.1));
        when(geminiService.analyzeSentimentScore("반도체株 약세…환율 급등 부담")).thenReturn(-0.6);

        ScrapeResult result = service.scrapeNews();

        assertThat(result.savedCount()).isEqualTo(3);
        verify(geminiService).analyzeSentimentScore("반도체株 약세…환율 급등 부담");
        verify(geminiService, org.mockito.Mockito.times(1)).analyzeSentimentScore(anyString());
    }

    @Test
    void 모든_채점이_실패하면_저장도_지수_기록도_하지_않고_FAILED를_돌려준다() {
        when(geminiService.analyzeSentimentScoresBatch(anyList())).thenReturn(Map.of());
        when(geminiService.analyzeSentimentScore(anyString())).thenReturn(null);

        ScrapeResult result = service.scrapeNews();

        assertThat(result.status()).isEqualTo(Status.FAILED);
        verify(articleRepository, never()).saveAll(anyList());
        verify(indexService, never()).calculateAndRecordIndex();
    }

    @Test
    void 페이지_구조가_바뀌면_LAYOUT_CHANGED로_알리고_Gemini를_호출하지_않는다() {
        page = HtmlFixtures.load("layout-changed.html");

        ScrapeResult result = service.scrapeNews();

        assertThat(result.status()).isEqualTo(Status.LAYOUT_CHANGED);
        assertThat(result.healthy()).isFalse();
        verifyNoInteractions(geminiService);
        assertThat(service.getLastResult()).isEqualTo(result);
    }

    @Test
    void 네트워크_예외는_삼키지_않고_FAILED로_돌려준다() {
        NewsPageFetcher failing = new NewsPageFetcher() {
            @Override public Document fetch() throws IOException { throw new SocketTimeoutException("Read timed out"); }
            @Override public String sourceUrl() { return HtmlFixtures.BASE_URI; }
        };
        ScrapingService failingService =
                new ScrapingService(articleRepository, geminiService, indexService, failing, new NaverNewsParser());

        ScrapeResult result = failingService.scrapeNews();

        assertThat(result.status()).isEqualTo(Status.FAILED);
        assertThat(result.message()).contains("Read timed out");
    }

}
