# 첫 방문 온보딩 ‘책’ 탭 표지 레일과 한·영 외부 인기 도서 순위 연동 변경안

> 2026-12-06 제품 오너 결정으로 운영자 수동 큐레이션 편향을 배제하고 **옵션 A(한국어: 도서관 정보나루 인기대출도서 `ISBN-13` → Kakao 메타 매칭 / 영어: Open Library 주간 인기 도서 → Google Books 메타 매칭, 서버 1일 캐시)**를 채택했다. [기획 #253](https://github.com/chawon/ott/issues/253)
>
> 기획 검토 기준은 `main` [`589ba57`](https://github.com/chawon/ott/commit/589ba57)이다. [플랫폼 현황](../platforms.md) · [기능 기준표](../feature-matrix.md) · [공통 계약](../product-contracts.md#titles) · [한국어 Kakao](../kakao-book-search.md) · [영어 Google Books](../google-books-en-search.md) · [KDC 내 서가](../kdc-bookshelf-v1.md) · [디자인 기준](../../DESIGN.md)

---

## 1. 사용자 문제와 완료 조건

- **현재 동작과 사용자 문제**:
  - 현재 첫 방문자용 온보딩 카드([`FirstLogActivationPanel.tsx:236-336`](../../apps/web/components/FirstLogActivationPanel.tsx#L236-L336) 및 네이티브 `FirstLogActivationCard`)는 **`영상` 탭에는 포스터 레일 2줄(`최근 이야기` + `인기 작품`)이 배치되어 포스터 한 번 클릭으로 첫 기록 초안이 열리지만, `책` 탭을 누르면 표지가 단 한 권도 없고 글자 버튼 3개(`읽는 중` · `읽었어요` · `읽고 싶어요`)와 검색 버튼만 나타난다.**
  - 심지어 홈 화면([`page.tsx:544-546`](../../apps/web/app/%5Blocale%5D/page.tsx#L544-L546))은 이미 `함께` 최근 이야기 목록(`discussions`)을 받아 오면서도 `movie`·`series`만 걸러 전달하고 `book` 항목은 버리고 있다.
  - 검색·외부 AI 디렉터리·이야기 티켓에서 들어온 독자는 첫 책을 기록하려면 책 제목을 떠올려 직접 검색해야 한다. 표지 선택이 첫 저장을 늘리는지는 공개 후 측정한다. [유입·첫 기록 기준선](../marketing/acquisition-baseline-2026-11-24.md)
  - 한편 현행 도서 검색 제공자인 **Kakao 책 API**([`KakaoBookClient.java`](../../apps/api/src/main/java/com/watchlog/api/kakao/KakaoBookClient.java))와 **Google Books API**([`GoogleBooksClient.java`](../../apps/api/src/main/java/com/watchlog/api/googlebooks/GoogleBooksClient.java))는 둘 다 검색어(`query`/`q`) 입력이 필수인 검색 전용 API여서 자체 인기·베스트셀러 목록을 제공하지 않으며, 운영자가 고정 도서 목록을 수동으로 넣으면 큐레이션 편향과 노후화 문제가 생긴다.

- **변경 후 기대 동작 (확정 옵션 A · `영상` 탭과 같은 두 줄 구성 · 언어별 1일 캐시)**:
  1. **첫째 줄 — `최근 이야기 올라온 책` (실제 사용자 활동 기반)**:
     - 홈이 이미 조회한 `함께` 최근 이야기(`discussions`) 중 `titleType === "book"` 항목을 걸러 책 표지 레일로 보여 준다.
  2. **둘째 줄 — `요즘 많이 읽는 책` (공공·오픈 객관 지표 → 기존 도서 카탈로그 변환 · 서버 1일 캐시)**:
     - **한국어 (`Accept-Language: ko` 및 기본값)**: 이미 서버에 키가 연동된 **국립중앙도서관 `도서관 정보나루`**([`Data4LibraryClient.java`](../../apps/api/src/main/java/com/watchlog/api/data4library/Data4LibraryClient.java))의 최근 30일 전국 공공도서관 **인기대출도서(`loanItemSrch`)**에서 상위 `ISBN-13` 목록만 하루 1회 가져온 뒤, 기존 **`KakaoBookClient` / [`BookSearchService.java`](../../apps/api/src/main/java/com/watchlog/api/book/BookSearchService.java)**로 매칭해 표지·저자·출판사·기존 `titleId`를 채워 반환한다.
     - **영어 (`Accept-Language: en*`)**: 인증 키가 불필요한 **Open Library 주간 인기 도서(`trending/weekly.json`)**에서 상위 도서 `ISBN`(또는 제목·저자)을 하루 1회 가져온 뒤, 기존 **`GoogleBooksClient` / `BookSearchService`**로 매칭해 표지·`sourceUrl`·기존 `titleId`를 채워 반환한다.
  3. **표지 클릭 → 초안 오픈 → 명시적 `기록 남기기`**:
     - 책 표지를 클릭하면 즉시 자동 저장하지 않고, `영상` 탭 포스터 클릭과 동일하게 해당 도서가 선택된 기록창 초안을 열어 사용자가 상태(`읽었어요` · `읽는 중` · `읽고 싶어요`)와 `그날의 순간`을 고른 뒤 **`기록 남기기`**(`#FF9933`)로 저장한다.

- **확인 시나리오와 기대 결과**:
  - ① **구버전 하위 호환**: 기존 설치 앱이 호출하는 `GET /api/titles/popular?limit=6`(`type` 미지정)은 기존과 동일하게 영상(`movie`·`series`) 목록만 반환해 구버전 네이티브 회귀 `0건` 확인
  - ② **한·영 외부 순위 조회 및 판본 식별자 보존**: `GET /api/titles/popular?type=book&limit=6` 호출 시 한국어 헤더는 정보나루 인기대출 `ISBN-13` 기반 `KAKAO`(또는 기존 DB `titleId` 재사용) 도서를, 영어 헤더는 Open Library 주간 인기 기반 `GOOGLE_BOOKS` 도서(`sourceUrl` 포함)를 반환하고 정보나루 자체 `bookImageURL`은 노출되지 않음 확인
  - ③ **Web `책` 탭 표지 선택 → 첫 기록 완료**: 기록 `0편` 상태에서 홈 온보딩 `책` 탭 전환 → `최근 이야기 올라온 책` 및 `요즘 많이 읽는 책` 표지 레일 노출(영문 `GOOGLE_BOOKS` 노출 시 공식 [`GoogleBooksAttribution.tsx`](../../apps/web/components/GoogleBooksAttribution.tsx) 출처 표기 준수 및 표지 해상도 확대 깨짐 없음 확인) → 표지 클릭 시 기록 초안 오픈 → `기록 남기기` 저장 시 온보딩 패널 정상 종료 확인
  - ④ **외부 API 장애 격리**: 정보나루·Open Library·Kakao·Google Books 중 일부가 타임아웃이나 `429`/`5xx`를 반환해도 홈 진입이 실패하지 않고 직전 유효 캐시 또는 빈 배열(`[]`)로 안전하게 폴백해 `함께` 도서 레일과 기존 `[다른 책 검색하기]` 버튼이 정상 동작함 확인

- **근거 · 대상 사용자 · 성공 지표 정의 (현재 `미측정`)**:
  - **근거 출처**: [유입·첫 기록·반복 기준선](../marketing/acquisition-baseline-2026-11-24.md), [`FirstLogActivationPanel.tsx`](../../apps/web/components/FirstLogActivationPanel.tsx), [`TitleController.java:62-71`](../../apps/api/src/main/java/com/watchlog/api/web/TitleController.java#L62-L71)
  - **대상 사용자**: 기록 `0편` 상태에서 ottline 홈에 처음 진입해 `책`(`Book`) 탭을 여는 한국어·영어 방문자
  - **확인 구간**: 1단계(`API + Web/PWA`) 배포 후 완료 28일(KST, 운영자·QA 제외)
  - **성공 지표 분자·분모 (현재 `미측정`)**:
    1. 온보딩에서 책 탭을 연 세션(`activation_content_type_select`, `contentType="book"`)을 분모로 삼는다. 두 줄 중 표지를 고른 세션 비율과 직접 검색에 들어간 세션 비율을 각각 집계하고, 같은 세션의 반복 클릭은 각 지표에서 한 번만 센다.
    2. 표지로 연 초안의 선택 경로(`activation_recent_book_discussion` 또는 `activation_popular_book`)를 실제 첫 저장까지 전달한다. 같은 초안에서 `기록 남기기`가 성공한 `first_log_create`(`titleType="book"`)만 각 경로에 귀속한다. 초안을 취소하거나 다른 책을 다시 고르면 이전 선택의 귀속을 끝낸다. [첫 저장 이벤트](../../apps/web/components/QuickLogCard.tsx)

- **담당 및 카드 구조**:
  - **기획 담당**: 제품 기획 담당 ([#253](https://github.com/chawon/ott/issues/253))
  - **관리 본부**는 1단계 [API #255](https://github.com/chawon/ott/issues/255)와 [Web/PWA #256](https://github.com/chawon/ott/issues/256)를 보통 우선순위로 배정했다. [본부 일정과 인수 기준](https://github.com/chawon/ott/issues/253#issuecomment-7454592441)

---

## 2. 공통 목표와 플랫폼 차이

- **[기능 기준표](../feature-matrix.md) 연계 및 공통 유지 원칙**:
  - **1. 검색과 작품 선택 & 도서 계약 준수**: 인기 도서 레일에서 선택한 책도 일반 도서 검색과 `100%` 동일한 식별자 계약([공통 계약](../product-contracts.md#titles) — `ISBN-10/13` 기반 기존 `NAVER`/`KAKAO`/`GOOGLE_BOOKS` `titleId` 재사용, 다른 판본 임의 병합 금지)을 따른다.
  - **Google Books 공식 출처 표기 ([google-books-en-search.md](../google-books-en-search.md) 준수)**: Google Books에서 가져온 결과에는 공식 `Powered by Google`(`62×30` PNG)을 인접 표시하고 각 책의 원문 링크를 제공한다. 같은 ISBN으로 기존 NAVER·KAKAO 식별자를 재사용해도 Google의 `sourceUrl`과 표기를 유지한다. [Google Books 공식 지침](https://developers.google.com/books/branding)
  - **표지 해상도 존중 (`.omd/preferences.md` 준수)**: 홈·온보딩 도서 표지는 제공자 원본 해상도를 넘어 과도하게 확대되어 흐릿해지지 않도록 카드 폭과 이미지 크기를 맞춘다.
  - **명시적 저장 원칙 ([DESIGN.md](../../DESIGN.md))**: 표지 클릭은 항상 미저장 기록 초안만 열며, 기존에 있던 3개 상태 버튼(`읽는 중` · `읽었어요` · `읽고 싶어요`)은 두 레일이 모두 비어 있을 때의 폴백(또는 하단 빠른 검색 보조)으로 정리해 화면 복잡도를 늘리지 않는다.

- **단계별 플랫폼 반영 범위**:
  - **1단계 (`API + Web/PWA`)**: 외부 검색·AI 디렉터리·추천 티켓 유입이 가장 먼저 도착하는 Web/PWA 홈 온보딩에 먼저 적용해 전환 효과를 확인한다.
  - **2단계 (`Android · iPhone/iPad · macOS · Windows`)**: 네이티브 앱의 첫 방문 온보딩 카드([`HomeScreen.kt:1509`](../../apps/android-native/app/src/main/java/app/ottline/ui/screens/HomeScreen.kt#L1509), `OttlineCore`, [`MainWindow.xaml:633`](../../apps/windows-native/src/Ottline.App/MainWindow.xaml#L633))에도 동일한 `GET /api/titles/popular?type=book` 응답을 연결한다(영문 Google Books 출처 표시 지원 바이너리 기준 준수).

---

## 3. 공통 계약

### 3-1. 인기 작품 API 확장 및 구버전 호환 (`GET /api/titles/popular`)

| 요청 | 동작 및 반환 | 캐시 · 폴백 기준 |
| --- | --- | --- |
| `GET /api/titles/popular?limit=6`<br>(`type` 생략 또는 `type=video`) | **기존 계약 100% 유지**: TMDB movie/tv 인기 작품 반환 ([`TitleController.java:62-71`](../../apps/api/src/main/java/com/watchlog/api/web/TitleController.java#L62-L71)) | 기존 언어/지역별 서버 1일 캐시 유지 (구버전 Android·Apple·Windows 무영향) |
| `GET /api/titles/popular?type=book&limit=6`<br>(`Accept-Language: ko` 또는 미지정) | 1. [`Data4LibraryClient`](../../apps/api/src/main/java/com/watchlog/api/data4library/Data4LibraryClient.java) `authKey`로 도서관 정보나루 `/api/loanItemSrch`(직전 30일 전국 인기대출도서, `format=json` — 초등 학습만화 편중 방지를 위해 성인/일반 대상 파라미터 또는 아동 분류 제외 여부를 실제 응답으로 점검) 호출 → 유효한 상위 `isbn13` 추출<br>2. 정보나루 `bookImageURL`은 버리고, 각 `isbn13`을 기존 `KakaoBookClient` / `BookSearchService`로 조회해 표지가 있는 유효 `TitleSearchItemDto`(`provider=KAKAO`, 기존 DB `titleId` 매핑 포함) 최대 `limit`건 구성 | 서버 내부 한국어 1일 캐시(upstream 일일 쿼터 소모 하루 1회 수준). 정보나루 키 미설정·타임아웃·Kakao 장애 시 직전 유효 캐시 또는 `200 []` 반환(홈 화면 오류 전파 금지) |
| `GET /api/titles/popular?type=book&limit=6`<br>(`Accept-Language: en*`) | 1. Open Library `GET https://openlibrary.org/trending/weekly.json` 호출 → 상위 작품의 `isbn`(없으면 `title + author`) 추출<br>2. 기존 `GoogleBooksClient` / `BookSearchService`(`langRestrict=en`, `printType=books`)로 조회해 표지가 있는 유효 `TitleSearchItemDto`(`provider=GOOGLE_BOOKS`, `sourceUrl` 및 기존 ISBN `titleId` 매핑 포함) 최대 `limit`건 구성 *(레거시 iOS 호환 정책이 필요한 경우 기존 `X-Book-Search-Capability` 분기 존중)* | 서버 내부 영어 1일 캐시. Open Library 또는 Google Books 장애/쿼터 초과 시 직전 유효 캐시 또는 `200 []` 반환 |

Open Library 순위의 단위는 작품이다. 12월 6일 주간 응답 상위 3건에는 제목·저자가 있었고 ISBN은 없었다. 제목·저자는 Google Books 후보 검색에 쓰고, 선택할 영문 판본을 식별하기 어려우면 다음 후보로 넘어간다. 기존 기록과의 판본 연결은 검증된 ISBN 또는 같은 제공자의 판본 ID로 확인한다. [주간 응답](https://openlibrary.org/trending/weekly.json?limit=3) · [기존 판본 식별 계약](../google-books-en-search.md)

영문 순위 조회는 실제 책 탭 수요에 맞춰 소량으로 수행한다. 결과를 24시간 재사용하고, 캐시 만료 때 겹치는 갱신 요청을 하나로 모은다. 앱과 연락처를 표시하고 호출 제한에 맞춰 재시도한다. 대량 수집이나 고트래픽 데이터 공급이 필요해지면 제공 방식을 다시 검토한다. [Open Library API 이용 지침](https://openlibrary.org/developers/api)

### 3-2. 한국어·영어 온보딩 `책` 탭 문구 ([DESIGN.md](../../DESIGN.md) 해요체 · sentence case)

| 요소 | 한국어 (`ko`) | 영어 (`en`) | 비고 |
| --- | --- | --- | --- |
| **`책` 탭 안내 제목** | `기억에 남는 책 한 권으로 시작해 보세요` | `Start with a book you remember` | 기존 온보딩 톤 유지 |
| **`책` 탭 안내 설명** | `표지를 골라 바로 기록을 열거나, 읽은 책을 직접 찾아볼 수 있어요.` | `Pick a cover to start a draft, or search for any book you read.` | `영상` 탭과 대칭 |
| **레일 1 소제목 (`함께` 기반)** | `최근 이야기가 오간 책` | `Recently discussed books` | 0건이면 해당 줄 숨김 |
| **레일 2 소제목 (인기 기반)** | `요즘 많이 읽는 책` | `Popular books right now` | 0건이면 해당 줄 숨김 (영문 `GOOGLE_BOOKS` 노출 시 공식 출처 표시 동반) |
| **하단 검색 버튼** | `다른 책 검색하기` | `Find another book` | 두 레일 모두 0건일 때만 기존 상태 선택·빈 안내 폴백 노출 |

### 3-3. 검토한 대안과 결정 근거

- **운영자 고정 도서 목록 하드코딩 vs 외부 객관 지표 자동 연동 (채택)**:
  - 한국어 순위는 정보나루 참여 도서관의 최근 30일 대출을, 영어 순위는 Open Library의 주간 관심을 반영한다. 운영자의 수동 선정을 줄이되 각 자료의 모집단과 적용한 필터를 기록한다. [정보나루 인기대출도서](https://www.data4library.kr/apiUtilization)
- **옵션 A (채택 — 도서관 정보나루 인기대출 + Open Library) vs 옵션 B (알라딘 베스트셀러 API + NYT API)**:
  - 기존 정보나루·Kakao·Google Books 연동을 재사용한다. 정보나루에서는 순위와 ISBN을 읽고, 표지는 확인된 판본의 기존 카탈로그에서 가져와 제공자의 표시 조건을 따른다.

---

## 4. 플랫폼별 반영

| 대상 | 변경과 소스 경로 | 검증 조건 | 상태와 근거 |
| --- | --- | --- | --- |
| **API** | [`TitleController.java`](../../apps/api/src/main/java/com/watchlog/api/web/TitleController.java) `GET /api/titles/popular`에 선택적 `type=book` 추가(기본값은 기존 영상 유지), [`Data4LibraryClient.java`](../../apps/api/src/main/java/com/watchlog/api/data4library/Data4LibraryClient.java) `loanItemSrch` `ISBN-13` 추출 + Open Library 주간 인기 클라이언트 + [`BookSearchService.java`](../../apps/api/src/main/java/com/watchlog/api/book/BookSearchService.java) 매칭 및 언어별 1일 캐시·장애 폴백(`200 []`) 구현 | ① `type` 미지정 시 기존 영상 응답 100% 일치, ② KO(정보나루→Kakao) / EN(Open Library→Google Books `sourceUrl`) 정상 변환 및 기존 ISBN `titleId` 보존, ③ 정보나루 `bookImageURL` 미사용, ④ 외부 장애 시 `200 []` 폴백 테스트 | [12월 18일 운영 확인](#12월-18일-운영-확인) · [API #255](https://github.com/chawon/ott/issues/255) |
| **Web/PWA** | [`page.tsx`](../../apps/web/app/%5Blocale%5D/page.tsx)에서 `discussions` 내 `book` 필터 전달 및 `GET /api/titles/popular?type=book` 호출 추가, [`FirstLogActivationPanel.tsx`](../../apps/web/components/FirstLogActivationPanel.tsx) `책` 탭을 2줄 표지 레일(`최근 이야기가 오간 책` + `요즘 많이 읽는 책`) + 하단 `다른 책 검색하기`로 개편, 영문 `GOOGLE_BOOKS` 노출 시 [`GoogleBooksAttribution.tsx`](../../apps/web/components/GoogleBooksAttribution.tsx) 표시 및 도서 표지 해상도 기준 적용 | 한·영 라이트/다크·모바일/데스크톱에서 표지 클릭 → 기록 초안 오픈 → `기록 남기기` 저장, 레일 0건 폴백, 표지 화질·출처 로고 검증 | [12월 18일 운영 확인](#12월-18일-운영-확인) · [Web/PWA #256](https://github.com/chawon/ott/issues/256) |
| **Android** | 2단계에서 [`HomeScreen.kt`](../../apps/android-native/app/src/main/java/app/ottline/ui/screens/HomeScreen.kt) `FirstLogActivationCard` `책` 탭에 동일 API 연동 | 1단계 Web 전환 검증 후 확장 (구버전은 기존 영상 `/titles/popular` 그대로 동작) | **2단계 확장 예정** |
| **iPhone** | 2단계에서 `OttlineCore` 온보딩 `책` 탭에 동일 API 및 Google Books 출처 표시 연동 | 1단계 Web 전환 검증 후 확장 | **2단계 확장 예정** |
| **iPad** | iPhone과 동일 (`OttlineCore` 공유) | 1단계 Web 전환 검증 후 확장 | **2단계 확장 예정** |
| **macOS** | iPhone과 동일 (`OttlineCore` 공유) | 1단계 Web 전환 검증 후 확장 | **2단계 확장 예정** |
| **Windows** | 2단계에서 [`MainWindow.xaml`](../../apps/windows-native/src/Ottline.App/MainWindow.xaml) `FirstLogActivationPanel` `책` 탭에 동일 API 연동(`#158` 출처 표기 보강과 함께 반영) | 1단계 Web 전환 검증 후 확장 | **2단계 확장 예정** |
| **확장 프로그램 (Chrome·Edge·Whale)** | 첫 방문 홈 온보딩 화면 없음 | 영향 없음 | **해당 없음** |
| **토스 인앱** | 별도 출시 번들 유지 (갱신 시 채택 여부 별도 판단) | 영향 없음 | **해당 없음** |
| **ChatGPT 앱** | 외부 읽기 전용 조회 채널로 홈 온보딩 화면 없음 | 영향 없음 | **해당 없음** |

---

## 5. 출시와 복구

- 정보나루·Kakao·Google Books의 기존 운영 키를 사용했다. 후보 조회는 읽기 전용이다. 저장할 때 같은 판본이 이미 있으면 기존 작품 ID와 서지 정보를 보존한다. 기기에만 있던 책인지 확인하지 못하면 동기화 대기열에 유지한다.
- 외부 순위를 가져오지 못하면 마지막 정상 목록이나 빈 배열을 반환한다. 인기 도서가 비어도 최근 이야기가 오간 책과 직접 검색은 사용할 수 있다.
- 배포를 되돌릴 때는 먼저 Web을 [직전 배포판 `2fb25fd`](https://github.com/chawon/ott/actions/runs/49685216099)으로 복구한다. API도 되돌려야 하면 [직전 배포판 `53ad93f`](https://github.com/chawon/ott/actions/runs/49215589675)으로 복구하고 기존 영상 조회와 동기화를 확인한다.

### 12월 18일 운영 확인

[API #310](https://github.com/chawon/ott/pull/310)과 [Web #309](https://github.com/chawon/ott/pull/309)를 병합했다. [공통 커밋 `b1b71a9`](https://github.com/chawon/ott/commit/b1b71a95ecad2684e1f40a7c28a2c0526908fff9)에서 [API 검사](https://github.com/chawon/ott/actions/runs/49988357334)와 [Web 검사](https://github.com/chawon/ott/actions/runs/49988325062)를 통과했다. [API 배포](https://github.com/chawon/ott/actions/runs/50195782551) 후 공개 주소로 응답을 확인하고 같은 커밋으로 [Web을 배포했다](https://github.com/chawon/ott/actions/runs/50196239840).

- **운영 API**에서 첫 조회는 두 언어 모두 빈 목록이었다. 순위 갱신 후 `GET /api/titles/popular?type=book&limit=6`은 한국어 Kakao 6권과 영어 Google Books 6권을 반환했다. `limit=20`은 각각 20권과 6권이었다. 표지, 영문 원문 링크, 언어 미지정 시 한국어 응답, 구형 iOS의 한국어 유지와 출처 표시 지원 시 영어 전환을 확인했다. 두 언어 모두 `type` 생략과 `type=video`의 영상 6편과 순서가 같았다.
- **운영 Web**에서 Chromium 160의 한국어 390px·영어 1280px 화면을 확인했다. 책 탭을 열 때 인기 도서를 한 번 요청했고, 한·영 각각 표지 6개와 영문 Google Books 출처·원문 링크를 확인했다. 직접 검색을 열었다 닫거나 키보드로 연 초안을 취소하면 기록과 대기열은 모두 0건이었다. 오프라인에서 직접 저장했을 때 선택한 판본의 기록과 동기화 대기열에 같은 기록 ID가 한 건씩 남았다.
- **배포 직후** Argo CD는 `Synced / Healthy`였고 두 Pod의 이미지와 `APP_VERSION`은 위 커밋과 일치했다. 09시 55분(KST)에 `/.well-known/ottline-version`이 한 차례 502를 반환한 뒤 `b1b71a9`를 반환했다. 이어 `/`와 `/en`, 버전 주소를 각각 세 번 확인해 모두 200을 받았다.
- **저장 검증**은 임시 브라우저에서 진행했다. 운영 서버로 테스트 기록과 분석 이벤트를 보내지 않았다. 서버 저장과 다른 기기 동기화는 [격리 API](https://github.com/chawon/ott/issues/255#issuecomment-7795032181)와 [Web 통합 검증](https://github.com/chawon/ott/issues/256#issuecomment-7795078139)에서 확인했다. 휴대폰 실기기는 이번 운영 확인에서 제외했다.

---

## 6. 출시 후 개선 판단

- **2026년 12월 19일부터 2027년 1월 15일까지** 28일간(KST) 운영자·QA 세션을 제외하고 온보딩 `책` 탭 진입 대비 표지 선택 및 도서 첫 기록 저장 추이를 확인한다.
- **판단 기준**:
  - **2단계 네이티브 확대**는 Web 공개 후 28일의 표지 선택·직접 검색·실제 첫 저장 결과를 확인한 뒤 Android·Apple·Windows별로 결정한다.
  - **후보 구성 미세 조정**: 정보나루 인기대출 상위권에 아동 학습만화 등이 과도하게 섞이는 현상이 관찰되면, 정보나루 `loanItemSrch`의 성인/일반 KDC 필터 파라미터 적용 또는 직전 14일 대출 급상승(`hotTrend`) 혼합을 후속 조정한다.
