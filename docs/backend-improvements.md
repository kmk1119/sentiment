# 백엔드 개선 기록

수집 파이프라인을 다시 살펴보며 고친 네 가지를 **문제 → 원인 → 해결 → 검증** 순서로 정리했습니다.
네 항목 모두 하나의 질문에서 출발합니다. "수집이 잘못되면 그걸 누가, 언제 알 수 있는가?"

| # | 주제 | 핵심 변경 | 검증 |
| --- | --- | --- | --- |
| 1 | 수집 중복 실행 | `AtomicBoolean` 실행 가드, 긴 트랜잭션 제거, 실행 결과 타입 도입 | 동시 실행 재현 테스트 |
| 2 | 수동 수집 API 보호 | `GET` → `POST`, 관리자 토큰, 전역 쿨다운, 상태별 HTTP 코드 | MockMvc 테스트 + 실서버 확인 |
| 3 | 지수 계산 로직 중복 | 순수 함수 `FearGreedCalculator`로 통합 | 경계값 테스트 + 두 경로 일치 테스트 |
| 4 | 크롤러가 조용히 멈춤 | 수집·파싱·파이프라인 분리, HTML 픽스처 테스트, 헬스체크 | 픽스처 기반 테스트 + `/actuator/health` |

테스트는 5개 → **39개**가 되었고 모두 통과합니다(`./mvnw test`).

---

## 1. 수집 중복 실행

### 문제
10분마다 도는 스케줄러와 대시보드의 "지금 분석하기" 버튼이 같은 `ScrapingService.scrapeNews()`를 부릅니다.
두 실행이 겹치면 같은 기사 묶음이 Gemini로 두 번 가서 비용이 두 배로 들고, 같은 URL을 두 번 저장하려다
`url` 유니크 제약에 걸려 한쪽 실행 전체가 실패할 수 있었습니다.

### 원인
- 실행 중인지 확인하는 장치가 없었습니다. 신규 기사 판별은 "DB에 이 URL이 있는가"(`existsByUrl`)인데,
  두 실행이 모두 저장 전에 같은 기사를 읽으면 둘 다 "새 기사"로 판단합니다(check-then-act 경쟁).
- 메서드 전체에 `@Transactional`이 걸려 있어서 네이버 요청(최대 10초)과 Gemini 요청(최대 30초 × 여러 번) 동안
  DB 커넥션을 계속 붙잡고 있었습니다. 겹쳐 실행될수록 커넥션 풀이 빨리 바닥납니다.
- 예외를 메서드 안에서 모두 삼키고 `void`를 반환해서, 호출자는 성공했는지 실패했는지 알 수 없었습니다.
  버튼을 누르면 실패해도 항상 "완료"가 떴습니다.

### 해결
- **실행 가드**: `AtomicBoolean running`과 `compareAndSet(false, true)`로 확인과 진입을 원자적으로 처리합니다.
  이미 실행 중이면 기다리지 않고 바로 `SKIPPED_ALREADY_RUNNING`을 반환합니다. 락은 `finally`에서 풀어서
  예외가 나도 다음 실행이 막히지 않습니다.
  ([ScrapingService.java](../src/main/java/com/example/sentiment/service/ScrapingService.java))
  - 대기 락(`synchronized`, `ReentrantLock`) 대신 "건너뛰기"를 고른 이유: 뒤에 온 요청이 앞 실행을 기다렸다가
    다시 돌아도 새 기사는 이미 저장된 뒤라 할 일이 없습니다. 기다리게 하면 HTTP 스레드만 묶입니다.
- **긴 트랜잭션 제거**: 메서드에 걸린 `@Transactional`을 없앴습니다. 저장(`saveAll`)과 지수 기록
  (`IndexService.calculateAndRecordIndex`)은 각자 트랜잭션을 가지므로 외부 호출 중에는 커넥션을 잡지 않습니다.
- **실행 결과 타입**: `ScrapeResult(status, savedCount, message)`를 반환합니다. 상태는
  `COMPLETED / NO_NEW_ARTICLES / SKIPPED_ALREADY_RUNNING / LAYOUT_CHANGED / FAILED`이고,
  신규 기사를 하나도 채점하지 못한 경우도 이제 `FAILED`로 드러납니다.
  ([ScrapeResult.java](../src/main/java/com/example/sentiment/dto/ScrapeResult.java))

