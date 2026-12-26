# 어드민 기록 정착·충성 이용자 및 장르별(`영화`·`시리즈`·`책`) 리텐션 분석 보드 (`#381`)

> 작성일: `2026-12-26` (KST) · 기준 `main`: [`e4f9be4`](https://github.com/chawon/ott/commit/e4f9be4) (운영 API [`dc64470`](https://github.com/chawon/ott/commit/dc64470e807b02602e0fc7f25025f2f46197d86b) · 운영 Web [`b2f0e89`](https://github.com/chawon/ott/commit/b2f0e894f7b1b78a9202b60792f482d93e482ad3)) · 담당 역할: **제품 기획 담당** ([기획 이슈 #381](https://github.com/chawon/ott/issues/381))
>
> 기준 문서: [어드민·텔레그램 관제실 개편 (`#365`)](admin-and-telegram-operations-cockpit-2026-12-26.md) · [실사용 분석 지표 기준](../realistic-analytics-metrics.md) · [공통 API와 데이터 계약](../product-contracts.md) · [기능 기준표](../feature-matrix.md) · [2027년 1월 제품 계획](january-2027-product-plan-2026-12-06.md) · [DESIGN.md](../../DESIGN.md)

---

## 사용자 문제와 완료 조건

- **현재 동작과 판단 공백 (`main` `e4f9be4` 기준)**:
  1. **일회성 탐색자와 정착·충성 이용자의 미구분**:
     - 현행 [`/admin/analytics`](../../apps/web/app/admin/analytics/page.tsx) 및 [`AnalyticsMetricsQuery.java`](../../apps/api/src/main/java/com/watchlog/api/service/AnalyticsMetricsQuery.java)는 선택 기간에 1회 이상 방문·행동한 총인원(`qualifiedActors`, `firstLogCreateActors`, `logCreateActors`)과 개별 신규 기능 클릭/도달만 보여 준다.
     - 이 때문에 **1편만 시험 삼아 남기고 떠난 10명**과 **첫날 과거 감상작을 여러 편 몰아서 아카이빙하거나 매달 최소 1편 이상 꾸준히 기록을 이어가는 핵심 이용자 10명**이 동일하게 `기록 생성 10명`으로 보여 서비스의 실제 정착 층 두께를 판독할 수 없다.
  2. **`영화` · `시리즈` · `책` 간 소비·기록 호흡 차이 미반영**:
     - **`영화`(`movie`)**: 2시간 단발 완결 감상이라 `봤어요(DONE)` 신규 등록과 하루에 여러 편을 한꺼번에 남기는 **묶음 아카이빙**이 두드러진다.
     - **`시리즈`(`series`) · `책`(`book`)**: 한 작품을 마치는 데 수주~수개월이 걸린다. 따라서 특정 달에 **새 작품을 `0건` 추가했더라도 기존 작품의 회차·메모를 수정하거나 `보는 중/읽는 중(IN_PROGRESS)` 및 `아껴둔 이야기(WISHLIST)`에서 `봤어요/읽었어요(DONE)`로 완주·완독 전환([`WatchLogHistoryEntity.java`](../../apps/api/src/main/java/com/watchlog/api/domain/WatchLogHistoryEntity.java))**하며 활발히 이용하는 충성 계정이 존재한다. 신규 등록(`created_at`) 건수만으로 월간 활성을 재면 시리즈·책 충성 이용자가 비활성으로 누락된다.
     - 또한 묶음 등록에서도 영화는 `완주(DONE) 몰아 쓰기` 비중이 높은 반면, 책·시리즈는 `아껴둔 이야기(WISHLIST) 묶음 적립` 비중이 다를 수 있어 성격 구분이 필요하다.
  3. **통합 타임라인(`영상 + 책`) 교차 정착 가설의 미검증**:
     - `ottline`의 핵심 정체성인 **“영화·시리즈·책을 한 타임라인에 기록하는 개인 아카이브”**가 실제로 단일 장르(`영화 전용` · `시리즈 전용` · `책 전용`) 이용자 대비 더 깊은 누적 기록과 높은 월간 잔존율(`M1+`)을 만드는지 비교할 뷰가 없다.

- **변경 후 기대 동작 및 범위 (`안 1` — 4탭 IA 유지 + `/admin/analytics` 내 정착·충성 보드 추가)**:
  1. **클라이언트 추가 계측 `0건` · 도메인 스키마 변경 `0건`**: `180일` 만료가 없는 영구 도메인 테이블([`WatchLogEntity.java`](../../apps/api/src/main/java/com/watchlog/api/domain/WatchLogEntity.java), [`WatchLogHistoryEntity.java`](../../apps/api/src/main/java/com/watchlog/api/domain/WatchLogHistoryEntity.java), [`TitleEntity.java`](../../apps/api/src/main/java/com/watchlog/api/domain/TitleEntity.java), [`UserEntity.java`](../../apps/api/src/main/java/com/watchlog/api/domain/UserEntity.java), [`UserDeviceEntity.java`](../../apps/api/src/main/java/com/watchlog/api/domain/UserDeviceEntity.java))과 [`V39_2__analytics_merge_origins.sql`](../../apps/api/src/main/resources/db/migration/V39_2__analytics_merge_origins.sql) · [`AnalyticsObservation.java`](../../apps/api/src/main/java/com/watchlog/api/service/AnalyticsObservation.java)의 단일 운영자 제외 기준만으로 읽기 전용 집계 API(`GET /internal/admin/analytics/retention`) 1종을 신설한다.
  2. **장르 스코프 전환(`전체` | `영화` | `시리즈` | `책`)과 4대 정착·충성 뷰 제공**:
     - **뷰 A**: 누적 타임라인 두께 5구간 분포(`1편` · `2~4편` · `5~9편` · `10~29편` · `30편+`) 및 다기기(`2대+`)·AI 연결 기록자 스냅샷
     - **뷰 B**: 묶음 등록(“한 번에 여러 개 등록”) — 첫 기록 당일 편수 분포(`1편` · `2~4편` · `5편+`)·묶음 성격(`완주 포함` vs `아껴둔 이야기 전용`) 및 선택 기간 내 `하루 3편+` / `5편+` 묶음 기록 활동
     - **뷰 C**: 월간 꾸준 기록(“한 달에 최소 1개 이상 기록·완주 갱신”) — `신규 등록 계정` + `진행·완주 갱신 전용 계정` 상호 배타 월별 추이, 직전 완료월 기준 `2개월 연속`·`3개월 연속+`·`최근 3개 완료월 중 2개월+ 꾸준 기록자`, 첫 기록 월별 `M0 → M1 → M2 → M3` 잔존표 및 첫날 묶음 등록 여부별 `M1` 잔존 비교
     - **뷰 D**: 장르별(`영화`·`시리즈`·`책`) `진행 중 / 아껴둔 이야기 → 완주·완독` 전환율·소요 일수 중앙값 및 5대 취향 조합(`영화 전용` · `시리즈 전용` · `책 전용` · `영화+시리즈` · `영상+책 교차`) 정착 비교표
  3. **어드민 2차(`#367` · `#368`) 비차단 배정**: 진행 중인 [`#367`](https://github.com/chawon/ott/issues/367)·[`#368`](https://github.com/chawon/ott/issues/368) 2차(`개요` 통합 홈 · `함께 관리` 공개 댓글 숨김/복구 · 브리핑 발송 전환)를 지연시키지 않도록 독립 후속 실행 단위로 분리하고, 배포 완료 후 주간 텔레그램 브리핑에 코어 정착 지표 요약 1줄만 선택 연결한다.

- **동작을 확인할 시나리오와 기대 결과**:
  1. **시리즈·책 진행 갱신 전용 이용자의 월간 활성 포착 및 상호 배타 합계**: `11월`에 책 1권을 `읽는 중(IN_PROGRESS)`으로 생성한 이용자가 `12월`에는 새 작품을 추가하지 않고 해당 책을 `읽었어요(DONE)`로 변경(`watch_log_history` 2번째 스냅샷)한 경우, `end=2027-01-01` 조회 시 `2026-12` 완료월의 **`진행·완주 갱신 전용 계정` `1명`**, **`신규 등록 계정` `0명`**, **`월간 전체 활성 기록자` `1명`**, **`2개월 연속(11~12월) 기록자` `1명`**으로 집계된다(`신규 등록 계정 + 진행·완주 갱신 전용 계정 == 월간 전체 활성 기록자`, `첫 기록월 계정 + 재방문 기록자 == 월간 전체 활성 기록자`).
  2. **과거 감상일(`watched_at`) 소급 입력과 묶음 등록(`created_at`) 분리**: 신규 이용자가 `2026-12-20` 하루(KST) 동안 감상일(`watched_at`)이 `2021~2025년`인 영화 5편을 `봤어요(DONE)`로 연속 등록하면, 과거 연도별 분산이 아니라 **`2026-12-20` 첫 기록일 `5편 이상 묶음 등록(완주 포함 묶음)` `1명`** 및 구간 내 **`하루 5편+ 묶음 등록 계정` `1명`**으로 집계된다.
  3. **완료월 vs 진행 중 부분 당월 분리 및 미도래 코호트 표시**: `end=2026-12-26` 조회 시 완료월 기준선은 `2026-11`로 고정되고 `2026-12 (12/01 ~ 12/25 · 진행 중)`은 별도 참고 열로 분리되어 `12월` 미활동 계정이 연속 기록 중단으로 오판되지 않는다. `2026-11` 첫 기록 코호트(`M0`)의 `M1`(`2026-12`) 칸은 `0%`가 아니라 **`미도래(not_reached)`**로 표시되며, `end=2027-01-01`에서 `2026-12` 전체가 완료되면 정식 `M1` 잔존율로 전환된다.
  4. **5대 취향 조합 완전 분할 및 운영자·병합 제외 일관성**: 적격 활성 기록을 보유한 모든 계정은 `영화 전용` · `시리즈 전용` · `책 전용` · `영화+시리즈` · `영상+책 교차` 5개 집단에 **중복·누락 없이 정확히 1회씩** 배정된다(5개 집단 계정 합 == `전체(all)` 적격 기록 보유 계정 수). `ANALYTICS_EXCLUDED_PAIRING_CODES` 운영자 계정, `analytics_excluded_watch_logs` 운영자 병합 출처 기록, 소프트 삭제 기록(`deleted_at is not null`), 합성 `test=true` 계정은 모든 분모·분자에서 제외된다.
  5. **개인정보·점수 모델 비도입 경계**: API 응답과 로그 어디에도 개별 `userId`, `pairingCode`, `nickname`, `note` 원문이 포함되지 않으며, 임의 가중치 기반 ‘충성도 점수’를 산출하지 않는다.

- **담당 및 실행 카드 구성**:
  - **기획 담당**: 제품 기획 담당 ([#381](https://github.com/chawon/ott/issues/381))
  - **본부 조율 및 실행 배정 요청**: 본부 검토 후 `#367`·`#368` 2차 비차단 후속 실행 카드(API 읽기 전용 집계 · Web/PWA `/admin/analytics` 보드) 배정

---

## 공통 목표와 플랫폼 차이

- **[기능 기준표](../feature-matrix.md) 및 [실사용 분석 지표 기준](../realistic-analytics-metrics.md) 정합 불변식**:
  - **불변식 1 — 점수 모델·개별 이용자 감시 배제**: 개인을 서열화하는 복합 점수 모델을 만들지 않고([`realistic-analytics-metrics.md`](../realistic-analytics-metrics.md#L17-L24)), 개인 프로필·메모·연결 코드는 본인 외 화면에 노출하지 않는다([`AGENTS.md`](../../AGENTS.md)). 모든 수치는 익명 집합 분포·코호트 건수·중앙값·비율로만 반환한다.
  - **불변식 2 — 단일 운영자·병합 제외 기준 재사용**: [`AnalyticsObservation.java`](../../apps/api/src/main/java/com/watchlog/api/service/AnalyticsObservation.java#L20-L58)의 `EXCLUDED_ACCOUNTS`(`EXCLUDED_ADMIN_ID` ∪ `chatgpt.review-pairing-code` ∪ `analytics.excluded-pairing-codes`) 및 `ELIGIBLE_WATCH_LOGS`(`analytics_excluded_watch_logs` 제외)를 그대로 재사용해 기존 개요·출시 보드·일일 보고와 모수 기준을 100% 일치시킨다.
  - **불변식 3 — 상호 배타 분할과 동일 코호트 분자·분모(`<= 100%`)**: 모든 비율 지표는 분모 계정/기록 집합을 먼저 확정한 뒤 그 부분집합만 분자로 세어 `100.0%` 초과를 원천 차단한다. 분모가 `0`이면 숫자 필드는 `0.0`과 `availability: "empty"`(화면 `대상 없음 (0명) · —`)를 반환하고, 아직 완료되지 않은 코호트 미래 월은 `availability: "not_reached"`(화면 `미도래`)로 `0.0%`와 구분한다.
  - **불변식 4 — 기존 4탭 어드민 보안·디자인 경계 유지**: Web `/admin/analytics` 단일 한국어(`locale="ko"`), 라이트 중립 팔레트(`#F8F6F2` · `#FFFFFF` · `#0F0F0F` · `#1E4D8C`, 통계 강조에 오렌지 `#FF9933` 면 채움 미사용, 모서리 `8px`), `Cache-Control: no-store`, `noindex`, 제품 추적 미로드(`admin-boundary.test.mjs`)를 그대로 지킨다.

- **플랫폼별 지원 범위와 허용된 차이**:
  - **API · Web `/admin/analytics`**: 서버 동기화(`watch_logs` · `watch_log_history`) 데이터 기반 읽기 전용 집계 및 반응형(360px 모바일 · PC) 보드 제공.
  - **Android · iPhone · iPad · Windows · macOS · 확장 프로그램 · 토스 인앱 · ChatGPT 앱**: 클라이언트 변경 `0건`. 모든 플랫폼에서 동기화된 기록과 수정 이력이 이미 동일한 `watch_logs`·`watch_log_history`로 적재되므로 기존 설치 앱의 활동도 즉시 분석에 반영된다. *(단, 기기 연결·동기화 없이 로컬 저장소에만 머물러 서버에 한 번도 전송되지 않은 순수 오프라인 기록은 서버 DB 집계 범위 밖임을 보드 하단 안내에 명시한다.)*

---

## 공통 계약

### 1. 엔드포인트 및 파라미터 계약

- **경로**: `GET /internal/admin/analytics/retention` (관리자 `X-Admin-Token` 검증 필수, Web 프록시 `/admin/api/analytics/retention` 경유, `Cache-Control: no-store`)
- **쿼리 파라미터**:
  - `days`: 선택, 기본값 `28`, 허용값 `{7, 14, 28, 30, 90, 180}` (허용 외 값은 `400 unsupported_analytics_window`) — 묶음 등록 코호트·기간 활동 구간 `[from, to) = [end - days일 00:00 KST, end 00:00 KST)`에 사용
  - `end`: 선택, `YYYY-MM-DD` (기본값 = 조회 시점 KST 오늘 `today`, 허용 `end <= today`, 미래 날짜는 `400`) — 모든 기록·이력 스냅샷의 상한 시각 `to = end 00:00 KST`
  - `scope`: 선택, 기본값 `all`, 허용값 `all | movie | series | book` (대소문자 정규화, 허용 외 값은 `400 unsupported_retention_scope`) — 뷰 A·B·C의 집계 대상 장르(`all`이면 전체, 그 외 `titles.type = scope`). 뷰 D(장르별 완주 호흡 및 5대 취향 조합 비교표)는 장르 간 대조를 위해 항상 전체 장르 비교 결과를 함께 반환한다.
- **트랜잭션 격리**: `@Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)`로 단일 조회 내 뷰 A~D 합계 일관성을 보장한다.

### 2. 공통 적격 모집단 및 시점·완료월 경계 규칙

1. **적격 활성 기록(`scoped_active_logs` / 전체 `all_active_logs`)**:
   - [`AnalyticsObservation.ELIGIBLE_WATCH_LOGS`](../../apps/api/src/main/java/com/watchlog/api/service/AnalyticsObservation.java#L52-L58)(`excluded_accounts` 및 `analytics_excluded_watch_logs` 제외)와 `titles`(`titles.deleted_at is null`), `users`(`join users u on u.id = log.user_id` — 서버 전체 삭제 계정 제외)를 조인한 행 중 아래 조건을 모두 만족하는 기록:
     - `log.user_id is not null`
     - `log.created_at < to` (`end 00:00 KST` 이전 생성)
     - `log.deleted_at is null` *(참고: 소프트 삭제된 기록은 현재 타임라인 보유 깊이·취향 조합·월간 정착 활동에서 제외하여 오입력 후 삭제한 기록이 충성 지표를 부풀리지 않게 한다)*
     - 합성 QA 제외: `not exists (select 1 from analytics_events e where e.user_id = log.user_id and e.occurred_at < to and e.properties->>'test' = 'true')`
2. **적격 후속 이력(`eligible_progress_updates`) — 초기 생성 스냅샷 중복 제거 및 실질 변경 판정**:
   - [`LogService.create`](../../apps/api/src/main/java/com/watchlog/api/service/LogService.java#L242-L244)와 [`SyncService`](../../apps/api/src/main/java/com/watchlog/api/service/SyncService.java#L414-L416)는 기록 최초 생성 시에도 `watch_log_history`에 첫 스냅샷(`rn = 1`)을 함께 남긴다.
   - 따라서 각 `log`별로 `h.recorded_at >= log.created_at` 및 `h.recorded_at < to` 범위의 `watch_log_history`를 `recorded_at ASC, id ASC`로 번호 매겼을 때(`rn = 1, 2, ...`):
     - **`rn = 1`은 초기 생성 스냅샷**(`initial_status = coalesce(h_1.status, log.status)`)으로만 사용하고 후속 갱신 횟수에는 세지 않는다(`h.recorded_at < log.created_at`인 과거 병합 이전 스냅샷은 대표 기록의 생성 시점 기준을 오염시키지 않도록 제외).
     - **`rn >= 2`이면서 직전 스냅샷(`rn - 1`)과 비교해 `status`, `season_number`, `episode_number`, `rating`, `note` 중 하나 이상이 실제로 달라진(`IS DISTINCT FROM`) 스냅샷만** 적격 진행·완주 갱신(`eligible_progress_updates`, 발생 시각 `h.recorded_at`)으로 인정한다(내용 변경 없는 동일 값 재전송은 제외).
3. **KST 완료월(`completedMonths`)과 진행 중 부분월(`partialMonth`) 경계**:
   - `end`가 월 1일(`end.getDayOfMonth() == 1`, 예: `2027-01-01`)이면 직전 달(`2026-12`)까지가 완전히 닫힌 **완료월(`anchorCompletedMonth = YearMonth.from(end).minusMonths(1)`)**이며 `partialMonth = null`이다.
   - `end`가 월 2일 이후(`end.getDayOfMonth() > 1`, 예: `2026-12-26`)이면 `[2026-12-01, 2026-12-26)`은 **진행 중 부분월(`partialMonth`, `2026-12-01 ~ 2026-12-25`)**로 별도 분리하고, 확정 완료월 기준선은 **`anchorCompletedMonth = 2026-11`**이 된다.
   - 월별 추이와 코호트 표는 `anchorCompletedMonth`를 포함한 최근 최대 **6개 완료월**(`[anchorCompletedMonth - 5개월, anchorCompletedMonth]`)을 기본 창으로 사용한다.

### 3. 4대 뷰별 세부 지표 · 분모 · 분자 정의

#### 3-1. 뷰 A — 누적 타임라인 두께 & 연결 정착 스냅샷 (`scope` 적용)

| 지표 그룹 | 분모 (모수) | 세부 버킷 / 분자 정의 | 불변식 및 표시 규칙 |
| --- | --- | --- | --- |
| **보유 기록 편수 5구간 분포**<br>(`depthBuckets`) | `totalRecordedUsers`: `scoped_active_logs`를 `>= 1편` 보유한 고유 계정 수 (`totalActiveRecords`: 해당 기록 총합) | 계정별 보유 편수 `cnt` 기준 상호 배타 5구간:<br>• `1` (`1편 · 탐색`)<br>• `2_4` (`2~4편 · 초기`)<br>• `5_9` (`5~9편 · 취향 형성`)<br>• `10_29` (`10~29편 · 정착`)<br>• `30_plus` (`30편 이상 · 헤비`) | • 5구간 계정 수 합 == `totalRecordedUsers`<br>• `5편 이상 정착 기록자`(`settled5PlusUsers = 5_9 + 10_29 + 30_plus`) 요약 카드 병기<br>• 계정당 보유 편수 중앙값(`medianRecordsPerUser`) 함께 반환 |
| **현재 상태별 기록 구성**<br>(`recordsByStatus`) | `totalActiveRecords` | `scoped_active_logs`의 현재 `status`별 기록 수:<br>• `DONE` (`봤어요 / 읽었어요`)<br>• `IN_PROGRESS` (`보는 중 / 읽는 중`)<br>• `WISHLIST` (`아껴둔 이야기`) | • 3개 상태 기록 합 == `totalActiveRecords` |
| **다기기 · AI 연결 정착층**<br>(`connectionSnapshot`) | `totalRecordedUsers` *(동일 계정 집합 내 교집합만 집계)* | • **`multiDeviceUsers`**: `totalRecordedUsers` 중 `user_devices`에 실제 기기(`coalesce(os, '') <> 'AI'`)가 `2대 이상` 등록된 계정 수<br>• **`aiConnectedUsers`**: `totalRecordedUsers` 중 현재 활성 AI 연결(`user_devices.os = 'AI'`) 또는 보존된 최초 OAuth 승인 이력이 있는 계정 수(활성 연결과 누적 승인 분리 반환) | • `user_devices`는 현재 스냅샷이므로 과거 `end` 조회 시 카드 배지에 **`현재 연결 상태 (조회 시점 기준)`**을 명시해 시점 혼동을 차단 |

#### 3-2. 뷰 B — 묶음 등록 · 초기 몰입층 (`scope` 적용 · 구간 `[end - days, end) KST`)

| 지표 그룹 | 분모 (모수) | 세부 버킷 / 분자 정의 | 불변식 및 장르 차이 판독 포인트 |
| --- | --- | --- | --- |
| **첫 기록 당일 묶음 등록 분포**<br>(`firstDayBatch`) | `cohortNewRecorders`: 해당 `scope`의 생애 첫 기록일(`first_day = min(kst_date(created_at))`)이 `[from, to)` 안에 있는 신규 기록 계정 수 | 해당 계정이 **`first_day` 당일(같은 KST 날짜)**에 등록한 `scoped_active_logs` 편수 기준 상호 배타 3구간:<br>• `single` (`첫날 1편`)<br>• `batch_2_4` (`첫날 2~4편 묶음`)<br>• `batch_5_plus` (`첫날 5편+ 묶음`)<br>**묶음(`>= 2편`) 성격 2분할** (`batch_2_4 + batch_5_plus` 계정 대상):<br>• `withCompleted`: 첫날 기록 중 초기 상태(`initial_status`) `DONE`이 `>= 1편` 포함된 계정(과거 감상 아카이빙)<br>• `wishlistOnly`: 첫날 기록의 초기 상태가 전부 `WISHLIST`인 계정(보고/읽고 싶은 작품 묶음 적립)<br>• `inProgressWithoutDone`: 나머지(`IN_PROGRESS`만 있거나 `IN_PROGRESS + WISHLIST` 조합) | • `single + batch_2_4 + batch_5_plus == cohortNewRecorders`<br>• `withCompleted + wishlistOnly + inProgressWithoutDone == (batch_2_4 + batch_5_plus)`<br>• `watched_at`이 과거 연도여도 실제 등록한 `created_at` KST 일자로 묶음 판정 |
| **기간 내 하루 다건 묶음 활동**<br>(`periodBatch`) | • 계정 분모: `periodCreateUsers` (`[from, to)` 내 해당 `scope` 신규 기록 `>= 1편` 생성 계정)<br>• 기록 분모: `periodCreatedRecords` (`[from, to)` 내 생성된 `scoped_active_logs` 수) | • **`day3PlusUsers`**: `[from, to)` 내 어느 하루(KST)라도 `>= 3편`을 등록한 고유 계정 수<br>• **`day5PlusUsers`**: `[from, to)` 내 어느 하루(KST)라도 `>= 5편`을 등록한 고유 계정 수<br>• **`recordsOn3PlusDays`**: 해당 계정의 `하루 >= 3편` 묶음 일자에 생성된 기록 편수 합계(`<= periodCreatedRecords`) | • `0 <= day5PlusUsers <= day3PlusUsers <= periodCreateUsers`<br>• 오프라인 다일 작성 후 일괄 동기화 시 동기화 수신일(`created_at`)로 합산될 수 있음을 안내에 병기 |

#### 3-3. 뷰 C — 월간 꾸준 기록 · 코호트 잔존 (`scope` 적용 · `신규 등록` + `진행·완주 갱신` 통합)

1. **월별 활성 기록자 상호 배타 분해 (`monthlySeries`: 최근 6개 완료월 + 선택적 `partialMonth`)**:
   - 특정 KST 월 `M = [M_start, M_end)`(진행 중 당월은 `[당월 1일 00:00, to)`)에서:
     - `createUsers`: 월 `M`에 `scoped_active_logs.created_at`이 1건 이상 있는 계정 수
     - `progressOnlyUsers`: 월 `M`에 신규 생성(`created_at`)은 **`0건`**이지만 `eligible_progress_updates.recorded_at`이 1건 이상 있는 계정 수(시리즈·책 장기 감상·완주 갱신자 포착)
     - **`activeRecorders = createUsers + progressOnlyUsers`** (상호 배타 합)
     - 동일 `activeRecorders`를 생애 첫 활동월 기준으로 재분해:
       - `firstMonthRecorders`: 해당 `scope` 첫 기록월(`min(kst_month(created_at))`)이 `M`인 계정 수
       - `returningRecorders`: 첫 기록월이 `M`보다 이전 달(`< M`)이면서 월 `M`에 활성 기록(신규 또는 후속 갱신)을 남긴 재방문 계정 수 (`firstMonthRecorders + returningRecorders == activeRecorders`)
     - 보조 행동 건수: 월 `M` 중 `initial_status IN ('IN_PROGRESS', 'WISHLIST')` 기록이 최초로 `DONE` 스냅샷에 도달한 **완주·완독 전환 계정 수(`completedTransitionUsers`)** 병기
2. **직전 완료월(`anchorCompletedMonth`) 기준 꾸준 기록 핵심 코호트 3종 (`steadySummary`)**:
   - **`consecutive2MonthsUsers` (`2개월 연속 기록자`)**: `anchorCompletedMonth`와 `anchorCompletedMonth - 1` 두 완료월 모두 `activeRecorders`에 속한 고유 계정 수
   - **`consecutive3PlusMonthsUsers` (`3개월 연속+ 기록자`)**: `anchorCompletedMonth`, `-1`, `-2` 세 완료월 모두 연속으로 `activeRecorders`에 속한 고유 계정 수 (`<= consecutive2MonthsUsers`)
   - **`steady2Of3MonthsUsers` (`최근 3개월 중 2개월+ 꾸준 기록자`)**: 최근 3개 완료월(`anchorCompletedMonth`, `-1`, `-2`) 중 **최소 2개 완료월 이상** 활성 기록을 남긴 고유 계정 수 (`consecutive2MonthsUsers <= steady2Of3MonthsUsers`, 한 달 쉬고 복귀한 격월 기록자 포함)
3. **첫 기록 월별 잔존 코호트 표 (`cohortMatrix`, 최근 6개 완료월 `M0`) & 초기 묶음 등록 효과 비교 (`batchRetentionComparison`)**:
   - 각 완료월 `M_c`에 해당 `scope` 생애 첫 기록을 남긴 코호트 집합 `C(M_c)`(크기 `m0Users`)에 대해:
     - `m1`, `m2`, `m3`: `M_c + k`월이 `anchorCompletedMonth` 이하(완료월)이면 `C(M_c)` 중 `M_c + k`월 `activeRecorders`에 속한 고유 계정 수와 비율(`round(retained * 1000.0 / m0Users) / 10.0`, `m0Users == 0`이면 `availability: "empty"`), `M_c + k > anchorCompletedMonth`이면 **`availability: "not_reached"`(화면 `미도래`)** 반환.
   - **첫날 `1편` vs `2편+ 묶음`(`5편+` 보조 병기) 등록자의 `M1` 잔존 비교**:
     - `M1`까지 완료된(`M_c + 1 <= anchorCompletedMonth`) 최근 6개 코호트 합산 계정 중, 첫 기록 당일 `1편`만 등록한 집단과 `2편 이상`(`5편 이상` 별도 행 포함) 묶음 등록한 집단 각각의 `M0` 모수·`M1` 잔존 계정 수·`M1` 잔존율을 나란히 반환한다.

#### 3-4. 뷰 D — 장르별 완주·완독 호흡 & 5대 취향 조합 정착 비교표 (`전체 고정 비교`)

1. **장르별(`movie` · `series` · `book`) 진행·아껴둔 이야기 → 완주·완독 호흡 (`completionPacing`)**:
   - 각 장르별로 `all_active_logs` 중 **초기 상태(`initial_status`)가 `IN_PROGRESS`(`보는 중 / 읽는 중`)로 시작한 기록 집단**과 **`WISHLIST`(`아껴둔 이야기`)로 시작한 기록 집단**을 각각 분모(`startedRecords`)로 둔다.
   - 분자(`completedRecords`): 해당 분모 기록 중 **현재 `log.status = 'DONE'`**에 도달한 기록 수(`0 <= completedRecords <= startedRecords`; 완주 시각 `first_done_at`은 `h.recorded_at >= log.created_at` 범위에서 `h.status = 'DONE'`인 최초 스냅샷 시각, 이력이 없는 레거시 행은 `log.updated_at`).
   - 소요 기간(`medianDaysToDone`): 완주 도달 기록들의 `greatest(0, kst_date(first_done_at) - kst_date(log.created_at))` 중앙값(`completedRecords == 0`이면 `null` · 화면 `—`).
2. **5대 취향 조합별 정착·충성 비교 및 입문 장르 분포 (`genreMixComparison` · `entryGenreBreakdown`)**:
   - 전체 활성 적격 기록 보유 계정(`all` 기준 `totalRecordedUsers`)을 보유 장르 유무(`has_movie`, `has_series`, `has_book`)에 따라 **7개 비공집합 부분집합을 남김없이 덮는 5대 상호 배타 집단**으로 분류한다:

| 취향 조합 버킷 (`mixKey`) | 화면 표기 | 판정 조건 (`all_active_logs` 보유 장르 기준) | 비교 열 (동일 집단 내 산출) |
| --- | --- | --- | --- |
| `movie_only` | **영화 전용** | `영화 >= 1` · `시리즈 = 0` · `책 = 0` | ① 계정 수 및 전체 대비 비중(`%`)<br>② 1인당 활성 기록 수 **중앙값 · 평균**<br>③ 직전 완료월(`anchorCompletedMonth`) 활성 기록자 수·유지율<br>④ `M1` 완료 코호트(첫 기록월 `<= anchorCompletedMonth - 1`) 모수 대비 **`M1` 다음 달 잔존율** |
| `series_only` | **시리즈 전용** | `영화 = 0` · `시리즈 >= 1` · `책 = 0` | 위와 동일 |
| `book_only` | **책 전용** | `영화 = 0` · `시리즈 = 0` · `책 >= 1` | 위와 동일 |
| `video_both` | **영화 + 시리즈** | `영화 >= 1` · `시리즈 >= 1` · `책 = 0` | 위와 동일 |
| `video_and_book` | **영상 + 책 (교차 취향)** | `책 >= 1` 이고 (`영화 >= 1` 또는 `시리즈 >= 1`) *(`{영화,책}` · `{시리즈,책}` · `{영화,시리즈,책}` 통합)* | 위와 동일 |

   - **생애 첫 기록 입문 장르(`entryGenreBreakdown`)**: 각 계정의 가장 이른 `all_active_logs`(`created_at ASC, id ASC` 첫 행)의 `titles.type` 기준으로 **`영화로 시작` · `시리즈로 시작` · `책으로 시작`** 계정 수·비중(합계 == 전체 `totalRecordedUsers`)과 그중 이후 **타 장르까지 확장한 계정 수(`expandedToOtherGenreUsers`)**를 함께 반환한다.

### 4. 검토한 대안과 결정 근거

1. **대안 A — 가중치 합산 ‘충성도 점수(0~100점)’ 및 상위 사용자 목록 노출**:
   - 기각 근거: [`realistic-analytics-metrics.md`](../realistic-analytics-metrics.md#L19)의 비목표(“사용자 점수 모델을 만들지 않는다”) 및 [`AGENTS.md`](../../AGENTS.md) 개인정보 보호 원칙에 어긋나며, 임의 가중치는 장르별 소비 호흡 차이를 왜곡한다. 대신 **묶음 등록 · 월간 꾸준 기록 · 누적 두께 · 완주 호흡 · 교차 취향**의 사실 기반 코호트로 직접 보여 준다.
2. **대안 B — 어드민 상단 5번째 독립 탭(`/admin/retention`) 신설**:
   - 기각 근거: 360px 모바일 어드민 상단 바에서 5탭은 탭 폭과 가독성을 떨어뜨린다. 기존 4탭(`개요` · `기능·유입 분석` · `문의함` · `함께 관리`)을 유지하고 `/admin/analytics` 안에 `유입 → 정착·충성 이용자(장르 스위치) → 출시 기능 판정` 흐름으로 배치하는 편이 한 화면에서 유입과 정착을 이어서 판독하기 좋다.
3. **대안 C — `analytics_events`(`log_create`)만으로 리텐션 집계**:
   - 기각 근거: `analytics_events`는 [`AnalyticsRetentionService.java`](../../apps/api/src/main/java/com/watchlog/api/service/AnalyticsRetentionService.java)에 의해 `180일`이 지나면 삭제되어 장기 코호트·누적 타임라인 깊이를 볼 수 없고, 익명 클라이언트 재생성 노이즈가 섞인다. 영구 보존되는 `watch_logs`·`watch_log_history`를 사용하면 과거 전체 기간에 대해 정확한 계정·장르·완주 전환 리텐션을 스키마 추가 없이 계산할 수 있다.

---

## 플랫폼별 반영

| 대상 | 변경과 소스 경로 | 검증 조건 | 상태와 근거 |
| --- | --- | --- | --- |
| **API** | `GET /internal/admin/analytics/retention`(`days`, `end`, `scope`) 읽기 전용 집계 서비스·컨트롤러·DTO 신설 ([`AdminAnalyticsController.java`](../../apps/api/src/main/java/com/watchlog/api/web/AdminAnalyticsController.java), [`AnalyticsObservation.java`](../../apps/api/src/main/java/com/watchlog/api/service/AnalyticsObservation.java) 재사용) | 격리 PostgreSQL 16 통합 테스트: ① `신규 등록 + 진행·완주 갱신 전용 == 월간 활성` 및 시리즈·책 후속 이력 포착, ② 과거 `watched_at` 소급 등록의 첫날 묶음 판정, ③ 완료월 vs 진행 중 부분월·`not_reached`·분모 `0`(`empty`), ④ 5대 취향 조합 완전 분할(`<= 100%`), ⑤ 운영자 코드·병합 제외 출처·소프트 삭제·`test=true` 제외 및 개인 식별자 미노출, `Verify API` 통과 | 기획 등록 ([#381](https://github.com/chawon/ott/issues/381), `#367` 2차 비차단 후속 배정 대기) |
| **Web/PWA** | `/admin/api/analytics/retention` 프록시(`no-store`) 및 [`apps/web/app/admin/analytics/page.tsx`](../../apps/web/app/admin/analytics/page.tsx) 내 「기록 정착·충성 이용자」 보드(`전체 \| 영화 \| 시리즈 \| 책` 전환, 뷰 A~D 카드·표, `대상 없음` / `미도래` / `현재 연결 상태` 배지) 추가; 추후 주간 브리핑 코어 지표 요약 연결 | 360px 모바일·1280px PC 레이아웃(가로 넘침 없음, 키보드 탭 접근성, 라이트 중립 팔레트·오렌지 면 채움 미사용), `admin-boundary.test.mjs` 통과, `Verify Web` 통과 | 기획 등록 ([#381](https://github.com/chawon/ott/issues/381), `#368` 2차 비차단 후속 배정 대기) |
| **Android** | 변경 없음 (기존 동기화 `watch_logs`·`watch_log_history` 자동 반영) | 변경 없음 | 영향 없음 |
| **iPhone** | 변경 없음 (기존 동기화 데이터 자동 반영) | 변경 없음 | 영향 없음 |
| **iPad** | 변경 없음 (기존 동기화 데이터 자동 반영) | 변경 없음 | 영향 없음 |
| **Windows** | 변경 없음 (기존 동기화 데이터 자동 반영) | 변경 없음 | 영향 없음 |
| **macOS** | 변경 없음 (기존 동기화 데이터 자동 반영) | 변경 없음 | 영향 없음 |
| **확장 프로그램 (Chrome·Edge·Whale)** | 관리자 화면 비대상 | 변경 없음 | 영향 없음 |
| **토스 인앱** | 공개 번들에 관리자 화면 미포함 | 변경 없음 | 영향 없음 |
| **ChatGPT 앱 (원격 MCP)** | 공개 MCP 도구·응답 변경 없음 (어드민 뷰 A에서 AI 연결 기록자 교집합만 읽기 전용 참조) | 기존 읽기 도구 및 심사 계정 동작 불변 | 영향 없음 |

---

## 출시와 복구

- **선행 변경과 적용 순서**:
  1. 선행 조건인 단일 운영자·병합 출처 제외(`V39.2`, [`PR #380`](https://github.com/chawon/ott/pull/380), `dc64470`)와 완료일 분석 기반([`PR #376`](https://github.com/chawon/ott/pull/376) · [`PR #377`](https://github.com/chawon/ott/pull/377))은 이미 운영에 반영되어 있다.
  2. 현재 진행 중인 어드민·텔레그램 2차([`#367`](https://github.com/chawon/ott/issues/367) · [`#368`](https://github.com/chawon/ott/issues/368)) 일정과 충돌하지 않도록 별도 PR로 구현하며, 배포 시에는 **검증된 `main` 전체 SHA로 API 선배포 → `/internal/admin/analytics/retention` 실제 응답 확인 → 동일 SHA로 Web 배포** 순서를 지킨다.
- **기존 데이터 보존 및 되돌리기(롤백) 안전성**:
  - Flyway 스키마 변경이나 데이터 쓰기가 전혀 없는 **순수 읽기 전용(`SELECT`) 엔드포인트·화면 추가**이므로, 이상 발생 시 Web 이미지를 직전 SHA로 되돌리기만 하면 기존 `/admin/analytics`가 즉시 무중단 복구된다.

---

## 출시 후 개선 판단

- **확인 구간 및 활용 기준**:
  - 보드 배포 직후 최근 6개 완료월 기준 ① **첫날 묶음 등록(`2편+` / `5편+`) 집단과 단건(`1편`) 집단의 `M1` 잔존율 격차**, ② **`시리즈`·`책`에서 진행·완주 갱신 전용 월간 기록자 비중과 완주 소요 일수 중앙값**, ③ **`영상 + 책` 교차 취향 집단과 단일 장르 집단의 유지율 차이**를 첫 기준선(Baseline)으로 기록한다.
- **집계 한계 명시**:
  - 서버 동기화(`watch_logs` · `watch_log_history`) 기준이므로, 기기 연결 전 로컬에만 머물러 서버로 push되지 않은 순수 오프라인 기록은 포함되지 않으며, 오프라인에서 여러 날 작성한 뒤 한 번에 동기화한 기록은 서버 수신 시각(`created_at`) 일자에 합산된다.
- **후속 제품 기획 연결**:
  - 첫날 묶음 등록자의 `M1` 잔존율이 유의미하게 높게 확인되면 첫 기록 온보딩 직후 연속 기록 유도 동선을 검토하고, `시리즈`·`책`의 `보는 중 → 봤어요` 소요 기간 분포는 향후 기간형 달력·리스트 표현 기획의 정량 근거로 연결한다.
