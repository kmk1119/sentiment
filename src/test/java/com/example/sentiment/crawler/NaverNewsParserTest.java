package com.example.sentiment.crawler;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;

import org.jsoup.Jsoup;
import org.junit.jupiter.api.Test;

import com.example.sentiment.crawler.NaverNewsParser.ParseResult;
import com.example.sentiment.crawler.NaverNewsParser.ParsedArticle;

class NaverNewsParserTest {

    private final NaverNewsParser parser = new NaverNewsParser();

    @Test
    void 기사_목록에서_제목과_절대_URL을_뽑는다() {
        ParseResult result = parser.parse(HtmlFixtures.load("section-258.html"));

        assertThat(result.layoutChanged()).isFalse();
        assertThat(result.articles()).containsExactly(
                new ParsedArticle("코스피, 외국인 순매수에 2% 상승 마감", "https://n.news.naver.com/mnews/article/001/0000000001"),
                new ParsedArticle("반도체株 약세…환율 급등 부담", "https://n.news.naver.com/mnews/article/015/0000000002"),
                new ParsedArticle("2차전지 수주 공시에 관련주 강세", "https://news.naver.com/mnews/article/011/0000000004"));
    }

    @Test
    void 같은_제목의_속보는_한_번만_남긴다() {
        List<ParsedArticle> articles = parser.parse(HtmlFixtures.load("section-258.html")).articles();

        assertThat(articles).extracting(ParsedArticle::title).doesNotHaveDuplicates();
    }

    @Test
    void 기사_링크가_하나도_없으면_구조_변경으로_판단한다() {
        ParseResult result = parser.parse(HtmlFixtures.load("layout-changed.html"));

        assertThat(result.layoutChanged()).isTrue();
        assertThat(result.articles()).isEmpty();
    }

    @Test
    void 링크는_있지만_모두_제목이_비면_구조_변경이_아니라_빈_목록이다() {
        String html = "<a class='sa_text_title' href='https://n.news.naver.com/a/1'><strong class='sa_text_strong'> </strong></a>";

        ParseResult result = parser.parse(Jsoup.parse(html, HtmlFixtures.BASE_URI));

        assertThat(result.layoutChanged()).isFalse();
        assertThat(result.articles()).isEmpty();
    }
}
