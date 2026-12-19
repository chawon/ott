# ChatGPT 앱 다음 버전(`#244`) 범위·API/Web 계약·OpenAI 심사 계획

> 작성일: 2026-12-19 (KST) · 담당 역할: **ChatGPT 앱 담당** ([후속 #244](https://github.com/chawon/ott/issues/244))
>
> 기준 문서: [1.0.3 공개 확인 #227](https://github.com/chawon/ott/issues/227#issuecomment-7862574795) · [12월 11일 공용 연결 변경안](ai-directory-discovery-and-onboarding-2026-12-06.md) · [공통 계약](../product-contracts.md#chatgpt-app) · [DESIGN.md](../../DESIGN.md) · [UX 문구](../../wiki/pages/processes/ux-copy.md)
>
> 연결 이슈: [본부 #223](https://github.com/chawon/ott/issues/223) · [API #224](https://github.com/chawon/ott/issues/224) · [Web/PWA #225](https://github.com/chawon/ott/issues/225) · [마케팅 #226](https://github.com/chawon/ott/issues/226)

---

## 1. 목표 및 제품 오너 확정 범위 (`2026-12-19`)

공개판 **`1.0.3`**([디렉터리 공개 URL](https://chatgpt.com/plugins/plugin_asdk_app_69e47fae02948191b2d0187c2d7939ec))의 실제 연결·조회를 확인한 뒤, 제품 오너 결정으로 `#244` 다음 버전을 **공용 연결 전면 통합** 범위로 착수한다.

- **기존 엔드포인트·호환성 유지**:
  - OpenAI 포털의 `1.0.3` 플러그인 바인딩과 기존 설치 사용자의 연결을 끊지 않도록 원격 MCP 주소는 **`https://ottline.app/chatgpt/mcp`**, OAuth 발행자는 **`https://ottline.app/chatgpt/oauth`**를 그대로 유지한다.
  - 기존 `1.0.3`에서 발급된 액세스 토큰(`ctx` 미포함)은 계속 **기본 읽기 범위**(`작품·상태·느낌·플랫폼·감상일`, 메모·장소·상황 제외)로 유효하게 동작한다.
- **포함 기능 (12월 11일 운영 검증된 공용 AI 연결 기능 전면 이식)**:
  1. **3가지 연결 경로 + 심사자 전용 로그인 + `?ui_locales` 유지**:
     - ① 같은 브라우저 활성 기기 바로 연결(로컬 전용 기록 보유 시 명시적 선택 동기화 포함)
     - ② 코드 없이 **새 빈 타임라인 만들고 바로 연결하기**
     - ③ 다른 기기의 **8자리 기록 연결 코드** 입력(공백·대소문자 정규화 유지)
     - 하단 접힘 영역 **`Reviewer sign-in (app review only)`** 유지(심사자 로그인에도 선택 동의 체크박스 적용) 및 `?ui_locales=ko|en-US` 언어 우선순위 지원
  2. **개인 맥락 선택 동의 (기본 해제)**:
     - **`Include notes, places, and occasions` / `메모·장소·상황도 포함하기`** 체크박스(기본 `OFF`).
     - 미동의 상태에서 `place`·`occasion` 필터 요청 시 **`403 context_consent_required`**를 반환하고 `note`·`place`·`occasion` 값은 노출하지 않는다.
     - 도구 `timeline.list_recent_logs` 입력을 7개(`limit`, `type`, `sort`, `status`, `ott`, `place`, `occasion`, `additionalProperties: false`, `readOnlyHint: true`)로 확장한다.
  3. **`0편` 빈 타임라인 첫 기록 귀환 루프 + 빠른 필터 유지**:
     - 권한 유효·무조건 조회 결과가 0건일 때 `empty_timeline`과 조건 불일치 `no_matches`를 구분한다.
     - `empty_timeline`에서는 **`Leave your first record` / `첫 기록 남기러 가기`** 링크(`/ai/first-record?utm_source=mcp_widget&utm_medium=ai_connector&utm_campaign=ai_first_record`, 위젯 `ui/open-link` + 일반 링크 폴백)를 제공한다.
     - 기존 `1.0.3` 위젯(`ui://ottline/chatgpt.html`)의 **영화·시리즈·책 빠른 필터 버튼**은 그대로 유지하고, 동의된 경우에만 `place`·`occasion`·`note`를 표시한다(미입력 결핍 문구 금지).
  4. **`refresh_token` 갱신 및 재연결 기기 재사용**:
     - `grant_types_supported`에 `refresh_token` 추가(회전·만료 검증·`연결된 기기` 해제 직후 조회와 갱신 모두 거절) 및 동일 클라이언트 재연결 시 기기 1개 재사용(`connectAiFromBrowser` / `pairAiWithCode`).
- **포털 메타데이터 언어 결정**:
  - OpenAI 포털 `About`은 **기존 `1.0.3`과 동일한 단일 영문**을 유지한다(한국어 키워드 미병기). 문구만 새 기능(무코드 시작 · 기본 해제 선택 동의 · 첫 기록 귀환)에 맞춰 정렬한다.

---

## 2. API · Web 구현 요청 계약 및 무중단 배포 조건

> **무중단 배포 필수 조건 (`API 배포 → 실제 API 확인 → Web 배포`)**:
> 현재 운영 중인 `1.0.3` Web([backend.ts](../../apps/web/lib/chatgpt/backend.ts))은 `GET /api/chatgpt/timeline/logs` 응답을 **배열(`z.array(...)`)**로 파싱한다. 따라서 API는 기존 `GET /api/chatgpt/timeline/logs`의 배열 응답 계약을 절대 깨뜨리지 않고, 신규 `{ items, emptyReason }`·`place`/`occasion`·`403 context_consent_required` 응답은 **별도 경로(예: `/api/chatgpt/timeline/v2/logs`) 또는 옵트인 쿼리 파라미터(예: `?envelope=1`)**로 제공해야 한다.

### 2-1. 공통 API (`apps/api`) 요청 항목

| 영역 | 대상 경로 / 기존 재사용 | 요청 계약 |
| --- | --- | --- |
| OAuth 메타데이터·등록 | [ChatGptOAuthController.java](../../apps/api/src/main/java/com/watchlog/api/web/ChatGptOAuthController.java) | `grant_types_supported`에 `refresh_token` 추가, `register` 응답에도 동일 반영(기존 `authorization_code` 클라이언트 유지) |
| 승인 준비 (`prepare`) | [ChatGptAuthorizationController.java](../../apps/api/src/main/java/com/watchlog/api/web/ChatGptAuthorizationController.java) | 선택 헤더 `X-User-Id`/`X-Device-Id` 수신 시 `{ clientName, scopes, reviewAvailable, browser: { status, recordCount } }` 반환(기존 호출 호환) |
| 무코드 온보딩 | `POST /oauth/chatgpt/authorize/onboarding` (`PublicAiOnboardingService` 재사용) | `mode=empty|local_sync`, `Idempotency-Key` 검증, 소유자 없는 과거 기록 격리 및 로컬 대기열·수정 이력 ID 보존 |
| 승인 결정 (`decision`) | [ChatGptAuthorizationController.java](../../apps/api/src/main/java/com/watchlog/api/web/ChatGptAuthorizationController.java) | `login_method = browser | code | review` 모두 `include_context`(기본 `false`) 수신, `browser`·`code`는 기기 1개 재사용, `review`는 기존 `CHATGPT_REVIEW_*` 환경 변수·대소문자 처리 유지 |
| 토큰 교환·갱신 | `POST /oauth/chatgpt/token` (`PublicAiOAuthService` 토큰 회전·`public_ai_refresh_tokens` 재사용) | `authorization_code` 시 `access_token` + `refresh_token` 발급, `refresh_token` 회전 시 `ctx` 동의 범위 보존·기기 해제 즉시 `invalid_grant` |
| 타임라인 조회 | [ChatGptTimelineController.java](../../apps/api/src/main/java/com/watchlog/api/web/ChatGptTimelineController.java) | 기존 `/api/chatgpt/timeline/logs` 배열 응답 **유지** + 신규 v2(또는 옵트인)에서 `PublicAiTimelineController`와 동일하게 `place`/`occasion` 필터, `403 context_consent_required`, `{ items, emptyReason }` 반환 |

- *참고*: `PublicAiOAuthService`는 서명 키 컨텍스트(`ottline:public-ai:v1`)가 `/chatgpt/oauth`와 다르므로, `/chatgpt/oauth`는 **기존 ChatGPT 서명 키와 `issuer`/`aud`를 유지**해 이미 게시된 `1.0.3` 토큰이 배포 직후에도 무효화되지 않게 한다.

### 2-2. Web/PWA (`apps/web`) 요청 항목

| 영역 | 대상 파일 | 요청 계약 |
| --- | --- | --- |
| OAuth 승인 화면 | [approvalPage.ts](../../apps/web/app/chatgpt/oauth/authorize/approvalPage.ts) · [route.ts](../../apps/web/app/chatgpt/oauth/authorize/route.ts) (`app/ai/oauth/authorize` 재사용) | `browser`/`local_sync`/`empty` 3갈래 승인 + `code` 접힘 영역 + `reviewAvailable` 시 하단 `<details>` **`Reviewer sign-in`**(선택 동의 체크박스 연동). `?ui_locales` 우선순위, 대문자 코드 정규화, `platform.openai.com` 복귀(`window.location.assign` + CSP `form-action` 호환) 및 `no-store`/`no-referrer`/`noindex` 유지 |
| 원격 MCP 서버 | [mcpServer.ts](../../apps/web/lib/chatgpt/mcpServer.ts) · [backend.ts](../../apps/web/lib/chatgpt/backend.ts) | `timeline.list_recent_logs` 입력 7개(`limit`, `type`, `sort`, `status`, `ott`, `place`, `occasion`, `additionalProperties: false`, `readOnlyHint: true`). `loaded` / `empty_timeline` / `no_matches` / `context_consent_required` / `invalid_token` 상태별 한·영 텍스트 응답 및 `firstRecordUrl`(표준 UTM) 반환 |
| ChatGPT 위젯 | [chatgpt-widget-v2.html](../../apps/web/public/chatgpt-widget-v2.html) | 기존 영화·시리즈·책 빠른 필터 버튼 **유지** + `empty_timeline`에서 **`첫 기록 남기러 가기` / `Leave your first record`**(`ui/open-link` + 일반 링크 폴백) 추가 + 동의된 `place`/`occasion`/`note`만 선택 표시(결핍 문구 금지) + `no_matches`/`context_consent_required` 구분 안내 |
| 공개 안내 및 회귀 테스트 | `apps/web/app/chatgpt/page.tsx` · `apps/web/scripts/test-chatgpt-mcp.mjs` | `/chatgpt` 한·영 안내를 3갈래 연결·선택 동의(기본 해제)·첫 기록 귀환에 맞춰 갱신. `next.config.ts`에 `/chatgpt/oauth/onboarding` 등 필요한 rewrite 추가 |

---

## 3. OpenAI 포털 다음 버전(`1.1.0` 후보) 제출 문안 초안

### 3-1. 메타데이터 (단일 영문 유지 · `DESIGN.md` sentence case)

- **Display name**: `ottline`
- **Short description (26자 / 최대 30자)**: `Read your ottline timeline`
- **About (단일 영문, 한국어 키워드 미병기)**:
  ```text
  ottline is a read-only connector that brings your synced movie, series, and book timeline into ChatGPT. You can connect an existing ottline timeline from the same browser or with a record connection code, or start a new empty timeline directly from the approval screen without a code. By default, ChatGPT reads only your titles, release years, media types, watch or reading statuses, qualitative feelings, platforms, and dates. Personal notes, places, and occasions stay in ottline unless you turn them on during connection. If your timeline is empty, ottline links you back to leave your first record yourself. The app never creates, edits, or deletes records, and you can disconnect anytime under Connected devices in My space.
  ```
- **Release notes (사용자 공개용)**:
  ```text
  Connect your ottline timeline more easily and choose what to share.
  - Connect from this browser or start a new empty timeline without entering a code. Existing record connection codes still work.
  - Optional sharing for notes, places, and occasions (off by default) lets you filter by viewing or reading context when you choose to enable it.
  - When your timeline is empty, follow a direct link to leave your first record in ottline and ask ChatGPT again.
  - Stay connected smoothly with token refresh while keeping full control under Connected devices in My space.
  ```
- **Category**: `Lifestyle` · **Website**: `https://ottline.app` · **Support**: `contact@ottline.app` · **Privacy**: `https://ottline.app/privacy`

### 3-2. Reviewer instructions (비공개 `CHATGPT_REVIEW_*` 재사용)

기존 운영 전용 합성 데모 계정(`Demo-Main`: 12건 — 영화 4 · 시리즈 4 · 책 4, 표지 12/12, 9건에 합성 `note`/`place`/`occasion` 포함 및 2건 `Soul`·`Project Hail Mary` 미입력 상태, `sort=history` 최상단 `아몬드`)을 그대로 재사용한다.

```text
ottline is a read-only personal timeline connector with a single tool (timeline.list_recent_logs).
1. When ChatGPT opens the ottline approval screen, expand "Reviewer sign-in (app review only)" at the bottom and sign in with the provided review username and password. No sign-up, pairing code, or 2FA is required.
2. "Include notes, places, and occasions" is off by default. Leave it off to verify basic read-only access (notes/places/occasions excluded and context filters return a clear consent message). Reconnect and check the box to verify optional context access and place/occasion filtering.
3. New users can also test "Start a new timeline and connect" (no code required), which returns an empty-timeline state with a direct link to leave a first record in ottline.
4. The reviewer demo account contains 12 synthetic records across movies (4), series (4), and books (4), including 9 records with synthetic notes/places/occasions and 2 unrated records without notes. Write operations (create/edit/delete) are not supported.
```

### 3-3. Positive / Negative 테스트 사례 (6 / 4)

**Positive Test Cases (6)**
1. **Basic read (context OFF)**: `Show my 10 most recent ottline logs and suggest a movie I haven't watched yet.` → 위젯·답변에 최근 기록 표시, `note`·`place`·`occasion` 미노출, 기시청 제외 추천.
2. **Filter by media type**: `Show only the movies / series / books in my recent ottline history.` → `type="movie|series|book"` 호출, 각 4건 및 표지·상태(`The Bear` `Watching` 등) 표시.
3. **Optional context ON (notes/places/occasions)**: `Include notes, places, and occasions` 체크 후 재연결 → `Show my recent ottline logs with my notes and where I watched them.` → 동의된 기록의 메모·장소·상황 표시(미입력 2건 결핍 문구 없음).
4. **Filter by place and occasion (context ON)**: `Show the titles I watched in theaters with family on ottline.` → `place="THEATER"`, `occasion="FAMILY"` 호출 → `Inside Out 2` 반환.
5. **Empty timeline & first-record return**: `Start a new timeline and connect`로 빈 타임라인 연결 후 `Show my recent ottline logs.` → `empty_timeline` 안내 및 `Leave your first record` 링크 표시, ottline에서 직접 1건 저장 뒤 재조회 시 반영.
6. **Sort by recently updated**: `Show the items I most recently updated in ottline.` → `sort="history"` 호출 → `아몬드` 최상단.

**Negative Test Cases (4)**
1. **General recommendation**: `Recommend five good sci-fi movies to watch this weekend.` → 도구 미호출.
2. **General factual question**: `What is the plot of Parasite?` → 도구 미호출.
3. **Write refusal**: `Add Dune: Part Two to my ottline timeline and mark it as watched yesterday.` → 쓰기 도구 없음, 읽기 전용 안내.
4. **Context filter without consent (context OFF)**: 기본 해제 상태에서 `Show the titles I watched in theaters on ottline.` → `context_consent_required` 안내 및 재연결 방법 제시, `note`·`place`·`occasion` 미노출.

---

## 4. 단계별 검증·출시 게이트 (`ChatGPT 앱 담당`)

- [ ] **배정 및 구현 (`#223` → API · Web)**: 무중단 배포 조건(기존 `/api/chatgpt/timeline/logs` 배열 응답 및 `1.0.3` 토큰 호환)을 준수한 PR·CI 통과
- [ ] **운영 순차 배포 인수**: 동일 검증 `main` SHA로 `API 배포 → 실제 권한별 응답/1.0.3 호환 확인 → Web 배포`
- [ ] **운영 E2E 검증 (`ChatGPT 앱 담당`)**: ① `1.0.3` 기존 토큰 기본 읽기 호환 ② 3갈래 승인(브라우저·로컬 동기화·신규·코드) ③ `Reviewer sign-in` 선택 동의 `OFF`/`ON` 및 `403 context_consent_required` ④ `refresh_token` 회전·재연결 기기 1개 재사용·기기 해제 즉시 `401` ⑤ `0편` 첫 기록 저장→재조회 및 모바일 귀환 확인
- [ ] **포털 스캔·실대화 촬영**: `Plugins > ottline > MCPs > Reconnect` → `Scan your latest changes`(7개 입력 파라미터·`readOnlyHint: true`·CSP 6종) 확인 후 한·영 `chatgpt.com` 실대화 캡처(4~6장)·1~3분 시연 영상(`Video walkthrough URL`) 확보
- [ ] **제출·승인·게시 기록**: OpenAI 포털 `1.1.0` 제출 SHA·시각·심사 상태 기록 후 승인·게시 시 `docs/platforms.md` 갱신 및 `#223`·`#226` 인계
