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

- **Display name**: `ottline` · **Package name**: `app-69e47fae02948191b2d0187c2d7939ec`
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
- **Category**: `Entertainment` · **Website**: `https://ottline.app` · **Support**: `https://ottline.app/chatgpt` · **Privacy / Terms**: `https://ottline.app/privacy` (`extensions.com.openai.publication.release_notes` 패키지 내장)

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

- [x] **배정 및 구현 완료** — #223에서 배정한 API와 Web의 CI가 통과했다. 기존 배열 응답과 1.0.3 토큰 호환을 확인했다.
- [x] **운영 배포 완료** — API를 먼저 배포해 권한별 응답과 기존 연결을 확인한 뒤 같은 커밋으로 Web을 배포했다.
- [x] **운영 E2E 검증 (`ChatGPT 앱 담당`)** — `2026-12-19` 운영 실서버 `41e8129`에서 기존 `1.0.3` 호환·선택 동의 `OFF`/`ON`·`403 context_consent_required`·`refresh_token` 회전·기기 재사용·해제 즉시 `401`/`invalid_grant`·`0편` 첫 기록 귀환 링크·`/mcp` 토큰 격리 E2E 통과([#244 검증 기록](https://github.com/chawon/ott/issues/244#issuecomment-7864055482)). 휴대폰 ChatGPT 앱 첫 기록 귀환 실기기 확인은 출시 확인 단계에서 병행한다.
- [x] **포털 스캔·패키지 검증·심사 접수** — `2026-12-19 19:44 KST`에 `1.1.0` OpenAI 심사 제출 완료(`In review`, 디렉터리 공개판은 `1.0.3` 유지).
- [x] **승인·게시 확인 및 인계** — `2026-12-19 22:27 KST`에 OpenAI `1.1.0` 심사 승인 및 [디렉터리 공식 게시](https://chatgpt.com/plugins/plugin_asdk_app_69e47fae02948191b2d0187c2d7939ec) 확인, `docs/platforms.md` 갱신 및 `#223`·`#226` 인계 완료(휴대폰 ChatGPT 네이티브 앱의 빈 타임라인 첫 기록 귀환 실기기 확인은 후속 운영 확인 항목으로 남김).

## 12월 19일 운영 인수

본부가 [API #318](https://github.com/chawon/ott/pull/318), [Web #319](https://github.com/chawon/ott/pull/319), [한·영 선택 동의 안내 #321](https://github.com/chawon/ott/pull/321)을 병합했다. `main`의 [`41e8129316895a656ac7060d6e6fea1e971fff79`](https://github.com/chawon/ott/commit/41e8129316895a656ac7060d6e6fea1e971fff79)에서 [Verify API](https://github.com/chawon/ott/actions/runs/50464859244)와 [Verify Web](https://github.com/chawon/ott/actions/runs/50464856365)이 통과했다.

- 한국 시각 17시 31분에 [API](https://github.com/chawon/ott/actions/runs/50465394274) 배포를 확인했다. 배포 전 전용 임시 계정으로 발급한 1.0.3 접근 토큰과 교환 전 승인 코드가 새 API에서도 동작했다. 기존 Web에서 한·영 조회와 기본 필드 배열을 확인했다. v2는 기본 권한으로 장소·상황을 필터링하면 `403 context_consent_required`를 반환했다. 선택 동의한 연결에서만 메모·장소·상황을 읽었다.
- 같은 커밋으로 [Web/PWA](https://github.com/chawon/ott/actions/runs/50465703044)를 배포하고 17시 34분에 확인했다. Argo CD가 동기화됐고 두 서비스의 이미지와 `APP_VERSION`이 일치했다. 두 Pod 모두 준비 상태였고 재시작은 0회였다.
- 공개 `/chatgpt/mcp`에서 MCP `2025-06-18`과 `2025-11-25`의 읽기 전용 도구 입력 7개와 기존 위젯 주소, 위젯에서 허용한 리소스 도메인 6개를 확인했다. 이전 5개 입력을 사용한 조회와 공용 `/mcp` 조회도 통과했다. 두 커넥터의 토큰은 서로 사용할 수 없었다.
- Chromium에서 한·영 서비스 소개와 AI 연결 안내를 확인했다. 승인 화면에서는 선택 동의가 처음에 꺼져 있었고 입력한 기록 연결 코드가 가려졌다. 코드와 기존 브라우저 세션으로 각각 연결했다. 실제 빈 타임라인에서 첫 기록 링크를 열고 취소하자 0건이 유지됐다. ottline API로 한 건을 저장한 뒤 같은 연결로 다시 읽었다. 필터에 맞는 기록이 없을 때는 첫 기록 링크가 나타나지 않았다.
- 같은 클라이언트로 다시 연결해 기기 수가 늘지 않는지 확인했다. 갱신 토큰을 교체하고 이전 토큰의 재사용이 거절되는지 검증했다. 테스트 기기 해제 직후 해당 연결은 `401`을 반환했고 기존 연결의 기록은 유지됐다. 검증에 사용한 임시 데이터는 정리했다.

운영 브라우저 검증은 전용 테스트 클라이언트로 진행했다. [ChatGPT 앱 담당 #244](https://github.com/chawon/ott/issues/244)에서 실제 ChatGPT 대화와 심사자 로그인, 휴대폰 귀환, OpenAI 포털 스캔·촬영·제출을 이어간다. 디렉터리에 공개된 버전은 `1.0.3`이다.

### 12월 19일 1.1.0 심사 접수

한국 시각 `2026-12-19 19:44`에 운영 Web·API 동일 커밋 [`41e8129316895a656ac7060d6e6fea1e971fff79`](https://github.com/chawon/ott/commit/41e8129316895a656ac7060d6e6fea1e971fff79)(`41e8129`) 기준으로 OpenAI 개발자 포털에서 **`1.1.0`** 심사를 접수했다(`In review`).

- **패키지·메타데이터 정합 확인**: 기존 공개 플러그인 식별자에 맞춰 Agent Plugins `1.0.0` 매니페스트 `name`을 `app-69e47fae02948191b2d0187c2d7939ec`(`displayName`: `ottline`, `version`: `1.1.0`)로 정렬하고, `category`(`Entertainment`), 4개 HTTPS 목록 URL(`websiteURL`: `https://ottline.app`, `supportURL`: `https://ottline.app/chatgpt`, `privacyPolicyURL`·`termsOfServiceURL`: `https://ottline.app/privacy`), v2 브랜드 아이콘 자산, `extensions.com.openai.publication.release_notes`, `mcp.json` 원격 OAuth DCR 설정(`/chatgpt/mcp`, 시크릿 0건) 검증을 통과했다.
- **현재 공개 상태와 남은 확인**: 심사 진행 중에도 [ChatGPT 디렉터리](https://chatgpt.com/plugins/plugin_asdk_app_69e47fae02948191b2d0187c2d7939ec)에는 기존 승인판 **`1.0.3`**이 그대로 유지된다. 남은 항목은 ① OpenAI `1.1.0` 심사 승인 및 디렉터리 게시(`Publish`) 확인, ② 휴대폰 ChatGPT 앱에서 빈 타임라인 첫 기록 귀환 실기기 확인, ③ 게시 확인 후 `docs/platforms.md` 갱신과 본부([#223](https://github.com/chawon/ott/issues/223))·마케팅([#226](https://github.com/chawon/ott/issues/226), `1.0.3`/`1.1.0` 코호트 분리) 인계다.

### 12월 19일 1.1.0 승인과 공식 게시

한국 시각 `2026-12-19 22:27`에 OpenAI 심사 승인과 [ChatGPT 디렉터리](https://chatgpt.com/plugins/plugin_asdk_app_69e47fae02948191b2d0187c2d7939ec) 버전 **`1.1.0`** 공식 게시(`Published`)를 확인했다.

- **운영 정합 재확인 (`22:27 KST`)**: 운영 `/.well-known/ottline-version`이 [`41e8129`](https://github.com/chawon/ott/commit/41e8129316895a656ac7060d6e6fea1e971fff79)이고 `/chatgpt/mcp`(`initialize`·`tools/list`)가 7개 입력 파라미터(`limit`, `type`, `sort`, `status`, `ott`, `place`, `occasion`)와 읽기 전용 주석(`readOnlyHint: true`, `destructiveHint: false`, `openWorldHint: false`)을 정상 반환함을 확인했다.
- **측정 코호트 경계 인계 (`#226`)**: 같은 날 `1.0.3` 최초 게시(`15:43 KST`), Web 소개·연결 안내 반영(`ece9f67`, `17:03:55 KST`), `41e8129` 운영 배포(API `17:31` · Web `17:34 KST`), `1.1.0` 심사 접수(`19:44 KST`), **`1.1.0` 디렉터리 공식 게시(`22:27 KST`)** 시각을 구분해 마케팅 측정([#226](https://github.com/chawon/ott/issues/226))에 인계했다.
- **남은 실기기 확인**: 휴대폰 ChatGPT 네이티브 앱에서 새 빈 타임라인 연결 뒤 첫 기록 귀환(`Leave your first record` → 직접 저장 → 같은 대화 재조회) 실기기 확인은 운영 중 후속 확인 항목으로 남긴다.
