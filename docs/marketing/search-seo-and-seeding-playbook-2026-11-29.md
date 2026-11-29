# 검색 콘솔 진단 기반 웹 SEO 개선안 및 외부 채널 시딩 실행안 (2026-11-29)

- **기준일**: `2026-11-29` (`main` [`da54cf0`](https://github.com/chawon/ott/commit/da54cf0))
- **실제 공개 버전 기준**: Web·API 운영 `33942ae` · iPhone·iPad·macOS `2.0.1` · Android 공개 `2.0.5` *(2.0.6 심사 대기)* · Windows 공개 `2.0.3.0` *(2.0.4.0 심사 대기)* · Chrome·Edge 확장 `0.1.0` *(소스 `0.1.1`)*
- **담당 역할**: 마케팅 담당 (`플랫폼=공통`)
- **연결 카드·이슈**: [채널별 기준선 카드 `313863452`](https://github.com/users/chawon/projects/1/views/2?pane=issue&itemId=313863452) · [출시 안내·실험 카드 `313863479`](https://github.com/users/chawon/projects/1/views/2?pane=issue&itemId=313863479) · [스토어 ASO #187](https://github.com/chawon/ott/issues/187) · [웹 SEO·가이드 확장 #190](https://github.com/chawon/ott/issues/190)
- **기준 문서**: [채널별 기준선 (2026-11-24)](acquisition-baseline-2026-11-24.md) · [스토어 노출 점검·오티티라인 ASO (2026-11-28)](store-search-visibility-and-ko-brand-aso-2026-11-28.md) · [경쟁 리서치](../research/competitor-landscape-2026-11.md) · [플랫폼 현황](../platforms.md) · [마케팅 운영](../marketing-operations.md) · [DESIGN.md](../../DESIGN.md)

> **공개 문서·실행 경계**: Google Search Console과 네이버 서치어드바이저의 세부 원천 노출·클릭·CTR 수치는 비공개 [마케팅 기준선 카드 `313863452`](https://github.com/users/chawon/projects/1/views/2?pane=issue&itemId=313863452)에 기간·단위·출처와 함께 보관합니다. 이 문서는 공개 가능한 **정성 진단, 웹 SEO 개선 명세(실행 1), 즉시 게시 가능한 외부 채널 시딩 완성 원고·일정표(실행 2), 연말 결산 캠페인 연계 메모(실행 3)**를 정리합니다. 외부 게시 실행은 계정 소유자 승인 및 직접 게시로 진행합니다.

---

## 1. 검색 콘솔(Google · 네이버) 교차 진단 요약 (`2026-11-29`)

Google Search Console(최근 3개월 웹 텍스트 검색)과 네이버 서치어드바이저 상위 검색어·웹문서를 교차 점검한 결과, 자연 검색 유입이 정체된 구조적 원인은 **온사이트(제목·스니펫·랜딩 범위)**와 **오프사이트(외부 백링크·브랜드 언급 부재)** 두 축에 동시에 존재합니다.

| 진단 영역 | 콘솔에서 확인된 패턴 | 원인 및 유입 개선 방향 |
| --- | --- | --- |
| **한국어 실제 유입 키워드 축** | 실제 클릭은 `영상`·`시리즈`가 아니라 **`영화·드라마` + `시청/본거 기록 앱`**, **`OTT 시청기록`**, **`감상 메모`**, **`비공개 영화·드라마·책 기록 앱`** 조합에서 발생 | 유일하게 `<title>` 앞머리에 `영화·드라마 시청 기록 앱`을 둔 `/guide/movie-series-log`가 클릭 대부분을 견인. 같은 원칙을 `/`·`/about`·`/guide`·`/guide/ott-watch-log`·`/guide/book-log` 전반으로 확장 |
| **노출 대비 저CTR·무클릭 페이지** | `/about`은 높은 노출에도 CTR이 낮고, `/guide`·`/guide/ott-watch-log`·`/guide/book-log`·영문 가이드 3편은 노출 대비 클릭이 거의 발생하지 않음 | `/about` 제목에 `드라마`가 빠지고 `소개 및 사용법`이 매뉴얼 어감을 줌. `/guide/book-log`는 감성형 제목으로 `독서 기록 앱`·`북로그` 검색어 매칭 자체가 부족 |
| **무관 검색어 오인 노출 노이즈** | 한국어에서 `영화다시보기 흔적`, TV 예능 다시보기, OTT 플레이어 사용법 검색에 허수 노출 발생; 영문 `/en/about`은 해외 IPTV 유사명(`ott line`, `line ott`) 검색 혼입 비중이 큼 | [`guides.ts`](../../apps/web/lib/guides.ts#L246) 본문의 `"흔적"` 어휘 교체 및 영문 `<title>`·설명에 무료 영화·시리즈·책 트래커 정체성 명시 |
| **도메인 권위·외부 접점 공백** | 핵심 비브랜드 검색어(`영화 기록 앱` 등)가 1페이지 하단~2페이지에 머물고 `독서 기록 앱`·`오티티라인` 검색 노출이 형성되지 않음 | 웹 내부 메타 개선만으로는 1페이지 상위 진입 한계가 뚜렷함. 영구 디렉토리·커뮤니티·블로그·소셜 시딩으로 **초기 직접 유입 + 도메인 링크 + 브랜드 검색(`오티티라인`)**을 동시에 점화 |

---

## 2. 실행 1 — 웹 On-Page SEO 개선 및 신규 검색 의도형 가이드 2편 초안 ([#190](https://github.com/chawon/ott/issues/190))

> 개인 타임라인·설정 화면의 `noindex` 경계는 유지하며([`test-seo-runtime.mjs`](../../apps/web/scripts/test-seo-runtime.mjs#L299-L330)), Next.js [`layout.tsx`](../../apps/web/app/%5Blocale%5D/layout.tsx#L35-L38)의 `titleTemplate: "%s | ottline"` 및 `<title> === og:title === twitter:title` 계약에 맞춰 자식 페이지 제목에는 `| ottline`을 중복 기재하지 않습니다.

### 2-1. 기존 6개 공개 경로 `<title>` · `metaDescription` 정비 대조표

| 경로 | 대상 키 / 파일 | 한국어 개선 초안 | English draft |
| --- | --- | --- | --- |
| **`/` · `/en`** | `Metadata.titleDefault` ([`ko.json`](../../apps/web/messages/ko.json) · [`en.json`](../../apps/web/messages/en.json)) | `영화·드라마·책 기록 앱 ottline(오티티라인) \| 가입 없이 남기는 내 타임라인` | `Free Movie, TV Series & Book Tracker App \| ottline` |
| **`/` · `/en`** | `Metadata.description` | `넷플릭스·티빙·디즈니+ 등 OTT 시청 기록과 영화·드라마·독서 기록을 가입 없이 비공개 타임라인에 남기고 다시 펼쳐보세요.` | `Keep movies, TV series, and books on a calm, private personal timeline without signing up first. Free on Web, iPhone, iPad, Mac, Android, and Windows.` |
| **`/about` · `/en/about`** | `About.title` *(템플릿 `\| ottline` 자동 부착)* | `영화·드라마·독서 기록 앱 소개 — 가입 없이 비공개로 시작` | `Free Movie, TV Series & Book Tracker App (No Sign-Up)` |
| **`/about` · `/en/about`** | `About.description` | `ottline(오티티라인)은 넷플릭스·티빙 등 OTT 시청 기록과 영화·드라마·책 독서 기록을 가입 없이 비공개 타임라인에 모으는 무료 기록 앱이에요. 웹·iPhone·iPad·Mac·Android·Windows에서 같은 기록을 이어볼 수 있어요.` | `ottline is a free, private-first personal timeline for movies, TV series, and books—no mandatory sign-up, no ads, and no star-rating pressure. Available on Web, iPhone, iPad, Mac, Android, and Windows.` |
| **`/guide` · `/en/guide`** | `koHub` · `enHub.metaTitle` ([`guides.ts`](../../apps/web/lib/guides.ts#L71-L105)) | `영화·드라마·독서 기록 시작 가이드 — 비공개 감상 노트` | `Movie, TV series, and book tracker guides` |
| **`/guide/ott-watch-log`** | `ott-watch-log` `metaTitle` / `metaDescription` | **제목**: `넷플릭스·티빙 OTT 시청 기록 정리 앱, 흩어진 본 작품 한곳에 모으기`<br>**설명**: `ottline(오티티라인)에서 영화와 드라마를 검색해 상태를 고른 뒤 ‘기록 남기기’로 저장하고, 세 가지 느낌·플랫폼·장소·상황과 메모를 더해 나만의 OTT 시청 기록 타임라인을 만드는 방법을 안내해요.` | **Title**: `Streaming & OTT watch history tracker: keep every service in one timeline`<br>**Desc**: `Keep an OTT watch log with ottline. Search movies and series, choose a status, press Keep this record, and add optional feelings, dates, platforms, or notes.` |
| **`/guide/movie-series-log`** | `movie-series-log` `metaTitle` / `metaDescription` | **제목**: `영화·드라마 시청 기록 앱, 시즌·회차와 감상 메모 남기는 방법`<br>**설명**: `영화·드라마 시청 기록 앱 ottline(오티티라인)에서 시청 상태와 시즌·회차를 남기고, 세 가지 느낌·날짜·장소·상황과 감상 메모를 더해 타임라인으로 돌아보는 방법을 알아보세요.` | **Title**: `Movie and TV series log app: track seasons, episodes, and notes`<br>**Desc**: `Keep a movie and TV series timeline in ottline with watch status, seasons, episodes, and optional feelings, dates, places, occasions, and notes.` |
| **`/guide/book-log`** | `book-log` `metaTitle` / `metaDescription` | **제목**: `독서 기록 앱·북로그, 별점 부담 없이 읽은 책과 메모 남기기`<br>**설명**: `독서 기록 앱 ottline(오티티라인)에서 책 제목이나 저자를 검색해 읽기 상태를 고르고, 날짜·장소·세 가지 느낌과 한 줄 메모를 비공개 북로그 타임라인에 차곡차곡 남기는 방법을 알아보세요.` | **Title**: `Private book log & reading tracker app without star-rating pressure`<br>**Desc**: `Search by book title or author and keep reading status, dates, places, occasions, three simple feelings, and notes in your personal ottline book timeline.` |

#### `apps/web/lib/guides.ts` 잔여 구 용어·오인 노이즈 동시 수정 지점
1. [`guides.ts`](../../apps/web/lib/guides.ts#L113) · [`guides.ts`](../../apps/web/lib/guides.ts#L189): `metaDescription` 내 `느낌(평점)` → **`세 가지 느낌`**으로 정정.
2. [`guides.ts`](../../apps/web/lib/guides.ts#L167) · [`guides.ts`](../../apps/web/lib/guides.ts#L248): 본문 내 `‘함께 화면에도 나누기’` → **`‘함께 나누기’`**로 통일(`DESIGN.md` 기준 공개 동작은 `‘함께 나누기’`, 둘러보기 화면은 `‘함께’`).
3. [`guides.ts`](../../apps/web/lib/guides.ts#L246): 섹션 제목 `"공개 기록은 가까운 흔적처럼 만나요"` → **`"원할 때만 ‘함께’에 이야기를 나눠요"`**로 교체해 무관 검색어(`영화다시보기 흔적`) 오인 매칭 원인 제거.

---

### 2-2. 신규 검색 의도형 가이드 2편 초안 (`GUIDE_SLUGS` 확장, KO·EN)

#### 신규 가이드 A: `private-media-book-log` (비공개 통합 기록 앱 · 별점/SNS 부담 없음)
- **타깃 검색 의도**: KO `영화 드라마 책 기록 앱 비공개`, `나만 보는 영화 독서 기록 어플`, `별점 없는 감상 노트` / EN `private movie tv and book tracker without sign up`, `calm media journal without social feed`
- **재사용 공개 이미지**: `/guides/v2-brand-ko-home.png` · `/guides/v2-brand-en-home.png` (검수 완료 자산)
- **한국어 초안**:
  - `metaTitle`: `비공개 영화·드라마·책 기록 앱, 가입·별점 부담 없이 나만 보는 기록장`
  - `metaDescription`: `영화·드라마·책을 한곳에 모으고 싶지만 회원가입이나 공개 평점이 부담스러울 때, 기본 비공개·무료·광고 없는 개인 타임라인 ottline(오티티라인) 활용법을 안내해요.`
  - `eyebrow`: `비공개 통합 기록`
  - `title`: `나만 보는 영화·드라마·책 기록장, 가입 없이 시작해요`
  - `summary`: `누군가에게 보여줄 서평이나 별점 경쟁 없이, 내가 본 영화와 드라마, 읽은 책을 조용히 모아두고 싶을 때가 있어요. ottline(오티티라인)은 기본 비공개 개인 타임라인에서 시작해요.`
  - **섹션 4단 구성**:
    1. **회원가입도, 공개 프로필도 먼저 묻지 않아요**: 앱이나 웹을 열자마자 작품을 검색하고 상태를 고른 뒤 **‘기록 남기기’**를 누르면 기록이 먼저 내 기기에 보관돼요.
    2. **영화·드라마·책을 한 타임라인에 묶어둬요**: 영상 앱과 독서 앱을 따로 오가지 않아도 같은 달에 본 영화·시리즈와 읽은 책이 날짜순으로 이어지고, 책은 내 서가로 따로 모아볼 수 있어요.
    3. **별점 대신 세 가지 느낌, 메모는 비워도 완성돼요**: 영상은 `아쉬워요 / 볼만해요 / 최고예요`, 책은 `아쉬워요 / 무난해요 / 인생책` 가운데 원할 때만 고를 수 있어요. 메모 없이 제목과 상태만 남겨도 온전한 기록이에요.
    4. **공유는 100% 선택, 원할 때만 나누거나 백업해요**: 메모를 적는 것만으로 공개되지 않아요. 원할 때만 **‘함께 나누기’**로 내 메모를 나누거나 `공유 카드`로 저장하고, 언제든 CSV 파일로 내 기록을 내려받을 수 있어요.
  - **하단 CTA**: `나만 보는 첫 기록을 남겨볼까요?` / `회원가입 없이 방금 본 작품이나 읽고 있는 책 한 권부터 시작해 보세요.` / 버튼 `첫 기록 시작하기`
- **English draft**:
  - `metaTitle`: `Private movie, TV & book tracker without sign-up or social pressure`
  - `metaDescription`: `Keep movies, TV series, and books together in one private-first personal timeline without creating an account, chasing ratings, or posting to a social feed.`
  - `eyebrow`: `Private media & book log`
  - `title`: `A quiet place to keep movies, series, and books just for yourself`
  - `summary`: `Not every film or book needs a public review or a five-star debate. ottline starts as a private personal timeline on your device, with no mandatory sign-up and no ads.`
  - **4 sections**:
    1. **Start right away with no account wall**: Search a title, choose a status, and tap **‘Keep this record’** to save it locally on your device first.
    2. **Keep films, series, and books on one timeline**: See what you watched and read in the same season without juggling separate apps, and filter by video or book anytime.
    3. **Three simple feelings instead of star stress**: Optionally choose a feeling (`Excellent`, `Worth watching`, `Disappointing` for video; `Life-changing`, `Not bad`, `Disappointing` for books) or leave both feeling and note blank.
    4. **Private by default, export whenever you like**: Writing a note never publishes it automatically. Share in *Together* or make a share card only when you choose, and export your full timeline as CSV for free.
  - **CTA**: `Ready to keep your first private record?` / `Start with one movie, series, or book—no sign-up required.` / Button `Start your first record`

#### 신규 가이드 B: `cross-platform-timeline` (5대 OS 멀티 기기 연동 · 크로스플랫폼 대안)
- **타깃 검색 의도**: KO `아이폰 맥 윈도우 안드로이드 영화 독서 기록 연동`, `PC 모바일 시청 기록 앱` / EN `free cross-platform movie and book tracker for Mac, Windows, iOS, and Android`
- **재사용 공개 이미지**: `/guides/v2-brand-ko-space.png` · `/guides/v2-brand-en-space.png` (검수 완료 자산)
- **한국어 초안**:
  - `metaTitle`: `아이폰·맥·윈도우·안드로이드 영화·독서 기록 연동, 기기 바뀌어도 이어쓰기`
  - `metaDescription`: `웹, iPhone, iPad, Mac, Android, Windows 어디서나 같은 영화·드라마·책 타임라인을 이어보는 방법과 ‘내 공간’ 기록 연결 코드 사용법을 안내해요.`
  - `eyebrow`: `멀티 기기 이어쓰기`
  - `title`: `폰에서 남기고 Mac·Windows에서도 그대로 이어봐요`
  - `summary`: `특정 운영체제에만 묶인 기록 앱은 PC나 폰을 바꿀 때 기록이 끊기기 쉬워요. ottline(오티티라인)은 웹과 5대 OS 네이티브 앱에서 같은 타임라인을 무료로 이어갈 수 있어요.`
  - **섹션 4단 구성**:
    1. **웹에서 시작해 내 기기에 맞는 앱으로 확장해요**: Web/PWA, iPhone·iPad(`2.0.1`), Mac(`2.0.1`), Android(`2.0.5`), Windows(`2.0.3.0`)를 모두 지원해요.
    2. **기기별 위젯과 빠른 기록으로 가까이 둬요**: iPhone·iPad는 홈 화면(소형·중형)·잠금 화면 위젯 3종과 공유 시트를, Mac은 데스크톱·알림 센터 위젯 3종(소형·중형·대형)과 `⌘N`을, Windows는 Windows 11 위젯과 `Ctrl+Shift+O`를, Android는 홈 화면 빠른 기록 위젯을 지원해요.
    3. **‘내 공간’의 기록 연결 코드로 안전하게 이어가요**: 첫 기록이 동기화되면 `내 공간`에 `기록 연결 코드`가 생겨요. 다른 기기의 `내 공간`에 같은 코드를 입력하면 기존 타임라인을 그대로 불러와요.
    4. **로컬 우선 저장과 CSV 백업으로 안심해요**: 오프라인에서도 기기에 먼저 보관되고 온라인 시 동기화돼요. `복구 카드` 보관과 CSV 내보내기, 기기 초기화·서버 계정 전체 삭제 구분을 지원해요.
  - **하단 CTA**: `지금 쓰는 기기에서 바로 시작해 볼까요?` / `웹에서 첫 기록을 남긴 뒤 iPhone·Mac·Android·Windows 앱과 이어볼 수 있어요.` / 버튼 `내 타임라인 시작하기`
- **English draft**:
  - `metaTitle`: `Cross-platform movie, series & book tracker for Mac, Windows, iOS & Android`
  - `metaDescription`: `Continue the same movie, TV series, and book timeline across Web, iPhone, iPad, Mac, Android, and Windows for free using your record connection code in My space.`
  - `eyebrow`: `Cross-platform timeline`
  - `title`: `One timeline across Mac, Windows, iPhone, iPad, Android, and the web`
  - `summary`: `Many media trackers lock you into a single ecosystem or a paid sync tier. ottline keeps your movies, series, and books synced across desktop, mobile, and web for free.`
  - **4 sections**:
    1. **Start on the web, continue in native apps**: Available on Web/PWA, iPhone & iPad (`2.0.1`), macOS (`2.0.1`), Android (`2.0.5`), and Windows (`2.0.3.0`) with no sign-up required to start.
    2. **Widgets built for each platform**: iPhone & iPad include Small/Medium Home Screen widgets, Lock Screen widgets, and Share Sheet logging; macOS includes Small/Medium/Large desktop and Notification Center widgets (`⌘N`); Windows includes Windows 11 widgets (`Ctrl+Shift+O`); Android includes a Home Screen quick-record widget.
    3. **Link devices with your record connection code**: Open *My space* to find your `record connection code` and enter it on another device to carry the same timeline forward.
    4. **Local-first storage and free CSV export**: Records save to your device first, sync when online, and stay portable with free CSV export and a private `recovery card`.
  - **CTA**: `Start your timeline on any device` / `Keep your first record on the web, then continue on Mac, Windows, iOS, or Android.` / Button `Start recording`

### 2-3. Web 구현 시 동반 갱신 파일 체크리스트 (CI 누락 방지)
- [`apps/web/lib/guides.ts`](../../apps/web/lib/guides.ts): `GUIDE_SLUGS` 3개 → 5개, `updatedAt: "2026-11-29"`, 구 용어·노이즈 문구 정리
- [`apps/web/app/[locale]/guide/page.tsx`](../../apps/web/app/%5Blocale%5D/guide/page.tsx): `guideIcons`에 신규 2개 슬러그 추가 및 5카드 그리드 배치 확인
- [`apps/web/app/[locale]/about/page.tsx`](../../apps/web/app/%5Blocale%5D/about/page.tsx) · [`apps/web/app/sitemap.ts`](../../apps/web/app/sitemap.ts): `/about` 가이드 링크 및 `ABOUT_CONTENT_DATE` 갱신
- [`apps/web/lib/seo-boundary.test.mjs`](../../apps/web/lib/seo-boundary.test.mjs#L57-L73): L62 슬러그 목록, L66 `ko.About.title` 단언 갱신
- [`apps/web/scripts/test-seo-runtime.mjs`](../../apps/web/scripts/test-seo-runtime.mjs#L68): L68 `entries.length` (`19` → `23`), L228 `/about` `lastmod`, L289 `articles` (`6` → `10`) 갱신

---

## 3. 실행 2 — 외부 채널별 맞춤 시딩 완성 원고 및 실행 일정표 (비용 0원)

> **공개 버전·프라이버시 가드레일**: 아래 모든 원고는 `2026-11-29` 현재 스토어에 실제 공개된 버전(**Web/PWA, iPhone·iPad `2.0.1`, macOS `2.0.1`, Android `2.0.5`, Windows `2.0.3.0`**)의 기능만 담았습니다. 심사 대기 버전(Android `2.0.6` · Windows `2.0.4.0`), 미검증 Mac 브라우저 자동 이어받기, 미운영 ChatGPT 앱은 포함하지 않습니다. 모든 링크는 [`AcquisitionAnalyticsQuery.java`](../../apps/api/src/main/java/com/watchlog/api/service/AcquisitionAnalyticsQuery.java#L255-L295)와 [`analytics.ts`](../../apps/web/lib/analytics.ts#L187-L191)의 허용 UTM 파라미터만 사용하며 식별자·연결 코드를 넣지 않습니다.

### 3-0. 채널별 캠페인 링크 및 첨부 이미지 규격

| 채널 | 자체 분석 귀속 (`channel` / `source`) | 고정 캠페인 링크 (`utm_campaign=v2_growth_202612`) | 권장 첨부 이미지 (PII 0건 검수 완료) |
| --- | --- | --- | --- |
| **AlternativeTo** | `referral` / `alternativeto` | `https://ottline.app/en/about?utm_source=alternativeto&utm_medium=directory&utm_campaign=v2_growth_202612&utm_content=profile` | [`v2-en-desktop.png`](../../apps/web/public/pwa/v2-en-desktop.png) · [`screenshot-en-1-home.png`](../../apps/windows-native/packaging/StoreListing/screenshot-en-1-home.png) |
| **GeekNews Show GN** | `referral` / `geeknews` | `https://ottline.app/?utm_source=geeknews&utm_medium=community&utm_campaign=v2_growth_202612&utm_content=show_gn` | URL 본문 링크 (필요 시 OG 이미지 자동 노출) |
| **디스콰이엇 (Disquiet)** | `referral` / `disquiet` | `https://ottline.app/?utm_source=disquiet&utm_medium=community&utm_campaign=v2_growth_202612&utm_content=maker_log` | [`v2-brand-ko-home.png`](../../apps/web/public/guides/v2-brand-ko-home.png) · [`screenshot-ko-1-home.png`](../../apps/windows-native/packaging/StoreListing/screenshot-ko-1-home.png) |
| **스레드 (Threads)** | `social` / `threads` | `https://ottline.app/?utm_source=threads&utm_medium=social&utm_campaign=v2_growth_202612&utm_content=launch_thread` | [`screenshot-ko-1-home.png`](../../apps/windows-native/packaging/StoreListing/screenshot-ko-1-home.png) · [`v2-brand-ko-recording.png`](../../apps/web/public/guides/v2-brand-ko-recording.png) |
| **네이버 블로그** | `referral` / `naver_blog` | `https://ottline.app/?utm_source=naver_blog&utm_medium=blog&utm_campaign=v2_growth_202612&utm_content=intro_post` | [`v2-brand-ko-home.png`](../../apps/web/public/guides/v2-brand-ko-home.png) · [`v2-brand-ko-recording.png`](../../apps/web/public/guides/v2-brand-ko-recording.png) · [`screenshot-ko-1-home.png`](../../apps/windows-native/packaging/StoreListing/screenshot-ko-1-home.png) |
| **Reddit (`r/macapps`)** | `social` / `reddit` | `https://ottline.app/en?utm_source=reddit&utm_medium=social&utm_campaign=v2_growth_202612&utm_content=r_macapps` | [`v2-en-desktop.png`](../../apps/web/public/pwa/v2-en-desktop.png) · Mac App Store 실앱 스크린샷 |

---

### 3-1. `AlternativeTo` 영문 등록 완성본 (영구 디렉토리 · 백링크 + AI 검색 인용 자산)

- **Name**: `ottline`
- **Official Website**: `https://ottline.app/en/about?utm_source=alternativeto&utm_medium=directory&utm_campaign=v2_growth_202612&utm_content=profile`
- **Short Tagline** *(93 chars, <= 100 chars)*:
  ```text
  Free, private-first personal timeline for movies, TV series, and books — no sign-up required.
  ```
- **Platforms**: `Web`, `Android`, `iPhone`, `iPad`, `Mac`, `Windows`
- **License / Pricing**: `Free` (No ads, no paid subscription)
- **Categories / Tags**: `Movie Tracker`, `TV Show Tracker`, `Book Tracker`, `Media Journal`, `Watchlist`, `Local-First`, `Privacy-Focused`
- **Suggested "Alternative to" Products**: `Letterboxd`, `TV Time`, `Sofa`, `Sequel`, `Goodreads`, `The StoryGraph`, `Serializd`
- **Full Description**:
  ```text
  ottline is a free, local-first personal timeline for keeping movies, TV series, and books together without creating an account first.

  Unlike social-first rating apps or Apple-only media trackers, ottline works across Web, iPhone, iPad, macOS, Android, and Windows with no ads and no star-rating stress. Search a movie, series, or book, pick a status (Watched/Watching/Want to watch or Read/Reading/Want to read), and select ‘Keep this record’ to store it locally on your device first.

  Key highlights:
  - Start immediately without signing up or logging in
  - Keep movies, TV series (with season & episode tracking), and books on one chronological timeline
  - Optional details in ‘The moment’ (date, platform, place, occasion), three simple feelings instead of star scores, and optional notes
  - Native desktop & mobile apps with widgets (macOS Small/Medium/Large desktop & Notification Center widgets, iOS/iPadOS Home & Lock Screen widgets, Windows 11 widgets, Android Home Screen quick-record widget)
  - Continue the same timeline across devices using your record connection code in My space
  - Private by default, optional sharing in Together or high-resolution share cards, and free CSV export
  ```

---

### 3-2. `GeekNews Show GN` & `디스콰이엇(Disquiet)` 한국어 메이커 원고

- **제목 (Show GN)**:
  ```text
  Show GN: ottline(오티티라인) — 가입 없이 로컬에 먼저 남기는 영화·드라마·책 타임라인 (Web·iOS·iPad·Mac·Android·Windows)
  ```
- **URL (Show GN 링크 필드)**:
  `https://ottline.app/?utm_source=geeknews&utm_medium=community&utm_campaign=v2_growth_202612&utm_content=show_gn`
  *(디스콰이엇 게시 시 `utm_source=disquiet`, `utm_content=maker_log`로 교체)*
- **본문 초안**:
  ```text
  안녕하세요. 보고 읽은 영화·드라마·책을 조용히 모아두는 개인 기록장 ottline(오티티라인)을 만들고 있습니다.

  넷플릭스, 티빙, 디즈니+, 극장, 종이책과 전자책에 기록이 여기저기 흩어지다 보니 정작 "내가 올해 뭘 봤더라", "그 드라마 몇 화까지 봤지?"가 금방 흐려지더라고요. 기존 기록 앱들을 써보면 기록 한 줄 남기기 전에 회원가입부터 요구하거나, 별점과 공개 리뷰 피드 때문에 기록 자체가 숙제처럼 느껴지는 경우가 많았습니다.

  그래서 아래 원칙으로 v2를 웹과 5대 OS 네이티브 앱으로 정리했습니다.

  - 가입 없이 10초 만에 첫 기록: 열자마자 영화·시리즈·책을 검색하고 상태(봤어요·보는 중·보고 싶어요 / 읽었어요·읽는 중·읽고 싶어요)를 고른 뒤 ‘기록 남기기’를 누르면 먼저 내 기기에 보관됩니다.
  - 별점 압박 없는 기록: 숫자 별점 대신 세 가지 느낌(선택)과 날짜·플랫폼·장소·함께한 상황(‘그날의 순간’), 한 줄 메모를 원할 때만 덧붙일 수 있고, 메모를 비워도 온전한 기록으로 남습니다.
  - 기본 비공개 + 선택적 공유: 메모를 적는다고 자동 공개되지 않습니다. 원할 때만 ‘함께 나누기’로 내 메모를 나누거나 ‘함께’에서 다른 사람의 이야기를 둘러보고, 공유 카드로 저장할 수 있습니다.
  - 5대 OS 크로스플랫폼: 웹/PWA뿐 아니라 iPhone·iPad(홈·잠금 화면 위젯, 공유 시트), Mac(데스크톱·알림 센터 위젯 3종, ⌘N), Windows(Windows 11 위젯, Ctrl+Shift+O), Android(홈 화면 빠른 기록 위젯)를 무료·무광고로 제공합니다. ‘내 공간’의 기록 연결 코드로 기기 간 타임라인을 이어볼 수 있고 CSV 내보내기도 무료입니다.

  최근에 Apple(iPhone·iPad·Mac) 네이티브 v2까지 모두 공개되어, 평소 영화·드라마·독서 기록을 조용히 남겨두고 싶으셨던 분들의 솔직한 피드백을 듣고 싶어 공유합니다.

  - 웹에서 가입 없이 바로 써보기: https://ottline.app/?utm_source=geeknews&utm_medium=community&utm_campaign=v2_growth_202612&utm_content=show_gn
  - 지원 플랫폼·스토어 안내: https://ottline.app/about?utm_source=geeknews&utm_medium=community&utm_campaign=v2_growth_202612&utm_content=about_link
  ```

---

### 3-3. `스레드(Threads)` 3단 타래 원고 (국내 독서·OTT 실사용자 공감형)

- **포스트 1 (후킹 + 첨부: `screenshot-ko-1-home.png`)**:
  ```text
  넷플릭스에서 본 영화, 티빙에서 보다 만 드라마, 최근에 덮은 책까지
  기록은 남기고 싶은데 별점 매기고 공개 리뷰 쓰는 건 너무 피곤해서
  가입 없이 나만 조용히 적어두는 타임라인 앱을 만들었어요.

  이름은 ottline(오티티라인)이에요.
  ```
- **포스트 2 (핵심 사용감 + 첨부: `v2-brand-ko-recording.png`)**:
  ```text
  1. 회원가입 없이 작품 검색 → 상태 고르고 ‘기록 남기기’ 누르면 끝
  2. 별점 대신 세 가지 느낌(영상: 아쉬워요/볼만해요/최고예요 · 책: 아쉬워요/무난해요/인생책), 메모는 비워도 OK
  3. 누구랑 어디서 봤는지(‘그날의 순간’)는 기억하고 싶을 때만
  4. 기본은 100% 비공개, 원할 때만 공유 카드 저장이나 ‘함께 나누기’ 가능

  웹·아이폰·아이패드·맥·안드로이드·윈도우 모두 무료·광고 없이 이어 쓸 수 있어요.
  ```
- **포스트 3 (첫 댓글 링크 — 알고리즘 패널티 방지용 분리 배치)**:
  ```text
  가입 없이 웹에서 방금 본 작품 1개만 먼저 남겨보실 수 있어요 👇
  https://ottline.app/?utm_source=threads&utm_medium=social&utm_campaign=v2_growth_202612&utm_content=launch_thread

  앱스토어·플레이스토어·MS스토어에서는 ottline으로 찾으실 수 있어요. (피드백도 편하게 남겨주세요!)
  ```

---

### 3-4. `네이버 블로그` 검색 유입형 포스팅 원고 (네이버 검색 노출·`오티티라인` 인지도 점화)

- **제목**:
  ```text
  비공개 영화·드라마·책 기록 앱 오티티라인(ottline), 가입·별점 없이 한곳에 정리하기
  ```
- **본문 초안**:
  ```text
  넷플릭스, 티빙, 디즈니+처럼 OTT를 여러 개 쓰다 보면 "저번에 본 드라마 제목이 뭐였지?", "시즌 몇 화까지 봤더라?" 하고 헷갈릴 때가 많습니다. 여기에 읽은 책 기록까지 따로 메모장이나 독서 앱에 나누어 적다 보면 금방 흐지부지되곤 하죠.

  그렇다고 SNS 성격이 강한 앱에 별점과 감상평을 남기자니 은근히 눈치가 보이고, 회원가입부터 해야 하는 과정도 번거롭습니다.

  이럴 때 부담 없이 쓸 수 있는 무료 개인 감상 타임라인 서비스 **오티티라인(ottline)**을 소개해 드릴게요.

  [이미지 1: v2-brand-ko-home.png — 캡션: 가입 없이 바로 영화·드라마·책 검색으로 시작하는 오티티라인(ottline) 첫 화면]

  ### 1. 회원가입 없이 10초 만에 비공개로 시작하는 기록장
  오티티라인은 계정을 만들거나 로그인하지 않아도 바로 기록을 시작할 수 있어요. 작품을 검색해 상태(봤어요·보는 중·보고 싶어요 / 읽었어요·읽는 중·읽고 싶어요)를 고른 뒤 아래의 **‘기록 남기기’**를 누르면 내 기기에 먼저 보관됩니다.

  메모를 길게 쓰지 않아도 괜찮고, 모든 기록은 **기본 비공개**로 남기 때문에 나만의 감상 수첩처럼 조용히 쌓아둘 수 있어요.

  [이미지 2: v2-brand-ko-recording.png — 캡션: 상태를 고른 뒤 ‘기록 남기기’로 저장하고, 날짜·장소·상황은 ‘그날의 순간’에 원할 때만 추가]

  ### 2. 별점 스트레스 대신 세 가지 느낌과 ‘그날의 순간’
  숫자 별점을 고민하는 대신, 영상은 ‘아쉬워요 / 볼만해요 / 최고예요’, 책은 ‘아쉬워요 / 무난해요 / 인생책’ 가운데 가볍게 고를 수 있어요. 원하면 본 날짜, OTT 플랫폼, 장소, 누구와 함께했는지(‘그날의 순간’)와 시리즈 시즌·회차, 짧은 메모도 함께 남겨두면 나중에 타임라인을 펼쳤을 때 그날의 온기가 생생하게 돌아옵니다.

  [이미지 3: screenshot-ko-1-home.png — 캡션: 영화·드라마·책이 한 타임라인에 정리되는 오티티라인(ottline) 홈 화면]

  ### 3. 웹·아이폰·맥·안드로이드·윈도우까지 무료로 이어쓰기
  특정 기기에 묶이지 않고 웹 브라우저, iPhone·iPad, Mac(데스크톱 위젯 지원), Android, Windows 앱까지 모두 무료·광고 없이 이용할 수 있어요. 첫 기록이 동기화되면 ‘내 공간’에 생기는 **기록 연결 코드**로 다른 기기에서도 같은 타임라인을 이어볼 수 있고, 내 기록을 CSV 파일로 백업하는 기능도 무료로 열려 있습니다.

  방금 본 영화나 지금 읽고 있는 책 한 권부터 가볍게 남겨보세요.

  👉 웹에서 가입 없이 바로 시작하기: https://ottline.app/?utm_source=naver_blog&utm_medium=blog&utm_campaign=v2_growth_202612&utm_content=intro_post
  👉 iPhone·iPad·Mac·Android·Windows 앱 보기: https://ottline.app/about?utm_source=naver_blog&utm_medium=blog&utm_campaign=v2_growth_202612&utm_content=about_link
  ```
- **권장 태그**: `#오티티라인 #ottline #영화기록앱 #드라마기록앱 #독서기록앱 #OTT시청기록 #비공개기록앱 #북로그`

---

### 3-5. `Reddit r/macapps` 영문 게시 원고 (글로벌 Mac + 크로스플랫폼 수요)

- **Title**:
  ```text
  [Free / No Sign-Up] Built a calm movie, TV series & book timeline app for macOS (with desktop widgets), iOS, Windows, Android & Web — ottline
  ```
- **Body**:
  ```text
  Hi r/macapps,

  I've been building **ottline** — a free, local-first personal timeline for keeping track of movies, TV series, and books without having to create an account or deal with social feeds and star-rating stress.

  A lot of great media trackers on macOS are Apple-only or put sync behind a subscription, while web-first trackers usually split movies, TV episodes, and books into separate services. I wanted one quiet recordbook that feels native on Mac (`macOS 14+`, SwiftUI, App Sandbox) while still syncing with iPhone, iPad, Windows, Android, and the web for free.

  **What it does today (`v2.0.1` on Mac / iOS / iPadOS):**
  - **No mandatory sign-up, local-first**: Search a movie, TV series, or book, choose a status (`Watched / Watching / Want to watch` or `Read / Reading / Want to read`), and press **‘Keep this record’** to save it to your device first.
  - **macOS desktop & Notification Center widgets**: Includes Small, Medium, and Large widgets plus `⌘N` quick recording.
  - **Low-pressure details**: Optionally keep dates, streaming platform, place, occasion (*The moment*), season/episode progress, three simple qualitative feelings, or a one-line note—or leave a record with just title and status.
  - **Cross-platform continuity**: Continue the same timeline across Mac, iPhone, iPad, Windows, Android, and Web using a `record connection code` in *My space*.
  - **Private by default & free export**: Writing a note never makes it public unless you explicitly choose to share in *Together*. Full CSV export is free, with no ads and no paywall.

  Would genuinely appreciate feedback from Mac users on the widgets, keyboard flow, and overall feel!

  - Mac App Store (`v2.0.1`, macOS 14+): https://apps.apple.com/app/id6780318110?platform=mac
  - Try instantly on the web (no sign-up): https://ottline.app/en?utm_source=reddit&utm_medium=social&utm_campaign=v2_growth_202612&utm_content=r_macapps
  ```

---

### 3-6. 시차 게시 일정표 및 성과 판정 기준

채널별 유입 귀속이 겹치지 않도록 1주일 시차 배치를 권장합니다. *(외부 게시 실행은 계정 소유자의 직접 등록 또는 명시적 실행 지시 후 시작)*

| 일차 | 실행 채널 | 기대 효과 | 측정 출처 및 판정 시점 |
| --- | --- | --- | --- |
| **Day 1** | `AlternativeTo` 등록 + `네이버 블로그` 포스팅 | 영구 백링크·AI 인용 기반 확보 + 네이버 `오티티라인`·비공개 기록 앱 검색 노출 시작 | 게시 후 7일·14일 자체 `acquisition` (`utm_campaign=v2_growth_202612`) + 28일 뒤 네이버·GSC 노출/클릭 비교 |
| **Day 2~3** | `GeekNews Show GN` (오전 게시) + `스레드(Threads)` 3단 타래 | 국내 메이커·실사용자 초기 직접 유입 및 첫 기록 전환 확인, 브랜드 검색 발생 | 게시 후 7일·14일 `bySource` (`geeknews`, `threads`)별 유입 세션 → 행동 세션 → 첫 기록 세션 |
| **Day 5~7** | `디스콰이엇` 메이커 로그 + `Reddit r/macapps` | 국내 프로덕트 커뮤니티 추가 유입 + 글로벌 Mac/크로스플랫폼 트래커 실사용자 확보 | `bySource` (`disquiet`, `reddit`) + Mac App Store 최초 다운로드 추이 분리 대조 |

- **성공 기준**: ① 채널별 `utm_campaign=v2_growth_202612` 유입 세션과 실제 첫 기록 세션이 각각 분리 집계됨, ② 부정적 결함 제보나 과장 지적 0건, ③ 28일 뒤 GSC·네이버 서치어드바이저에서 비브랜드 핵심어(`영화 기록 앱`, `독서 기록 앱`, `오티티라인`) 노출·클릭이 기준선 대비 상승.
- **중단/보정 기준**: 특정 채널에서 치명적 버그·동기화 오류 피드백이 접수되면 즉시 후속 채널 게시를 멈추고 결함 해결 후 재개.

---

## 4. 실행 3 연계 메모 — 12월 연말 결산 공유 캠페인 ([#189](https://github.com/chawon/ott/issues/189) · [PR #191](https://github.com/chawon/ott/pull/191) 합동 검토 반영)

제품 기획 담당이 등록한 [기회 백로그 6선 (#189 · PR #191)](https://github.com/chawon/ott/issues/189)에 마케팅 담당 공동 검토 의견을 연결했습니다. 12월 단기 시즌은 **`후보 A-1 (2026 연말 리캡 & 공유 카드)`을 `API + Web/PWA 선행(옵션 1)`**으로 여는 안을 권장하며, 연중 상시 공유 자산은 **`후보 B-4 (인생 작품 4선 취향 명함 공유 카드)`**로 이어가는 2단계 협업을 제안했습니다.

상세 변경안 승격 시 마케팅 유입 전환을 위해 아래 3가지 설계 포인트를 함께 맞춥니다.

1. **신규 `0건` 방문자 콜드스타트 → 즉시 리캡 카드 진입 흐름**: 외부 공유 카드를 보고 처음 유입된 방문자(기존 기록 0건)도 가입 없이 *“2026 올해 기억에 남은 영화·드라마·책 3~6편”*을 고르고 `기록 남기기`를 누르면 첫 기록 저장과 연말 `공유 카드` 생성까지 끊김 없이 이어지도록 연결
2. **한국어 공유 카드 → 검색 재유입 서명 (`#187` 연계)**: 링크 클릭이 불가능한 SNS 이미지(인스타 스토리·스레드)에서 한글 검색 유입이 이어지도록 한국어 `공유 카드` 하단에 `ottline.app · 오티티라인` 표기 병기 검토(영어는 `ottline.app`)
3. **계측 및 프라이버시 경계**: 메모 비율(`noteFillPct`) 같은 채점형 지표 대신 통합 매체 구성과 `그날의 순간`을 강조하고, 개인 타임라인 기본 비공개 원칙을 유지하면서 카드 생성·저장·공유 클릭과 캠페인 유입 세션을 기존 계측 정의와 충돌 없이 분리 집계
