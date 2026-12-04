package com.example.sentiment.crawler;

import java.io.IOException;

import org.jsoup.Jsoup;
import org.jsoup.nodes.Document;
import org.springframework.stereotype.Component;

@Component
public class JsoupNewsPageFetcher implements NewsPageFetcher {

    // 기존 finance.naver.com 주요뉴스는 stock.naver.com(클라이언트 렌더링)으로 이전되어
    // Jsoup으로 읽을 수 없다. 서버에서 목록을 렌더링하는 네이버 뉴스 '경제 > 증권' 섹션을 사용한다.
    static final String NEWS_LIST_URL = "https://news.naver.com/breakingnews/section/101/258";

    private static final String USER_AGENT =
            "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/120.0.0.0 Safari/537.36";

    @Override
    public Document fetch() throws IOException {
        return Jsoup.connect(NEWS_LIST_URL)
                .userAgent(USER_AGENT)
                .timeout(10_000)
                .get();
    }

    @Override
    public String sourceUrl() {
        return NEWS_LIST_URL;
    }
}
