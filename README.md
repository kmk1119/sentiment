# 📈 Sentiment — AI 기반 시장 공포·탐욕 지수 대시보드

네이버 뉴스 증권 섹션의 최신 기사를 주기적으로 수집하고, **Google Gemini**로 각 기사 제목의 시장 영향(감성 점수)을 평가해
**공포·탐욕 지수(Fear & Greed Index)** 와 **AI 시장 브리핑**을 한 화면에서 보여주는 Spring Boot 웹 애플리케이션입니다.

<br>

## 🖼 화면

<p>
  <img src="docs/screenshots/dashboard-desktop.png" alt="데스크톱 대시보드: 공포·탐욕 지수 스펙트럼, AI 시장 요약, 지수 추이 차트" width="72%">
  &nbsp;
  <img src="docs/screenshots/dashboard-mobile.png" alt="모바일 대시보드" width="24%">
</p>

<br>

## ✨ 주요 기능

| 기능 | 설명 |
| --- | --- |
| 📰 뉴스 자동 수집 | Jsoup으로 [네이버 뉴스 경제 > 증권 섹션](https://news.naver.com/breakingnews/section/101/258)을 크롤링. 이미 저장된 URL과 같은 제목의 중복 속보는 건너뜀 |
| ⏱️ 스케줄러 | 기본 **10분마다** 자동 수집·분석 (`scheduler.scraping.cron`으로 조정, `scheduler.scraping.enabled`로 on/off) |
| 🤖 배치 감성 분석 | 신규 기사 제목 전체를 **한 번의 Gemini 호출**로 채점(-1.0 ~ 1.0). 배치 응답에서 빠진 기사만 단건 호출로 재시도 |
| 🌡️ 공포·탐욕 지수 | 최신 50개 기사 점수의 평균을 0~100으로 변환하고, 산출할 때마다 히스토리 테이블에 기록 |
| 📝 AI 시장 브리핑 | 최신 기사 20개를 바탕으로 3줄 요약 · 호재 · 악재를 생성해 DB에 저장 |
| 📊 대시보드 | 지수 게이지, 최근 30회 지수 추이 차트(ApexCharts), 기사 목록·검색, 수동 수집 버튼 |
| 🔌 REST API | 지수·브리핑·히스토리·기사 데이터를 JSON으로 제공 |
| ⚡ 캐싱 | 지수·브리핑 조회에 Spring Cache 적용, 새 데이터가 저장되면 캐시 무효화 |

<br>

> 🔧 수집 파이프라인의 동시성·API 보호·테스트 구조를 개선한 과정은 [docs/backend-improvements.md](docs/backend-improvements.md)에 문제 → 원인 → 해결 → 검증 순서로 정리했습니다.

<br>

## 🛠 기술 스택

- **Backend**: Java 25, Spring Boot 4.1 (Web MVC, Data JPA, Cache, Scheduling, Actuator), Lombok
- **Database**: MySQL
- **Crawling**: Jsoup 1.17
- **AI**: Google Gemini API (`gemini-3.5-flash-lite`, REST 호출)
- **Frontend**: Thymeleaf, Tailwind CSS 3, ApexCharts, Lucide Icons
- **Test**: JUnit 5, Mockito

<br>

## 🔄 동작 흐름

```
[스케줄러 10분 주기]  또는  [대시보드 "지금 분석하기" 버튼 → POST /scrape]
            │
            ▼
ScrapingService.scrapeNews()   ── 실행 중이면 건너뜀(SKIPPED_ALREADY_RUNNING)
   1. NewsPageFetcher로 목록 페이지 수집 → NaverNewsParser로 파싱
        └ 기사 링크가 없으면 LAYOUT_CHANGED로 종료 (페이지 구조 변경 감지)
      DB에 없는 URL만 추림
   2. GeminiService.analyzeSentimentScoresBatch()  ── 1회 호출로 일괄 채점
        └ 누락된 기사는 analyzeSentimentScore()로 단건 재시도
   3. Article 저장
   4. IndexService.calculateAndRecordIndex()  ── 지수 계산 + FearAndGreedHistory 저장
   5. GeminiService.generateMarketBriefing()  ── 브리핑 생성 + MarketBriefing 저장
   → ScrapeResult(status, savedCount, message) 반환, /actuator/health 의 scraping 항목에 반영
            │
            ▼
GET /  →  dashboard.html (지수 · 브리핑 · 추이 차트 · 기사 목록)
```

<br>

## 🌡️ 지수 계산 방식

```
지수 = (최신 50개 기사 감성 점수 평균 + 1.0) × 50      // 소수 첫째 자리 반올림
```

기사가 없거나 점수가 하나도 없으면 **50(중립)** 을 반환합니다.

| 지수 | 상태 |
| --- | --- |
| 0 ~ 24 | 극단적 공포 |
| 24 초과 ~ 45 미만 | 공포 |
| 45 ~ 55 | 중립 |
| 55 초과 ~ 75 | 탐욕 |
| 75 초과 | 극단적 탐욕 |

<br>

## 🔌 API

| Method | Path | 설명 |
| --- | --- | --- |
| GET | `/` | 대시보드 화면 |
| POST | `/scrape` | 뉴스 수집 + 감성 분석 즉시 실행. `scrape.admin-token` 설정 시 `X-Admin-Token` 헤더 필요, 60초 쿨다운. 응답: 200 / 401 / 409(실행 중) / 429(쿨다운) / 502(네이버·Gemini 실패) |
| GET | `/index` | 현재 지수를 텍스트로 반환 |
| GET | `/api/v1/market/index` | `{ "index": 62.3, "status": "탐욕" }` |
| GET | `/api/v1/market/briefing` | 최신 AI 브리핑 `{ summary, pros[], cons[] }` |
| GET | `/api/v1/market/history` | 최근 30회 지수 기록 |
| GET | `/api/v1/market/articles` | 최신 기사 50건 |
| GET | `/actuator/health` | 앱 상태 + 마지막 수집 결과(`scraping`) |

<br>

## 🗄️ 데이터 모델

| 테이블 | 내용 |
| --- | --- |
| `article` | 기사 제목, URL(unique), 감성 점수, 수집 시각 |
| `fear_and_greed_history` | 산출 시점의 지수, 상태, 반영 기사 수 |
| `market_briefing` (+ `_pros`, `_cons`) | AI 요약과 호재·악재 목록 |

테이블은 `spring.jpa.hibernate.ddl-auto=update`로 엔티티에서 자동 생성됩니다.

<br>

## 📁 프로젝트 구조

```
sentiment/
├── 📂 src/
│   ├── 📂 main/
│   │   ├── 📂 java/com/example/sentiment/
│   │   │   ├── 📂 config/
│   │   │   │   └── ☕ AppConfig.java                  (캐시·스케줄링·JPA Auditing·RestTemplate 설정)
│   │   │   ├── 📂 controller/
│   │   │   │   ├── ☕ ArticleController.java          (대시보드 화면, /index)
│   │   │   │   ├── ☕ MarketApiController.java        (/api/v1/market REST API)
│   │   │   │   ├── ☕ ScrapeController.java           (POST /scrape: 토큰·쿨다운·상태별 응답)
│   │   │   │   └── ☕ ManualScrapeLimiter.java        (수동 수집 전역 쿨다운)
│   │   │   ├── 📂 crawler/
│   │   │   │   ├── ☕ NewsPageFetcher.java            (목록 페이지 수집 인터페이스)
│   │   │   │   ├── ☕ JsoupNewsPageFetcher.java       (Jsoup 구현)
│   │   │   │   └── ☕ NaverNewsParser.java            (HTML → 기사 목록, 구조 변경 감지)
│   │   │   ├── 📂 dto/
│   │   │   │   ├── ☕ AiBriefingResponseDto.java      (AI 브리핑 응답)
│   │   │   │   ├── ☕ ScrapeResult.java               (수집 1회 실행 결과)
│   │   │   │   └── ☕ ScrapedNewsItem.java            (수집 직후 기사 임시 객체)
│   │   │   ├── 📂 entity/
│   │   │   │   ├── ☕ Article.java                    (기사 + 감성 점수)
│   │   │   │   ├── ☕ FearAndGreedHistory.java        (지수 시계열 기록)
│   │   │   │   └── ☕ MarketBriefing.java             (AI 시장 브리핑)
│   │   │   ├── 📂 monitoring/
│   │   │   │   └── ☕ ScrapingHealthIndicator.java    (/actuator/health 수집 상태)
│   │   │   ├── 📂 repository/                         (Spring Data JPA)
│   │   │   │   ├── ☕ ArticleRepository.java
│   │   │   │   ├── ☕ FearAndGreedHistoryRepository.java
│   │   │   │   └── ☕ MarketBriefingRepository.java
│   │   │   ├── 📂 scheduler/
│   │   │   │   └── ☕ NewsScrapingScheduler.java      (주기적 자동 수집)
│   │   │   ├── 📂 service/
│   │   │   │   ├── ☕ FearGreedCalculator.java        (지수 계산 규칙, 순수 함수)
│   │   │   │   ├── ☕ GeminiService.java              (Gemini 감성 채점·브리핑 생성)
│   │   │   │   ├── ☕ IndexService.java               (공포·탐욕 지수 계산·기록)
│   │   │   │   └── ☕ ScrapingService.java            (수집 파이프라인, 중복 실행 방지)
│   │   │   └── ☕ SentimentApplication.java           (스프링 부트 실행 클래스)
│   │   │
│   │   └── 📂 resources/
│   │       ├── 📂 static/css/
│   │       │   ├── 🎨 input.css
│   │       │   └── 🎨 output.css                      (Tailwind 빌드 결과물)
│   │       ├── 📂 templates/
│   │       │   └── 📄 dashboard.html                  (Thymeleaf 대시보드)
│   │       ├── ⚙️ application.properties               (서버·DB·스케줄러 설정)
│   │       └── ⚙️ application-secret.properties        (DB 비밀번호·API 키, Git 제외)
│   │
│   └── 📂 test/java/com/example/sentiment/
│       ├── ☕ SentimentApplicationTests.java
│       ├── 📂 controller/                             (POST /scrape, 쿨다운 테스트)
│       ├── 📂 crawler/                                (HTML 픽스처 파싱 테스트)
│       └── 📂 service/                                (지수 계산, 수집 파이프라인·동시 실행 테스트)
│   └── 📂 test/resources/fixtures/naver/              (네이버 목록 HTML 픽스처)
├── 📄 pom.xml                                         (Maven 설정)
├── 📄 package.json                                    (Tailwind CSS 빌드 스크립트)
├── 📄 tailwind.config.js
└── 📄 .gitignore
```

<br>

## 🚀 실행 방법

### 1. 사전 준비

- JDK 25
- MySQL (기본 접속 주소 `localhost:3307`)
- Node.js (Tailwind CSS 빌드 시에만 필요)
- [Google AI Studio](https://aistudio.google.com/)에서 발급한 Gemini API 키

### 2. 데이터베이스 생성

```sql
CREATE DATABASE sentiment_db DEFAULT CHARACTER SET utf8mb4;
```

포트나 계정이 다르면 `src/main/resources/application.properties`의 `spring.datasource.*` 값을 수정하세요.

### 3. 비밀 설정 파일 생성

`src/main/resources/application-secret.properties` 파일을 만들고 아래 값을 채웁니다. (Git에 올라가지 않습니다)

```properties
spring.datasource.password=YOUR_DB_PASSWORD
gemini.api.key=YOUR_GEMINI_API_KEY
```

### 4. 실행

```bash
# Windows
mvnw.cmd spring-boot:run

# macOS / Linux
./mvnw spring-boot:run
```

브라우저에서 <http://localhost:8080> 에 접속합니다. 처음에는 데이터가 없으므로 대시보드의 "지금 분석하기" 버튼을 누르거나 `curl -X POST http://localhost:8080/scrape` 를 호출하세요.

### 5. (선택) Tailwind CSS 빌드

```bash
npm install
npm run tailwind:build   # input.css → output.css, 변경 감지 모드
```

### 6. 테스트

```bash
./mvnw test
```

<br>

## ⚙️ 주요 설정

| 키 | 기본값 | 설명 |
| --- | --- | --- |
| `server.port` | `8080` | 서버 포트 |
| `scheduler.scraping.enabled` | `true` | 자동 수집 사용 여부 |
| `scheduler.scraping.cron` | `0 */10 * * * *` | 자동 수집 주기 (10분) |
| `spring.jpa.show-sql` | `true` | 실행 SQL 로그 출력 |
| `scrape.admin-token` | (빈 값) | 설정하면 `POST /scrape`에 `X-Admin-Token` 헤더 필요. 배포 시 `application-secret.properties`에 지정 |
| `scrape.manual-cooldown` | `60s` | 수동 수집 전역 쿨다운 |