### 검증
[ScrapingServiceTest.java](../src/test/java/com/example/sentiment/service/ScrapingServiceTest.java)
`수집이_도는_동안_들어온_두_번째_요청은_건너뛴다`

- 첫 번째 실행을 별도 스레드에서 시작하고, 네이버 응답을 기다리는 지점에서 `CountDownLatch`로 멈춰 둡니다.
- 그 사이 두 번째 실행을 호출해서 `SKIPPED_ALREADY_RUNNING`이 나오는지 확인합니다.
- 첫 실행을 풀어 준 뒤 Gemini 배치 호출과 `saveAll`이 **정확히 한 번**만 일어났는지 검증합니다.
- `네트워크_예외는_삼키지_않고_FAILED로_돌려주며_다음_실행을_막지_않는다`: 타임아웃이 나도 락이 풀리는지 확인합니다.

### 한계와 다음 단계
가드는 JVM 하나 안에서만 동작합니다. 서버를 여러 대 띄우면 각 인스턴스의 스케줄러가 따로 돌기 때문에
DB 기반 분산 락(예: ShedLock의 `@SchedulerLock`)이 필요합니다. 지금은 단일 인스턴스 배포라 범위에서 뺐습니다.

---

## 2. 수동 수집 API 보호

### 문제
`GET /scrape`는 인증 없이 열려 있었고, 호출할 때마다 네이버 크롤링과 Gemini 호출(비용)이 일어났습니다.
- 주소만 알면 누구나 반복 호출해서 Gemini 사용량을 늘릴 수 있습니다.
- `GET`이라 메신저 링크 미리보기, 검색 엔진 크롤러, 브라우저 프리페치만으로도 실행됩니다.
- 실패해도 항상 `200 "완료!"`를 돌려줬습니다.

### 원인
상태를 바꾸고 비용이 드는 작업을 안전한(safe) 메서드인 `GET`에 매핑했고, 호출자와 호출 빈도를 제한하는 장치가 없었습니다.

### 해결
새 [ScrapeController.java](../src/main/java/com/example/sentiment/controller/ScrapeController.java)로 옮기고 단계별로 막습니다.

| 순서 | 검사 | 실패 시 |
| --- | --- | --- |
| 1 | `POST`만 허용 | `405 Method Not Allowed` |
| 2 | `scrape.admin-token`이 설정돼 있으면 `X-Admin-Token` 헤더가 일치해야 함 | `401 UNAUTHORIZED` |
| 3 | 이미 수집 중인지 | `409 SKIPPED_ALREADY_RUNNING` |
| 4 | 전역 쿨다운(기본 60초에 1회) | `429 RATE_LIMITED` + `Retry-After` 헤더 |
| 5 | 수집 실행 결과 | `200` 성공·새 기사 없음 / `502` 네이버·Gemini 실패 또는 구조 변경 |

- **토큰 비교**: `MessageDigest.isEqual`로 비교 시간을 일정하게 해서, 응답 시간 차이로 토큰을 한 글자씩
  추측하는 타이밍 공격을 막습니다. 토큰이 비어 있으면(로컬 개발) 인증 없이 열립니다.
- **쿨다운**: [ManualScrapeLimiter.java](../src/main/java/com/example/sentiment/controller/ManualScrapeLimiter.java)는
  마지막으로 통과한 시각을 `AtomicReference<Instant>`에 두고 CAS로 갱신합니다. 동시에 여러 요청이 몰려도 하나만 통과합니다.
  호출자를 구분하지 않는 전역 제한이라, 누가 부르든 수동 실행으로 생기는 Gemini 호출은 분당 1회를 넘지 않습니다.
- **409를 쿨다운보다 먼저 검사한 이유**: 스케줄러가 돌고 있을 때 들어온 요청이 실행도 못 하고 쿨다운만 소모하지 않게 하려는 것입니다.
- **대시보드**: 버튼이 `POST`로 요청하고, 서버가 보낸 사유(`409/429/502`)를 그대로 토스트로 보여줍니다.
  `401`을 받으면 토큰을 한 번 묻고 `localStorage`에 보관합니다.
  ([dashboard.html](../src/main/resources/templates/dashboard.html))

