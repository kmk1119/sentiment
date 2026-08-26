package com.example.sentiment.service;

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

    // 1. Repository를 주입받아 DB에 접근할 수 있게 합니다.
    public ScrapingService(ArticleRepository articleRepository) {
        this.articleRepository = articleRepository;
    }

    @Transactional
    public void scrapeNews() {
        try {
            String url = "https://finance.naver.com/news/mainnews.naver";
            Document doc = Jsoup.connect(url).get();
            Elements newsLinks = doc.select(".articleSubject a");
            
            System.out.println("=== 뉴스 수집 및 DB 저장 시작 ===");
            
            for (Element link : newsLinks) {
                String title = link.text();
                // 네이버 뉴스 특성상 앞부분 도메인이 빠져있어서 붙여줍니다.
                String articleUrl = "https://finance.naver.com" + link.attr("href"); 

                // 2. 빈 그릇(Entity)을 만들고 데이터를 채워 넣습니다.
                Article article = new Article();
                article.setTitle(title);
                article.setUrl(articleUrl);
                
                // 3. DB에 저장합니다.
                articleRepository.save(article);
                System.out.println("저장 완료: " + title);
            }
            
            System.out.println("=== DB 저장 완료 ===");
            
        } catch (Exception e) {
            e.printStackTrace();
        }
    }
}