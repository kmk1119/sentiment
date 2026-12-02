package com.example.sentiment.service;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.Map;

import org.jsoup.Jsoup;
import org.jsoup.nodes.Document;
import org.jsoup.nodes.Element;
import org.jsoup.select.Elements;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.example.sentiment.dto.ScrapedNewsItem;
import com.example.sentiment.entity.Article;
import com.example.sentiment.repository.ArticleRepository;

import lombok.extern.slf4j.Slf4j;

@Slf4j
@Service
public class ScrapingService {

    private static final String NEWS_LIST_URL = "https://news.naver.com/breakingnews/section/101/258";

    private final ArticleRepository articleRepository;
    private final GeminiService geminiService;
    private final IndexService indexService;

    public ScrapingService(ArticleRepository articleRepository, GeminiService geminiService, IndexService indexService) {
        this.articleRepository = articleRepository;
        this.geminiService = geminiService;
        this.indexService = indexService;
    }

    @Transactional
    public void scrapeNews() {
        try {
            // 기존 finance.naver.com 주요뉴스는 stock.naver.com(클라이언트 렌더링)으로 이전되어
            // Jsoup으로 읽을 수 없다. 서버에서 목록을 렌더링하는 네이버 뉴스 '경제 > 증권' 섹션을 사용한다.
            log.info("네이버 뉴스 증권 섹션 수집 시작: {}", NEWS_LIST_URL);

            Document doc = Jsoup.connect(NEWS_LIST_URL)
                    .userAgent("Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/120.0.0.0 Safari/537.36")
                    .timeout(10000)
                    .get();

            Elements newsLinks = doc.select("a.sa_text_title");
            if (newsLinks.isEmpty()) {
                // 페이지 구조가 바뀌면 조용히 '신규 기사 없음'으로 끝나지 않도록 경고를 남긴다
                log.warn("기사 목록을 찾지 못했습니다. 페이지 구조가 바뀌었을 수 있습니다: {} (최종 URL: {})",
                        NEWS_LIST_URL, doc.location());
                return;
            }

            List<ScrapedNewsItem> newItems = new ArrayList<>();
            Set<String> seenTitles = new HashSet<>();
            int candidateId = 1;

            for (Element link : newsLinks) {
                Element strong = link.selectFirst(".sa_text_strong");
                String title = (strong != null ? strong.text() : link.text()).trim();
                String articleUrl = link.absUrl("href");
                if (title.isEmpty() || articleUrl.isEmpty()) continue;

                // 같은 제목의 속보가 연달아 올라오는 경우가 많아 한 번만 채점한다
                if (!seenTitles.add(title)) continue;

                // [1단계] 중복 기사 방지: 이미 DB에 존재하는 URL은 제외
                if (articleRepository.existsByUrl(articleUrl)) {
                    log.debug("이미 존재하는 기사 스킵: {}", title);
                    continue;
                }

                newItems.add(new ScrapedNewsItem(candidateId++, title, articleUrl));
            }

            if (newItems.isEmpty()) {
                log.info("신규 기사가 없습니다. 최신 상태 유지 중.");
                if (geminiService.getLatestBriefing() == null) {
                    generateBriefingFromExistingArticles();
                }
                return;
            }

            log.info("신규 기사 {}건 발견. Gemini 배치 감성 분석 수행.", newItems.size());

            // [2단계] LLM 배치 프롬프트: 1회 호출로 신규 기사 전체 일괄 채점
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

                Article article = new Article(item.getTitle(), item.getUrl(), score);
                articlesToSave.add(article);
            }

            if (!articlesToSave.isEmpty()) {
                articleRepository.saveAll(articlesToSave);
                log.info("신규 기사 {}건 DB 저장 완료.", articlesToSave.size());

                // [3단계] 지수 산출 및 시계열 히스토리 저장
                indexService.calculateAndRecordIndex();

                // 종합 시장 브리핑 생성 및 DB 영속화
                generateBriefingFromExistingArticles();
            }

        } catch (Exception e) {
            log.error("뉴스 스크래핑 및 감성 분석 실패: {}", e.getMessage(), e);
        }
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