### 검증
[ScrapeControllerTest.java](../src/test/java/com/example/sentiment/controller/ScrapeControllerTest.java),
[ManualScrapeLimiterTest.java](../src/test/java/com/example/sentiment/controller/ManualScrapeLimiterTest.java)

- `GET /scrape` → 405, 수집 메서드는 한 번도 호출되지 않음
- 토큰 없음·틀림 → 401, 맞으면 200과 JSON 결과
- 15초 뒤 재요청 → 429, `Retry-After: 45`
- 실행 중 → 409, 직후 재요청은 통과(쿨다운 미소모)
- 쿨다운 경계: 시간을 직접 움직이는 테스트용 `Clock`으로 0초·20초·60초 시점을 확인
- 동시성: 16개 스레드가 동시에 `tryAcquire()`를 불러도 정확히 1개만 통과

실제 서버에서도 확인했습니다.

```
GET  /scrape  → 405
POST /scrape  → 200 {"status":"COMPLETED","savedCount":36,...}
POST /scrape  → 429  Retry-After: 48
```

### 한계와 다음 단계
- 토큰을 `localStorage`에 두는 방식은 개인용 대시보드 수준의 보호입니다. 여러 사람이 쓰면 Spring Security와
  세션·역할 기반 인증으로 바꾸는 게 맞습니다.
- 쿨다운도 인스턴스 메모리에 있습니다. 여러 대로 늘리면 Redis 같은 공용 저장소로 옮겨야 합니다.

---

## 3. 지수 계산 로직 중복

### 문제
`IndexService`의 `calculateFearAndGreedIndex()`(화면 표시용)와 `calculateAndRecordIndex()`(히스토리 기록용)가
같은 계산(평균 → 0~100 변환 → 반올림)을 각자 구현하고 있었습니다. 가중치나 반올림 규칙을 바꿀 때 한쪽만 고치면
**화면의 현재 지수와 추이 차트의 마지막 값이 서로 달라지는데**, 컴파일도 테스트도 이를 잡지 못합니다.

### 원인
계산 규칙이 DB 조회·캐시·영속화와 한 메서드에 섞여 있어서, 규칙만 떼어 재사용하거나 테스트할 수 없었습니다.

### 해결
계산 규칙을 스프링·DB와 무관한 순수 함수
[FearGreedCalculator.java](../src/main/java/com/example/sentiment/service/FearGreedCalculator.java)로 옮겼습니다.

- `calculate(점수 목록) → Snapshot(index, articleCount)`: null 점수 제외, 점수가 없으면 중립 50
- `determineStatus(index)`: 구간별 상태 판정도 함께 옮겼습니다. `IndexService.determineStatus`는 기존 호출부를 위해 위임만 합니다.
- `IndexService`의 두 메서드는 이제 "최신 50건 조회 → `FearGreedCalculator` 호출"이라는 같은 경로를 탑니다.
  캐시(`@Cacheable`/`@CacheEvict`)와 영속화 책임만 서비스에 남았습니다.

### 검증
- [FearGreedCalculatorTest.java](../src/test/java/com/example/sentiment/service/FearGreedCalculatorTest.java):
  빈 입력, null 점수 제외, 반올림(0.1234 → 56.2), 양 끝값(0·100), 상태 경계값 10개를 파라미터 테스트로 확인
- [IndexServiceTest.java](../src/test/java/com/example/sentiment/service/IndexServiceTest.java)
  `조회용_지수와_기록용_지수는_같은_값이고_기록에는_반영_기사_수가_남는다`:
  두 경로의 결과가 같고, 히스토리에 저장된 점수·상태·반영 기사 수(null 제외)가 맞는지 확인

---

## 4. 크롤러가 조용히 멈춤

### 문제
네이버 금융 주요뉴스가 `stock.naver.com`(클라이언트 렌더링)으로 옮겨가면서 서버 HTML에 기사 링크가 사라졌고,
크롤러는 매번 "신규 기사 없음"으로 끝났습니다. 에러가 아니라 정상 종료처럼 보여서 대시보드에
"자동 분석이 멈춰 있습니다"가 뜨기 전까지 아무도 몰랐습니다(커밋 `c33a818`에서 수정).

