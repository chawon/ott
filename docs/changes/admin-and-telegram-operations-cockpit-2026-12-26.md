# 어드민(`/admin`) 4탭 모바일 퍼스트 전면 개편 및 텔레그램 브리핑·딥링크 통합 관제실 (`#365`)

> 작성일: `2026-12-26` (KST) · 기준 `main`: [`89d2209`](https://github.com/chawon/ott/commit/89d220940628889f2832f5bda482faf7f69665dc) · 담당 역할: **제품 기획 담당** ([기획 이슈 #365](https://github.com/chawon/ott/issues/365))
>
> 기준 문서: [데일리 운영 리포트 계획](../plan-daily-report.md) · [실사용 분석 지표 기준](../realistic-analytics-metrics.md) · [공통 API와 데이터 계약](../product-contracts.md) · [큐레이터 API 종료](api-curator-retirement-2026-11-22.md) · [2027년 1월 제품 계획](january-2027-product-plan-2026-12-06.md) · [월간 기록 달력과 회상 카드](monthly-calendar-and-recall-2026-11-24.md) · [이야기 티켓 공유](story-ticket-sharing-2026-12-06.md) · [AI 추천 위시리스트 담기](ai-mcp-wishlist-save-2026-12-20.md) · [전 플랫폼 문구 정합성](ux-copy-and-content-alignment-2026-12-06.md) · [DESIGN.md](../../DESIGN.md)

---

## 사용자 문제와 완료 조건

- **현재 동작과 운영 단절 문제 (`main` `89d2209` 기준)**:
  1. **텔레그램 알림만 확인하고 웹 어드민으로 이어지지 않는 단절**:
     - [`DailyReportService.java`](../../apps/api/src/main/java/com/watchlog/api/service/DailyReportService.java)의 매일 09:00 KST 알림은 전일 하루 수치만 나열해 **최근 7일 평균 대비 증감 흐름**, **5대 플랫폼·AI 채널 비중**, **출시 관찰 기능 시그널**, **미답변 문의 건수**를 알 수 없고, 웹 어드민으로 이동하는 **인라인 링크 버튼이 0개**다. K8s도 정상일 때조차 Pod별 줄글이 길게 붙는다.
     - [`FeedbackTelegramNotifier.java`](../../apps/api/src/main/java/com/watchlog/api/service/FeedbackTelegramNotifier.java)의 새 문의 알림은 영문 enum(`BUG` 등)과 본문 앞부분만 보내며 **작성 플랫폼·앱 버전 맥락**과 **해당 스레드 바로 열기 링크(`/admin/feedback?thread=<id>`)**가 없다.
     - 14일·28일 출시 후 판정 만기를 주간 단위로 점검하는 **주간·출시 판정 브리핑**이 없으며, 배포 알림 매니페스트([`deploy/argocd-notifications-cm.yaml`](../../deploy/argocd-notifications-cm.yaml))에 텔레그램 연동 설정이 평문으로 커밋되어 있어 Secret 분리와 토큰 로테이션이 필요하다.
  2. **웹 어드민 `통계`([`apps/web/app/admin/analytics/page.tsx`](../../apps/web/app/admin/analytics/page.tsx))의 판정 사각지대 및 모바일 비친화 구성**:
     - 화면에 **조회 기간 전환 버튼이 아예 없고** 허용 쿼리도 `7·30·90·180일`뿐이라 1월 제품 계획의 표준 판정 창인 **`14일`·`28일` 및 기준 종료일(`end=YYYY-MM-DD`) 조회가 불가능**하다.
     - 백엔드([`AdminAnalyticsController.java`](../../apps/api/src/main/java/com/watchlog/api/web/AdminAnalyticsController.java))에 이미 구현된 **월간 달력·회상 28일 집계(`/internal/admin/analytics/calendar`, `PR #348` 네이티브 플랫폼 분리)**, **마이그레이션 상태(`/migration-status`)**, **원본 이벤트 필터(`eventName`, `platform`)**가 웹 UI에 연결되어 있지 않다.
     - `12/30`~`01/19` 판정 만기가 도래하는 12월 신규 기능(홈 `아껴둔 이야기` `#304`·`#305`, `/about` 스토어 클릭 `#175`·`#261`, AI 연결·질문 복사·위시리스트 `#226`·`#326`, 이야기 티켓 수신자 `viewerRole=recipient` 전환 `#250`, 첫 기록 책 표지 레일 `#256`, 연말 결산 `#197`)을 속성별로 판독할 전용 보드가 없다.
     - 일반 이벤트 호환값(`twa`에 Android 네이티브 혼입, `pwa`에 Windows 네이티브 혼입, `ios_native`에 macOS 혼입)이 분해되지 않고, `#169` 반영 전 웹 최초 익명 가입이 포함된 `login_success`가 단서 없이 `기기 연결`로 표시된다.
  3. **웹 어드민 `문의함`([`AdminFeedbackConsole.tsx`](../../apps/web/components/AdminFeedbackConsole.tsx))의 미완성 상태 전이**:
     - 상단에 `종료` 필터 탭이 있으나 백엔드([`AdminFeedbackController.java`](../../apps/api/src/main/java/com/watchlog/api/web/AdminFeedbackController.java), [`FeedbackService.java`](../../apps/api/src/main/java/com/watchlog/api/service/FeedbackService.java), [`FeedbackThreadEntity.java`](../../apps/api/src/main/java/com/watchlog/api/domain/FeedbackThreadEntity.java))에 스레드를 **`CLOSED`(종료)하거나 다시 여는 API·버튼이 없어** 영구 `0건`이다.
     - 사용자 측([`FeedbackController.java`](../../apps/api/src/main/java/com/watchlog/api/web/FeedbackController.java))에도 기존 문의 스레드에 추가 질문을 남기는 API가 없고, 관리자 화면에 문의자 환경(플랫폼·버전·로케일), 새로고침 버튼, 카테고리·검색 필터가 없다.
  4. **중복 리포트 메뉴 및 공개 공간(`함께`) 최소 안전장치 부재**:
     - [`/admin/report`](../../apps/web/app/admin/report/page.tsx)는 텔레그램 텍스트와 중복되고 어제 하루로만 고정되어 있으며, 상단 내비게이션([`layout.tsx`](../../apps/web/app/admin/layout.tsx))에 현재 탭 강조와 미답변 배지가 없다.
     - 유일한 사용자 공개 공간인 **`함께`(`discussions` · `comments`)에 스팸·광고·부적절 댓글이 올라왔을 때 개인 기록을 건드리지 않고 공개 노출만 숨길 관리 화면**이 없다.

- **변경 후 기대 동작 및 범위**:
  1. **텔레그램 브리핑 3종 + 인라인 1탭 웹 딥링크 + 시크릿 분리**:
     - 양방향 봇 polling/webhook 없이 단방향 HTML 브리핑과 `inline_keyboard` URL 버튼만 사용한다.
     - **매일 09:00 KST 모닝 브리핑**(전일 + 직전 7일 평균 대비 증감, 5대 플랫폼·AI 요약, 관찰 중 신규 기능 시그널, 미답변 문의 수, 정상 시 1줄 압축 K8s 상태 + 웹 바로가기 버튼), **매주 월요일 09:05 KST 주간·출시 판정 브리핑**(7일·28일 추세 및 14일/28일 관찰 기능 판정 요약), **새 문의·추가 문의 즉시 알림**(한글 카테고리 + 플랫폼·버전 + `/admin/feedback?thread=<id>` 직결 버튼)을 운영한다.
     - `deploy/argocd-notifications-cm.yaml` 평문 시크릿을 Secret 참조로 전환하고 노출된 기존 봇 토큰을 로테이션한다.
  2. **모바일 퍼스트 웹 어드민 4탭 통합 관제실 (`/admin/*`)**:
     - 휴대폰(360px~)에서 텔레그램 링크를 눌러 바로 판독·답변·종료·숨김 처리가 끝나도록 모바일 카드/마스터-디테일 전환을 기본으로 하고, 데스크톱(768px/1024px+)에서 다단 관제 레이아웃으로 확장한다.
     - **`1. 개요`(`/admin`, 기존 `/admin/report` 통합·리다이렉트)**: 오늘·어제·7일·28일 스코어카드, 5대 플랫폼+AI 8구분 현황판, 날짜 선택(`?date=YYYY-MM-DD`) 운영 리포트, K8s·마이그레이션 상태, `텔레그램 브리핑 지금 발송` 버튼.
     - **`2. 기능·유입 분석`(`/admin/analytics`)**: 상단 `7·14·28·30·90·180일` + 기준 종료일(`end=YYYY-MM-DD`) 컨트롤 바, **출시 기능 판정 보드**(달력·회상 28일 플랫폼별 탭, 이야기 티켓 `recipient` 퍼널, AI 연결·질문 복사·위시리스트, 아껴둔 이야기·책 표지 레일·`/about` 스토어 클릭·연말 결산), 유입 전환 표, `eventName`·`platform` 필터형 이벤트 탐색기.
     - **`3. 문의함`(`/admin/feedback`)**: `?thread=<id>` 직결 열기, 관리자 **`답변 보내기` · `답변 보내고 종료` · `문의 종료`(`CLOSED`) · `다시 열기`(`OPEN`)**, 사용자 추가 답글(`OPEN` 자동 재전환 + 텔레그램 알림, `CLOSED` 스레드는 새 문의 유도), 진단 메타데이터(nullable 하위 호환) 표시, 새로고침·카테고리·검색·페이지네이션.
     - **`4. 함께 관리`(`/admin/together`)**: 최근 공개 댓글 조회·검색·필터 및 **소프트 숨김(`comments.hidden_at`) / 복구** — 개인 타임라인 기록(`watch_logs`) 불변, 공개 API 필터만으로 전 플랫폼 즉시 반영.

- **동작을 확인할 시나리오와 기대 결과**:
  1. **텔레그램 브리핑 및 딥링크**: 모닝·주간 브리핑과 문의 알림이 지정 HTML 포맷 및 `inline_keyboard` URL 버튼으로 발송되며, 문의 알림 버튼 탭 시 휴대폰 브라우저에서 `/admin/feedback?thread=<id>`가 해당 스레드를 즉시 연다. 텔레그램 발송 실패 시에도 사용자 문의 저장은 실패하지 않는다.
  2. **14일·28일 완료 구간 판정 조회**: `/admin/analytics?days=14&end=2026-12-30` 또는 `?days=28&end=2027-01-19` 조회 시 `[end - days일 00:00 KST, end 00:00 KST)` 완료 구간으로 개요·유입·달력(`PR #348` 플랫폼 분리 포함)·신규 출시 기능 보드가 일치된 경계로 집계된다.
  3. **5대 플랫폼·AI 분해 표기**: `androidRuntime=native`, `windowsRuntime=native`, `osFamily=macos` 신호에 따라 `Web`·`PWA`·`Android 네이티브`·`Android 구 TWA`·`iPhone·iPad`·`macOS`·`Windows`·`AI(MCP)`가 섞이지 않고 분해되며, `#169` 전까지 `로그인·연결`에 웹 신규 익명 포함 주의 문구가 표시된다.
  4. **문의 상태 전이 및 추가 답글**: 관리자가 문의를 `CLOSED`로 종료하면 `종료` 탭 카운트가 즉시 증가하고, 사용자가 `ANSWERED` 스레드에 추가 답글을 남기면 `OPEN`으로 재전환되어 텔레그램 알림이 발송된다. 반면 `CLOSED` 스레드에 추가 답글 요청 시 `409 feedback_thread_closed`로 저장 `0건`이 보장되고 새 문의 안내가 표시된다. 메타데이터 미전송 구버전 네이티브 앱의 문의 등록도 정상 성공한다.
  5. **`함께` 공개 댓글 소프트 숨김과 개인 기록 보존**: 관리자가 공개 댓글을 숨김 처리하면 `GET /api/discussions/latest`·`/all`·`/{id}/comments`에서 즉시 제외(가시 댓글 0건 토론방은 피드 제외)되지만, 작성자의 `watch_logs`·`watch_log_history`·`sync/pull` 결과는 전후 **변경 `0건`**으로 보존되며 복구 시 다시 노출된다.
  6. **관리자 보안·추적 격리 경계**: 4개 탭과 모든 `/admin/api/*` 프록시는 Cloudflare Access 뒤에서 동작하며 브라우저 번들에 관리자 토큰이나 시크릿이 노출되지 않고, 제품 GA4·Clarity·자체 analytics·PWA 스크립트가 로드되지 않는다(`admin-boundary.test.mjs` 통과).

- **근거 · 대상 사용자 · 운영 확인 지표**:
  - **근거**: `2026-12-26` 어드민·텔레그램 전수 코드 감사 및 제품 오너 운영 피드백(*"웹 어드민은 거의 쓰지 않고 텔레그램 알림만 확인 중이므로 텔레그램과 웹 어드민을 함께 전면 개편"*), [2027년 1월 제품 계획](january-2027-product-plan-2026-12-06.md)의 `12/30`~`01/19` 판정 일정.
  - **대상**: `ottline` 운영자·기획·본부(내부 관제 화면 및 텔레그램) 및 문의하기·`함께`를 이용하는 한·영 사용자.
  - **운영 확인 기준**: ① `12/30`~`01/19` 모든 출시 후 14일·28일 판정을 별도 수동 DB 쿼리 없이 `/admin/analytics`와 월요 주간 브리핑만으로 판독 가능할 것, ② 문의 미답변 24시간 초과 건수 및 미정리(`OPEN`/`ANSWERED` 방치) 스레드를 `CLOSED` 전이로 정리 가능할 것, ③ 커밋·로그 내 시크릿 평문 `0건`.

- **담당 및 실행 카드 분리 제안**:
  - **기획 담당**: 제품 기획 담당 ([#365](https://github.com/chawon/ott/issues/365))
  - **관리 본부**: 우선순위·착수 순서 조율 및 아래 실행 카드 배정
    1. **운영/인프라**: `deploy/argocd-notifications-cm.yaml` 시크릿 분리 및 텔레그램 봇 토큰 로테이션
    2. **API**: 브리핑 3종·딥링크, `14·28일`·`end`·출시 판정 집계, 문의 `CLOSED`/추가 답글/진단 메타데이터, `함께` 댓글 소프트 숨김 API·공개 피드 필터
    3. **Web/PWA**: 모바일 퍼스트 `/admin` 4탭 개편 + 웹 사용자 문의함(`FeedbackInbox`) 추가 답글·종료 안내·메타데이터 전송
    4. **네이티브 4종 (`Android` · `Apple` · `Windows`, 비차단 후속)**: 차기 정기 앱 업데이트 시 문의 진단 메타데이터 전송 및 추가 답글 UI 반영

---

## 공통 목표와 플랫폼 차이

- **[기능 기준표](../feature-matrix.md) 관련 항목 및 4대 불변식**:
  - 관련 항목: `2. 기록 저장·수정·이력` · `4. 동기화·오프라인` · `6. 함께 공개 이야기·댓글` · `9. 문의·도움말` · `10. 언어·접근성·상태 안내`.
  - **불변식 1 — 단방향 브리핑 + 웹 딥링크 (`No Polling / No Inbound Webhook`)**: 텔레그램 봇 `getUpdates` polling이나 외부 공개 webhook을 도입하지 않는다. 모든 알림은 단방향 `sendMessage`와 `inline_keyboard` URL 버튼으로만 전송하고 상태 변경 액션은 Cloudflare Access로 보호된 모바일 웹 어드민에서만 수행한다.
  - **불변식 2 — 관리자 경계·시크릿·비공개 통계 보호**: 관리자 토큰(`X-Admin-Token`)은 서버 컴포넌트와 `/admin/api/*` BFF 내부에서만 주입하며 클라이언트에 노출하지 않는다. 관리자 경로(`/admin/*`)에서는 제품 분석·PWA 스크립트를 배제하고 운영자 계정(`EXCLUDED_ADMIN_ID`) 활동은 집계에서 제외한다. 시크릿 원문과 비공개 운영 통계·개인 활동 정보는 코드·매니페스트·공개 이슈에 남기지 않는다.
  - **불변식 3 — 하위 호환 문의 상태 전이 (`OPEN` ↔ `ANSWERED` ↔ `CLOSED`)**: 진단 메타데이터(`clientPlatform`, `appVersion`, `osFamily`, `locale`)는 모두 선택(nullable) 필드로 수용해 기존 배포된 네이티브·웹 클라이언트의 문의 생성·조회가 중단 없이 동작해야 한다. `CLOSED` 스레드는 사용자 임의 재오픈을 막고 새 문의 스레드로 유도해 문의 이력 단위를 명확히 유지한다.
  - **불변식 4 — `함께` 소프트 숨김의 개인 기록 절대 비침해**: 공개 댓글 숨김(`comments.hidden_at`)은 공개 피드·댓글 조회 필터에만 작용하며, 사용자의 개인 기록(`watch_logs`), 수정 이력(`watch_log_history`), 증분 동기화(`sync_delivery` / `GET /api/sync/pull`)를 일절 수정하거나 삭제하지 않는다.

- **플랫폼별 지원 범위와 허용된 차이**:
  - **Web `/admin/*` (관리자 전용)**: 한국어 단일 로케일(`locale="ko"`), 라이트 테마 고정(`#F8F6F2` 배경 · `#FFFFFF` 카드 · `#1E4D8C` 네이비), 모바일(360px~) 및 데스크톱(768px/1024px+) 반응형 4탭 제공.
  - **사용자 문의함 (`Web/PWA` 즉시 반영 · `Android`/`iPhone·iPad`/`macOS`/`Windows` 비차단 후속)**: Web/PWA는 이번 개편에서 기존 스레드 추가 답글·`CLOSED` 안내·진단 메타데이터 전송을 즉시 지원한다. 네이티브 4종은 기존 스레드 목록·상세 조회 및 새 문의 작성이 그대로 동작하며(관리자가 종료한 스레드는 상태 `종료`/`Closed`로 표시), 스레드 내 추가 답글 입력과 버전 메타데이터 전송은 각 앱의 다음 정기 릴리스에서 후속 반영한다(**허용된 단계적 차이**).
  - **`함께` 공개 피드 (5대 플랫폼 공통 즉시 적용)**: 서버 공개 조회 쿼리에서 `hidden_at is null` 필터를 적용하므로 Web과 네이티브 4종 모두 앱 업데이트 없이 숨김·복구가 즉시 반영된다.
  - **은퇴한 큐레이터 보관 계약 유지**: [`AdminCuratedContentController.java`](../../apps/api/src/main/java/com/watchlog/api/web/AdminCuratedContentController.java) 및 `/internal/admin/analytics/curated`의 읽기 전용 보관 계약([`api-curator-retirement-2026-11-22.md`](api-curator-retirement-2026-11-22.md))은 그대로 유지하고, 웹에서 참조하지 않는 미사용 BFF 프록시(`apps/web/app/admin/api/curated-contents/[[...path]]/route.ts`)만 제거한다.

---

## 공통 계약

### 1. 텔레그램 알림 3종 포맷 · 스케줄 · 인라인 딥링크 계약

- **공통 전송 설정**:
  - 환경변수 `ADMIN_PUBLIC_BASE_URL`(기본값 `https://ottline.app`)을 기준으로 `reply_markup.inline_keyboard` URL 버튼을 생성한다.
  - HTML `parse_mode` 사용 시 사용자 입력 문자열(문의 제목·본문 미리보기 등)은 반드시 `<`, `>`, `&` HTML 이스케이프 후 삽입해 마크업 깨짐과 인젝션을 방지한다.
  - 전송 실패 시 예외를 삼키고 토큰이 마스킹된 경고 로그만 남겨 본 요청(문의 작성 등)에 영향을 주지 않는다.

| 알림 종류 | 발송 시점 / 트리거 | 핵심 포함 항목 (KST 기준) | `inline_keyboard` URL 버튼 |
| --- | --- | --- | --- |
| **① 모닝 브리핑** | 매일 `09:00 KST` (`0 0 0 * * *` UTC) 및 수동 발송 요청 시 | • **핵심 활동**: 전일 `[D-1 00:00, D 00:00)` 행동 사용자·실행 세션·첫 기록·기록 사용자·신규 기록(DB)·로그인/연결(`#169` 주의 표기) 및 **직전 7일 `[D-8, D-1)` 일평균 대비 증감률**(분모 `0`이면 `-`)<br>• **플랫폼·AI 요약**: `Web/PWA`·`Android`·`iPhone·iPad`·`Mac`·`Windows` 행동 사용자 및 `AI(MCP)` 조회·위시리스트 저장<br>• **관찰 중 기능 시그널**: 달력 열기·회상 상세, 이야기 티켓 발행·수신자 열람, 책 표지 레일, 아껴둔 이야기 전환<br>• **운영·인프라**: 현재 `OPEN` 미답변 문의 수(`24h+` 경과 건수 경고), K8s 전체 `Running` 및 외부 연동 무오류 시 `✅ 정상 [이미지 태그]` 1줄 압축(오류·비정상 Pod 시에만 상세 노출) | • `📊 어드민 개요` → `{base}/admin`<br>• `🚀 출시 판정 보드` → `{base}/admin/analytics?days=14`<br>• `📬 문의함` → `{base}/admin/feedback` |
| **② 주간 · 출시 판정 브리핑** | 매주 월요일 `09:05 KST` (`0 5 0 * * MON` UTC) | • **주간 추세**: 직전 완료 7일(월~일) 핵심 활동·플랫폼 비중 및 **그 전주 7일 대비 증감률**, 직전 완료 28일 누적 요약<br>• **출시 기능 판정 요약**: 현재 활성 관찰 기능들의 직전 완료 14일 / 28일 핵심 퍼널 수치 요약 | • `🚀 14·28일 출시 판정 보드` → `{base}/admin/analytics?days=28`<br>• `📊 어드민 개요` → `{base}/admin` |
| **③ 새 문의 · 추가 문의 알림** | 사용자 `createThread` 또는 기존 스레드 `addUserMessage` 커밋 직후 | • 머리말: 신규 `📬 [ottline] 새 문의 도착 · [{한글카테고리}]` / 추가 `💬 [ottline] 추가 문의 도착 · [{한글카테고리}]`<br>• 제목(없으면 `제목 없음`), 작성 환경(`{platformLabel} {appVersion} ({locale})`, 미전송 시 `환경 미상`) · `user {앞8자리}`<br>• 본문 280자 미리보기(HTML 이스케이프) 및 현재 전체 `OPEN` 미답변 누적 건수 | • `📬 이 문의 바로 열기` → `{base}/admin/feedback?thread={threadId}` |

- **배포 알림 시크릿 분리 ([`deploy/argocd-notifications-cm.yaml`](../../deploy/argocd-notifications-cm.yaml))**:
  - 매니페스트 내 평문 봇 토큰 URL과 `chat_id`를 제거하고 Argo CD Notifications Secret 자리표시자(`$telegram-bot-token`, `$telegram-chat-id`)를 참조하도록 변경한다. 기존 커밋 이력에 노출된 봇 토큰은 BotFather에서 재발급(revoke)한 뒤 OCI Vault / ExternalSecret과 Argo CD Secret에 동시 갱신한다.

### 2. 백엔드 집계 · 관리 API 확장 계약 (`/internal/admin/*` 및 `/api/feedback/*`)

모든 `/internal/admin/*` 엔드포인트는 기존 `X-Admin-Token` 검증과 운영자 계정(`EXCLUDED_ADMIN_ID`) 제외 규칙을 동일하게 적용한다.

#### 2-1. 일일 리포트 날짜 지정 및 운영 요약 확장
- `GET /internal/admin/report/daily?date=YYYY-MM-DD`
  - `date` 생략 시 기존과 동일하게 **어제(KST)**를 조회하며, `date` 지정 시 해당 KST 완료일 `[date 00:00, date+1 00:00)`을 조회한다(오늘 이후 미래 날짜는 `400`).
  - 응답 `DailyReportDto`에 다음 필드를 하위 호환 추가한다:
    - `baseline7dAverage`: 직전 7일 일평균 활동·도달·DB 신규 기록 요약(증감률 표시용)
    - `platforms`: 아래 2-2의 8구분 플랫폼 활동 요약
    - `feedbackSummary`: `{ openCount, overdue24hCount, overdue48hCount }`
- `POST /internal/admin/report/daily/send?date=YYYY-MM-DD` (선택 `date` 미지정 시 어제 브리핑 즉시 발송)
- `POST /internal/admin/report/weekly/send` (주간·출시 판정 브리핑 수동 테스트/재발송용)

#### 2-2. 통계 기간(`7·14·28·30·90·180일`) · 기준 종료일(`end`) · 플랫폼 분해 · 출시 판정 보드
- **`GET /internal/admin/analytics/overview?days=7|14|28|30|90|180&end=YYYY-MM-DD`** 및 **`GET /internal/admin/analytics/acquisition?days=7|14|28|30|90|180&end=YYYY-MM-DD`**:
  - 기존 `[7, 30, 90, 180]` 허용 집합을 **`[7, 14, 28, 30, 90, 180]`**으로 확장한다.
  - `end` 생략 시 기존처럼 조회 시점(KST 현재)까지 집계하고, `end=YYYY-MM-DD`(오늘 이하 KST 날짜) 지정 시 **`[end - days일 00:00 KST, end 00:00 KST)` 완료된 KST 일자 구간**으로 집계한다(`end > today(KST)` 시 `400`).
  - `resolvedPlatforms` 배열을 추가해 호환 코드와 런타임·OS 신호를 다음 8개 표준 키로 분해 반환한다(기존 `platforms` 배열은 하위 호환 유지):
    1. `web` (`platform = 'web'`)
    2. `pwa` (`platform = 'pwa'` 이고 `windowsRuntime != 'native'`)
    3. `android_native` (`platform = 'twa'` 이고 `androidRuntime = 'native'`, 또는 `platform = 'android_native'`)
    4. `android_twa` (`platform = 'twa'` 이고 `androidRuntime != 'native'`)
    5. `ios_native` (`platform = 'ios_native'` 이고 `lower(osFamily) != 'macos'`)
    6. `macos_native` (`platform = 'ios_native'` 이고 `lower(osFamily) = 'macos'`, 또는 `platform = 'macos_native'`)
    7. `windows_native` (`platform = 'pwa'` 이고 `windowsRuntime = 'native'`, 또는 `platform = 'windows_native'`)
    8. `ai_mcp` (기간 내 OAuth 승인 및 원격 MCP 도구 호출 고유 계정/클라이언트 활동 요약)
  - 네이티브 버전 세그먼트에 `macosAppVersions`, `windowsAppVersions`(수집된 `appVersion` / `clientVersion` 기준) 및 `androidRuntimeBreakdown`을 추가한다.
- **`GET /internal/admin/analytics/calendar?end=YYYY-MM-DD&platform=`**:
  - 기존 API 및 `PR #348`의 `platform` 분리(`기본 web·pwa·twa` / `android_native` / `ios_native` / `macos_native` / `windows_native`)를 그대로 웹 판정 보드에 연결한다.
- **`GET /internal/admin/analytics/launches?days=14|28|30&end=YYYY-MM-DD` *(신설 — 출시 기능 판정 보드 전용 요약)***:
  - 동일 `RESOLVED_EVENTS_CTE`(운영자·`test:true` 제외)와 KST 경계를 사용해 현재 관찰 중인 출시 기능 퍼널을 한 번에 반환한다:
    1. **`storyTicket` (`#250`)**: `shareSheetOpenActors`, `issueEvents`/`issueActors`, `shareOrCopyActors`, `recipientOpenSessions`/`recipientOpenActors`(`viewerRole='recipient'`), `senderSelfOpenActors`(`viewerRole='sender_self'`), `watchClickByActionType`(`direct_detail`/`platform_search`/`info_fallback`), `draftOpenActors`, `firstLogSessions`(`entrySource='story-ticket'` 또는 `entryPoint='story_ticket'` 경유 첫 기록)
    2. **`aiConnection` (`#226` · `#326`)**: `/ai/connect` 진입 세션, 질문 복사 이벤트/행위자, OAuth 승인 완료 계정 수(채널별 ChatGPT / 공용 MCP), MCP 타임라인 조회 수, 위시리스트 저장(`ai_wishlist_saved`)·초안(`ai_wishlist_draft`) 귀환 세션 수
    3. **`onboardingAndExplore` (`#304` · `#256` · `#175` · `#197`)**: 홈 `아껴둔 이야기` 노출·클릭·상태 전환, 첫 기록 책 탭 표지 레일 노출·선택·첫 기록, `/about` 플랫폼 스토어 카드 클릭(`guide_cta_click` 중 `placement='about_platform_card'` 타깃 플랫폼별 분해), `2026` 연말 결산 열람·공유·유입 전환

#### 2-3. 문의함 상태 전이(`CLOSED` / `OPEN`) · 사용자 추가 답글 · 진단 메타데이터 계약
- **Flyway additive migration (`feedback_threads`)**:
  - `closed_at TIMESTAMPTZ NULL`
  - `client_platform VARCHAR(32) NULL` (`web`, `pwa`, `android_native`, `ios_native`, `macos_native`, `windows_native` 등 허용 표준값 정규화, 알 수 없는 값은 `null`)
  - `app_version VARCHAR(64) NULL`, `os_family VARCHAR(32) NULL`, `locale VARCHAR(16) NULL`
- **사용자 API (`/api/feedback/*`, `X-User-Id` + `X-Device-Id` 활성 기기 인증)**:
  - `POST /api/feedback/threads`: 기존 `category`, `subject`, `body` 외에 선택 필드 `clientPlatform`, `appVersion`, `osFamily`, `locale`(모두 nullable)을 수용한다.
  - **`POST /api/feedback/threads/{id}/messages` *(신설)***:
    - 요청 본문: `{ "body": "...", "clientPlatform"?: "...", "appVersion"?: "...", "osFamily"?: "...", "locale"?: "..." }` (`body` 1~4,000자 검증)
    - 본인 소유 스레드가 아니면 `404`(또는 기존과 동일한 not found 오류)를 반환한다.
    - **`thread.status == CLOSED`**이면 메시지를 저장하지 않고 **`409 Conflict` (`{ "code": "feedback_thread_closed", "message": "Closed feedback thread cannot receive new replies" }`)**를 반환한다(저장 `0건`).
    - `OPEN` 또는 `ANSWERED`이면 `FeedbackAuthorRole.USER` 메시지를 저장하고 `thread.markOpen()`(`status = OPEN`, `closedAt = null`, `updatedAt = now()`), 전송된 진단 메타데이터가 있으면 최신 환경으로 갱신한 뒤 텔레그램 `[추가 문의 도착]` 알림을 발송한다.
- **관리자 API (`/internal/admin/feedback/*`, `X-Admin-Token`)**:
  - `GET /internal/admin/feedback/threads?status=OPEN|ANSWERED|CLOSED&category=QUESTION|BUG|IDEA|OTHER&q=&limit=50&cursor=` (필터·키워드 검색·커서 페이지네이션 및 상태별 전체 카운트 `counts: { all, open, answered, closed }` 함께 반환)
  - `POST /internal/admin/feedback/threads/{id}/reply`: 요청 본문 `{ "body": "...", "closeAfterReply"?: boolean }` — `closeAfterReply=true`이면 답변 저장과 동시에 `thread.markClosed()`(`status = CLOSED`, `closedAt = now()`), 생략/`false`이면 기존과 같이 `thread.markAnswered()`(`status = ANSWERED`, `closedAt = null`).
  - **`PATCH /internal/admin/feedback/threads/{id}/status` *(신설)***: 요청 본문 `{ "status": "OPEN" | "CLOSED" }` — 스팸·테스트·해결 완료 문의의 즉시 종료(`CLOSED`) 및 종료/답변 완료 문의의 재오픈(`OPEN`)을 처리한다.

#### 2-4. `함께 관리` 공개 댓글 소프트 숨김 계약 (`/internal/admin/together/*`)
- **Flyway additive migration (`comments`)**:
  - `hidden_at TIMESTAMPTZ NULL`, `hidden_reason VARCHAR(120) NULL`
  - 부분 인덱스(권장): `comments (discussion_id, created_at desc) where hidden_at is null`
- **관리자 API (`/internal/admin/together/*`, `X-Admin-Token`)**:
  - `GET /internal/admin/together/comments?visibility=VISIBLE|HIDDEN|ALL&locale=ko|en&q=&limit=50&cursor=`
    - 반환 필드: `commentId`, `discussionId`, `titleId`, `titleName`, `titleType`, `locale`, `authorName`, `userShortId`(`userId` 앞 8자리만 노출, 전체 UUID 비노출), `body`, `createdAt`, `hiddenAt`, `hiddenReason`
  - `PATCH /internal/admin/together/comments/{id}/visibility`
    - 요청 본문: `{ "hidden": true | false, "reason"?: "스팸/광고" | "부적절 표현" | "중복/테스트" | "기타: ..." }` (120자 이내)
    - `hidden=true` 시 `hidden_at = coalesce(hidden_at, now())`, `hidden_reason` 저장. `hidden=false` 시 `hidden_at = null`, `hidden_reason = null` 복구.
- **공개 `함께` API 반영 및 개인 기록 보존**:
  - `GET /api/discussions/{discussionId}/comments`는 `hidden_at is null`인 댓글만 반환한다.
  - `GET /api/discussions/latest` 및 `/api/discussions/all`은 `hidden_at is null`인 가시 댓글만 집계하며, 가시 댓글이 `0건`인 토론방은 목록에서 제외한다(`GET /api/discussions?titleId=` 단건 연결 확인도 가시 댓글 유무 기준으로 정합 유지하되, 새 댓글 작성 시에는 기존 `discussions` row를 재사용해 `title_id` unique 제약을 유지한다).
  - **`watch_logs` · `watch_log_history` · `sync_delivery`에는 어떠한 쓰기도 수행하지 않는다.**

### 3. 웹 어드민 4탭 IA · 모바일 반응형 · 문구 기준

#### 3-1. 라우트 및 모바일 퍼스트 레이아웃
- **4개 표준 라우트**:
  1. `/admin` — **`개요`** (기존 `/admin/page.tsx`의 `/admin/analytics` 리다이렉트를 해제하고 통합 홈 렌더링; 기존 `/admin/report`는 `/admin`으로 `date` 쿼리를 보존해 리다이렉트)
  2. `/admin/analytics` — **`기능·유입 분석`**
  3. `/admin/feedback` — **`문의함`** (`?thread=<uuid>` 쿼리 딥링크 지원, `/admin/api/feedback/[...path]` BFF가 `GET`·`POST`·`PATCH` 전달)
  4. `/admin/together` — **`함께 관리`** (`/admin/api/together/[...path]` 서버 BFF 프록시 신설, 기존 미사용 `/admin/api/curated-contents` 프록시 제거)
- **모바일 퍼스트 반응형 (`360px~767px` vs `768px+`)**:
  - 상단 헤더([`apps/web/app/admin/layout.tsx`](../../apps/web/app/admin/layout.tsx)): 모바일에서도 줄바꿈 깨짐 없이 한 손 탭 가능한 4탭 바(`min-h-11`, 활성 탭 네이비 `#1E4D8C` 밑줄·굵은 글씨 + `aria-current="page"`, `문의함` 옆 미답변 건수 배지)로 구성한다.
  - `개요` · `기능·유입 분석`: 핵심 수치는 `2열(모바일) → 4열(데스크톱)` 카드로 먼저 보여 주고, 넓은 일자별/차원별 상세 표는 모바일에서 요약 리스트 또는 접이식(`details`) 블록으로 감싸 초기 진입 시 가로 스크롤이 발생하지 않게 한다.
  - `문의함` · `함께 관리`: 모바일(`768px` 미만)에서는 **목록 화면 ↔ 선택 상세 화면** 단일 열 전환(`← 목록으로` 버튼 제공, `?thread=` 진입 시 즉시 상세 표시)으로 동작하고, 데스크톱(`1024px` 이상)에서는 좌측 목록·우측 상세 2단 레이아웃으로 표시한다.

#### 3-2. 한·영 사용자 노출 확정 문구표 및 어드민 표준 문구표 ([`DESIGN.md`](../../DESIGN.md) 준수)

사용자 문의함([`FeedbackInbox.tsx`](../../apps/web/components/FeedbackInbox.tsx) 및 후속 네이티브 문의 화면)에 새로 노출되는 추가 답글·종료 상태 문구는 한국어 해요체와 영어 `sentence case`를 따른다.

| 구분 / 위치 | 한국어 확정 문구 (해요체) | 영어 확정 문구 (`sentence case`) |
| --- | --- | --- |
| 사용자 문의 상태 배지 (`OPEN` / `ANSWERED` / `CLOSED`) | `확인 대기` / `답변 완료` / `종료` | `Waiting for review` / `Answered` / `Closed` |
| 사용자 스레드 추가 답글 입력 제목 | `추가 문의 남기기` | `Add a follow-up` |
| 사용자 스레드 추가 답글 입력 안내 (placeholder) | `답변 내용 중 더 궁금한 점이나 추가로 알려 주실 내용을 적어 주세요.` | `Share any follow-up details or questions about this reply.` |
| 사용자 스레드 추가 답글 전송 버튼 / 전송 중 | `추가 문의 보내기` / `보내는 중…` | `Send follow-up` / `Sending…` |
| 사용자 스레드 추가 답글 완료 안내 | `추가 문의를 남겼어요. 확인 후 다시 답변드릴게요.` | `Sent your follow-up. We’ll review it and reply again.` |
| 종료(`CLOSED`)된 문의 하단 안내 | `마무리되어 종료된 문의예요. 더 궁금한 점이 있으면 새 문의로 남겨 주세요.` | `This conversation is closed. Start a new message if you need more help.` |
| 종료된 문의 새 문의 이동 버튼 | `새 문의 남기기` | `Start a new message` |
| 추가 답글 전송 중 스레드가 이미 종료된 경우 (`409`) | `이미 종료된 문의라 답글을 더 남길 수 없어요. 새 문의로 남겨 주세요.` | `This conversation was just closed. Please start a new message instead.` |

어드민 내부 화면(`locale="ko"`) 표준 용어 정정 기준:

| 위치 | 기존 표기 | 개편 표준 표기 |
| --- | --- | --- |
| 상단 메뉴 4탭 | `통계` · `데일리 리포트` · `문의함` | **`개요`** · **`기능·유입 분석`** · **`문의함`** · **`함께 관리`** |
| DB 생성 건수 라벨 (`Admin.dbLogCreateCount` 및 텔레그램) | `신규 로그 수 (DB)` | **`신규 기록 수 (DB)`** (`로그` → `기록` 표준화) |
| `#169` 반영 전 `login_success` 라벨 | `기기 연결` | **`로그인·연결 (웹 신규 익명 포함)`** + `#169` 분리 예정 보조 설명 |
| 유입 설명 (`Admin.acquisitionDesc`) | `웹·PWA·Android에서 시작한 유입 세션이...` | **`웹·설치형 앱·외부 공유 링크에서 시작한 유입 세션이 실제 탐색과 첫 기록으로 얼마나 이어졌는지 확인합니다.`** |
| 문의함 관리자 액션 버튼 | `답변 보내기` (단일) | **`답변 보내기`** · **`답변 보내고 종료`** · **`문의 종료`** · **`다시 열기`** |
| `함께 관리` 관리자 액션 버튼 | *(신설)* | **`숨기기`** · **`다시 공개`** (`공개 중` / `숨김 처리됨` 배지) |

### 4. 검토한 대안과 결정 근거

- **대안 1 (텔레그램 채팅창 안에서 답장·종료 버튼·슬래시 명령어를 처리하는 양방향 봇 구축)**: 큐레이터 운영 당시 확인했듯 `getUpdates` polling 오프셋 관리·다중 Pod advisory lock·승인자 ID 검증·메시지 상태 불일치 복구 비용이 큰 반면, 휴대폰에서 인라인 URL 버튼 1탭으로 모바일 웹 어드민 해당 스레드/판정 보드를 여는 방식은 봇 상태 관리 복잡도가 `0`이면서 전체 대화 이력과 필터를 함께 볼 수 있다 → **기각하고 단방향 브리핑 + 1탭 모바일 웹 직결 채택**.
- **대안 2 (`함께` 스팸 처리 시 `comments`를 하드 삭제하거나 작성자의 `watch_logs`를 함께 비공개/삭제)**: 하드 삭제는 오조치 시 복구가 불가능하고, `watch_logs`를 건드리면 로컬 우선 동기화(`outbox`/`pull`) 충돌 및 개인 기록 침해가 발생한다 → **기각하고 `comments.hidden_at` 소프트 숨김으로 공개 피드만 즉시 차단하고 개인 기록은 100% 보존**.
- **대안 3 (사용자가 `CLOSED`된 스레드에도 계속 답글을 달아 재오픈하게 허용)**: 해결 완료 후 수주 뒤 다른 주제의 문의가 한 스레드에 섞이거나 스팸 스레드가 반복 재오픈될 수 있다 → **기각하고 `ANSWERED` 스레드에는 자유롭게 추가 답글(`OPEN` 자동 전환)을 허용하되, 관리자가 명시적으로 `CLOSED` 처리한 스레드는 새 문의 스레드를 열도록 분리**.

---

## 플랫폼별 반영

| 대상 | 변경과 소스 경로 | 검증 조건 | 상태와 근거 |
| --- | --- | --- | --- |
| **배포/보안 (`deploy/`)** | [`deploy/argocd-notifications-cm.yaml`](../../deploy/argocd-notifications-cm.yaml) 평문 텔레그램 봇 URL·`chat_id` 제거 및 Secret 참조 전환, 기존 노출 봇 토큰 재발급·시크릿 갱신 | 매니페스트·로그 내 시크릿 평문 `0건`, Argo CD 배포 알림 정상 수신 확인 | 본부 실행 카드 배정 대기 ([#365](https://github.com/chawon/ott/issues/365)) |
| **API (`apps/api`)** | `DailyReportService`·신규 주간 브리핑(`inline_keyboard` 버튼, `?date=`, 7일 대비 증감, 미답변 요약, K8s 1줄 압축), `FeedbackTelegramNotifier`(한글 카테고리·환경·`?thread=` 버튼·추가 문의 구분), `AdminAnalyticsController`·`AnalyticsService`·`AnalyticsMetricsQuery`(`14·28일`·`end`, 8구분 플랫폼 분해, `/launches` 판정 집계, `PR #348` 달력 플랫폼 연동), `FeedbackController`·`AdminFeedbackController`·`FeedbackService`(`CLOSED`/`OPEN` 상태 변경, `closeAfterReply`, 사용자 추가 메시지 `409` 경계, nullable 진단 메타데이터), `AdminTogetherController`·`CommentService`·`DiscussionService`(`comments.hidden_at` 소프트 숨김/복구 및 공개 피드 제외) | Flyway 마이그레이션 적용, 구버전 클라이언트 문의 하위 호환, `CLOSED` 추가 답글 `409` 및 저장 `0건`, `comments.hidden_at` 시 공개 피드 즉시 제외 및 `watch_logs` 변경 `0건`, `MockRestServiceServer` 텔레그램 포맷·버튼·HTML 이스케이프 검증, `Verify API` 통과 | 본부 실행 카드 배정 대기 ([#365](https://github.com/chawon/ott/issues/365)) |
| **Web/PWA (`apps/web`)** | [`apps/web/app/admin/`](../../apps/web/app/admin) 4탭(`개요`·`기능·유입 분석`·`문의함`·`함께 관리`) 모바일 퍼스트 전면 개편, `/admin/report` → `/admin` 리다이렉트, 미사용 `/admin/api/curated-contents` 프록시 제거, `/admin/api/feedback`(`PATCH` 추가)·`/admin/api/together` BFF 구성, [`FeedbackInbox.tsx`](../../apps/web/components/FeedbackInbox.tsx) 한·영 추가 답글·종료 상태 안내·웹 진단 메타데이터 전송, [`admin-boundary.test.mjs`](../../apps/web/lib/admin-boundary.test.mjs) 4탭 격리 테스트 확장 | 360px 모바일 및 1280px 데스크톱 레이아웃(초기 가로 스크롤 없음), `?thread=` 직결 열기·답변·종료·재오픈, `14·28일`+`end` 판정 보드 조회, `함께` 숨김/복구, 사용자 문의함 KO/EN 라이트/다크, 관리자 경계 테스트 및 `Verify Web` 통과 | 본부 실행 카드 배정 대기 ([#365](https://github.com/chawon/ott/issues/365)) |
| **Android** | 서버 `함께` 숨김 필터 즉시 적용(클라이언트 변경 불필요). 고객 문의 화면의 진단 메타데이터(`android_native`, `versionName`, `locale`) 전송 및 추가 답글 UI는 차기 정기 업데이트에 비차단 반영 | 현행 출시판(`2.0.12`) 문의 작성·목록·상세 조회 하위 호환 유지 | 비차단 후속 연동 |
| **iPhone** | 서버 `함께` 숨김 필터 즉시 적용. 고객 문의 화면 진단 메타데이터(`ios_native`, 버전, 로케일) 및 추가 답글 UI는 차기 정기 업데이트에 비차단 반영 | 현행 출시판(`2.0.5`) 문의 작성·조회 하위 호환 유지 | 비차단 후속 연동 |
| **iPad** | iPhone과 동일한 `apple-core` 공유 모듈 기준 비차단 후속 반영 | 현행 출시판(`2.0.5`) 하위 호환 유지 | 비차단 후속 연동 |
| **Windows** | 서버 `함께` 숨김 필터 즉시 적용. WPF 문의 화면 진단 메타데이터(`windows_native`, `2.0.7.0+`, 로케일) 및 추가 답글 UI는 차기 정기 업데이트에 비차단 반영 | 현행 출시판(`2.0.7.0`) 하위 호환 유지 | 비차단 후속 연동 |
| **macOS** | iPhone/iPad와 동일한 `apple-core` 공유 모듈 기준 비차단 후속 반영 | 현행 출시판(`2.0.5`) 하위 호환 유지 | 비차단 후속 연동 |
| **확장 프로그램 (Chrome·Edge·Whale)** | 관리자 화면·문의함·`함께` 직접 렌더링 대상 아님(웹으로 연결) | 변경 없음 | 영향 없음 |
| **토스 인앱** | 공개 번들에 관리자 화면 미포함 | 변경 없음 | 영향 없음 |
| **ChatGPT 앱 (원격 MCP)** | 관리자 화면 미포함. 익명화된 OAuth·MCP 도구 호출 집계만 어드민 `개요` 및 `기능·유입 분석`의 AI 카드에서 읽기 전용으로 집계(기존 `/chatgpt/mcp`·`/mcp` 응답 불변) | 기존 읽기 도구 및 심사 계정 동작 불변 확인 | 기존 계약 유지 |

---

## 출시와 복구

- **선행 변경과 단계별 배포 순서 (`AGENTS.md` 준수)**:
  1. **1단계 — 배포 알림 시크릿 분리 및 봇 토큰 로테이션**: `deploy/argocd-notifications-cm.yaml` 시크릿 참조 분리와 새 봇 토큰 Vault/K8s Secret 반영을 먼저 수행해 평문 노출 토큰을 무효화한다.
  2. **2단계 — API 배포 및 실제 응답 검증**: 검증된 `main` 전체 SHA로 API를 먼저 배포한다. Flyway additive 마이그레이션(`feedback_threads` 메타데이터·`closed_at`, `comments.hidden_at`), 기존 웹 어드민 및 구버전 앱 문의 API 하위 호환, 신규 `/internal/admin/*` 응답, 수동 모닝 브리핑 발송(`POST /internal/admin/report/daily/send`)을 실제 환경에서 확인한다(`PR #348` 병합 순서와 조율해 달력 네이티브 플랫폼 파라미터를 함께 연결).
  3. **3단계 — 동일 `main` SHA로 Web 배포**: API 검증 완료 직후 같은 SHA로 Web을 배포하고 Cloudflare Access 뒤에서 `/admin`(개요), `/admin/analytics?days=14`, `/admin/feedback?thread=...`, `/admin/together` 4개 탭과 휴대폰 텔레그램 인라인 버튼 진입을 실기기(모바일·PC)로 확인한다.
  4. **4단계 — 네이티브 앱 비차단 후속 반영**: Android·Apple·Windows 차기 정기 배포에 문의 메타데이터·추가 답글 UI를 포함하되, 어드민·텔레그램 개편 출시를 막지 않는다.
- **기존 데이터 보존 및 되돌리기(롤백) 기준**:
  - 추가되는 DB 컬럼(`closed_at`, 문의 메타데이터 4종, `comments.hidden_at`/`hidden_reason`)은 모두 `NULL` 허용 additive 컬럼이므로 기존 문의·댓글·개인 기록 데이터 유실이 없으며, Web 어드민만 이전 이미지로 되돌려도 기존 `/internal/admin/*` 기본 응답과 하위 호환된다.
  - `함께`에서 잘못 숨긴 댓글은 `/admin/together`의 `다시 공개`(`hidden=false`)로 즉시 복구된다.

---

## 출시 후 개선 판단

- **확인 구간 및 기준**: 개편 배포 직후 첫 `12/30`·`01/02`·`01/12`·`01/15`·`01/19` 출시 판정 일정(2주~4주 운영) 동안 실제 활용도를 점검한다.
- **유지 · 보완 판단 기준**:
  1. 텔레그램 모닝·주간 브리핑과 웹 `기능·유입 분석` 탭만으로 1월 계획의 모든 14일·28일 기능 판정이 추가 SQL 작업 없이 완결되는지 확인한다.
  2. `#169`(첫 기록·기기 연결 이벤트 귀속 정합화) 반영이 완료되면 `개요` 및 텔레그램 브리핑의 `로그인·연결` 임시 주의 배지를 제거하고 `신규 기기 시작` vs `실제 기기 연결(페어링)` 정식 분리 지표로 전환한다.
  3. 문의량이 늘어나 24시간 이상 미답변이 반복될 경우에만 선택 옵션이었던 `24시간 경과 미답변 리마인드 알림` 또는 `함께` 신규 댓글 알림 추가 여부를 재검토한다.
