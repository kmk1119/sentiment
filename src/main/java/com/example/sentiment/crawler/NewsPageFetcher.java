package com.example.sentiment.crawler;

import java.io.IOException;

import org.jsoup.nodes.Document;

/**
 * 기사 목록 페이지를 가져오는 경계.
 * 네트워크 호출을 인터페이스 뒤로 숨겨 테스트에서 저장해 둔 HTML로 바꿔 끼울 수 있게 한다.
 */
public interface NewsPageFetcher {

    Document fetch() throws IOException;

    /** 로그·결과 메시지에 남길 원본 주소 */
    String sourceUrl();
}
