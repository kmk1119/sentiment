package com.example.sentiment.service;

import java.util.Collection;
import java.util.Objects;

import com.example.sentiment.entity.Article;

/**
 * 공포·탐욕 지수 계산 규칙을 한 곳에 모은 순수 함수.
 * DB·캐시·스프링에 의존하지 않으므로 입력 점수만으로 단위 테스트한다.
 */
public final class FearGreedCalculator {

    public static final double NEUTRAL = 50.0;

    private FearGreedCalculator() {}

    /** 계산 결과: 지수와, 실제로 반영된(점수가 있는) 기사 수 */
    public record Snapshot(double index, int articleCount) {
        public String status() {
            return determineStatus(index);
        }
    }

    /**
     * 감성 점수(-1.0 ~ 1.0)의 평균을 0 ~ 100으로 변환한다. 소수 첫째 자리 반올림.
     * null 점수는 제외하고, 반영할 점수가 없으면 중립(50)이다.
     */
    public static Snapshot calculate(Collection<Double> scores) {
        double sum = 0.0;
        int count = 0;
        for (Double score : scores) {
            if (score == null) continue;
            sum += score;
            count++;
        }
        if (count == 0) {
            return new Snapshot(NEUTRAL, 0);
        }
        double index = (sum / count + 1.0) * 50;
        return new Snapshot(Math.round(index * 10.0) / 10.0, count);
    }

    public static String determineStatus(double index) {
        if (index <= 24) return "극단적 공포";
        if (index < 45) return "공포";
        if (index <= 55) return "중립";
        if (index <= 75) return "탐욕";
        return "극단적 탐욕";
    }

    /** 편의 메서드: 기사 목록에서 점수만 뽑아 계산 */
    static Snapshot fromArticles(Collection<Article> articles) {
        return calculate(articles.stream()
                .filter(Objects::nonNull)
                .map(Article::getSentimentScore)
                .toList());
    }
}
