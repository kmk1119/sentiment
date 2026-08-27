package com.example.sentiment.service;

import java.util.ArrayList;
import java.util.List;

import org.jsoup.Jsoup;
import org.jsoup.nodes.Document;
import org.jsoup.nodes.Element;
import org.jsoup.select.Elements;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.example.sentiment.entity.Article;
import com.example.sentiment.repository.ArticleRepository;

@Service
public class ScrapingService {

    private final ArticleRepository articleRepository;
    private final GeminiService geminiService;

    public ScrapingService(ArticleRepository articleRepository, GeminiService geminiService) {
        this.articleRepository = articleRepository;
        this.geminiService = geminiService;
    }

    @Transactional
    public void scrapeNews() {
        try {
            String url = "https://finance.naver.com/news/mainnews.naver";
            Document doc = Jsoup.connect(url).get();
            Elements newsLinks = doc.select(".articleSubject a");

            List<String> scrapedTitles = new ArrayList<>(); // 요약용 제목 리스트
            
            System.out.println("=== 뉴스 수집 및 AI 분석 시작 ===");
            
            for (Element link : newsLinks) {
                String title = link.text();
                String articleUrl = "https://finance.naver.com" + link.attr("href"); 

                // 1. 점수 받아오기
                Double score = geminiService.analyzeSentimentScore(title);

                // 💡 2. 점수 산정에 실패(null)한 기사는 데이터 오염 방지를 위해 저장하지 않고 스킵!
                if (score == null) {
                    System.out.println("분석 실패로 스킵된 뉴스: " + title);
                    continue; 
                }

                // 3. 자바 조건문으로 한 줄 판정(코멘트) 만들기
                String comment = "중립";
                if (score >= 0.5) comment = "강한 호재 (상승 기대)";
                else if (score > 0) comment = "약한 호재 (소폭 긍정)";
                else if (score <= -0.5) comment = "강한 악재 (하락 우려)";
                else if (score < 0) comment = "약한 악재 (소폭 부정)";

                // 4. DB에 저장
                scrapedTitles.add(title); // 요약용 제목 리스트에 추가
                Article article = new Article();
                article.setTitle(title);
                article.setUrl(articleUrl);
                article.setSentimentScore(score);
                
                articleRepository.save(article);
                
                System.out.println("--------------------------------------------------");
                System.out.println("뉴스: " + title);
                System.out.println("AI 점수: " + score + " | 판정: " + comment);
            }
            
            System.out.println("=== AI 분석 및 DB 저장 완료 ===");

            if (!scrapedTitles.isEmpty()) {
                try {
                    Thread.sleep(1500);
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                }
                
                geminiService.generateMarketBriefing(scrapedTitles);
            }
            
        } catch (Exception e) {
            e.printStackTrace();
        }
    }
}