# 외부 AI(ChatGPT · 공용 MCP) 추천 작품 ‘보고 싶어요·읽고 싶어요’ 즉시 담기 및 ottline 더보기 연결 (`#326`)

> 작성일: `2026-12-20` (KST, 본부 2차 검토 보완 반영) · 기준 `main`: [`3d532b9`](https://github.com/chawon/ott/commit/3d532b9) · 담당 역할: **제품 기획 담당** ([기획 이슈 #326](https://github.com/chawon/ott/issues/326))
>
> 기준 문서: [ChatGPT 1.1.0 공식 게시 #244](chatgpt-next-version-244-2026-12-19.md) · [AI 다채널 연결 #223](ai-directory-discovery-and-onboarding-2026-12-06.md) · [Claude 공식 디렉터리 제출 #242](https://github.com/chawon/ott/issues/242#issuecomment-7886101818) · [홈 상태와 ‘아껴둔 이야기’](home-record-state-2026-12-16.md) · [월간 기록 달력 #176](monthly-calendar-and-recall-2026-11-24.md) · [공통 계약](../product-contracts.md#chatgpt-app) · [문구 정합성 기준](ux-copy-and-content-alignment-2026-12-06.md) · [DESIGN.md](../../DESIGN.md)

---

## 사용자 문제와 완료 조건

- **현재 동작과 실사용 문제 (`main` `3d532b9` / 공개 `ChatGPT용 ottline 1.1.0` · 심사 중인 `Claude /mcp` 기준)**:
  - ChatGPT(`/chatgpt/mcp`)와 공용 원격 MCP(`/mcp`, Claude 등)는 단일 읽기 도구 `timeline.list_recent_logs`(`readOnlyHint: true`)로 사용자의 동기화된 영화·시리즈·책 타임라인을 조회해 안 본 작품을 추천해 준다.
  - 그러나 추천받은 작품을 당장 감상할 수 없어 **`보고 싶어요` / `읽고 싶어요`(`WISHLIST`)로 킵해 두고 싶을 때**, 대화창 안에서 바로 담아둘 수단이 없어 사용자가 직접 `ottline`을 열고 제목을 다시 검색해 저장해야 하는 끊김이 발생한다.
  - 반대로 ① 읽기 전용 연결만 원하는 사용자에게까지 쓰기 권한이 기본 부여되거나, ② 담기를 허용한 뒤 도구 실행을 매번 묻지 않는 호스트에서 후보만 조회했는데 LLM이 임의로 작품을 저장하거나, ③ 카카오·구글 북스 등 공급자가 다른 동일 ISBN 도서가 중복 저장되거나, ④ 이미 읽기 전용 단일 도구로 공개·심사 중인 ChatGPT `1.1.0`(`/chatgpt/mcp`) 및 Claude 제출본(`/mcp`, `#242`)의 라이브 도구 목록이 어긋나서는 안 된다.
- **변경 후 기대 동작 및 범위 (결합 설계: ‘선택 동의 + 판본 클릭 확인 기반 즉시 담기 / 미확인 환경 초안 폴백’ + ‘본 서비스 더보기 연결’ + ‘심사·공개 주소 격리’)**:
  1. **기본 읽기 전용 유지 + 명시적 선택 동의(`기본 OFF`)한 연결에만 `timeline.wishlist` 부여**:
     - 지원 권한(`SUPPORTED_SCOPES = ["timeline.read", "timeline.wishlist"]`)과 기본 부여 권한(`DEFAULT_SCOPES = ["timeline.read"]`)을 분리한다.
     - 차기 버전 리소스 승인 화면에서 사용자가 **`내가 확인한 추천 작품을 ‘보고 싶어요·읽고 싶어요’로 담기 허용하기` 체크박스(기본 `OFF`)**를 직접 켠 경우에만 `timeline.wishlist`를 발급한다(권한 생략·읽기만 선택·기존 연결 `refresh_token` 갱신에는 쓰기 권한 미부여).
  2. **공식 카탈로그 판본 조회(`0건` 저장) + 사용자 판본 클릭 서명(`confirmToken`) 검증 후 `WISHLIST` 저장 (미확인 환경은 `ottline` 초안 폴백)**:
     - 먼저 읽기 도구 **`catalog.search_titles`**(`timeline.read`)가 공식 카탈로그(`TMDB` · `KAKAO` · `GOOGLE_BOOKS`, 도서는 ISBN 교차 공급자 판본 대조 포함)에서 포스터·제목·연도·저자와 내 타임라인 기등록 여부(`existingStatus`)를 조회한다(**후보 조회만으로는 어떤 환경에서도 저장 `0건`**).
     - **위젯 확인 가능 환경(MCP Apps 위젯 지원 호스트)**: 위젯 카드에서 사용자가 원하는 판본을 눈으로 확인하고 **`보고 싶어요로 담기` / `읽고 싶어요로 담기`** 버튼을 직접 클릭했을 때만, 위젯 비공개 메타로 발급된 판본 귀속 서명 **`confirmToken`**과 `{ provider, providerId, type }`이 함께 **`timeline.add_wishlist`**로 전달되어 서버가 선택한 판본과 저장 대상의 1:1 일치를 검증한 뒤 저장한다.
     - **판본 확인을 증명할 수 없는 환경(텍스트 전용 호스트 또는 호스트 자동 허용 상태에서 LLM이 `confirmToken` 없이 단독 호출한 경우)**: 서버에 바로 쓰지 않고(`watch_logs +0건`, `watch_log_history +0건`), 해당 공식 판본과 `quick_status=WISHLIST`가 미리 채워진 **`ottline에서 확인하고 담기` 초안 링크(`wishlistDraftUrl`)**를 반환해 사용자가 `ottline` 기록창에서 직접 확인 후 **`기록 남기기`**로 저장하게 한다([MCP `2025-11-25` Tools 사용자 확인 지침](https://modelcontextprotocol.io/specification/2025-11-25/server/tools) 준수).
  3. **저장 완료 카드 하단 2단 ‘더보기’ 본 서비스 직행 연결**:
     - 저장 완료(또는 기등록 확인) 직후 위젯 카드와 텍스트 응답에 보조 링크 2개를 함께 제공한다:
       - **`ottline에서 작품 더보기` (`View title in ottline`)** → 작품 상세(`/title/{titleId}`)로 이동해 감상 시작(`보는 중`·`봤어요`), 메모·플랫폼 추가, 해당 작품의 **`함께` 공개 이야기** 열람으로 연결한다.
       - **`아껴둔 이야기 모아보기` (`See saved titles in ottline`)** → `WISHLIST` 필터가 켜진 타임라인(`/timeline?status=WISHLIST`)으로 이동해 대화 중 담아둔 작품들을 `ottline`에서 한눈에 모아볼 수 있게 한다.
  4. **기존 공개·심사 주소(`/chatgpt/mcp` · `/mcp`) 읽기 전용 보존 및 차기 버전 경로(`/chatgpt/v2/mcp` · `/v2/mcp`) 격리**:
     - 현재 공개 중인 ChatGPT `1.1.0`(`/chatgpt/mcp`)과 Anthropic 심사 대기 중인 Claude(`/mcp`, `#242`)는 **기존 읽기 전용 도구 1개(`timeline.list_recent_logs`)와 읽기 전용 권한을 그대로 유지**하고, 차기 버전 검증 및 심사는 버전 분리 경로(`/chatgpt/v2/mcp`, `#242` 완료 후 `/v2/mcp`)에서 독립 진행한다.
- **동작을 확인할 시나리오와 기대 결과**:
  1. **권한 분리 및 후보 열람 무저장**: ① `scope` 생략·담기 체크 해제·기존 `refresh_token` 갱신은 `timeline.read`만 부여되고, ② 담기를 허용하고 호스트에서 도구 자동 실행이 켜진 환경에서도 `catalog.search_titles`로 후보만 보거나 `confirmToken` 없이 `timeline.add_wishlist`가 호출되면 `watch_logs` **`+0건`**, `watch_log_history` **`+0건`**이다(후자는 `confirm_in_ottline`과 `wishlistDraftUrl` 초안 링크만 반환).
  2. **신규·기존 작품 담기 및 타 기기 증분 동기화 (`V33` `sync/pull` 시점 검증)**:
     - 연결 승인(`local_sync` 포함) 직후 타 연결 기기(`Device B`)에서 기준 `GET /api/sync/pull`(`cursor_0`)을 먼저 마쳐 온보딩 초기 이관분과 분리한 뒤, 위젯에서 미기록 공식 판본 담기를 클릭(`confirmToken` 일치)하면 `watch_logs`(`status=WISHLIST`, `origin=LOG`) **`+1건`**과 `watch_log_history` 초기 스냅샷 **`+1건`**(신규 카탈로그 작품이면 `titles +1건`, 기존 작품이면 `titles +0건`)이 생성된다.
     - 이어 `Device B`의 **첫 증분 `GET /api/sync/pull?since={cursor_0}`**에서 해당 기록 ID **`1건`**(신규 작품이면 해당 `title` `1건` 포함)이 전달되고(`cursor_1`), 추가 변경이 없는 **다음 정상 증분 `GET /api/sync/pull?since={cursor_1}`**에서는 변경 없는 동일 기록이 **`0건`** 반환된다.
  3. **공급자가 다른 동일 ISBN 도서 판본 중복 차단 (`KAKAO` ↔ `GOOGLE_BOOKS` · 구 `NAVER`)**:
     - 한국어 `KAKAO`(또는 구 `NAVER`)로 이미 읽었거나(`DONE`/`IN_PROGRESS`) 담아 둔(`WISHLIST`) 도서를 영어 대화에서 `GOOGLE_BOOKS`로 같은 ISBN(`isbn13`/`isbn10`)으로 검색하면 **검색 단계부터** 기존 판본 `titleId`와 `existingStatus`가 표시(영문 Google Books 출처·`sourceUrl` 유지)되고, 담기 요청 시에도 신규 `titles` **`+0건`**, 추가 `watch_logs` **`+0건`**, 추가 `watch_log_history` **`+0건`**(`already_recorded` 또는 `already_wishlist`)이 보장된다(역방향 `GOOGLE_BOOKS` → `KAKAO`도 동일).
  4. **판본 불일치 · 취소 · 만료 · 중복 요청 무오염**:
     - 선택한 판본과 다른 `(provider, providerId, type)`으로 `confirmToken`을 재사용하면 `400 confirm_mismatch`(기록 `+0건`, 이력 `+0건`)로 거절된다.
     - 후보 미선택·초안 창 닫기·만료된 `confirmToken`(`confirm_expired` + `wishlistDraftUrl` 폴백)은 모두 기록 **`+0건`**, 이력 **`+0건`**이며, 동일 유효 `confirmToken` 네트워크 재시도나 이미 `WISHLIST`인 작품 동시 호출은 `AccountWriteLock` 아래 `already_wishlist`(추가 기록 `+0건`, 추가 이력 `+0건`)로 멱등 처리된다.
  5. **심사 데모 계정(`Demo-Main`) 읽기 자료 보존 및 비상 중단 시 기발급 토큰 서버 차단**:
     - 쓰기 시험 전후 `Demo-Main`의 기존 12건 읽기 심사 자료(필드·`updatedAt`·이력 건수·`sort="history"` 최상단 `아몬드`·장소/상황 필터 결과)가 100% 그대로 유지된다.
     - 비상 중단 시 API 서버 쓰기 스위치(`*_WISHLIST_WRITE_ENABLED=false`)를 내리면 **이미 발급된 `timeline.wishlist` 유효 토큰의 직접 호출도 `503 wishlist_write_disabled`(기록 `+0건`, 이력 `+0건`)로 즉시 차단**되며 `timeline.list_recent_logs` 읽기는 정상 유지된다.
- **근거 · 대상 사용자 · 성공 지표 (현재 `미측정`)**:
  - **근거**: `2026-12-19` ChatGPT용 ottline `1.1.0` 공식 게시 직후 실사용 피드백 및 [홈 ‘아껴둔 이야기’(`#304`·`#305`)](home-record-state-2026-12-16.md) · [월간 달력(`#324`)](https://github.com/chawon/ott/issues/324) 재방문 루프 연계.
  - **대상 사용자**: 차기 버전 커넥터에서 추천 작품 담기 권한을 선택 허용하거나 초안 링크로 작품을 담아 두는 한·영 사용자.
  - **성공 지표 (채널별 공식 게시 후 완료 28일 KST, 운영자·QA·심사 데모 계정 제외 · 현재 `미측정`)**:
    1. **담기 선택 동의율 및 추천 → 담기 완결률**: v2 신규 승인 계정 중 `timeline.wishlist` 선택 동의 비율, 및 `catalog.search_titles` 호출 계정(분모) 중 1건 이상 신규 `WISHLIST`를 저장한 고유 계정 비율(분자).
    2. **본 서비스 귀환 도달률**: AI 경유 `WISHLIST` 저장·초안 폴백 계정 중 `utm_campaign=ai_wishlist_saved` 또는 `ai_wishlist_draft`로 본 서비스에 진입한 고유 계정 비율([#226](https://github.com/chawon/ott/issues/226) 연계).
    3. **아껴둔 이야기 후속 감상 전환**: AI 경유로 생성된 `WISHLIST` 기록 중 14~28일 내 `보는 중`(`IN_PROGRESS`) 또는 `봤어요·읽었어요`(`DONE`)로 상태가 갱신된 비율.
- **담당 및 실행 카드 구성**:
  - **기획 담당**: 제품 기획 담당 ([#326](https://github.com/chawon/ott/issues/326))
  - **관리 본부**: 채널별 착수 시점·실행 카드 배분 및 차기 버전 제출 게이트 조율 (현재 기획 검증 단계)
  - **플랫폼별 실행 카드 (본부 배분 예정)**: ① **공통 API** (`DEFAULT_SCOPES` 분리·카탈로그 ISBN 판본 통합 조회·`confirmToken` 서명 검증 및 원자적 `WISHLIST` 추가·서버 쓰기 킬스위치), ② **Web/PWA** (기존 `/mcp`·`/chatgpt/mcp` 읽기 전용 유지 + `/chatgpt/v2/mcp`·향후 `/v2/mcp` 분리 라우트·승인 체크박스·위젯 판본 클릭 확인·`/timeline?status=WISHLIST`·초안 폴백), ③ **ChatGPT 앱 / 공용 채널** (`/chatgpt/v2/mcp` 기반 차기 버전 검증·`Demo-Main` 대조; Claude는 `#242` 심사 완료 후 별도 판단), ④ **마케팅** (`#226` 연계 게시 확인 후 안내 전환 및 귀환 측정)

---

## 공통 목표와 플랫폼 차이

- **[기능 기준표](../feature-matrix.md) 관련 항목 및 공통 불변식**:
  - `1. 검색과 작품 선택` · `2. 기록 저장·수정·이력` · `4. 동기화·오프라인` · `7. 리포트·서가·공유·추천` · `8. 삭제·초기화` · `10. 언어·접근성·상태 안내`.
  - **불변식 1 — 읽기 전용 기본값 및 작품별 사용자 확인 필수 (`Opt-in + Per-Edition Confirm`)**: 모든 AI 연결의 기본값은 읽기 전용(`timeline.read`)이다. 담기 권한(`timeline.wishlist`)을 켠 뒤에도 후보 열람만으로는 저장이 발생하지 않으며, 서버가 검증 가능한 위젯 판본 클릭(`confirmToken`)이 없는 환경은 서버 직접 저장 대신 `ottline` 기록창 초안(`wishlistDraftUrl`)으로 안내한다.
  - **불변식 2 — 공식 카탈로그 판본 및 도서 ISBN 판본 통합 (`개별 삭제 없음` 안전망)**: 서버가 공식 공급자(`TMDB`, `KAKAO`, `GOOGLE_BOOKS`) 원본 메타데이터를 직접 확인한 판본만 저장하며 자유 입력(`CUSTOM`)은 허용하지 않는다. 도서는 [`TitleRepository.resolveExternalTitle` / `findBookEdition`](../../apps/api/src/main/java/com/watchlog/api/repo/TitleRepository.java) 규칙으로 동일 ISBN(`isbn10`/`isbn13`)의 기존 `NAVER`·`KAKAO`·`GOOGLE_BOOKS` 판본을 통합 인식해 교차 언어·교차 공급자 중복 저장을 막고, 영문 `GOOGLE_BOOKS` 응답에는 출처 표기와 `sourceUrl`을 유지한다.
  - **불변식 3 — 기존 기록 절대 비침해 및 최소 쓰기 범위 고정**: 동일 사용자·작품(도서는 동일 ISBN 기존 판본 포함, `deleted_at IS NULL`)에 이미 활성 기록이 있으면 상태·평점·느낌·메모·TPO·시즌/회차·감상일·`updatedAt`과 수정 이력을 일절 변경하지 않는다. 외부 AI 도구가 새로 만들 수 있는 기록은 오직 **신규 `Status.WISHLIST`(`LogOrigin.LOG`, 느낌·메모·TPO·시즌 미지정)** 뿐이다.
- **플랫폼별 지원 범위와 허용된 차이**:
  - **현재 공개·심사 주소 (`/chatgpt/mcp` ChatGPT `1.1.0` · `/mcp` Claude `#242`)**: 기존 단일 읽기 도구(`timeline.list_recent_logs`) 및 읽기 전용 권한을 그대로 유지한다.
  - **차기 버전 분리 주소 (`/chatgpt/v2/mcp` ChatGPT `1.2.0` 후보 · 향후 `/v2/mcp`)**:
    - **MCP Apps 위젯 렌더링 호스트**: 카드에서 공식 판본 확인 후 담기 버튼 클릭(`confirmToken` 동반) 시 대화창 내 즉시 `WISHLIST` 저장 + 2종 더보기 링크를 제공한다.
    - **위젯 미렌더링·판본 클릭 미확인 호스트**: 후보 검색과 기등록 상태 확인은 동일하게 제공하되, 저장 요청 시 서버 직접 쓰기(`0건`) 대신 해당 판본이 채워진 `wishlistDraftUrl` 초안 링크로 `ottline`에서 직접 확인·저장하도록 연결한다(**허용된 차이 — MCP 호스트별 사용자 확인 신뢰 경계 보호**).
  - **네이티브 4종 (`Android` · `iPhone/iPad` · `macOS` · `Windows`)**: 클라이언트 변경 없이 기존 `GET /api/sync/pull`(`V33`)을 통해 AI에서 담아둔 `WISHLIST` 기록을 수신한다.
  - **브라우저 확장 · 토스 인앱**: 원격 MCP 범위 밖(**명시적 미지원**).

---

## 공통 계약

### 1. OAuth 2.1 지원 권한과 기본 권한 분리 · 명시적 선택 동의 (`DB 마이그레이션 불필요`)

- **`SUPPORTED_SCOPES`와 `DEFAULT_SCOPES` 분리 (`ChatGptOAuthService` · `PublicAiOAuthService`)**:
  - 현행 [`ChatGptOAuthService.normalizeScopes` / `splitScopes`](../../apps/api/src/main/java/com/watchlog/api/service/ChatGptOAuthService.java)가 빈 `scope`에 지원 범위 전체를 반환하던 동작을 분리한다:
    - **`DEFAULT_SCOPES = ["timeline.read"]`** (요청 `scope` 생략/공백이거나 기존 읽기 전용 리소스일 때 부여되는 기본 범위)
    - **`SUPPORTED_SCOPES = ["timeline.read", "timeline.wishlist"]`** (v2 리소스에서 클라이언트가 요청하고 사용자가 승인 화면에서 명시적으로 동의했을 때만 허용되는 최대 지원 범위)
  - 실제 스키마 [`V23__chatgpt_oauth_authorization_codes.sql`](../../apps/api/src/main/resources/db/migration/V23__chatgpt_oauth_authorization_codes.sql)의 **`chatgpt_oauth_authorization_codes.scopes`** 및 `public_ai_refresh_tokens.scope` 컬럼이 공백 구분 `text` 타입이므로 **별도 Flyway DB 마이그레이션은 필요하지 않다.**

| 요청 경로 및 사용자 선택 | 서버가 실제 부여하는 스코프 | `timeline.add_wishlist` 서버 저장 가능 여부 |
| --- | --- | --- |
| 기존 리소스(`/chatgpt/mcp`, `/mcp`) 연결 (모든 경우) | `["timeline.read"]` | **불가** (기존 읽기 전용 100% 보존) |
| v2 리소스(`/chatgpt/v2/mcp`, 향후 `/v2/mcp`)에서 `scope` 생략 또는 `"timeline.read"`만 요청 | `["timeline.read"]` | **불가** (`DEFAULT_SCOPES`만 부여) |
| v2 리소스에서 `"timeline.read timeline.wishlist"`를 요청했으나, 사용자가 승인 화면에서 **담기 허용 체크박스를 켜지 않음(기본 `OFF`)** | `["timeline.read"]` *(서버가 읽기 전용으로 하향 발급)* | **불가** (`403 insufficient_scope` + `wishlistDraftUrl` 초안 링크 반환) |
| v2 리소스(채널 쓰기 스위치 `ON`)에서 `"timeline.read timeline.wishlist"`를 요청하고, 사용자가 **담기 허용 체크박스를 명시적으로 `ON` 선택**(`allow_wishlist_write = true`, `Reviewer sign-in` 동일) | `["timeline.read", "timeline.wishlist"]` | **가능** *(단, 아래 2절의 판본 클릭 `confirmToken` 일치 검증 통과 시에만 저장)* |
| 기존 읽기 전용 `refresh_token` 갱신 (`grant_type=refresh_token`, 추가 스코프 요청 포함) | 기존 `grant.scope` 유지 (`["timeline.read"]`, 권한 승격 요청은 `invalid_scope` 거절) | **불가** (재승인 없이 쓰기 권한 자동 생성 금지) |

### 2. 작품별 판본 확인(`confirmToken`) · 도서 ISBN 통합 · 원격 MCP 도구 계약 (`/chatgpt/v2/mcp` · 향후 `/v2/mcp`)

- **공급자 식별자 통일 ([`docs/product-contracts.md`](../product-contracts.md) 1-3항 정합)**:
  - 검색 응답과 담기 입력의 `provider` 허용값은 공통 API 계약과 동일한 **`"TMDB" | "KAKAO" | "GOOGLE_BOOKS"`**로 통일한다(`"KAKAO_BOOK"` 같은 별도 이름을 쓰지 않으며, `"CUSTOM"`은 거절한다. 기존 DB에 저장된 구 `"NAVER"` 도서 판본은 ISBN 판본 조회로 자동 매칭된다).
- **도서 ISBN 교차 공급자 중복 방지 ([`TitleRepository.java`](../../apps/api/src/main/java/com/watchlog/api/repo/TitleRepository.java) `resolveExternalTitle` · `findBookEdition`)**:
  - `GOOGLE_BOOKS`의 `providerId`는 ISBN이 아닌 불투명 `volumeId`이고 `KAKAO`·구 `NAVER`와 식별자 체계가 다르므로, **검색(`catalog.search_titles`)과 저장(`timeline.add_wishlist`) 모두** 도서(`type === "book"`)에 대해 공급자 원본 메타데이터의 정규화된 `isbn10`/`isbn13`으로 `TitleRepository.resolveExternalTitle` 및 `findBookEdition(isbn10, isbn13)`을 실행한다.
  - 동일 ISBN의 기존 도서 판본(`NAVER`·`KAKAO`·`GOOGLE_BOOKS`)이 존재하면 해당 판본(및 동일 ISBN 판본 집합)에 대한 현재 사용자의 활성 `watch_logs`(`deleted_at IS NULL`)를 조회해:
    1. **검색 단계**: `existingStatus`(`"DONE" | "IN_PROGRESS" | "WISHLIST"`)와 기존 `titleId`를 즉시 표시하되, 영문 `GOOGLE_BOOKS` 검색의 Google Books 출처 표기와 원문 `sourceUrl`은 그대로 유지한다.
    2. **저장 단계**: 새 `titles` 행을 중복 생성하지 않고 기존 판본을 재사용하며, 이미 활성 기록이 있으면 `already_recorded` 또는 `already_wishlist`를 반환해 **신규 `titles` `+0건`, 추가 `watch_logs` `+0건`, 추가 `watch_log_history` `+0건`**을 보장한다.
- **선택한 판본과 저장 대상의 일치 검증 (`confirmToken` vs 초안 폴백)**:
  - [MCP `2025-11-25` Tools 명세](https://modelcontextprotocol.io/specification/2025-11-25/server/tools)에 따라 호스트가 도구 실행 프롬프트를 생략("항상 허용")하더라도 사용자 의도 없는 자동 저장이 일어나지 않도록 다음 2단계 토큰 바인딩을 적용한다:
    1. `catalog.search_titles` 실행 시 백엔드는 각 후보마다 `HMAC-SHA256(secret, "wishlist-confirm:v1:" + userId + ":" + clientId + ":" + provider + ":" + providerId + ":" + type + ":" + normalizedIsbn13 + ":" + expiresAtEpochSec)`(유효 기간 **15분**) 형식의 **`confirmToken`**을 생성한다.
    2. MCP 서버는 이 `confirmToken`을 LLM에 노출되는 `content`·`structuredContent`에서 제외하고 **MCP Apps 위젯 전용 비공개 메타(`_meta.uiCandidates`)에만 전달**한다.
    3. 사용자가 위젯 카드에서 특정 판본을 눈으로 확인하고 **`보고 싶어요로 담기` / `읽고 싶어요로 담기`** 버튼을 클릭하면 위젯이 해당 카드의 `{ provider, providerId, type, confirmToken }`으로 `timeline.add_wishlist`를 호출한다. 백엔드는 서명·만료·`userId`/`clientId`·**요청 `(provider, providerId, type)` 및 서버가 공급자에서 재조회한 도서 ISBN과의 일치**를 모두 확인한 뒤에만 저장한다.
    4. 위젯을 렌더링하지 않는 환경이거나 호스트에서 LLM이 `confirmToken` 없이 `timeline.add_wishlist`를 직접 호출한 경우, 서버는 기록을 생성하지 않고(`+0/+0건`) **`state: "confirm_in_ottline"`**(`isError: false`)과 해당 공식 판본이 채워진 **`wishlistDraftUrl`(`ottline에서 바로 담기`)**을 반환한다.

| 구분 | 도구 1: `catalog.search_titles` (공식 판본 검색) | 도구 2: `timeline.add_wishlist` (`보고 싶어요·읽고 싶어요` 담기) |
| --- | --- | --- |
| **MCP 주석 (`annotations`)** | `readOnlyHint: true`, `destructiveHint: false`, `openWorldHint: false` | `readOnlyHint: false`, `destructiveHint: false`, `openWorldHint: false` |
| **필요 OAuth 스코프** | `timeline.read` | `timeline.read` + **`timeline.wishlist`** |
| **입력 스키마 (`additionalProperties: false`)** | • `query` (`string`, 필수, 1~120자)<br>• `type` (`"movie" \| "series" \| "book"`, 선택)<br>• `year` (`integer`, 선택, 동명이작 구분 보조)<br>• `limit` (`integer`, 기본 `5`, 범위 `1~8`) | • `provider` (`"TMDB" \| "KAKAO" \| "GOOGLE_BOOKS"`, 필수 — **`"CUSTOM"` 불가**)<br>• `providerId` (`string`, 필수, 비어 있지 않은 공급자 원본 ID)<br>• `type` (`"movie" \| "series" \| "book"`, 필수)<br>• `confirmToken` (`string`, 선택 — 위젯 판본 클릭 시 전달; **누락 시 서버 저장 없이 `confirm_in_ottline` + `wishlistDraftUrl` 반환**) |
| **백엔드 엔드포인트** | `GET /api/chatgpt/catalog/search` · `GET /api/ai/catalog/search` | `POST /api/chatgpt/timeline/wishlist` · `POST /api/ai/timeline/wishlist` |
| **핵심 서버 검증 및 동작** | • `Accept-Language`(한/영) 기준 `TMDB` 영상 및 `BookSearchService`(KO `KAKAO` / EN `GOOGLE_BOOKS`, `google_books_v1` 출처·`sourceUrl` 유지) 검색<br>• 영상은 `(provider, provider_id)`, 도서는 `resolveExternalTitle` / `findBookEdition(isbn10, isbn13)` 교차 판본까지 대조해 각 후보의 `existingStatus`(`null \| "DONE" \| "IN_PROGRESS" \| "WISHLIST"`), 기존 `titleId`, `wishlistDraftUrl` 및 위젯 전용 `confirmToken` 반환(쓰기 `0회`) | • **1) 쓰기 킬스위치**: `*_WISHLIST_WRITE_ENABLED == false`이면 스코프와 무관하게 즉시 `503 wishlist_write_disabled`(쓰기 `0회`)<br>• **2) 기기·스코프**: 활성 AI 기기(`401`) 및 `timeline.wishlist` 스코프(`403 insufficient_scope`) 확인<br>• **3) 판본 확인 검증**:<br>  - `confirmToken` 누락 → 공식 판본만 조회해 `state: "confirm_in_ottline"` + `wishlistDraftUrl` 반환(**쓰기 `0회`**)<br>  - `confirmToken` 만료 → `state: "confirm_expired"` + `wishlistDraftUrl` 반환(**쓰기 `0회`**)<br>  - `confirmToken` 서명/사용자/판본(`provider`, `providerId`, `type`, ISBN) 불일치 → `400 confirm_mismatch`(**쓰기 `0회`**)<br>• **4) 원자적 저장**: `writeLock.acquire(userId)` 후 공급자 원본 재검증 및 `resolveExternalTitle`(도서 ISBN 통합) 기반 `titleService` 조회/`upsert` → 활성 기록 대조 후 `created`(`+1 log`, `+1 history`) / `already_wishlist`(`+0`) / `already_recorded`(`+0`) 반환 |

- **단계·사례별 DB 증감 및 타 기기 `GET /api/sync/pull` 동기화 불변식**:
  - 연결 시 로컬 기록을 함께 올리는 `onboarding(mode="local_sync")`([`PublicAiOnboardingService.java`](../../apps/api/src/main/java/com/watchlog/api/service/PublicAiOnboardingService.java))의 초기 이관 증감은 담기 동작과 분리한다. 모든 담기 검증은 **온보딩 완료 및 연결된 타 기기(`Device B`)의 기준 `GET /api/sync/pull`(`cursor_0`) 확인 직후 상태**를 기준선으로 삼는다.
  - [`V33__sync_delivery.sql`](../../apps/api/src/main/resources/db/migration/V33__sync_delivery.sql) 트리거는 변경된 `title`·`log`를 각각 `sync_pending_changes`에 적재하고 [`SyncDeliveryStore.preparePull`](../../apps/api/src/main/java/com/watchlog/api/service/SyncDeliveryStore.java)이 다음 `pull`에서 종류·ID별로 전달 상태를 갱신하므로, 동기화 검증은 아래 증분 `pull` 결과로 판정한다.

  | 시나리오 (온보딩 완료 및 `Device B` 기준 `cursor_0` 확보 이후) | `titles` 증감 | `watch_logs` 증감 | `watch_log_history` 증감 | `Device B` 첫 증분 `pull(since=cursor_0)` → 다음 정상 증분 `pull(since=cursor_1)` |
  | --- | --- | --- | --- | --- |
  | 승인 취소, 후보 검색(`catalog.search_titles`)만 수행 후 미선택·대화 종료 | `+0건` | **`+0건`** | **`+0건`** | 기록 `0건` → `0건` |
  | `confirmToken` 미포함 호출(`confirm_in_ottline`), `confirmToken` 만료(`confirm_expired`), 판본 불일치(`400 confirm_mismatch`), 또는 `wishlistDraftUrl` 기록창을 열었다가 `기록 남기기` 전 취소 | `+0건` | **`+0건`** | **`+0건`** | 기록 `0건` → `0건` |
  | 읽기 전용 토큰(`403 insufficient_scope`), 해제 기기(`401`), `CUSTOM` 거절(`400`), 서버 쓰기 킬스위치 비활성(`503 wishlist_write_disabled`) | `+0건` | **`+0건`** | **`+0건`** | 기록 `0건` → `0건` |
  | **기존 카탈로그 작품(`titles` 기존재·무변경)** 판본 클릭 확인 후 최초 담기 (`created`) | **`+0건`** | **`+1건`** (`WISHLIST`) | **`+1건`** (초기 스냅샷) | 첫 증분 `pull`에서 해당 기록 ID **`1건`** 수신 → 다음 정상 증분 `pull`에서 변경 없는 동일 기록 **`0건`** |
  | **신규 카탈로그 작품(`titles` 최초 등록)** 판본 클릭 확인 후 최초 담기 (`created`) | **`+1건`** | **`+1건`** (`WISHLIST`) | **`+1건`** (초기 스냅샷) | 첫 증분 `pull`에서 신규 작품 `1건` + 해당 기록 ID **`1건`** 수신 → 다음 정상 증분 `pull`에서 동일 작품·기록 **`0건`** |
  | 동일 유효 `confirmToken` 네트워크 재시도 또는 이미 `WISHLIST`인 작품(동일 ISBN 타 도서 공급자 포함) 중복·동시 호출 (`already_wishlist`) | `+0건` | **`+0건`** | **`+0건`** | 추가 변경 없으므로 증분 `pull` **`0건`** |
  | 이미 `DONE` / `IN_PROGRESS`로 기록된 작품(동일 ISBN `KAKAO` 기독 도서를 `GOOGLE_BOOKS`로 요청한 경우 포함) 호출 (`already_recorded`) | `+0건` | **`+0건`** | **`+0건`** | 기존 기록·이력 변형 `0회` · 증분 `pull` **`0건`** |

### 3. 본 서비스 노출·귀환 ‘더보기’ 링크 3종 및 Web 라우트 계약

모든 귀환 링크는 선택 언어(`ko` 기본 루트 / `en` `/en` 접두어)를 따르며 개인 식별자·OAuth 토큰·`confirmToken`을 쿼리에 포함하지 않는다.

1. **개별 작품 더보기 (`titleDetailUrl`)** — `created` · `already_wishlist` · `already_recorded` 공통 반환:
   - 경로: `https://ottline.app/title/{titleId}?utm_source=mcp_widget&utm_medium=ai_connector&utm_campaign=ai_wishlist_saved` (영문 `/en/title/{titleId}?...`)
   - 역할: 작품 상세 화면을 열어 감상 시작(`보는 중`·`봤어요`), 메모·감상 플랫폼 추가, 해당 작품의 **`함께` 공개 댓글·반응** 열람으로 이어 준다.
2. **아껴둔 이야기 모아보기 (`wishlistTimelineUrl`)** — `created` · `already_wishlist` 반환:
   - 경로: `https://ottline.app/timeline?status=WISHLIST&utm_source=mcp_widget&utm_medium=ai_connector&utm_campaign=ai_wishlist_saved` (영문 `/en/timeline?status=WISHLIST&...`)
   - **Web 라우트 보강 (`apps/web/app/[locale]/timeline/page.tsx`)**: 초기 URL 쿼리에 유효한 `status`(`WISHLIST` · `IN_PROGRESS` · `DONE`)가 전달되면 `contentType === "ALL"` 상태에서도 해당 상태 필터를 초기 적용해 영상·책 `보고 싶어요·읽고 싶어요` 목록을 바로 펼쳐 보여 준다.
3. **본 서비스 확인·초안 열기 폴백 (`wishlistDraftUrl`)** — `confirm_in_ottline` · `confirm_expired` · `insufficient_scope` · `wishlist_write_disabled` 및 후보 카드 보조 링크:
   - 경로: `https://ottline.app/?quick=1&capture_title={encodedTitle}&capture_type={video|book}&quick_status=WISHLIST&utm_source=mcp_widget&utm_medium=ai_connector&utm_campaign=ai_wishlist_draft` (기존 `titleId`가 이미 확인된 판본은 `title_id={titleId}` 병기 가능, 영문 `/en/?...`)
   - **Web 초안 보강 (`apps/web/app/[locale]/page.tsx` · `QuickLogCard.tsx`)**: `quick_status=WISHLIST`가 전달되면 기록창 초안의 초기 상태를 `WISHLIST`로 미리 선택해 두되, 실제 저장은 사용자가 **`기록 남기기`**를 눌렀을 때만 수행한다([`DESIGN.md`](../../DESIGN.md) 초안 원칙 준수).

### 4. 한·영 사용자 안내 및 확정 문구표 ([`DESIGN.md`](../../DESIGN.md) · [`#259` 상시 문구 규약](ux-copy-and-content-alignment-2026-12-06.md) 준수)

- **실제 승인 범위와의 1:1 정합 원칙**:
  - 기존 리소스(`/chatgpt/mcp`, `/mcp`) 승인 화면은 현행 읽기 전용 안내(`basic`)만 표시하고 담기 체크박스를 노출하지 않는다.
  - v2 리소스(`/chatgpt/v2/mcp`, 향후 `/v2/mcp`) 승인 화면에서도 **기본 권한 안내(`basic`)는 읽기 전용 문구를 유지**하고, 담기 권한은 **별도 선택 동의 체크박스(기본 `OFF`)**로 분리한다.
  - 공개 안내(`/about` · `/chatgpt` · `/ai/connect` · `llms.txt` · `docs/platforms.md`)는 **각 채널의 차기 버전이 실제 디렉터리에 승인·게시된 것을 확인하기 전까지 현행 ‘읽기 전용’ 안내를 유지**한다.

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
| 위젯 미확인 환경 초안 안내 (`state: "confirm_in_ottline"`) | `정확한 작품 판본을 확인한 뒤 저장할 수 있도록 ottline 기록 창 초안을 준비했어요.` (`ottline에서 확인하고 담기`) | `Open this draft in ottline to confirm the exact edition and save it for later.` (`Confirm and save in ottline`) |
| 판본 확인 시간 만료 (`state: "confirm_expired"`) | `확인 유효 시간이 지나 바로 저장하지 않았어요. 다시 검색하거나 아래 링크로 ottline에서 바로 담아 주세요.` (`ottline에서 바로 담기`) | `That confirmation expired, so nothing was saved. Search again or open this draft in ottline.` (`Open draft in ottline`) |
| 저장·확인 카드 보조 링크 1 (개별 작품 더보기) | `ottline에서 작품 더보기` | `View title in ottline` |
| 저장·확인 카드 보조 링크 2 (목록 모아보기) | `아껴둔 이야기 모아보기` | `See saved titles in ottline` |
| 읽기 전용 연결(`insufficient_scope`) 호출 시 안내 + 폴백 | `현재 읽기 전용으로 연결되어 있어요. 대화창에서 바로 담아두려면 다시 연결할 때 담기 허용을 켜거나, 지금 바로 ottline 기록 창에서 담아 보세요.` (`ottline에서 바로 담기`) | `This connection is read-only. Reconnect with saving turned on to add titles from chat, or open this draft in ottline right now.` (`Open draft in ottline`) |
| 서버 담기 일시 중단(`wishlist_write_disabled`) 안내 + 폴백 | `지금은 대화창에서 바로 담기가 잠시 꺼져 있어요. 아래 링크로 ottline 기록 창에서 바로 담아둘 수 있어요.` (`ottline에서 바로 담기`) | `Direct saving from chat is temporarily unavailable. Open this draft to save it in ottline instead.` (`Open draft in ottline`) |
| 카탈로그 검색 결과 없음 / 일시 오류 | `일치하는 작품을 찾지 못했어요. 원제나 출시 연도를 함께 알려 주세요.` / `지금은 담아두지 못했어요. 잠시 뒤 다시 시도해 주세요.` | `Couldn’t find a matching title. Try adding the original title or release year.` / `Couldn’t save this title right now. Try again in a moment.` |

### 5. 검토한 대안과 결정 근거

- **대안 1 (신규 연결에 `timeline.wishlist` 기본 부여 또는 `{ provider, providerId, type }`만으로 무조건 서버 저장)**: 읽기 전용 사용자의 선택권이 사라지고, 호스트의 도구 자동 실행 설정 시 후보 조회 뒤 LLM이 사용자 클릭 없이 작품을 저장할 수 있다 → **기각하고 `기본 OFF` 선택 동의 + 위젯 전용 서명 `confirmToken`(미지원 환경은 `wishlistDraftUrl` 초안 폴백)으로 차단**.
- **대안 2 (도서를 `(provider, providerId)`만으로 대조)**: 한국어 `KAKAO`로 읽은 책을 영문 `GOOGLE_BOOKS`로 검색할 때 기등록 상태를 놓치고 중복 판본·기록을 만들게 된다 → **기각하고 `TitleRepository.resolveExternalTitle` / `findBookEdition` ISBN 통합 조회를 검색·저장 양쪽에 적용**.
- **대안 3 (기존 `/chatgpt/mcp` 및 `/mcp` 주소에 쓰기 도구 즉시 추가)**: 공개 중인 ChatGPT `1.1.0` 및 심사 대기 중인 Claude 제출본(`#242`)의 설명과 달라진다 → **기각하고 `/chatgpt/v2/mcp`(및 향후 `/v2/mcp`)로 버전 경로 분리**.

---

## 플랫폼별 반영

| 대상 | 변경과 소스 경로 | 검증 조건 | 상태와 근거 |
| --- | --- | --- | --- |
| **API** | `ChatGptOAuthService.java`, `PublicAiOAuthService.java`(`DEFAULT_SCOPES = ["timeline.read"]` 분리, `chatgpt_oauth_authorization_codes.scopes` 선택 동의 저장, `refresh_token` 권한 승격 차단), `ChatGptTimelineController.java`·`PublicAiTimelineController.java`(`TMDB\|KAKAO\|GOOGLE_BOOKS` 및 `TitleRepository.resolveExternalTitle` ISBN 통합 카탈로그 검색, 위젯 `confirmToken` 서명·일치 검증, `AccountWriteLock` 원자적 `WISHLIST` 추가, `*_WISHLIST_WRITE_ENABLED` 킬스위치) | `scope` 생략·체크 해제·갱신 시 `timeline.read`만 발급, `confirmToken` 누락/만료/불일치 시 `+0/+0건`, `KAKAO`↔`GOOGLE_BOOKS` 동일 ISBN 검색·저장 중복 `+0/+0/+0건`, 타 기기 첫 증분 `pull` `1건` → 다음 증분 `pull` `0건`(신규·기존 작품 각각), 킬스위치 `false` 시 기발급 토큰 `503` + `+0/+0건`, `Verify API` 통과 | 기획 보완 제출 ([#326](https://github.com/chawon/ott/issues/326)) · 본부 검토 중 |
| **Web/PWA · 원격 MCP** | 기존 `/chatgpt/mcp`·`/mcp` 읽기 전용 1개 도구 불변 유지 + 신규 `/chatgpt/v2/mcp`(향후 `/v2/mcp`) 분리, v2 승인 화면 `allowWishlistWrite`(기본 `OFF`), 위젯 전용 `_meta.uiCandidates` `confirmToken` 클릭 전달(미지원 시 `wishlistDraftUrl` 폴백), `app/[locale]/timeline/page.tsx`(`?status=WISHLIST`), `QuickLogCard.tsx`(`quick_status=WISHLIST`) | `/mcp` 및 `/chatgpt/mcp` 기존 1개 읽기 도구 회귀 통과 + `/chatgpt/v2/mcp` 후보 열람만 할 때 저장 `0건`·위젯 판본 클릭 시에만 `+1/+1건`·초안 폴백 및 닫기 `0건`·KO/EN 라이트/다크 검증, `Verify Web` 통과 | 기획 보완 제출 ([#326](https://github.com/chawon/ott/issues/326)) · 본부 검토 중 |
| **ChatGPT용 ottline (`1.2.0` 후보)** | OpenAI 포털 차기 버전 `mcp.json`을 `https://ottline.app/chatgpt/v2/mcp`로 지정(공개판 `1.1.0`은 `/chatgpt/mcp` 무변형 유지), 심사 데모 계정 보호 대조 수행 | `1.1.0` 무영향, `Reviewer sign-in` 담기 `OFF`/`ON` 양방향 및 아래 **`Demo-Main` 쓰기 시험 전후 12건 무결성 대조** 통과 | `1.1.0` 운영 중 · `1.2.0` 일정은 본부 결정 대기 |
| **공용 `/mcp` (Claude `#242`)** | 심사 제출 주소 `https://ottline.app/mcp`는 **변경 없음(읽기 전용 도구 1개 유지)**. `#242` 심사 완료 후 본부 결정 시에만 `/v2/mcp` 검토 | `#242` 심사 기간 중 `/mcp` 도구 수(`1개`), `readOnlyHint: true`, 승인 화면 읽기 전용 안내 불변 확인 | `#242` 심사 대기 보호 |
| **Android · iPhone · iPad · Windows · macOS** | 클라이언트 변경 없음 (`V33` `GET /api/sync/pull`로 `WISHLIST` 기록 수신) | 타 기기 첫 증분 `pull` 해당 기록 ID `1건` → 다음 정상 증분 `pull` `0건` 확인 | 기존 동기화 계약 즉시 호환 |
| **확장 프로그램 · 토스 인앱** | 해당 없음 | 변경 없음 | **명시적 미지원** ([채널 전략](v2-channel-strategy.md)) |

---

## 출시와 복구

- **채널별 기존 도구·권한을 유지하면서 차기 버전을 검증·출시하는 절차**:
  1. **1단계 — API 선배포 (쓰기 스위치 기본 `false` 안전 상태)**: `DEFAULT_SCOPES` 분리, ISBN 판본 통합 카탈로그 검색, `confirmToken` 검증 기반 `WISHLIST` 저장, 채널별 서버 쓰기 스위치(`CHATGPT_WISHLIST_WRITE_ENABLED=false`, `PUBLIC_AI_WISHLIST_WRITE_ENABLED=false`)를 포함한 검증된 `main` 전체 SHA로 API를 먼저 배포하고 기존 `1.1.0` 및 Claude `/mcp` 토큰의 조회·갱신 무영향을 확인한다.
  2. **2단계 — 동일 SHA Web 배포 및 기존 공개·심사 주소 무변형 대조**: 같은 `main` SHA로 Web을 배포한 직후, 기존 `https://ottline.app/mcp`(Claude `#242`)와 `https://ottline.app/chatgpt/mcp`(ChatGPT `1.1.0`)가 여전히 읽기 전용 도구 1개(`timeline.list_recent_logs`)와 `scopes_supported: ["timeline.read"]`만 반환하는지 먼저 대조한다.
  3. **3단계 — 분리 주소(`/chatgpt/v2/mcp`) 및 전용 검증 계정 실서버 검증**:
     - `PUBLIC_AI_WISHLIST_WRITE_ENABLED=false`를 유지해 Claude `#242` 심사 중 공용 채널 쓰기를 닫아 둔다.
     - 본부 승인 후 `CHATGPT_WISHLIST_WRITE_ENABLED=true`로 `/chatgpt/v2/mcp`만 열고 **전용 임시 검증 계정**에서 ① 온보딩(`local_sync` 포함) 완료 및 타 기기 기준 `pull`(`cursor_0`) 분리 후 후보 조회 시 `+0/+0`, ② 위젯 판본 클릭(`confirmToken`) 신규/기존 작품 저장 시 `+1/+1` 및 타 기기 첫 증분 `pull` `1건` → 다음 증분 `pull` `0건`, ③ `confirmToken` 누락·만료·불일치 및 `KAKAO`↔`GOOGLE_BOOKS` 동일 ISBN 중복 요청 시 `+0/+0`을 검증한 뒤 임시 검증 데이터를 정리한다.
  4. **4단계 — 심사 전용 데모 계정(`Demo-Main`) 보호 및 쓰기 시험 전후 무결성 확인 기준**:
     - 기존 읽기 심사 데모 계정 `Demo-Main`의 **12건 기준 자료**(영화 4·시리즈 4·책 4, 표지 12/12, 9건 합성 `note`/`place`/`occasion`, 2건 미입력 `Soul`·`Project Hail Mary`, `sort="history"` 최상단 `아몬드`, `place="THEATER"` + `occasion="FAMILY"` = `Inside Out 2`)는 내부 QA 쓰기 시험에 사용하지 않는다.
     - 외부 심사 안내(`Reviewer instructions`)에서는 ① 기존 12건은 모두 활성 기록이므로 담기 요청 시 `already_recorded`로 보호되어 수정되지 않음을 안내하고, ② 신규 담기 시험은 12건 외 지정 미기록 예시 작품(영화 1편·책 1권, 반복 심사 시에도 `already_wishlist` 멱등 성공 반환)으로 수행하도록 지정한다.
     - **쓰기 시험 전후 `Demo-Main` 읽기 자료 대조 기준**: 시험 전과 시험 후 각각 `Demo-Main`에 대해 ① 기존 12건 각 기록의 `(id, titleId, status, rating, note, ott, watchedAt, place, occasion, updatedAt)` 값과 각 기록의 `watch_log_history` 건수가 **변경 `0건`(1:1 일치)**인지, ② 읽기 심사 쿼리(`sort="history"` 최상단, 매체별 4건 필터, 장소·상황 필터) 응답이 그대로 유지되는지 대조하고, 심사 종료 직후 추가된 시험용 `WISHLIST` 행만 정리해 정확히 12건 기준 상태를 유지한다.
  5. **5단계 — 공식 게시 확인 후 안내 전환**: 실제 심사 승인과 디렉터리 게시(`Published`)가 확인된 직후에만 해당 채널의 공개 안내를 갱신한다.
- **비상 중단(롤백) 조치 및 기발급 `timeline.wishlist` 토큰의 서버 저장 중단 확인 기준**:
  1. **서버 저장 즉시 차단 (API)**: `CHATGPT_WISHLIST_WRITE_ENABLED=false`(또는 `PUBLIC_AI_WISHLIST_WRITE_ENABLED=false`) 전환 즉시 신규 `timeline.wishlist` 발급이 중단되고, **이미 발급되어 유효한 `timeline.wishlist` 액세스 토큰으로도 `POST /api/{chatgpt|ai}/timeline/wishlist`가 DB 잠금·조회 전에 `503 wishlist_write_disabled`로 거절**된다(동일 토큰의 `timeline.list_recent_logs` 읽기와 `refresh_token` 갱신은 유지).
  2. **도구 노출 차단 (Web)**: `/chatgpt/v2/mcp`의 `tools/list`에서 `timeline.add_wishlist`를 숨기고 캐시된 호출에도 서버 쓰기 없이 `wishlistDraftUrl` 초안 링크만 반환한다.
  3. **중단 검증 기준**: 스위치 `true`에서 발급해 둔 유효 `timeline.wishlist` 토큰으로 스위치 `false` 전환 후 MCP `tools/call` 및 백엔드 `POST /api/{chatgpt|ai}/timeline/wishlist`를 호출해 모두 `503 wishlist_write_disabled` 및 **`titles +0건`, `watch_logs +0건`, `watch_log_history +0건`**임을 확인하고, 같은 토큰의 `timeline.list_recent_logs`가 `200 OK`를 반환함을 확인한다.

---

## 출시 후 개선 판단

- **관찰 구간 및 제외 기준**: 채널별 공식 게시 확인 시점부터 **완료된 28일(KST)** 동안 운영자·QA·`Demo-Main` 심사 계정을 제외하고 집계한다(검색어 원문이나 개인 작품 제목은 분석 이벤트에 수집하지 않고 동의 여부·매체 종류·결과 상태 `created`/`already_wishlist`/`already_recorded`/`confirm_in_ottline`·귀환 UTM만 집계).
- **유지 · 개선 · 확장 판단 기준**:
  - 선택 동의율과 `ai_wishlist_saved` / `ai_wishlist_draft` 본 서비스 귀환이 유의미하게 확인되면, 2027년 1월 3순위 과제인 **완료 기록 보유자용 `아껴둔 작품 꺼내 보기`(`A-3`)** 및 `#242` 등재 완료 후 공용 `/v2/mcp` 확대와 연결한다.
  - 담기 동의율이 낮거나 오등록 문의가 발생하면 즉시 서버 쓰기 스위치를 닫고 `wishlistDraftUrl` 본 서비스 초안 열기 방식으로 전환한다.
