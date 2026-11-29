# 2026 연말 결산 카드 유입 문구 및 첫 기록 분리 측정안 (2026-11-29)

- **기준일**: `2026-11-29` (`main` [`96b89eb`](https://github.com/chawon/ott/commit/96b89eb))
- **담당 역할**: 마케팅 담당 (`플랫폼=공통`, `우선순위=긴급`)
- **상위·연계 이슈**: [공통 #194 (12월 신규 기능 1순위)](https://github.com/chawon/ott/issues/194) · [API #195](https://github.com/chawon/ott/issues/195) · [Web/PWA #196](https://github.com/chawon/ott/issues/196) · [마케팅 #197](https://github.com/chawon/ott/issues/197) · [기획 백로그 #189](https://github.com/chawon/ott/issues/189) · [스토어·브랜드 ASO #187](https://github.com/chawon/ott/issues/187) · [웹→Apple 실험 #175](https://github.com/chawon/ott/issues/175)
- **연결 프로젝트 카드**: [연말 결산 마케팅 #197 (`321883018`)](https://github.com/users/chawon/projects/1/views/2?pane=issue&itemId=321883018) · [채널별 기준선 카드 `313863452`](https://github.com/users/chawon/projects/1/views/2?pane=issue&itemId=313863452) · [출시 안내·실험 카드 `313863479`](https://github.com/users/chawon/projects/1/views/2?pane=issue&itemId=313863479)
- **기준 문서**: [DESIGN.md](../../DESIGN.md) · [2026 상반기 리캡 보관 기록](../archive/campaigns/2026-h1-recap.md) · [다음 개선 사이클 제안서](../changes/next-cycle-proposal-2026-11-22.md) · [마케팅 운영](../marketing-operations.md) · [채널별 기준선 (2026-11-24)](acquisition-baseline-2026-11-24.md) · [스토어 노출·오티티라인 ASO (2026-11-28)](store-search-visibility-and-ko-brand-aso-2026-11-28.md)

> **목적과 실행 경계**: 이 문서는 12월 신규 기능 1순위([#194](https://github.com/chawon/ott/issues/194))인 **2026 연말 결산과 공유 카드**의 API([#195](https://github.com/chawon/ott/issues/195))·Web/PWA([#196](https://github.com/chawon/ott/issues/196)) 우선 출시에 맞춰, ① `1건부터 시작` 흐름의 한·영 제품·캠페인 문구, ② 한국어(`ottline.app · 오티티라인`)·영어(`ottline.app`) 공유 카드 서명 및 프라이버시 고지, ③ 연말 카드 유입 방문·첫 기록 저장 세션·카드 생성/저장/공유 실행의 **3단 분리 측정 규격**, ④ `12월 1일` 첫 점검 및 `#175`(`~12/09` KST) 비간섭 일정을 정리합니다. 외부 캠페인 게시는 실제 Web 운영 반영 확인과 계정 소유자 승인 후 진행합니다.

---

## 1. 첫 공개 범위와 제품·문구 원칙 (`#194` 확정 기준)

| 항목 | 첫 공개 기준 (`API #195` · `Web/PWA #196` 선행) | 문구·표현 반영 원칙 |
| --- | --- | --- |
| **일정·노출 창** | `2026-12-01` 첫 점검 → **12월 첫 주 Web 공개 목표** → 노출 종료안 **`2027-01-10 23:59:59` KST** (`[공개 시각, 2027-01-11 00:00)` KST 반열린 구간, `12/01` 점검에서 API·Web과 최종 확정) | 종료 후에는 상단 배너·연말 섹션이 내려가고 일반 `/me/report`로 복귀함을 전제로 기간 한정 문구 구성 |
| **집계 기간 구분 (KST)** | **12월**: `2026-01-01 ~ 조회일(오늘)` / **2027년 1월**: `2026-01-01 ~ 2026-12-31` | 12월에는 한 해가 끝난 것처럼 단정하지 않고 **‘올해 지금까지’**(`so far in 2026`)로 표기; 1월에는 전년도 기록 추가 시 **`그날의 순간`(`The moment`)에서 2026년 감상일 확인** 안내를 명시 |
| **참여 조건 (`1건부터 시작`)** | 영화·시리즈·책의 2026년 감상 기록 **1건**부터 결산과 공유 카드를 오픈. `0건` 신규 방문자는 작품 하나를 골라 명시적 **‘기록 남기기’**(`Keep this record`)로 저장한 뒤 카드 오픈 *(다작품 일괄 선택·`인생 작품 4선`은 후속 후보)* | `1건` 기록도 온전한 한 해 이야기로 존중하며, `"기록이 부족해요"`나 `메모 남긴 비율 0%` 같은 결핍·채점형 문구를 카드 전면에 두지 않음 |
| **대상 상태 경계** | `보고 싶어요`·`읽고 싶어요`만 남긴 예정 기록은 감상 완료로 세지 않음(삭제 기록 제외, 서버·로컬 기준 일치) | 0건 안내에서 "올해 본 영화·시리즈나 읽은 책"처럼 실제 감상 기록 중심으로 안내 |
| **카드 중심·프라이버시** | 작품 포스터·표지(1~6개, 포스터 없는 작품 타이틀 카드 포함)와 제목, 브랜드 서명을 중심에 둠. **장소·상황(`그날의 순간`)은 당사자 선택 시에만 포함**. 비공개 메모·`기록 연결 코드`·계정/기기 식별자는 이미지와 링크에서 완전 제외 | 공유 전 미리보기에서 장소·상황 선택 토글을 **기본 비선택(`OFF`)**으로 두고 비공개 정보 미포함 안내를 바로 아래에 표시 |
| **부분 로컬 캐시 안내** | 서버 조회 실패·부분 캐시 폴백 시 해당 기기에 있는 기록 범위만 집계됨(`#196`) | 로컬 폴백 시 "이 기기에 저장된 기록 기준" 안내를 솔직하게 노출해 계정 전체 집계로 오해하지 않게 함 |

---

## 2. 한·영 제품 내 문구 및 공유 카드 서명 초안 (`DESIGN.md` 준수)

한국어는 따뜻한 **해요체**, 영어는 짧은 문장과 **sentence case**를 적용합니다([`DESIGN.md`](../../DESIGN.md#L47)). 승인된 영문 로고(`ottline · ON THE TIMELINE`) 자산 자체는 변형하지 않으며([`DESIGN.md`](../../DESIGN.md#L16)), 모든 저장 동작은 **`기록 남기기` / `Keep this record`**로 표기합니다.

### 2-1. 상단 시즌 알림 배너 (`SeasonalRecapNotice` · 대상 기록 `1건+` 보유자)

| 시점 | 키 역할 | 한국어 초안 | English draft |
| --- | --- | --- | --- |
| **2026년 12월** | 배너 제목 | `올해 지금까지 보고 읽은 이야기를 카드로 모아볼까요?` | `Ready to revisit what you watched and read so far in 2026?` |
| **2027년 1월** | 배너 제목 | `2026년에 보고 읽은 이야기를 연말 카드로 돌아봐요` | `Revisit the stories you watched and read in 2026` |
| **공통** | 진입 버튼 | `연말 결산 보기` | `View 2026 recap` |
| **공통** | 닫기 라벨 | `닫기` | `Dismiss` |

### 2-2. 연말 기록 `0건` 방문자 → 첫 기록(`기록 남기기`) 진입 안내

공유 카드나 캠페인 링크를 보고 처음 방문한 사용자(또는 2026년 감상 기록이 아직 `0건`인 사용자)에게 여러 편을 강요하지 않고 **작품 1편 선택 → `기록 남기기` → 연말 카드 열기**로 안내합니다. 하단 CTA는 영상·책 어느 쪽으로나 시작할 수 있도록 `quick_type`을 강제하지 않은 `/?quick=1&quick_focus=1` 진입을 권장합니다.

| 시점 | 요소 | 한국어 초안 | English draft |
| --- | --- | --- | --- |
| **2026년 12월** | 제목 | `기억에 남은 올해 작품 하나부터 시작해요` | `Start with one 2026 story you want to keep` |
| **2026년 12월** | 본문 | `가입 없이 올해 본 영화·시리즈나 읽은 책 한 편을 찾아 상태를 고르고 ‘기록 남기기’를 누르면 바로 연말 카드를 열 수 있어요.` | `Find one movie, series, or book from this year, choose a status, and tap ‘Keep this record’ to open your 2026 recap card—no sign-up needed.` |
| **2026년 12월** | CTA 버튼 | `첫 기록 남기러 가기` | `Keep your first record` |
| **2027년 1월** | 제목 | `2026년에 만난 작품 하나부터 남겨보세요` | `Add a story you watched or read in 2026` |
| **2027년 1월** | 본문 *(날짜 확인 포함)* | `작품을 고른 뒤 ‘그날의 순간’에서 날짜를 2026년 감상일로 확인하고 ‘기록 남기기’를 누르면 2026 연말 카드에 담겨요.` | `Open ‘The moment’ to set the date in 2026, then tap ‘Keep this record’ to include it in your 2026 recap card.` |
| **2027년 1월** | CTA 버튼 | `2026년 기록 남기기` | `Keep a 2026 record` |

### 2-3. 리포트 연말 섹션 및 공유 카드 문구 (`1건` 완결형 vs `2건+` 다건형)

| 요소 | 구분 | 한국어 초안 | English draft |
| --- | --- | --- | --- |
| **기간 배지** (`periodLabel`) | 12월 | `2026 올해 지금까지 · 2026.01.01 – 오늘` | `2026 so far · Jan 1 – today` |
| **기간 배지** (`periodLabel`) | 1월 | `2026 연말 결산 · 2026.01.01 – 2026.12.31` | `2026 year in review · Jan 1 – Dec 31, 2026` |
| **섹션·카드 제목** | 공통 | `2026 나의 감상 타임라인` | `My 2026 timeline` |
| **부제 (`1건`)** *(결핍 문구 금지)* | 12월 | `올해 지금까지 내 타임라인에 남긴 한 편의 이야기` | `One story kept on my timeline so far in 2026` |
| **부제 (`1건`)** *(결핍 문구 금지)* | 1월 | `2026년 내 타임라인에 남긴 한 편의 이야기` | `One story kept on my timeline in 2026` |
| **부제 (`2건+`)** | 12월 | `올해 지금까지 남긴 {count}편의 영화·시리즈·책` | `{count} stories kept on my timeline so far in 2026` |
| **부제 (`2건+`)** | 1월 | `2026년에 남긴 {count}편의 영화·시리즈·책` | `{count} stories kept on my timeline in 2026` |
| **요약 지표 라벨** *(채점형 `메모 비율` 제외)* | 공통 | `올해 기록` / `가장 많이 남긴 종류` *(선택 시 `자주 함께한 순간`)* | `2026 records` / `Most recorded type` *(optional `Most frequent moment`)* |
| **카드 하단 문구** (`footer`) | 12월 | `보고, 읽고, 남긴 올해의 시간` | `Stories watched, read, and kept this year` |
| **카드 하단 문구** (`footer`) | 1월 | `보고, 읽고, 남긴 2026년의 시간` | `Stories watched, read, and kept in 2026` |
| **부분 로컬 캐시 안내** (`source === "local"`) | 공통 | `현재 이 기기에 저장된 기록을 기준으로 모았어요. 다른 기기의 기록도 포함하려면 동기화를 마친 뒤 다시 확인해 주세요.` | `Based on records currently saved on this device. Let sync finish if you want records from linked devices included.` |

### 2-4. 공유 전 미리보기 선택 항목·카드 서명·시스템 공유 문구

| 항목 | 한국어 기준 (`locale === "ko"`) | English spec (`locale === "en"`) |
| --- | --- | --- |
| **미리보기 열기 버튼** | `연말 공유 카드 만들기` | `Create 2026 share card` |
| **장소·상황 선택 토글** *(기본값 `OFF`)* | `자주 함께한 장소·상황 포함 (선택)` | `Include top place and occasion (optional)` |
| **프라이버시 고지** | `비공개 메모와 기록 연결 코드, 계정 정보는 공유 카드와 링크에 포함되지 않아요.` | `Private notes, your record connection code, and account details are never included in share cards or links.` |
| **카드 하단 브랜드 서명** (`watermark`) | **`ottline.app · 오티티라인`** *(링크 없는 SNS 이미지에서 한글 브랜드 검색 재유입 연결, `#187` 연계)* | **`ottline.app`** |
| **미리보기 내 동작 버튼** *(저장·공유 분리)* | `이미지 저장` / `공유하기` | `Save image` / `Share` |
| **공유 시트 문구 (`shareText`, 12월)** | `올해 지금까지 보고 읽은 작품을 한 장에 모았어요. 가입 없이 작품 하나부터 내 2026 카드를 만들어 보세요.` | `Gathered what I watched and read so far in 2026. Start with one title—no sign-up needed.` |
| **공유 시트 문구 (`shareText`, 1월)** | `2026년에 보고 읽은 작품을 한 장에 모았어요. 가입 없이 작품 하나부터 내 2026 연말 카드를 만들어 보세요.` | `Gathered what I watched and read in 2026. Start with one title—no sign-up needed.` |

---

## 3. 공개 후 외부 캠페인 문구 초안 (실제 공개 확인 + 소유자 승인 후 사용)

> 아래 초안은 API·Web 운영 배포 완료와 실제 한·영 카드 샘플 검수가 끝난 뒤, 계정 소유자의 최종 확인을 거쳐 게시합니다.

### 3-1. 한국어 소셜 초안 (`스레드` · `인스타그램` 캡션 겸용, 12월 기준)

```text
올해 지금까지 내가 본 영화, 드라마, 읽은 책을 한 장의 포스터 카드로 모아볼 수 있는
2026 연말 결산 카드를 웹에서 먼저 열었어요.

회원가입도, 여러 편을 한꺼번에 고를 필요도 없어요.
올해 기억에 남은 작품 딱 한 편만 찾아 ‘기록 남기기’를 누르면
나만의 2026 연말 카드를 바로 만들어 볼 수 있어요.

비공개 메모나 개인 정보는 카드에 담기지 않고,
어디서 누구와 함께했는지(‘그날의 순간’)도 내가 원할 때만 골라 넣을 수 있어요.

👇 가입 없이 올해 기억에 남은 작품 1편부터 남겨보기
https://ottline.app/?utm_source=threads&utm_medium=social&utm_campaign=recap_2026_threads&utm_content=year_end_post
```
*(인스타그램 프로필/스토리 링크에는 `utm_source=instagram&utm_campaign=recap_2026_instagram&utm_content=story_link`를 사용하고, 1월 게시 시 "올해 지금까지"를 "2026년 한 해 동안"으로 바꾸고 `2026년 감상일` 확인 안내를 덧붙입니다.)*

### 3-2. 한국어 블로그·커뮤니티 짧은 안내 초안 (`네이버 블로그` 등, 12월 기준)

```text
제목: 2026년 내가 본 영화·드라마·책 한 장으로 정리하기 — 오티티라인(ottline) 연말 결산 카드

올해 넷플릭스·티빙·극장에서 본 영화와 드라마, 읽은 책을 한눈에 돌아보고 싶다면
오티티라인(ottline) 웹에서 2026 연말 결산 카드를 바로 만들어 보실 수 있어요.

- 가입 없이 시작: 올해 기억에 남은 작품 한 편을 찾아 ‘기록 남기기’만 누르면 바로 연말 카드가 열려요.
- 올해 지금까지 집계: 12월에는 2026년 1월 1일부터 오늘까지 남긴 영화·시리즈·책 기록을 포스터 중심으로 모아줘요.
- 안심 공유: 비공개 메모와 기록 연결 코드는 이미지·링크에서 제외되며, 장소·상황은 공유 전 미리보기에서 직접 선택할 때만 포함돼요.

👉 웹에서 내 2026 연말 카드 만들기: https://ottline.app/?utm_source=naver_blog&utm_medium=blog&utm_campaign=recap_2026_naverblog&utm_content=year_end_post
```

### 3-3. English social / community draft (December version)

```text
We just opened the 2026 year-end recap card on ottline web.

You don't need an account or a long backlog to try it—search one movie, TV series, or book that stayed with you so far in 2026, tap ‘Keep this record’, and open a poster recap card right away.

Your private notes and record connection code are never included in the card or link, and top place/occasion details stay off unless you opt in before sharing.

Try it on the web (no sign-up needed):
https://ottline.app/en?utm_source=reddit&utm_medium=social&utm_campaign=recap_2026_reddit&utm_content=year_end_post
```
*(In January 2027, switch "so far in 2026" to "in 2026" and note opening `The moment` to confirm a 2026 date.)*

---

## 4. 채널별 캠페인 링크 규격 및 3단 분리 측정 설계

### 4-1. 채널별 구별되는 `utm_campaign` 링크 규격 (`PII 0건`)

[`AcquisitionAnalyticsQuery.java`](../../apps/api/src/main/java/com/watchlog/api/service/AcquisitionAnalyticsQuery.java#L178-L196)는 `bySource`와 `byCampaign`을 각각 1차원 합계로 반환합니다. 같은 출처(`threads`, `reddit`, `naver_blog` 등)에 일반 시딩(`v2_seed_*`)이나 자연 유입이 섞이더라도 **연말 결산 캠페인 유입과 첫 기록 세션을 채널별로 바로 판별**할 수 있도록, 모든 전달 경로에 구별되는 **`recap_2026_*`** 캠페인 값을 부여합니다.

- **허용 파라미터**: [`analytics.ts`](../../apps/web/lib/analytics.ts#L187-L191)가 수집하는 표준 `utm_source`, `utm_medium`, `utm_campaign`, `utm_content`만 사용합니다.
- **절대 금지 파라미터**: `userId`, `clientId`, `deviceId`, `pairingCode`, `recordId`, `nickname` 등 개인·기기·기록 식별자는 어떤 링크에도 넣지 않습니다.

| 전달 경로 | 자체 집계 귀속 (`channel` / `source` / 고유 `campaign`) | 표준 캠페인 URL |
| --- | --- | --- |
| **제품 내 공유 시트 (KO)** | `referral` / `recap_share` / `recap_2026_card_share` | `https://ottline.app/?utm_source=recap_share&utm_medium=share_card&utm_campaign=recap_2026_card_share&utm_content=ko_web_share` |
| **제품 내 공유 시트 (EN)** | `referral` / `recap_share` / `recap_2026_card_share` | `https://ottline.app/en?utm_source=recap_share&utm_medium=share_card&utm_campaign=recap_2026_card_share&utm_content=en_web_share` |
| **스레드 (Threads)** | `social` / `threads` / `recap_2026_threads` | `https://ottline.app/?utm_source=threads&utm_medium=social&utm_campaign=recap_2026_threads&utm_content=year_end_post` |
| **인스타그램 프로필·스토리** | `social` / `instagram` / `recap_2026_instagram` | `https://ottline.app/?utm_source=instagram&utm_medium=social&utm_campaign=recap_2026_instagram&utm_content=story_link` |
| **X (Twitter)** | `social` / `x` / `recap_2026_x` | `https://ottline.app/?utm_source=x&utm_medium=social&utm_campaign=recap_2026_x&utm_content=year_end_post` |
| **네이버 블로그** | `referral` / `naver_blog` / `recap_2026_naverblog` | `https://ottline.app/?utm_source=naver_blog&utm_medium=blog&utm_campaign=recap_2026_naverblog&utm_content=year_end_post` |
| **영문 커뮤니티·소셜 (Reddit)** | `social` / `reddit` / `recap_2026_reddit` | `https://ottline.app/en?utm_source=reddit&utm_medium=social&utm_campaign=recap_2026_reddit&utm_content=year_end_post` |

### 4-2. 3개 관찰 영역 분리 보고 규칙 (`#197` 핵심 요건)

서로 다른 출처와 단위의 수치를 합산하거나 가짜 순차 전환율로 환산하지 않고, 아래 **3개 영역을 항상 별도 표로 분리 보고**합니다.

| 보고 영역 | 기준 출처 (Source of Truth) | 기본 단위 / 분모 | 관찰 지표 및 해석 경계 |
| --- | --- | --- | --- |
| **① 연말 카드·캠페인 경유 웹 방문** | `/internal/admin/analytics/acquisition` (`byCampaign`: `recap_2026_*` 각 행) | **웹 세션** (`web`·`pwa`·`twa`, `appOpenSessions`) | 채널별 `appOpenSessions`와 `engagedSessions`를 분리 기록. 링크 없는 이미지(`ottline.app · 오티티라인`)를 보고 직접 검색해 들어온 방문은 UTM에 잡히지 않으므로, **GSC·네이버 서치어드바이저의 `오티티라인`·`ottline` 브랜드 검색 노출·클릭**을 별도 보조 지표로 병기(인과 단정 금지) |
| **② 첫 기록을 저장한 세션** | `/internal/admin/analytics/acquisition` (`byCampaign`: `recap_2026_*` 각 행) | **웹 세션** (`firstLogSessions`) | 해당 캠페인 경유 웹 세션 중 명시적 `기록 남기기`로 `first_log_create`가 발생한 **`firstLogSessions`**(보조: `logCreateSessions`)을 분리 보고. 고유 사람 수나 네이티브 앱 설치 수로 바꾸어 부르지 않으며, [`#169`](https://github.com/chawon/ott/issues/169) 계측 경계를 준수 |
| **③ 연말 결산 열람 · 카드 생성 · 이미지 저장 · 공유 실행** | `/internal/admin/analytics/overview` (`eventDetails`, 새 연말 `recapKey` 기준) | **이벤트 건수 (`count`)** 및 **수행 주체 (`actors`)** 병기 | 기존 상반기 구현([`me/report/page.tsx`](../../apps/web/app/%5Blocale%5D/me/report/page.tsx#L147-L170))은 PNG 생성·저장·공유를 `h1_recap_share` 하나로 묶어 보냈음. 2026 연말판에서는 **열람 / 미리보기 생성 / 이미지 저장 / 시스템 공유**를 각각 구분해 보고(아래 Web `#196` 계측 정합 기준 참조) |

### 4-3. Web `#196` 계측 정합 요청 (생성·저장·공유 실행 구분)

`#194`와 `#197`의 *"카드 생성·저장·공유 실행을 따로 보고"* 기준을 구현 단계에서 누락하지 않도록, `12월 1일` 첫 점검에서 API([#195](https://github.com/chawon/ott/issues/195))·Web([#196](https://github.com/chawon/ott/issues/196))과 아래 이벤트·속성 구분을 확정합니다.

1. **공통 필수 속성**: 합의된 2026 연말 `recapKey`(예: `2026-Y1`, `2026-H1`과 명확히 분리), `totalLogs`, `posterCount`, `source` (`"server" | "local"`).
2. **배너·열람 구분**: 상단 배너 노출·클릭·닫기 및 `/me/report#seasonal-recap` 섹션 열람(`impression`) 분리 집계.
3. **카드 3동작 분리**: 공유 전 미리보기 열기/렌더링(**카드 생성** `preview`/`generate`), PNG 파일 내려받기(**이미지 저장** `download`), `navigator.share` 전달(**공유 실행** `web_share`)을 별도 이벤트명 또는 `method` 속성으로 구분합니다.
4. **프라이버시 준수 속성**: 장소·상황 선택 토글 여부는 실제 장소명/상황명 문자열 대신 boolean(`includeMoment: true | false`)만 기록합니다.

---

## 5. `12월 1일` 첫 점검 일정 및 `#175`(`~12/09` KST) 공존 운영안

### 5-1. 주요 마일스톤

| 시점 (KST) | 마일스톤 | 마케팅 확인·공유 항목 |
| --- | --- | --- |
| **`2026-12-01` (화)** | **1차 합동 점검** (`본부`·`기획`·`API`·`Web`·`마케팅`) | ① API `#195`·Web `#196`의 연말 `recapKey` 및 공개/종료 시각(`[공개 시각, 2027-01-11 00:00 KST)`) 확인, ② 카드 생성·저장·공유 구분 이벤트/속성 확정, ③ 본 문서의 한·영 문구·카드 서명(`ottline.app · 오티티라인`)·`recap_2026_*` UTM 규격 최종 확인 |
| **12월 첫 주 (공개 직후)** | **운영 반영 실화면 검수** | 본부 인수(동일 SHA API → 실제 API 응답 확인 → Web 배포) 완료 후 공개 `ottline.app`에서 ① `0건`→`기록 남기기`→카드 열기, ② `1건`·`다건(1~6포스터)`·포스터 없는 작품, ③ KO(`ottline.app · 오티티라인`)·EN(`ottline.app`) 서명, ④ 비공개 메모·연결 코드 미포함 및 장소·상황 기본 `OFF`, ⑤ 공유 시트 UTM(`recap_2026_card_share`) 정상 수집 확인 |
| **공개 검증 + 승인 이후** | **외부 안내 게시 확정** | 계정 소유자 게시 승인 후 3장 초안으로 외부 채널 안내 시작(아래 `#175` 공존 원칙 적용) |
| **`T+48시간` 및 주간** | **초기·정기 분리 보고** | 3단 분리표(① 캠페인 웹 방문 / ② 첫 기록 저장 세션 / ③ 열람·생성·저장·공유)를 비공개 기준선 카드(`313863452`)에 기록하고 공개 가능한 정성 요약 공유 |
| **`2027-01-01` (금)** | **연도 전환 경계 확인** | 1월 집계 범위(`2026-01-01 ~ 2026-12-31` KST)와 1월용 문구(`2026년 감상일` 확인 안내) 전환 여부 점검 |
| **`2027-01-11` (월) 이후** | **종료 복귀 확인 및 마감 보고** | 노출 종료 시각 이후 상단 배너·연말 섹션 숨김 및 일반 `/me/report` 정상 복귀 확인, 시즌 최종 결과 보고 |

### 5-2. `#175` Apple 관찰 구간(`2026-11-26 ~ 2026-12-09` KST) 비간섭 원칙

현재 진행 중인 [#175 웹→Apple 스토어 안내 실험](https://github.com/chawon/ott/issues/175)은 `2026-11-26 00:00` ~ `2026-12-10 00:00`(KST, 완료 14일, `12/03` 중간 점검 · `12/10` 1차 보고) 구간을 관찰하고 있습니다.

1. **`12월 9일(KST)` 이전 게시 시 웹 링크만 사용**: 연말 결산이 12월 첫 주에 공개되어 `12월 9일` 이전에 외부 안내를 게시하더라도, 모든 연말 캠페인 링크는 **웹 랜딩(`https://ottline.app/...` + `utm_campaign=recap_2026_*`)**으로만 연결하고 캠페인 토큰 없는 Apple App Store / Mac App Store 직접 링크(`id6780318110`)는 넣지 않습니다.
2. **`#175` 1차 보고(`12/10`) 시 구간·캠페인 분리 표기**: 연말 결산 공개 시각과 외부 게시 시각을 `#175` 실험 로그에 기록하고, `utm_campaign=recap_2026_*` 경유 웹 세션이 전체 웹 트래픽·첫 기록 세션에 미친 변동을 분리 표기해 웹→Apple CTA 실험 해석이 왜곡되지 않게 관리합니다.
3. **기존 외부 시딩과의 분리**: 일반 서비스 시딩은 `v2_seed_*`, 연말 결산 캠페인은 `recap_2026_*`로 접두어를 완전히 분리해 같은 출처(`threads`, `naver_blog`, `reddit`)에서도 두 캠페인이 섞이지 않게 합니다.
