package com.example.sentiment.service;

import java.time.Clock;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicBoolean;

import org.jsoup.nodes.Document;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import com.example.sentiment.crawler.NaverNewsParser;
import com.example.sentiment.crawler.NaverNewsParser.ParseResult;
import com.example.sentiment.crawler.NaverNewsParser.ParsedArticle;
import com.example.sentiment.crawler.NewsPageFetcher;
import com.example.sentiment.dto.ScrapeResult;
import com.example.sentiment.dto.ScrapedNewsItem;
import com.example.sentiment.entity.Article;
import com.example.sentiment.repository.ArticleRepository;

import lombok.extern.slf4j.Slf4j;

/**
 * 수집 파이프라인: 목록 수집 → 신규 기사 선별 → Gemini 채점 → 저장 → 지수 기록 → 브리핑 생성.
 *
 * <p>스케줄러와 수동 실행이 같은 인스턴스를 공유하므로 한 번에 하나만 실행되도록 막는다.
 * 메서드 전체에 걸려 있던 {@code @Transactional}은 제거했다. 외부 HTTP 호출(네이버·Gemini, 수십 초)
 * 동안 DB 커넥션을 붙잡고 있을 이유가 없고, 저장·지수 기록은 각 리포지토리/서비스의 트랜잭션으로 충분하다.
 */
@Slf4j
@Service
public class ScrapingService {

    private final ArticleRepository articleRepository;
    private final GeminiService geminiService;
    private final IndexService indexService;
    private final NewsPageFetcher pageFetcher;
    private final NaverNewsParser parser;
    private final Clock clock;

    /** 실행 중 여부. compareAndSet으로 "확인 후 진입"을 원자적으로 처리한다. */
    private final AtomicBoolean running = new AtomicBoolean(false);

    private volatile ScrapeResult lastResult;
    private volatile Instant lastFinishedAt;

    @Autowired
    public ScrapingService(ArticleRepository articleRepository,
                           GeminiService geminiService,
                           IndexService indexService,
                           NewsPageFetcher pageFetcher,
                           NaverNewsParser parser) {
        this(articleRepository, geminiService, indexService, pageFetcher, parser, Clock.systemDefaultZone());
    }

    ScrapingService(ArticleRepository articleRepository,
                    GeminiService geminiService,
                    IndexService indexService,
                    NewsPageFetcher pageFetcher,
                    NaverNewsParser parser,
                    Clock clock) {
        this.articleRepository = articleRepository;
        this.geminiService = geminiService;
        this.indexService = indexService;
        this.pageFetcher = pageFetcher;
        this.parser = parser;
        this.clock = clock;
    }

    public ScrapeResult scrapeNews() {
        if (!running.compareAndSet(false, true)) {
            log.info("이미 수집이 진행 중이라 이번 요청은 건너뜁니다.");
            return ScrapeResult.skippedAlreadyRunning();
        }

        ScrapeResult result;
        try {
            result = runPipeline();
        } catch (Exception e) {
            log.error("뉴스 스크래핑 및 감성 분석 실패: {}", e.getMessage(), e);
            result = ScrapeResult.failed(e.getClass().getSimpleName() + ": " + e.getMessage());
        } finally {
            running.set(false);
        }

        lastResult = result;
        lastFinishedAt = clock.instant();
        return result;
    }

    public boolean isRunning() {
        return running.get();
    }

    /** 마지막으로 끝난 수집의 결과. 아직 한 번도 끝나지 않았으면 null. */
    public ScrapeResult getLastResult() {
        return lastResult;
    }

    public Instant getLastFinishedAt() {
        return lastFinishedAt;
    }

    private ScrapeResult runPipeline() throws Exception {
        log.info("네이버 뉴스 증권 섹션 수집 시작: {}", pageFetcher.sourceUrl());
        Document doc = pageFetcher.fetch();

        ParseResult parsed = parser.parse(doc);
        if (parsed.layoutChanged()) {
            // 페이지 구조가 바뀌면 조용히 '신규 기사 없음'으로 끝나지 않도록 별도 상태로 알린다
            log.warn("기사 목록을 찾지 못했습니다. 페이지 구조가 바뀌었을 수 있습니다: {} (최종 URL: {})",
                    pageFetcher.sourceUrl(), doc.location());
            return ScrapeResult.layoutChanged(doc.location());
        }

        List<ScrapedNewsItem> newItems = new ArrayList<>();
        int candidateId = 1;
        for (ParsedArticle article : parsed.articles()) {
            // 이미 DB에 존재하는 URL은 제외
            if (articleRepository.existsByUrl(article.url())) {
                log.debug("이미 존재하는 기사 스킵: {}", article.title());
                continue;
            }
            newItems.add(new ScrapedNewsItem(candidateId++, article.title(), article.url()));
        }

        if (newItems.isEmpty()) {
            log.info("신규 기사가 없습니다. 최신 상태 유지 중.");
            if (geminiService.getLatestBriefing() == null) {
                generateBriefingFromExistingArticles();
            }
            return ScrapeResult.noNewArticles();
        }

        log.info("신규 기사 {}건 발견. Gemini 배치 감성 분석 수행.", newItems.size());

        // LLM 배치 프롬프트: 1회 호출로 신규 기사 전체 일괄 채점
        Map<Integer, Double> scores = geminiService.analyzeSentimentScoresBatch(newItems);

        List<Article> articlesToSave = new ArrayList<>();
        for (ScrapedNewsItem item : newItems) {
            Double score = scores.get(item.getId());

            if (score == null) {
                log.warn("배치 채점에서 누락된 기사 단일 채점 시도: {}", item.getTitle());
                score = geminiService.analyzeSentimentScore(item.getTitle());
            }

            if (score == null) {
                log.warn("감성 분석 실패로 스킵: {}", item.getTitle());
                continue;
            }

            articlesToSave.add(new Article(item.getTitle(), item.getUrl(), score));
        }

        if (articlesToSave.isEmpty()) {
            return ScrapeResult.failed("신규 기사 " + newItems.size() + "건을 모두 채점하지 못했습니다 (Gemini 응답 확인 필요).");
        }

        articleRepository.saveAll(articlesToSave);
        log.info("신규 기사 {}건 DB 저장 완료.", articlesToSave.size());

        // 지수 산출 및 시계열 히스토리 저장
        indexService.calculateAndRecordIndex();

        // 종합 시장 브리핑 생성 및 DB 영속화
        generateBriefingFromExistingArticles();

        return ScrapeResult.completed(articlesToSave.size());
    }

    private void generateBriefingFromExistingArticles() {
        List<Article> topArticles = articleRepository.findTop50ByOrderByCreatedAtDesc();
        if (topArticles.isEmpty()) return;

        List<String> titles = topArticles.stream()
                .limit(20)
                .map(Article::getTitle)
                .toList();

        geminiService.generateMarketBriefing(titles);
    }
}
