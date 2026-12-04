# 외부 AI 채팅(ChatGPT · Claude · Gemini) 타임라인 연결 및 MCP 재개 변경안

> 상태: **기획 제안 (`2026-12-04`) · 본부 우선순위 및 실행 카드 배정 검토 대기** · 기준 `main` [`ca23658`](https://github.com/chawon/ott/commit/ca23658) · 기획 원문: [#221](https://github.com/chawon/ott/issues/221) · 연계 문서: [후속 채널 개편 방향](v2-channel-strategy.md#chatgpt-앱) · [공통 계약](../product-contracts.md#chatgpt-app) · [내보내기](../timeline-export.md)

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
     - 안내 화면·위젯·OAuth 화면을 [DESIGN.md](../../DESIGN.md) v2 기준과 용어(`기록 연결 코드`, `내 공간`, `ottline(오티티라인)`)로 정비하고, 도서 표지 CSP·`https` 리다이렉트 검증·토큰 갱신(기기 중복 등록 방지)을 보완한 뒤 실제 ChatGPT 연결 화면 캡처·시연 영상으로 OpenAI 재심사를 제출한다.

- **확인 시나리오와 기대 결과**:
  - ① 미연결 로컬 전용 또는 연결 계정의 `내 공간`에서 `AI 추천 질문용 기록 복사`(기본 `OFF` / 선택 `ON`) 실행 → ChatGPT·Claude·Gemini 입력창에 붙여넣을 수 있는 한·영 프롬프트 생성 및 비공개 식별자 `0건` 확인 (`0건` 보유 시 첫 기록 안내 노출)
  - ② OAuth 연결(기본 권한 vs `메모·장소·상황` 선택 권한) → ChatGPT 및 Claude MCP 클라이언트에서 “내가 최근 다 본 영화·책 바탕으로 안 본 작품 추천해 줘” 실행 → 이미 본 작품 제외 및 도서 표지 포함 응답 확인
  - ③ `내 공간 → 연결된 기기`에서 AI 연결 항목 단일 유지 및 기기 연결 해제 즉시 기존 MCP 액세스/리프레시 토큰 `401` 차단 확인, 타 계정 기록 격리 확인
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
  - **본부 상위 조율**: 관리 본부 (기존 진행 과제와의 착수 시점 조율 및 실행 카드 분리)
  - **실행 카드 (본부 배정 대상)**: `API` 담당(OAuth 보안·선택 스코프·토큰 갱신/기기 관리) · `Web/PWA` 담당(`내 공간` 프롬프트 복사 + MCP 응답·위젯·`/chatgpt` v2 개편 + 제출 캡처) · `마케팅/운영` 담당(승인 후 안내 문구·가이드 연결)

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
  - **공개 안내 게이트**: OpenAI의 ChatGPT 앱 디렉터리 재심사 승인이 실제로 확인되기 전까지는 `/about` 및 각 앱 스토어 설명에 “공식 ChatGPT 앱 출시” 문구를 넣지 않으며([플랫폼 현황](../platforms.md)), 1단계 배포 직후에는 `내 공간` 내부의 프롬프트 복사 및 커스텀 MCP URL 연결 안내만 노출한다.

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
| **OAuth 리다이렉트 · 토큰 수명 · 기기 관리** | 임의 절대 URI 허용, 1시간 만료(`refresh_token` 없음), 재인증마다 `authService.pair` 신규 기기 생성 | ① `redirect_uri`는 **`https` 스킴만 허용**(개발 환경 `http://localhost`·`127.0.0.1` 예외만 설정 분리), ② **`refresh_token` 회전 지원(또는 동일 AI 클라이언트 재인증 시 기존 연결 기기 재사용)**으로 `연결된 기기` 목록 중복 폭증 방지, ③ 사용자가 `내 공간 → 연결된 기기`에서 해당 AI 기기를 해제하면 즉시 액세스·리프레시 토큰 검증 실패(`401`) 처리 |

- **검토한 대안과 결정 근거**:
  - *대안 1 (OpenAI ChatGPT 단독 재제출만 진행)*: Claude·Gemini 사용자를 놓치고, OpenAI 심사 대기 기간 동안 사용자 가치가 0에 머문다 → 기각.
  - *대안 2 (AI 채팅 안에서 기록 저장·수정 쓰기 도구까지 허용)*: LLM이 대화를 오해해 원치 않는 작품이나 잘못된 상태를 타임라인에 자동 저장할 위험이 있어 **명시적 `기록 남기기` 저장 원칙([DESIGN.md](../../DESIGN.md))**과 충돌한다 → **읽기 전용 유지**.
  - *채택안 (트랙 1 3사 프롬프트 복사 + 트랙 2 ChatGPT/Claude 공용 원격 MCP)*: 서버 LLM 원가 0원으로 3대 AI 채팅과 로컬/동기화 사용자를 모두 포괄하면서 기존 MCP·OAuth 코드의 80% 이상을 재사용할 수 있다.

---

## 4. 플랫폼별 반영

| 대상 | 변경과 소스 경로 | 검증 조건 | 상태와 근거 |
| --- | --- | --- | --- |
| **API** | [`ChatGptOAuthController.java`](../../apps/api/src/main/java/com/watchlog/api/web/ChatGptOAuthController.java) · [`ChatGptOAuthService.java`](../../apps/api/src/main/java/com/watchlog/api/service/ChatGptOAuthService.java) · [`ChatGptProperties.java`](../../apps/api/src/main/java/com/watchlog/api/chatgpt/ChatGptProperties.java) (`https` `redirect_uri` 검증, `메모·장소·상황` 선택 동의 스코프, `refresh_token`/기기 중복 생성 방지, v2 승인 화면 디자인·용어) | PKCE·비허용 스킴 차단, 기본 동의 시 `note`/`place`/`occasion` 미노출 확인, 재인증·토큰 갱신 시 기기 중복 미생성, 기기 연결 해제 즉시 `401` 차단, 타 계정 격리 테스트 | **1단계 대상** (본부 API 카드 배정 대기) |
| **Web / PWA** | [`account/page.tsx`](../../apps/web/app/%5Blocale%5D/account/page.tsx)(`내 공간` 3사 프롬프트 복사 + AI 연결 안내) · [`lib/chatgpt/mcpServer.ts`](../../apps/web/lib/chatgpt/mcpServer.ts)(`content` 텍스트 요약 동시 반환·선택 스코프·도서 CSP) · [`app/chatgpt/page.tsx`](../../apps/web/app/chatgpt/page.tsx) · [`lib/chatgpt/copy.ts`](../../apps/web/lib/chatgpt/copy.ts) · `public/chatgpt-widget-v2.html` | KO/EN·라이트/다크·모바일/데스크톱, 로컬 전용·연결 계정 프롬프트 복사(`OFF`/`ON`, `0건` 처리), MCP HTTP 검사([`test-chatgpt-mcp.mjs`](../../apps/web/scripts/test-chatgpt-mcp.mjs)), ChatGPT 위젯·Claude 텍스트 응답·도서 표지 표시 확인 | **1단계 대상** (본부 Web 카드 배정 대기) |
| **ChatGPT 앱 · Claude 원격 MCP** | 기존 `/chatgpt/mcp` 엔드포인트 재사용 + 전용 데모 계정 실제 ChatGPT 대화 캡처·시연 영상 제작 후 OpenAI 콘솔 재제출 ([제출 요건](v2-channel-strategy.md#chatgpt-앱)) | 실제 ChatGPT 및 Claude에서 연결 → 영화·시리즈·책 조회 → 기시청 제외 추천 대화, 빈 계정, 연결 해제·만료 검증. **OpenAI 승인 확인 후에만 공개 소개(`/about`) 반영** | **1단계 검증 → 2단계 OpenAI 재심사 제출** |
| **Android** | 연결된 계정 기록은 서버 MCP에 자동 반영됨. 앱 내 `내 공간` 프롬프트 복사 버튼은 Web 1단계 검증 후 확장 검토 | 기존 동기화·`연결된 기기` 목록에서 AI 연결 표시·해제 정상 동작 확인 | **1단계 서버 연동 호환 · 프롬프트 복사 후속** |
| **iPhone** | 연결된 계정 기록은 서버 MCP에 자동 반영됨. `내 공간` 프롬프트 복사 Web 검증 후 확장 검토 | 기존 `연결된 기기` 표시·해제 정상 동작 확인 | **1단계 서버 연동 호환 · 프롬프트 복사 후속** |
| **iPad** | iPhone과 동일 (`OttlineCore` 공유) | `regular`/`compact` 기기 관리 화면 호환 확인 | **1단계 서버 연동 호환 · 프롬프트 복사 후속** |
| **macOS** | 연결된 계정 기록 서버 MCP 자동 반영. 데스크톱 AI 앱(Claude Desktop·ChatGPT Mac 앱)과 함께 쓰기 좋으므로 Web 검증 후 `내 공간` 프롬프트 복사 우선 확장 후보 | `연결된 기기` 표시·해제 정상 동작 확인 | **1단계 서버 연동 호환 · 후속 확장 후보** |
| **Windows** | 연결된 계정 기록 서버 MCP 자동 반영. Web 검증 후 `내 공간` 프롬프트 복사 후속 검토 | `연결된 기기` 표시·해제 정상 동작 확인 | **1단계 서버 연동 호환 · 후속 검토** |
| **확장 프로그램 (Chrome·Edge·Whale)** | OTT 빠른 기록 전달 전용 보조 채널로 `내 공간` 화면 없음 | 변경 없음 | **명시적 미지원** ([채널 전략](v2-channel-strategy.md)) |
| **토스 인앱** | 토스 내부 완결 미니앱 원칙상 외부 AI 서비스 이동 유도 제외 | 변경 없음 | **명시적 미지원** ([채널 전략](v2-channel-strategy.md)) |

---

## 5. 출시와 복구

- **우선순위 및 선행 관계**:
  - 현재 진행 중인 **2026 연말 결산 2단계 모바일 앱([#199](https://github.com/chawon/ott/issues/199) · [#200](https://github.com/chawon/ott/issues/200))** 및 **웹 검색 SEO 2단계([#190](https://github.com/chawon/ott/issues/190))**·**월간 기록 달력([#176](monthly-calendar-and-recall-2026-11-24.md))** 일정과 본부가 순서를 조율해 착수한다.
- **적용 순서 ([AGENTS.md](../../AGENTS.md))**:
  1. **1단계 (`API → Web` 운영 배포)**: 동일 검증 `main` 전체 SHA로 API(OAuth 보안·선택 스코프·토큰/기기 보강) 배포 → 실제 OAuth·토큰 동작 확인 → 동일 SHA로 Web(`내 공간` 3사 프롬프트 복사 + MCP v2 응답·위젯·`/chatgpt` 개편) 배포. 배포 직후 **3사 프롬프트 복사**와 **Claude/커스텀 원격 MCP 연결**은 즉시 사용 가능하다.
  2. **2단계 (`ChatGPT 앱 재심사 제출 → 승인 후 공개 고지`)**: 운영 반영된 `/chatgpt/mcp`와 전용 리뷰 데모 계정을 사용해 실제 ChatGPT 화면에서 연결·조회·위젯 스크린샷과 시연 영상을 촬영해 OpenAI 재심사를 제출한다. 최종 승인 전까지 공개 `/about`·스토어 설명에는 ChatGPT 공식 출시를 표기하지 않는다.
- **기존 데이터 보존 및 되돌림**:
  - 모든 경로가 읽기 전용이므로 사용자의 원본 기록(`watch_logs`), 수정 이력(`watch_log_history`), 기존 기기 페어링에는 영향이 없다.
  - 외부 MCP 연동에 이상이 발견되면 OAuth 신규 발급 게이트를 닫거나 이전 검증 SHA로 롤백해 즉시 차단할 수 있으며, `내 공간` 프롬프트 복사는 순수 클라이언트 동작으로 독립 유지된다.

---

## 6. 출시 후 개선 판단

- **확인 구간 및 제외 기준**: 1단계 배포 후 완료 28일(KST) 동안 운영자·QA 및 OpenAI 심사 전용 데모 계정의 호출을 제외하고 집계한다(프롬프트 원문이나 메모 내용은 분석 이벤트로 수집하지 않음).
- **판단 기준**:
  - `내 공간` 프롬프트 복사 사용이 확인되면 모바일·데스크톱 네이티브 앱(`Android · iPhone/iPad · macOS · Windows`) `내 공간`에도 동일한 복사 버튼을 확대한다.
  - 원격 MCP 재조회 사용이 확인되면, 읽기 전용 원칙 안에서 **연도·장르·매체별 통계 요약 조회 도구**(예: 최근 50건을 넘어 전체 시청 완료 제목만 경량 조회해 기시청 중복 추천을 완전 차단하는 보조 읽기 도구) 추가 여부를 다음 사이클에서 검토한다.
