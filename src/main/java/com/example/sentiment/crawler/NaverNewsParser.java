package com.example.sentiment.crawler;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

import org.jsoup.nodes.Document;
import org.jsoup.nodes.Element;
import org.jsoup.select.Elements;
import org.springframework.stereotype.Component;

/**
 * 네이버 뉴스 '경제 > 증권' 섹션 HTML에서 기사 제목·URL을 뽑는다.
 * 네트워크·DB와 분리된 순수 파싱 로직이라 저장해 둔 HTML로 단위 테스트한다.
 */
@Component
public class NaverNewsParser {

    static final String ARTICLE_LINK_SELECTOR = "a.sa_text_title";
    static final String TITLE_SELECTOR = ".sa_text_strong";

    public record ParsedArticle(String title, String url) {}

    /**
     * @return 제목 기준으로 중복을 제거한 기사 목록. 셀렉터에 걸린 링크가 하나도 없으면
     *         {@link ParseResult#layoutChanged()}가 true다.
     */
    public ParseResult parse(Document doc) {
        Elements links = doc.select(ARTICLE_LINK_SELECTOR);
        if (links.isEmpty()) {
            return new ParseResult(List.of(), true);
        }

        List<ParsedArticle> articles = new ArrayList<>();
        Set<String> seenTitles = new HashSet<>();
        for (Element link : links) {
            Element strong = link.selectFirst(TITLE_SELECTOR);
            String title = (strong != null ? strong.text() : link.text()).trim();
            String url = link.absUrl("href");
            if (title.isEmpty() || url.isEmpty()) continue;

            // 같은 제목의 속보가 연달아 올라오는 경우가 많아 한 번만 채점한다
            if (!seenTitles.add(title)) continue;

            articles.add(new ParsedArticle(title, url));
        }
        return new ParseResult(articles, false);
    }

    public record ParseResult(List<ParsedArticle> articles, boolean layoutChanged) {}
}
