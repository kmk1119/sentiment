package com.example.sentiment.service;

import org.jsoup.Jsoup;
import org.jsoup.nodes.Document;
import org.jsoup.select.Elements;
import org.springframework.stereotype.Service;

@Service
public class ScrapingService {

    public void scrapeNews() {
        try {
            // 네이버 금융 주요뉴스 URL
            String url = "https://finance.naver.com/news/mainnews.naver";
            Document doc = Jsoup.connect(url).get();
            
            // 뉴스 제목들이 있는 HTML 태그를 선택
            Elements newsTitles = doc.select(".articleSubject a");
            
            System.out.println("=== 수집된 뉴스 제목 ===");
            newsTitles.forEach(title -> {
                System.out.println(title.text());
            });
            
        } catch (Exception e) {
            e.printStackTrace();
        }
    }
}