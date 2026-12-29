# 어드민(`/admin`) 4탭 모바일 퍼스트 전면 개편 및 텔레그램 브리핑·딥링크 통합 관제실 (`#365`)

> 작성일: `2026-12-26` (KST, 본부 1~3차 검토 [`#issuecomment-8085433288`](https://github.com/chawon/ott/pull/366#issuecomment-8085433288) · [`#issuecomment-8085731646`](https://github.com/chawon/ott/pull/366#issuecomment-8085731646) · [`#issuecomment-8086593399`](https://github.com/chawon/ott/pull/366#issuecomment-8086593399) 및 실행 카드 `#367`~`#371` 반영) · 기준 `main`: [`75a94f7`](https://github.com/chawon/ott/commit/75a94f7fdc41d830120032b24c0f434d240b717d) (운영 API·Web `3afdfe4` 대조) · 담당 역할: **제품 기획 담당** ([기획 이슈 #365](https://github.com/chawon/ott/issues/365))
>
> 기준 문서: [데일리 운영 리포트 계획](../plan-daily-report.md) · [실사용 분석 지표 기준](../realistic-analytics-metrics.md) · [공통 API와 데이터 계약](../product-contracts.md) · [큐레이터 API 종료](api-curator-retirement-2026-11-22.md) · [2027년 1월 제품 계획](january-2027-product-plan-2026-12-06.md) · [월간 기록 달력과 회상 카드](monthly-calendar-and-recall-2026-11-24.md) · [이야기 티켓 공유](story-ticket-sharing-2026-12-06.md) · [AI 추천 위시리스트 담기](ai-mcp-wishlist-save-2026-12-20.md) · [전 플랫폼 문구 정합성](ux-copy-and-content-alignment-2026-12-06.md) · [DESIGN.md](../../DESIGN.md)

---

## 사용자 문제와 완료 조건

- **현재 동작과 운영 단절 문제 (운영 `3afdfe4` / `main` `75a94f7` 기준)**:
  1. **텔레그램 알림만 확인하고 웹 어드민으로 이어지지 않는 단절**:
     - [`DailyReportService.java`](../../apps/api/src/main/java/com/watchlog/api/service/DailyReportService.java)의 매일 09:00 KST 알림은 전일 하루 수치만 나열해 **직전 7일 일평균 대비 증감 흐름**, **플랫폼별 구분과 AI 활동**, **출시 관찰 기능 시그널**, **미답변 문의 건수**를 알 수 없고, 웹 어드민으로 이동하는 인라인 링크 버튼이 없다. K8s도 정상일 때조차 Pod별 줄글이 길게 붙는다.
     - [`FeedbackTelegramNotifier.java`](../../apps/api/src/main/java/com/watchlog/api/service/FeedbackTelegramNotifier.java)의 새 문의 알림은 영문 enum(`BUG` 등)과 문의 본문 미리보기·`user` 식별자 일부를 평문 메시지로 보내는 반면, 정작 **작성 환경(플랫폼·앱 버전·언어)**과 **인증 후 해당 스레드를 바로 여는 링크(`/admin/feedback?thread=<id>`)**가 없다.
     - 14일·28일 출시 후 판정 현황을 주간 단위로 점검하는 **주간·출시 판정 브리핑**이 없으며, 동일 브리핑의 자동·수동 발송 중복 방지 및 타임아웃 구분 기준도 정의되어 있지 않다. *(참고: 배포 알림 발송 경로 격리 선행 작업은 [`PR #372`](https://github.com/chawon/ott/pull/372)로 완료되었으며 앱 내 브리핑·문의 알림만 본 변경안에서 다룬다.)*
  2. **웹 어드민 `통계`([`apps/web/app/admin/analytics/page.tsx`](../../apps/web/app/admin/analytics/page.tsx))의 판정 사각지대 및 모수 혼재**:
     - 화면에 **조회 기간 전환 버튼이 아예 없고** 허용 쿼리도 `7·30·90·180일`(`overview` 내부는 최대 90일)뿐이라 1월 제품 계획의 표준 판정 창인 **완료일 기준 `14일`·`28일` 및 종료일(`end=YYYY-MM-DD`) 조회가 불가능**하다.
     - 백엔드([`AdminAnalyticsController.java`](../../apps/api/src/main/java/com/watchlog/api/web/AdminAnalyticsController.java))의 **월간 달력·회상 28일 고정 집계(`/internal/admin/analytics/calendar?end=`)**, **사용자 기록 이전 현황(`/internal/admin/analytics/migration-status`)**, **원본 이벤트 필터(`eventName`, `platform`)**가 웹 UI에 연결되어 있지 않다. 또한 네이티브 달력 분리([`#344`](https://github.com/chawon/ott/issues/344) · [`PR #348`](https://github.com/chawon/ott/pull/348))는 아직 운영 반영 전인데, 수집 전 항목과 실제 `0건`을 구분하는 표시 규칙이 없다.
     - `12/30`~`01/19` 관찰 기준일이 도래하는 12월 신규 기능(홈 `아껴둔 이야기` `#304`·`#305`, `/about` 스토어 클릭 `#175`·`#261`, AI 연결·질문 복사·위시리스트 `#226`·`#326`, 이야기 티켓 수신자 `viewerRole=recipient` 전환 `#250`, 첫 기록 책 표지 레일 `#256`, 연말 결산 `#197`)을 속성·분모별로 판독할 전용 보드가 없다.
     - 일반 이벤트 호환값(`twa`, `pwa`, `ios_native`)에서 설치형 Web(`installState=pwa_installed` 또는 `clientVersion=web`), 명시적 네이티브 런타임(`windowsRuntime=native`, `androidRuntime=native`), 런타임 단서가 없는 구버전이 구분되지 않고, `#169` 반영 전 웹 신규 익명 가입이 포함된 `login_success`가 단서 없이 `기기 연결`로 표시된다.
  3. **웹 어드민 `문의함`([`AdminFeedbackConsole.tsx`](../../apps/web/components/AdminFeedbackConsole.tsx))의 호환·상태 전이 결손**:
     - 상단에 `종료` 필터 탭이 있으나 백엔드([`AdminFeedbackController.java`](../../apps/api/src/main/java/com/watchlog/api/web/AdminFeedbackController.java), [`FeedbackService.java`](../../apps/api/src/main/java/com/watchlog/api/service/FeedbackService.java), [`FeedbackThreadEntity.java`](../../apps/api/src/main/java/com/watchlog/api/domain/FeedbackThreadEntity.java))에 스레드를 **`CLOSED`(종료)하거나 재개(`OPEN`)하는 API·버튼이 없어** 영구 `0건`이다.
     - 사용자 측([`FeedbackController.java`](../../apps/api/src/main/java/com/watchlog/api/web/FeedbackController.java))에도 기존 스레드에 추가 답글을 남기는 API가 없고, 첫 페이지(`limit=100`) 밖 문의를 `?thread=<id>`로 직접 열거나 미존재 ID 진입 시 다른 문의를 잘못 선택하지 않도록 막는 안전장치가 없다.
  4. **중복 리포트 메뉴 및 공개 공간(`함께`) 최소 안전장치 부재**:
     - [`/admin/report`](../../apps/web/app/admin/report/page.tsx)는 어제 하루로만 고정되어 있고, 상단 내비게이션([`layout.tsx`](../../apps/web/app/admin/layout.tsx))에 현재 탭 강조와 미답변 배지가 없다.
     - 유일한 사용자 공개 공간인 **`함께`(`discussions` · `comments`)에 스팸·부적절 댓글이 올라왔을 때 개인 기록·댓글 순번을 건드리지 않고 공개 피드·상세·기록 후 연결에서 일관되게 숨길 관리 도구**가 없다.

- **인수 단위 분리 (나머지 탭 완성을 기다리지 않고 단계별 검증·반영)**:
  - **1차 인수 단위 (`Slice 1 · 최우선 검증` — 완료일 기준 판정 수치 & 해당 문의 바로 열기·상태 완결)**:
    1. **완료일(`end=YYYY-MM-DD`) 기준 14·28일 판정 집계 및 출시 보드**: `/admin/analytics` 상단 기간·종료일 컨트롤, 각 카드의 실제 KST 완료 날짜 구간 명시, 달력 28일 고정 구간 및 `#344` 네이티브 미수집(`미측정`) 분리 표시, 실제 송신값 기반 일반/설치형 Web(`installState` 미포함 이벤트 포함)·네이티브·`분류 미확인` 분해 및 `AI 활동` 별도 분리, 독립 분모 부재(`추정 불가`)·기간 일부(`부분 수집`)·`미측정(수집 전)` vs `0건` 구분. *(참고: `2026-12-30`은 관찰 기준일이며 출시 강제 기한이 아니다. 홈 개편 `#304`·`#305`의 관찰 첫날은 `12/17`이므로 첫 14일 전체 `12/17~12/30`은 `end=2026-12-31`에 조회하며, 새 화면 배포 전이라도 기존 집계 확인 가능 범위와 미측정 항목을 나누어 판정한다.)*
    2. **문의 바로 열기(`?thread=<id>`)·종료/재개 및 사용자 추가 답글**: 기존 `GET /internal/admin/feedback/threads` 배열 응답 보존 + 필터·커서·건수 전용 신규 경로 분리, Cloudflare Access 인증 후 원래 경로·쿼리 복귀 및 첫 페이지 밖 단건 직접 열기(미존재 `404` 시 다른 문의 자동 선택 금지), 관리자 답변·답변 후 종료·단순 종료(`CLOSED`)·재개(`OPEN`), 사용자 추가 답글(저장 후 종료된 문의의 동일 요청 재시도 `200` vs 종료 후 신규 답글 `409` 구분, `409` 작성 내용 보존, 재시도 중복 저장·알림 `0건`), 본문·계정 식별자를 제외한 최소 정보 문의 알림(격리 수신기 검증, Web 경로 준비 전 새 버튼 비활성).
  - **2차 인수 단위 (`Slice 2 · 통합 관제 확장` — 운영자 연결 코드 통합 제외(최우선) · `개요` 통합 홈 · `함께 관리` 공개 댓글 숨김/복구 · 브리핑 발송 전환)**:
    1. **비공개 Secret 기반 운영자 기록 연결 코드(복수) 전 경로 통합 제외 및 병합 방향별 귀속·소급 규칙 (`2차 첫 순서`)**: 승인된 비밀 저장소로만 주입하는 `ANALYTICS_EXCLUDED_PAIRING_CODES`(다중 코드·로그/응답/공개 카드 미노출)를 고정 `EXCLUDED_ADMIN_ID`·`CHATGPT_REVIEW_PAIRING_CODE`와 단일 제외 계정 집합으로 묶어 어드민 분석 전 경로(`overview` 전 요약·플랫폼·차원, `acquisition`, `launches`, `calendar`, `migration-status`, `events`, `curated`)와 기존 일일 보고(`GET /internal/admin/report/daily`, `watch_logs` 신규 기록 수 포함)에 일관 적용하고, [`AuthService.mergeUsers`](../../apps/api/src/main/java/com/watchlog/api/service/AuthService.java) 4방향(`일반→일반`, `일반→제외`, `제외→제외`, `제외→일반`) 규칙과 원자적 롤백을 보장한다.
    2. **`개요`(`/admin`) 통합 홈 및 일일 보고 날짜 조회 확장(`GET /internal/admin/report/daily` 유지 + `?date=` 2차 확장)**: 오늘·어제·7일·28일 스코어카드 통합, 과거 일자 리포트 내 실시간 인프라/운영 상태(`K8s Pod·리소스·API 기동 버전` · `현재 미답변 문의 수`)와 누적 분석 현황(`사용자 기록 이전 현황 /migration-status`, 시스템 DB 스키마 배포 상태와 구분)의 조회 시각(`generatedAt` KST) 분리 명시, 브리핑 자동·수동 중복 발송 방지 및 타임아웃(`DELIVERY_UNKNOWN`) 자동 재발송 차단.
    3. **`함께 관리`(`/admin/together`) 공개 댓글 소프트 숨김·복구**: 공개 목록·최소 댓글 수·상세·미리보기·기록 후 연결 조회([`DiscussionConnectionRepository.java`](../../apps/api/src/main/java/com/watchlog/api/repo/DiscussionConnectionRepository.java)) 전 경로 일관 반영 및 개인 기록·이력·동기화·댓글 순번 불변 검증.
    4. **운영 알림 버튼(`days`+발송 기준 `end` 고정 전달)·주간 브리핑 활성화**: 동일 SHA의 API·Web 배포 및 실제 경로 확인 완료 후 별도 승인으로 활성화한다(기획 검증 · 구현 착수 · 실제 발송/배포 승인은 각각 분리).

- **동작을 확인할 시나리오와 기대 결과**:
  1. **완료일 기간 경계 · 합성 요청 12건(이벤트 vs 실행 세션) · 부분 수집/추정 불가 구분**: `end=2026-12-30`, `days=14` 조회 시 공통·유입은 `2026-12-16 ~ 2026-12-29 (KST 완료 14일)`, 달력은 `2026-12-02 ~ 2026-12-29 (KST 완료 28일 고정)`으로 표시되며, 관찰 첫날이 `12/17`인 홈 카드만 혼재일(`12/16`)을 빼고 `12/17 ~ 12/29` 13일 `partial_window`로 표시되다가 `end=2026-12-31`에서 `12/17 ~ 12/30` 완료 14일 전체(`measured`)가 된다. 일반 브라우저·설치형 Web 각 1세션에서 `app_open` 1건과 `installState`가 없는 5종 이벤트(`together_open`·`home_wishlist_click`·`ai_prompt_copy`·`calendar_open`·`story_ticket_open`) 각 1건씩 총 12건을 보내면 **이벤트 `12건`(`web 6` + `pwa_web 6`, 미확인·누락 `0건`), 실행 세션 `2건`**으로 집계되고, 티켓 열기만 단독 발생한 세션은 티켓 수신 지표에만 남고 실행 세션을 만들지 않는다. 독립 전체 분모가 없는 홈 클릭·익명 AI 복사 전환율은 `추정 불가(not_estimable)`로 표시하고 행동 건수는 유지한다.
  2. **기존 문의 목록 배열 호환 및 첫 페이지 밖 `?thread=` 직결**: 기존 `GET /internal/admin/feedback/threads`는 JSON 배열을 그대로 반환해 구 Web 롤백 시에도 `items.find(...)`가 정상 동작한다. 새 Web에서 `/admin/feedback?thread=<id>`(또는 `/ko/admin/feedback?thread=<id>`)로 진입해 인증을 마치면 첫 페이지 밖 스레드라도 단건 조회로 즉시 열리고, 존재하지 않는 UUID(`404`)일 때는 다른 스레드를 자동 선택하지 않고 미발견 안내만 표시한다.
  3. **문의 소유권·저장 후 종료 재시도 vs 종료 후 신규 답글 구분**: 소유권 불일치(타인 계정)는 키·상태와 무관하게 `404`(저장·알림 `0건`)다. 본인 답글이 저장된 뒤 응답만 유실되고 그사이 관리자가 `CLOSED`로 종료한 경우 같은 `clientMessageId`·같은 본문 재시도는 **`200 OK`(현재 `CLOSED` 상태와 기저장 메시지 반환, 추가 저장·알림 `0건`)**로 복구되고, 종료 후 처음 도착한 답글은 **`409 feedback_thread_closed`(저장·알림 `0건`, 입력 본문 보존)**로, 같은 키에 다른 본문은 **`409 feedback_idempotency_mismatch`(저장·알림 `0건`)**로 구분된다.
  4. **공개 댓글 숨김·복구 전 경로 일관성 및 개인 데이터 불변**: 마지막 공개 댓글 1건을 숨기면 공개 목록(`latest`/`all`, `minComments` 필터 포함)·상세 댓글·미리보기·기록 후 연결 조회(`findConnectionId`)에서 모두 즉시 제외되고, 복구하면 다시 나타난다. 숨김과 복구 전후로 작성자의 `watch_logs`·`watch_log_history`·`sync/pull` 전달 건수는 **변경 `0건`**이며, 기존 댓글의 `author_name` 순번과 이후 신규 댓글 순번(`comment_seq`)도 변하지 않는다.
  5. **최소 정보 알림·발송 기준 `end` 보존·타임아웃 격리**: 문의 알림에는 제목·본문·`userId`가 포함되지 않는다. 브리핑 버튼에는 발송 기준 `end`가 함께 전달되어 `12월 30일` 브리핑을 `31일` 이후에 열어도 동일한 완료 구간이 표시되며, 전송 응답 타임아웃(`DELIVERY_UNKNOWN`)은 자동 재발송하지 않는다.
  6. **관리자 보안·추적 격리 경계**: 4개 탭과 모든 `/admin/api/*` 프록시는 Cloudflare Access 뒤에서 동작하며 브라우저 번들·캐시·공유 링크·일반 분석에 관리자 토큰이나 문의 본문이 남지 않고 제품 추적·PWA 스크립트가 로드되지 않는다(`admin-boundary.test.mjs` 통과).
  7. **복수 운영자 기록 연결 코드 전 경로 제외 · 병합 4방향(이벤트·기록 출처 분리) · 이전율 동일 집합**: `ANALYTICS_EXCLUDED_PAIRING_CODES` 등록 계정의 활동은 보존 중인 식별·연결 근거(`user_id`, 서버 전용 병합 제외 출처, 또는 보존 기간 `180일` 이내 제외 근거 행과 연결된 `client_id`·`session_id`)가 존재하는 범위에서 과거 `end` 조회(집계 구간 `[from, to)` 불변)를 포함해 `overview`·`acquisition`·`launches`·`calendar`·`migration-status`·`events`·`curated`·`report/daily` 전 경로에서 **`0건`**으로 제외된다(참조·연결 근거가 모두 소실된 기존 행 및 `180일` 만료 행 제외, 클라이언트 전송 `properties` 동명 속성은 제외 근거 불인정). 운영자가 첫날 1편·일반 사용자가 다음 날 다른 1편을 저장한 뒤 `제외→일반` 병합하면 도메인 기록·이력·소유권(`#358`)은 모두 보존되되 **첫날 신규 기록 `0건` · 다음 날 첫 저장 계정 `1명` · 기록 2건 이상 계정 `0명`**으로 집계되고, 같은 작품 병합 시 일반 대상의 기존 대표 기록은 계속 집계된다. `/internal/admin/analytics/migration-status`에서 적격 기록 2건 계정 1명과 1건 계정 1명이 각각 이전을 완료하면 분모 `1`·분자 `1`(**`100.0%`**)로 집계되고(일별 완료 건수는 별도 집계, 분모 `0`일 때는 `0.0` 및 화면 `대상 계정 없음 (0명)` 표시), 병합 실패 시에는 트랜잭션 전체가 원자적으로 원복된다.

- **담당 및 배정된 실행 카드**:
  - **기획 담당**: 제품 기획 담당 ([#365](https://github.com/chawon/ott/issues/365), **1차 완료 · 2차 보완 연결**)
  - **운영 담당**: 배포 알림 발송 격리 선행 작업 **완료** ([`PR #372`](https://github.com/chawon/ott/pull/372) · [`#365#issuecomment-8085690979`](https://github.com/chawon/ott/issues/365#issuecomment-8085690979)); 운영 시크릿 값은 승인된 비밀 저장소에서만 다루며 비공개 운영 카드에도 코드 원문·계정 식별자 없이 설정 절차와 확인 결과만 기록
  - **API**: [#367](https://github.com/chawon/ott/issues/367) (**높음 · 대기** — 1단계에서 Web에 한·영 요청/응답 예시와 구버전 호환 표 선전달, 검토 가능한 단위로 PR 분리)
  - **Web/PWA**: [#368](https://github.com/chawon/ott/issues/368) (**높음 · 대기** — 선행 `#367` 예시 수신 후 관리자 화면과 사용자 문의함을 나누어 검증)
  - **네이티브 차기 정기 업데이트 후속 (보통 · 대기, 이번 Web 출시 비차단)**: [Android #369](https://github.com/chawon/ott/issues/369) · [Apple 공통 #370](https://github.com/chawon/ott/issues/370) *(Apple `2.0.6` 보완 제출과 분리하여 현행 제출 상태 유지, iPhone·iPad·Mac 각각 확인)* · [Windows #371](https://github.com/chawon/ott/issues/371)

---

## 공통 목표와 플랫폼 차이

- **[기능 기준표](../feature-matrix.md) 관련 항목 및 4대 불변식**:
  - 관련 항목: `2. 기록 저장·수정·이력` · `4. 동기화·오프라인` · `6. 함께 공개 이야기·댓글` · `9. 문의·도움말` · `10. 언어·접근성·상태 안내`.
  - **불변식 1 — 단방향 최소 정보 알림 + 준비 완료 후 딥링크 활성화**: 텔레그램 `getUpdates` polling이나 외부 공개 webhook은 도입하지 않는다. 문의 알림에는 처리에 필요한 최소 비식별 메타데이터만 담아 문의 원문·계정 식별자의 외부 메신저 전송을 배제하며, 웹 딥링크 버튼은 대상 Web 경로 배포·검증 완료 전까지 비활성화한다.
  - **불변식 2 — 완료일(`KST`) 경계 명시 및 `미측정` vs `0건` · `AI` vs `기기` 분리**: 판정 지표는 종료일(`end`) 직전 완료된 KST 일자 구간(`[end - days, end)`)을 사용하고 각 카드에 실제 달력 날짜 범위(`YYYY-MM-DD ~ YYYY-MM-DD`)를 표시한다. 수집 전이거나 플랫폼 미반영인 항목을 `0`으로 표시하지 않으며, 런타임 미전송 구버전은 `분류 미확인`으로, 원격 AI(MCP) 활동은 기기 사용자 합계 밖의 독립 영역으로 분리한다.
  - **불변식 3 — 기존 배열 API 보존 및 문의 경합·재시도 안전성**: 기존 `GET /internal/admin/feedback/threads` 배열 응답과 구버전 클라이언트의 메타데이터 미전송 문의 호환을 100% 유지한다. 종료(`CLOSED`)와 추가 답글 경합 시 `409`로 무음 덮어쓰기를 막고 사용자 작성 내용을 보존하며, 재시도 시 중복 저장·중복 알림은 `0건`이어야 한다.
  - **불변식 4 — `함께` 소프트 숨김의 전 경로 일관성 및 개인 기록·순번 불변**: 공개 댓글 숨김(`comments.hidden_at`)은 공개 피드·최소 댓글 수·상세·미리보기·기록 후 연결 조회에 동일하게 적용하되, 개인 기록(`watch_logs`), 수정 이력(`watch_log_history`), 동기화(`sync_delivery`), 토론방 행(`discussions`), 댓글 작성자 순번(`author_name` / `comment_seq`)은 일절 변경하지 않는다.

- **플랫폼별 지원 범위와 허용된 차이**:
  - **Web `/admin/*` (관리자 전용)**: 한국어 단일 로케일(`locale="ko"`), 라이트 테마(`#F8F6F2` · `#FFFFFF` · `#1E4D8C`), 360px 모바일 및 PC 반응형 4탭 제공.
  - **사용자 문의함 (`Web/PWA #368` 즉시 반영 · `Android #369` / `Apple #370` / `Windows #371` 차기 정기 업데이트 후속)**: 현행 설치된 네이티브 앱(`Android 2.0.12`, `Apple 2.0.5` 및 보완 중인 `2.0.6`, `Windows 2.0.7.0`)은 변경 없이 문의 작성·목록·상세 조회·종료 상태 수신이 호환되며, 스레드 내 추가 답글과 선택 진단 정보 전송은 `#367` 계약 확정 뒤 차기 정기 업데이트에서 반영한다(**허용된 단계적 차이**).
  - **`함께` 공개 피드 (5대 플랫폼 공통 즉시 적용)**: 서버 공개 조회 쿼리 일관 필터로 기존 설치 앱에서도 다음 조회 시 숨김·복구가 즉시 반영된다.
  - **은퇴한 큐레이터 보관 계약 유지**: [`AdminCuratedContentController.java`](../../apps/api/src/main/java/com/watchlog/api/web/AdminCuratedContentController.java) 및 `/internal/admin/analytics/curated` 읽기 전용 보관 계약([`api-curator-retirement-2026-11-22.md`](api-curator-retirement-2026-11-22.md))은 유지하고, 미사용 웹 BFF 프록시(`apps/web/app/admin/api/curated-contents/[[...path]]/route.ts`)만 정리한다.

---

## 공통 계약

### 1. 조회 기간 · 모수 · 미수집(`미측정`) 분리 계약 (`API #367` · `Web #368`)

#### 1-1. 종료일(`end`) 기반 KST 완료일 구간 및 엔드포인트별 지원 기간 표

- **완료일 구간 정의 (`end=YYYY-MM-DD`, KST `Asia/Seoul`)**:
  - 판정 조회에서는 항상 종료 경계일 `end`(`YYYY-MM-DD`, 기본값 = 조회 시점 KST 오늘 `today`, 허용 범위 `end <= today`, 미래 날짜는 `400`)를 명시한다.
  - `end`가 지정된 경우 집계 반열린 구간은 **`[end - days일 00:00 KST, end 00:00 KST)`**이며, 화면 카드에는 실제 포함된 KST 완료 날짜인 **`(end - days) ~ (end - 1) (KST 완료 {days}일)`**을 함께 표시한다.
    - 예시 (`end=2026-12-30`):
      - `days=14` → 집계 `[2026-12-16 00:00, 2026-12-30 00:00) KST` → 카드 표기 **`2026-12-16 ~ 2026-12-29 (KST 완료 14일)`**
      - `days=28` → 집계 `[2026-12-02 00:00, 2026-12-30 00:00) KST` → 카드 표기 **`2026-12-02 ~ 2026-12-29 (KST 완료 28일)`**
  - **기존 호출 하위 호환**: `end`가 생략된 기존 `GET /internal/admin/analytics/overview?days=30` 및 `acquisition?days=30` 호출은 구 Web 호환을 위해 기존 동작(`today - (days - 1) 00:00 KST` ~ 현재 시각 `now`)을 그대로 유지한다.

| 집계 엔드포인트 / 보드 영역 | 허용 `days` 및 `end` 계약 | 상단 기간 바(`7·14·28·30·90·180일`) 선택 시 동작 및 화면 기간 표시 규칙 |
| --- | --- | --- |
| **공통 활동·도달 개요**<br>`GET /internal/admin/analytics/overview` | `days ∈ {7, 14, 28, 30, 90, 180}` (`overview` 상한을 이벤트 보관 기한 180일로 정렬), `end?: YYYY-MM-DD` | 선택한 `days`와 `end`의 완료 구간 **`(end - days) ~ (end - 1)`**을 섹션 헤더에 표시. 개요 탭의 `오늘(진행 중)` 창은 완료일 구간과 섞지 않고 `오늘 00:00 ~ 조회 시각(진행 중)`으로 분리 표기 |
| **유입 이후 기록 연결**<br>`GET /internal/admin/analytics/acquisition` | `days ∈ {7, 14, 28, 30, 90, 180}`, `end?: YYYY-MM-DD` | 선택한 `days`와 `end`의 완료 구간 **`(end - days) ~ (end - 1)`**을 동일 표시 |
| **출시 기능 판정 보드 (신설)**<br>`GET /internal/admin/analytics/launches` | **`days ∈ {14, 28, 30}` 전용**, `end: YYYY-MM-DD` (필수 또는 기본 `today` KST; `7·90·180` 요청 시 `400 unsupported_launch_window`) | 출시 판정은 표준 관찰 창(`14일`·`28일`, 보조 `30일`)만 지원한다. 상단에서 `7·90·180일`을 선택한 경우 이 보드는 임의 기간 숫자를 섞어 그리지 않고 **`"출시 기능 판정은 완료 14일·28일(보조 30일) 기준만 제공합니다"`** 안내와 `[완료 14일 보기]` · `[완료 28일 보기]` 전환 버튼만 표시한다. 지원 기간 선택 시 각 기능 카드마다 실제 집계 날짜 범위를 표시 |
| **월간 달력·회상 28일 판정**<br>`GET /internal/admin/analytics/calendar` | **`days` 파라미터 없음 (완료 28일 고정)**, `end?: YYYY-MM-DD` (+ [`#344`](https://github.com/chawon/ott/issues/344)/[`PR #348`](https://github.com/chawon/ott/pull/348) 반영 후 `platform?`) | 상단에서 `14일`이나 `90일`을 선택하더라도 달력·회상 카드는 항상 `end` 직전 **고정 완료 28일 `(end - 28) ~ (end - 1)`**(예: `end=2026-12-30`이면 **`2026-12-02 ~ 2026-12-29 · 완료 28일 고정`**)을 카드 헤더에 명시해 14일 수치와 혼동을 차단 |
| **원본 이벤트 탐색기**<br>`GET /internal/admin/analytics/events` | `days ∈ {1..90}` (최대 90일 유지), `end?: YYYY-MM-DD`, `eventName?`, `platform?`, `limit<=500` | `180일` 선택 시 탐색기 헤더에 `원본 이벤트 조회는 최근 완료 90일까지 지원합니다`를 명시하고 `[end - 90, end)` 범위로 조회 |

#### 1-2. 실제 송신값 기준 플랫폼 분해(이벤트 행 vs 실행 세션 분리) · AI 모수 분리 · `미측정` vs `0건` 구분

1. **기기 플랫폼 세그먼트 상호 배타 분류 규칙 (`overview.resolvedPlatforms` · 별도 식별자/속성 추가 수집 불필요)**:
   - 기존 `platforms`(`web`, `pwa`, `twa`, `ios_native`) 배열은 하위 호환용으로 유지하고, 새 UI는 실제 클라이언트 송신 코드([Web 일반/축약 전송 `analytics.ts`](../../apps/web/lib/analytics.ts#L319-L450), [Windows `OttlineApiClient.cs`](../../apps/windows-native/src/Ottline.Core/Remote/OttlineApiClient.cs#L1816-L1844), [Android `OttlineRepository.kt`](../../apps/android-native/app/src/main/java/app/ottline/data/OttlineRepository.kt#L2510-L2535), [Apple `OttlineRepository.swift`](../../apps/apple-core/Sources/OttlineCore/Data/OttlineRepository.swift#L1923-L1945))에 맞춰 **명시적 네이티브 런타임 신호를 최우선으로 두고 위에서 아래 순서(`CASE WHEN ... END`, 첫 일치 분기 확정)로 평가**한다.
   - 특히 Web·설치형 Web은 `together_open`, `home_wishlist_click`, `ai_prompt_copy`, `calendar_*`/`recall_*`, `story_ticket_*` 전송 시 `installState`를 생략하고 `platform`(`"web"|"pwa"|"twa"`)과 `clientVersion="web"`만 보낸다([`AnalyticsService.java`](../../apps/api/src/main/java/com/watchlog/api/service/AnalyticsService.java#L160-L164)에서도 `story_ticket_*`의 `clientVersion="web"` 유지). 반면 네이티브 앱(`Windows`·`Android`·`Apple`)은 앱 버전 문자열을 `clientVersion`으로 보내고 `"web"`을 쓰지 않는다. 따라서 추가 속성 수집 없이 현행 컬럼만으로 아래 1~10순위로 모든 이벤트 행을 누락·오분류 없이 1회씩 분류한다:

| 평가 우선순위 (첫 일치 확정) | 실제 송신값 판정 조건 (`platform` · `client_version` · `properties`) | 확정 단일 분류 버킷 (`1회 집계`) | 비고 (축약 이벤트 포함 및 중복 방지 근거) |
| --- | --- | --- | --- |
| **1순위** | **`platform="web"`** (`installState` 유무 무관) | `web` (**Web 브라우저**) | `app_open`(`installState="browser"`)뿐 아니라 **`installState`가 없는 일반 Web의 함께 진입·아껴둔 이야기 클릭·AI 복사·달력·티켓 이벤트 모두 포함** |
| **2순위** | `platform="windows_native"` 또는 (`platform="pwa"` 이고 `windowsRuntime="native"`) | `windows_native` (**Windows 앱**) | 명시적 `windowsRuntime="native"` 최우선 매칭 (`installState="ms_store_native"`, `clientVersion="2.0.x"`) |
| **3순위** | `platform="pwa"` 이고 `windowsRuntime` 없음(`null`/빈 값) 이며 (**`installState="pwa_installed"` 또는 `client_version="web"`**) | `pwa_web` (**설치형 Web · PWA**) | Windows 등 모든 OS의 `pwa_installed` 시작 행은 물론, **`installState`가 생략된 설치형 Web의 5종 축약 이벤트(`platform="pwa"`, `client_version="web"`)도 미확인으로 빠지지 않고 여기에 1회 집계** |
| **4순위** | `platform="pwa"` 중 2·3순위에 해당하지 않는 나머지 (`windowsRuntime`·`pwa_installed`·`client_version="web"` 모두 없음) | `pwa_unclassified` (**분류 미확인 · pwa**) | 단서 부족 구버전/비표준 이벤트 |
| **5순위** | `platform="android_native"` 또는 (`platform="twa"` 이고 **`androidRuntime="native"`**, `installState="twa"` 동시 포함) | `android_native` (**Android 앱 · 네이티브**) | Android 앱은 `installState="twa"`를 함께 보내므로 5순위에서 `androidRuntime="native"`로 먼저 확정 |
| **6순위** | `platform="twa"` 이고 `androidRuntime` 없음(`null`/빈 값) 이며 (`installState="twa"` 또는 `androidTwaSignal` 존재 또는 `client_version="web"`) | `android_twa` (**Android 앱 · 구 TWA**) | 웹 기반 구 TWA의 `app_open` 및 `installState`가 생략된 축약 이벤트 분리 |
| **7순위** | `platform="twa"` 중 5·6순위에 해당하지 않는 나머지 (런타임·TWA·`client_version="web"` 신호 모두 없음) | `twa_unclassified` (**분류 미확인 · twa**) | 단서 부족 구버전 이벤트 |
| **8순위** | `platform="macos_native"` 또는 (`platform="ios_native"` 이고 `lower(osFamily)="macos"`) | `macos_native` (**macOS 앱**) | Mac 네이티브 분리 (`deviceType="desktop"`) |
| **9순위** | `platform="ios_native"` 이고 (`lower(osFamily) IN ("ios", "ipados")` 또는 (`osFamily` 미전송이고 `lower(deviceType) IN ("mobile", "tablet")`)) | `ios_ipados_native` (**iPhone · iPad 앱**) | Apple 공통 코드에서 iPad도 `osFamily="ios"`(`deviceType="tablet"`)로 송신함을 반영 |
| **10순위** | `platform="ios_native"` 중 8·9순위에 해당하지 않는 나머지 (`osFamily`·`deviceType` 모두 없음) | `apple_unclassified` (**분류 미확인 · Apple 구버전**) | 단서 부족 초기 빌드 분리 |

2. **이벤트 행(`events`)과 실행 세션(`appOpenSessions`)의 계산 분리 및 복수 시작 행 선택 순서**:
   - **이벤트 행(`events`)**: 조회 구간 `[from, to)`의 모든 행을 위 1~10순위로 분류해 행마다 해당 버킷에 `1건`으로 집계한다.
   - **실행 세션(`appOpenSessions`)**: 기존 [`AnalyticsMetricsQuery.java`](../../apps/api/src/main/java/com/watchlog/api/service/AnalyticsMetricsQuery.java#L59-L76) 기준 그대로 **`event_name = 'app_open'`이 있는 `app_open_session_key`만 한 번** 센다. **`story_ticket_open`만 단독 발생한 수신 세션(또는 `app_open` 없이 발생한 `ai_prompt_copy` 등)은 이벤트 수와 해당 기능 지표(티켓 수신 열람 세션 등)에는 남기되 앱 실행 세션(`appOpenSessions`)은 만들지 않는다(`0건`)**.
   - **동일 `app_open_session_key`에 복수의 `app_open` 시작 행이 있을 때의 선택 순서**: 같은 `app_open_session_key` 안의 `event_name = 'app_open'` 행들을 **`① 확정 분류 버킷(`*_unclassified`가 아닌 행) 우선 → ② `occurred_at ASC` → ③ `created_at ASC` → ④ `event_id ASC`** 순으로 정렬해 **첫 번째(`ROW_NUMBER() = 1`) 대표 시작 행의 버킷 1곳에만** 실행 세션 `1건`을 배정한다(전 플랫폼 버킷의 `appOpenSessions` 합 == 전체 `appOpenSessions` 보장).
   - **합성 요청 12건 검증 기대값**: 일반 브라우저 1세션(`app_open` 1건 + `together_open`·`home_wishlist_click`·`ai_prompt_copy`·`calendar_open`·`story_ticket_open` 각 1건 = 6건)과 설치형 Web 1세션(동일 6건) 실행 시 **`web`: 이벤트 `6건` · 실행 세션 `1건`**, **`pwa_web`: 이벤트 `6건` · 실행 세션 `1건`**, **`*_unclassified` 및 누락: `0건`**, **전체 합계: 이벤트 `12건` · 실행 세션 `2건`**이다(여기에 `app_open` 없는 티켓 단독 열람 1세션이 추가되면 티켓 수신 세션만 `+1`이 되고 실행 세션은 `2건`을 유지).
   - **다기기 고유 행위자(`actor_key`)**: 기간 내 여러 기기를 함께 쓴 사용자는 실제 활동한 각 플랫폼 버킷에 1회씩 집계되고, 전체 고유 행위자는 중복 제거 총계(`qualifiedActors`)로 별도 표시한다.
3. **외부 AI 연결·도구 활동(`ChatGPT` · `공용 MCP`) 분리 및 `미측정` / `부분 수집` / `추정 불가` vs `0건` 구분**:
   - 원격 MCP/OAuth 활동은 기기 `resolvedPlatforms` 및 `qualifiedActors` 합계에 합산하지 않고 별도 독립 카드(`외부 AI 연결·MCP 활동`)로만 표시한다.
   - 각 지표는 `availability: "measured" | "partial_window" | "not_collected" | "not_estimable"`(및 `collectedFrom`, `reasonCode`)을 함께 반환해 `not_collected`는 `0` 대신 **`미측정 (수집 전)`**, 독립 전체 분모가 없는 전환율은 **`추정 불가`**(관찰된 행동 건수는 유지), 조회 시작일이 관찰 시작일보다 앞선 경우는 **`부분 수집 ({collectedFrom}부터)`**, 전체 구간 수집이 활성화된 `measured`에서 발생이 없을 때만 **`0건` / `0명`**으로 표시한다.

#### 1-3. 출시 기능 판정 보드(`/launches` 및 `calendar`) 지표 정의 — 분모 · 성공 행동 · 제외 조건

모든 항목은 선택된 종료일 직전 완료 구간(`[end - days, end) KST`, 달력은 고정 완료 28일)에서 **통합 제외 계정 집합(`excluded_accounts`: 고정 관리자 `EXCLUDED_ADMIN_ID` ∪ `CHATGPT_REVIEW_PAIRING_CODE` ∪ 비공개 Secret `ANALYTICS_EXCLUDED_PAIRING_CODES`) 및 해당 계정과 연결된 익명 클라이언트·세션, QA·합성 검증(`test:true`)을 공통 제외**한다(세부 규칙은 `1-4` 참조). 독립적으로 관찰 가능한 전체 분모가 없는 항목은 억지 전환율을 계산하지 않고 전환율을 `not_estimable`(`추정 불가`)로 표시하며 관찰된 행동 건수만 유지한다.

| 출시 기능 / 기준 카드 | 실제로 관찰 가능한 분모 (관찰 모수) | 성공 행동 (분자 · 관찰 건수 유지 범위) | 제외 조건 · `partial_window` · `not_estimable` 경계 |
| --- | --- | --- | --- |
| **① 월간 달력 & 회상 카드**<br>[`#176`](https://github.com/chawon/ott/issues/176) · [`#323`](https://github.com/chawon/ott/issues/323) · [`#344`](https://github.com/chawon/ott/issues/344)<br>*(완료 28일 고정)* | • **달력**: `calendar_entry_impression` 고유 actor<br>• **회상**: 동일 `policyVersion`·`complete=true`로 자격이 확인된 `recall_eligibility`(`eligible`) 고유 actor (`ineligible`·`unknown` 별도 표기) | • **달력**: `calendar_open` → `calendar_month_change` · `calendar_day_select` 고유 actor<br>• **회상**: 같은 적격 `evaluationId`에 연결된 `recall_impression` → `recall_detail_open` 고유 actor | • `#344`(`PR #348`) 운영 수신 확인 전 네이티브 4종은 `not_collected`(`미측정`) 표시 |
| **② 이야기 티켓 공유**<br>[`#250`](https://github.com/chawon/ott/issues/250) · [변경안](story-ticket-sharing-2026-12-06.md) | • **발송 측**: `story_ticket_share_sheet_open` 고유 actor/세션<br>• **수신 측**: **적격 수신 열람 세션**(`story_ticket_open` 중 `viewerRole='recipient'` 고유 `session_id`) | • **발송**: `story_ticket_issue` 및 `story_ticket_share` / `story_ticket_copy`<br>• **수신**: ① 감상처 이동(`story_ticket_watch_click`, `actionType`별), ② 초안 진입(`story_ticket_draft_open`), ③ **명시적 저장(`log_create` 적격 수신 세션)**과 **신규 첫 저장(`first_log_create` 적격 수신 세션)** 분리, ④ `감상처 이동 또는 명시적 저장` 도달 세션(동일 세션·재시도 중복 제거) | • **발송자 본인 확인(`viewerRole='sender_self'`)**, 메신저 미리보기 요청, 초안 취소(`저장 0건`) 제외<br>• 티켓 열람만 있는 세션은 수신 분모에만 남기고 앱 실행 세션(`appOpenSessions`)을 만들지 않음. 타 브라우저 본인 열람 미식별 한계 병기 |
| **③ 첫 기록 전후 홈 & ‘아껴둔 이야기’**<br>[`#303`](https://github.com/chawon/ott/issues/303) · [`#304`](https://github.com/chawon/ott/issues/304) · [`#305`](https://github.com/chawon/ott/issues/305) · [변경안](home-record-state-2026-12-16.md) | • **첫 저장 전환**: 대상 플랫폼(`Web/PWA` · `Android` 분리)의 실행 세션/클라이언트(`appOpenSessions` · `activeClients`) 및 첫 기록 온보딩 노출(`activation_impression`)<br>• **홈 ‘함께’ 진입 / ‘아껴둔 이야기’ 클릭 전환율 분모**: **독립 전체 분모 미수집 → 전환율 `not_estimable`(`추정 불가`)** ([`homeLinkAnalytics.ts`](../../apps/web/lib/homeLinkAnalytics.ts#L17-L34)에서 `recordState`는 ‘함께’를 클릭해 열 때만 전달되므로 전체 홈 방문자의 기록 보유 분포나 `아껴둔 이야기` 노출 모수를 역추정하지 않음) | • **첫 저장**: `first_log_create` 기기 이벤트 수·행위자 및 서버 DB 첫 기록 반영 건수(직전 동기간 비교)<br>• **관찰 행동 건수 유지**: `together_open`(`source=tab\|home_preview\|home_view_all` × `recordState=empty\|has_records` 별 건수·고유 actor) 및 `home_wishlist_click`(`titleType`별 건수·고유 actor) | • **관찰 첫날 `2026-12-17` KST (`12/16` 신·구 혼재일 제외)**: `end=2026-12-30`, `days=14` 조회 시 공통 기간(`12/16~12/29`)과 달력 28일은 유지하되 **홈 카드만 `12/17~12/29` 13일분 `partial_window`(`부분 수집 · 2026-12-17부터 13일분`)**로 표시하며, **`end=2026-12-31`, `days=14`에서 `12/17~12/30` 완료 14일 전체(`measured`)**를 조회함<br>• 미적용 플랫폼(Apple·Windows) 제외 및 `#169` 귀속 한계 병기 |
| **④ 첫 방문 책 탭 표지 레일**<br>[`#253`](https://github.com/chawon/ott/issues/253) · [`#256`](https://github.com/chawon/ott/issues/256) · [변경안](first-log-book-popular-rail-2026-12-06.md) | • 기록 0건 온보딩에서 **`책` 탭을 연 고유 세션**(`activation_content_type_select` `contentType='book'` 또는 책 탭 노출 세션, `Web/PWA`) | • ① 표지 선택 초안 진입(`함께` 책 레일 vs 인기 도서 레일)과 직접 검색 진입(`activation_search_open`) 각각 집계<br>• ② 해당 경로에서 완료된 **도서 명시 첫 저장**(`first_log_create` `titleType='book'`, 세션당 1회) | • 초안 열기 후 취소(`저장 0건`), 같은 세션 내 다른 책 재선택·반복 클릭의 중복 첫 저장 귀속 제외 (`collectedFrom=2026-12-19`, 이전 날짜 포함 시 `partial_window`) |
| **⑤ `/about` 기기별 스토어 안내**<br>[`#175`](https://github.com/chawon/ott/issues/175) · [`#261`](https://github.com/chawon/ott/issues/261) · [`storeAcquisition.ts`](../../apps/web/lib/storeAcquisition.ts) | • 각 스토어의 매칭 일반 브라우저 노출 세션(`{android_play\|ios_appstore\|macos_appstore\|windows_store}_cta_impression`, `placement`별 구분) | • 해당 스토어 이동 클릭 세션(`*_cta_click`, `targetDevice`별 분해) | • 비매칭 OS의 디렉터리 열람·임베디드·기설치 컨텍스트 제외 (`collectedFrom=2026-12-20`)<br>• 스토어 클릭을 실제 설치·네이티브 첫 기록으로 간주하지 않고 분리 판독(`#169`) |
| **⑥ AI 채팅 복사 · 원격 연결 · 위시리스트**<br>[`#226`](https://github.com/chawon/ott/issues/226) · [`#326`](https://github.com/chawon/ott/issues/326) · [`#338`](https://github.com/chawon/ott/issues/338) | • **익명 AI 복사(`ai_prompt_copy`) 전환율 분모**: **독립 전체 분모 미수집 → 전환율 `not_estimable`(`추정 불가`)** ([`account/page.tsx`](../../apps/web/app/%5Blocale%5D/account/page.tsx#L799-L810)에서 `userId`/`clientId` 없이 실행 시점에만 익명 전송되며 `내 공간` 전체 방문자 분모 이벤트가 없음)<br>• **원격 연결**: 서버 OAuth 신규 승인 계정(연결 당시 `>=1편` 보유 집단 vs 신규 `0편` 집단 분리; **7일 내 첫 저장 분모는 `end` 기준 7일 관찰이 끝난 신규 `0편` 연결 계정**)<br>• **위시리스트(`#326`)**: v2 쓰기 활성화 이후 승인/검색 계정 | • **익명 AI 복사**: 관찰된 `ai_prompt_copy` 실행 건수(`success` · `includeContext`별 건수) 유지<br>• **원격 연결**: 실제 MCP 조회 계정 · 7일 이후 재조회 계정 · 신규 `0편` 계정의 귀환 방문(`utm_*` 세션 별도) 및 7일 내 직접 저장/동기화 계정<br>• **위시리스트**: 신규 `WISHLIST` 저장 계정 및 `ai_wishlist_saved`/`ai_wishlist_draft` 귀환 세션 | • 심사 데모(`Demo-Main` 등), 기존 `0편` 계정의 단순 재연결 제외<br>• 원격 연결 코호트 중 `end` 기준 7일 미경과 계정은 7일 내 첫 저장 분모에서 제외(또는 `partial_window` 병기)<br>• `#326` 운영 쓰기 활성화 전 직접 저장 지표는 `not_collected`(`미측정`) 표시 |
| **⑦ 2026 연말 결산 카드**<br>[`#194`](https://github.com/chawon/ott/issues/194) · [`#197`](https://github.com/chawon/ott/issues/197) | • **내부 실행**: 결산 노출 actor(`year_end_recap_impression` / `year_end_recap_notice_impression`)<br>• **외부 유입**: 결산 캠페인 UTM 유입 세션 | • **내부**: 카드 생성(`year_end_recap_card_generate`) · 이미지 저장(`_download`) · 공유(`_web_share`) 고유 actor<br>• **외부 유입**: 유입 세션 중 명시 첫 기록 저장 세션(`firstLogSessions` / `year_end_recap_first_record`) | • 공식 외부 캠페인 게시 전후 구간을 분리해 판독 |

#### 1-4. 비공개 Secret 기반 운영자 기록 연결 코드(복수) 전 경로 통합 제외 · 병합 4방향 및 소급 근거 규칙 (`운영 비밀 저장소` · `API #367` 2차 첫 순서)

1. **비밀 저장소 격리 및 통합 제외 계정 집합(`excluded_accounts`)**:
   - 환경변수 **`ANALYTICS_EXCLUDED_PAIRING_CODES`**(Spring 프로퍼티 `analytics.excluded-pairing-codes:`, 기본값 빈 문자열)는 쉼표(`,`) 또는 공백/줄바꿈으로 구분된 0개 이상의 `users.pairing_code`(기록 연결 코드)를 받아 `trim()`·빈 항목 제거·중복 제거 후 조회 시점 `users` 테이블에서 `id`로 해석한다(일치하는 계정이 없거나 비어 있으면 오류 없이 건너뜀).
   - 제외 계정 집합 `excluded_accounts`는 **`고정 관리자 UUID(EXCLUDED_ADMIN_ID)` ∪ `chatgpt.review-pairing-code` 해석 계정 ∪ `analytics.excluded-pairing-codes` 해석 계정**의 합집합으로 단일화한다.
   - **시크릿·식별자 비노출 불변식**: 운영 값은 승인된 비밀 저장소에서만 다루며, 기록 연결 코드 원문과 해석된 `user_id`는 애플리케이션 로그, 예외 메시지, API 응답, 공개 이슈, 저장소 커밋/설정 파일은 물론 비공개 운영 카드에도 적지 않는다(카드에는 설정 절차와 확인 결과만 기록).
2. **실제 조회 경로 기준 전 내부 집계 일관 적용 (`eligible_watch_logs` 공통 기준 · `report/daily` · `migration-status` 동일 집합)**:
   - **적격 분석 기록(`eligible_watch_logs`) 공통 정의**: 도메인 기록·이력·소유권·동기화([`#358`](https://github.com/chawon/ott/issues/358))는 그대로 유지하되, 분석 쿼리에서는 **`(log.user_id is null or log.user_id not in (excluded_accounts))` 이고 서버 전용 운영자 병합 제외 출처(`excluded_origin_log`, `1-4.3` 참조)가 아닌 `watch_logs` 행만** 적격 분석 기록으로 인정한다. 이 단일 기준을 **`report/daily` 일일 신규 기록 수, `launches` 첫 저장 계정(후보 기록과 그 이전 기록 `earlier` 검색 양쪽 모두), `migration-status` 기록 2건 이상 계정 분모** 세 곳에 동일하게 적용한다.
   - 1차([`PR #376`](https://github.com/chawon/ott/pull/376))에서 일부 완료일 보드에만 부분 연결되었던 제외 규칙을 아래 실제 엔드포인트 전체로 통일한다:
     - `GET /internal/admin/analytics/overview`: `end` 지정·미지정 공통 요약(`period` · `today` · `last7Days` · `last30Days`) + **`resolvedPlatforms` · 하위 호환 `platforms` · `deviceTypes` · `osFamilies` · `browserFamilies` · `installStates` · `domains` · 앱 버전/빌드 차원 집계 전체**
     - `GET /internal/admin/analytics/acquisition`: `end` 지정·미지정 공통 요약 · 채널/소스/랜딩/로케일/캠페인 차원 · 일별 추이 · `orphanConversionSessions`
     - `GET /internal/admin/analytics/launches`: 7종 카드 `analytics_events` 집계 + **`eligible_watch_logs` 기반 `firstSavedAccounts`**(구간 `[from, to)` 내 후보 기록과 `created_at < from` 이전 기록 `earlier` 존재 여부를 모두 `eligible_watch_logs` 안에서만 판정하고 해당 계정 `test=true` 제외) + ChatGPT/공용 AI `firstOAuthApprovals`(`approval.user_id ∉ excluded_accounts` 및 `test=true` 제외)
     - `GET /internal/admin/analytics/calendar`: `end` 지정·미지정 공통 고정 28일 집계
     - **`GET /internal/admin/analytics/migration-status` ([`AnalyticsService.adminMigrationStatus`](../../apps/api/src/main/java/com/watchlog/api/service/AnalyticsService.java#L892-L927) · [`AdminMigrationStatusDto.java`](../../apps/api/src/main/java/com/watchlog/api/dto/AdminMigrationStatusDto.java) — 사용자 로컬 기록 이전 현황, 시스템 DB 스키마 배포 상태와 별도)**:
       - **대상 계정 집합 및 분모(`totalActiveUsers`)**: `eligible_watch_logs` 중 `user_id is not null` 기준으로 **적격 기록 `count(*) >= 2`를 보유한 계정 집합 `eligible_active_users`**를 먼저 확정한 뒤 그 계정 수를 `totalActiveUsers`로 둔다.
       - **동일 집합 내 완료 고유 계정(`migratedUsers`, 분자) 및 분모 `0` 표시**: 적격 `migration_complete` 이벤트(`user_id is not null`, `properties->>'test' is distinct from 'true'`, 서버 전용 운영자 제외 출처 없음, `user_id not in (excluded_accounts)`)를 남긴 계정 중 **`user_id ∈ eligible_active_users`(분모 집합에 속하는 계정)만 고유 계정 수로 집계**한다(`notMigratedUsers = totalActiveUsers - migratedUsers`, `0.0% <= migrationRate <= 100.0%`). 기록 2건 계정 1명과 기록 1건 계정 1명이 각각 이전을 완료한 경우 **분모 `1` · 분자 `1` (`100.0%`, `200%` 초과 원천 차단)**이 되며, 분모가 비었을 때(`totalActiveUsers == 0`) API는 `migratedUsers = 0, notMigratedUsers = 0, migrationRate = 0.0`을 반환하고 화면에는 **`대상 계정 없음 (0명)`**(`—`)으로 구분 표시한다.
       - **전체 이전 완료 일별 건수(`recentMigrations`, 최근 14일)**: 분모(`>= 2건`) 집합 제한과 분리하여, 적격 `migration_complete` 전체 완료 이벤트 건수(기록 `1건` 계정 완료·중복 완료 포함, `AnalyticsObservation` 제외 조건 적용)를 KST 일자(`timezone('Asia/Seoul', occurred_at)::date`)별로 따로 집계한다.
     - `GET /internal/admin/analytics/events`(`adminRecentEvents` 원본 이벤트 탐색기: 동일 `AnalyticsObservation` 제외 조건 적용) 및 보관 경로 `GET /internal/admin/analytics/curated`
     - **`GET /internal/admin/report/daily` 및 `POST /internal/admin/report/daily/send` ([`AdminDailyReportController.java`](../../apps/api/src/main/java/com/watchlog/api/web/AdminDailyReportController.java#L13-L39))**: 기존 무파라미터 주소(`GET /internal/admin/report/daily` → 어제 KST 하루 리포트)를 그대로 유지하고 `?date=YYYY-MM-DD`는 2차 하위 호환 확장으로 구분한다. [`DailyReportService.buildInternalStats`](../../apps/api/src/main/java/com/watchlog/api/service/DailyReportService.java#L78-L95)의 이벤트 요약과 [`countCreatedLogs`](../../apps/api/src/main/java/com/watchlog/api/service/DailyReportService.java#L97-L105)(**`eligible_watch_logs` 기준** 구간 내 `created_at` 신규 기록 수), 그리고 2차 모닝/주간 브리핑 내부 집계에 동일한 제외 기준을 적용한다.
3. **계정 병합([`AuthService.mergeUsers`](../../apps/api/src/main/java/com/watchlog/api/service/AuthService.java#L245-L270)) 4방향(이벤트·기록 출처 분리) · 서버 전용 표식 · 원복 조건**:
   - **서버 전용 병합 제외 출처 저장소 (클라이언트 속성 주입 및 기존 자료 혼입 차단)**: 운영자 병합 제외 출처(`excluded_origin_event` · `excluded_origin_log`)는 **서버의 `AuthService.mergeUsers` 내부에서만 기록하는 서버 전용 컬럼 또는 보조 테이블**(예: `analytics_events`의 서버 전용 컬럼/보조 테이블 및 `analytics_excluded_watch_logs(watch_log_id)`, 도메인 `watch_logs`·이력·동기화 스키마는 불변)로 관리한다. 일반 이벤트 수집 경로([`AnalyticsService.trackEvent`](../../apps/api/src/main/java/com/watchlog/api/service/AnalyticsService.java#L155-L198))가 저장하는 클라이언트 `properties` JSONB(기존 적재 자료 및 클라이언트가 임의로 보낸 동명 속성 포함)는 운영자 병합 제외 근거로 절대 사용하지 않는다.
   - 일반 대상 계정의 기존 활동·첫 저장일·기록 수를 오염시키거나 무관한 일반 사용자의 과거 귀속을 바꾸지 않도록, 병합 시점 두 계정(`fromUserId`, `toUserId`)의 `excluded_accounts` 포함 여부에 따라 아래 4방향을 구분한다:

| 병합 방향 (`from` → `to`) | `mergeUsers` 내 서버 전용 분석 출처 처리 (`deleteById(from)` 직전) | 병합 후 이벤트·기록 집계 기대값 및 보존 경계 |
| --- | --- | --- |
| **① `일반 → 일반`**<br>(`!excluded(from)` → `!excluded(to)`) | • **이벤트**: 변경 없음(`0건`, FK `ON DELETE SET NULL`만 적용)<br>• **기록(`watch_logs`)**: 기존 `from` 기록에 이미 `excluded_origin_log`가 붙어 있던 재병합 행만 행 이동 시 그대로 유지(같은 작품 충돌 시 `to`의 기존 대표 기록이 비제외 출처이면 비제외 유지) | **무관한 일반 사용자의 과거 귀속 불변**(`RESOLVED_EVENTS_CTE` 현행 규칙 유지) 및 [`#358`](https://github.com/chawon/ott/issues/358) 기록·이력·삭제 기록·동기화 정상 보존 |
| **② `일반 → 제외`**<br>(`!excluded(from)` → `excluded(to)`) | • **이벤트**: `where user_id = from` 행을 제외 계정 `to`로 승계(`set user_id = to`)<br>• **기록**: 도메인 병합으로 `to`(`excluded_accounts`) 소유가 됨 | 연결 전 임시 계정(`from`)의 명시 이벤트(`client_id` 미포함·병합 후 미송신 기기 포함), 연결 `client_id`·`session_id` 익명 활동, `to`로 병합된 기록이 모두 제외됨. 공용 브라우저 타 명시 실계정은 보존 |
| **③ `제외 → 제외`**<br>(`excluded(from)` → `excluded(to)`) | • **이벤트**: `where user_id = from` 행을 살아남는 제외 계정 `to`로 승계(`set user_id = to`)<br>• **기록**: `to`(`excluded_accounts`) 소유로 제외 유지 | `from` 삭제 후에도 두 계정의 과거·이후 명시 이벤트, 연결 익명 활동, 병합 기록 모두 제외 상태 유지 |
| **④ `제외 → 일반`**<br>(`excluded(from)` → `!excluded(to)`) | • **이벤트**: **`to` 승계 금지(`user_id`를 `to`로 바꾸지 않음)**; `where user_id = from` 행을 서버 전용 `excluded_origin_event`로 기록 후 `from` 삭제(`user_id` → `NULL`)<br>• **기록(`watch_logs`)**: 도메인 소유권·이력 병합(`#358`)은 그대로 수행하되, **`from`에서 `to`로 행 자체가 이동(`setUserId(to)`, 소프트 삭제 기록 포함)하는 모든 `log.id`를 서버 전용 `excluded_origin_log`로 기록**한다. 단, **같은 작품 충돌로 일반 계정 `to`의 기존 비제외 대표 기록(`target`)에 합쳐지고 `from` 원본 `log`가 삭제될 때는 `target`을 제외 출처로 표시하지 않는다** | • **이벤트**: `excluded_origin_event` 행 자체와 그 `client_id`·`session_id`(`excluded_links`)가 계속 제외되므로 `from`의 과거 명시·익명 활동은 부활하지 않고, `to`의 명시 이벤트(`user_id = to`)는 정상 집계 유지.<br>• **서로 다른 작품 기록 기대값**: 운영자가 첫날 1편·일반 사용자 `to`가 다음 날 다른 1편 저장 후 `제외→일반` 병합 시 소유권은 2편 모두 `to`에 보존되되, 분석에서는 **첫날 신규 기록 `0건` · 다음 날 첫 저장 계정 `1명` · 기록 2건 이상 계정 `0명`**(운영자 출처 제외 대조군과 일치).<br>• **같은 작품 기록 기대값**: `to`가 이미 보유하던 비제외 대표 기록(`target`)은 계속 `eligible_watch_logs`로 집계되어 `to`의 원래 첫 저장일·기록 수가 보존됨(이후 재병합 시에도 동일). |

   - **실패 시 원자적 원복(롤백) 및 재시도 조건**: `AuthService.pair` → `mergeUsers(fromUserId, toUserId)` 전체(`writeLock.acquire(fromUserId, toUserId)` 잠금, 도메인 기록·이력·댓글·리액션 병합, 서버 전용 `excluded_origin_event`·`excluded_origin_log` 기록 및 이벤트 승계, 기기·계정 삭제)는 **단일 `@Transactional` 경계** 안에서 실행한다. 중간 실패 시 전체 롤백되어 부분 표식·부분 병합이 `0건`이어야 하며, 재시도 시에도 일반 사용자의 첫 저장일·기록 수와 `#358` 동기화가 동일하게 보존되어야 한다.
4. **소급 제외(`0건`)가 성립하는 근거 범위와 복원 불가 한계**:
   - **종료일(`end`) 이후 연결 근거의 역할 한정**: 조회 종료일(`end`, 즉 `to`) 이후에 확인된 제외 계정 이벤트(`excluded_accounts` 또는 서버 전용 `excluded_origin_event`)는 **해당 `client_id`·`session_id`의 제외 연결 여부(`excluded_links`)를 판정하는 데만 사용**하며, 각 쿼리의 집계 대상 기간 `[from, to)` 자체는 그대로 유지한다.
   - **근거가 있는 범위로 한정된 `'0건'` 소급 제외**: 조회 시점 DB에 보존된 데이터 중 ① `user_id ∈ excluded_accounts`, ② 서버 전용 병합 제외 출처(`excluded_origin_event` · `excluded_origin_log`), 또는 ③ `user_id IS NULL`이면서 현재 보존된 제외 근거 이벤트(①·②)와 동일한 `client_id`·`session_id`를 가진 이벤트에 한해 과거 `end` 조회에서도 `0건` 제외를 보장한다(같은 브라우저를 공유하는 다른 명시 실계정 `e.user_id is not null`은 항상 보존).
   - **소급 복원·제외 불가 경계 (`'0건'` 보장 범위 밖)**:
     1. **기존 병합(`ON DELETE SET NULL`)으로 참조가 이미 지워진 과거 행 중, 보존된 제외 근거 행과 이어지는 `client_id`·`session_id`(또는 병합 이전 기록 출처) 근거가 남아 있지 않은 행**은 개별 귀속을 사후 복원할 수 없다.
     2. **보존 기간 만료([`AnalyticsRetentionService.java`](../../apps/api/src/main/java/com/watchlog/api/service/AnalyticsRetentionService.java#L16-L45), `created_at` 기준 `180일` 경과 자동 삭제)**: 이미 정리된 과거 이벤트로부터는 연결 근거를 역추적할 수 없으므로 클라이언트·세션 연결 소급은 조회 시점 보존 중인 `180일` 범위 안의 근거로 한정된다.
     3. **식별자 미수집 순수 익명 단독 이벤트**(비로그인 단독 `story_ticket_open` · `ai_prompt_copy` 등) 및 **외부 제3자 집계**(Cloudflare 트래픽 · GA4 잠정치)는 연결 코드 제외 대상이 아니다.

---

### 2. 문의함 하위 호환 · 첫 페이지 밖 직결 열기 · 경합 및 재시도 계약 (`API #367` · `Web #368` · 후속 `#369`~`#371`)

#### 2-1. 기존 배열 API 보존 및 확장 페이지 경로 분리
- **기존 경로 100% 보존 (무중단 롤백 보장)**:
  - `GET /internal/admin/feedback/threads?limit=100` → 기존과 동일하게 **JSON 배열(`FeedbackThreadSummaryDto[]`)**을 반환한다. `AdminFeedbackConsole.tsx` 구버전이 `items.find(...)`를 그대로 호출해도 오류 없이 동작한다.
  - `GET /internal/admin/feedback/threads/{id}` → 기존 단건 상세(`FeedbackThreadDetailDto`) 경로를 그대로 유지하되, 새 선택 필드(`closedAt`, `clientPlatform`, `appVersion`, `osFamily`, `locale`)만 하위 호환 추가한다.
- **확장 필터·건수·커서 전용 신규 경로 분리**:
  - **`GET /internal/admin/feedback/threads/page?status=ALL|OPEN|ANSWERED|CLOSED&category=QUESTION|BUG|IDEA|OTHER&q=&cursor=&limit=50`**
  - 반환 객체: `{ items: FeedbackThreadSummaryDto[], counts: { all, open, answered, closed }, nextCursor: string | null }`
  - 새 Web 어드민은 `/threads/page`를 사용하고, 기존 `/threads` 배열 엔드포인트는 변형하지 않는다.

#### 2-2. 인증 후 `?thread=<id>` 복귀 · 첫 페이지 밖 직접 열기 · 오선택 방지
- **경로·쿼리 보존**:
  - 텔레그램 링크는 표준 `/admin/feedback?thread={threadId}`를 사용한다. Cloudflare Access 인증 후 원래 URL(`/admin/feedback?thread={threadId}`)로 복귀하며, 로케일 접두 경로(`/ko/admin/feedback?thread=...`, `/en/admin/feedback?thread=...`)로 진입하더라도 `searchParams`를 유실하지 않고 `/admin/feedback?thread=...`로 보존 리다이렉트한다.
- **첫 페이지 밖 스레드 직접 열기 및 미발견(`404`) 시 오선택 차단**:
  - `?thread={threadId}`가 존재하면 목록(`/threads/page`) 첫 페이지 포함 여부나 기본 `OPEN` 필터 일치 여부와 무관하게 **단건 `GET /internal/admin/feedback/threads/{threadId}`를 직접 조회**해 상세 패널(모바일은 상세 화면)을 즉시 연다(목록 필터가 `OPEN`인데 해당 스레드가 `ANSWERED`/`CLOSED`이면 상단에 `선택한 문의 ({상태})` 컨텍스트를 표시하고 `← 목록으로` 복귀를 지원).
  - `threadId` 형식이 잘못되었거나 단건 조회가 **`404`를 반환한 경우, 목록 첫 번째 문의(`items[0]`)를 대신 자동 선택하지 않는다(`selectedId = null`, `detail = null`)**. 상세 영역에 `"요청하신 문의를 찾을 수 없습니다. 삭제되었거나 주소가 잘못되었을 수 있어요."` 안내와 `[전체 문의 목록 보기]` 버튼만 표시해 다른 문의에 오답변하는 사고를 막는다.
  - 관리자 인증·세션 만료(`401`/`403` 또는 Access 로그인 응답 감지) 시에는 빈 목록으로 오인되지 않게 `"관리자 인증이 만료되었습니다. 다시 인증한 뒤 이 문의로 돌아옵니다."` 안내와 현재 `?thread=` URL을 유지한 재진입 버튼을 표시한다.

#### 2-3. 상태 전이(`OPEN` · `ANSWERED` · `CLOSED`) · 동시 경합 · 재시도 멱등성
- **DB 추가 컬럼 (`Flyway additive nullable`)**:
  - `feedback_threads`: `closed_at TIMESTAMPTZ NULL`, `client_platform VARCHAR(32) NULL`, `app_version VARCHAR(64) NULL`, `os_family VARCHAR(32) NULL`, `locale VARCHAR(16) NULL`
  - `feedback_messages`: `client_message_id UUID NULL` + 부분 unique 인덱스 `(thread_id, client_message_id) WHERE client_message_id IS NOT NULL` (신규 스레드 생성용 `feedback_threads.client_thread_id UUID NULL` 부분 unique 인덱스 포함)
- **관리자 액션 유지 범위 및 최신 답글 확인 조건**:
  - 초안의 **`답변 보내기`**(`POST /internal/admin/feedback/threads/{id}/reply`, `closeAfterReply=false` → `ANSWERED`), **`답변 보내고 종료`**(`POST .../reply`, **`closeAfterReply=true` 유지** → 답변 저장과 동시에 `CLOSED`), **`문의 종료`**(`PATCH .../status` → `CLOSED`), **`다시 열기`**(`PATCH .../status` → `OPEN`) 4종을 모두 유지한다.
  - **`답변 보내고 종료`(`closeAfterReply=true`)**와 **`문의 종료`(`status="CLOSED"`)** 모두 요청에 화면이 마지막으로 확인한 `lastKnownMessageId`(선택, 웹 어드민은 항상 전송)를 함께 보낸다. 잠금 시점에 그 이후 도착한 새 `USER` 메시지가 존재하면 답변·종료를 모두 보류(`409 feedback_new_message_arrived`, 저장·상태 변경 `0건`)하고 관리자가 작성 중이던 답변 초안을 입력창에 보존한 채 최신 스레드를 먼저 갱신해 미확인 사용자 답글이 닫히는 일을 막는다.
- **사용자 추가 답글 평가 순서 (`소유권 확인 → 멱등 키·본문 대조 → 종료 상태 판정`) 및 결과 표**:
  - 클라이언트는 확인 가능한 진단 값만 선택 전송하고 미확인 값은 생략(`null`)하며, 문의 원문·식별자는 통계나 URL에 남기지 않는다.
  - `POST /api/feedback/threads/{id}/messages`는 `feedback_threads` 행 잠금(`SELECT ... FOR UPDATE`) 아래 **반드시 ① 소유권(`thread.userId == X-User-Id`) → ② `(thread_id, client_message_id)` 기존 저장 여부 및 정규화 본문 일치 여부 → ③ 현재 `thread.status == CLOSED` 여부** 순서로 판정한다:

| 시나리오 | 서버 판정 순서 (`feedback_threads` 행 잠금 기준) | HTTP 응답 | DB 저장 증감 | 텔레그램 알림 | 클라이언트 동작 |
| --- | --- | --- | --- | --- | --- |
| **1. 타인 계정 접근** (`thread.userId != X-User-Id`, 같은 `clientMessageId`를 보내더라도 동일) | **① 소유권 불일치** 즉시 차단 (키·상태 판정 진입 안 함) | **`404 Not Found`** | **`+0건`** | **`0회`** | 존재·상태 비노출 차단 안내 |
| **2. 답글 저장 성공 → 응답 유실 → 관리자 종료(`CLOSED`) → 본인 같은 요청 재시도** (동일 `threadId` + 동일 `clientMessageId` + 동일 정규화 본문) | ① 본인 확인 → **② 이미 저장된 동일 본인 메시지·본문 확인** (종료 전 정상 반영된 요청의 응답 복구이므로 현재 `CLOSED` 상태를 되돌리지 않음) | **`200 OK`** *(현재 `status: "CLOSED"` 및 기저장 메시지 포함 상세 반환)* | **`+0건`** | **`0회`** | 재시도 완료 처리 후 현재 종료 상태 상세를 그대로 표시 |
| **3. 같은 `clientMessageId`(`clientThreadId`)에 다른 본문 재전송** (본인 계정·스레드 상태 무관) | ① 본인 확인 → **② 기존 키의 정규화 본문 불일치 감지** (성공으로 간주하지 않음) | **`409 Conflict`** (`code: "feedback_idempotency_mismatch"`) | **`+0건`** | **`0회`** | 요청 충돌 안내 및 새 메시지 키로 재시도 유도 |
| **4. 종료(`CLOSED`)된 뒤 처음 도착한 신규 답글** (기저장 `clientMessageId` 없음) | ① 본인 확인 → ② 기저장 키 없음 → **③ `status == CLOSED` 확인** | **`409 Conflict`** (`code: "feedback_thread_closed"`) | **`+0건`** | **`0회`** | **사용자가 입력한 본문을 지우지 않고 그대로 보존**하며 종료 안내 및 `새 문의 남기기` 노출 |
| **5. 열려 있는(`OPEN` / `ANSWERED`) 스레드에 본인 신규 추가 답글** | ① 본인 확인 → ② 신규 키 → ③ 활성 스레드 확인 → 메시지 저장 + `status = OPEN`, `closed_at = null` | **`200 OK`** | 메시지 **`+1건`** | `[추가 문의 도착]` **`1회`** | 최신 스레드 상세 표시 및 입력창 초기화 |
| **6. 열려 있는 스레드에서 응답 유실 후 같은 요청 재시도** (종료 전) | ① 본인 확인 → ② 기저장 동일 본인 메시지·본문 확인 | **`200 OK`** | **`+0건`** | **`0회`** | 정상 완료와 동일하게 상세 표시 |
| **7. 사용자 추가 답글 직후 관리자가 구 화면에서 `문의 종료` 또는 `답변 보내고 종료` 클릭** (`lastKnownMessageId` 이후 새 `USER` 메시지 존재) | 관리자 토큰 확인 → 잠금 후 최신 `USER` 메시지 도착 감지 → 종료·답변 보류 | **`409 Conflict`** (`code: "feedback_new_message_arrived"`) | **`+0건`** (`OPEN` 유지) | **`0회`** | 관리자 작성 답변 초안을 보존한 채 최신 스레드 자동 갱신 및 확인 안내 |

---

### 3. `함께 관리` 공개 댓글 소프트 숨김 · 전 경로 일관성 계약 (`API #367` · `Web #368`)

- **DB 추가 컬럼 (`Flyway additive nullable`)**:
  - `comments`: `hidden_at TIMESTAMPTZ NULL`, `hidden_reason VARCHAR(120) NULL`
  - 가시 댓글 인덱스: `comments (discussion_id, created_at asc) WHERE hidden_at IS NULL`
- **관리자 API (`/internal/admin/together/*`, `X-Admin-Token`)**:
  - `GET /internal/admin/together/comments?visibility=VISIBLE|HIDDEN|ALL&locale=ko|en&q=&cursor=&limit=50` (전체 사용자 UUID 대신 마스킹 식별자 또는 비노출 원칙 적용, 캐시 금지 `Cache-Control: no-store`)
  - `PATCH /internal/admin/together/comments/{id}/visibility` (`{ "hidden": boolean, "reason"?: string }`) — 이미 같은 상태일 때 재호출해도 멱등 `200 OK` 반환.
- **공개 `함께` 전 경로 동일 필터 기준 (`c.hidden_at IS NULL`)**:
  1. **공개 목록 및 최소 댓글 수 ([`DiscussionRepository.findLatestIds`](../../apps/api/src/main/java/com/watchlog/api/repo/DiscussionRepository.java#L26-L41), `GET /api/discussions/latest`, `/all`)**:
     - `d.comment_seq` 대신 **실제 가시 댓글(`c.hidden_at IS NULL`) 수**를 기준으로 `count(visible c) >= 1` 및 `(:minComments IS NULL OR count(visible c) >= :minComments)`, `(:since IS NULL OR max(visible c.created_at) >= :since)`를 판정하고 `max(visible c.created_at) DESC`로 정렬한다.
     - [`DiscussionListItemDto.commentCount`](../../apps/api/src/main/java/com/watchlog/api/dto/DiscussionListItemDto.java#L19)에도 `d.comment_seq`가 아닌 **가시 댓글 수(`visibleCommentCount`)**를 반환해 목록 카드의 댓글 수와 상세 진입 시 실제 댓글 수가 일치하게 한다. 가시 댓글이 `0건`이 된 토론방은 공개 피드에서 즉시 제외된다.
  2. **토론 상세 · 작품별 조회 · 댓글 목록 · 미리보기 (`GET /api/discussions/{id}`, `GET /api/discussions?titleId=`, `GET /api/discussions/{id}/comments`)**:
     - 댓글 목록과 모든 미리보기는 `c.hidden_at IS NULL`만 반환한다. 작품의 모든 댓글이 숨김 처리되어 가시 댓글이 `0건`인 경우 `GET /api/discussions?titleId=`는 공개 대화가 없는 상태(`null`/빈 상태)와 동일하게 응답하고 `GET /api/discussions/{id}/comments`는 빈 배열 `[]`을 반환해 숨긴 본문이 어디에도 노출되지 않게 한다(단, 새 댓글 등록 `POST` 시에는 기존 `discussions` 행을 그대로 재사용한다).
  3. **기록 저장 후 공개 이야기 연결 조회 ([`DiscussionConnectionRepository.findConnectionId`](../../apps/api/src/main/java/com/watchlog/api/repo/DiscussionConnectionRepository.java#L13-L27))**:
     - `exists` 서브쿼리에 **`AND c.hidden_at IS NULL`**을 추가해 타인의 숨김 댓글만 남은 작품에서는 기록 저장 직후 `함께` 연결 배너가 뜨지 않게 한다.
- **마지막 공개 댓글을 숨겼다 복구해도 바뀌지 않는 4대 불변 항목**:
  1. 작성자의 개인 타임라인 기록(`watch_logs`) — **수정·삭제 `0건`**
  2. 기록 수정 이력(`watch_log_history`) — **추가·변경 `0건`**
  3. 기기 증분 동기화(`sync_delivery` / `GET /api/sync/pull`) — **전달 변화 `0건`**
  4. 댓글 작성자 순번(`comments.author_name`의 `작품명-N` 및 [`CommentRepository.findNextAuthorSeq`](../../apps/api/src/main/java/com/watchlog/api/repo/CommentRepository.java#L23-L28), `discussions.comment_seq`, `discussions` 행 자체) — 숨긴 행도 DB에 그대로 남으므로 기존 댓글 번호와 이후 새 댓글 번호가 밀리거나 재사용되지 않으며 `deleteEmptyDiscussions`를 호출하지 않는다.

---

### 4. 알림 최소 정보 · 발송 기준 `end` 고정 · 중복/타임아웃 분리 및 배포 순서 (`API #367` · `Web #368`)

| 알림 종류 | 발송 시점 / 중복 방지 키 | 포함 항목 (비식별·최소 정보 원칙) | 인라인 버튼 (`TELEGRAM_ADMIN_LINKS_ENABLED=true` 승인 후에만 부착 · **발송 기준 날짜 고정**) |
| --- | --- | --- | --- |
| **① 모닝 브리핑** | 매일 `09:00 KST` (`0 0 0 * * *` UTC) · `("DAILY", reportDate = D-1)` *(발송일 `end = D`)* | • 전일 완료 KST `[D-1, D)` 핵심 활동(행동 사용자·실행 세션·첫 기록·기록 사용자·DB 신규 기록 수·로그인/연결 `#169` 주의) 및 직전 7일 `[D-8, D-1)` 일평균 대비 증감<br>• 기기 플랫폼(실제 송신값 10버킷) 요약과 독립 분리된 외부 AI(MCP) 활동<br>• 관찰 중 기능 시그널(수집 전 항목은 `미측정`)<br>• 현재 `OPEN` 미답변 문의 수(`24h+` 경고) 및 K8s 상태(정상 시 `✅ 정상 [SHA]` 1줄 압축, 오류 시만 상세) | • `📊 어드민 개요` → `{base}/admin?date={D-1}`<br>• `🚀 출시 판정 보드` → `{base}/admin/analytics?days=14&end={D}`<br>• `📬 문의함` → `{base}/admin/feedback` |
| **② 주간 · 출시 판정 브리핑** | 매주 월요일 `09:05 KST` (`WEEKLY_REPORT_SCHEDULE_ENABLED=true` 승인 후) · `("WEEKLY", weekEnd = 월요일 YYYY-MM-DD)` | • 직전 완료 7일(`[weekEnd-7, weekEnd)`) 핵심 활동·플랫폼 비중 및 그 전주 7일 대비 증감, 직전 완료 28일(`[weekEnd-28, weekEnd)`) 요약<br>• 현재 활성 관찰 기능들의 완료 `14일` / `28일`(달력 고정 28일 명시, 미수집 항목 `미측정`) 판정 요약 | • `🚀 14·28일 출시 판정 보드` → `{base}/admin/analytics?days=28&end={weekEnd}`<br>• `📊 어드민 개요` → `{base}/admin?date={weekEnd-1}` |
| **③ 새 문의 · 추가 문의 알림** | 사용자 `createThread` / `addUserMessage` 커밋 직후 (`clientThreadId`·`clientMessageId` 재시도 시 재발송 없음) | • **문의 제목·본문·사용자 식별자(`userId`) 전면 제외**<br>• 알림 유형(`새 문의 도착` / `추가 문의 도착`) · 한글 카테고리(`[버그]`/`[질문]`/`[제안]`/`[기타]`) · 접수 시각(KST `MM/DD HH:mm`) · 선택 작성 환경(미전송 시 `환경 미상`) · 현재 미답변 누적 건수 | • `📬 인증 후 문의 열기` → `{base}/admin/feedback?thread={threadId}` |

1. **문의 알림 최소 정보 원칙 (문의 원문·계정 식별자 외부 전송 배제)**:
   - 새 문의 및 추가 문의 텔레그램 알림에서는 **문의 제목 원문, 문의 본문(`body`), 사용자 식별자(`userId` 앞 8자리 포함)**를 모두 제외한다. 실제 제목·본문·작성자 맥락은 Cloudflare Access 인증을 거친 웹 어드민 상세(`/admin/feedback?thread={threadId}`)에서만 확인한다.
2. **브리핑 버튼의 발송 기준 `end` / `date` 고정 전달 및 활성화 게이트**:
   - 브리핑을 발송 다음 날 이후에 열어보더라도 발송 당시와 동일한 완료일 집계 구간이 재현되도록, 모든 브리핑 인라인 URL에 `days`와 함께 **발송 기준 경계일 `end`(개요는 `date`)를 고정 포함**한다(예: `2026-12-30` 모닝 브리핑을 `12월 31일`에 열어도 `end=2026-12-30`이 전달되어 `12/16~12/29` 완료 14일과 `12/02~12/29` 달력 28일이 그대로 표시됨).
   - 새 웹 경로 인라인 버튼 부착(`TELEGRAM_ADMIN_LINKS_ENABLED`, 기본 `false`)과 주간 브리핑 자동 스케줄(`WEEKLY_REPORT_SCHEDULE_ENABLED`, 기본 `false`)은 코드 배포만으로 자동 켜지지 않게 분리하며, **API 선배포 구간**에는 실제 운영 수신처 발송 없이 격리 수신기로만 검증한다.
3. **브리핑 자동·수동 중복 발송 방지 및 타임아웃(`DELIVERY_UNKNOWN`) 분리**:
   - `(report_type, report_date)` 기준 발송 기록(`PENDING` → `SENT` | `FAILED_BEFORE_SEND` | `DELIVERY_UNKNOWN`)과 DB 잠금으로 동일 브리핑은 **자동 스케줄(다중 Pod·재기동 포함)과 일반 수동 발송을 통틀어 1회만 발송**한다.
   - 요청 전송 전 확정 실패(`FAILED_BEFORE_SEND`, 예: 설정 미비·연결 즉시 거절)와 달리, **HTTP 요청 전송 후 읽기 타임아웃·연결 끊김 등 실제 Telegram 수신 여부를 확신할 수 없는 불명확 오류는 `DELIVERY_UNKNOWN`으로 기록하고 자동 재시도·자동 재발송을 수행하지 않는다**(이미 전달된 메시지의 중복 발송 방지).
   - `SENT` 또는 `DELIVERY_UNKNOWN` 상태에서 일반 수동 발송 요청 시 추가 발송 없이 현재 상태(`already_sent` / `delivery_unknown_check_channel`, `추가 발송 0회`)를 반환하며, 운영자가 실제 채널 미수신을 확인한 뒤 명시적 확인(`force=true`)으로 요청한 경우에만 재발송한다.
4. **일일 보고 날짜 확장(`GET /internal/admin/report/daily` 유지 + `?date=YYYY-MM-DD` 2차 확장) 및 현재 상태 기준 시각 분리**:
   - 기존 `GET /internal/admin/report/daily`(무파라미터 시 어제 KST 하루 리포트 반환) 주소는 그대로 유지하고 `?date=YYYY-MM-DD`를 2차 하위 호환 확장으로 추가한다. 과거 날짜 리포트를 조회할 때 **해당 일자 확정 집계**(Cloudflare, GA4 잠정치, 내부 활동·도달·DB 신규 기록 수, 해당 일자 직전 7일 일평균 대비)는 선택한 `date`의 KST `[00:00, 다음 날 00:00)` 기준으로 표시한다.
   - 반면 과거 시점 값을 소급 저장하지 않는 **실시간 인프라·운영 상태**(K8s Pod·리소스·API 기동 버전, 현재 미답변 문의 `OPEN` 건수 — *시스템 DB 스키마 배포 상태는 API 기동/Flyway 검증 영역이며 사용자 로컬 기록 이전 현황인 `/internal/admin/analytics/migration-status`와 구분*)와 누적 분석 현황(`사용자 기록 이전 현황 /migration-status`)은 과거 날짜 당시 값으로 오해되지 않도록 섹션 제목과 배지에 **`조회 시점 현재 상태 ({generatedAt KST} 기준 · {date} 당시 스냅샷 아님)`**을 명시하고, 선택한 `date` 당일 신규 접수 문의 수(`createdOnDateCount`)와 `현재 미답변 건수(generatedAt 기준)`를 구분해 표시한다.
5. **운영 설정 관리 경계**:
   - 배포 알림 발송 격리 선행 작업은 [`PR #372`](https://github.com/chawon/ott/pull/372)로 완료되었으며, 시크릿 값은 승인된 비밀 저장소에서만 다루고 비공개 운영 카드에도 코드 원문·계정 식별자 없이 설정 절차와 확인 결과만 남긴다.

---

### 5. 웹 어드민 4탭 IA · 한/영 사용자 확정 문구표 ([`DESIGN.md`](../../DESIGN.md) 준수)

- **4탭 라우트 및 캐시·노출 차단**:
  - `1. 개요`(`/admin`, 기존 `/admin/report`는 `?date=` 보존 리다이렉트) · `2. 기능·유입 분석`(`/admin/analytics`) · `3. 문의함`(`/admin/feedback?thread=`) · `4. 함께 관리`(`/admin/together`).
  - 모든 어드민 페이지와 `/admin/api/*` 응답에는 `Cache-Control: no-store`와 `noindex`를 강제하고, 공유 링크 생성·제품 GA4/Clarity/자체 analytics 수집에서 관리자 경로와 문의 본문을 완전히 배제한다.
- **사용자 문의함([`FeedbackInbox.tsx`](../../apps/web/components/FeedbackInbox.tsx) 및 후속 네이티브 `#369`~`#371`) 한·영 확정 문구표**:

| 구분 / 위치 | 한국어 확정 문구 (해요체) | 영어 확정 문구 (`sentence case`) |
| --- | --- | --- |
| 사용자 문의 상태 배지 (`OPEN` / `ANSWERED` / `CLOSED`) | `확인 대기` / `답변 완료` / `종료` | `Waiting for review` / `Answered` / `Closed` |
| 사용자 스레드 추가 답글 입력 제목 | `추가 문의 남기기` | `Add a follow-up` |
| 사용자 스레드 추가 답글 입력 안내 (placeholder) | `답변 내용 중 더 궁금한 점이나 추가로 알려 주실 내용을 적어 주세요.` | `Share any follow-up details or questions about this reply.` |
| 사용자 스레드 추가 답글 전송 버튼 / 전송 중 | `추가 문의 보내기` / `보내는 중…` | `Send follow-up` / `Sending…` |
| 사용자 스레드 추가 답글 완료 안내 | `추가 문의를 남겼어요. 확인 후 다시 답변드릴게요.` | `Sent your follow-up. We’ll review it and reply again.` |
| 종료(`CLOSED`)된 문의 하단 안내 | `마무리되어 종료된 문의예요. 더 궁금한 점이 있으면 새 문의로 남겨 주세요.` | `This conversation is closed. Start a new message if you need more help.` |
| 종료된 문의 새 문의 이동 버튼 | `새 문의 남기기` | `Start a new message` |
| 전송 중 스레드가 종료된 경우 (`409` · **입력 본문 보존**) | `방금 종료된 문의라 여기에 답글을 덧붙일 수 없어요. 작성하신 내용은 그대로 두었으니 새 문의로 이어서 보내 주세요.` | `This conversation was just closed, so follow-ups can’t be added here. Your draft is still below—start a new message to send it.` |

- **어드민 내부 화면(`locale="ko"`) 표준 표기**:
  - 상단 4탭: **`개요`** · **`기능·유입 분석`** · **`문의함`** · **`함께 관리`** (현재 탭 `aria-current="page"` + 네이비 `#1E4D8C` 강조, 미답변 배지)
  - 표준 용어 및 상태 배지: `신규 로그 수 (DB)` → **`신규 기록 수 (DB)`**, `#169` 전 `기기 연결` → **`로그인·연결 (웹 신규 익명 포함)`** + 순수 기기 연결 **`추정 불가 (#169 분리 예정)`**, 미수집 항목 **`미측정 (수집 전)`**, 기간 불충분 **`부분 수집 ({날짜}부터)`**, 구버전 미식별 런타임 **`분류 미확인`**.

---

## 플랫폼별 반영

| 대상 | 변경과 소스 경로 | 검증 조건 | 상태와 근거 |
| --- | --- | --- | --- |
| **운영 담당 (비공개 운영 카드)** | 배포 알림 발송 격리([`PR #372`](https://github.com/chawon/ott/pull/372)) 및 운영 설정 관리; 2차에서 `ANALYTICS_EXCLUDED_PAIRING_CODES`를 승인된 비밀 저장소에만 주입 | 시크릿 원문·계정 식별자는 로그·응답·공개 이슈뿐 아니라 비공개 카드에도 적지 않고 설정 절차와 확인 결과만 기록 | **1차 선행 완료** ([`PR #372`](https://github.com/chawon/ott/pull/372)) · **2차 API 설정 연동 완료** |
| **API ([#367](https://github.com/chawon/ott/issues/367))** | 1차(배포 완료): `end` 직전 완료 KST `14·28일`(및 `overview`/`acquisition` 180일 정렬), 출시 판정 `/launches`(`14·28·30일` · 7종 분모/분자/제외 고정), 달력 고정 28일 및 `#344` 네이티브 `not_collected` 구분, 실제 송신값 10버킷(`pwa_installed`·명시 네이티브 우선·`분류 미확인`) 및 AI 모수 분리, 기존 `/threads` 배열 보존 + `/threads/page` 분리, 소유권 우선 확인·저장 후 종료 재시도 `200` vs 종료 후 신규 `409` vs 본문 불일치 `409`·`closeAfterReply` 최신 답글 확인, 최소 정보 문의 알림(격리 수신기 검증, 버튼 기본 비활성).<br>2차(**첫 순서**: **`ANALYTICS_EXCLUDED_PAIRING_CODES` 복수 연결 코드 전 내부 집계 경로(`overview` 전 요약·플랫폼·차원, `acquisition`, `launches`, `calendar`, `migration-status` 동일 집합 분자·분모 및 KST 일별 완료 건수, `events`, `curated`, `GET /internal/admin/report/daily`) 통합 제외 + `eligible_watch_logs` 공통 기준(`countCreatedLogs`·`firstSavedAccounts` 후보/이전 기록·`totalActiveUsers`) + 서버 전용 병합 제외 출처(이벤트·기록 분리, 클라이언트 `properties` 주입/기존 JSONB 혼입 차단) + `AuthService.mergeUsers` 4방향(같은 작품·다른 작품·재병합·원자적 롤백)**), 이후 `report/daily?date=` 확장·현재 상태 시각 분리·중복 발송 및 `DELIVERY_UNKNOWN` 타임아웃 자동 재발송 차단·브리핑 버튼 발송 기준 `end` 전달, `comments.hidden_at` 숨김/복구 및 공개 전 경로 일관 필터 | 1차 운영 반영 완료(`b2f0e89`). 2차 첫 순서에서 클라이언트 동명 속성 비제외, `제외→일반` 같은 작품·다른 작품·재병합·중간 실패/재시도 시 일반 사용자 첫 저장일·기록 수 및 `#358` 보존, `migration-status` 동일 집합 이전율(완료 중복·대상 밖 완료·분모 0·KST 경계) 및 일별 완료 건수 대조, 시크릿 미노출 확인 후 `Verify API` 통과 | 실행 카드 [#367](https://github.com/chawon/ott/issues/367) (**관리자 집계·브리핑 배포 완료 · 새 버튼과 주간 발송 활성 · 공개 댓글 관리 대기**) |
| **Web/PWA ([#368](https://github.com/chawon/ott/issues/368))** | 1차(배포 완료): `/admin/analytics` 완료일 `14·28일`+`end`·카드별 실제 기간·달력 고정 28일·`미측정`/`추정 불가` 표시, `/admin/feedback?thread=` 인증 후 경로·쿼리 복귀·첫 페이지 밖 단건 열기·`404` 오선택 방지·답변/답변 후 종료/종료/재개·검색/페이지 이동, 사용자 [`FeedbackInbox.tsx`](../../apps/web/components/FeedbackInbox.tsx) 한·영 추가 답글 및 `409` 작성 내용 보존.<br>2차: `/admin` 통합 개요 홈(`?date=` 현재 상태 기준 시각 분리, `사용자 기록 이전 현황` 분모 `0` 시 `대상 계정 없음 (0명)` 표시), `/admin/together` 숨김·복구, `no-store` 및 `admin-boundary.test.mjs` 4탭 확장 | 1차 운영 반영 완료(`b2f0e89`). 2차에서 360px 모바일·PC·키보드·한/영, 관리자 정보·문의 본문 캐시/분석/공유 비노출, 격리 API 결합 및 `Verify Web` 통과 | 실행 카드 [#368](https://github.com/chawon/ott/issues/368) (**관리자 개요와 문의 복귀 배포 완료 · 운영 로그인 후 복귀 확인과 공개 댓글 관리 대기**) |
| **Android ([#369](https://github.com/chawon/ott/issues/369))** | 현행 설치판(`2.0.12`) 문의·종료 상태·진단 정보 누락 호환 선확인 후, 차기 정기 업데이트에서 선택 진단 정보 전송·추가 답글·`409` 본문 보존·재시도 중복 `0건` 반영 | 이번 Web 출시 비차단, 합성 사례 기준 한·영 및 공개 댓글 숨김·개인 기록/동기화 보존 확인 | 실행 카드 [#369](https://github.com/chawon/ott/issues/369) (**보통 · 대기**) |
| **iPhone ([#370](https://github.com/chawon/ott/issues/370))** | 현행 설치판(`2.0.5`) 호환 선확인 후 차기 정기 업데이트에서 `apple-core` 공유 문의 후속 반영 (*Apple `2.0.6` 보완 제출과 분리하여 현재 제출 상태 유지*) | 이번 Web 출시 비차단, iPhone 실기기 한·영 검증 | 실행 카드 [#370](https://github.com/chawon/ott/issues/370) (**보통 · 대기**) |
| **iPad ([#370](https://github.com/chawon/ott/issues/370))** | iPhone과 동일(`#370`, `2.0.6` 분리) | iPad 레이아웃 및 한·영 검증 | 실행 카드 [#370](https://github.com/chawon/ott/issues/370) (**보통 · 대기**) |
| **Windows ([#371](https://github.com/chawon/ott/issues/371))** | 현행 설치판(`2.0.7.0`) 호환 선확인 후 차기 정기 업데이트에서 선택 진단 정보·추가 답글·`409` 본문 보존 반영 | 이번 Web 출시 비차단, 한·영 및 동기화 보존 확인 | 실행 카드 [#371](https://github.com/chawon/ott/issues/371) (**보통 · 대기**) |
| **macOS ([#370](https://github.com/chawon/ott/issues/370))** | Apple 공통 `#370`에서 iPhone·iPad와 각각 분리 확인(`2.0.6` 분리) | macOS 창·키보드 및 한·영 검증 | 실행 카드 [#370](https://github.com/chawon/ott/issues/370) (**보통 · 대기**) |
| **확장 프로그램 (Chrome·Edge·Whale)** | 관리자·문의함·`함께` 직접 렌더링 대상 아님 | 변경 없음 | 영향 없음 |
| **토스 인앱** | 공개 번들에 관리자 화면 미포함 | 변경 없음 | 영향 없음 |
| **ChatGPT 앱 (원격 MCP)** | 공개 `/chatgpt/mcp`·`/mcp` 응답 불변. 어드민에서는 기기 사용자 합계와 분리된 독립 AI 카드로만 집계 | 기존 읽기 도구 및 심사 계정 동작 불변 | 기존 계약 유지 |

---

## 출시와 복구

### 12월 26일 텔레그램 관리자 버튼과 주간 발송 활성화

[운영 설정 #389](https://github.com/chawon/ott/pull/389)로 모닝·주간·문의 알림에 관리자 버튼을 켰다. 매일 오전 9시(KST) 모닝 브리핑을 유지하고 월요일 오전 9시 5분(KST) 주간 브리핑을 추가했다. 첫 주간 보고는 12월 28일에 12월 21~27일 활동을 다룬다.

[운영 확인](https://github.com/chawon/ott/issues/367#issuecomment-8093977314)에서 API·Web 이미지 `93cd1e4`와 기존 시크릿을 유지했다. 일일 보고, 14·28일 판정, 정착 요약과 로그인 전 복귀 주소를 확인했다. 시험 발송은 하지 않았다. 정기 발송 뒤 실제 수신과 로그인 후 복귀를 확인할 수 있다.

### 12월 26일 텔레그램 브리핑과 관리자 개요 배포

[API #388](https://github.com/chawon/ott/pull/388)과 [Web #387](https://github.com/chawon/ott/pull/387)을 병합한 [`93cd1e4`](https://github.com/chawon/ott/commit/93cd1e41e4e50ee59baa05d075b114c7dbcd8531)에서 [API 검증](https://github.com/chawon/ott/actions/runs/51950755263)과 [Web 검증](https://github.com/chawon/ott/actions/runs/51950755185)이 통과했다. [기존 빠른 기록의 키보드 포커스 검사](https://github.com/chawon/ott/pull/387#issuecomment-8093618262)는 첫 실행에서 실패해 같은 커밋에서 다시 확인했다.

- [공통 API](https://github.com/chawon/ott/actions/runs/51951915494)를 먼저 배포했다. 기존 Web에서 [일일 보고와 분석 기간](https://github.com/chawon/ott/issues/367#issuecomment-8093839847)을 대조한 뒤 [Web/PWA](https://github.com/chawon/ott/actions/runs/51952297185)를 같은 커밋으로 배포했다. 두 이미지와 기동 버전, Pod 준비 상태, Argo CD 동기화를 확인했다.
- [관리자 개요](https://github.com/chawon/ott/issues/368#issuecomment-8093894253)는 선택한 KST 보고일의 활동과 문의 접수 건수를 보여 준다. 미답변 건수, 인프라와 누적 이전 현황은 조회 시점 값이다. 이전 보고 주소에서 개요로 이동해도 날짜를 유지한다. [로그인 후 복귀와 360·1280px 확인](https://github.com/chawon/ott/issues/368#issuecomment-8093328593)은 격리 환경에서 진행했다. 운영에서는 로그인 전 주소와 접근 제한을 확인했다.
- 운영에서 12월 25일과 24일의 Cloudflare 집계를 확인했다. 23일은 시간별 요청 수·페이지뷰의 3일 조회 제한에 걸렸다. 방문 수는 별도 조회가 가능했지만 현재 보고는 세 항목을 함께 요청하므로 Cloudflare 영역에 조회 실패 안내를 표시한다. 내부 활동과 GA4 집계는 계속 확인할 수 있다.
- V39.3은 발송 종류와 기준일로 중복 요청을 구분한다. 전송 후 결과를 확인할 수 없으면 자동으로 다시 보내지 않는다. V39.4는 현재 미답변 상태가 시작된 시각을 보관한다. 이전 문의의 재개 시각이 남아 있지 않을 때는 기존 메시지와 마지막 갱신 시각으로 추정한다.
- 기존 일일 발송 시간은 매일 오전 9시(KST)다. [중복 방지와 알림 버튼](https://github.com/chawon/ott/issues/367#issuecomment-8093448346)은 격리 수신기로 검증했다. 애플리케이션 배포 당시에는 새 버튼과 주간 발송을 꺼 두었다. 실제 채널에는 시험 발송하지 않았다. 운영 로그인 후 복귀와 실제 수신 확인, 공개 댓글 관리는 후속 항목이다.

### 12월 26일 운영자 활동 제외와 기록 이전율 검증

[기획 #378](https://github.com/chawon/ott/pull/378), [API 전용 설정 #379](https://github.com/chawon/ott/pull/379), [집계 변경 #380](https://github.com/chawon/ott/pull/380)을 병합했다. [main 검증](https://github.com/chawon/ott/actions/runs/51925278526)을 통과한 [`dc64470`](https://github.com/chawon/ott/commit/dc64470e807b02602e0fc7f25025f2f46197d86b)을 [공통 API에 배포](https://github.com/chawon/ott/actions/runs/51925996745)했다. 기존 Web/PWA는 `b2f0e89`를 유지했다.

- [격리 검증](https://github.com/chawon/ott/pull/380#issuecomment-8089129947)에서 계정 병합 4방향과 실패 후 재시도를 확인했다. 운영자에게서 넘어온 기록은 소유권과 수정 이력을 유지하고 통계에서만 제외한다. 일반 계정에 남아 있던 같은 작품의 대표 기록은 집계한다. 다른 명시 계정의 활동은 같은 브라우저에서도 유지한다.
- 기록 이전율은 집계 대상 기록이 2건 이상인 계정 중 이전을 완료한 계정의 비율이다. 일별 완료 건수에는 반복 완료도 포함한다. API는 대상이 없어도 이전율 0.0을 반환한다. [Web 후속 작업](https://github.com/chawon/ott/issues/368#issuecomment-8088838054)에서 대상 계정 수로 실제 0%와 구분한다.
- [운영 확인](https://github.com/chawon/ott/issues/367#issuecomment-8089421028)에서 KST 종료일 12월 26일 직전 14일·28일 이벤트 수와 이전 현황을 읽기 전용 SQL로 대조했다. 관리자 일별 활동·도달 지표는 일일 보고와 일치했다. 소급 제외는 식별 정보나 연결 근거가 남아 있는 범위에 적용한다. 주간 보고 검증은 브리핑 작업에 남겼다.
- V39.2는 기존 이벤트에 기본값이 `false`인 `excluded_origin_event` 열을 추가하고 기록 출처는 별도 테이블에 저장한다. [이전 API로 다시 기동](https://github.com/chawon/ott/issues/367#issuecomment-8089238273)할 때는 DB 구조를 유지한다. 이전 버전에서는 새 제외 규칙이 적용되지 않으므로 복귀 기간의 집계와 계정 병합을 따로 확인한다.

### 12월 26일 관리자 분석과 문의함 1차 운영 반영

[문의·알림 #375](https://github.com/chawon/ott/pull/375), [완료일·출시 분석 #376](https://github.com/chawon/ott/pull/376), [Web #377](https://github.com/chawon/ott/pull/377)을 순서대로 병합했다. 최종 커밋 [`b2f0e894f7b1b78a9202b60792f482d93e482ad3`](https://github.com/chawon/ott/commit/b2f0e894f7b1b78a9202b60792f482d93e482ad3)의 전체 트리가 [격리 검증본](https://github.com/chawon/ott/issues/368#issuecomment-8087751699)과 일치했고 [API CI](https://github.com/chawon/ott/actions/runs/51916540516)와 [Web CI](https://github.com/chawon/ott/actions/runs/51916538939)를 통과했다.

- [API 배포](https://github.com/chawon/ott/actions/runs/51917221638) 후 V39.1 적용을 확인했다. 이전 Web에서 기존 문의 배열과 7일 개요를 조회했다. 종료일 12월 26일 기준 14일(12월 12~25일)·28일(11월 28일~12월 25일)의 플랫폼별 합계와 전체 집계를 대조했다. [문의 목록·출시 7종·달력·AI 검증](https://github.com/chawon/ott/issues/367#issuecomment-8087947014)
- 같은 커밋으로 [Web을 배포](https://github.com/chawon/ott/actions/runs/51917493403)했다. 두 서비스의 이미지 태그와 `APP_VERSION`이 각각 전체 SHA, 짧은 SHA와 일치했다. Argo CD는 `Synced/Healthy`였고 각 서비스는 준비 1/1, 재시작 0회였다. [한·영 문의함과 관리자 경로 확인](https://github.com/chawon/ott/issues/368#issuecomment-8087997869)
- 운영에서 기능을 확인할 때는 조회만 했다. Cloudflare Access 로그인으로 이동할 때 원래 경로와 쿼리를 유지했다. 인증 후 문의 복귀와 권한 만료, 종료 경합 시 초안 보존, 답글 재전송은 [격리 환경](https://github.com/chawon/ott/issues/368#issuecomment-8087739058)에서 확인했다. 운영 계정의 로그인 후 복귀와 정식 설치판 실기기 확인은 남아 있다.
- 신규 텔레그램 문의 버튼과 주간 발송은 꺼 두었다. 관리자 통합 개요, 공개 댓글 숨김·복구, 브리핑은 2차에서 다룬다.

- **단계별 검증 · 배포 · 활성화 분리 절차**:
  1. **선행 작업 상태**: 배포 알림 발송 격리 선행 작업([`PR #372`](https://github.com/chawon/ott/pull/372))은 운영 수신 확인까지 완료되었다. 기획안 보완 검증, 구현 착수, 운영 배포, 실제 알림 활성화, 네이티브 스토어 제출은 각각 별도로 판단한다.
  2. **API 선배포 및 격리 검증 (`#367`)**: 새 알림 버튼 스위치(`TELEGRAM_ADMIN_LINKS_ENABLED=false`)와 주간 스케줄(`WEEKLY_REPORT_SCHEDULE_ENABLED=false`)을 끈 상태로 검증된 `main` 전체 SHA의 API를 먼저 배포한다. 실제 운영 수신처 발송 없이 기존 Web(`/admin/feedback` 배열 목록 포함)과 현행 설치 앱(`Android 2.0.12`, `Apple 2.0.5`, `Windows 2.0.7.0`)의 하위 호환 및 완료일 집계 응답을 확인한다.
  3. **동일 `main` SHA Web 배포 및 경로 검증 (`#368`)**: API 확인 뒤 **동일한 `main` SHA**로 Web을 배포하고 Cloudflare Access 인증 복귀(`/admin/feedback?thread=...`), 14·28일 완료일 판정 보드, `함께` 숨김·복구 전 경로 반영을 확인한다.
  4. **알림 버튼 · 주간 브리핑 활성화 별도 판단**: Web 대상 경로가 실제 운영에서 준비된 것을 본부가 확인한 뒤에만 새 알림 링크 버튼(발송 기준 `end` 고정 포함)과 주간 브리핑 활성화를 별도 결정한다.
- **되돌리기(롤백) 안전성**:
  - 1차 문의함은 기존 `GET /internal/admin/feedback/threads` 배열 응답을 유지하므로, Web 이미지를 이전 SHA로 되돌려도 기존 관리자 문의함과 통계 화면이 즉시 정상 동작한다.
  - 새 알림 버튼은 환경 스위치 `false` 전환만으로 코드 재배포 없이 즉시 기존 텍스트 전용 알림으로 되돌릴 수 있으며, `함께` 숨김 댓글은 `hidden=false` 복구 시 기존 `author_name` 순번과 원문이 그대로 복원된다.

---

## 출시 후 개선 판단

- **확인 구간 및 기준**: `2026-12-30` 관찰 기준일(새 화면 미배포 시 기존 집계 확인 가능 범위와 미측정 항목 분리 판정)부터 `2027-01-19` 월간 달력 28일 판정까지 완료일 기준 KST 구간으로 운영 활용도를 점검한다.
- **후속 연동 기준**:
  1. [`#169`](https://github.com/chawon/ott/issues/169)(첫 기록·기기 연결 귀속 정합화)와 [`#344`](https://github.com/chawon/ott/issues/344)/[`PR #348`](https://github.com/chawon/ott/pull/348)(네이티브 달력·회상 수집 분리)이 각각 운영에 반영되는 시점에 맞춰 해당 카드의 `추정 불가` / `미측정 (수집 전)` 상태를 정식 수집 수치로 전환한다.
  2. API `#367` 호환 계약 운영 검증 완료 후 네이티브 차기 정기 업데이트(`#369`·`#370`·`#371`) 착수 시점을 별도로 결정한다.