### 원인
- **테스트 불가능한 구조**: 네트워크 요청(Jsoup), HTML 파싱, DB 중복 확인, Gemini 호출, 저장이 메서드 하나에 들어 있어서
  "이 HTML이 들어오면 기사 N건이 나온다"를 네트워크 없이 검증할 방법이 없었습니다.
- **실패 신호 없음**: 셀렉터에 아무것도 걸리지 않는 상황과 정말 새 기사가 없는 상황이 바깥에서 똑같이 보였습니다.

### 해결
- **책임 분리** ([crawler](../src/main/java/com/example/sentiment/crawler/) 패키지)
  - `NewsPageFetcher`: 페이지를 가져오는 인터페이스. 실제 구현은 `JsoupNewsPageFetcher`, 테스트에서는 저장해 둔 HTML을 돌려줍니다.
  - `NaverNewsParser`: `Document` → 기사 목록. 셀렉터에 링크가 하나도 없으면 `layoutChanged = true`.
  - `ScrapingService`는 둘을 조합하는 파이프라인만 맡습니다.
- **구조 변경을 별도 상태로**: 파서가 구조 변경을 알리면 `LAYOUT_CHANGED`를 반환하고 Gemini는 호출하지 않습니다.
  수동 실행에서는 `502`로, 스케줄러에서는 `ERROR` 로그로 드러납니다.
- **헬스체크**: [ScrapingHealthIndicator.java](../src/main/java/com/example/sentiment/monitoring/ScrapingHealthIndicator.java)가
  마지막 수집 결과를 `/actuator/health`의 `scraping` 항목으로 노출합니다. `LAYOUT_CHANGED`나 `FAILED`면 `DOWN`이라
  업타임 모니터를 붙이면 바로 알림을 받을 수 있습니다.

  ```json
  "scraping": {
    "status": "UP",
    "details": { "running": false, "lastStatus": "COMPLETED",
                 "lastMessage": "신규 기사 36건을 분석해 저장했습니다.", "lastFinishedAt": "..." }
  }
  ```

### 검증
HTML 픽스처: [section-258.html](../src/test/resources/fixtures/naver/section-258.html)(정상 목록),
[layout-changed.html](../src/test/resources/fixtures/naver/layout-changed.html)(클라이언트 렌더링으로 링크가 사라진 페이지)

- [NaverNewsParserTest.java](../src/test/java/com/example/sentiment/crawler/NaverNewsParserTest.java)
  - 제목·절대 URL 추출(상대 경로 링크 포함), 같은 제목 속보 중복 제거, 빈 제목 건너뛰기
  - 링크가 없는 페이지 → `layoutChanged`
  - 링크는 있는데 제목이 모두 빈 경우는 구조 변경이 **아님**(오탐 방지)
- [ScrapingServiceTest.java](../src/test/java/com/example/sentiment/service/ScrapingServiceTest.java): 네트워크와 Gemini 없이 파이프라인 전체를 검증
  - 신규 기사 채점·저장·지수 기록 / 이미 저장된 URL은 Gemini에 보내지 않음
  - 배치 응답에서 빠진 기사만 단건 재채점 / 모두 실패하면 저장·지수 기록 없이 `FAILED`
  - 구조가 바뀐 페이지 → `LAYOUT_CHANGED`, Gemini 호출 0회

`c33a818` 때와 같은 일이 다시 생기면, 첫 수집에서 실행 결과가 `LAYOUT_CHANGED`로, 헬스체크가 `DOWN`으로 바뀝니다.
위 테스트가 이 동작을 고정해 둡니다.

### 한계와 다음 단계
- 픽스처는 파서가 의존하는 마크업만 남겨 만든 것입니다. 실제 페이지 스냅샷을 저장해 교체하면 더 현실적인 회귀 테스트가 됩니다.
- 헬스체크는 "마지막 실행"만 봅니다. "마지막 성공이 30분 넘게 없음" 같은 신선도 기준을 더하면 스케줄러 자체가 멈춘 경우도 잡을 수 있습니다.
- 지금은 `scraping`이 `DOWN`이면 전체 health도 `DOWN`이 됩니다. 쿠버네티스 liveness probe에 연결한다면 재시작으로 해결되는 문제가
  아니므로 별도 health group으로 분리해야 합니다.
