# 외부 AI 채팅(ChatGPT · Claude · Gemini) 타임라인 연결 및 MCP 재개 변경안

> 2026-12-04 제품 오너가 기존 ChatGPT 읽기 전용 앱의 OpenAI 재심사를 **12월 5~6일(토·일, 한국시간)**에 먼저 접수하기로 했다. 12월 6일 제품 오너가 Web/PWA 기록 복사와 공용 연결의 본부 인수일을 **12월 11일(금)**로 확정했다. [주말 재심사 #227](https://github.com/chawon/ott/issues/227) · [기획 #221](https://github.com/chawon/ott/issues/221) · [본부 출시 #223](https://github.com/chawon/ott/issues/223)
>
> 기획 검토 기준은 `main` [`ca23658`](https://github.com/chawon/ott/commit/ca23658)이다. [후속 채널 개편 방향](v2-channel-strategy.md#chatgpt-앱) · [공통 계약](../product-contracts.md#chatgpt-app) · [내보내기](../timeline-export.md)
>
> 2026-12-06 다채널 디렉터리 노출(Claude 공식 디렉터리·오픈 카탈로그·Gemini)과 외부 유입 첫 방문자 무코드 연결·귀환 퍼널 확장안을 추가했다(심사 중인 `#227` 스냅샷 보호 전제). [다채널 발견·무코드 온보딩 확장안 (#240)](ai-directory-discovery-and-onboarding-2026-12-06.md)

---

## 1. 사용자 문제와 완료 조건

- **현재 동작과 문제**:
  - 많은 사용자가 평소 이용하는 외부 AI 채팅(**ChatGPT · Claude · Gemini**)에 영화·시리즈·책 추천을 요청하지만, AI가 **내가 이미 본 작품을 반복해서 추천**하거나 **매번 내 취향 맥락을 길게 설명해야 하는 불편**이 있다.
  - 저장소에는 이미 표준 원격 MCP(`@modelcontextprotocol/server` `2.3.1` + `ext-apps` `2.0.3`, [`mcpServer.ts`](../../apps/web/lib/chatgpt/mcpServer.ts))와 OAuth 2.1 동적 클라이언트 등록·승인 경로([`ChatGptOAuthController.java`](../../apps/api/src/main/java/com/watchlog/api/web/ChatGptOAuthController.java), [`ChatGptOAuthService.java`](../../apps/api/src/main/java/com/watchlog/api/service/ChatGptOAuthService.java))가 구현되어 있으나, `2026-05-06` OpenAI 심사 반려(위젯 단독 캡처 → 실제 ChatGPT 대화 화면 캡처 필요) 이후 미운영 상태로 멈춰 있다([후속 채널 개편 방향](v2-channel-strategy.md#chatgpt-앱)).
  - 기존 구현을 그대로 재개하기에는 네 가지 공백이 있다:
    1. **프라이버시·v2 정합성**: [`mcpServer.ts:133-137`](../../apps/web/lib/chatgpt/mcpServer.ts#L133-L137)이 비공개 `메모`·`장소`·`상황`을 기본 포함해 반환하고, 안내 화면([`app/chatgpt/page.tsx`](../../apps/web/app/chatgpt/page.tsx), [`copy.ts`](../../apps/web/lib/chatgpt/copy.ts))에 v1 슬레이트/하늘색 테마와 구 용어(`페어링 코드`, `설정(Account)`)가 남아 있다.
    2. **클라이언트 호환·도서 표지 공백**: [`mcpServer.ts:298-316`](../../apps/web/lib/chatgpt/mcpServer.ts#L298-L316)이 실제 기록 목록을 위젯용 `structuredContent`에만 담고 `content` 텍스트에는 완료 문구만 반환해 텍스트 중심 MCP 클라이언트(**Claude** 커스텀 커넥터 등)에서 바로 활용하기 어렵고, 위젯 CSP(`line 204`)에 도서 표지 도메인이 빠져 있다.
    3. **OAuth 기기 중복 생성**: [`ChatGptOAuthService.java:107`](../../apps/api/src/main/java/com/watchlog/api/service/ChatGptOAuthService.java#L107)이 1시간 만료(`accessTokenTtlSeconds = 3600`, `refresh_token` 미발급) 뒤 재인증할 때마다 `authService.pair(...)`로 새 기기 행을 추가하고, `sanitizeRedirectUris`(`line 198`)에 `https` 스킴 제한이 명시되어 있지 않다.
    4. **Gemini 및 미연동 로컬 사용자 공백**: 일반 소비자용 Gemini 채팅은 개인 커스텀 MCP 직접 연결이 어렵고, 서버 동기화 전 로컬 전용 사용자나 OAuth 연결이 번거로운 사용자를 위한 가벼운 활용 경로가 없다.

- **변경 후 기대 동작 (2단 구성 · 서버 LLM 비용 0원)**:
  1. **트랙 1 — `내 공간` 3사 공용 ‘AI 채팅 추천 질문용 내 기록 복사’ (Web/PWA 1차)**:
     - 설정이나 계정 연결 없이도 `내 공간`에서 버튼 한 번으로 **ChatGPT · Claude · Gemini 어디에나 붙여넣을 수 있는 구조화된 취향·기시청 요약 프롬프트**를 복사한다(오프라인·미연결 로컬 기록에서도 즉시 동작).
     - 복사 전 **`메모와 장소·상황도 포함하기` 선택 토글(기본 `OFF`)**을 두어, 기본 상태에서는 `작품명 · 매체 · 상태 · 세 가지 느낌`만 담고 당사자가 켰을 때만 `장소·상황·메모`를 포함한다(`기록 연결 코드`·식별자 절대 미포함).
  2. **트랙 2 — 원격 MCP · OAuth v2 정비로 `ChatGPT 앱 재제출` + `Claude 원격 MCP 커넥터` 동시 지원**:
     - 읽기 전용 원칙(기록 작성·수정·삭제 미지원)을 유지하면서, MCP 응답에 **`content` 구조화 텍스트 요약 + `structuredContent` 위젯 데이터**를 함께 담아 **ChatGPT**와 **Claude(웹·데스크톱·모바일 커스텀 MCP 커넥터)** 양쪽에서 같은 서버로 내 기록 기반 대화·추천이 동작하게 한다.
     - OAuth 승인 화면에서 기본은 `제목·연도·매체·상태·세 가지 느낌·플랫폼·감상일(YYYY-MM-DD)`만 허용하고, 사용자가 직접 선택한 경우에만 `메모·장소·상황` 조회를 허용한다.
     - 주말에는 기존 ChatGPT 최근 기록 조회와 결과 위젯을 대상으로 재심사를 접수한다. 12월 통합판에서는 안내·위젯·OAuth 화면의 v2 용어, 도서 표지 CSP, HTTPS 리다이렉트와 기기 중복 방지를 검증한다. [디자인 기준](../../DESIGN.md) · [주말 접수 범위](https://github.com/chawon/ott/issues/227)

- **확인 시나리오와 기대 결과**:
  - ① 미연결 로컬 전용 또는 연결 계정의 `내 공간`에서 `AI 추천 질문용 기록 복사`(기본 `OFF` / 선택 `ON`) 실행 → ChatGPT·Claude·Gemini 입력창에 붙여넣을 수 있는 한·영 프롬프트 생성 및 비공개 식별자 `0건` 확인 (`0건` 보유 시 첫 기록 안내 노출)
  - ② OAuth 연결(기본 권한 vs `메모·장소·상황` 선택 권한) → ChatGPT 및 Claude MCP 클라이언트에서 “내가 최근 다 본 영화·책 바탕으로 안 본 작품 추천해 줘” 실행 → 이미 본 작품 제외 및 도서 표지 포함 응답 확인
  - ③ 같은 계정과 AI 클라이언트가 재인증해도 연결된 기기 한 개를 유지한다. 연결을 해제하면 기존 액세스 토큰의 보호 자원 조회는 즉시 `401`로 거부되고, 갱신을 지원하는 경우 폐기된 토큰의 갱신 요청은 `invalid_grant`로 거부된다. 다른 계정의 기록은 조회 대상에서 제외한다.
  - ④ 전용 리뷰 데모 계정으로 실제 ChatGPT 대화창 연결·조회·위젯 스크린샷 및 시연 영상 검증 후 재제출 요건 충족 확인

- **근거 · 대상 사용자 · 성공 지표 정의 (현재 `미측정`)**:
  - **근거 출처**: [후속 채널 개편 방향](v2-channel-strategy.md#chatgpt-앱), [MCP Apps 2 업데이트 검증 기록](../archive/dependencies-2026-10/mcp-apps-2-update.md), [미래의 타임라인 하루 3회 정책](../future-timeline-account-policy.md)
  - **대상 사용자**: 기록이 1건 이상 쌓인 기존 사용자 중 ChatGPT·Claude·Gemini에서 기시청 작품을 제외하고 개인화된 영화·시리즈·책 추천을 받고 싶은 사용자
  - **확인 구간**: 1단계 Web/API 배포 후 완료 28일(KST, 운영자·QA·심사 데모 계정 제외)
  - **성공 지표 분자·분모 (현재 `미측정`)**:
    1. **트랙 1 프롬프트 복사 활용률**: 기간 내 `내 공간` 진입 활성 사용자(분모) 중 `AI 추천 질문 복사` 실행 사용자 수(분자) 및 `메모·장소·상황` 선택 포함 비율(boolean 집계만 기록, 원문 미수집)
    2. **트랙 2 원격 MCP 실사용**: OAuth 연결 완료 계정 수(분모) 중 `timeline.list_recent_logs` 실제 조회가 발생한 계정 수 및 7일 이상 재조회 계정 수(분자)

- **담당 및 카드 구조**:
  - **기획 담당**: 제품 기획 담당 ([#221](https://github.com/chawon/ott/issues/221))
  - **관리 본부**는 우선순위, 운영 배포와 실제 연결·접수 증빙을 인수한다. [출시 #223](https://github.com/chawon/ott/issues/223)
  - **API 담당**은 OAuth 동의 범위·재인증·기기 해제를, **Web/PWA 담당**은 오프라인 복사·공용 MCP·위젯과 Claude 실연결을 맡는다. [API #224](https://github.com/chawon/ott/issues/224) · [Web/PWA #225](https://github.com/chawon/ott/issues/225)
  - **ChatGPT 앱 담당**은 실제 대화 검증·캡처·영상·재심사 접수와 게시 상태를 맡는다. **마케팅 담당**은 한·영 안내와 활용 측정을 준비하고 운영 담당과 집계한다. [ChatGPT #227](https://github.com/chawon/ott/issues/227) · [마케팅 #226](https://github.com/chawon/ott/issues/226)

---

## 2. 공통 목표와 플랫폼 차이

- **[기능 기준표](../feature-matrix.md) 연계 및 공통 유지 원칙**:
  - **읽기 전용 경계**: 외부 AI 연동과 프롬프트 복사는 기존 기록과 수정 이력(`watch_log_history`)을 절대 변형하지 않는다. AI로부터 추천받은 작품을 남길 때도 사용자가 ottline에서 직접 검색해 **`기록 남기기`**를 눌러야 저장된다([DESIGN.md](../../DESIGN.md)).
  - **메모·느낌 선택 존중**: 메모나 느낌이 비어 있는 기록도 완결된 감상·독서 이력으로 전달하며, AI 전달 텍스트에 `"메모 미작성"` 같은 결핍 표현을 반복해 넣지 않는다(`.omd/preferences.md`).
  - **날짜 단위 표기**: 외부로 전달하는 감상·독서 날짜(`watchedAt`)는 시각(시·분·초) 없이 달력 날짜(`YYYY-MM-DD`, KST 기준)만 표기한다.
  - **앱 내 `미래의 타임라인`과의 역할 구분**: 앱 내부 `미래의 타임라인`은 별도 도구 없이 앱 안에서 바로 카탈로그 후보 6편을 받아 `보고 싶어요·읽고 싶어요` 초안으로 여는 자체 기능(일 3회)이고, 본 기능은 사용자가 평소 쓰는 외부 AI 채팅창으로 내 기록 맥락을 안전하게 가져가는 **무비용(서버 LLM 호출 0회) 개방형 연결**이다.
- **플랫폼별 범위와 허용된 차이**:
  - **트랙 2 원격 MCP · OAuth**: 서버·웹 엔드포인트 기능으로, 계정 동기화를 마친 모든 플랫폼(Web·Android·iPhone·iPad·macOS·Windows) 사용자의 기록이 동일하게 조회된다. **미연결 로컬 전용 사용자**는 서버에 기록이 없으므로 연결 전 기기 동기화가 선행되어야 함을 명시한다.
  - **트랙 1 `내 공간` 프롬프트 복사**: **1단계는 Web/PWA에서 먼저 제공**해 실제 복사 활용률과 프롬프트 구성을 검증하고, 반응이 확인되면 2단계로 모바일·데스크톱 네이티브(`Android · iPhone/iPad · macOS · Windows`) `내 공간`에 같은 문자열 생성 규칙을 확장한다.
  - **공개 안내**는 각 경로의 운영 확인일을 따른다. `내 공간`은 확인된 기록 복사·Claude 커스텀 연결을 안내한다. ChatGPT 공식 앱은 승인 후 디렉터리에 실제 게시된 주소를 확인하고 `/about`과 스토어 설명에 반영한다. [플랫폼 현황](../platforms.md)

---

## 3. 공통 계약

### 3-1. 트랙 1 — `내 공간` 3사 공용 ‘AI 추천 질문 복사’ 포맷

- **생성 기준**: 현재 기기/계정의 활성 기록(소프트 삭제 제외)을 감상·독서 날짜 최신순으로 정리한다.
  - 완료·진행 중 작품(`봤어요·읽었어요`, `보는 중·읽는 중`)은 매체(`영화`·`시리즈`·`책`)와 선택한 **`세 가지 느낌`**(`최고예요`·`인생책`, `괜찮아요`·`추천해요`, `아쉬워요`)을 함께 적어 취향 기준으로 삼게 하고, 기시청 목록(최대 최근 50~100편 범위 내 제목·연도)을 묶어 **중복 추천 제외**에 쓰도록 구성한다.
  - 예정 목록(`보고 싶어요·읽고 싶어요`)이 있으면 별도 줄로 구분해 *“이미 담아둔 후보 중 오늘 조건에 맞는 작품을 골라 주거나 새 작품을 추천해 달라”*는 대화에도 활용할 수 있게 한다.
- **당사자 선택 토글 (`기본 OFF`)**:
  - `OFF` (기본): 작품 제목, 연도, 매체, 상태, 매체별 느낌 라벨만 포함.
  - `ON` (사용자 직접 선택): 기록에 저장된 `장소·상황`과 본인이 적은 짧은 `메모`를 함께 포함.
  - **절대 제외**: `기록 연결 코드`, `userId`, `deviceId`, 이메일/내부 ID는 어떤 경우에도 복사 문자열에 넣지 않는다.

### 3-2. 트랙 2 — 원격 MCP 및 OAuth 2.1 보완 계약 ([기존 계약](../product-contracts.md#chatgpt-app) 확장)

| 구분 | 기존 동작 | 변경·보완 기준 |
| --- | --- | --- |
| **엔드포인트 경로 호환** | `/chatgpt/mcp`, `/chatgpt`, `/chatgpt/oauth/*`, `/.well-known/*` | 기존 제출 건 및 등록 메타데이터 연속성을 위해 **기존 경로를 그대로 유지**하되, 안내 페이지(`/chatgpt` 또는 별칭 안내)에서 ChatGPT와 Claude 원격 MCP 연결 방법을 함께 설명 |
| **OAuth 스코프 · 개인 맥락 동의** | 단일 `timeline.read` 스코프로 `note`·`place`·`occasion` 무조건 반환 | 기본 스코프 `timeline.read`는 **작품명·연도·매체·상태·세 가지 느낌 라벨·플랫폼·시즌/회차·날짜(`YYYY-MM-DD`)**만 반환. OAuth 승인 화면에서 사용자가 **`감상 메모와 장소·상황 포함`(기본 해제)**을 선택한 경우에만 추가 스코프(예: `timeline.read_notes` 또는 승인 클레임)로 `note`·`place`·`occasion` 반환 |
| **MCP 도구 응답 구조** | `structuredContent.recentLogs`에만 배열 포함, `content[0].text`는 단문 안내만 반환 | 위젯용 `structuredContent`를 유지하면서 **`content` 텍스트 블록에도 간결한 마크다운 요약 목록을 함께 반환**해 ChatGPT 위젯과 Claude 등 일반 MCP 클라이언트가 모두 즉시 기록 내용을 읽을 수 있게 함 (조회 한도 `limit` 최대 `100` 확장 여부는 API·Web 검토) |
| **위젯 표지 CSP 및 v2 용어** | `image.tmdb.org`만 허용, 숫자 별점/구 상태명 일부 잔존 | 위젯 `csp.resourceDomains`에 도서 표지 허용 도메인(`t1.daumcdn.net`, `search1.kakaocdn.net`, `books.google.com`, Naver 도서 표지 등) 추가. 매체별 상태(`읽었어요` 등)와 **`세 가지 느낌`** 라벨을 v2 기준으로 통일 |
| **OAuth 리다이렉트 · 토큰 수명 · 기기 관리** | 임의 절대 URI 허용, 1시간 만료(`refresh_token` 없음), 재인증마다 `authService.pair` 신규 기기 생성 | 운영은 등록한 HTTPS 콜백과 정확히 일치해야 한다. 로컬 콜백 예외는 개발 설정에서만 허용한다. 갱신 또는 재인증 후에도 같은 계정·클라이언트는 AI 기기 한 개를 유지한다. 연결 해제 직후 보호 자원은 `401`을 반환하고, 갱신을 지원한다면 폐기된 토큰에는 `invalid_grant`를 반환한다. [OAuth 토큰 오류](https://www.rfc-editor.org/rfc/rfc6749#section-5.2) |

기존 `timeline.read` 토큰에는 기본 동의를 적용한다. 텍스트와 위젯, 도구의 조회 조건에 같은 동의 범위를 적용해 선택하지 않은 개인 맥락이 응답에 드러나지 않게 한다.

- **검토한 대안과 결정 근거**:
  - ChatGPT 재심사를 먼저 접수하면 외부 심사가 진행되는 동안 Web/PWA 기록 복사와 Claude 연결 개발을 이어갈 수 있다.
  - *대안 2 (AI 채팅 안에서 기록 저장·수정 쓰기 도구까지 허용)*: LLM이 대화를 오해해 원치 않는 작품이나 잘못된 상태를 타임라인에 자동 저장할 위험이 있어 **명시적 `기록 남기기` 저장 원칙([DESIGN.md](../../DESIGN.md))**과 충돌한다 → **읽기 전용 유지**.
  - *채택안 (3사 프롬프트 복사와 ChatGPT·Claude 공용 원격 MCP)*은 기존 MCP·OAuth 경로를 재사용한다. 복사와 읽기 전용 조회에 ottline 서버의 LLM 호출은 필요하지 않다.

---

## 4. 플랫폼별 반영

| 대상 | 변경과 소스 경로 | 검증 조건 | 상태와 근거 |
| --- | --- | --- | --- |
| **API** | [`ChatGptOAuthController.java`](../../apps/api/src/main/java/com/watchlog/api/web/ChatGptOAuthController.java) · [`ChatGptOAuthService.java`](../../apps/api/src/main/java/com/watchlog/api/service/ChatGptOAuthService.java) · [`ChatGptProperties.java`](../../apps/api/src/main/java/com/watchlog/api/chatgpt/ChatGptProperties.java) | PKCE·HTTPS 콜백, 한·영 동의 화면, 이전·기본·선택 권한, 재연결 시 기기 보존, 해제와 계정 격리를 검증한다. | [API #224](https://github.com/chawon/ott/issues/224) |
| **Web/PWA · Claude 원격 MCP** | [`내 공간`](../../apps/web/app/%5Blocale%5D/account/page.tsx) · [MCP 응답](../../apps/web/lib/chatgpt/mcpServer.ts) · [연결 안내](../../apps/web/app/chatgpt/page.tsx) · [한·영 문구](../../apps/web/lib/chatgpt/copy.ts) · [위젯](../../apps/web/public/chatgpt-widget-v2.html) | 모바일·데스크톱의 한·영 밝은/어두운 화면에서 빈 계정·오프라인·연결 계정 복사를 확인한다. MCP 텍스트와 위젯의 동의 범위·도서 표지를 대조하고 Claude 커스텀 커넥터 실연결을 확인한다. [HTTP 검사](../../apps/web/scripts/test-chatgpt-mcp.mjs) | [Web/PWA #225](https://github.com/chawon/ott/issues/225) |
| **ChatGPT 앱** | 기존 `/chatgpt/mcp`와 전용 데모 계정을 사용한다. | 실제 ChatGPT의 한·영 대화, 영화·시리즈·책 조회, 위젯, 빈 기록·만료·해제를 확인한다. 데모 영상·캡처와 제출 패키지를 검증하고 OpenAI 접수일·승인일·게시일을 각각 기록한다. | [ChatGPT 앱 담당 #227](https://github.com/chawon/ott/issues/227) · [주말 재심사 준비·시나리오](chatgpt-resubmission-prep-2026-12-04.md) |
| **Android** | 연결된 계정 기록은 서버 MCP에 자동 반영됨. 앱 내 `내 공간` 프롬프트 복사 버튼은 Web 1단계 검증 후 확장 검토 | 기존 동기화·`연결된 기기` 목록에서 AI 연결 표시·해제 정상 동작 확인 | **1단계 서버 연동 호환 · 프롬프트 복사 후속** |
| **iPhone** | 연결된 계정 기록은 서버 MCP에 자동 반영됨. `내 공간` 프롬프트 복사 Web 검증 후 확장 검토 | 기존 `연결된 기기` 표시·해제 정상 동작 확인 | **1단계 서버 연동 호환 · 프롬프트 복사 후속** |
| **iPad** | iPhone과 동일 (`OttlineCore` 공유) | `regular`/`compact` 기기 관리 화면 호환 확인 | **1단계 서버 연동 호환 · 프롬프트 복사 후속** |
| **macOS** | 연결된 계정 기록 서버 MCP 자동 반영. 데스크톱 AI 앱(Claude Desktop·ChatGPT Mac 앱)과 함께 쓰기 좋으므로 Web 검증 후 `내 공간` 프롬프트 복사 우선 확장 후보 | `연결된 기기` 표시·해제 정상 동작 확인 | **1단계 서버 연동 호환 · 후속 확장 후보** |
| **Windows** | 연결된 계정 기록 서버 MCP 자동 반영. Web 검증 후 `내 공간` 프롬프트 복사 후속 검토 | `연결된 기기` 표시·해제 정상 동작 확인 | **1단계 서버 연동 호환 · 후속 검토** |
| **확장 프로그램 (Chrome·Edge·Whale)** | OTT 빠른 기록 전달 전용 보조 채널로 `내 공간` 화면 없음 | 변경 없음 | **명시적 미지원** ([채널 전략](v2-channel-strategy.md)) |
| **토스 인앱** | 토스 내부 완결 미니앱 원칙상 외부 AI 서비스 이동 유도 제외 | 변경 없음 | **명시적 미지원** ([채널 전략](v2-channel-strategy.md)) |

---

## 5. 출시와 복구

운영 보안·기록 보존 검증이 최우선이다. Android·Apple 연말 결산은 담당별 기존 일정으로 진행한다. Web은 검색 1단계 공개에 이어 AI 기록 복사를 진행하고 검색 가이드 2단계와 월간 달력 구현은 그 뒤에 편성한다. [연말 결산 Android #199](https://github.com/chawon/ott/issues/199) · [Apple #200](https://github.com/chawon/ott/issues/200) · [검색 #190](https://github.com/chawon/ott/issues/190) · [달력 #176](https://github.com/chawon/ott/issues/176)

주말 제출 대상은 기존 공개 MCP와 OAuth를 이용한 ChatGPT의 최근 영화·시리즈·책 조회다. 12월 4일 운영 Web `783eaa9`와 API `772634b`를 점검했을 때는 기본 권한의 응답과 OAuth 안내에 메모가 포함돼 있었다. [12월 4일 당시 기본 응답](https://github.com/chawon/ott/blob/783eaa98b405eebc8962abeba56df0e8f12f0c67/apps/web/lib/chatgpt/mcpServer.ts#L125-L138) · [주말 마일스톤](https://github.com/chawon/ott/milestone/2)

12월 5일 전용 데모 계정 매핑을 갱신한 뒤 [검증 커밋 `6c174df`](https://github.com/chawon/ott/commit/6c174dfa6334c2799b8d563d01796e46e48aa8ea)의 API를 먼저 운영에 반영했다. 영화·시리즈·책 각 4건의 기본 필드, 일치하는 기록이 없는 조회의 `200 []`, 기기 해제 뒤 같은 토큰의 `401 invalid_token`과 기존 기록 ID 보존을 확인하고 같은 커밋의 Web을 배포했다. 공개 HTTPS에서 한·영 동의 화면, 심사자 승인·거부, MCP의 한·영 조회·빈 결과·위젯 응답과 재연결 안내를 확인했다. 실제 ChatGPT 대화 캡처와 OpenAI 접수는 포털 재스캔 뒤 앱 담당이 진행한다. [운영 인수](https://github.com/chawon/ott/issues/223#issuecomment-7434831775) · [ChatGPT 담당 기록](https://github.com/chawon/ott/issues/227)

18:15 KST 앱 담당이 기존 운영판에서 수동 새로고침 후 포털 인증, 도메인 확인과 최신 스키마 스캔을 통과했다. 승인 팝업의 자동 복귀와 소문자 연결 코드 입력을 수정한 Web `bf35c34`를 배포하고 20:20 KST에 확인했다. 공개 한·영 승인 응답을 사용한 Chromium 검증에서 모사한 포털까지 `303 → 302 → 200`으로 도달했다. 운영 합성 계정에서도 공백이 있는 소문자 코드와 심사자 로그인이 각각 승인·토큰 교환·조회에 성공했고, 검증 기기 해제 뒤 같은 토큰은 `401`을 반환했다. 실제 포털의 새로고침 없는 복귀 확인과 최종 제출은 앱 담당이 맡는다. [Web PR #239](https://github.com/chawon/ott/pull/239) · [핫픽스 운영 검증](https://github.com/chawon/ott/issues/223#issuecomment-7437115633) · [앱 담당의 포털 확인](https://github.com/chawon/ott/issues/227#issuecomment-7435508053)

22:41 KST 앱 담당이 Web `bf35c34` · API `6c174df` 운영판을 기준으로 실제 `chatgpt.com` 대화 캡처·시연 영상(`Video walkthrough URL`), v2 `Release notes`, 포털 메타데이터(`"감상 메모"` 제거), 비공개 리뷰 로그인과 긍정·부정 테스트 사례를 등록해 OpenAI 재심사 접수를 완료했다. 현재 상태는 심사 대기(`Submitted / In review`)이며 디렉터리는 미게시(`Not published`) 상태다. 승인일과 실제 디렉터리 게시 주소가 확인되면 본부와 마케팅 담당에 연결해 공개 안내를 진행한다. [재심사 접수 기록](https://github.com/chawon/ott/issues/227#issuecomment-7438995128) · [재심사 준비 상세](chatgpt-resubmission-prep-2026-12-04.md)

2026년 12월 19일 15:43 KST 앱 담당이 ChatGPT 앱 **`1.0.3`**의 OpenAI 심사 승인과 [디렉터리 공식 게시](https://chatgpt.com/plugins/plugin_asdk_app_69e47fae02948191b2d0187c2d7939ec)를 확인해 본부([#223](https://github.com/chawon/ott/issues/223))와 마케팅 담당([#226](https://github.com/chawon/ott/issues/226))에 인계했다. 공용 연결과 첫 기록 동선 반영은 후속 [#244](https://github.com/chawon/ott/issues/244)에서 검토한다. [공개 확인 기록](https://github.com/chawon/ott/issues/227#issuecomment-7862574795)

| 한국시간 목표일 | 본부 인수 기준 |
| --- | --- |
| 12월 5일(토) | API·Web은 기본 읽기 범위와 안내를 점검한 후보를 본부에 인계한다. ChatGPT 앱 담당은 데모 계정으로 실제 ChatGPT 연결·조회·위젯·해제를 검증하고 캡처, 시연 영상과 포털 자료를 준비한다. 요건을 충족하면 이날 접수한다. |
| 12월 6일(일) | OpenAI 재심사 접수 목표일이다. 제출한 버전·시각과 포털의 접수 상태를 기록한다. 차단 사항이 있으면 사유·담당·다음 확인 시각을 같은 이슈에 남긴다. [ChatGPT #227](https://github.com/chawon/ott/issues/227) · [OpenAI 제출 절차](https://developers.openai.com/plugins/deploy/submission) |
| 12월 7일(월) | API와 Web이 공용 주소, 같은 브라우저·새 타임라인·다른 기기 코드의 계약과 동의·해제 예시를 공유한다. Web은 오프라인 한·영 복사를 시연한다. |
| 12월 9일(수) | 격리 통합 후보에서 세 연결 경로, 기존 기록·이력·대기열, 실제 첫 저장과 재조회, 토큰 갱신·해제와 도서 표지를 확인한다. 현재 ChatGPT 제출판의 동작도 대조한다. |
| 12월 10일(목) | 본부가 후보 SHA와 CI, 모바일 귀환 뒤 첫 저장·원래 AI에서 재조회, 실연결·해제, 제출판 회귀와 한·영 안내를 대조한다. 미검증 항목은 담당과 다음 확인 시점을 #223에 기록한다. |
| **12월 11일(금) 본부 인수** | 동일한 검증 `main` 전체 SHA의 API 배포 → 실제 OAuth·권한별 조회 확인 → Web 배포 순서다. Web/PWA 복사, 공용 연결과 첫 기록 귀환, Claude 실연결을 확인한다. 디렉터리 접수·게시 일정은 각 채널에서 추적한다. [배포 절차](../../AGENTS.md) · [12월 6일 확장안](ai-directory-discovery-and-onboarding-2026-12-06.md#5-출시와-복구) · [Claude 연결 안내](https://support.claude.com/en/articles/11175166-get-started-with-custom-connectors-using-remote-mcp) |
| 공개 후 | 마케팅은 채널별 완료 28일의 이용을 집계한다. 앱 담당은 OpenAI 심사 결과와 실제 게시 주소를 확인하면 본부에 전달한다. [측정 #226](https://github.com/chawon/ott/issues/226) · [심사 #227](https://github.com/chawon/ott/issues/227) |

- **기존 데이터 보존 및 되돌림**:
  - 모든 경로가 읽기 전용이므로 사용자의 원본 기록(`watch_logs`), 수정 이력(`watch_log_history`), 기존 기기 페어링에는 영향이 없다.
  - 원격 연결을 중단할 때는 신규 OAuth 발급과 기존 연결의 MCP 조회를 함께 중단한다. 기본 동의가 보장된 버전에서 데모 계정으로 재검증한 뒤 재개한다. 기기 안에서 끝나는 `내 공간` 복사는 독립적으로 제공할 수 있다.

---

## 6. 출시 후 개선 판단

- **확인 구간 및 제외 기준**: 1단계 배포 후 완료 28일(KST) 동안 운영자·QA 및 OpenAI 심사 전용 데모 계정의 호출을 제외하고 집계한다(프롬프트 원문이나 메모 내용은 분석 이벤트로 수집하지 않음).
- **판단 기준**:
  - `내 공간` 프롬프트 복사 사용이 확인되면 모바일·데스크톱 네이티브 앱(`Android · iPhone/iPad · macOS · Windows`) `내 공간`에도 동일한 복사 버튼을 확대한다.
  - 원격 MCP 재조회 사용이 확인되면, 읽기 전용 원칙 안에서 **연도·장르·매체별 통계 요약 조회 도구**(예: 최근 50건을 넘어 전체 시청 완료 제목만 경량 조회해 기시청 중복 추천을 완전 차단하는 보조 읽기 도구) 추가 여부를 다음 사이클에서 검토한다.

## 7. 12월 20일 첫 기록 연결과 기기 해제

2026년 12월 20일 16시 05분(KST) [공용 MCP와 ChatGPT 첫 기록 복구](https://github.com/chawon/ott/issues/330) 및 [기기 해제 후 홈·타임라인 복구](https://github.com/chawon/ott/issues/328)를 [Web/PWA `d348240`](https://github.com/chawon/ott/actions/runs/50594269946)에서 확인했다. API는 [기존 `41e8129`](https://github.com/chawon/ott/actions/runs/50465394274)를 유지한다. ChatGPT 디렉터리 공개판은 [1.1.0](chatgpt-next-version-244-2026-12-19.md#12월-19일-110-승인과-공식-게시)이다.

### 사용자가 이어가는 방법

- 빈 타임라인을 새로 만들면 승인 완료 전에 8자리 기록 연결 코드를 복사하거나 복구 카드를 저장할 수 있다. 이미 연결된 빈 타임라인을 선택하면 해당 타임라인을 그대로 쓴다.
- 다른 브라우저에서는 원래 승인 화면이나 그때 저장한 카드에서 확인한 코드로 기기를 연결한다. 기기 연결만으로 원래 AI 대화와 같은 계정인지 판정할 수 없어 AI 승인 이력과 구분한다. 연결 중 계정이나 대기열이 바뀌면 기존 상태를 보존한다.
- 원래 코드가 없거나 불확실하면 휴대폰의 AI 연결 설정에서 ottline을 다시 승인한다. 첫 기록 링크가 또 다른 창에서 열리면 방금 보관한 코드를 입력하거나 승인한 창에서 직접 저장한다. AI는 동기화된 기록을 읽기만 한다. [기획 결정](https://github.com/chawon/ott/issues/329#issuecomment-7881725713) · [코드 미보유 시 최종 순서](https://github.com/chawon/ott/issues/330#issuecomment-7881735501)
- 현재 기기 또는 전체 기기를 해제하면 홈과 타임라인은 이전 기기의 늦은 조회 응답을 무시한다. 미전송 변경은 원래 계정에 다시 연결했을 때 전송한다. AI 기기만 해제하면 일반 기기와 기록은 유지된다. 일시적인 조회 실패에는 다시 시도할 수 있다.

### 검증 범위와 남은 확인

- [#331](https://github.com/chawon/ott/pull/331)과 [#332](https://github.com/chawon/ott/pull/332)의 충돌을 해결한 결합본 [`33ef881`](https://github.com/chawon/ott/commit/33ef8813ec3e5d6fdd7a6a6dee6c023a4892988d)과 최종 `main` [`d348240`](https://github.com/chawon/ott/commit/d348240560749ca69c61c42d210bd1fe9dbff113)의 파일 트리가 일치했다. [결합본 CI](https://github.com/chawon/ott/actions/runs/50593699606) · [main CI](https://github.com/chawon/ott/actions/runs/50593751220) · [운영 이미지 반영](https://github.com/chawon/ott/commit/1b3e64974d4d60c0185c14273f9aa21232eacfdf)
- [격리 API와 합성 DB](https://github.com/chawon/ott/issues/330#issuecomment-7881959458)에서 공용 MCP 한국어와 ChatGPT 영어의 분리된 창, 코드 복구, 첫 저장 후 같은 연결 재조회와 취소를 확인했다. [기기 해제](https://github.com/chawon/ott/issues/328#issuecomment-7881773983)는 개별·전체·AI 기기로 나눠 확인했다. 최종 병합본에서 동기화 56개를 포함한 타임라인 관련 테스트 78개가 통과했다.
- 운영에서 한·영 첫 기록 화면의 출처 확인, 입력 마스킹, 취소, AI 연결 안내와 온라인 복귀를 확인했다. 브라우저가 API 요청을 가로챈 상태로 가입·기기 연결·기록 전송 시도가 0건이었다. Web Pod의 한·영 홈·타임라인 8개 사례는 합성 기기 응답으로 검증했다. 공개 주소에서 두 연결의 OAuth 메타데이터를 확인했다. 공용 MCP는 인증 없는 요청에 인증 방법과 함께 401을 반환했고, ChatGPT는 읽기 전용 도구 1개와 입력 항목 7개를 제공했다.
- 마케팅의 [첫 실기기 재점검](https://github.com/chawon/ott/issues/242#issuecomment-7882833543)에서 첫 기록 확인과 기기 해제 후 복구가 막혀 Claude 공식 디렉터리 제출을 보류했다. 후속 배포와 재점검 결과는 아래 8절에 기록했다. ChatGPT 휴대폰 실대화는 [공통 인수](https://github.com/chawon/ott/issues/223)에서 별도로 확인한다.

16시 05분 배포 직전의 Web 커밋은 `41e8129316895a656ac7060d6e6fea1e971fff79`였다.

## 8. 12월 20일 기기 해제 대기와 미전송 기록 복구

2026년 12월 20일 19시 43분(KST)에 [Web/PWA `9706239` 운영 반영](https://github.com/chawon/ott/actions/runs/50614627354)을 확인했다. [#334](https://github.com/chawon/ott/pull/334)에서 [기기 해제](https://github.com/chawon/ott/issues/328)와 [AI 첫 기록](https://github.com/chawon/ott/issues/330) 화면이 브라우저 저장소의 응답을 기다리는 시간을 4초로 제한했다. API는 `41e8129`를 유지했다.

- `fix/web-device-recovery-328-330`의 [검증본 `3b73958`](https://github.com/chawon/ott/actions/runs/50613086498)과 [병합 커밋 `9706239`](https://github.com/chawon/ott/commit/97062396c830518c2a87bfb4069298a910497687)의 파일 트리가 일치했다. [main 검사](https://github.com/chawon/ott/actions/runs/50614034133)와 [운영 이미지 반영](https://github.com/chawon/ott/commit/f3d7ab302392a82b1d99a7739d9846b284447439) 후 Argo CD는 Synced·Healthy였고 Web과 API의 이미지, `APP_VERSION`과 Pod 준비 상태를 확인했다.
- 운영 주소에서 모바일 크기의 Chromium에 합성 저장소를 열어 업그레이드를 막고 API 응답은 브라우저에서 대체했다. 이전 버전은 15.6초 뒤에도 첫 기록을 확인 중이었고 내 공간에 영문 오류가 나타났다. 배포 후에는 한국어(저장소 v20)와 영어(v30) 모두 약 4.3초 뒤 첫 기록 화면에 재시도 버튼이 나타났다. 내 공간의 일반 진입과 AI 재연결 경로에서도 해제 대기 중 연결을 막았다. 새로고침 후에도 대기 상태를 유지했고 잠금을 풀고 다시 확인하자 코드 입력이 가능했다. 가입·기기 연결·기록 전송 시도는 0건이었다.
- 운영 Web Pod에서 합성 응답으로 저장소 대기 4건과 한·영 홈·타임라인 8건을 확인했다. 기존 Chromium 프로필을 다시 열어 IndexedDB v30에서 v40으로 올렸을 때 기기·기록·이력·전송 대기열의 ID, 메모와 오프라인 검색이 유지됐다. 공개 주소에서 공용과 ChatGPT의 OAuth 메타데이터를 확인했다. 공용 MCP는 인증 없는 요청에 401을 반환했고 ChatGPT는 읽기 전용 도구에 입력 항목 7개를 제공했다.
- [격리 API와 합성 DB](https://github.com/chawon/ott/issues/330#issuecomment-7884748713)에서는 원래 계정으로 재연결했을 때만 미전송 기록이 전송됐고, 첫 내용과 두 차례 수정 이력이 상세 화면에 한 번씩 표시됐다. 소유자를 확인할 수 없는 대기열은 보존한다.

### Claude 앱 실기기 확인과 디렉터리 제출

12월 20일 마케팅이 [같은 휴대폰의 Claude 앱 내 Chrome에서 두 항목을 확인했다](https://github.com/chawon/ott/issues/242#issuecomment-7885512783). 기기를 초기화하기 전부터 첫 기록 화면이 바로 열리고 미전송 기록 보호 안내가 표시됐다. 이후 중단한 시험의 잔여 데이터를 정리하기 위해 테스트 기기를 초기화했다. 서버 계정은 삭제하지 않았다. 실제 휴대폰에서 지연이 시작된 원인과 기존 미전송 이력의 복구 여부는 확정하지 않았다.

- [첫 저장과 재조회 #330](https://github.com/chawon/ott/issues/330#issuecomment-7885545521)에서는 PC 시크릿 창에서 새 타임라인을 승인하고 휴대폰에서 원래 코드로 연결했다. 작품 한 편을 직접 저장하고 같은 Claude 대화에서 해당 기록 한 건을 확인했다.
- [기기 해제 #328](https://github.com/chawon/ott/issues/328#issuecomment-7885552627)에서는 연결 해제 직후 홈과 타임라인이 정상적으로 열렸고 이전 연결의 재조회가 차단됐다.

채널 소유자는 12월 20일 20시 37분(KST)에 [Claude 공식 커넥터 디렉터리에 제출했다](https://github.com/chawon/ott/issues/242#issuecomment-7886101818). 심사 결과와 실제 공개 URL을 확인할 때까지 공식 등재 안내는 보류한다. 승인과 공개 주소를 모두 확인한 시각부터 [Claude 디렉터리 유입을 28일간 측정한다](https://github.com/chawon/ott/issues/226#issuecomment-7886140459). ChatGPT 휴대폰 실대화는 [공통 인수 #223](https://github.com/chawon/ott/issues/223)에서 별도로 확인한다.

### 이전 버전 호환성

직전 Web은 `d348240560749ca69c61c42d210bd1fe9dbff113`이다. v40에 미전송 기록 복구용 저장소가 추가됐으므로 이전 버전으로 되돌리기 전에 업그레이드한 프로필의 호환성을 확인한다. 브라우저 저장소나 대기열을 초기화하지 않는다.
