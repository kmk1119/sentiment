package com.example.sentiment.crawler;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;

import org.jsoup.Jsoup;
import org.jsoup.nodes.Document;

/** 테스트 리소스의 HTML 픽스처를 실제 수집 때와 같은 base URI로 읽는다. */
public final class HtmlFixtures {

    public static final String BASE_URI = "https://news.naver.com/breakingnews/section/101/258";

    private HtmlFixtures() {}

    public static Document load(String name) {
        try (InputStream in = HtmlFixtures.class.getResourceAsStream("/fixtures/naver/" + name)) {
            if (in == null) throw new IllegalArgumentException("픽스처 없음: " + name);
            return Jsoup.parse(in, StandardCharsets.UTF_8.name(), BASE_URI);
        } catch (IOException e) {
            throw new IllegalStateException(e);
        }
    }
}
