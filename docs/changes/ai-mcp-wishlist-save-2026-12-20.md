# 외부 AI(ChatGPT · 공용 MCP) 추천 작품 ‘보고 싶어요·읽고 싶어요’ 즉시 담기 및 ottline 더보기 연결 (`#326`)

> 작성일: `2026-12-20` (KST) · 기준 `main`: [`41e7024`](https://github.com/chawon/ott/commit/41e7024) · 담당 역할: **제품 기획 담당** ([기획 이슈 #326](https://github.com/chawon/ott/issues/326))
>
> 기준 문서: [ChatGPT 1.1.0 공식 게시 #244](chatgpt-next-version-244-2026-12-19.md) · [AI 다채널 연결 #223](ai-directory-discovery-and-onboarding-2026-12-06.md) · [홈 상태와 ‘아껴둔 이야기’](home-record-state-2026-12-16.md) · [월간 기록 달력 #176](monthly-calendar-and-recall-2026-11-24.md) · [공통 계약](../product-contracts.md#chatgpt-app) · [문구 정합성 기준](ux-copy-and-content-alignment-2026-12-06.md) · [DESIGN.md](../../DESIGN.md)

---

## 사용자 문제와 완료 조건

- **현재 동작과 실사용 문제 (`main` `41e7024` / 공개 `ChatGPT용 ottline 1.1.0` 기준)**:
  - ChatGPT(`/chatgpt/mcp`)와 공용 원격 MCP(`/mcp`, Claude 등)는 단일 읽기 도구 `timeline.list_recent_logs`(`readOnlyHint: true`)로 사용자의 동기화된 영화·시리즈·책 타임라인을 조회해 안 본 작품을 추천해 준다.
  - 그러나 추천받은 작품을 당장 감상할 수 없어 **`보고 싶어요` / `읽고 싶어요`(`WISHLIST`)로 킵해 두고 싶을 때**, 대화창 안에서 바로 담아둘 수단이 없어 사용자가 직접 `ottline`을 열고 제목을 다시 검색해 저장해야 하는 끊김이 발생한다.
  - 반대로 대화창 안에서만 저장이 끝나고 본 서비스 연결 고리가 없으면, 사용자가 `ottline`에 들어와 메모를 더하거나 작품의 `함께` 공개 이야기를 둘러보고 담아둔 목록을 다시 꺼내 보는 **서비스 노출·재방문 효과**를 놓치게 된다.
- **변경 후 기대 동작 및 범위 (결합 설계: ‘대화창 즉시 담기’ + ‘본 서비스 더보기 연결’)**:
  1. **공식 카탈로그 검증 후 대화창 내 즉시 `WISHLIST` 저장**:
     - 사용자가 ChatGPT·Claude 대화 중 *"추천해 준 2번 작품 ottline에 보고 싶어요(읽고 싶어요)로 등록해 줘"*라고 요청하면, 먼저 읽기 도구 **`catalog.search_titles`**가 공식 카탈로그(`TMDB` · `Kakao` · `Google Books`)에서 포스터·제목·연도·저자와 내 타임라인 기등록 여부를 확인한다.
     - 이어서 **`WISHLIST` 신규 추가 전용 도구 `timeline.add_wishlist`**(`readOnlyHint: false`, `destructiveHint: false`)를 통해 사용자 확인(ChatGPT 도구 실행 확인 또는 위젯 카드의 **`보고 싶어요로 담기` / `읽고 싶어요로 담기`** 클릭)을 거쳐 대화창을 떠나지 않고 즉시 `WISHLIST` 기록을 생성한다.
     - 생성된 기록은 기존 `V33` 증분 동기화(`capture_sync_change`)를 통해 연결된 모든 기기(Web/PWA·Android·iPhone·iPad·macOS·Windows)에 자동 전달된다.
  2. **저장 완료 카드 하단 2단 ‘더보기’ 본 서비스 직행 연결**:
     - 저장 완료(또는 기등록 확인) 직후 위젯 카드와 텍스트 응답에 자연스러운 보조 링크 2개를 함께 제공한다:
       - **`ottline에서 작품 더보기` (`View title in ottline`)** → 작품 상세(`/title/{titleId}`)로 이동해 즉시 감상 시작(`보는 중`·`봤어요`), 추천 이유 메모·플랫폼 추가, 해당 작품의 **`함께` 공개 이야기** 열람으로 연결한다.
       - **`아껴둔 이야기 모아보기` (`See saved titles in ottline`)** → `WISHLIST` 필터가 켜진 타임라인(`/timeline?status=WISHLIST`)으로 이동해 대화 중 여러 편을 킵한 뒤 `ottline`에서 한눈에 모아볼 수 있게 한다.
  3. **기존 `1.1.0`(`timeline.read` 전용 토큰) 무중단 호환 및 초안 폴백**:
     - 이미 게시된 `1.0.3`·`1.1.0` 읽기 전용 토큰과 `refresh_token`은 중단 없이 계속 동작하며, 아직 `timeline.wishlist` 권한에 동의하지 않은 기존 토큰이 담기를 호출하면 **1회 재연결(권한 업그레이드) 안내**와 함께 해당 작품이 `보고 싶어요`로 미리 선택된 **`ottline에서 바로 담기` 초안 링크**를 함께 반환해 이탈을 막는다.
- **동작을 확인할 시나리오와 기대 결과**:
  1. **신규 영화·시리즈·책 담기**: 연결된 계정에서 미기록 영화(`TMDB`)와 책(`Kakao` 한국어 / `Google Books` 영어)을 각각 `보고 싶어요`·`읽고 싶어요`로 담으면 `watch_logs`(`status=WISHLIST`, `origin=LOG`) 1행과 `watch_log_history` 초기 스냅샷 1행이 생성되고, 다른 연결 기기의 `GET /api/sync/pull`에 즉시 반영된다.
  2. **동명이작·판본 구분**: 동명이작이 여러 건인 제목 요청 시 임의 1건을 무검증 저장하지 않고 카탈로그 후보(제목·연도·매체·저자·표지)를 제시해 사용자가 의도한 판본을 선택·확인한 뒤 저장한다.
  3. **기등록 작품 덮어쓰기 완벽 차단**:
     - 이미 `봤어요`(`DONE`, 느낌·메모 보유) 또는 `보는 중`(`IN_PROGRESS`, 시즌·회차 보유)으로 기록된 작품에 담기를 요청하면 **기존 기록·수정 이력은 `0회` 변경**되고 `already_recorded` 상태와 `ottline에서 작품 더보기` 링크를 반환한다.
     - 이미 `보고 싶어요`(`WISHLIST`)로 담긴 작품에 재요청하면 중복 행·중복 이력 생성 없이 `already_wishlist` 멱등 성공과 동일한 두 더보기 링크를 반환한다.
  4. **자유 문자열(`CUSTOM`) 및 임의 상태 쓰기 거절**: 카탈로그에 없는 환각 제목(`provider="CUSTOM"` 등)이나 `DONE`·`rating`·`note` 입력은 스키마·서버 검증에서 모두 거절(`400`)된다.
  5. **본 서비스 더보기 이동**: 저장 카드에서 `ottline에서 작품 더보기` 클릭 시 해당 작품 상세(`/title/{titleId}`)가 열리고, `아껴둔 이야기 모아보기` 클릭 시 `/timeline?status=WISHLIST`가 `보고 싶어요·읽고 싶어요` 필터가 적용된 상태로 열린다.
  6. **구 `1.1.0` 토큰 호환 및 기기 해제 즉시 차단**: 기존 `timeline.read` 단독 토큰은 타임라인 조회·카탈로그 검색이 정상 동작하고 담기 호출 시에만 재연결 안내+초안 링크를 반환하며, `내 공간 > 연결된 기기`에서 AI 연결 해제 직후 모든 조회·검색·담기·토큰 갱신이 `401`/`invalid_grant`로 즉시 차단된다.
- **근거 · 대상 사용자 · 성공 지표 (현재 `미측정`)**:
  - **근거**: `2026-12-19` ChatGPT용 ottline `1.1.0` 공식 게시 직후 실사용 피드백 및 [홈 ‘아껴둔 이야기’(`#304`·`#305`)](home-record-state-2026-12-16.md) · [월간 달력(`#324`)](https://github.com/chawon/ott/issues/324) 재방문 루프 연계.
  - **대상 사용자**: ChatGPT(`1.2.0`) 및 Claude 등 공용 원격 MCP(`/mcp`)를 연결해 영화·시리즈·책 추천을 받는 한·영 사용자.
  - **성공 지표 (배포·게시 후 완료 28일 KST, 운영자·QA·OpenAI 심사 데모 계정 제외 · 현재 `미측정`)**:
    1. **추천 → 담기 완결률**: 기간 내 `catalog.search_titles` 호출 계정(분모) 중 `timeline.add_wishlist`로 1건 이상 신규 `WISHLIST`를 저장한 고유 계정 비율(분자).
    2. **본 서비스 귀환 도달률**: AI 경유 `WISHLIST` 저장 계정(분모) 중 `utm_campaign=ai_wishlist_saved`(`ottline에서 작품 더보기` 또는 `아껴둔 이야기 모아보기`)로 본 서비스에 진입한 고유 계정 비율(분자, [#226](https://github.com/chawon/ott/issues/226) 연계).
    3. **아껴둔 이야기 후속 감상 전환**: AI 경유로 생성된 `WISHLIST` 기록 중 14~28일 내 `보는 중`(`IN_PROGRESS`) 또는 `봤어요·읽었어요`(`DONE`)로 상태가 갱신된 비율.
- **담당 및 실행 카드 구성**:
  - **기획 담당**: 제품 기획 담당 ([#326](https://github.com/chawon/ott/issues/326))
  - **관리 본부**: 우선순위·배포 순서 조율 및 OpenAI `1.2.0` 제출 게이트 인수
  - **플랫폼별 실행 카드 (본부 배분)**: ① **공통 API** (`timeline.wishlist` OAuth 스코프·카탈로그 검색·원자적 `WISHLIST` 전용 저장), ② **Web/PWA** (`/chatgpt/mcp`·`/mcp` 도구 2종, 위젯 담기·더보기 UI, `/timeline?status=WISHLIST` 및 초안 폴백, `/about`·`/ai/connect`·`/chatgpt` 안내 갱신), ③ **ChatGPT 앱** (`1.2.0` 실대화 검증·캡처·OpenAI 포털 심사 제출), ④ **마케팅** (`#226` 연계 `ai_wishlist_saved` 귀환·전환 측정)

---

## 공통 목표와 플랫폼 차이

- **[기능 기준표](../feature-matrix.md) 관련 항목 및 공통 불변식**:
  - `1. 검색과 작품 선택` · `2. 기록 저장·수정·이력` · `4. 동기화·오프라인` · `7. 리포트·서가·공유·추천` · `8. 삭제·초기화` · `10. 언어·접근성·상태 안내`.
  - **불변식 1 — 공식 카탈로그 판본만 허용 (`개별 삭제 없음` 안전망)**: `ottline`은 사용자용 개별 기록 삭제를 제공하지 않으므로, 서버가 공식 공급자(`TMDB`, `KAKAO_BOOK`, `GOOGLE_BOOKS`) 원본 메타데이터를 직접 확인한 판본만 저장한다. 자유 입력(`CUSTOM`)은 허용하지 않는다. 영어 도서(`GOOGLE_BOOKS`) 후보와 위젯 카드에는 Google Books 출처 표기와 원문 링크(`sourceUrl`)를 유지한다.
  - **불변식 2 — 기존 기록 절대 비침해**: 동일 사용자·작품(`(user_id, title_id)`, `deleted_at IS NULL`)에 이미 활성 기록이 있으면 상태·평점·느낌·메모·TPO·시즌/회차·감상일을 일절 변경하지 않고 수정 이력도 추가하지 않는다.
  - **불변식 3 — 최소 쓰기 범위 고정**: 외부 AI 도구가 생성할 수 있는 기록은 오직 **신규 `Status.WISHLIST`(`LogOrigin.LOG`, 느낌·메모·TPO·시즌 미지정)** 뿐이다. 감상 완료 평가나 개인 메모 작성은 사용자가 `ottline에서 작품 더보기`로 들어와 직접 남긴다.
- **플랫폼별 지원 범위와 허용된 차이**:
  - **ChatGPT 앱 (`/chatgpt/mcp`, `1.2.0`) & 공용 원격 MCP (`/mcp`, Claude 등)**: 동일한 2단계 카탈로그 확인 + `WISHLIST` 담기 + 2종 더보기 링크 계약을 제공한다. 위젯을 렌더링하는 호스트에서는 카드 내 버튼과 더보기 링크를 함께 보여 주고, 텍스트 중심 MCP 클라이언트에서는 구조화된 마크다운 응답에 동일한 두 직행 링크를 포함한다.
  - **네이티브 4종 (`Android` · `iPhone/iPad` · `macOS` · `Windows`)**: 클라이언트 코드 변경 없이 기존 `GET /api/sync/pull`(`V33` `sync_deliveries`)을 통해 AI에서 담아둔 `WISHLIST` 기록을 그대로 수신하며, Android(`2.0.11`)·Web 홈의 `‘아껴둔 이야기’` 및 타임라인에 즉시 노출된다.
  - **브라우저 확장 · 토스 인앱**: 각각 스트리밍 제목 캡처 보조 진입 및 별도 인앱 번들로 본 원격 MCP 범위 밖(**명시적 미지원**).

---

## 공통 계약

### 1. OAuth 2.1 스코프 확장 및 무중단 하위 호환 (`DB 마이그레이션 불필요`)

- **지원 스코프 확장**:
  - ChatGPT OAuth(`ChatGptOAuthService`)와 공용 AI OAuth(`PublicAiOAuthService`)의 `SUPPORTED_SCOPES`를 `["timeline.read"]` → **`["timeline.read", "timeline.wishlist"]`**로 확장한다.
  - 기존 `chatgpt_authorization_codes.scopes` 및 `public_ai_refresh_tokens.scope` 컬럼이 모두 공백 구분 `text` 타입이므로 **별도 Flyway DB 마이그레이션은 필요하지 않다.**
- **신규 연결 기본 스코프 및 승인 화면 투명 고지**:
  - 신규 OAuth 승인 요청 및 메타데이터(`scopes_supported`)는 `timeline.read`와 `timeline.wishlist`를 지원하며, 기본 연결에서 두 스코프를 함께 발급한다(`메모·장소·상황 포함` 체크박스는 지금처럼 **기본 `OFF`** 선택 동의로 유지).
  - 승인 화면 기본 권한 안내에 *"추천받은 작품을 요청 시 ‘보고 싶어요·읽고 싶어요’로 새로 담아둘 수 있어요(기존 기록 수정·삭제 불가)"*를 명시한다.
- **기존 `1.0.3` · `1.1.0` 토큰 100% 하위 호환**:
  - 이미 발급된 `timeline.read` 단독 액세스 토큰과 `refresh_token`(회전 시 기존 `grant.scope` 유지)은 만료·해제 전까지 그대로 유효하다.
  - `timeline.list_recent_logs`와 `catalog.search_titles`는 **`timeline.read` 스코프만으로 호출 가능**하다.
  - `timeline.add_wishlist`만 **`timeline.wishlist` 스코프를 요구**하며, `timeline.read` 단독 토큰이 호출할 경우 `403 insufficient_scope`(`mcp/www_authenticate`: `scope="timeline.read timeline.wishlist"`)와 함께 아래 **초안 폴백 링크(`wishlistDraftUrl`)**를 반환한다.

### 2. 원격 MCP 도구 및 백엔드 API 계약 (`/chatgpt/mcp` · `/mcp` 공통)

| 구분 | 도구 1: `catalog.search_titles` (공식 판본 검색) | 도구 2: `timeline.add_wishlist` (`보고 싶어요·읽고 싶어요` 담기) |
| --- | --- | --- |
| **MCP 주석 (`annotations`)** | `readOnlyHint: true`, `destructiveHint: false`, `openWorldHint: false` | `readOnlyHint: false`, `destructiveHint: false`, `openWorldHint: false` |
| **필요 OAuth 스코프** | `timeline.read` | `timeline.read` + **`timeline.wishlist`** |
| **입력 스키마 (`additionalProperties: false`)** | • `query` (`string`, 필수, 1~120자)<br>• `type` (`"movie" \| "series" \| "book"`, 선택)<br>• `year` (`integer`, 선택, 동명이작 구분 보조)<br>• `limit` (`integer`, 기본 `5`, 범위 `1~8`) | • `provider` (`"TMDB" \| "KAKAO_BOOK" \| "GOOGLE_BOOKS"`, 필수 — **`"CUSTOM"` 불가**)<br>• `providerId` (`string`, 필수, 비어 있지 않은 공급자 원본 ID)<br>• `type` (`"movie" \| "series" \| "book"`, 필수) |
| **백엔드 엔드포인트** | `GET /api/chatgpt/catalog/search` · `GET /api/ai/catalog/search` | `POST /api/chatgpt/timeline/wishlist` · `POST /api/ai/timeline/wishlist` |
| **핵심 서버 검증 및 동작** | • `Accept-Language`(한/영) 기준 `TMDB` 영상 및 `BookSearchService`(KO `Kakao` / EN `Google Books`, `google_books_v1` 출처·`sourceUrl` 포함) 검색<br>• 현재 계정의 활성 `watch_logs`(`deleted_at IS NULL`)와 `(provider, provider_id)`를 대조해 각 후보마다 **`existingStatus`(`null \| "DONE" \| "IN_PROGRESS" \| "WISHLIST"`)**와 보유 `titleId` 반환 | • `authService.isActiveChatGptDevice` 확인 후 **`writeLock.acquire(userId)`** 획득<br>• 클라이언트가 보낸 임의 문자열을 믿지 않고 서버가 공식 공급자(`TMDB` 단건 조회 또는 검증된 도서 판본 조회)에서 메타데이터를 직접 확인·`titleService` `upsert`(미존재 ID는 `404 title_not_found`)<br>• 동일 `(user_id, title_id)` 활성 기록 확인:<br>  1) **없음 → `state: "created"`**: `Status.WISHLIST`, `LogOrigin.LOG`, 현재 시각으로 `watch_logs` + `watch_log_history` 1건 저장(`V33` 트리거로 타 기기 `sync/pull` 자동 발행)<br>  2) **이미 `WISHLIST` → `state: "already_wishlist"`**: 쓰기 `0회`, 기존 항목·더보기 링크 멱등 반환(`isError: false`)<br>  3) **이미 `DONE` / `IN_PROGRESS` → `state: "already_recorded"`**: 쓰기 `0회`, 기존 상태 보존 안내·상세 링크 반환(`isError: false`) |

- **LLM 도구 호출 가이드(도구 `description` 명시 규칙)**:
  - 사용자가 작품 등록을 요청하면 추측한 ID로 `timeline.add_wishlist`를 바로 호출하지 않고 **반드시 먼저 `catalog.search_titles`로 공식 판본과 기등록 여부를 확인**한다.
  - 검색 결과에 동명이작·여러 판본이 있어 대상이 모호할 때는 후보(제목·연도·저자/매체)를 먼저 보여 주고 사용자가 고른 판본에만 `timeline.add_wishlist`를 호출한다.

### 3. 본 서비스 노출·귀환 ‘더보기’ 링크 3종 및 Web 라우트 계약

모든 귀환 링크는 선택 언어(`ko` 기본 루트 / `en` `/en` 접두어)를 따르며 개인 식별자나 토큰을 쿼리에 포함하지 않는다.

1. **개별 작품 더보기 (`titleDetailUrl`)** — `created` · `already_wishlist` · `already_recorded` 공통 반환:
   - 경로: `https://ottline.app/title/{titleId}?utm_source=mcp_widget&utm_medium=ai_connector&utm_campaign=ai_wishlist_saved` (영문 `/en/title/{titleId}?...`)
   - 역할: 방금 담은 작품의 상세 화면을 열어 지금 바로 감상 시작(`보는 중`·`봤어요`), 추천 맥락 메모·감상 플랫폼 추가, 해당 작품의 **`함께` 공개 댓글·반응** 열람으로 이어 준다.
2. **아껴둔 이야기 모아보기 (`wishlistTimelineUrl`)** — `created` · `already_wishlist` 반환:
   - 경로: `https://ottline.app/timeline?status=WISHLIST&utm_source=mcp_widget&utm_medium=ai_connector&utm_campaign=ai_wishlist_saved` (영문 `/en/timeline?status=WISHLIST&...`)
   - **Web 라우트 보강 (`apps/web/app/[locale]/timeline/page.tsx`)**: 초기 URL 쿼리에 유효한 `status`(`WISHLIST` · `IN_PROGRESS` · `DONE`)가 전달되면 `contentType === "ALL"` 상태에서도 `ALL`로 덮어쓰지 않고 해당 상태 필터를 초기 적용해 영상·책 `보고 싶어요·읽고 싶어요` 목록을 한눈에 펼쳐 보여 준다([월간 달력 `#324`](https://github.com/chawon/ott/issues/324)의 위시리스트 필터와도 자연스럽게 호환).
3. **구 토큰(`1.1.0` 읽기 전용) 초안 열기 폴백 (`wishlistDraftUrl`)** — `insufficient_scope` 시 함께 반환:
   - 경로: `https://ottline.app/?quick=1&capture_title={encodedTitle}&capture_type={video|book}&quick_status=WISHLIST&utm_source=mcp_widget&utm_medium=ai_connector&utm_campaign=ai_wishlist_draft` (영문 `/en/?...`)
   - **Web 초안 보강 (`apps/web/app/[locale]/page.tsx` · `QuickLogCard.tsx`)**: `quick_status=WISHLIST`가 전달되면 기록창 초안의 초기 상태를 `WISHLIST`로 미리 선택해 두되, 실제 저장은 사용자가 **`기록 남기기`**를 눌렀을 때만 수행한다([`DESIGN.md`](../../DESIGN.md) 초안 원칙 준수).

### 4. 위젯 UI 및 한·영 확정 문구표 ([`DESIGN.md`](../../DESIGN.md) · [`#259` 상시 문구 규약](ux-copy-and-content-alignment-2026-12-06.md) 준수)

- **시각 원칙**: 라이트(`#F8F6F2`·`#FFFFFF`·`#0F0F0F`) / 다크(`#15120F`·`#211C18`·`#FFF8EF`) 토큰을 유지하고, 오렌지(`#FF9933`)는 위젯 카드의 최종 담기 주 버튼(**`보고 싶어요로 담기` / `읽고 싶어요로 담기`**)에만 제한적으로 사용한다. 저장 완료 후 나타나는 두 ‘더보기’ 링크는 차분한 중립 보조 버튼/링크로 배치한다.

| 위치 / 상태 | 한국어 확정 문구 (해요체) | 영어 확정 문구 (`sentence case`) |
| --- | --- | --- |
| 승인 화면 기본 권한 추가 안내 (`approvalCopy.ts`) | `내가 요청한 추천 작품을 ‘보고 싶어요·읽고 싶어요’로 새로 담아둘 수 있어요. 이미 남긴 기록은 수정하거나 지우지 않아요.` | `Can add titles you ask to save as ‘Want to watch’ or ‘Want to read’. Existing records are never edited or deleted.` |
| MCP 도구 1 제목 (`catalog.search_titles`) | `ottline 작품 카탈로그 찾기` | `Search ottline catalog` |
| MCP 도구 2 제목 (`timeline.add_wishlist`) | `아껴둔 이야기에 담아두기` | `Save to ottline for later` |
| 위젯 후보 카드 담기 주 버튼 — 영상 / 책 | `보고 싶어요로 담기` / `읽고 싶어요로 담기` | `Save as Want to watch` / `Save as Want to read` |
| 위젯 담기 처리 중 상태 | `타임라인에 담아두고 있어요…` | `Saving to your timeline…` |
| 저장 완료 안내 (`state: "created"`) — 영상 / 책 | `‘{title}’을(를) 보고 싶어요로 담아두었어요.` / `‘{title}’을(를) 읽고 싶어요로 담아두었어요.` | `Saved ‘{title}’ as Want to watch.` / `Saved ‘{title}’ as Want to read.` |
| 이미 `WISHLIST`에 있는 작품 (`state: "already_wishlist"`) | `이미 아껴둔 이야기에 담아둔 작품이에요.` | `This title is already saved for later on your timeline.` |
| 이미 감상 중·완료한 작품 (`state: "already_recorded"`) | `이미 타임라인에 ‘{status}’로 기록된 작품이에요. 기존 기록을 그대로 유지했어요.` | `Already on your timeline as ‘{status}’. Kept your existing record unchanged.` |
| 저장·확인 카드 보조 링크 1 (개별 작품 더보기) | `ottline에서 작품 더보기` | `View title in ottline` |
| 저장·확인 카드 보조 링크 2 (목록 모아보기) | `아껴둔 이야기 모아보기` | `See saved titles in ottline` |
| 구 `1.1.0` 읽기 전용 토큰 호출 시 (`insufficient_scope`) | `대화창에서 바로 담아두려면 ottline 연결 권한을 한 번 업데이트해 주세요. 지금 바로 ottline 기록 창에서 담아둘 수도 있어요.` (`ottline에서 바로 담기`) | `Reconnect ottline once to save titles directly from chat, or open this draft in ottline right away.` (`Open draft in ottline`) |
| 카탈로그 검색 결과 없음 / 오류 | `일치하는 작품을 찾지 못했어요. 원제나 출시 연도를 함께 알려 주세요.` / `지금은 담아두지 못했어요. 잠시 뒤 다시 시도해 주세요.` | `Couldn’t find a matching title. Try adding the original title or release year.` / `Couldn’t save this title right now. Try again in a moment.` |

### 5. 검토한 대안과 결정 근거

- **대안 1 (카탈로그 확인 없이 자유 텍스트 제목·모든 상태 직접 저장)**: LLM이 동명이작·잘못된 도서 판본·환각 제목을 저장하거나 기존 `봤어요` 기록을 덮어쓸 수 있으며, `ottline`에는 사용자용 개별 기록 삭제가 없어 치명적인 데이터 오염으로 이어진다 → **기각**.
- **대안 2 (읽기 전용 유지 + 매번 `ottline` 새 탭 초안으로만 이동해 저장)**: 본 서비스 노출 효과는 좋으나, 추천 대화 도중 2~3편을 연달아 킵할 때마다 ChatGPT 밖으로 화면이 전환되어 대화 흐름이 끊긴다 → **강제 이동 대신 저장 후 보조 ‘더보기’ 링크로 장점을 흡수**.
- **채택안 (공식 카탈로그 매칭 + `WISHLIST` 신규 추가 전용 도구 + 저장 카드 2종 ‘더보기’ 직행 연결)**: 대화창 안에서의 1초 저장 편의성과 데이터 무결성(`CUSTOM` 차단·기존 기록 무변형), 본 서비스 상세/`함께`/타임라인 재방문 유도를 동시에 달성한다.

---

## 플랫폼별 반영

| 대상 | 변경과 소스 경로 | 검증 조건 | 상태와 근거 |
| --- | --- | --- | --- |
| **API** | `ChatGptOAuthService.java`, `PublicAiOAuthService.java`(`timeline.wishlist` 스코프 추가), `ChatGptTimelineController.java`·`PublicAiTimelineController.java`(카탈로그 검색 및 원자적 `WISHLIST` 추가 엔드포인트, `AccountWriteLock`·기등록 비침해·`V33` 동기화 발행) | 구 `1.0.3`/`1.1.0` `timeline.read` 토큰 무중단 조회·갱신, `CUSTOM` 거절, `created`/`already_wishlist`/`already_recorded` 각 0회 오염·멱등 검증, 기기 해제 즉시 `401`, `Verify API` 통과 | 기획 확정 ([#326](https://github.com/chawon/ott/issues/326)) · 본부 실행 카드 배분 대기 |
| **Web/PWA · 공용 `/mcp`** | `lib/chatgpt/{config,mcpServer,backend,copy}.ts`, `lib/ai/{paths,mcpServer,timeline,copy,approvalCopy}.ts`, `public/{chatgpt-widget-v2,ai-timeline-widget}.html`, `app/[locale]/timeline/page.tsx`(`?status=WISHLIST`), `app/[locale]/page.tsx`·`QuickLogCard.tsx`(`quick_status=WISHLIST` 초안 폴백), `/about`·`/ai/connect`·`/chatgpt` 안내 | KO/EN·라이트/다크 위젯 후보 표시·담기·Google Books 출처·2종 더보기(`ui/open-link` + 링크 폴백), `/timeline?status=WISHLIST` 진입, 구 토큰 폴백, `Verify Web` 통과 | 기획 확정 ([#326](https://github.com/chawon/ott/issues/326)) · 본부 실행 카드 배분 대기 |
| **ChatGPT용 ottline (`1.2.0`)** | `/chatgpt/mcp` 신규 도구 2종 스캔, OpenAI 포털 `About`·`Release notes`·`Reviewer instructions`·긍정/부정 테스트 사례 갱신 및 실제 대화 캡처·제출 | 운영 `main` 전체 SHA 배포 후 실제 `chatgpt.com` 대화에서 추천 → 카탈로그 매칭 → 실행 확인 담기 → 더보기 이동 및 모바일 앱 귀환 검증(심사 중 `1.1.0` 공개 유지) | `1.1.0` 공식 게시 운영 중 · `1.2.0` 기획 확정 |
| **Android** | 클라이언트 변경 없음 (`apps/android-native` — 기존 `sync/pull` 및 `2.0.11` 홈 `‘아껴둔 이야기’` 자동 연동) | AI에서 담은 `WISHLIST` 기록이 Android `sync/pull` 후 홈 `‘아껴둔 이야기’`/타임라인에 정상 표시되는지 확인 | 기존 동기화 계약으로 즉시 호환 |
| **iPhone** | 클라이언트 변경 없음 (`apps/ios-native`, `apps/apple-core` — 기존 `sync/pull` 자동 연동; 차기 릴리스 시 앱 내 소개 문구만 동기화) | AI에서 담은 `WISHLIST` 기록의 iPhone `sync/pull` 수신 및 상세 열람 확인 | 기존 동기화 계약으로 즉시 호환 |
| **iPad** | iPhone과 동일 (`apps/apple-core` 공유) | iPad `sync/pull` 수신 확인 | 기존 동기화 계약으로 즉시 호환 |
| **Windows** | 클라이언트 변경 없음 (`apps/windows-native` — 기존 `sync/pull` 자동 연동; 차기 릴리스 시 소개 문구만 동기화) | Windows `sync/pull` 수신 확인 | 기존 동기화 계약으로 즉시 호환 |
| **macOS** | 클라이언트 변경 없음 (`apps/macos-native` — 기존 `sync/pull` 자동 연동; 차기 릴리스 시 소개 문구만 동기화) | macOS `sync/pull` 수신 확인 | 기존 동기화 계약으로 즉시 호환 |
| **확장 프로그램 (Chrome·Edge·Whale)** | 해당 없음 (스트리밍 페이지 제목 캡처 보조 진입 채널) | 변경 없음 | **명시적 미지원** ([채널 전략](v2-channel-strategy.md)) |
| **토스 인앱** | 해당 없음 (별도 인앱 완결 번들) | 변경 없음 | **명시적 미지원** ([채널 전략](v2-channel-strategy.md)) |

---

## 출시와 복구

- **무중단 적용 순서 ([`AGENTS.md`](../../AGENTS.md) 필수 순서 준수)**:
  1. **1단계 — API 선배포 및 실서버 검증**: `SUPPORTED_SCOPES`에 `timeline.wishlist`를 추가하고 카탈로그 검색·`WISHLIST` 저장 API를 포함한 검증된 `main` 전체 SHA로 API를 먼저 배포한다. 기존 `1.1.0` 토큰 조회·갱신 호환과 신규 엔드포인트의 기등록 보호(`already_recorded`/`already_wishlist`)를 먼저 확인한다 *(Web이 먼저 새 스코프를 요청해 `Unsupported scope`가 발생하는 역순 배포 절대 금지)*.
  2. **2단계 — 동일 SHA Web 배포 및 공용 `/mcp`·위젯 검증**: 같은 `main` SHA로 Web을 배포해 승인 화면, `/chatgpt/mcp`·`/mcp` 도구 2종, `/timeline?status=WISHLIST`, 초안 폴백 링크를 확인한다.
  3. **3단계 — OpenAI 포털 `1.2.0` 스캔·심사 제출**: 현재 디렉터리 공개판 `1.1.0`을 내리지 않고 유지한 상태에서 `1.2.0` 패키지와 시연 캡처를 제출하고, 승인·게시(`Published`) 확인 직후 공개 소개(`/about`·`/ai/connect`·`llms.txt`·`platforms.md`)의 읽기 전용 문구를 *"`보고 싶어요·읽고 싶어요` 담기 지원(기존 기록 수정·삭제 불가)"*으로 전환한다.
- **OpenAI 심사 전용 데모 계정(`Demo-Main`) 무결성 보호**:
  - 기존 `Demo-Main`의 12건 대표 기록(`sort=history` 최상단 및 장소/상황 필터 검증용)은 모두 `DONE`/`IN_PROGRESS`이므로 `already_recorded` 비침해 규칙으로 절대 변형되지 않는다.
  - 심사 안내(`Reviewer instructions`)에는 12건 외 지정 예시 작품(예: 미기록 영화 1편·책 1권)으로 `timeline.add_wishlist`를 시험하도록 안내하며, 반복 심사 실행 시에도 `already_wishlist` 멱등 성공(`isError: false`)이 반환되어 심사 재시도가 실패하지 않는다(심사 완료 후 임시 `WISHLIST` 행 정리).
- **기존 데이터 보존 및 즉시 되돌림**:
  - DB 스키마 변경이 없고 기존 기록 수정·삭제 경로가 열리지 않으므로 기존 타임라인·수정 이력·페어링 데이터는 100% 보존된다.
  - 이상 징후 발견 시 Web MCP 도구 등록에서 `timeline.add_wishlist`만 비활성화(또는 이전 검증 Web SHA 재배포)하면 기존 `1.1.0` 읽기 전용 동작으로 즉시 복구된다.

---

## 출시 후 개선 판단

- **관찰 구간 및 제외 기준**: ChatGPT `1.2.0` 공식 게시 및 공용 `/mcp` 반영 후 **완료된 28일(KST)** 동안 운영자·QA·`Demo-Main` 심사 계정을 제외하고 집계한다(검색어 원문이나 개인 작품 제목은 분석 이벤트에 수집하지 않고 `mediaType`·`resultState`(`created`/`already_wishlist`/`already_recorded`)·귀환 UTM만 집계).
- **유지 · 개선 · 확장 판단 기준**:
  - 추천 후 `WISHLIST` 저장과 `ai_wishlist_saved` 본 서비스 귀환(`ottline에서 작품 더보기` / `아껴둔 이야기 모아보기`)이 유의미하게 발생하면, 2027년 1월 3순위 과제인 **완료 기록 보유자용 `아껴둔 작품 꺼내 보기`(`A-3`)**와 연결해 AI로 담아둔 작품의 주말 감상 완주 전환을 높인다.
  - 동명이작 재선택 비율이 높으면 `catalog.search_titles`에 감독/저자 힌트 파라미터를 보강하고, 담기 이용이 미미하거나 오등록 문의가 반복되면 위젯 포스터 확인 클릭 필수 모드로 좁히거나 초안 링크 방식으로 되돌린다.
