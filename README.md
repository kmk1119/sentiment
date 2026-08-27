sentiment/
├── 📂 node_modules/                  # 프론트엔드 라이브러리 패키지 (Git 제외)
├── 📂 src/
│   ├── 📂 main/
│   │   ├── 📂 java/com/example/sentiment/
│   │   │   ├── 📂 controller/        # 프론트엔드 요청 처리
│   │   │   │   └── ☕ ArticleController.java
│   │   │   ├── 📂 dto/               # 데이터 전송 객체
│   │   │   │   └── ☕ AiBriefingResponseDto.java
│   │   │   ├── 📂 entity/            # DB 테이블 매핑 객체
│   │   │   │   └── ☕ Article.java
│   │   │   ├── 📂 repository/        # DB 접근 인터페이스 (JPA)
│   │   │   │   └── ☕ ArticleRepository.java
│   │   │   ├── 📂 service/           # 핵심 비즈니스 로직
│   │   │   │   ├── ☕ GeminiService.java       (AI 프롬프트 및 API 통신)
│   │   │   │   ├── ☕ IndexService.java        (공포·탐욕 지수 계산)
│   │   │   │   └── ☕ ScrapingService.java     (네이버 금융 실시간 크롤링)
│   │   │   └── ☕ SentimentApplication.java    (스프링 부트 실행 클래스)
│   │   │
│   │   └── 📂 resources/             # 정적 리소스 및 설정
│   │       ├── 📂 static/css/
│   │       │   ├── 🎨 input.css
│   │       │   └── 🎨 output.css               (Tailwind 빌드 결과물)
│   │       ├── 📂 templates/
│   │       │   └── 📄 dashboard.html           (타임리프 UI 템플릿)
│   │       ├── ⚙️ application.properties        (서버 기본 설정)
│   │       └── ⚙️ application-secret.properties (DB 비밀번호 및 API 키 - Git 제외)
│   │
│   └── 📂 test/                      # 테스트 코드 영역
├── 📂 target/                        # 빌드 결과물 (Git 제외)
├── 📄 .gitignore                     # Git 업로드 제외 목록 설정
├── 📄 package.json                   # Tailwind CSS 및 npm 설정
└── 📄 package-lock.json