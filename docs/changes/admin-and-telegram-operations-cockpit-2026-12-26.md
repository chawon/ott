# 어드민(`/admin`) 4탭 모바일 퍼스트 전면 개편 및 텔레그램 브리핑·딥링크 통합 관제실 (`#365`)

> 작성일: `2026-12-26` (KST, 본부 1차 검토 [`PR #366#issuecomment-8085433288`](https://github.com/chawon/ott/pull/366#issuecomment-8085433288) 및 실행 카드 `#367`~`#371` 보완 반영) · 기준 `main`: [`39d5f25`](https://github.com/chawon/ott/commit/39d5f25) (운영 API·Web `3afdfe4` 대조) · 담당 역할: **제품 기획 담당** ([기획 이슈 #365](https://github.com/chawon/ott/issues/365))
>
> 기준 문서: [데일리 운영 리포트 계획](../plan-daily-report.md) · [실사용 분석 지표 기준](../realistic-analytics-metrics.md) · [공통 API와 데이터 계약](../product-contracts.md) · [큐레이터 API 종료](api-curator-retirement-2026-11-22.md) · [2027년 1월 제품 계획](january-2027-product-plan-2026-12-06.md) · [월간 기록 달력과 회상 카드](monthly-calendar-and-recall-2026-11-24.md) · [이야기 티켓 공유](story-ticket-sharing-2026-12-06.md) · [AI 추천 위시리스트 담기](ai-mcp-wishlist-save-2026-12-20.md) · [전 플랫폼 문구 정합성](ux-copy-and-content-alignment-2026-12-06.md) · [DESIGN.md](../../DESIGN.md)

---

## 사용자 문제와 완료 조건

- **현재 동작과 운영 단절 문제 (운영 `3afdfe4` / `main` `39d5f25` 기준)**:
  1. **텔레그램 알림만 확인하고 웹 어드민으로 이어지지 않는 단절**:
     - [`DailyReportService.java`](../../apps/api/src/main/java/com/watchlog/api/service/DailyReportService.java)의 매일 09:00 KST 알림은 전일 하루 수치만 나열해 **직전 7일 일평균 대비 증감 흐름**, **플랫폼별 구분과 AI 활동**, **출시 관찰 기능 시그널**, **미답변 문의 건수**를 알 수 없고, 웹 어드민으로 이동하는 인라인 링크 버튼이 없다. K8s도 정상일 때조차 Pod별 줄글이 길게 붙는다.
     - [`FeedbackTelegramNotifier.java`](../../apps/api/src/main/java/com/watchlog/api/service/FeedbackTelegramNotifier.java)의 새 문의 알림은 영문 enum(`BUG` 등)과 문의 본문 미리보기·`user` 식별자 일부를 평문 메시지로 보내는 반면, 정작 **작성 환경(플랫폼·앱 버전·언어)**과 **인증 후 해당 스레드를 바로 여는 링크(`/admin/feedback?thread=<id>`)**가 없다.
     - 14일·28일 출시 후 판정 현황을 주간 단위로 점검하는 **주간·출시 판정 브리핑**이 없으며, 동일 브리핑의 자동·수동 발송 중복 방지 기준도 정의되어 있지 않다.
  2. **웹 어드민 `통계`([`apps/web/app/admin/analytics/page.tsx`](../../apps/web/app/admin/analytics/page.tsx))의 판정 사각지대 및 모수 혼재**:
     - 화면에 **조회 기간 전환 버튼이 아예 없고** 허용 쿼리도 `7·30·90·180일`(`overview` 내부는 최대 90일)뿐이라 1월 제품 계획의 표준 판정 창인 **완료일 기준 `14일`·`28일` 및 종료일(`end=YYYY-MM-DD`) 조회가 불가능**하다.
     - 백엔드([`AdminAnalyticsController.java`](../../apps/api/src/main/java/com/watchlog/api/web/AdminAnalyticsController.java))의 **월간 달력·회상 28일 고정 집계(`/internal/admin/analytics/calendar?end=`)**, **마이그레이션 상태(`/migration-status`)**, **원본 이벤트 필터(`eventName`, `platform`)**가 웹 UI에 연결되어 있지 않다. 또한 네이티브 달력 분리([`#344`](https://github.com/chawon/ott/issues/344) · [`PR #348`](https://github.com/chawon/ott/pull/348))는 아직 운영 반영 전인데, 수집 전 항목과 실제 `0건`을 구분하는 표시 규칙이 없다.
     - `12/30`~`01/19` 관찰 기준일이 도래하는 12월 신규 기능(홈 `아껴둔 이야기` `#304`·`#305`, `/about` 스토어 클릭 `#175`·`#261`, AI 연결·질문 복사·위시리스트 `#226`·`#326`, 이야기 티켓 수신자 `viewerRole=recipient` 전환 `#250`, 첫 기록 책 표지 레일 `#256`, 연말 결산 `#197`)을 속성별로 판독할 전용 보드가 없다.
     - 일반 이벤트 호환값(`twa`, `pwa`, `ios_native`)에서 런타임 정보가 있는 최신 버전과 런타임 정보가 없는 구버전이 구분되지 않고, `#169` 반영 전 웹 신규 익명 가입이 포함된 `login_success`가 단서 없이 `기기 연결`로 표시된다.
  3. **웹 어드민 `문의함`([`AdminFeedbackConsole.tsx`](../../apps/web/components/AdminFeedbackConsole.tsx))의 호환·상태 전이 결손**:
     - 상단에 `종료` 필터 탭이 있으나 백엔드([`AdminFeedbackController.java`](../../apps/api/src/main/java/com/watchlog/api/web/AdminFeedbackController.java), [`FeedbackService.java`](../../apps/api/src/main/java/com/watchlog/api/service/FeedbackService.java), [`FeedbackThreadEntity.java`](../../apps/api/src/main/java/com/watchlog/api/domain/FeedbackThreadEntity.java))에 스레드를 **`CLOSED`(종료)하거나 재개(`OPEN`)하는 API·버튼이 없어** 영구 `0건`이다.
     - 사용자 측([`FeedbackController.java`](../../apps/api/src/main/java/com/watchlog/api/web/FeedbackController.java))에도 기존 스레드에 추가 답글을 남기는 API가 없고, 첫 페이지(`limit=100`) 밖 문의를 `?thread=<id>`로 직접 열거나 미존재 ID 진입 시 다른 문의를 잘못 선택하지 않도록 막는 안전장치가 없다.
  4. **중복 리포트 메뉴 및 공개 공간(`함께`) 최소 안전장치 부재**:
     - [`/admin/report`](../../apps/web/app/admin/report/page.tsx)는 어제 하루로만 고정되어 있고, 상단 내비게이션([`layout.tsx`](../../apps/web/app/admin/layout.tsx))에 현재 탭 강조와 미답변 배지가 없다.
     - 유일한 사용자 공개 공간인 **`함께`(`discussions` · `comments`)에 스팸·부적절 댓글이 올라왔을 때 개인 기록·댓글 순번을 건드리지 않고 공개 피드·상세·기록 후 연결에서 일관되게 숨길 관리 도구**가 없다.

- **인수 단위 분리 (나머지 탭 완성을 기다리지 않고 단계별 검증·반영)**:
  - **1차 인수 단위 (`Slice 1 · 최우선 검증` — 완료일 기준 판정 수치 & 해당 문의 바로 열기·상태 완결)**:
    1. **완료일(`end=YYYY-MM-DD`) 기준 14·28일 판정 집계 및 출시 보드**: `/admin/analytics` 상단 기간·종료일 컨트롤, 각 카드의 실제 KST 완료 날짜 구간 명시, 달력 28일 고정 구간 및 `#344` 네이티브 미수집(`미측정`) 분리 표시, 플랫폼 호환값 분해(`분류 미확인` 및 `AI 활동` 별도 분리), `미측정(수집 전)` vs `0건` 구분. *(참고: `2026-12-30`은 관찰 기준일이며 출시 강제 기한이 아니다. 새 화면 배포 전이라도 기존 집계 확인 가능 범위와 미측정 항목을 나누어 판정한다.)*
    2. **문의 바로 열기(`?thread=<id>`)·종료/재개 및 사용자 추가 답글**: 기존 `GET /internal/admin/feedback/threads` 배열 응답 보존 + 필터·커서·건수 전용 신규 경로 분리, Cloudflare Access 인증 후 원래 경로·쿼리 복귀 및 첫 페이지 밖 단건 직접 열기(미존재 `404` 시 다른 문의 자동 선택 금지), 관리자 종료(`CLOSED`)·재개(`OPEN`), 사용자 추가 답글(`409` 경합 시 작성 내용 보존 + 재시도 중복 저장·알림 `0건`), 본문·계정 식별자를 제외한 최소 정보 문의 알림(격리 수신기 검증, Web 경로 준비 전 새 버튼 비활성).
  - **2차 인수 단위 (`Slice 2 · 통합 관제 확장` — `개요` 통합 홈 · `함께 관리` 공개 댓글 숨김/복구 · 브리핑 발송 전환)**:
    1. **`개요`(`/admin`) 통합 홈 및 과거 일자 리포트(`?date=`)**: 오늘·어제·7일·28일 스코어카드 통합, 과거 리포트 내 실시간 항목(`K8s`·`현재 미답변`·`마이그레이션 상태`)의 조회 시각(`generatedAt` KST) 분리 명시, 브리핑 자동·수동 중복 발송 방지.
    2. **`함께 관리`(`/admin/together`) 공개 댓글 소프트 숨김·복구**: 공개 목록·최소 댓글 수·상세·미리보기·기록 후 연결 조회([`DiscussionConnectionRepository.java`](../../apps/api/src/main/java/com/watchlog/api/repo/DiscussionConnectionRepository.java)) 전 경로 일관 반영 및 개인 기록·이력·동기화·댓글 순번 불변 검증.
    3. **운영 알림 버튼·주간 브리핑 활성화**: 동일 SHA의 API·Web 배포 및 실제 경로 확인 완료 후 별도 승인으로 활성화한다(기획 검증 · 구현 착수 · 실제 발송/배포 승인은 각각 분리).

- **동작을 확인할 시나리오와 기대 결과**:
  1. **완료일 기간 경계 및 미수집 구분**: `end=2026-12-30`, `days=14` 조회 시 공통·유입·출시 보드 카드는 `2026-12-16 ~ 2026-12-29 (KST 완료 14일)`로 집계되고, 달력·회상 카드는 `2026-12-02 ~ 2026-12-29 (KST 완료 28일 고정)`으로 각각의 실제 날짜 범위를 카드 헤더에 표시한다. `#344`(`PR #348`) 운영 수신 전 네이티브 달력과 미활성 기능은 `0`이 아닌 `미측정 (수집 전)`으로 표시되며, AI 활동은 기기 사용자 합계에 더해지지 않는다.
  2. **기존 문의 목록 배열 호환 및 첫 페이지 밖 `?thread=` 직결**: 기존 `GET /internal/admin/feedback/threads`는 JSON 배열을 그대로 반환해 구 Web 롤백 시에도 `items.find(...)`가 정상 동작한다. 새 Web에서 `/admin/feedback?thread=<id>`(또는 `/ko/admin/feedback?thread=<id>`)로 진입해 인증을 마치면 첫 페이지 밖 스레드라도 단건 조회로 즉시 열리고, 존재하지 않는 UUID(`404`)일 때는 다른 스레드를 자동 선택하지 않고 미발견 안내만 표시한다.
  3. **문의 종료·추가 답글 동시 경합 및 재시도 멱등**: 관리자의 `CLOSED` 전환과 사용자의 추가 답글이 경합할 때 행 잠금으로 직렬화되어, 종료 후 도착한 사용자 답글은 **저장 `0건` · 알림 `0회` · `409 feedback_thread_closed`**를 반환하고 클라이언트는 사용자가 입력한 텍스트를 지우지 않고 보존한 채 새 문의 작성을 안내한다. 동일 `clientMessageId` 재시도 시에도 **중복 저장 `0건` · 중복 알림 `0회`**가 보장되며, 타인 스레드 접근은 `404`(저장·알림 `0건`)로 차단된다.
  4. **공개 댓글 숨김·복구 전 경로 일관성 및 개인 데이터 불변**: 마지막 공개 댓글 1건을 숨기면 공개 목록(`latest`/`all`, `minComments` 필터 포함)·상세 댓글·미리보기·기록 후 연결 조회(`findConnectionId`)에서 모두 즉시 제외되고, 복구하면 다시 나타난다. 숨김과 복구 전후로 작성자의 `watch_logs`·`watch_log_history`·`sync/pull` 전달 건수는 **변경 `0건`**이며, 기존 댓글의 `author_name` 순번과 이후 신규 댓글 순번(`comment_seq`)도 변하지 않는다.
  5. **최소 정보 알림·중복 발송 방지·게이트 분리**: 문의 알림에는 본문과 `userId`(앞 8자리 포함)가 포함되지 않으며, API 선배포 구간에는 새 웹 링크 버튼이 비활성(`OFF`) 상태로 유지되고 격리 수신기에서만 검증된다. 동일 기준일 브리핑은 자동·일반 수동 호출이 겹쳐도 중복 발송되지 않는다.
  6. **관리자 보안·추적 격리 경계**: 4개 탭과 모든 `/admin/api/*` 프록시는 Cloudflare Access 뒤에서 동작하며 브라우저 번들·캐시·공유 링크·일반 분석에 관리자 토큰이나 문의 본문이 남지 않고 제품 추적·PWA 스크립트가 로드되지 않는다(`admin-boundary.test.mjs` 통과).

- **담당 및 배정된 실행 카드**:
  - **기획 담당**: 제품 기획 담당 ([#365](https://github.com/chawon/ott/issues/365), **높음 · 검증**)
  - **운영 담당**: 비공개 운영 카드(**긴급** — 선행 설정 확인 및 조치 근거는 해당 비공개 카드에서만 관리)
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

#### 1-2. 플랫폼 호환값 분해(`분류 미확인` 분리) · AI 모수 분리 · `미측정` vs `0건` 구분

1. **기기 플랫폼 세그먼트와 구버전 `분류 미확인` 분리 (`overview.resolvedPlatforms`)**:
   - 기존 `platforms`(`web`, `pwa`, `twa`, `ios_native`) 배열은 하위 호환용으로 유지하고, 새 UI는 명시적 신호가 확인된 항목만 분해하며 런타임·OS 신호가 누락된 구버전 이벤트는 억지 추정하지 않고 `분류 미확인` 버킷으로 남긴다:
     - `web`: `platform = 'web'`
     - `pwa_web` (`설치형 PWA · 웹`): `platform = 'pwa'` 이고 `windowsRuntime`이 없으며 웹 설치/브라우저 신호(`installState in ('standalone', 'browser')` 또는 비-Windows `osFamily`)가 확인된 활동
     - `windows_native` (`Windows 앱`): `platform = 'pwa'` 이고 `properties->>'windowsRuntime' = 'native'` (또는 달력 `platform = 'windows_native'`)
     - `pwa_unclassified` (`분류 미확인 · pwa 구버전`): `platform = 'pwa'` 중 위 두 조건의 런타임·OS 신호가 모두 없는 구버전 이벤트
     - `android_native` (`Android 앱 · 네이티브`): `platform = 'twa'` 이고 `properties->>'androidRuntime' = 'native'` (또는 달력 `platform = 'android_native'`)
     - `android_twa` (`Android 앱 · 구 TWA`): `platform = 'twa'` 이고 `androidRuntime`이 `'native'`가 아니면서 `installState = 'twa'` 또는 `androidTwaSignal`이 확인된 활동
     - `twa_unclassified` (`분류 미확인 · twa 구버전`): `platform = 'twa'` 중 런타임·TWA 판별 신호가 모두 없는 구버전 이벤트
     - `ios_ipados_native` (`iPhone · iPad`): `platform = 'ios_native'` 이고 `lower(osFamily) in ('ios', 'ipados')` (또는 `osFamily` 미상이나 `deviceType in ('mobile', 'tablet')`)
     - `macos_native` (`macOS 앱`): `platform = 'ios_native'` 이고 `lower(osFamily) = 'macos'` (또는 달력 `platform = 'macos_native'`)
     - `apple_unclassified` (`분류 미확인 · Apple 구버전`): `platform = 'ios_native'` 중 OS·디바이스 구분 신호가 모두 없는 구버전 이벤트
2. **외부 AI 연결·도구 활동(`ChatGPT` · `공용 MCP`)의 기기 모수 완전 분리**:
   - 원격 MCP/OAuth 활동은 클라이언트 `app_open` 세션이나 기기 `activeClients`와 단위가 다른 서버 인가·도구 호출이므로, **`resolvedPlatforms` 기기 표나 `행동 사용자(qualifiedActors)` 전체 합계에 절대 합산하지 않고 별도 독립 카드(`외부 AI 연결·MCP 활동`)로만 표시**한다.
3. **`미측정(수집 전)` · `부분 수집` · `추정 불가` vs 실제 `0건` 구분**:
   - 모든 출시 보드 항목과 플랫폼별 세부 지표는 값과 함께 `availability: "measured" | "partial_window" | "not_collected" | "not_estimable"` 및 선택 `collectedFrom`(`YYYY-MM-DD`), `reasonCode`를 반환한다.
   - **표시 규칙**:
     - `not_collected`: 숫자 `0`을 숨기고 **`미측정 (수집 전)`** 배지 표시 — 예: [`#344`](https://github.com/chawon/ott/issues/344)/[`PR #348`](https://github.com/chawon/ott/pull/348) 운영 반영 및 네이티브 전송 활성화 전의 네이티브 4종 달력·회상 수치, [`#326`](https://github.com/chawon/ott/issues/326) v2 위시리스트 쓰기 활성화 전의 AI 대화창 직접 저장 건수, 일반 `login_success`를 전송하지 않는 플랫폼의 연결 수치.
     - `not_estimable`: **`추정 불가`** 표시 — 예: [`#169`](https://github.com/chawon/ott/issues/169) 반영 전 `login_success`에서 웹 자동 익명 가입을 제외한 순수 기기 연결 수(현재 값은 `로그인·연결 (웹 신규 익명 포함)`으로만 표시하고 순수 페어링 수는 `#169` 반영 전까지 `추정 불가`로 병기), iOS `app_store_testflight`의 App Store vs TestFlight 분리 수.
     - `partial_window`: 조회 시작일(`end - days`)이 계측 배포일(`collectedFrom`)보다 앞설 때 수치 옆에 **`부분 수집 ({collectedFrom}부터)`** 경고 배지 병기.
     - `measured`: 전체 조회 구간에서 수집이 활성화된 상태이며, 이때 실제 이벤트가 없을 때만 **`0건` / `0명`**으로 표시한다.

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
- **선택 진단 환경 정보 규칙**:
  - 클라이언트는 확인 가능한 값(`clientPlatform`, `appVersion`, `osFamily`, `locale`)만 선택 전송하고 미확인 값은 생략(`null`)한다. 구버전 설치 앱처럼 진단 필드를 전혀 보내지 않아도 문의 생성·조회가 100% 성공한다.
  - 문의 원문·제목·계정/기기 ID는 자체 통계(`analytics_events`)나 URL 쿼리에 절대 기록하지 않는다.
- **동시 경합 직렬화 (`SELECT ... FOR UPDATE` 비관적 잠금) 및 재시도 결과 표**:

| 시나리오 | 서버 처리 (`feedback_threads` 행 잠금 기준) | DB 저장 증감 | 텔레그램 알림 발송 | 클라이언트 동작 |
| --- | --- | --- | --- | --- |
| **본인 추가 답글 정상 등록** (`POST /api/feedback/threads/{id}/messages`, 현재 `OPEN` 또는 `ANSWERED`) | `USER` 메시지 저장 + `status = OPEN`, `closed_at = null`, `updated_at = now()` | 메시지 **`+1건`** | `[추가 문의 도착]` **`1회`** | 최신 스레드 상세 재조회 및 입력창 초기화 |
| **종료(`CLOSED`) 직후 사용자 추가 답글 도착 (경합 포함)** | 잠금 획득 후 `status == CLOSED` 확인 → 즉시 **`409 Conflict` (`code: "feedback_thread_closed"`)** | **`+0건`** | **`0회`** | **사용자가 입력한 답글 본문을 지우지 않고 그대로 보존**하며 종료 안내 및 `새 문의 남기기`(작성 본문 초안 복사/이관 지원) 노출 |
| **사용자 추가 답글 직후 관리자가 구 화면에서 `문의 종료` 클릭 (`lastKnownMessageId` 불일치)** | `PATCH /internal/admin/feedback/threads/{id}/status`에 선택 `lastKnownMessageId` 전달 시 그사이 새 `USER` 메시지가 있으면 **`409 Conflict` (`code: "feedback_new_message_arrived"`)** | 상태 변경 **`0건`** (`OPEN` 유지) | `0회` | `"새 추가 문의가 도착해 종료하지 않았습니다. 최신 내용을 먼저 확인해 주세요."` 안내와 함께 최신 스레드 자동 갱신 |
| **네트워크 타임아웃 후 동일 `clientMessageId` / `clientThreadId` 재시도** (사용자 신규·추가 답글, 관리자 답변) | unique 키 조회로 기존 커밋 메시지 확인 → 멱등 `200 OK` 및 현재 스레드 상세 반환 | **`+0건`** | **`0회`** (중복 알림 없음) | 정상 완료와 동일하게 스레드 상세 표시 |
| **타인(`thread.userId != X-User-Id`) 스레드 조회 또는 추가 답글 시도** | 존재 여부 비노출 **`404 Not Found`** | **`+0건`** | **`0회`** | 접근 차단 오류 안내 |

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

### 4. 알림 최소 정보 · 중복 발송 방지 · 과거 리포트 기준 시각 및 배포 순서 (`API #367` · `Web #368`)

| 알림 종류 | 발송 시점 / 중복 방지 키 | 포함 항목 (비식별·최소 정보 원칙) | 인라인 버튼 (`TELEGRAM_ADMIN_LINKS_ENABLED=true` 승인 후에만 부착) |
| --- | --- | --- | --- |
| **① 모닝 브리핑** | 매일 `09:00 KST` (`0 0 0 * * *` UTC) · `("DAILY", 전일 YYYY-MM-DD)` | • 전일 완료 KST `[D-1, D)` 핵심 활동(행동 사용자·실행 세션·첫 기록·기록 사용자·DB 신규 기록 수·로그인/연결 `#169` 주의) 및 직전 7일 `[D-8, D-1)` 일평균 대비 증감<br>• 기기 플랫폼(`분류 미확인` 분리) 요약과 독립 분리된 외부 AI(MCP) 활동<br>• 관찰 중 기능 시그널(수집 전 항목은 `미측정`)<br>• 현재 `OPEN` 미답변 문의 수(`24h+` 경고) 및 K8s 상태(정상 시 `✅ 정상 [SHA]` 1줄 압축, 오류 시만 상세) | • `📊 어드민 개요` → `{base}/admin`<br>• `🚀 출시 판정 보드` → `{base}/admin/analytics?days=14`<br>• `📬 문의함` → `{base}/admin/feedback` |
| **② 주간 · 출시 판정 브리핑** | 매주 월요일 `09:05 KST` (`WEEKLY_REPORT_SCHEDULE_ENABLED=true` 승인 후) · `("WEEKLY", 주간 종료 경계일 YYYY-MM-DD)` | • 직전 완료 7일(월~일) 핵심 활동·플랫폼 비중 및 그 전주 7일 대비 증감, 직전 완료 28일 요약<br>• 현재 활성 관찰 기능들의 완료 `14일` / `28일`(달력 고정 28일 명시, 미수집 항목 `미측정`) 판정 요약 | • `🚀 14·28일 출시 판정 보드` → `{base}/admin/analytics?days=28`<br>• `📊 어드민 개요` → `{base}/admin` |
| **③ 새 문의 · 추가 문의 알림** | 사용자 `createThread` / `addUserMessage` 커밋 직후 (`clientThreadId`·`clientMessageId` 재시도 시 재발송 없음) | • **문의 제목·본문·사용자 식별자(`userId`) 전면 제외**<br>• 알림 유형(`새 문의 도착` / `추가 문의 도착`) · 한글 카테고리(`[버그]`/`[질문]`/`[제안]`/`[기타]`) · 접수 시각(KST `MM/DD HH:mm`) · 선택 작성 환경(미전송 시 `환경 미상`) · 현재 미답변 누적 건수 | • `📬 인증 후 문의 열기` → `{base}/admin/feedback?thread={threadId}` |

1. **문의 알림 최소 정보 원칙 (문의 원문·계정 식별자 외부 전송 배제)**:
   - 새 문의 및 추가 문의 텔레그램 알림에서는 **문의 제목 원문, 문의 본문(`body`), 사용자 식별자(`userId` 앞 8자리 포함)**를 모두 제외한다. 실제 제목·본문·작성자 맥락은 Cloudflare Access 인증을 거친 웹 어드민 상세(`/admin/feedback?thread={threadId}`)에서만 확인한다.
2. **새 인라인 버튼 게이트 및 API 선배포 격리 검증**:
   - 새 웹 경로 인라인 버튼 부착(`TELEGRAM_ADMIN_LINKS_ENABLED`, 기본 `false`)과 주간 브리핑 자동 스케줄(`WEEKLY_REPORT_SCHEDULE_ENABLED`, 기본 `false`)은 코드 배포만으로 자동 켜지지 않게 분리한다.
   - **API 선배포 구간(새 Web 배포 전)**에는 실제 운영 수신처로 테스트 발송을 수행하지 않으며 `MockRestServiceServer` 및 격리 수신기로만 포맷·실패 분리·버튼 비활성 상태를 검증한다. 동일 `main` SHA로 Web이 배포되어 대상 경로가 실제 인증 환경에서 확인된 뒤 별도 승인으로 링크 버튼을 켠다.
3. **브리핑 자동·수동 중복 발송 방지**:
   - `(report_type, report_date)` 기준 발송 기록과 DB 잠금으로 동일 브리핑은 **자동 스케줄(다중 Pod·재기동 포함)과 일반 수동 발송을 통틀어 1회만 발송**한다. 이미 발송된 기준일에 대해 일반 수동 발송 호출 시 `already_sent`(`추가 발송 0회`, 기존 `sentAt` 반환)로 응답하며, 운영자가 확인 모달을 거쳐 명시적 재발송(`force=true`)을 요청한 경우에만 재발송한다.
4. **과거 일자 리포트(`?date=YYYY-MM-DD`) 내 현재 상태 스냅샷의 기준 시각 분리**:
   - 과거 날짜 리포트를 조회할 때 **해당 일자 확정 집계**(Cloudflare, GA4 잠정치, 내부 활동·도달·DB 신규 기록 수, 해당 일자 직전 7일 일평균 대비)는 선택한 `date`의 KST `[00:00, 다음 날 00:00)` 기준으로 표시한다.
   - 반면 과거 시점 값을 소급 저장하지 않는 **실시간 운영 상태**(K8s Pod·리소스, DB 마이그레이션 상태, 현재 미답변 문의 `OPEN` 건수)는 과거 날짜 당시 값으로 오해되지 않도록 섹션 제목과 배지에 **`조회 시점 현재 상태 ({generatedAt KST} 기준 · {date} 당시 스냅샷 아님)`**을 명시하고, 선택한 `date` 당일 신규 접수 문의 수(`createdOnDateCount`)와 `현재 미답변 건수(generatedAt 기준)`를 구분해 표시한다.
5. **운영 설정 관리 경계**:
   - 시크릿 분리, 토큰 교체, 클러스터 환경변수 등 구체적인 운영 설정과 조치 근거는 공개 문서·이슈에 적지 않고 **운영 담당의 비공개 운영 카드에서만 관리**한다.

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
| **운영 담당 (비공개 운영 카드)** | 운영 알림 설정 선행 확인 및 조치 | 설정 세부 사항과 조치 근거는 비공개 운영 카드에서만 기록·검증(공개 이슈·커밋에 시크릿 미포함) | **긴급** · 비공개 운영 카드 연결 완료 |
| **API ([#367](https://github.com/chawon/ott/issues/367))** | 1차: `end` 직전 완료 KST `14·28일`(및 `overview`/`acquisition` 180일 정렬), 출시 판정 `/launches`(`14·28·30일`), 달력 고정 28일 및 `#344` 네이티브 `not_collected` 구분, `분류 미확인`·AI 모수 분리, 기존 `/threads` 배열 보존 + `/threads/page` 분리, 본인 추가 답글·선택 진단 정보·관리자 종료/재개(`FOR UPDATE` 경합 `409` · `clientMessageId` 재시도 중복 `0건` · 타인 `404`), 최소 정보 문의 알림(격리 수신기 검증, 버튼 기본 비활성).<br>2차: `?date=` 리포트·현재 스냅샷 시각 분리·중복 발송 방지, `comments.hidden_at` 숨김/복구 및 공개 목록·`minComments`·상세·미리보기·`DiscussionConnectionRepository` 일관 필터 | Web에 한·영 요청/응답 예시 및 구버전 호환 표 선전달, 격리 DB 검증, 구 Web `/threads` 배열 호환, 경합·재시도 저장·알림 `0건`, 댓글 숨김·복구 시 `watch_logs`·이력·동기화·`author_name` 순번 변경 `0건`, `Verify API` 통과 | 실행 카드 [#367](https://github.com/chawon/ott/issues/367) (**높음 · 대기**) |
| **Web/PWA ([#368](https://github.com/chawon/ott/issues/368))** | 1차: `/admin/analytics` 완료일 `14·28일`+`end`·카드별 실제 기간·달력 고정 28일·`미측정`/`추정 불가` 표시, `/admin/feedback?thread=` 인증 후 경로·쿼리 복귀·첫 페이지 밖 단건 열기·`404` 오선택 방지·종료/재개·검색/페이지 이동, 사용자 [`FeedbackInbox.tsx`](../../apps/web/components/FeedbackInbox.tsx) 한·영 추가 답글 및 `409` 작성 내용 보존.<br>2차: `/admin` 통합 개요 홈(`?date=` 현재 상태 기준 시각 분리), `/admin/together` 숨김·복구, `no-store` 및 `admin-boundary.test.mjs` 4탭 확장 | 360px 모바일·PC·키보드·한/영, 구 화면 롤백 시 배열 목록 호환, 첫 페이지 밖·미존재 문의·권한 만료 처리, 관리자 정보·문의 본문 캐시/분석/공유 비노출, 격리 API 결합 및 `Verify Web` 통과 | 실행 카드 [#368](https://github.com/chawon/ott/issues/368) (**높음 · 대기**) |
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

- **단계별 검증 · 배포 · 활성화 분리 절차**:
  1. **선행 확인**: 운영 담당 비공개 카드의 선행 점검을 먼저 확인한다. 기획안 보완 검증, 구현 착수, 운영 배포, 실제 알림 활성화, 네이티브 스토어 제출은 각각 별도로 판단한다.
  2. **API 선배포 및 격리 검증 (`#367`)**: 새 알림 버튼 스위치(`TELEGRAM_ADMIN_LINKS_ENABLED=false`)와 주간 스케줄(`WEEKLY_REPORT_SCHEDULE_ENABLED=false`)을 끈 상태로 검증된 `main` 전체 SHA의 API를 먼저 배포한다. 실제 운영 수신처 발송 없이 기존 Web(`/admin/feedback` 배열 목록 포함)과 현행 설치 앱(`Android 2.0.12`, `Apple 2.0.5`, `Windows 2.0.7.0`)의 하위 호환 및 완료일 집계 응답을 확인한다.
  3. **동일 `main` SHA Web 배포 및 경로 검증 (`#368`)**: API 확인 뒤 **동일한 `main` SHA**로 Web을 배포하고 Cloudflare Access 인증 복귀(`/admin/feedback?thread=...`), 14·28일 완료일 판정 보드, `함께` 숨김·복구 전 경로 반영을 확인한다.
  4. **알림 버튼 · 주간 브리핑 활성화 별도 판단**: Web 대상 경로가 실제 운영에서 준비된 것을 본부가 확인한 뒤에만 새 알림 링크 버튼과 주간 브리핑 활성화를 별도 결정한다.
- **되돌리기(롤백) 안전성**:
  - 모든 신규 DB 컬럼은 `NULL` 허용 additive 컬럼이고 기존 `GET /internal/admin/feedback/threads` 배열 응답이 보존되므로, Web 이미지를 이전 SHA로 되돌려도 기존 관리자 문의함과 통계 화면이 즉시 정상 동작한다.
  - 새 알림 버튼은 환경 스위치 `false` 전환만으로 코드 재배포 없이 즉시 기존 텍스트 전용 알림으로 되돌릴 수 있으며, `함께` 숨김 댓글은 `hidden=false` 복구 시 기존 `author_name` 순번과 원문이 그대로 복원된다.

---

## 출시 후 개선 판단

- **확인 구간 및 기준**: `2026-12-30` 관찰 기준일(새 화면 미배포 시 기존 집계 확인 가능 범위와 미측정 항목 분리 판정)부터 `2027-01-19` 월간 달력 28일 판정까지 완료일 기준 KST 구간으로 운영 활용도를 점검한다.
- **후속 연동 기준**:
  1. [`#169`](https://github.com/chawon/ott/issues/169)(첫 기록·기기 연결 귀속 정합화)와 [`#344`](https://github.com/chawon/ott/issues/344)/[`PR #348`](https://github.com/chawon/ott/pull/348)(네이티브 달력·회상 수집 분리)이 각각 운영에 반영되는 시점에 맞춰 해당 카드의 `추정 불가` / `미측정 (수집 전)` 상태를 정식 수집 수치로 전환한다.
  2. API `#367` 호환 계약 운영 검증 완료 후 네이티브 차기 정기 업데이트(`#369`·`#370`·`#371`) 착수 시점을 별도로 결정한다.
