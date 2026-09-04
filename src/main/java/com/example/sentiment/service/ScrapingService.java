package com.example.sentiment.service;

import java.util.ArrayList;
import java.util.List;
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
            String url = "https://finance.naver.com/news/mainnews.naver";
            log.info("네이버 금융 뉴스 수집 시작: {}", url);

            Document doc = Jsoup.connect(url)
                    .userAgent("Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/120.0.0.0 Safari/537.36")
                    .timeout(10000)
                    .get();

            Elements newsLinks = doc.select(".articleSubject a");

            List<ScrapedNewsItem> newItems = new ArrayList<>();
            int candidateId = 1;

            for (Element link : newsLinks) {
                String title = link.text().trim();
                String href = link.attr("href");
                String articleUrl = href.startsWith("http") ? href : "https://finance.naver.com" + href;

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