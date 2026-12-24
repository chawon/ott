# 외부 AI(ChatGPT · 공용 MCP) 추천 작품 ‘보고 싶어요·읽고 싶어요’ 즉시 담기 및 ottline 더보기 연결 (`#326`)

> 작성일: `2026-12-20` (KST, 본부 3차 검토 및 실행 카드 `#335`~`#338` 정합 반영) · 기준 `main`: [`3d532b9`](https://github.com/chawon/ott/commit/3d532b9) · 담당 역할: **제품 기획 담당** ([기획 이슈 #326](https://github.com/chawon/ott/issues/326))
>
> 기준 문서: [ChatGPT 1.1.0 공식 게시 #244](chatgpt-next-version-244-2026-12-19.md) · [AI 다채널 연결 #223](ai-directory-discovery-and-onboarding-2026-12-06.md) · [Claude 공식 디렉터리 제출 #242](https://github.com/chawon/ott/issues/242#issuecomment-7886101818) · [홈 상태와 ‘아껴둔 이야기’](home-record-state-2026-12-16.md) · [월간 기록 달력 #176](monthly-calendar-and-recall-2026-11-24.md) · [공통 계약](../product-contracts.md#chatgpt-app) · [문구 정합성 기준](ux-copy-and-content-alignment-2026-12-06.md) · [DESIGN.md](../../DESIGN.md)

---

## 사용자 문제와 완료 조건

- **현재 동작과 실사용 문제 (`main` `3d532b9` / 공개 `ChatGPT용 ottline 1.1.0` · 심사 중인 `Claude /mcp` 기준)**:
  - ChatGPT(`/chatgpt/mcp`)와 공용 원격 MCP(`/mcp`, Claude 등)는 단일 읽기 도구 `timeline.list_recent_logs`(`readOnlyHint: true`)로 사용자의 동기화된 영화·시리즈·책 타임라인을 조회해 안 본 작품을 추천해 준다.
  - 그러나 추천받은 작품을 당장 감상할 수 없어 **`보고 싶어요` / `읽고 싶어요`(`WISHLIST`)로 킵해 두고 싶을 때**, 대화창 안에서 바로 담아둘 수단이 없어 사용자가 직접 `ottline`을 열고 제목을 다시 검색해 저장해야 하는 끊김이 발생한다.
  - 반대로 ① 읽기 전용 연결만 원하는 사용자에게 쓰기 권한이 기본 부여되거나, ② 도구 자동 허용 상태에서 후보 조회·위젯 렌더링·대화 복원만으로 저장이 일어나거나, ③ 카카오·구글 북스 등 공급자가 다른 동일 ISBN 도서가 중복 저장되거나, ④ 공개·심사 중인 `/chatgpt/mcp`·`/mcp` 및 기존 읽기 심사 계정(`Demo-Main` 12건·정렬·건수)이 변형되어서는 안 된다.
- **변경 후 기대 동작 및 범위**:
  1. **기본 읽기 전용 유지 + 명시적 선택 동의(`기본 OFF`)한 연결에만 `timeline.wishlist` 부여**:
     - 지원 권한(`SUPPORTED_SCOPES = ["timeline.read", "timeline.wishlist"]`)과 기본 부여 권한(`DEFAULT_SCOPES = ["timeline.read"]`)을 분리한다.
     - 차기 버전 리소스(`/chatgpt/v2/mcp`) 승인 화면에서 사용자가 **`내가 확인한 추천 작품을 ‘보고 싶어요·읽고 싶어요’로 담기 허용하기` 체크박스(기본 `OFF`)**를 직접 켠 경우에만 `timeline.wishlist`를 발급한다(권한 생략·읽기만 선택·기존 `refresh_token` 갱신은 읽기 전용 유지).
  2. **사용자 담기 확인 경계 고정 (`위젯 전용 쓰기 호출 + 카드 클릭 시에만 1건` / 미확인 환경은 `ottline` 초안 최종 확인)**:
     - 검색 시 후보마다 발급되는 판본 대조 값(`editionToken`)은 **사용자가 고르기 전에 발급되므로 판본 무결성 대조용일 뿐 그 자체로 사용자 클릭 증거를 대신하지 않는다**.
     - 따라서 **위젯 전용 도구 호출(`_meta.ui.visibility: ["app"]` 등 앱 전용 노출)을 지원하는 호스트**에서는 쓰기 도구 `timeline.add_wishlist`를 **모델(LLM)이 아닌 위젯(앱)에만 노출**하고, 위젯이 처음 표시되거나 이전 대화를 다시 열어 복원될 때는 저장을 절대 호출하지 않으며(**저장 `0건`**), **오직 사용자가 해당 후보 카드에서 직접 `보고 싶어요로 담기` / `읽고 싶어요로 담기` 버튼을 눌렀을 때만** 저장 `1건`을 요청한다.
     - 위젯 전용 호출을 지원하지 않거나 사용자의 카드 선택을 확인할 수 없는 환경에서는 대화창 내 서버 저장을 수행하지 않고(**저장 `0건`**), **`ottline` 기록창 초안(`wishlistDraftUrl`)으로 연결해 사용자가 `ottline`에서 판본을 최종 확인하고 직접 저장**하도록 한다(초안에서도 내부 작품 ID가 없는 동명 영화·동명 도서는 공식 판본 식별자를 다시 확인하거나 사용자가 직접 후보를 고르게 하며, **첫 검색 결과로 자동 확정하지 않는다**).
  3. **저장 완료 카드 하단 2단 ‘더보기’ 본 서비스 직행 연결**:
     - **`ottline에서 작품 더보기` (`View title in ottline`)** → 작품 상세(`/title/{titleId}`)로 이동해 감상 시작(`보는 중`·`봤어요`), 메모·플랫폼 추가, 해당 작품의 **`함께` 공개 이야기** 열람으로 연결한다.
     - **`아껴둔 이야기 모아보기` (`See saved titles in ottline`)** → `WISHLIST` 필터가 켜진 타임라인(`/timeline?status=WISHLIST`)으로 이동해 담아둔 작품들을 한눈에 모아볼 수 있게 한다.
  4. **기존 공개·심사 주소(`/chatgpt/mcp` · `/mcp`) 읽기 전용 보존 및 읽기 심사 계정(`Demo-Main`)과 쓰기 시험 계정의 완전 분리**:
     - 공개 중인 ChatGPT `1.1.0`(`/chatgpt/mcp`)과 심사 대기 중인 Claude(`/mcp`, `#242`)는 읽기 전용 도구 1개를 그대로 유지한다.
     - 활성 기록 조회는 `WISHLIST`가 추가되면 최근 수정순(`sort="history"`) 첫 작품과 매체별 건수가 달라질 수 있으므로, **내부 검증과 외부 심사 모두 신규 담기 시험은 별도 합성 계정으로 분리**하고 기존 읽기 심사 계정(`Demo-Main`)에는 신규 담기를 실행하지 않는다.
- **동작을 확인할 시나리오와 기대 결과**:
  1. **권한 분리 및 열람·렌더링·복원 무저장**: `scope` 생략·담기 체크 해제·기존 `refresh_token` 갱신은 `timeline.read`만 부여되며, 담기 동의 및 도구 자동 허용 상태에서도 **후보 검색·위젯 최초 렌더링·이전 대화 위젯 복원·위젯 닫기 시 저장은 `0건`**이다.
  2. **신규·기존 작품 클릭 담기 및 타 기기 증분 동기화 (`V33` `sync/pull`)**:
     - 온보딩 로컬 기록 이관(`local_sync`) 완료 후 타 연결 기기(`Device B`)에서 기준 `GET /api/sync/pull`(`cursor_0`)을 먼저 확보한 뒤, 위젯 카드에서 미기록 공식 판본의 담기 버튼을 클릭하면 `watch_logs`(`status=WISHLIST`, `origin=LOG`) **`+1건`**과 `watch_log_history` 초기 스냅샷 **`+1건`**(신규 작품은 `titles +1건`, 기존 작품은 `titles +0건`)이 생성된다.
     - `Device B`의 **첫 증분 `GET /api/sync/pull?since={cursor_0}`**에서 같은 기록 ID **`1건`**(신규 작품은 작품 정보 `1건` 포함)이 전달되고(`cursor_1`), 변경 없는 **다음 정상 증분 `GET /api/sync/pull?since={cursor_1}`**에서는 **`0건`**이 반환된다.
  3. **동일 ISBN 도서 중복 차단 (`KAKAO` · 구 `NAVER` · `GOOGLE_BOOKS`)**:
     - 카카오(또는 기존 네이버)로 이미 기록한 책을 Google Books에서 같은 ISBN으로 찾으면 검색 단계부터 기존 계정의 상태를 표시(타 계정 상태 비노출 · 영문 Google Books 출처/`sourceUrl` 유지)하고, 저장 요청 시에도 작품·기록·이력 추가가 각각 **`+0건`**이다.
  4. **미확인 환경 초안 · 동명이작/동명 도서 판본 구분**:
     - 사용자 선택 확인 불가·권한 부족·만료·쓰기 중단 시 `ottline` 초안(`wishlistDraftUrl`)을 제공하며, 초안 열기·취소는 저장 **`0건`**, 내부 작품 ID가 없는 동명 영화·동명 도서는 첫 검색 결과로 자동 확정하지 않고 공식 판본 재확인 또는 사용자 직접 선택을 거친 뒤 **`기록 남기기`** 시에만 동일 기록 **`1건`**이 저장된다.
  5. **읽기 심사 계정 분리 보존 및 비상 중단 시 기발급 토큰 차단**:
     - 신규 담기 시험은 별도 합성 계정에서만 수행하고, 기존 읽기 심사 계정(`Demo-Main`)은 신규 담기 없이 12건의 값·수정일·이력 수·최근 수정순 첫 작품(`아몬드`)·매체별 4건·장소/상황 필터 불변을 전후 대조한다(계정 분리가 불가능한 환경에서는 읽기와 초안 열기 `0건`까지만 확인).
     - API 서버 쓰기 스위치(`*_WISHLIST_WRITE_ENABLED=false`) 비활성 시 이미 발급된 `timeline.wishlist` 토큰으로도 저장이 즉시 차단(`503`, 기록·이력 `+0건`)되고 읽기와 갱신은 유지된다.
- **근거 · 대상 사용자 · 성공 지표 (현재 `미측정`)**:
  - **근거**: `2026-12-19` ChatGPT용 ottline `1.1.0` 공식 게시 직후 실사용 피드백 및 [홈 ‘아껴둔 이야기’(`#304`·`#305`)](home-record-state-2026-12-16.md) · [월간 달력(`#324`)](https://github.com/chawon/ott/issues/324) 재방문 루프 연계.
  - **대상 사용자**: 차기 버전 커넥터에서 추천 작품 담기 권한을 선택 허용하거나 초안 링크로 작품을 담아 두는 한·영 사용자.
  - **성공 지표 (채널별 공식 게시 후 완료 28일 KST, 운영자·QA·심사 데모 계정 제외 · 현재 `미측정`)**:
    1. **담기 선택 동의율 및 추천 → 담기 완결률**: v2 신규 승인 계정 중 `timeline.wishlist` 선택 동의 비율, 및 `catalog.search_titles` 호출 계정 중 1건 이상 신규 `WISHLIST`를 저장한 고유 계정 비율.
    2. **본 서비스 귀환 도달률**: 저장(`utm_campaign=ai_wishlist_saved`) 및 초안(`utm_campaign=ai_wishlist_draft`) 경로로 본 서비스에 방문한 고유 계정 비율([#226](https://github.com/chawon/ott/issues/226) · [#338](https://github.com/chawon/ott/issues/338) 분리 집계).
    3. **아껴둔 이야기 후속 감상 전환**: AI 경유 `WISHLIST` 기록 중 14~28일 내 `보는 중`(`IN_PROGRESS`) 또는 `봤어요·읽었어요`(`DONE`)로 전환된 비율.
- **담당 및 실행 카드 구성 (`보통` 우선순위 · `대기`)**:
  - **기획 담당**: 제품 기획 담당 ([#326](https://github.com/chawon/ott/issues/326))
  - **관리 본부**: 변경안 병합·착수 시점·`1.2.0` 제출 및 운영 쓰기 활성화 별도 결정 (12월 21일 월간 달력 [API #323](https://github.com/chawon/ott/issues/323)·[Web #324](https://github.com/chawon/ott/issues/324) 일정 우선 유지)
  - **배정된 실행 카드 4건**: ① **[API `#335`](https://github.com/chawon/ott/issues/335)**, ② **[Web/PWA `#336`](https://github.com/chawon/ott/issues/336)**, ③ **[ChatGPT 앱 `#337`](https://github.com/chawon/ott/issues/337)**, ④ **[마케팅 `#338`](https://github.com/chawon/ott/issues/338)**

---

## 공통 목표와 플랫폼 차이

- **[기능 기준표](../feature-matrix.md) 관련 항목 및 공통 불변식**:
  - `1. 검색과 작품 선택` · `2. 기록 저장·수정·이력` · `4. 동기화·오프라인` · `7. 리포트·서가·공유·추천` · `8. 삭제·초기화` · `10. 언어·접근성·상태 안내`.
  - **불변식 1 — 읽기 전용 기본값 및 위젯 카드 클릭 기반 사용자 확인 (`Opt-in + Explicit Card Click`)**: 모든 AI 연결의 기본값은 읽기 전용(`timeline.read`)이다. 지원 환경에서는 쓰기 도구를 위젯(앱) 전용 호출로 한정해 모델의 자동 호출을 차단하고 위젯의 명시적 **담기** 버튼 클릭에서만 저장을 요청하며, 사용자 선택을 확인할 수 없는 환경은 `ottline` 초안에서 최종 확인·저장하게 한다. 확인·판본 대조용 값은 모델 응답, URL, 계측에 절대 포함하지 않는다.
  - **불변식 2 — 공식 카탈로그 판본 및 도서 ISBN 판본 통합 (`개별 삭제 없음` 안전망)**: 서버가 공식 공급자(`TMDB`, `KAKAO`, `GOOGLE_BOOKS`) 원본 메타데이터를 직접 확인한 판본만 저장하며 자유 입력(`CUSTOM`)과 첫 검색 결과 임의 자동 확정을 금지한다. 도서는 [`TitleRepository.resolveExternalTitle` / `findBookEdition`](../../apps/api/src/main/java/com/watchlog/api/repo/TitleRepository.java)으로 `NAVER`·`KAKAO`·`GOOGLE_BOOKS`의 동일 ISBN(`isbn10`/`isbn13`) 판본을 통합 대조하며, 영문 `GOOGLE_BOOKS` 출처 표기와 `sourceUrl`을 유지한다.
  - **불변식 3 — 기존 기록 절대 비침해 및 최소 쓰기 범위 고정**: 이미 활성 기록이 있는 작품(동일 ISBN 도서 판본 포함)은 상태·평점·느낌·메모·TPO·시즌/회차·감상일·`updatedAt`과 수정 이력을 일절 변경하지 않으며, 새로 생성할 수 있는 기록은 **신규 `Status.WISHLIST`(`LogOrigin.LOG`)** 뿐이다.
- **플랫폼별 지원 범위와 허용된 차이**:
  - **현재 공개·심사 주소 (`/chatgpt/mcp` ChatGPT `1.1.0` · `/mcp` Claude `#242`)**: 기존 단일 읽기 도구(`timeline.list_recent_logs`) 및 읽기 전용 권한을 그대로 유지한다.
  - **차기 버전 분리 주소 (`/chatgpt/v2/mcp` ChatGPT `1.2.0` 후보 · `#242` 완료 후 별도 판단할 `/v2/mcp`)**:
    - **위젯 전용 도구 호출 지원 호스트**: 쓰기 도구 `timeline.add_wishlist`를 위젯(앱)에만 노출(`_meta.ui.visibility: ["app"]`)하고 사용자가 확인한 카드에서 담기를 눌렀을 때만 저장 `1건`을 요청한다.
    - **위젯 전용 호출 미지원·사용자 선택 확인 불가 호스트**: 쓰기 도구를 노출·실행하지 않고 `catalog.search_titles` 응답의 `wishlistDraftUrl` 초안 링크로 `ottline`에서 판본을 확인·저장하도록 연결한다(**허용된 차이**).
  - **네이티브 4종 (`Android` · `iPhone/iPad` · `macOS` · `Windows`)**: 클라이언트 변경 없이 기존 `GET /api/sync/pull`(`V33`)로 `WISHLIST` 기록을 수신한다.
  - **브라우저 확장 · 토스 인앱**: 원격 MCP 범위 밖(**명시적 미지원**).

---

## 공통 계약

### 1. OAuth 2.1 지원 권한과 기본 권한 분리 · 명시적 선택 동의 (`DB 마이그레이션 불필요`)

- **`SUPPORTED_SCOPES`와 `DEFAULT_SCOPES` 분리 (`ChatGptOAuthService` · `PublicAiOAuthService`)**:
  - 현행 [`ChatGptOAuthService.normalizeScopes` / `splitScopes`](../../apps/api/src/main/java/com/watchlog/api/service/ChatGptOAuthService.java)를 수정해 **`DEFAULT_SCOPES = ["timeline.read"]`**(요청 `scope` 생략/공백·기존 리소스 기본값)와 **`SUPPORTED_SCOPES = ["timeline.read", "timeline.wishlist"]`**(v2 리소스에서 별도 선택 동의 시에만 허용)를 분리한다. 담기 선택 동의는 기존 `메모·장소·상황도 포함하기`(`includeContext`) 동의와도 독립 분리한다.
  - [`V23__chatgpt_oauth_authorization_codes.sql`](../../apps/api/src/main/resources/db/migration/V23__chatgpt_oauth_authorization_codes.sql)의 **`chatgpt_oauth_authorization_codes.scopes`** 및 `public_ai_refresh_tokens.scope` 컬럼(`text`)을 그대로 사용하므로 별도 DB 마이그레이션은 불필요하다.

| 요청 경로 및 사용자 선택 | 서버가 실제 부여하는 스코프 | `timeline.add_wishlist` 서버 저장 가능 여부 |
| --- | --- | --- |
| 기존 리소스(`/chatgpt/mcp`, `/mcp`) 연결 (모든 경우) | `["timeline.read"]` | **불가** (기존 읽기 전용 100% 보존) |
| v2 리소스(`/chatgpt/v2/mcp`)에서 `scope` 생략 또는 `"timeline.read"`만 요청 | `["timeline.read"]` | **불가** (`DEFAULT_SCOPES`만 부여) |
| v2 리소스에서 `"timeline.read timeline.wishlist"`를 요청했으나, 승인 화면에서 **담기 허용 체크박스를 켜지 않음(기본 `OFF`)** | `["timeline.read"]` *(서버가 읽기 전용으로 하향 발급)* | **불가** (`403 insufficient_scope` + `wishlistDraftUrl` 초안 제공) |
| v2 리소스(채널 쓰기 스위치 `ON`)에서 `"timeline.read timeline.wishlist"`를 요청하고, 사용자가 **담기 허용 체크박스를 명시적으로 `ON` 선택** | `["timeline.read", "timeline.wishlist"]` | **가능** *(단, 위젯 전용 호출 + 사용자 카드 클릭 요청 + 판본 대조 일치 시에만 저장)* |
| 기존 읽기 전용 `refresh_token` 갱신 (`grant_type=refresh_token`, 추가 스코프 요청 포함) | 기존 `grant.scope` 유지 (`["timeline.read"]`, 승격 요청 거절) | **불가** |

### 2. 사용자 담기 확인 경계 · 도서 ISBN 통합 · 원격 MCP 도구 계약 (`/chatgpt/v2/mcp`)

- **사용자 담기 확인으로 인정하는 유일 조건과 역할 분리**:
  1. **호출 주체 통제 (Web MCP 레이어 · [OpenAI / MCP Apps 도구 가시성 규격](https://developers.openai.com/plugins/reference))**:
     - 위젯 전용 호출을 지원하는 호스트에서는 `timeline.add_wishlist`의 `_meta.ui.visibility`를 `["app"]`으로 지정해 위젯에만 노출한다. 위젯은 사용자가 해당 카드의 담기 버튼을 누른 뒤에만 `tools/call`로 도구를 호출한다.
     - 위젯 초기 렌더링(`onload`), 대화 재진입·위젯 상태 복원, 필터/탭 전환, 위젯 닫기에서는 어떠한 경우에도 `timeline.add_wishlist`를 자동 호출하지 않으며(**저장 `0건`**), 오직 사용자가 특정 후보 카드의 **`보고 싶어요로 담기` / `읽고 싶어요로 담기` 버튼을 직접 클릭(`click` / `Enter`)한 경우에만** 해당 카드 1건의 저장을 요청한다.
     - 호스트가 위젯 전용 도구 가시성을 지원하지 않거나 사용자의 카드 클릭을 확인할 수 없는 경우에는 `timeline.add_wishlist`를 노출·실행하지 않고 `ottline` 초안(`wishlistDraftUrl`)으로 안내한다.
  2. **판본 대조 무결성 토큰 (`editionToken`, API 레이어)**:
     - 검색 시 후보마다 발급되는 서명 값(`editionToken`, 15분 만료 · `userId + clientId + provider + providerId + type + normalizedIsbn13` 서명)은 **사용자가 선택하기 전에 발급되므로 사용자 클릭 확인 자체를 대신하지 않으며**, 위젯 클릭 요청이 전달한 `(provider, providerId, type)`이 직전 검색에서 표시한 공식 판본과 변조 없이 일치하는지 서버에서 대조하는 무결성 검증에 사용한다.
     - 이 확인·대조용 값은 위젯 전용 비공개 `_meta`로만 전달하며 **모델 응답(`content`·`structuredContent`), 귀환 URL 쿼리, 자체 분석 이벤트 속성에 절대 넣지 않는다**.
- **공급자 식별자 통일 및 도서 ISBN 중복 방지 ([`TitleRepository.java`](../../apps/api/src/main/java/com/watchlog/api/repo/TitleRepository.java))**:
  - `provider` 허용값은 [`docs/product-contracts.md`](../product-contracts.md)와 동일한 **`"TMDB" | "KAKAO" | "GOOGLE_BOOKS"`**로 통일한다(`"CUSTOM"` 불가).
  - 검색과 저장 모두 도서(`type === "book"`)에 `TitleRepository.resolveExternalTitle` 및 `findBookEdition(isbn10, isbn13)`을 적용해 카카오·기존 네이버·Google Books의 같은 ISBN에 대해 **현재 계정의 활성 기록만** 대조한다(다른 계정의 기록·상태는 절대 노출하지 않는다). 이미 기록된 책이면 검색부터 상태를 표시하고 저장 요청 시 작품·기록·이력 추가가 모두 **`+0건`**이다.

| 구분 | 도구 1: `catalog.search_titles` (모델 + 위젯) | 도구 2: `timeline.add_wishlist` (**위젯 전용 노출 · 사용자 클릭 전용**) |
| --- | --- | --- |
| **호출 가시성 및 주석** | 모델·앱 호출 가능 · `readOnlyHint: true`, `destructiveHint: false`, `openWorldHint: false` | **위젯 전용(`_meta.ui.visibility: ["app"]`)** · `readOnlyHint: false`, `destructiveHint: false`, `openWorldHint: false` *(위젯 전용 호출 미지원 호스트에서는 미노출 → 초안 링크 사용)* |
| **필요 OAuth 스코프** | `timeline.read` | `timeline.read` + **`timeline.wishlist`** |
| **입력 스키마 (`additionalProperties: false`)** | • `query` (`string`, 필수, 1~120자)<br>• `type` (`"movie" \| "series" \| "book"`, 선택)<br>• `year` (`integer`, 선택)<br>• `limit` (`integer`, 기본 `5`, 범위 `1~8`) | • `provider` (`"TMDB" \| "KAKAO" \| "GOOGLE_BOOKS"`, 필수 — **`"CUSTOM"` 불가**)<br>• `providerId` (`string`, 필수)<br>• `type` (`"movie" \| "series" \| "book"`, 필수)<br>• `editionToken` (`string`, 필수 — 위젯 비공개 `_meta`의 해당 판본 서명값; 누락·만료·불일치 시 저장 `0건` 및 초안 안내) |
| **백엔드 엔드포인트** | `GET /api/chatgpt/catalog/search` · `GET /api/ai/catalog/search` | `POST /api/chatgpt/timeline/wishlist` · `POST /api/ai/timeline/wishlist` |
| **핵심 서버 검증 및 동작** | • `TMDB` 및 `BookSearchService`(KO `KAKAO` / EN `GOOGLE_BOOKS`, `sourceUrl` 유지) 공식 판본 조회<br>• 도서 ISBN 통합(`resolveExternalTitle` / `findBookEdition`)으로 현재 계정의 `existingStatus`, 기존 `titleId`, `wishlistDraftUrl`, 위젯 전용 `editionToken` 반환(**저장 `0건`**) | • **1) 쓰기 킬스위치**: `*_WISHLIST_WRITE_ENABLED == false` 시 즉시 `503 wishlist_write_disabled`(**저장 `0건`**)<br>• **2) 기기·스코프**: 활성 AI 기기(`401`) 및 `timeline.wishlist`(`403 insufficient_scope`) 검증<br>• **3) 위젯 클릭·판본 대조**: 위젯 전용 호출 경유 및 `editionToken` 서명·만료·판본 일치 검증(누락/확인 불가 시 `confirm_in_ottline`, 만료 시 `confirm_expired`, 불일치 시 `400 confirm_mismatch` — 모두 **저장 `0건`** 및 초안 링크 반환)<br>• **4) 원자적 저장**: `writeLock.acquire(userId)` 아래 공식 공급자 재검증·도서 ISBN 통합 조회 후 미기록 판본만 `created`(`+1 log`, `+1 history`), 기등록은 `already_wishlist`(`+0`) 또는 `already_recorded`(`+0`, 기존 상태·수정일 유지) 반환 |

- **단계·사례별 DB 증감 및 타 기기 `GET /api/sync/pull` 동기화 불변식**:
  - 로컬 기록 이관(`onboarding(mode="local_sync")`, [`PublicAiOnboardingService.java`](../../apps/api/src/main/java/com/watchlog/api/service/PublicAiOnboardingService.java))을 먼저 마치고 다른 연결 기기(`Device B`)에서 기준 `GET /api/sync/pull`(`cursor_0`)을 확보한 뒤 측정한다([`V33__sync_delivery.sql`](../../apps/api/src/main/resources/db/migration/V33__sync_delivery.sql) · [`SyncDeliveryStore.java`](../../apps/api/src/main/java/com/watchlog/api/service/SyncDeliveryStore.java) 기준).

  | 시나리오 (온보딩 완료 및 `Device B` 기준 `cursor_0` 확보 이후) | `titles` 증감 | `watch_logs` 증감 | `watch_log_history` 증감 | `Device B` 첫 증분 `pull(since=cursor_0)` → 다음 정상 증분 `pull(since=cursor_1)` |
  | --- | --- | --- | --- | --- |
  | 후보 검색·위젯 최초 렌더링·이전 대화 위젯 복원·위젯 닫기·승인 취소 | `+0건` | **`+0건`** | **`+0건`** | 기록 `0건` → `0건` |
  | 확인 누락(`confirm_in_ottline`)·만료(`confirm_expired`)·판본 불일치(`400`)·초안 열기 후 취소·권한 부족(`403`)·해제 기기(`401`)·킬스위치 `false`(`503`) | `+0건` | **`+0건`** | **`+0건`** | 기록 `0건` → `0건` |
  | **기존 카탈로그 작품(`titles` 기존재·무변경)** 카드 담기 클릭 (`created`) | **`+0건`** | **`+1건`** (`WISHLIST`) | **`+1건`** (초기 스냅샷) | 첫 증분 `pull`에서 같은 기록 ID **`1건`** → 다음 정상 증분 `pull`에서 **`0건`** |
  | **신규 카탈로그 작품(`titles` 최초 등록)** 카드 담기 클릭 (`created`) | **`+1건`** | **`+1건`** (`WISHLIST`) | **`+1건`** (초기 스냅샷) | 첫 증분 `pull`에서 작품 정보 `1건` + 같은 기록 ID **`1건`** → 다음 정상 증분 `pull`에서 **`0건`** |
  | 응답 유실 후 재시도·동시 중복 요청 (`already_wishlist`) 또는 기등록 작품·동일 ISBN 타 도서 공급자 요청 (`already_recorded`) | `+0건` | **`+0건`** | **`+0건`** | 기존 기록 상태·`updatedAt` 무변경 · 증분 `pull` **`0건`** |

### 3. 본 서비스 귀환 ‘더보기’ 링크와 `ottline` 초안의 동명 판본 확인 규칙

모든 귀환·초안 링크는 선택 언어(`ko` 루트 / `en` `/en`)를 따르며 개인 식별자·OAuth 토큰·`editionToken`을 URL에 넣지 않는다.

1. **개별 작품 더보기 (`titleDetailUrl`)**: `https://ottline.app/title/{titleId}?utm_source=mcp_widget&utm_medium=ai_connector&utm_campaign=ai_wishlist_saved`
2. **아껴둔 이야기 모아보기 (`wishlistTimelineUrl`)**: `https://ottline.app/timeline?status=WISHLIST&utm_source=mcp_widget&utm_medium=ai_connector&utm_campaign=ai_wishlist_saved` (`apps/web/app/[locale]/timeline/page.tsx` 초기 `?status=WISHLIST` 필터 적용)
3. **본 서비스 판본 확인·저장 초안 (`wishlistDraftUrl`)** — 확인 불가·권한 부족·만료·쓰기 중단 시 제공:
   - 현행 [`apps/web/app/[locale]/page.tsx`](../../apps/web/app/[locale]/page.tsx)는 `capture_title`을 검색어로, `capture_type`을 영상·책 구분에 사용하므로, 제목만 넘기면 동명 영화(출시 연도 상이)나 같은 제목의 다른 도서 판본(저자·출판사·ISBN 상이)을 구분할 수 없다.
   - 따라서 초안 링크와 Web 기록창 초안은 다음 **동명 판본 구분 규칙(`첫 검색 결과 자동 확정 금지`)**을 따른다:
     - **이미 내부 `titleId`가 있는 판본**: `/?quick=1&title_id={titleId}&quick_status=WISHLIST&utm_source=mcp_widget&utm_medium=ai_connector&utm_campaign=ai_wishlist_draft`로 해당 `titleId` 판본을 초안에 불러온다.
     - **아직 내부 `titleId`가 없는 미등록 판본**: 비민감 공개 카탈로그 식별자인 `capture_provider={TMDB|KAKAO|GOOGLE_BOOKS}`와 `capture_provider_id={providerId}`(도서 ISBN이 확인된 경우 `capture_isbn13` 보조 가능)를 `capture_title`·`capture_type`·`quick_status=WISHLIST`와 함께 전달한다. Web은 해당 공식 공급자 판본을 다시 조회해 **정확히 한 판본으로 일치 확인될 때만** 그 판본(포스터·연도·저자·출판사 표시)을 초안으로 미리 고르고, **판본을 하나로 확정할 수 없거나 공급자 식별자가 없으면 검색 후보 목록을 펼쳐 사용자가 직접 판본을 고르게 한다(첫 번째 검색 결과로 자동 확정하지 않는다)**.
     - 어느 경우든 초안 열기·취소는 저장 `0건`이며, 사용자가 판본을 확인하고 직접 **`기록 남기기`**를 눌렀을 때만 저장·동기화가 1회 실행된다(재시도 시에도 동일 기록 1건 유지).

### 4. 한·영 사용자 안내 및 확정 문구표 ([`DESIGN.md`](../../DESIGN.md) · [`#259` 상시 문구 규약](ux-copy-and-content-alignment-2026-12-06.md) 준수)

- 기존 `/chatgpt/mcp`·`/mcp` 승인 화면은 읽기 전용 안내만 표시하고, `/chatgpt/v2/mcp` 승인 화면에서만 기본 읽기 안내(`basic`) 아래에 별도 선택 동의 체크박스(기본 `OFF`)를 둔다. 공개 소개 문구는 채널별 실제 게시 확인 후에만 전환한다.

| 위치 / 상태 | 한국어 확정 문구 (해요체) | 영어 확정 문구 (`sentence case`) |
| --- | --- | --- |
| 승인 화면 기본 읽기 범위 (`basic`, 공통 유지) | `작품, 상태, 느낌, 플랫폼과 날짜를 읽을 수 있어요.` | `Titles, statuses, feelings, platforms, and dates are included.` |
| v2 승인 화면 담기 선택 동의 라벨 (`allowWishlistWrite`, **기본 `OFF`**) | `내가 확인한 추천 작품을 ‘보고 싶어요·읽고 싶어요’로 담기 허용하기` | `Allow saving confirmed titles as ‘Want to watch’ or ‘Want to read’` |
| v2 승인 화면 담기 선택 동의 보조 설명 | `켜지 않으면 읽기 전용으로만 연결돼요. 허용하더라도 카드에서 내가 직접 담기를 누른 공식 작품만 새로 추가하며, 이미 남긴 기록은 수정하거나 지우지 않아요.` | `Leave this off for a read-only connection. Even when turned on, only official titles you tap to save on a card are added for later—existing records are never edited or deleted.` |
| MCP 도구 1 제목 (`catalog.search_titles`) | `ottline 작품 카탈로그 찾기` | `Search ottline catalog` |
| MCP 도구 2 제목 (`timeline.add_wishlist`) | `아껴둔 이야기에 담아두기` | `Save to ottline for later` |
| 위젯 후보 카드 담기 주 버튼 — 영상 / 책 | `보고 싶어요로 담기` / `읽고 싶어요로 담기` | `Save as Want to watch` / `Save as Want to read` |
| 위젯 담기 처리 중 상태 | `타임라인에 담아두고 있어요…` | `Saving to your timeline…` |
| 저장 완료 안내 (`state: "created"`) — 영상 / 책 | `‘{title}’을(를) 보고 싶어요로 담아두었어요.` / `‘{title}’을(를) 읽고 싶어요로 담아두었어요.` | `Saved ‘{title}’ as Want to watch.` / `Saved ‘{title}’ as Want to read.` |
| 이미 `WISHLIST`에 있는 작품 (`state: "already_wishlist"`) | `이미 아껴둔 이야기에 담아둔 작품이에요.` | `This title is already saved for later on your timeline.` |
| 이미 감상 중·완료한 작품 (`state: "already_recorded"`) | `이미 타임라인에 ‘{status}’로 기록된 작품이에요. 기존 기록을 그대로 유지했어요.` | `Already on your timeline as ‘{status}’. Kept your existing record unchanged.` |
| 사용자 선택 확인 불가 환경 초안 안내 (`state: "confirm_in_ottline"`) | `정확한 작품 판본을 직접 확인한 뒤 저장할 수 있도록 ottline 기록 창 초안을 준비했어요.` (`ottline에서 판본 확인하고 담기`) | `Open this draft in ottline to confirm the exact edition and save it for later.` (`Confirm edition in ottline`) |
| 판본 확인 시간 만료 (`state: "confirm_expired"`) | `확인 유효 시간이 지나 저장하지 않았어요. 다시 검색하거나 아래 링크로 ottline에서 판본을 확인해 담아 주세요.` (`ottline에서 판본 확인하고 담기`) | `That confirmation expired, so nothing was saved. Search again or confirm the edition in ottline.` (`Confirm edition in ottline`) |
| 저장·확인 카드 보조 링크 1 / 2 | `ottline에서 작품 더보기` / `아껴둔 이야기 모아보기` | `View title in ottline` / `See saved titles in ottline` |
| 읽기 전용 연결(`insufficient_scope`) 안내 + 폴백 | `현재 읽기 전용으로 연결되어 있어요. 대화창에서 바로 담아두려면 다시 연결할 때 담기 허용을 켜거나, 지금 ottline 기록 창에서 판본을 확인해 담아 보세요.` (`ottline에서 판본 확인하고 담기`) | `This connection is read-only. Reconnect with saving turned on to add titles from chat, or confirm and save this draft in ottline.` (`Confirm edition in ottline`) |
| 서버 담기 일시 중단(`wishlist_write_disabled`) 안내 + 폴백 | `지금은 대화창에서 바로 담기가 잠시 꺼져 있어요. 아래 링크로 ottline 기록 창에서 판본을 확인해 담아둘 수 있어요.` (`ottline에서 판본 확인하고 담기`) | `Direct saving from chat is temporarily unavailable. Open this draft in ottline to confirm and save it instead.` (`Confirm edition in ottline`) |
| 카탈로그 검색 결과 없음 / 일시 오류 | `일치하는 작품을 찾지 못했어요. 원제나 출시 연도를 함께 알려 주세요.` / `지금은 담아두지 못했어요. 잠시 뒤 다시 시도해 주세요.` | `Couldn’t find a matching title. Try adding the original title or release year.` / `Couldn’t save this title right now. Try again in a moment.` |

### 5. 검토한 대안과 결정 근거

- **대안 1 (모델이 `timeline.add_wishlist`를 직접 호출하게 두거나 검색 시 받은 토큰만으로 사용자 클릭을 간주)**: 자동 허용 환경에서 후보 조회 직후 모델이 사용자 클릭 없이 저장할 수 있다 → **기각하고 지원 환경에서는 쓰기 도구를 위젯 전용 호출로 한정하며 미확인 환경은 `ottline` 초안으로 연결**.
- **대안 2 (`wishlistDraftUrl`에서 제목 검색어 첫 결과를 자동 선택)**: 동명 영화·다른 도서 판본이 오등록될 수 있다 → **기각하고 공식 판본 재확인 또는 사용자 직접 선택을 강제**.
- **대안 3 (기존 읽기 심사 계정 `Demo-Main`에 시험용 `WISHLIST`를 함께 추가)**: [`LogService.java`](../../apps/api/src/main/java/com/watchlog/api/service/LogService.java) · [`WatchLogRepository.java`](../../apps/api/src/main/java/com/watchlog/api/repo/WatchLogRepository.java)에서 상태를 지정하지 않으면 새로 담은 작품도 조회 대상에 포함된다. 따라서 `sort="history"`의 첫 작품(`아몬드`)과 매체별 4건 기준이 달라질 수 있다 → **기각하고 읽기 심사 계정과 쓰기 시험 합성 계정을 완전 분리**.

---

## 플랫폼별 반영

| 대상 | 변경과 소스 경로 | 검증 조건 | 상태와 근거 |
| --- | --- | --- | --- |
| **API ([#335](https://github.com/chawon/ott/issues/335))** | `ChatGptOAuthService.java`·`PublicAiOAuthService.java`(`DEFAULT_SCOPES` 분리, `includeContext`와 독립된 `timeline.wishlist` 선택 동의), `ChatGptTimelineController.java`·`PublicAiTimelineController.java`(`TMDB\|KAKAO\|GOOGLE_BOOKS` 및 `TitleRepository.resolveExternalTitle` 동일 ISBN 통합 조회, 판본 대조·중복 방지, `*_WISHLIST_WRITE_ENABLED` 기본 `false` 킬스위치) | Web·앱 담당에 요청/응답 예시 선공유, 타 계정 상태 비노출, 동일 ISBN 도서 작품·기록·이력 추가 `+0건`, 후보 열람·취소·누락·만료·불일치·해제 기기 저장 `0건`, 타 기기 첫 증분 `pull` `1건` → 다음 `0건`, 킬스위치 `false` 시 기발급 토큰 차단, `Verify API` 통과 | 실행 카드 [#335](https://github.com/chawon/ott/issues/335) 배정 (`대기`) |
| **Web/PWA ([#336](https://github.com/chawon/ott/issues/336))** | 기존 `/chatgpt/mcp`·`/mcp` 읽기 도구 1개 불변 유지 + `/chatgpt/v2/mcp` 분리, 담기 동의(기본 `OFF`), 지원 환경 위젯 전용 쓰기 호출(`_meta.ui.visibility: ["app"]`) 및 카드 클릭 시에만 요청(렌더링·복원·닫기 `0건`), 확인용 값 모델/URL/계측 비노출, 초안 동명 영화·도서 판본 재확인/직접 선택(첫 결과 자동 확정 금지), `/timeline?status=WISHLIST` | 기존 두 주소 회귀, 자동 허용 상태에서도 검색·렌더링·복원·닫기 `0건`, 초안 열기·취소 `0건` 및 명시 저장·재시도 동일 기록 `1건`, 상세·`/timeline?status=WISHLIST` 복귀, KO/EN 라이트/다크·키보드·모바일 폭·`Verify Web` 통과 | 실행 카드 [#336](https://github.com/chawon/ott/issues/336) 배정 (`대기`) |
| **ChatGPT 앱 ([#337](https://github.com/chawon/ott/issues/337))** | `/chatgpt/v2/mcp` 기반 데스크톱·휴대폰 실대화 검증, **기존 읽기 심사 계정(`Demo-Main`)과 별도 쓰기 시험 합성 계정 분리**, 한·영 심사 자료 준비 | 동의 `ON`/`OFF`·자동 허용·검색만 하기·위젯 다시 열기·판본 선택·중복·초안 취소·복귀 실기기 확인, `Demo-Main` 12건 값·수정일·이력 수·최근 수정순 첫 작품·매체별 건수·장소/상황 필터 전후 불변 대조 | 실행 카드 [#337](https://github.com/chawon/ott/issues/337) 배정 (`대기`) |
| **공용 `/mcp` (Claude `#242`)** | 심사 제출 주소 `https://ottline.app/mcp` 변경 없음(읽기 전용 도구 1개 유지) | `#242` 심사 완료 이후 별도 판단 | `#242` 심사 대기 보호 |
| **마케팅 ([#338](https://github.com/chawon/ott/issues/338))** | 기존 연결 측정([#226](https://github.com/chawon/ott/issues/226))과 구분된 저장(`ai_wishlist_saved`)·초안(`ai_wishlist_draft`) 방문 및 후속 감상 전환 측정 기준, 채널별 실제 게시 확인 후 안내 갱신 | 비PII 분리 측정 정의 및 게시 전 조기 안내 비노출 확인 | 실행 카드 [#338](https://github.com/chawon/ott/issues/338) 배정 (`대기`) |
| **네이티브 4종 · 확장 · 토스** | 네이티브 4종은 클라이언트 변경 없이 `V33` `sync/pull` 수신, 확장·토스 인앱은 **명시적 미지원** | 타 기기 증분 `pull` 수신 확인 | 기존 계약 유지 |

---

## 출시와 복구

- **채널별 기존 도구·권한 보존 및 읽기 심사 계정 분리 검증 절차**:
  1. **1단계 — API 선배포 (쓰기 스위치 기본 `false`)**: API를 먼저 배포해 기존 `1.1.0`(`/chatgpt/mcp`) 및 Claude(`#242`, `/mcp`) 읽기와 토큰 갱신이 그대로 유지되고 쓰기 스위치 기본 `false`에서 저장이 차단됨을 확인한다.
  2. **2단계 — 동일 SHA Web 배포 및 기존 주소 대조**: 같은 `main` SHA로 Web 배포 후 `/mcp`와 `/chatgpt/mcp`가 여전히 읽기 전용 도구 1개와 `timeline.read`만 노출함을 대조한다.
  3. **3단계 — 읽기 심사 계정(`Demo-Main`) 무접촉 보존 및 별도 합성 계정 쓰기 검증**:
     - 상태 미지정 AI 조회([`LogService.java`](../../apps/api/src/main/java/com/watchlog/api/service/LogService.java) · [`WatchLogRepository.java`](../../apps/api/src/main/java/com/watchlog/api/repo/WatchLogRepository.java))에는 새로 담은 작품도 포함된다. `sort="history"`는 수정일 역순이므로 기존 읽기 심사 계정(`Demo-Main`)에 `WISHLIST`를 추가하면 최근 수정순 첫 작품(`아몬드`)과 매체별 4건 기준이 달라질 수 있다.
     - 따라서 **내부 검증과 외부 심사(`Reviewer sign-in`) 모두 신규 담기 시험은 별도 합성 계정으로 완전히 분리**한다.
     - **기존 읽기 심사 계정(`Demo-Main`)**은 쓰기 시험에 절대 사용하지 않으며, 신규 담기 없이 기존 12건의 값·수정일·이력 수, 최근 수정순 첫 작품(`아몬드`), 매체별 각 4건, 장소·상황 필터(`Inside Out 2`)만 전후 대조한다. **별도 쓰기 심사 계정이 분리되기 전에는 해당 계정에서 읽기 조회와 `ottline` 초안 열기(`저장 0건`)까지만 확인**하고 서버 저장은 실행하지 않는다(공개 자료에서는 계정·연결 코드·토큰을 제외한다).
  4. **4단계 — 별도 결정 게이트**: `1.2.0` 심사 제출과 운영 쓰기 스위치 활성화는 결합 검증 및 실기기 결과를 본부가 대조한 뒤 각각 별도로 결정하며, 공개 안내는 채널별 실제 게시 확인 후에만 전환한다.
- **비상 중단(롤백) 조치 및 기발급 `timeline.wishlist` 토큰의 서버 저장 중단 확인 기준**:
  1. **서버 저장 즉시 차단 (API)**: `*_WISHLIST_WRITE_ENABLED=false` 전환 즉시 신규 `timeline.wishlist` 발급이 중단되고, **이미 발급된 유효 `timeline.wishlist` 토큰으로도 `POST /api/{chatgpt|ai}/timeline/wishlist`가 `503 wishlist_write_disabled`(`titles +0건`, `watch_logs +0건`, `watch_log_history +0건`)로 차단**되며 읽기와 갱신은 유지된다.
  2. **도구 노출 차단 (Web)**: `/chatgpt/v2/mcp`에서 `timeline.add_wishlist`를 숨기고 `wishlistDraftUrl` 초안 링크만 제공한다.

---

## 출시 후 개선 판단

- **관찰 구간 및 제외 기준**: 채널별 공식 게시 확인 시점부터 **완료된 28일(KST)** 동안 운영자·QA·심사 합성 계정을 제외하고 비PII 기준([#338](https://github.com/chawon/ott/issues/338))으로 집계한다.
- **유지 · 개선 · 확장 판단 기준**:
  - 저장·초안 귀환과 후속 감상 전환이 확인되면 2027년 1월 3순위 과제(`아껴둔 작품 꺼내 보기`) 및 `#242` 완료 후 공용 채널 확대 여부를 판단하고, 오등록 문의나 이상 징후 시 즉시 쓰기 스위치를 닫고 `ottline` 초안 확인 경로로 운영한다.
