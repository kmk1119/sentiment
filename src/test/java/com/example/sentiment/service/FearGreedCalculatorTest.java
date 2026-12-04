package com.example.sentiment.service;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.Arrays;
import java.util.List;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

class FearGreedCalculatorTest {

    @Test
    void 점수가_없으면_중립_50이고_반영_기사_수는_0이다() {
        FearGreedCalculator.Snapshot snapshot = FearGreedCalculator.calculate(List.of());

        assertThat(snapshot.index()).isEqualTo(50.0);
        assertThat(snapshot.articleCount()).isZero();
    }

    @Test
    void null_점수는_평균과_기사_수에서_모두_제외한다() {
        // (1.0 + 0.5) / 2 = 0.75 → (0.75 + 1) * 50 = 87.5
        FearGreedCalculator.Snapshot snapshot = FearGreedCalculator.calculate(Arrays.asList(1.0, null, 0.5));

        assertThat(snapshot.index()).isEqualTo(87.5);
        assertThat(snapshot.articleCount()).isEqualTo(2);
    }

    @Test
    void 소수_첫째_자리에서_반올림한다() {
        // 평균 0.1234 → 56.17 → 56.2
        FearGreedCalculator.Snapshot snapshot = FearGreedCalculator.calculate(List.of(0.1234));

        assertThat(snapshot.index()).isEqualTo(56.2);
    }

    @Test
    void 양_끝값은_0과_100이다() {
        assertThat(FearGreedCalculator.calculate(List.of(-1.0, -1.0)).index()).isEqualTo(0.0);
        assertThat(FearGreedCalculator.calculate(List.of(1.0)).index()).isEqualTo(100.0);
    }

    @ParameterizedTest
    @CsvSource({
            "0, 극단적 공포", "24, 극단적 공포", "24.1, 공포", "44.9, 공포",
            "45, 중립", "55, 중립", "55.1, 탐욕", "75, 탐욕", "75.1, 극단적 탐욕", "100, 극단적 탐욕"
    })
    void 경계값마다_상태를_판정한다(double index, String expected) {
        assertThat(FearGreedCalculator.determineStatus(index)).isEqualTo(expected);
    }
}
