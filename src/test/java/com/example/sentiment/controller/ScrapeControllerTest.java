package com.example.sentiment.controller;

import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.Duration;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import com.example.sentiment.dto.ScrapeResult;
import com.example.sentiment.service.ScrapingService;

class ScrapeControllerTest {

    private ScrapingService scrapingService;
    private ManualScrapeLimiterTest.MutableClock clock;

    @BeforeEach
    void setUp() {
        scrapingService = mock(ScrapingService.class);
        clock = new ManualScrapeLimiterTest.MutableClock();
    }

    private MockMvc mvc(String adminToken) {
        ManualScrapeLimiter limiter = new ManualScrapeLimiter(Duration.ofSeconds(60), clock);
        return MockMvcBuilders.standaloneSetup(new ScrapeController(scrapingService, limiter, adminToken)).build();
    }

    @Test
    void GET으로는_수집이_실행되지_않는다() throws Exception {
        mvc("").perform(get("/scrape")).andExpect(status().isMethodNotAllowed());

        verify(scrapingService, never()).scrapeNews();
    }

    @Test
    void 토큰이_설정돼_있으면_헤더_없이는_401이다() throws Exception {
        mvc("s3cret").perform(post("/scrape"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.status").value("UNAUTHORIZED"));
        mvc("s3cret").perform(post("/scrape").header("X-Admin-Token", "wrong")).andExpect(status().isUnauthorized());

        verify(scrapingService, never()).scrapeNews();
    }

    @Test
    void 올바른_토큰이면_실행하고_결과를_JSON으로_돌려준다() throws Exception {
        when(scrapingService.scrapeNews()).thenReturn(ScrapeResult.completed(3));

        mvc("s3cret").perform(post("/scrape").header("X-Admin-Token", "s3cret"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("COMPLETED"))
                .andExpect(jsonPath("$.savedCount").value(3));
    }

    @Test
    void 쿨다운_안의_재요청은_429와_Retry_After를_준다() throws Exception {
        when(scrapingService.scrapeNews()).thenReturn(ScrapeResult.noNewArticles());
        MockMvc mvc = mvc("");

        mvc.perform(post("/scrape")).andExpect(status().isOk());
        clock.advance(Duration.ofSeconds(15));
        mvc.perform(post("/scrape"))
                .andExpect(status().isTooManyRequests())
                .andExpect(header().string("Retry-After", "45"))
                .andExpect(jsonPath("$.status").value("RATE_LIMITED"));

        verify(scrapingService, org.mockito.Mockito.times(1)).scrapeNews();
    }

    @Test
    void 이미_수집_중이면_409이고_쿨다운을_소모하지_않는다() throws Exception {
        when(scrapingService.isRunning()).thenReturn(true, false);
        when(scrapingService.scrapeNews()).thenReturn(ScrapeResult.completed(1));
        MockMvc mvc = mvc("");

        mvc.perform(post("/scrape")).andExpect(status().isConflict());
        mvc.perform(post("/scrape")).andExpect(status().isOk()); // 바로 다시 시도해도 통과
    }

    @Test
    void 페이지_구조_변경은_502로_드러난다() throws Exception {
        when(scrapingService.scrapeNews()).thenReturn(ScrapeResult.layoutChanged("https://stock.naver.com"));

        mvc("").perform(post("/scrape"))
                .andExpect(status().isBadGateway())
                .andExpect(jsonPath("$.status").value("LAYOUT_CHANGED"));
    }
}
