# 검색 콘솔 진단 기반 웹 SEO 개선안 및 외부 채널 시딩 실행안 (2026-11-29)

- **기준일**: `2026-11-29` (`main` [`da54cf0`](https://github.com/chawon/ott/commit/da54cf0), `11/29` 본부·기획 리뷰 및 [`96b89eb`](https://github.com/chawon/ott/commit/96b89eb) 시즌 우선순위 결정 반영)
- **실제 공개 버전 기준**: Web·API 운영 `33942ae` · iPhone·iPad·macOS `2.0.1` · Android 공개 `2.0.5` *(2.0.6 심사 대기)* · Windows 공개 `2.0.3.0` *(2.0.4.0 심사 대기)* · Chrome·Edge 확장 `0.1.0` *(소스 `0.1.1`)*
- **담당 역할**: 마케팅 담당 (`플랫폼=공통`)
- **연결 카드·이슈**: [채널별 기준선 카드 `313863452`](https://github.com/users/chawon/projects/1/views/2?pane=issue&itemId=313863452) · [출시 안내·실험 카드 `313863479`](https://github.com/users/chawon/projects/1/views/2?pane=issue&itemId=313863479) · [스토어 ASO #187](https://github.com/chawon/ott/issues/187) · [웹 SEO·가이드 확장 #190](https://github.com/chawon/ott/issues/190) · [2026 연말 결산 공통 #194](https://github.com/chawon/ott/issues/194) · [연말 결산 마케팅 #197](https://github.com/chawon/ott/issues/197)
- **기준 문서**: [채널별 기준선 (2026-11-24)](acquisition-baseline-2026-11-24.md) · [Apple v2 출시 안내·첫 실험안 (2026-11-24)](apple-v2-launch-and-first-experiment-2026-11-24.md) · [스토어 노출 점검·오티티라인 ASO (2026-11-28)](store-search-visibility-and-ko-brand-aso-2026-11-28.md) · [경쟁 리서치](../research/competitor-landscape-2026-11.md) · [플랫폼 현황](../platforms.md) · [마케팅 운영](../marketing-operations.md) · [DESIGN.md](../../DESIGN.md)

> **공개 문서·실행 경계**: Google Search Console과 네이버 서치어드바이저의 세부 원천 노출·클릭·CTR 수치는 비공개 [마케팅 기준선 카드 `313863452`](https://github.com/users/chawon/projects/1/views/2?pane=issue&itemId=313863452)에 기간·단위·출처와 함께 보관합니다. 이 문서는 공개 가능한 **정성 진단과 검증 가설, 웹 SEO 개선 명세(실행 1), 단계형 외부 채널 시딩 원고·실험안(실행 2), 연말 결산 캠페인 연계 메모(실행 3)**를 정리합니다. 외부 게시 실행은 공개 설치판 검증과 계정 소유자 승인 및 직접 게시로 진행합니다.

---

## 1. 검색 콘솔(Google · 네이버) 교차 진단 요약 (`2026-11-29`)

Google Search Console(최근 3개월 웹 텍스트 검색)과 네이버 서치어드바이저 상위 검색어·웹문서를 교차 점검해, 온사이트(제목·설명·랜딩 범위)와 오프사이트(외부 링크·브랜드 언급) 두 축에서 **전후 비교로 검증할 개선 가설**을 도출했습니다.

| 진단 영역 | 콘솔에서 확인된 패턴 | 검증할 개선 가설 및 방향 |
| --- | --- | --- |
| **한국어 실제 유입 키워드 축** | 실제 클릭 검색어에는 `영상`·`시리즈`보다 **`영화·드라마` + `시청/본거 기록 앱`**, **`OTT 시청기록`**, **`감상 메모`**, **`비공개 영화·드라마·책 기록 앱`** 조합이 두드러짐. `11월 29일` GSC·네이버 내보내기에서 `/guide/movie-series-log`가 **한국어 가이드(`/guide/*`) 가운데 클릭이 가장 많음** *(사이트 전체에서는 `/`·`/about` 등 다른 공개 페이지 클릭도 함께 발생)* | `<title>` 앞머리에 `영화·드라마`·`독서 기록 앱` 같은 실제 검색 의도를 배치한 표현을 `/`·`/about`·`/guide`·`/guide/ott-watch-log`·`/guide/book-log`로 확장하면 노출 대비 CTR이 개선될 것이라는 **검증 가설**로 배포 전후를 비교 |
| **노출 대비 저CTR·무클릭 페이지** | `/about`은 노출 대비 CTR이 낮고, `/guide`·`/guide/ott-watch-log`·`/guide/book-log`·영문 가이드 3편은 노출 대비 클릭이 거의 관찰되지 않음 | `/about` 제목에 `드라마`가 빠지고 `소개 및 사용법`이 매뉴얼 어감을 주며, `/guide/book-log`는 `독서 기록 앱`·`북로그` 매칭이 약하다는 가설 하에 제목·설명 문구를 정비 |
| **무관 검색어 오인 노출 노이즈** | 한국어에서 `영화다시보기 흔적`, TV 예능 다시보기, OTT 플레이어 사용법 검색에 무관 노출이 관찰됨. 영문 `/en/about`은 해외 IPTV 유사명(`ott line`, `line ott`) 검색 혼입 비중이 큼 *(단, 검색어 표와 페이지 표가 별도로 집계돼 특정 본문 단어 하나가 해당 검색 노출을 직접 만들었다고 단정할 수 없음)* | [`guides.ts`](../../apps/web/lib/guides.ts#L246) 본문의 `"흔적"` 어휘를 제품 용어로 교체하고 영문 `<title>`·설명에 무료 영화·시리즈·책 트래커 정체성을 분명히 드러내는 것이 오인 노출 완화에 도움이 되는지 **검증 가설**로 확인 |
| **도메인 권위·외부 접점 공백** | 핵심 비브랜드 검색어(`영화 기록 앱` 등)가 상위권에 안착하지 못했고 `독서 기록 앱`·`오티티라인` 검색 노출이 아직 형성되지 않음 | 웹 내부 메타 정비를 먼저 적용한 뒤, 영구 디렉터리·커뮤니티 시딩으로 외부 링크와 브랜드 언급(`오티티라인`)을 단계적으로 늘려 자연 검색 노출·클릭 변화를 **검증 가설**로 관찰 |

---

## 2. 실행 1 — 웹 On-Page SEO 개선 및 신규 검색 의도형 가이드 2편 초안 ([#190](https://github.com/chawon/ott/issues/190))

> **실행 우선순위 및 단계 분리 (`11월 29일` 본부 결정 반영)**:
> 1. **시즌 우선순위**: Web/PWA 담당은 12월 신규 기능 1순위인 [**2026 연말 결산·공유 카드 (#196)**](https://github.com/chawon/ott/issues/196)을 `#190`보다 먼저 진행합니다.
> 2. **`#190` 내부 2단계 배포**: 기존 페이지 문구 개선 효과를 신규 가이드·외부 유입 효과와 구분하기 위해, **1단계(기존 6개 공개 경로 `<title>`·`metaDescription`, `guides.ts` 구 용어/어휘 정리, `/about`·`/guide` 5대 OS 연결 안내 정비)**를 먼저 반영한 뒤 **2단계(신규 통합 가이드 2편 추가)**를 이어갑니다.
> 3. **기존 클릭 페이지 기준선 보존**: 변경 전 실제 검색 클릭이 있었던 `/guide/movie-series-log`의 배포 전 성과는 비공개 기준선 카드([`313863452`](https://github.com/users/chawon/projects/1/views/2?pane=issue&itemId=313863452))에 별도 기록해 두었으며, 변경 후 클릭 손실 여부를 분리 추적합니다.
> 4. **색인·제목 계약 유지**: 개인 타임라인·설정 등 7개 화면의 `noindex` 경계는 유지하며([`test-seo-runtime.mjs`](../../apps/web/scripts/test-seo-runtime.mjs#L299-L330)), Next.js [`layout.tsx`](../../apps/web/app/%5Blocale%5D/layout.tsx#L35-L38)의 `titleTemplate: "%s | ottline"` 및 `<title> === og:title === twitter:title` 계약에 맞춰 자식 페이지 제목에는 `| ottline`을 중복 기재하지 않습니다. 영문 제목은 [`DESIGN.md`](../../DESIGN.md#L47) 기준에 따라 고유명사(`ottline`, `TV`, `OTT`, OS명)를 제외한 **sentence case**를 적용합니다.

### 2-1. 1단계 — 기존 6개 공개 경로 `<title>` · `metaDescription` 정비 대조표

| 경로 | 대상 키 / 파일 | 한국어 개선 초안 | English draft (sentence case) |
| --- | --- | --- | --- |
| **`/` · `/en`** | `Metadata.titleDefault` ([`ko.json`](../../apps/web/messages/ko.json) · [`en.json`](../../apps/web/messages/en.json)) | `영화·드라마·책 기록 앱 ottline(오티티라인) \| 가입 없이 남기는 내 타임라인` | `Free movie, TV series & book tracker app \| ottline` |
| **`/` · `/en`** | `Metadata.description` | `넷플릭스·티빙·디즈니+ 등 OTT 시청 기록과 영화·드라마·독서 기록을 가입 없이 비공개 타임라인에 남기고 다시 펼쳐보세요.` | `Keep movies, TV series, and books on a calm, private personal timeline without signing up first. Free on Web, iPhone, iPad, Mac, Android, and Windows.` |
| **`/about` · `/en/about`** | `About.title` *(템플릿 `\| ottline` 자동 부착)* | `영화·드라마·독서 기록 앱 소개 — 가입 없이 비공개로 시작` | `Free movie, TV series & book tracker app (no sign-up)` |
| **`/about` · `/en/about`** | `About.description` *(`<h1>` 리드 문단 및 JSON-LD 동시 노출 — `설치형 PWA`·`토스 인앱` 유지)* | `ottline(오티티라인)은 넷플릭스·티빙·디즈니+ 등 OTT 시청 기록과 영화·드라마·책 독서 기록을 가입 없이 비공개 타임라인에 모으는 무료 기록 서비스예요. 웹과 설치형 PWA, iPhone·iPad·macOS·Android·Windows 앱, 토스 인앱에서 같은 기록을 이어볼 수 있어요.` | `ottline is a free, private-first personal timeline for OTT watch history, movies, TV series, and books—with no mandatory sign-up or star-rating pressure. Start on the web and continue across the installable PWA, iPhone, iPad, macOS, Android, Windows, or the Toss in-app mini app.` |
| **`/guide` · `/en/guide`** | `koHub` · `enHub.metaTitle` / `metaDescription` ([`guides.ts`](../../apps/web/lib/guides.ts#L71-L105)) | **제목**: `영화·드라마·독서 기록 시작 가이드 — 비공개 감상 노트`<br>**설명**: `ottline(오티티라인)에서 가입·별점 부담 없이 OTT 시청 기록, 영화·드라마 시청 기록, 책 독서 기록을 남기고 내 공간의 기록 연결 코드로 이어보는 방법을 안내해요.` | **Title**: `Movie, TV series, and book tracker guides`<br>**Desc**: `Learn how to keep an OTT watch log, track movies, TV series, and books without sign-up, and continue the same personal timeline across devices with ottline.` |
| **`/guide/ott-watch-log`** | `ott-watch-log` `metaTitle` / `metaDescription` | **제목**: `넷플릭스·티빙 OTT 시청 기록 정리 앱, 흩어진 본 작품 한곳에 모으기`<br>**설명**: `ottline(오티티라인)에서 영화와 드라마를 검색해 상태를 고른 뒤 ‘기록 남기기’로 저장하고, 세 가지 느낌·플랫폼·장소·상황과 메모를 더해 나만의 OTT 시청 기록 타임라인을 만드는 방법을 안내해요.` | **Title**: `Streaming & OTT watch history tracker: keep every service in one timeline`<br>**Desc**: `Keep an OTT watch log with ottline. Search movies and series, choose a status, press Keep this record, and add optional feelings, dates, platforms, or notes.` |
| **`/guide/movie-series-log`** | `movie-series-log` `metaTitle` / `metaDescription` | **제목**: `영화·드라마 시청 기록 앱, 시즌·회차와 감상 메모 남기는 방법`<br>**설명**: `영화·드라마 시청 기록 앱 ottline(오티티라인)에서 시청 상태와 시즌·회차를 남기고, 세 가지 느낌·날짜·장소·상황과 감상 메모를 더해 타임라인으로 돌아보는 방법을 알아보세요.` | **Title**: `Movie and TV series log app: track seasons, episodes, and notes`<br>**Desc**: `Keep a movie and TV series timeline in ottline with watch status, seasons, episodes, and optional feelings, dates, places, occasions, and notes.` |
| **`/guide/book-log`** | `book-log` `metaTitle` / `metaDescription` | **제목**: `독서 기록 앱·북로그, 별점 부담 없이 읽은 책과 메모 남기기`<br>**설명**: `독서 기록 앱 ottline(오티티라인)에서 책 제목이나 저자를 검색해 읽기 상태를 고르고, 날짜·장소·세 가지 느낌과 한 줄 메모를 비공개 북로그 타임라인에 차곡차곡 남기는 방법을 알아보세요.` | **Title**: `Private book log & reading tracker app without star-rating pressure`<br>**Desc**: `Search by book title or author and keep reading status, dates, places, occasions, three simple feelings, and notes in your personal ottline book timeline.` |

#### 1단계 동시 정비 지점 (`apps/web/lib/guides.ts` · `ko.json` · `en.json`)
1. **구 용어 정정**: [`guides.ts`](../../apps/web/lib/guides.ts#L113) · [`guides.ts`](../../apps/web/lib/guides.ts#L189)의 `느낌(평점)` → **`세 가지 느낌`**, [`guides.ts`](../../apps/web/lib/guides.ts#L167) · [`guides.ts`](../../apps/web/lib/guides.ts#L248)의 `‘함께 화면에도 나누기’` → **`‘함께 나누기’`**로 통일(`DESIGN.md` 기준 공개 동작 `‘함께 나누기’`, 공개 공간 `‘함께’`).
2. **본문 어휘 정리(오인 매칭 완화 검증 가설)**: [`guides.ts`](../../apps/web/lib/guides.ts#L246) 섹션 제목 `"공개 기록은 가까운 흔적처럼 만나요"` → **`"원할 때만 ‘함께’에 이야기를 나눠요"`**로 교체해 무관 검색어 오인 매칭 가능성을 줄이는 가설을 검증합니다.
3. **`/guide`·`/about` 기기 연결 안내의 5대 OS 포괄 보완**: 기존 `Mac·iPhone·iPad` 한정 표기를 Android·Windows까지 아우르도록 정렬합니다.
   - [`guides.ts`](../../apps/web/lib/guides.ts#L80-L82) `koHub`: `connectionTitle` `"다른 기기에서도 같은 타임라인을 이어서 기록해요"` / `connectionDescription` `"기록이 있는 기기의 ‘내 공간’에서 기록 연결 코드를 확인해 주세요. iPhone·iPad·Mac·Android·Windows 앱이나 웹의 ‘내 공간’에 같은 코드를 입력하면 기록을 이어볼 수 있어요."`
   - [`guides.ts`](../../apps/web/lib/guides.ts#L99-L100) `enHub`: `connectionDescription` `"Find your record connection code in My space on a device that has your records. Enter it in My space on iPhone, iPad, Mac, Android, Windows, or the web to continue the same timeline."`
   - [`ko.json`](../../apps/web/messages/ko.json#L568) `About.pairingHighlightDesc`: `"기록이 있는 기기의 ‘내 공간’에서 기록 연결 코드를 확인해 주세요. 새 iPhone·iPad·Mac·Android·Windows 앱이나 웹의 ‘내 공간’에 같은 코드를 입력하면 타임라인을 이어볼 수 있어요."`
   - [`en.json`](../../apps/web/messages/en.json#L568) `About.pairingHighlightDesc`: `"Find your record connection code in My space on a device that has your records. Enter it in My space on iPhone, iPad, Mac, Android, Windows, or the web to continue the same timeline."`
4. **기존 가이드 CSV 표현 사실 정렬**: [`guides.ts`](../../apps/web/lib/guides.ts#L323) · [`guides.ts`](../../apps/web/lib/guides.ts#L555) `book-log`의 CSV 안내도 실제 Web 동작([`account/page.tsx`](../../apps/web/app/%5Blocale%5D/account/page.tsx#L270-L291))에 맞춰 `이 기기에 저장된 기록을 CSV 파일로 내보내기` / `export the records saved on this device as CSV`로 맞춥니다.

---

### 2-2. 2단계 — 신규 검색 의도형 통합 가이드 2편 초안 (`GUIDE_SLUGS` 확장, KO·EN)

> **통합 가이드 CTA 동작 기준 (`contentType` 선택값)**: 현행 [`guides.ts`](../../apps/web/lib/guides.ts#L33-L53)와 [`GuideCtaLink.tsx`](../../apps/web/components/GuideCtaLink.tsx#L19)는 `contentType: "video" | "book"`을 필수로 받아 `/?quick=1&quick_type=${contentType}&quick_focus=1`로 이동합니다. 신규 2편(`private-media-book-log`, `cross-platform-timeline`)은 영상+책 통합 가이드이므로 독서 유입자에게 영상 탭을 강제하지 않도록 `contentType?: "video" | "book"` 선택값으로 확장하고, 미지정 시 `/?quick=1&quick_focus=1`로 이동해 [`app/[locale]/page.tsx`](../../apps/web/app/%5Blocale%5D/page.tsx#L261)의 기본 기록창을 열도록 합니다.

#### 신규 가이드 A: `private-media-book-log` (비공개 통합 기록 앱 · 별점/SNS 부담 없음)
- **타깃 검색 의도**: KO `영화 드라마 책 기록 앱 비공개`, `나만 보는 영화 독서 기록 어플`, `별점 없는 감상 노트` / EN `private movie tv and book tracker without sign up`, `calm media journal without social feed`
- **`contentType`**: 미지정 *(하단 CTA `/?quick=1&quick_focus=1`)*
- **`/about` 링크 라벨 (`About.guidePrivateLogAction`)**: KO `비공개 영화·책 통합 기록 가이드` / EN `Private movie, series, and book log guide`
- **한국어 초안**:
  - `metaTitle`: `비공개 영화·드라마·책 기록 앱, 가입·별점 부담 없이 나만 보는 기록장`
  - `metaDescription`: `영화·드라마·책을 한곳에 모으고 싶지만 회원가입이나 공개 평점이 부담스러울 때, 기본 비공개·무료·광고 없는 개인 타임라인 ottline(오티티라인) 활용법을 안내해요.`
  - `eyebrow`: `비공개 통합 기록`
  - `title`: `나만 보는 영화·드라마·책 기록장, 가입 없이 시작해요`
  - `summary`: `누군가에게 보여줄 서평이나 별점 경쟁 없이, 내가 본 영화와 드라마, 읽은 책을 조용히 모아두고 싶을 때가 있어요. ottline(오티티라인)은 기본 비공개 개인 타임라인에서 시작해요.`
  - `cardTitle`: `가입·별점 없이 나만 보는 영화·책 기록장`
  - `cardDescription`: `공개 피드나 평점 부담 없이 영화·드라마·책을 한 타임라인에 비공개로 모아봐요.`
  - `cardAction`: `비공개 기록 안내 보기`
  - `image`: `src: "/guides/v2-brand-ko-home.png"` (`2560×1600`) · `alt`: `첫 기록을 시작하는 ottline 홈 화면에 기록 버튼과 영상·책 선택이 보이는 모습` · `caption`: `회원가입 없이 작품을 찾아 상태를 고른 뒤 ‘기록 남기기’를 누르면 내 기기에 먼저 보관돼요.`
  - **섹션 4단 구성**:
    1. **회원가입도, 공개 프로필도 먼저 묻지 않아요**: 앱이나 웹을 열자마자 작품을 검색하고 상태를 고른 뒤 **‘기록 남기기’**를 누르면 기록이 먼저 내 기기에 보관돼요.
    2. **영화·드라마·책을 한 타임라인에 묶어둬요**: 영상 앱과 독서 앱을 따로 오가지 않아도 같은 달에 본 영화·시리즈와 읽은 책이 날짜순으로 이어지고, 책은 내 서가로 따로 모아볼 수 있어요.
    3. **별점 대신 세 가지 느낌, 메모는 비워도 완성돼요**: 영상은 `아쉬워요 / 볼만해요 / 최고예요`, 책은 `아쉬워요 / 무난해요 / 인생책` 가운데 원할 때만 고를 수 있어요. 메모 없이 제목과 상태만 남겨도 온전한 기록이에요.
    4. **공유는 100% 선택, 원할 때만 나누거나 내보내요**: 메모를 적는 것만으로 공개되지 않아요. 원할 때만 **‘함께 나누기’**로 내 메모를 나누거나 `공유 카드`로 저장하고, `내 공간`에서 이 기기에 저장된 기록을 CSV 파일로 내보낼 수 있어요(다른 기기에서 남긴 기록까지 포함하려면 먼저 동기화를 마친 뒤 내려받아요).
  - **하단 CTA**: `나만 보는 첫 기록을 남겨볼까요?` / `회원가입 없이 방금 본 작품이나 읽고 있는 책 한 권부터 시작해 보세요.` / 버튼 `첫 기록 시작하기`
- **English draft**:
  - `metaTitle`: `Private movie, TV & book tracker without sign-up or social pressure`
  - `metaDescription`: `Keep movies, TV series, and books together in one private-first personal timeline without creating an account, chasing ratings, or posting to a social feed.`
  - `eyebrow`: `Private media & book log`
  - `title`: `A quiet place to keep movies, series, and books just for yourself`
  - `summary`: `Not every film or book needs a public review or a five-star debate. ottline starts as a private personal timeline on your device, with no mandatory sign-up and no ads.`
  - `cardTitle`: `A quiet movie, series, and book log just for you`
  - `cardDescription`: `Keep what you watch and read on one private timeline without sign-up or rating stress.`
  - `cardAction`: `Read the private log guide`
  - `image`: `src: "/guides/v2-brand-en-home.png"` (`2560×1600`) · `alt`: `ottline Home before the first record, showing the record button and Video and Book choices` · `caption`: `Search a title, pick a status, and tap ‘Keep this record’ to save it on your device without signing up.`
  - **4 sections**:
    1. **Start right away with no account wall**: Search a title, choose a status, and tap **‘Keep this record’** to save it locally on your device first.
    2. **Keep films, series, and books on one timeline**: See what you watched and read in the same season without juggling separate apps, and filter by video or book anytime.
    3. **Three simple feelings instead of star stress**: Optionally choose a feeling (`Excellent`, `Worth watching`, `Disappointing` for video; `Life-changing`, `Not bad`, `Disappointing` for books) or leave both feeling and note blank.
    4. **Private by default, export whenever you like**: Writing a note never publishes it automatically. Share in *Together* or create a share card only when you choose, and export the records saved on this device as CSV in *My space* (let sync finish first if you want records from linked devices included).
  - **CTA**: `Ready to keep your first private record?` / `Start with one movie, series, or book—no sign-up required.` / Button `Start your first record`

#### 신규 가이드 B: `cross-platform-timeline` (5대 OS 멀티 기기 연동 · 크로스플랫폼 대안)
- **타깃 검색 의도**: KO `아이폰 맥 윈도우 안드로이드 영화 독서 기록 연동`, `PC 모바일 시청 기록 앱` / EN `free cross-platform movie and book tracker for Mac, Windows, iOS, and Android`
- **`contentType`**: 미지정 *(하단 CTA `/?quick=1&quick_focus=1`)*
- **`/about` 링크 라벨 (`About.guideCrossPlatformAction`)**: KO `기기 간 타임라인 이어보기 가이드` / EN `Cross-platform timeline sync guide`
- **한국어 초안**:
  - `metaTitle`: `아이폰·맥·윈도우·안드로이드 영화·독서 기록 연동, 기기 바뀌어도 이어쓰기`
  - `metaDescription`: `웹, iPhone, iPad, Mac, Android, Windows 어디서나 같은 영화·드라마·책 타임라인을 이어보는 방법과 ‘내 공간’ 기록 연결 코드 사용법을 안내해요.`
  - `eyebrow`: `멀티 기기 이어쓰기`
  - `title`: `폰에서 남기고 Mac·Windows에서도 그대로 이어봐요`
  - `summary`: `특정 운영체제에만 묶인 기록 앱은 PC나 폰을 바꿀 때 기록이 끊기기 쉬워요. ottline(오티티라인)은 웹과 5대 OS 네이티브 앱에서 같은 타임라인을 무료로 이어갈 수 있어요.`
  - `cardTitle`: `폰·Mac·Windows 어디서나 같은 타임라인 이어보기`
  - `cardDescription`: `‘내 공간’의 기록 연결 코드로 웹과 5대 OS 앱에서 기록을 이어가는 흐름을 살펴봐요.`
  - `cardAction`: `기기 연결 안내 보기`
  - `image`: `src: "/guides/v2-brand-ko-space.png"` (`2560×1600`) · `alt`: `ottline 내 공간 화면에 내 기록 이어보기와 연결된 기기 영역이 보이는 모습` · `caption`: `첫 기록이 동기화되면 ‘내 공간’에 기록 연결 코드가 생겨요. 다른 기기에서 같은 코드를 입력해 이어볼 수 있어요.`
  - **섹션 4단 구성**:
    1. **웹에서 시작해 내 기기에 맞는 앱으로 확장해요**: Web/PWA, iPhone·iPad(`2.0.1`), Mac(`2.0.1`), Android(`2.0.5`), Windows(`2.0.3.0`)를 모두 지원해요.
    2. **기기별 위젯과 빠른 기록으로 가까이 둬요**: iPhone·iPad는 홈 화면(소형·중형)·잠금 화면 위젯 3종과 공유 시트를, Mac은 데스크톱·알림 센터 위젯 3종(소형·중형·대형)과 `⌘N`을, Windows는 Windows 11 위젯과 `Ctrl+Shift+O`를, Android는 홈 화면 빠른 기록 위젯을 지원해요.
    3. **‘내 공간’의 기록 연결 코드로 안전하게 이어가요**: 첫 기록이 동기화되면 `내 공간`에 `기록 연결 코드`가 생겨요. 다른 기기의 `내 공간`에 같은 코드를 입력하면 기존 타임라인을 그대로 불러와요.
    4. **로컬 우선 저장과 CSV 내보내기로 안심해요**: 웹에서 이미 열려 있는 화면에서는 연결이 잠시 끊겨도 새 기록이 이 기기에 먼저 저장되고 온라인 연결 시 동기화돼요. 오프라인 상태에서 웹 페이지를 새로 열 때는 오프라인 안내 화면이 표시되며, 설치된 네이티브 앱은 오프라인에서도 기존 기록을 바로 열어볼 수 있어요. `내 공간`에서는 `복구 카드` 보관, 동기화 완료 후 이 기기에 저장된 기록을 CSV로 내보내기, 로컬 데이터 초기화와 서버 데이터 전체 삭제 구분을 지원해요.
  - **하단 CTA**: `지금 쓰는 기기에서 바로 시작해 볼까요?` / `웹에서 첫 기록을 남긴 뒤 iPhone·Mac·Android·Windows 앱과 이어볼 수 있어요.` / 버튼 `내 타임라인 시작하기`
- **English draft**:
  - `metaTitle`: `Cross-platform movie, series & book tracker for Mac, Windows, iOS & Android`
  - `metaDescription`: `Continue the same movie, TV series, and book timeline across Web, iPhone, iPad, Mac, Android, and Windows for free using your record connection code in My space.`
  - `eyebrow`: `Cross-platform timeline`
  - `title`: `One timeline across Mac, Windows, iPhone, iPad, Android, and the web`
  - `summary`: `Many media trackers lock you into a single ecosystem or a paid sync tier. ottline keeps your movies, series, and books synced across desktop, mobile, and web for free.`
  - `cardTitle`: `Continue one timeline across phone, Mac, Windows, and web`
  - `cardDescription`: `Use your record connection code in My space to carry the same timeline across devices.`
  - `cardAction`: `Read the device sync guide`
  - `image`: `src: "/guides/v2-brand-en-space.png"` (`2560×1600`) · `alt`: `ottline My space showing record connection guidance and the Connected devices section` · `caption`: `After your first record syncs, enter your record connection code in My space on another device to continue the same timeline.`
  - **4 sections**:
    1. **Start on the web, continue in native apps**: Available on Web/PWA, iPhone & iPad (`2.0.1`), macOS (`2.0.1`), Android (`2.0.5`), and Windows (`2.0.3.0`) with no sign-up required to start.
    2. **Widgets built for each platform**: iPhone & iPad include Small/Medium Home Screen widgets, Lock Screen widgets, and Share Sheet logging; macOS includes Small/Medium/Large desktop and Notification Center widgets (`⌘N`); Windows includes Windows 11 widgets (`Ctrl+Shift+O`); Android includes a Home Screen quick-record widget.
    3. **Link devices with your record connection code**: Open *My space* to find your `record connection code` and enter it on another device to carry the same timeline forward.
    4. **Local-first storage and CSV export for your device**: On an already-open web screen, new records save to this device first and sync when you are back online; reopening the web app while offline shows an offline notice screen, while installed native apps open directly offline. In *My space*, you can keep a private `recovery card`, export the records saved on this device as CSV after syncing, and choose between resetting local device data or deleting all server data.
  - **CTA**: `Start your timeline on any device` / `Keep your first record on the web, then continue on Mac, Windows, iOS, or Android.` / Button `Start recording`

### 2-3. Web 구현 시 동반 갱신 파일 체크리스트 (CI 누락 방지)
- **1단계(기존 6개 경로 메타·구 용어·5대 OS 연결 안내 정비)**:
  - [`apps/web/messages/ko.json`](../../apps/web/messages/ko.json) · [`apps/web/messages/en.json`](../../apps/web/messages/en.json): `Metadata.*`, `About.title`, `About.description`(`설치형 PWA`·`토스 인앱` 유지), `About.pairingHighlightDesc`(5대 OS 확장)
  - [`apps/web/lib/guides.ts`](../../apps/web/lib/guides.ts): `koHub`·`enHub` `metaTitle`/`metaDescription`/5대 OS 연결 안내, 기존 3편 `metaTitle`·`metaDescription`·구 용어·`"흔적"` 교체·`book-log` CSV 표현 정렬, `updatedAt` 갱신
  - [`apps/web/app/sitemap.ts`](../../apps/web/app/sitemap.ts#L54-L63): `/`와 `/faq`가 공유하는 `V2_CONTENT_DATE`로부터 **`HOME_CONTENT_DATE` 분리** 및 `ABOUT_CONTENT_DATE` 갱신
  - [`apps/web/lib/seo-boundary.test.mjs`](../../apps/web/lib/seo-boundary.test.mjs#L57-L73) · [`apps/web/scripts/test-seo-runtime.mjs`](../../apps/web/scripts/test-seo-runtime.mjs#L228): `ko.About.title` 및 `/`·`/about` `lastmod` 단언 갱신
- **2단계(신규 통합 가이드 2편 추가)**:
  - [`apps/web/lib/guides.ts`](../../apps/web/lib/guides.ts) · [`apps/web/components/GuideCtaLink.tsx`](../../apps/web/components/GuideCtaLink.tsx#L19): `GUIDE_SLUGS` 3개 → 5개, `contentType?: "video" | "book"` 선택형 확장(`quick_type` 미지정 시 `/?quick=1&quick_focus=1`)
  - [`apps/web/app/[locale]/guide/page.tsx`](../../apps/web/app/%5Blocale%5D/guide/page.tsx#L75): `guideIcons`에 신규 2개 슬러그 추가 및 5카드 데스크톱 그리드 균형(`md:grid-cols-3` 등) 확인
  - [`apps/web/app/[locale]/about/page.tsx`](../../apps/web/app/%5Blocale%5D/about/page.tsx#L90-L103) · `ko.json`/`en.json`: 신규 가이드 링크 2종(`About.guidePrivateLogAction`, `About.guideCrossPlatformAction`) 추가
  - [`apps/web/lib/seo-boundary.test.mjs`](../../apps/web/lib/seo-boundary.test.mjs#L62) · [`apps/web/scripts/test-seo-runtime.mjs`](../../apps/web/scripts/test-seo-runtime.mjs#L68): 슬러그 목록, `entries.length` (`19` → `23`), `articles` (`6` → `10`) 단언 갱신

---

## 3. 실행 2 — 외부 채널별 맞춤 시딩 원고 및 단계형 실험안 (비용 0원)

> **공개 버전·프라이버시·계측 가드레일**: 아래 모든 원고는 `2026-11-29` 현재 스토어에 실제 공개된 버전(**Web/PWA, iPhone·iPad `2.0.1`, macOS `2.0.1`, Android `2.0.5`, Windows `2.0.3.0`**)의 기능만 담았습니다. 심사 대기 버전(Android `2.0.6` · Windows `2.0.4.0`), 미검증 Mac 브라우저 자동 이어받기, 미운영 ChatGPT 앱은 포함하지 않습니다. 모든 링크는 [`AcquisitionAnalyticsQuery.java`](../../apps/api/src/main/java/com/watchlog/api/service/AcquisitionAnalyticsQuery.java#L178-L295)와 [`analytics.ts`](../../apps/web/lib/analytics.ts#L187-L191)의 허용 UTM 파라미터만 사용하며 식별자·연결 코드를 넣지 않습니다. 자체 유입 집계는 `bySource`와 `byCampaign`을 각각 별도 합계로 반환하므로, **채널마다 구별되는 `utm_campaign` 값**을 써서 게시물별 웹 세션·첫 기록 세션을 분리 관찰합니다.

### 3-0. 채널별 고유 캠페인 링크 및 첨부 이미지 규격

| 구분 | 채널 | 자체 분석 귀속 (`channel` / `source` / 고유 `campaign`) | 고정 캠페인 링크 | 권장 첨부 이미지 (PII 0건 검수 완료) |
| --- | --- | --- | --- | --- |
| **1차 실험** | **AlternativeTo** *(디렉터리 1곳)* | `referral` / `alternativeto` / `v2_seed_alternativeto_202612` | `https://ottline.app/en/about?utm_source=alternativeto&utm_medium=directory&utm_campaign=v2_seed_alternativeto_202612&utm_content=profile` | [`v2-en-desktop.png`](../../apps/web/public/pwa/v2-en-desktop.png) · [`screenshot-en-1-home.png`](../../apps/windows-native/packaging/StoreListing/screenshot-en-1-home.png) |
| **1차 실험** | **GeekNews Show GN** *(커뮤니티 1곳)* | `referral` / `geeknews` / `v2_seed_geeknews_202612` | `https://ottline.app/?utm_source=geeknews&utm_medium=community&utm_campaign=v2_seed_geeknews_202612&utm_content=show_gn` | URL 본문 링크 (필요 시 OG 이미지 자동 노출) |
| **후속 후보** | **디스콰이엇 (Disquiet)** | `referral` / `disquiet` / `v2_seed_disquiet_202612` | `https://ottline.app/?utm_source=disquiet&utm_medium=community&utm_campaign=v2_seed_disquiet_202612&utm_content=maker_log` | [`v2-brand-ko-home.png`](../../apps/web/public/guides/v2-brand-ko-home.png) · [`screenshot-ko-1-home.png`](../../apps/windows-native/packaging/StoreListing/screenshot-ko-1-home.png) |
| **후속 후보** | **스레드 (Threads)** | `social` / `threads` / `v2_seed_threads_202612` | `https://ottline.app/?utm_source=threads&utm_medium=social&utm_campaign=v2_seed_threads_202612&utm_content=launch_thread` | [`screenshot-ko-1-home.png`](../../apps/windows-native/packaging/StoreListing/screenshot-ko-1-home.png) · [`v2-brand-ko-recording.png`](../../apps/web/public/guides/v2-brand-ko-recording.png) |
| **후속 후보** | **네이버 블로그** | `referral` / `naver_blog` / `v2_seed_naverblog_202612` | `https://ottline.app/?utm_source=naver_blog&utm_medium=blog&utm_campaign=v2_seed_naverblog_202612&utm_content=intro_post` | [`v2-brand-ko-home.png`](../../apps/web/public/guides/v2-brand-ko-home.png) · [`v2-brand-ko-recording.png`](../../apps/web/public/guides/v2-brand-ko-recording.png) · [`screenshot-ko-1-home.png`](../../apps/windows-native/packaging/StoreListing/screenshot-ko-1-home.png) |
| **후속 후보** *(12/10 KST 이후 또는 ASC `pt`/`ct` 적용)* | **Reddit (`r/macapps`)** | `social` / `reddit` / `v2_seed_reddit_macapps_202612` | `https://ottline.app/en?utm_source=reddit&utm_medium=social&utm_campaign=v2_seed_reddit_macapps_202612&utm_content=r_macapps` | [`v2-en-desktop.png`](../../apps/web/public/pwa/v2-en-desktop.png) · Mac App Store 실앱 스크린샷 |

---

### 3-1. `[1차 실험]` `AlternativeTo` 영문 등록 완성본 (영구 디렉터리 · 백링크 + AI 검색 인용 자산)

- **Name**: `ottline`
- **Official Website**: `https://ottline.app/en/about?utm_source=alternativeto&utm_medium=directory&utm_campaign=v2_seed_alternativeto_202612&utm_content=profile`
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
  - Private by default, optional sharing in Together or high-resolution share cards, and free CSV export of records saved on your device
  ```

---

### 3-2. `[1차 실험 / 후속 후보]` `GeekNews Show GN` & `디스콰이엇(Disquiet)` 한국어 메이커 원고

- **제목 (Show GN — 1차 실험 대상)**:
  ```text
  Show GN: ottline(오티티라인) — 가입 없이 로컬에 먼저 남기는 영화·드라마·책 타임라인 (Web·iOS·iPad·Mac·Android·Windows)
  ```
- **URL (Show GN 링크 필드)**:
  `https://ottline.app/?utm_source=geeknews&utm_medium=community&utm_campaign=v2_seed_geeknews_202612&utm_content=show_gn`
  *(후속 후보인 디스콰이엇 게시 시에는 `utm_source=disquiet`, `utm_campaign=v2_seed_disquiet_202612`, `utm_content=maker_log`로 교체)*
- **본문 초안**:
  ```text
  안녕하세요. 보고 읽은 영화·드라마·책을 조용히 모아두는 개인 기록장 ottline(오티티라인)을 만들고 있습니다.

  넷플릭스, 티빙, 디즈니+, 극장, 종이책과 전자책에 기록이 여기저기 흩어지다 보니 정작 "내가 올해 뭘 봤더라", "그 드라마 몇 화까지 봤지?"가 금방 흐려지더라고요. 기존 기록 앱들을 써보면 기록 한 줄 남기기 전에 회원가입부터 요구하거나, 별점과 공개 리뷰 피드 때문에 기록 자체가 숙제처럼 느껴지는 경우가 많았습니다.

  그래서 아래 원칙으로 v2를 웹과 5대 OS 네이티브 앱으로 정리했습니다.

  - 가입 없이 10초 만에 첫 기록: 열자마자 영화·시리즈·책을 검색하고 상태(봤어요·보는 중·보고 싶어요 / 읽었어요·읽는 중·읽고 싶어요)를 고른 뒤 ‘기록 남기기’를 누르면 먼저 내 기기에 보관됩니다.
  - 별점 압박 없는 기록: 숫자 별점 대신 세 가지 느낌(선택)과 날짜·플랫폼·장소·함께한 상황(‘그날의 순간’), 한 줄 메모를 원할 때만 덧붙일 수 있고, 메모를 비워도 온전한 기록으로 남습니다.
  - 기본 비공개 + 선택적 공유: 메모를 적는다고 자동 공개되지 않습니다. 원할 때만 ‘함께 나누기’로 내 메모를 나누거나 ‘함께’에서 다른 사람의 이야기를 둘러보고, 공유 카드로 저장할 수 있습니다.
  - 5대 OS 크로스플랫폼: 웹/PWA뿐 아니라 iPhone·iPad(홈·잠금 화면 위젯, 공유 시트), Mac(데스크톱·알림 센터 위젯 3종, ⌘N), Windows(Windows 11 위젯, Ctrl+Shift+O), Android(홈 화면 빠른 기록 위젯)를 무료·무광고로 제공합니다. ‘내 공간’의 기록 연결 코드로 기기 간 타임라인을 이어볼 수 있고, 동기화를 마친 뒤 이 기기에 저장된 기록을 CSV로 내보내는 기능도 무료입니다.

  최근에 Apple(iPhone·iPad·Mac) 네이티브 v2까지 모두 공개되어, 평소 영화·드라마·독서 기록을 조용히 남겨두고 싶으셨던 분들의 솔직한 피드백을 듣고 싶어 공유합니다.

  - 웹에서 가입 없이 바로 써보기: https://ottline.app/?utm_source=geeknews&utm_medium=community&utm_campaign=v2_seed_geeknews_202612&utm_content=show_gn
  - 지원 플랫폼·스토어 안내: https://ottline.app/about?utm_source=geeknews&utm_medium=community&utm_campaign=v2_seed_geeknews_202612&utm_content=about_link
  ```

---

### 3-3. `[후속 후보]` `스레드(Threads)` 3단 타래 원고 (국내 독서·OTT 실사용자 공감형)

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
  https://ottline.app/?utm_source=threads&utm_medium=social&utm_campaign=v2_seed_threads_202612&utm_content=launch_thread

  앱스토어·플레이스토어·MS스토어에서는 ottline으로 찾으실 수 있어요. (피드백도 편하게 남겨주세요!)
  ```

---

### 3-4. `[후속 후보]` `네이버 블로그` 검색 유입형 포스팅 원고 (네이버 검색 노출·`오티티라인` 인지도 점화)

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
  특정 기기에 묶이지 않고 웹 브라우저, iPhone·iPad, Mac(데스크톱 위젯 지원), Android, Windows 앱까지 모두 무료·광고 없이 이용할 수 있어요. 첫 기록이 동기화되면 ‘내 공간’에 생기는 **기록 연결 코드**로 다른 기기에서도 같은 타임라인을 이어볼 수 있고, 동기화를 마친 뒤 이 기기에 저장된 기록을 CSV 파일로 내보내는 기능도 무료로 열려 있습니다.

  방금 본 영화나 지금 읽고 있는 책 한 권부터 가볍게 남겨보세요.

  👉 웹에서 가입 없이 바로 시작하기: https://ottline.app/?utm_source=naver_blog&utm_medium=blog&utm_campaign=v2_seed_naverblog_202612&utm_content=intro_post
  👉 iPhone·iPad·Mac·Android·Windows 앱 보기: https://ottline.app/about?utm_source=naver_blog&utm_medium=blog&utm_campaign=v2_seed_naverblog_202612&utm_content=about_link
  ```
- **권장 태그**: `#오티티라인 #ottline #영화기록앱 #드라마기록앱 #독서기록앱 #OTT시청기록 #비공개기록앱 #북로그`

---

### 3-5. `[후속 후보 · 12/10 KST 이후 또는 ASC pt/ct 확인 후]` `Reddit r/macapps` 영문 게시 원고

> **`#175` 측정 구간 간섭 방지**: 현재 진행 중인 [#175 웹→Apple 스토어 안내 실험](https://github.com/chawon/ott/issues/175)은 `2026-11-26 ~ 2026-12-09`(KST) 구간에서 App Store Connect `First-Time Downloads`를 관찰합니다. 캠페인 토큰(`pt`·`ct`) 없는 Mac App Store 직접 링크를 `12월 9일` 이전에 게시하면 Mac 다운로드 모수에 외부 직접 유입이 혼입되므로, 이 원고는 **`2026-12-10`(KST) 이후 게시**하거나 App Store Connect 캠페인 파라미터(`pt` 및 `ct=reddit_r_macapps`)를 부착한 뒤 게시합니다.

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
  - **Private by default & free export**: Writing a note never makes it public unless you explicitly choose to share in *Together*. Exporting records saved on your device as CSV is free, with no ads and no paywall.

  Would genuinely appreciate feedback from Mac users on the widgets, keyboard flow, and overall feel!

  - Mac App Store (`v2.0.1`, macOS 14+): https://apps.apple.com/app/id6780318110?platform=mac
  - Try instantly on the web (no sign-up): https://ottline.app/en?utm_source=reddit&utm_medium=social&utm_campaign=v2_seed_reddit_macapps_202612&utm_content=r_macapps
  ```

---

### 3-6. 단계형 외부 시딩 일정 및 SEO·채널 분리 판정 기준

기존 합의([Apple v2 출시 안내·첫 실험안](apple-v2-launch-and-first-experiment-2026-11-24.md#L170-L182))에 따라 6개 채널을 한 주에 일괄 개시하지 않고, **선행 게이트 통과 → 1차 실험(커뮤니티 1곳 + 디렉터리 1곳) → 후속 후보 순차 판단**으로 운영합니다.

- **착수 전 필수 게이트**:
  1. [Windows `#161`](https://github.com/chawon/ott/issues/161)(공개 설치판 교차 동기화) 및 [Apple `#163`](https://github.com/chawon/ott/issues/163)(공개 설치판 삭제 실패 보존) 실기기 인수 확인
  2. 공개 스크린샷·OG 자산 검수 확인
  3. 계정 소유자의 원고 최종 확인 및 게시 승인(직접 게시 또는 명시적 실행 지시)

| 단계 | 실행 대상 | 운영 경계 및 `#175` 관찰 구간(`~12/09` KST) 대응 | 관찰 시점 및 출처 |
| --- | --- | --- | --- |
| **1차 실험** *(우선 착수)* | **`GeekNews Show GN`** *(커뮤니티 1곳)* + **`AlternativeTo`** *(디렉터리 1곳)* | `12월 9일(KST)` 이전에 게시할 경우, `#175` 실험 로그에 게시 시각과 출처(`geeknews`, `alternativeto`)를 별도 기록해 웹→Apple 실험 해석 시 혼입을 구분 | 게시 후 완료된 7일·14일 자체 `acquisition` (`byCampaign`: `v2_seed_geeknews_202612`, `v2_seed_alternativeto_202612`) |
| **후속 후보** *(1차 결과 확인 후 순차 판단)* | `네이버 블로그` · `스레드(Threads)` · `디스콰이엇` | 1차 실험의 버그 제보·전환 반응 및 12월 연말 결산 캠페인([#197](https://github.com/chawon/ott/issues/197)) 일정을 함께 보고 채널별 1곳씩 순차 개시 | 각 채널 고유 `byCampaign` (`v2_seed_naverblog_202612`, `v2_seed_threads_202612`, `v2_seed_disquiet_202612`) |
| **후속 후보 (Apple 전용 보호)** | `Reddit r/macapps` | `#175` Apple 1차 관찰 종료(`2026-12-09` KST) 이후인 **`12월 10일(KST)` 이후 게시**하거나 App Store Connect 캠페인 파라미터(`pt`·`ct=reddit_r_macapps`) 확인 후 게시 | `byCampaign` (`v2_seed_reddit_macapps_202612`) + App Store Connect Mac 최초 다운로드 분리 대조 |

#### 판정 기준 분리 (웹 SEO vs 외부 채널 시딩)
1. **웹 SEO (`#190`) 판정 기준**:
   - **출처·기간**: Google Search Console과 네이버 서치어드바이저 각각에서 **배포 전후 동일 조건의 완료된 28일**을 비교합니다.
   - **분리 관찰**: 브랜드 검색어(**`오티티라인`**, `ottline`)와 비브랜드 검색어(`영화 기록 앱`, `드라마 시청 기록`, `독서 기록 앱` 등)를 분리해 노출·클릭·CTR 변화를 읽고, 변경 전 클릭이 있던 `/guide/movie-series-log`의 전후 변동은 별도로 대조합니다.
2. **외부 채널 시딩 판정 기준**:
   - **출처·단위**: 자체 `/internal/admin/analytics/acquisition`의 채널 고유 **`byCampaign`**(`v2_seed_geeknews_202612`, `v2_seed_alternativeto_202612` 등)과 **`bySource`**에서 관찰 가능한 **`유입 세션(appOpenSessions) → 행동 세션(engagedSessions) → 첫 기록 세션(firstLogSessions)`**을 게시 후 완료 7일·14일 기준으로 읽습니다.
   - **집계 범위·한계 명시**: [`AcquisitionAnalyticsQuery.java`](../../apps/api/src/main/java/com/watchlog/api/service/AcquisitionAnalyticsQuery.java#L178-L196)는 `bySource`와 `byCampaign`을 각각 독립 합계로 반환하므로, 채널별 고유 `utm_campaign` 값을 유지해야 게시물 단위의 웹 세션을 분리할 수 있습니다. **`firstLogSessions`의 단위는 고유 사람 수가 아니라 해당 웹 세션(`web`·`pwa`·`twa`)**이며, 네이티브 앱 설치·기록과 임의로 합산하지 않습니다.
   - **중단/보정 기준**: 1차 실험 중 동기화·데이터 보존 관련 결함 피드백이 접수되면 즉시 후속 후보 게시를 중단하고 결함 해결 후 재개합니다.

---

## 4. 실행 3 연계 메모 — 2026 연말 결산·공유 카드 캠페인 ([#194](https://github.com/chawon/ott/issues/194) · [#197](https://github.com/chawon/ott/issues/197))

`2026-11-29` 본부 결정([`96b89eb`](https://github.com/chawon/ott/commit/96b89eb) · [#194](https://github.com/chawon/ott/issues/194))에 따라 **2026 연말 결산·공유 카드**가 12월 신규 기능 1순위로 승격되어 **API([#195](https://github.com/chawon/ott/issues/195))·Web/PWA([#196](https://github.com/chawon/ott/issues/196)) 우선 출시**로 진행됩니다.

1. **1건부터 시작하는 첫 공개 흐름 (`#194` 확정)**: 여러 작품을 한꺼번에 고르는 다작품 선선택 화면이나 `인생 작품 4선`은 후속 후보로 두고, 첫 공개에서는 **2026년 감상 기록 한 건부터** 연말 결산과 공유 카드를 엽니다. 기록이 없는 신규 방문자는 작품 하나를 찾아 **‘기록 남기기’**로 첫 기록을 저장한 뒤 원할 때 카드를 만들고 공유합니다.
2. **한국어 카드 서명 및 프라이버시 경계 (`#187` 연계)**: 승인된 `ottline` 워드마크는 유지하고 한국어 공유 카드 하단 서명은 `ottline.app · 오티티라인`, 영어는 `ottline.app`을 씁니다. 장소·상황은 당사자가 선택한 경우에만 포함하며 비공개 메모·기록 연결 코드·계정/기기 식별자는 이미지와 링크에서 제외합니다.
3. **상세 문구·분리 측정안 이관**: 12월(‘올해 지금까지’)·1월(`2026년 감상일` 확인) 한·영 캠페인 문구, 채널별 고유 `recap_2026_*` 링크, 3단 분리 측정(연말 카드 경유 웹 방문 / 첫 기록 저장 세션 / 카드 열람·생성·저장·공유 실행)과 `12월 1일` 점검·`#175`(`~12/09` KST) 공존 운영안은 긴급 이슈 [**#197**](https://github.com/chawon/ott/issues/197) 전용 실행 문서에서 관리합니다.
