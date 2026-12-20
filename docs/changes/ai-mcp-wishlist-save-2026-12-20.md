# 외부 AI(ChatGPT · 공용 MCP) 추천 작품 ‘보고 싶어요·읽고 싶어요’ 즉시 담기 및 ottline 더보기 연결 (`#326`)

> 작성일: `2026-12-20` (KST, 본부 검토 보완 반영) · 기준 `main`: [`41e7024`](https://github.com/chawon/ott/commit/41e7024) · 담당 역할: **제품 기획 담당** ([기획 이슈 #326](https://github.com/chawon/ott/issues/326))
>
> 기준 문서: [ChatGPT 1.1.0 공식 게시 #244](chatgpt-next-version-244-2026-12-19.md) · [AI 다채널 연결 #223](ai-directory-discovery-and-onboarding-2026-12-06.md) · [Claude 공식 디렉터리 제출 #242](https://github.com/chawon/ott/issues/242#issuecomment-7886101818) · [홈 상태와 ‘아껴둔 이야기’](home-record-state-2026-12-16.md) · [월간 기록 달력 #176](monthly-calendar-and-recall-2026-11-24.md) · [공통 계약](../product-contracts.md#chatgpt-app) · [문구 정합성 기준](ux-copy-and-content-alignment-2026-12-06.md) · [DESIGN.md](../../DESIGN.md)

---

## 사용자 문제와 완료 조건

- **현재 동작과 실사용 문제 (`main` `41e7024` / 공개 `ChatGPT용 ottline 1.1.0` · 심사 중인 `Claude /mcp` 기준)**:
  - ChatGPT(`/chatgpt/mcp`)와 공용 원격 MCP(`/mcp`, Claude 등)는 단일 읽기 도구 `timeline.list_recent_logs`(`readOnlyHint: true`)로 사용자의 동기화된 영화·시리즈·책 타임라인을 조회해 안 본 작품을 추천해 준다.
  - 그러나 추천받은 작품을 당장 감상할 수 없어 **`보고 싶어요` / `읽고 싶어요`(`WISHLIST`)로 킵해 두고 싶을 때**, 대화창 안에서 바로 담아둘 수단이 없어 사용자가 직접 `ottline`을 열고 제목을 다시 검색해 저장해야 하는 끊김이 발생한다.
  - 반대로 ① 읽기 전용 연결만 원하는 사용자에게까지 쓰기 권한이 기본 부여되면 안 되고, ② 이미 읽기 전용 단일 도구로 공개 중인 ChatGPT `1.1.0`(`/chatgpt/mcp`)과 심사 대기 중인 Claude 제출본(`/mcp`, `#242`)의 라이브 도구 목록·설명이 어긋나서도 안 되며, ③ 대화창 안에서만 저장이 끝나 본 서비스 노출·재방문 연결 고리를 놓쳐서도 안 된다.
- **변경 후 기대 동작 및 범위 (결합 설계: ‘명시적 선택 동의 기반 대화창 즉시 담기’ + ‘본 서비스 더보기 연결’ + ‘심사·공개 주소 격리’)**:
  1. **기본 읽기 전용 유지 + 명시적 선택 동의(`기본 OFF`)한 연결에만 `timeline.wishlist` 부여**:
     - 지원 권한(`SUPPORTED_SCOPES = ["timeline.read", "timeline.wishlist"]`)과 기본 부여 권한(`DEFAULT_SCOPES = ["timeline.read"]`)을 엄격히 분리한다.
     - OAuth 승인 화면에서 기본 범위는 지금과 동일하게 **읽기 전용(`timeline.read`)**이며, 차기 버전 리소스 연결에서 사용자가 **`내가 확인한 추천 작품을 ‘보고 싶어요·읽고 싶어요’로 담기 허용하기` 체크박스(기본 `OFF`)**를 직접 켠 경우에만 `timeline.wishlist` 스코프를 발급한다(권한 생략·읽기만 선택·기존 연결 `refresh_token` 갱신에는 쓰기 권한이 절대 부여되지 않는다).
  2. **공식 카탈로그 판본 확인 후 대화창 내 `WISHLIST` 전용 저장**:
     - 먼저 읽기 도구 **`catalog.search_titles`**(`timeline.read`)가 공식 카탈로그(`TMDB` · `Kakao` · `Google Books`)에서 포스터·제목·연도·저자와 내 타임라인 기등록 여부(`existingStatus`)를 확인한다.
     - 이어서 사용자가 담겠다고 명시적으로 확인한 공식 판본에 한해 **`timeline.add_wishlist`**(`readOnlyHint: false`, `destructiveHint: false`, `timeline.wishlist` 필수)가 `WISHLIST` 기록 1건과 초기 수정 이력 1건을 생성하며, 기존 `V33` 증분 동기화(`capture_sync_change`)를 통해 전 플랫폼 기기에 자동 반영된다(확인 전·취소·중복 요청 시 추가 기록 및 이력 `0건`).
  3. **저장 완료 카드 하단 2단 ‘더보기’ 본 서비스 직행 연결**:
     - 저장 완료(또는 기등록 확인) 직후 위젯 카드와 텍스트 응답에 보조 링크 2개를 함께 제공한다:
       - **`ottline에서 작품 더보기` (`View title in ottline`)** → 작품 상세(`/title/{titleId}`)로 이동해 즉시 감상 시작(`보는 중`·`봤어요`), 추천 이유 메모·플랫폼 추가, 해당 작품의 **`함께` 공개 이야기** 열람으로 연결한다.
       - **`아껴둔 이야기 모아보기` (`See saved titles in ottline`)** → `WISHLIST` 필터가 켜진 타임라인(`/timeline?status=WISHLIST`)으로 이동해 대화 중 여러 편을 킵한 뒤 `ottline`에서 한눈에 모아볼 수 있게 한다.
  4. **기존 공개·심사 주소(`/chatgpt/mcp` · `/mcp`) 읽기 전용 보존 및 차기 버전 경로(`/chatgpt/v2/mcp` · `/v2/mcp`) 격리**:
     - 현재 공개 중인 ChatGPT `1.1.0`(`/chatgpt/mcp`)과 Anthropic 심사 대기 중인 Claude(`/mcp`, `#242`)는 **기존 읽기 전용 도구 1개(`timeline.list_recent_logs`)와 읽기 전용 권한을 그대로 유지**하고, 차기 버전 검증 및 심사는 버전 분리 경로(`/chatgpt/v2/mcp`, `#242` 완료 후 `/v2/mcp`)에서 독립 진행한다.
     - 읽기 전용(`timeline.read` 단독)으로 연결한 사용자가 담기를 요청할 경우 재연결(선택 동의) 안내와 함께 해당 작품이 `보고 싶어요`로 미리 선택된 **`ottline에서 바로 담기` 초안 링크(`wishlistDraftUrl`)**를 반환한다.
- **동작을 확인할 시나리오와 기대 결과**:
  1. **권한 분리 및 읽기 전용 선택 보존**: ① `scope` 파라미터 생략 요청, ② 승인 화면에서 담기 체크박스를 켜지 않고(기본 `OFF`) 승인한 요청, ③ 기존 `1.0.3`·`1.1.0` 및 읽기 전용 `refresh_token` 갱신 요청은 모두 `timeline.read`만 부여되고 `timeline.add_wishlist` 호출이 `403 insufficient_scope`(기록 `+0건`, 이력 `+0건`)로 거절된다.
  2. **신규 영화·시리즈·책 담기**: 담기 허용에 동의한 연결에서 미기록 공식 판본(`TMDB`, `Kakao`, `Google Books`)을 확인해 담으면 `watch_logs`(`status=WISHLIST`, `origin=LOG`) **`+1건`**과 `watch_log_history` 초기 스냅샷 **`+1건`**이 생성되고 타 연결 기기 `GET /api/sync/pull`에 즉시 전달된다.
  3. **후보 확인 전 · 취소 · 중복 요청 무오염**:
     - 승인 취소, 카탈로그 검색만 수행 후 미선택·취소, 초안 링크 진입 후 `기록 남기기` 전 닫기 시 `watch_logs` **`+0건`**, `watch_log_history` **`+0건`**.
     - 이미 `WISHLIST`인 작품에 재요청 또는 동시 중복 요청 시 `AccountWriteLock` 직렬화 아래 `already_wishlist` 멱등 성공을 반환하며 추가 `watch_logs` **`+0건`**, 추가 `watch_log_history` **`+0건`**.
     - 이미 `DONE` 또는 `IN_PROGRESS`로 기록된 작품에 요청 시 `already_recorded`를 반환하며 기존 상태·평점·느낌·메모·TPO·시즌/회차 변경 **`0회`**, 추가 `watch_logs` **`+0건`**, 추가 `watch_log_history` **`+0건`**.
  4. **자유 문자열(`CUSTOM`) 및 임의 상태 쓰기 거절**: 카탈로그에 없는 제목(`provider="CUSTOM"` 등)이나 `DONE`·`rating`·`note` 입력은 스키마·서버 검증에서 모두 거절(`400`, 기록 `+0건`·이력 `+0건`)된다.
  5. **기존 채널 무영향 및 비상 중단 시 기발급 토큰 서버 차단**:
     - `/mcp`와 `/chatgpt/mcp`의 `tools/list`는 변함없이 읽기 전용 도구 1개만 반환한다.
     - 비상 중단 시 Web 도구 은닉과 함께 API 서버 쓰기 스위치(`*_WISHLIST_WRITE_ENABLED=false`)를 끄면, **이미 `timeline.wishlist` 권한으로 발급된 유효 토큰으로 직접 호출해도 `503 wishlist_write_disabled`(기록 `+0건`, 이력 `+0건`)로 서버 저장이 즉시 중단**되며 `timeline.list_recent_logs` 읽기는 정상 유지된다.
- **근거 · 대상 사용자 · 성공 지표 (현재 `미측정`)**:
  - **근거**: `2026-12-19` ChatGPT용 ottline `1.1.0` 공식 게시 직후 실사용 피드백 및 [홈 ‘아껴둔 이야기’(`#304`·`#305`)](home-record-state-2026-12-16.md) · [월간 달력(`#324`)](https://github.com/chawon/ott/issues/324) 재방문 루프 연계.
  - **대상 사용자**: 차기 버전 커넥터에서 추천 작품 담기 권한을 선택 허용하거나 초안 링크로 작품을 담아 두는 한·영 사용자.
  - **성공 지표 (채널별 공식 게시 후 완료 28일 KST, 운영자·QA·심사 데모 계정 제외 · 현재 `미측정`)**:
    1. **담기 선택 동의율 및 추천 → 담기 완결률**: v2 신규 승인 계정 중 `timeline.wishlist` 선택 동의 비율, 및 `catalog.search_titles` 호출 계정(분모) 중 1건 이상 신규 `WISHLIST`를 저장한 고유 계정 비율(분자).
    2. **본 서비스 귀환 도달률**: AI 경유 `WISHLIST` 저장 계정(분모) 중 `utm_campaign=ai_wishlist_saved`(`ottline에서 작품 더보기` 또는 `아껴둔 이야기 모아보기`)로 본 서비스에 진입한 고유 계정 비율(분자, [#226](https://github.com/chawon/ott/issues/226) 연계).
    3. **아껴둔 이야기 후속 감상 전환**: AI 경유로 생성된 `WISHLIST` 기록 중 14~28일 내 `보는 중`(`IN_PROGRESS`) 또는 `봤어요·읽었어요`(`DONE`)로 상태가 갱신된 비율.
- **담당 및 실행 카드 구성**:
  - **기획 담당**: 제품 기획 담당 ([#326](https://github.com/chawon/ott/issues/326))
  - **관리 본부**: 채널별 착수 시점·실행 카드 배분 및 차기 버전 제출 게이트 조율 (현재 기획 검증 단계)
  - **플랫폼별 실행 카드 (본부 배분 예정)**: ① **공통 API** (`DEFAULT_SCOPES`/`SUPPORTED_SCOPES` 분리·선택 동의 스코프 발급·카탈로그 검색·원자적 `WISHLIST` 추가·서버 쓰기 킬스위치), ② **Web/PWA** (기존 `/mcp`·`/chatgpt/mcp` 읽기 전용 유지 + `/chatgpt/v2/mcp`·향후 `/v2/mcp` 분리 라우트·승인 체크박스·위젯·`/timeline?status=WISHLIST`·초안 폴백), ③ **ChatGPT 앱 / 공용 채널** (`/chatgpt/v2/mcp` 기반 차기 버전 실대화 검증·제출; Claude는 `#242` 심사 완료 후 별도 판단), ④ **마케팅** (`#226` 연계 게시 시점 이후 안내 전환 및 귀환 측정)

---

## 공통 목표와 플랫폼 차이

- **[기능 기준표](../feature-matrix.md) 관련 항목 및 공통 불변식**:
  - `1. 검색과 작품 선택` · `2. 기록 저장·수정·이력` · `4. 동기화·오프라인` · `7. 리포트·서가·공유·추천` · `8. 삭제·초기화` · `10. 언어·접근성·상태 안내`.
  - **불변식 1 — 읽기 전용 기본값 보존 (`Opt-in Write Only`)**: 모든 AI 연결의 기본값은 읽기 전용(`timeline.read`)이다. 사용자가 승인 화면에서 담기 허용을 직접 선택하지 않으면 쓰기 권한이 발급되지 않는다.
  - **불변식 2 — 공식 카탈로그 판본 및 사용자 확인 필수 (`개별 삭제 없음` 안전망)**: `ottline`은 사용자용 개별 기록 삭제를 제공하지 않으므로, 서버가 공식 공급자(`TMDB`, `KAKAO_BOOK`, `GOOGLE_BOOKS`) 원본 메타데이터를 직접 확인하고 사용자가 특정 판본을 담겠다고 확인한 경우에만 저장한다. 자유 입력(`CUSTOM`)은 허용하지 않으며, 영어 도서(`GOOGLE_BOOKS`)에는 Google Books 출처 표기와 원문 링크(`sourceUrl`)를 유지한다.
  - **불변식 3 — 기존 기록 절대 비침해 및 최소 쓰기 범위 고정**: 동일 사용자·작품(`(user_id, title_id)`, `deleted_at IS NULL`)에 이미 활성 기록이 있으면 상태·평점·느낌·메모·TPO·시즌/회차·감상일과 수정 이력을 일절 변경하지 않는다. 외부 AI 도구가 새로 만들 수 있는 기록은 오직 **신규 `Status.WISHLIST`(`LogOrigin.LOG`, 느낌·메모·TPO·시즌 미지정)** 뿐이다.
- **플랫폼별 지원 범위와 허용된 차이**:
  - **현재 공개·심사 주소 (`/chatgpt/mcp` ChatGPT `1.1.0` · `/mcp` Claude `#242`)**: 기존 단일 읽기 도구(`timeline.list_recent_logs`) 및 읽기 전용 권한을 그대로 유지한다.
  - **차기 버전 분리 주소 (`/chatgpt/v2/mcp` ChatGPT `1.2.0` 후보 · 향후 `/v2/mcp`)**: 선택 동의 기반 `timeline.wishlist` 스코프, 2단계 카탈로그 확인 + `WISHLIST` 담기, 2종 더보기 링크 계약을 제공한다.
  - **네이티브 4종 (`Android` · `iPhone/iPad` · `macOS` · `Windows`)**: 클라이언트 변경 없이 기존 `GET /api/sync/pull`(`V33` `sync_deliveries`)을 통해 AI에서 담아둔 `WISHLIST` 기록을 그대로 수신한다.
  - **브라우저 확장 · 토스 인앱**: 원격 MCP 범위 밖(**명시적 미지원**).

---

## 공통 계약

### 1. OAuth 2.1 지원 권한과 기본 권한 분리 · 명시적 선택 동의 (`DB 마이그레이션 불필요`)

- **`SUPPORTED_SCOPES`와 `DEFAULT_SCOPES` 분리 (`ChatGptOAuthService` · `PublicAiOAuthService`)**:
  - 현행 [`ChatGptOAuthService.normalizeScopes` / `splitScopes`](../../apps/api/src/main/java/com/watchlog/api/service/ChatGptOAuthService.java)는 요청 `scope`가 비어 있을 때 `SUPPORTED_SCOPES` 전체를 반환한다. 이를 다음과 같이 분리한다:
    - **`DEFAULT_SCOPES = ["timeline.read"]`** (요청 `scope`가 `null`/빈 문자열이거나 읽기 전용 리소스일 때 부여되는 기본 범위)
    - **`SUPPORTED_SCOPES = ["timeline.read", "timeline.wishlist"]`** (v2 리소스에서 클라이언트가 요청하고 사용자가 승인 화면에서 명시적으로 동의했을 때만 허용되는 최대 지원 범위)
  - 실제 DB 스키마 [`V23__chatgpt_oauth_authorization_codes.sql`](../../apps/api/src/main/resources/db/migration/V23__chatgpt_oauth_authorization_codes.sql)의 **`chatgpt_oauth_authorization_codes.scopes`** 및 `public_ai_refresh_tokens.scope` 컬럼이 모두 공백 구분 `text` 타입이므로 **별도 Flyway DB 마이그레이션은 필요하지 않다.**
- **승인 요청·갱신 케이스별 실제 부여 권한 계약**:

  | 요청 경로 및 사용자 선택 | 서버가 실제 부여하는 스코프 | `timeline.add_wishlist` 쓰기 가능 여부 |
  | --- | --- | --- |
  | 기존 리소스(`/chatgpt/mcp`, `/mcp`) 연결 (모든 경우) | `["timeline.read"]` | **불가** (기존 읽기 전용 100% 보존) |
  | v2 리소스(`/chatgpt/v2/mcp`, 향후 `/v2/mcp`)에서 클라이언트가 `scope`를 생략하거나 `"timeline.read"`만 요청 | `["timeline.read"]` | **불가** (`DEFAULT_SCOPES`만 부여) |
  | v2 리소스에서 클라이언트가 `"timeline.read timeline.wishlist"`를 요청했으나, 사용자가 승인 화면에서 **담기 허용 체크박스를 켜지 않음(기본 `OFF`)** | `["timeline.read"]` *(서버가 읽기 전용으로 하향 발급)* | **불가** (`403 insufficient_scope` + `wishlistDraftUrl` 초안 링크 반환) |
  | v2 리소스(해당 채널 쓰기 스위치 `ON`)에서 클라이언트가 `"timeline.read timeline.wishlist"`를 요청하고, 사용자가 **담기 허용 체크박스를 명시적으로 `ON` 선택**(`decision`의 `allow_wishlist_write = true`, `Reviewer sign-in` 동일 적용) | `["timeline.read", "timeline.wishlist"]` | **가능** (단, 공식 판본 사용자 확인 후 신규 `WISHLIST` 추가만 허용) |
  | 기존 읽기 전용 `refresh_token` 갱신 (`grant_type=refresh_token`, 갱신 요청에 `timeline.wishlist`를 추가 요청하는 경우 포함) | 기존 `grant.scope` 유지 (`["timeline.read"]`, 권한 승격 요청은 `invalid_scope` 거절) | **불가** (재승인 없이 쓰기 권한 자동 생성 금지) |

- **요청·취소·중복 단계별 기록(`watch_logs`) 및 수정 이력(`watch_log_history`) 증감 불변식**:

  | 시나리오 | `watch_logs` 증감 | `watch_log_history` 증감 | 기존 기록·이력 변형 |
  | --- | --- | --- | --- |
  | OAuth 승인 화면 취소(`연결 안 하기`) 또는 승인 완료 직후 | **`+0건`** | **`+0건`** | `0회` |
  | `catalog.search_titles` 검색 호출 또는 동명이작 후보 제시 후 사용자가 담기를 확인하지 않음·취소함 | **`+0건`** | **`+0건`** | `0회` |
  | `timeline.read` 단독 토큰으로 `timeline.add_wishlist` 호출(`403 insufficient_scope`) 또는 `wishlistDraftUrl` 기록창을 열었다가 `기록 남기기` 전 닫음 | **`+0건`** | **`+0건`** | `0회` |
  | 담기 동의 토큰으로 미기록 공식 카탈로그 판본을 사용자가 확인해 `timeline.add_wishlist` 최초 실행 (`state: "created"`) | **`+1건`** (`Status.WISHLIST`, `LogOrigin.LOG`) | **`+1건`** (초기 생성 스냅샷) | 기존 타 기록 `0회` (`V33` `sync_deliveries` `+1건`) |
  | 이미 `WISHLIST`로 담긴 동일 작품에 재호출 또는 동시 중복 호출 (`AccountWriteLock` 직렬화 → `state: "already_wishlist"`) | **`+0건`** | **`+0건`** | `0회` (멱등 반환) |
  | 이미 `DONE` 또는 `IN_PROGRESS`로 기록된 작품에 호출 (`state: "already_recorded"`) | **`+0건`** | **`+0건`** | `0회` (상태·느낌·메모·TPO·시즌/회차 보존) |
  | 비허용 `provider="CUSTOM"`·미존재 `providerId`(`400`/`404`), 기기 해제(`401`), 또는 서버 쓰기 킬스위치 비활성(`503 wishlist_write_disabled`) | **`+0건`** | **`+0건`** | `0회` |

### 2. 원격 MCP 도구 및 백엔드 API 계약 (`/chatgpt/v2/mcp` · 향후 `/v2/mcp`)

v2 리소스 엔드포인트는 기존 `timeline.list_recent_logs`(`timeline.read`)에 아래 두 도구를 추가한다(기존 `/chatgpt/mcp`와 `/mcp`에는 추가하지 않는다).

| 구분 | 도구 1: `catalog.search_titles` (공식 판본 검색) | 도구 2: `timeline.add_wishlist` (`보고 싶어요·읽고 싶어요` 담기) |
| --- | --- | --- |
| **MCP 주석 (`annotations`)** | `readOnlyHint: true`, `destructiveHint: false`, `openWorldHint: false` | `readOnlyHint: false`, `destructiveHint: false`, `openWorldHint: false` |
| **필요 OAuth 스코프** | `timeline.read` | `timeline.read` + **`timeline.wishlist`** |
| **입력 스키마 (`additionalProperties: false`)** | • `query` (`string`, 필수, 1~120자)<br>• `type` (`"movie" \| "series" \| "book"`, 선택)<br>• `year` (`integer`, 선택, 동명이작 구분 보조)<br>• `limit` (`integer`, 기본 `5`, 범위 `1~8`) | • `provider` (`"TMDB" \| "KAKAO_BOOK" \| "GOOGLE_BOOKS"`, 필수 — **`"CUSTOM"` 불가**)<br>• `providerId` (`string`, 필수, 비어 있지 않은 공급자 원본 ID)<br>• `type` (`"movie" \| "series" \| "book"`, 필수) |
| **백엔드 엔드포인트** | `GET /api/chatgpt/catalog/search` · `GET /api/ai/catalog/search` | `POST /api/chatgpt/timeline/wishlist` · `POST /api/ai/timeline/wishlist` |
| **핵심 서버 검증 및 동작** | • `Accept-Language`(한/영) 기준 `TMDB` 영상 및 `BookSearchService`(KO `Kakao` / EN `Google Books`, `google_books_v1` 출처·`sourceUrl` 포함) 검색<br>• 현재 계정의 활성 `watch_logs`(`deleted_at IS NULL`)와 `(provider, provider_id)`를 대조해 각 후보마다 **`existingStatus`(`null \| "DONE" \| "IN_PROGRESS" \| "WISHLIST"`)**와 보유 `titleId` 반환(쓰기 `0회`) | • **최우선 게이트**: 채널별 서버 쓰기 스위치(`CHATGPT_WISHLIST_WRITE_ENABLED` / `PUBLIC_AI_WISHLIST_WRITE_ENABLED`)가 `false`이면 토큰 스코프와 무관하게 즉시 **`503 wishlist_write_disabled`** 반환(쓰기 `0회`)<br>• 활성 AI 기기 검증(`401`) 및 토큰의 `timeline.wishlist` 스코프 보유 검증(`403 insufficient_scope`) 후 **`writeLock.acquire(userId)`** 획득<br>• 서버가 공식 공급자에서 메타데이터를 직접 재검증·`titleService` `upsert`(미존재 ID는 `404 title_not_found`)<br>• 동일 `(user_id, title_id)` 활성 기록 확인 후 `created`(`+1 log`, `+1 history`) / `already_wishlist`(`+0`) / `already_recorded`(`+0`) 분기 반환 |

- **사용자 판본 확인 및 도구 호출 규칙**:
  - LLM이 추측한 ID로 `timeline.add_wishlist`를 바로 호출하지 않고 **반드시 먼저 `catalog.search_titles`로 공식 판본(제목·연도·매체·저자·표지·기등록 상태)을 조회**한다.
  - 동명이작·여러 판본이 있거나 사용자가 아직 특정 판본 담기를 확정하지 않았을 때는 후보를 먼저 보여 주고, 사용자가 담겠다고 확인한 단일 판본에 한해(호스트의 쓰기 도구 실행 확인 또는 위젯의 담기 버튼 클릭을 거쳐) `timeline.add_wishlist`를 실행한다.

### 3. 본 서비스 노출·귀환 ‘더보기’ 링크 3종 및 Web 라우트 계약

모든 귀환 링크는 선택 언어(`ko` 기본 루트 / `en` `/en` 접두어)를 따르며 개인 식별자나 토큰을 쿼리에 포함하지 않는다.

1. **개별 작품 더보기 (`titleDetailUrl`)** — `created` · `already_wishlist` · `already_recorded` 공통 반환:
   - 경로: `https://ottline.app/title/{titleId}?utm_source=mcp_widget&utm_medium=ai_connector&utm_campaign=ai_wishlist_saved` (영문 `/en/title/{titleId}?...`)
   - 역할: 방금 담은 작품의 상세 화면을 열어 지금 바로 감상 시작(`보는 중`·`봤어요`), 추천 맥락 메모·감상 플랫폼 추가, 해당 작품의 **`함께` 공개 댓글·반응** 열람으로 이어 준다.
2. **아껴둔 이야기 모아보기 (`wishlistTimelineUrl`)** — `created` · `already_wishlist` 반환:
   - 경로: `https://ottline.app/timeline?status=WISHLIST&utm_source=mcp_widget&utm_medium=ai_connector&utm_campaign=ai_wishlist_saved` (영문 `/en/timeline?status=WISHLIST&...`)
   - **Web 라우트 보강 (`apps/web/app/[locale]/timeline/page.tsx`)**: 초기 URL 쿼리에 유효한 `status`(`WISHLIST` · `IN_PROGRESS` · `DONE`)가 전달되면 `contentType === "ALL"` 상태에서도 해당 상태 필터를 초기 적용해 영상·책 `보고 싶어요·읽고 싶어요` 목록을 한눈에 보여 준다.
3. **읽기 전용 연결·비활성 상태 초안 열기 폴백 (`wishlistDraftUrl`)** — `insufficient_scope` 또는 `wishlist_write_disabled` 시 함께 반환:
   - 경로: `https://ottline.app/?quick=1&capture_title={encodedTitle}&capture_type={video|book}&quick_status=WISHLIST&utm_source=mcp_widget&utm_medium=ai_connector&utm_campaign=ai_wishlist_draft` (영문 `/en/?...`)
   - **Web 초안 보강 (`apps/web/app/[locale]/page.tsx` · `QuickLogCard.tsx`)**: `quick_status=WISHLIST`가 전달되면 기록창 초안의 초기 상태를 `WISHLIST`로 미리 선택해 두되, 실제 저장은 사용자가 **`기록 남기기`**를 눌렀을 때만 수행한다([`DESIGN.md`](../../DESIGN.md) 초안 원칙 준수).

### 4. 한·영 사용자 안내 및 확정 문구표 ([`DESIGN.md`](../../DESIGN.md) · [`#259` 상시 문구 규약](ux-copy-and-content-alignment-2026-12-06.md) 준수)

- **실제 승인 범위와의 1:1 정합 원칙**:
  - 기존 리소스(`/chatgpt/mcp`, `/mcp`) 승인 화면은 현행 읽기 전용 안내(`basic`)만 표시하고 담기 체크박스를 노출하지 않는다.
  - v2 리소스(`/chatgpt/v2/mcp`, 향후 `/v2/mcp`) 승인 화면에서도 **기본 권한 안내(`basic`)는 읽기 전용 문구를 그대로 유지**하고, 담기 권한은 `메모·장소·상황도 포함하기`(기본 `OFF`)와 동일한 **별도 선택 동의 체크박스(기본 `OFF`)**로 분리해 사용자가 허용 여부를 직접 고르게 한다.
  - 공개 안내(`/about` · `/chatgpt` · `/ai/connect` · `llms.txt` · `docs/platforms.md`)는 **각 채널의 차기 버전이 실제 디렉터리에 승인·게시된 것을 확인하기 전까지 현행 ‘읽기 전용’ 안내를 유지**하며, 게시가 완료된 채널에 한해서만 *"선택 동의 시 추천 작품을 ‘보고 싶어요·읽고 싶어요’로 담기 지원(기본 읽기 전용 · 기존 기록 수정/삭제 없음)"*으로 갱신한다.
- **시각 원칙**: 라이트(`#F8F6F2`·`#FFFFFF`·`#0F0F0F`) / 다크(`#15120F`·`#211C18`·`#FFF8EF`) 토큰을 유지하고, 오렌지(`#FF9933`)는 최종 확정 행동 버튼에만 제한적으로 사용한다. 저장 완료 후 나타나는 두 ‘더보기’ 링크는 중립 보조 버튼/링크로 배치한다.

| 위치 / 상태 | 한국어 확정 문구 (해요체) | 영어 확정 문구 (`sentence case`) |
| --- | --- | --- |
| 승인 화면 기본 읽기 범위 (`basic`, 전 버전 공통 유지) | `작품, 상태, 느낌, 플랫폼과 날짜를 읽을 수 있어요.` | `Titles, statuses, feelings, platforms, and dates are included.` |
| v2 승인 화면 선택 동의 체크박스 라벨 (`allowWishlistWrite`, **기본 `OFF`**) | `내가 확인한 추천 작품을 ‘보고 싶어요·읽고 싶어요’로 담기 허용하기` | `Allow saving confirmed titles as ‘Want to watch’ or ‘Want to read’` |
| v2 승인 화면 선택 동의 보조 설명 | `켜지 않으면 읽기 전용으로만 연결돼요. 허용하더라도 내가 담겠다고 확인한 공식 작품만 새로 추가하며, 이미 남긴 기록은 수정하거나 지우지 않아요.` | `Leave this off for a read-only connection. Even when turned on, only official titles you confirm are added for later—existing records are never edited or deleted.` |
| MCP 도구 1 제목 (`catalog.search_titles`) | `ottline 작품 카탈로그 찾기` | `Search ottline catalog` |
| MCP 도구 2 제목 (`timeline.add_wishlist`) | `아껴둔 이야기에 담아두기` | `Save to ottline for later` |
| 위젯 후보 카드 담기 주 버튼 — 영상 / 책 | `보고 싶어요로 담기` / `읽고 싶어요로 담기` | `Save as Want to watch` / `Save as Want to read` |
| 위젯 담기 처리 중 상태 | `타임라인에 담아두고 있어요…` | `Saving to your timeline…` |
| 저장 완료 안내 (`state: "created"`) — 영상 / 책 | `‘{title}’을(를) 보고 싶어요로 담아두었어요.` / `‘{title}’을(를) 읽고 싶어요로 담아두었어요.` | `Saved ‘{title}’ as Want to watch.` / `Saved ‘{title}’ as Want to read.` |
| 이미 `WISHLIST`에 있는 작품 (`state: "already_wishlist"`) | `이미 아껴둔 이야기에 담아둔 작품이에요.` | `This title is already saved for later on your timeline.` |
| 이미 감상 중·완료한 작품 (`state: "already_recorded"`) | `이미 타임라인에 ‘{status}’로 기록된 작품이에요. 기존 기록을 그대로 유지했어요.` | `Already on your timeline as ‘{status}’. Kept your existing record unchanged.` |
| 저장·확인 카드 보조 링크 1 (개별 작품 더보기) | `ottline에서 작품 더보기` | `View title in ottline` |
| 저장·확인 카드 보조 링크 2 (목록 모아보기) | `아껴둔 이야기 모아보기` | `See saved titles in ottline` |
| 읽기 전용 연결(`insufficient_scope`) 호출 시 안내 + 폴백 | `현재 읽기 전용으로 연결되어 있어요. 대화창에서 바로 담아두려면 다시 연결할 때 담기 허용을 켜거나, 지금 바로 ottline 기록 창에서 담아 보세요.` (`ottline에서 바로 담기`) | `This connection is read-only. Reconnect with saving turned on to add titles from chat, or open this draft in ottline right now.` (`Open draft in ottline`) |
| 서버 담기 일시 중단(`wishlist_write_disabled`) 안내 + 폴백 | `지금은 대화창에서 바로 담기가 잠시 꺼져 있어요. 아래 링크로 ottline 기록 창에서 바로 담아둘 수 있어요.` (`ottline에서 바로 담기`) | `Direct saving from chat is temporarily unavailable. Open this draft to save it in ottline instead.` (`Open draft in ottline`) |
| 카탈로그 검색 결과 없음 / 일시 오류 | `일치하는 작품을 찾지 못했어요. 원제나 출시 연도를 함께 알려 주세요.` / `지금은 담아두지 못했어요. 잠시 뒤 다시 시도해 주세요.` | `Couldn’t find a matching title. Try adding the original title or release year.` / `Couldn’t save this title right now. Try again in a moment.` |

### 5. 검토한 대안과 결정 근거

- **대안 1 (신규 연결에 `timeline.wishlist`를 기본 포함해 발급)**: 사용자가 추가 체크 없이 바로 담기를 쓸 수 있으나, 읽기만 원하는 사용자의 선택권이 사라지고 빈 `scope` 요청까지 쓰기 토큰으로 격상될 위험이 있다 → **기각하고 `기본 OFF` 명시적 선택 동의로 분리**.
- **대안 2 (기존 `/chatgpt/mcp` 및 `/mcp` 주소에 쓰기 도구를 즉시 추가)**: 현재 읽기 전용 1개 도구로 공개 중인 ChatGPT `1.1.0` 및 Anthropic 심사 대기 중인 Claude 제출본(`#242`)의 제출 설명·캡처와 실제 서버 `tools/list`가 달라져 심사 반려 및 안내 불일치를 초래한다 → **기각하고 `/chatgpt/v2/mcp`(및 향후 `/v2/mcp`) 버전 분리 경로로 격리**.
- **채택안 (버전 분리 엔드포인트 + `기본 OFF` 담기 선택 동의 + 공식 카탈로그 판본 확인 후 `WISHLIST` 전용 추가 + 2종 ‘더보기’ 연결 + API 서버 쓰기 킬스위치)**: 기존 심사·공개 연결의 100% 무풍 보존, 읽기 전용 사용자 선택권 보장, 대화창 내 담기 편의성과 본 서비스 재방문 유도를 모두 충족한다.

---

## 플랫폼별 반영

| 대상 | 변경과 소스 경로 | 검증 조건 | 상태와 근거 |
| --- | --- | --- | --- |
| **API** | `ChatGptOAuthService.java`, `PublicAiOAuthService.java`(`DEFAULT_SCOPES = ["timeline.read"]`와 `SUPPORTED_SCOPES` 분리, `chatgpt_oauth_authorization_codes.scopes` 선택 동의 저장, `refresh_token` 권한 승격 차단), `ChatGptTimelineController.java`·`PublicAiTimelineController.java`(카탈로그 검색, `AccountWriteLock` 기반 원자적 `WISHLIST` 추가, 채널별 `*_WISHLIST_WRITE_ENABLED` 서버 쓰기 킬스위치) | `scope` 생략·체크 해제·`refresh_token` 갱신 시 `timeline.read`만 발급, 취소·검색·중복·기등록 시 기록/이력 `+0건`, 신규 확인 저장만 `+1/+1건`, 킬스위치 `false`일 때 **기발급 `timeline.wishlist` 토큰도 `503` + 기록/이력 `+0건`** 및 읽기 `200` 유지, `Verify API` 통과 | 기획 보완 제출 ([#326](https://github.com/chawon/ott/issues/326)) · 본부 검토 중 |
| **Web/PWA · 원격 MCP** | 기존 `/chatgpt/mcp`·`/mcp` 읽기 전용 1개 도구 불변 유지 + 신규 `/chatgpt/v2/mcp`(및 `/.well-known/oauth-protected-resource/chatgpt/v2/mcp`, 향후 `/v2/mcp`) 라우트 분리, v2 승인 화면 `allowWishlistWrite`(기본 `OFF`) 체크박스, 위젯 후보·담기·2종 더보기, `app/[locale]/timeline/page.tsx`(`?status=WISHLIST`), `QuickLogCard.tsx`(`quick_status=WISHLIST` 초안 폴백) | `/mcp` 및 `/chatgpt/mcp` `tools/list`가 기존 1개 읽기 도구와 100% 동일한지 회귀 검증 + `/chatgpt/v2/mcp` KO/EN·라이트/다크 승인·담기·초안 폴백·`/timeline?status=WISHLIST` 검증, `Verify Web` 통과 | 기획 보완 제출 ([#326](https://github.com/chawon/ott/issues/326)) · 본부 검토 중 |
| **ChatGPT용 ottline (`1.2.0` 후보)** | OpenAI 포털 차기 버전 패키지 `mcp.json`을 분리 주소 `https://ottline.app/chatgpt/v2/mcp`로 지정해 스캔·실대화 캡처·심사 제출(현재 공개판 `1.1.0`은 `/chatgpt/mcp` 읽기 전용으로 무변형 유지) | `1.1.0` 공개 연결 무영향 확인, `Reviewer sign-in`에서 담기 체크 `OFF`(읽기 전용·초안 폴백) / `ON`(공식 판본 담기·기등록 비침해·더보기 이동) 양방향 검증 | `1.1.0` 운영 중 · `1.2.0` 일정은 본부 결정 대기 |
| **공용 `/mcp` (Claude `#242`)** | 현재 심사 제출 주소 `https://ottline.app/mcp`는 **변경 없음(읽기 전용 도구 1개 유지)**. `#242` 심사 승인·등재 확인 후 본부가 결정할 때만 분리 경로 `/v2/mcp`(`PUBLIC_AI_WISHLIST_WRITE_ENABLED`)로 차기 확장 검증 | `#242` 심사 기간 중 `/mcp` 도구 수(`1개`), `readOnlyHint: true`, 승인 화면 읽기 전용 안내 불변 확인 | `#242` 심사 대기 보호 |
| **Android · iPhone · iPad · Windows · macOS** | 클라이언트 변경 없음 (`V33` `GET /api/sync/pull`로 `WISHLIST` 기록 자동 수신) | AI에서 담은 `WISHLIST` 기록의 타 기기 `sync/pull` 수신 확인 | 기존 동기화 계약 즉시 호환 |
| **확장 프로그램 · 토스 인앱** | 해당 없음 | 변경 없음 | **명시적 미지원** ([채널 전략](v2-channel-strategy.md)) |

---

## 출시와 복구

- **채널별 기존 도구·권한을 유지하면서 차기 버전을 검증·출시하는 절차**:
  1. **1단계 — API 선배포 (쓰기 스위치 기본 `false` 안전 상태)**: `DEFAULT_SCOPES` 분리, 카탈로그 검색·`WISHLIST` 저장 엔드포인트, 채널별 서버 쓰기 스위치(`CHATGPT_WISHLIST_WRITE_ENABLED=false`, `PUBLIC_AI_WISHLIST_WRITE_ENABLED=false` 기본값)를 포함한 검증된 `main` 전체 SHA로 API를 먼저 배포하고 기존 `1.1.0` 및 Claude `/mcp` 토큰의 조회·갱신 무영향을 확인한다.
  2. **2단계 — 동일 SHA Web 배포 및 기존 공개·심사 주소 무변형 대조**: 같은 `main` SHA로 Web을 배포한 직후, 먼저 **기존 `https://ottline.app/mcp`(Claude `#242` 심사 대상)와 `https://ottline.app/chatgpt/mcp`(ChatGPT `1.1.0` 공개판)가 여전히 읽기 전용 도구 1개(`timeline.list_recent_logs`)와 `scopes_supported: ["timeline.read"]`만 반환하는지** 확인한다.
  3. **3단계 — 채널별 독립 스위치 활성화 및 분리 주소(`/chatgpt/v2/mcp`) 실서버 검증**:
     - Claude `#242`가 심사 중인 동안 `PUBLIC_AI_WISHLIST_WRITE_ENABLED`는 `false`로 고정해 공용 채널 쓰기를 완전히 닫아 둔다.
     - 본부가 ChatGPT 차기 버전 검증 착수를 승인하면 `CHATGPT_WISHLIST_WRITE_ENABLED=true`로 `/chatgpt/v2/mcp`만 열고, 전용 테스트 클라이언트 및 `chatgpt.com` 개발자 모드에서 `/chatgpt/v2/mcp`를 연결해 ① 담기 미동의(`OFF`) 읽기 전용 동작, ② 담기 동의(`ON`) 후 공식 판본 `WISHLIST` 추가(`+1 log`, `+1 history`), ③ 취소·기등록·중복 호출 시 `+0/+0`, ④ 두 ‘더보기’ 링크 귀환을 검증한다(이 기간 내내 공개판 `1.1.0` 사용자는 `/chatgpt/mcp`를 쓰므로 기존 읽기 전용 경험이 100% 유지된다).
  4. **4단계 — 차기 버전 심사 제출 및 공개 안내 전환**: 검증 완료 후 OpenAI 포털에 `/chatgpt/v2/mcp`를 가리키는 `1.2.0`을 제출하고, **실제 심사 승인과 디렉터리 게시(`Published`)가 확인된 직후에만** `/chatgpt`·`/about`의 ChatGPT 항목 안내를 갱신한다(공용 `/mcp` 안내인 `/ai/connect`는 Claude `#242` 심사 완료 및 공용 v2 공개 확인 전까지 읽기 전용 안내를 유지한다).
- **비상 중단(롤백) 조치 및 기발급 `timeline.wishlist` 토큰의 서버 저장 중단 확인 기준**:
  - **이중 차단 절차**:
    1. **서버 저장 즉시 차단 (API)**: 해당 채널의 서버 쓰기 스위치(`CHATGPT_WISHLIST_WRITE_ENABLED=false` 또는 `PUBLIC_AI_WISHLIST_WRITE_ENABLED=false`)를 즉시 비활성화한다. 이 즉시 신규 `timeline.wishlist` 스코프 발급이 중단되고, **이미 발급되어 유효 기간이 남아 있는 `timeline.wishlist` 액세스 토큰으로도 `POST /api/{chatgpt|ai}/timeline/wishlist`가 DB 잠금·조회 전에 `503 wishlist_write_disabled`로 거절**된다(동일 토큰의 `timeline.list_recent_logs` 읽기 조회와 `refresh_token` 갱신은 끊기지 않고 유지된다).
    2. **도구 노출 차단 (Web)**: Web 환경 설정(또는 이전 Web SHA 재배포)으로 `/chatgpt/v2/mcp`의 `tools/list`에서 `timeline.add_wishlist`를 숨기고, 호스트에 캐시된 도구 호출 시에도 서버 쓰기 없이 `wishlist_write_disabled` 안내와 `wishlistDraftUrl` 초안 링크만 반환한다.
  - **필수 중단 검증 기준 (배포 전·중단 시 동일 확인)**:
    - 스위치 `true` 상태에서 전용 검증 계정으로 **`timeline.wishlist`가 부여된 유효 액세스 토큰**을 발급받은 뒤, 스위치를 `false`로 전환하고 Web 도구를 숨긴 상태에서 **해당 기발급 토큰으로 ① MCP `tools/call`(`timeline.add_wishlist`)과 ② 백엔드 `POST /api/{chatgpt|ai}/timeline/wishlist`를 각각 호출**한다.
    - 두 호출 모두 **`503 wishlist_write_disabled`**로 거절되고 해당 계정의 **`watch_logs` 증감 `+0건`, `watch_log_history` 증감 `+0건`, 신규 `titles` 생성 `+0건`**임을 확인하며, 같은 토큰으로 **`timeline.list_recent_logs` 호출 시 `200 OK` 읽기 응답이 정상 유지**됨을 함께 확인한다.

---

## 출시 후 개선 판단

- **관찰 구간 및 제외 기준**: 채널별 공식 게시 확인 시점부터 **완료된 28일(KST)** 동안 운영자·QA·`Demo-Main` 심사 계정을 제외하고 집계한다(검색어 원문이나 개인 작품 제목은 분석 이벤트에 수집하지 않고 동의 여부·매체 종류·결과 상태 `created`/`already_wishlist`/`already_recorded`·귀환 UTM만 집계).
- **유지 · 개선 · 확장 판단 기준**:
  - 선택 동의율과 `ai_wishlist_saved` 본 서비스 귀환(`ottline에서 작품 더보기` / `아껴둔 이야기 모아보기`)이 유의미하게 확인되면, 2027년 1월 3순위 과제인 **완료 기록 보유자용 `아껴둔 작품 꺼내 보기`(`A-3`)** 및 `#242` 등재 완료 후 공용 `/v2/mcp` 확대와 연결한다.
  - 담기 동의율이 낮거나 동명이작 재선택이 잦으면 후보 카드 내 연도·저자·표지 확인 UX를 보강하고, 오등록 문의가 발생하면 즉시 서버 쓰기 스위치를 닫고 `wishlistDraftUrl` 본 서비스 초안 열기 방식으로 전환한다.
