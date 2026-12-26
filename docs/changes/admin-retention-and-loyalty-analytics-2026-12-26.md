# 어드민 기록 정착·충성 이용자 및 장르별(`영화`·`시리즈`·`책`) 리텐션 분석 보드 (`#381`)

> 작성일: `2026-12-26` (KST, 본부 검토 [`#issuecomment-8090361378`](https://github.com/chawon/ott/pull/382#issuecomment-8090361378) · [`#issuecomment-8090497044`](https://github.com/chawon/ott/pull/382#issuecomment-8090497044) · [`#issuecomment-8090630263`](https://github.com/chawon/ott/pull/382#issuecomment-8090630263) 및 실행 카드 [`#383`](https://github.com/chawon/ott/issues/383) · [`#384`](https://github.com/chawon/ott/issues/384) 반영) · 기준 `main`: [`e4f9be4`](https://github.com/chawon/ott/commit/e4f9be4) (운영 API [`dc64470`](https://github.com/chawon/ott/commit/dc64470e807b02602e0fc7f25025f2f46197d86b) · 운영 Web [`b2f0e89`](https://github.com/chawon/ott/commit/b2f0e894f7b1b78a9202b60792f482d93e482ad3)) · 담당 역할: **제품 기획 담당** ([기획 이슈 #381](https://github.com/chawon/ott/issues/381))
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
     - 또한 묶음 등록에서도 영화는 `완주(DONE) 몰아 쓰기` 비중이 높은 반면, 책·시리즈는 `아껴둔 이야기(WISHLIST) 묶음 적립`이나 진행 중 적립 비중이 다를 수 있어 성격 3분할이 필요하다.
  3. **통합 타임라인(`영상 + 책`) 교차 정착 가설의 미검증**:
     - `ottline`의 핵심 정체성인 **“영화·시리즈·책을 한 타임라인에 기록하는 개인 아카이브”**가 실제로 단일 장르(`영화 전용` · `시리즈 전용` · `책 전용`) 이용자 대비 더 깊은 누적 기록과 높은 월간 잔존율(`M1+`)을 만드는지 **결과 발생 이전 시점의 비교 집단**으로 검증할 뷰가 없다.

- **변경 후 기대 동작 및 범위 (`안 1` — 4탭 IA 유지 + `/admin/analytics` 내 정착·충성 보드 추가)**:
  1. **클라이언트 추가 계측 `0건` · 도메인 스키마 변경 `0건`**: `180일` 만료가 없는 영구 도메인 테이블([`WatchLogEntity.java`](../../apps/api/src/main/java/com/watchlog/api/domain/WatchLogEntity.java), [`WatchLogHistoryEntity.java`](../../apps/api/src/main/java/com/watchlog/api/domain/WatchLogHistoryEntity.java), [`TitleEntity.java`](../../apps/api/src/main/java/com/watchlog/api/domain/TitleEntity.java), [`UserEntity.java`](../../apps/api/src/main/java/com/watchlog/api/domain/UserEntity.java), [`UserDeviceEntity.java`](../../apps/api/src/main/java/com/watchlog/api/domain/UserDeviceEntity.java), [`ChatGptAuthorizationCodeEntity.java`](../../apps/api/src/main/java/com/watchlog/api/domain/ChatGptAuthorizationCodeEntity.java))과 [`V39_2__analytics_merge_origins.sql`](../../apps/api/src/main/resources/db/migration/V39_2__analytics_merge_origins.sql) · [`AnalyticsObservation.java`](../../apps/api/src/main/java/com/watchlog/api/service/AnalyticsObservation.java)의 단일 운영자·병합 제외 기준만으로 읽기 전용 집계 API(`GET /internal/admin/analytics/retention`) 1종을 신설한다.
  2. **장르 스코프 전환(`전체` | `영화` | `시리즈` | `책`)과 4대 정착·충성 뷰 제공**:
     - **뷰 A**: 종료일 기준 보유 편수 5구간 분포(`1편` · `2~4편` · `5~9편` · `10~29편` · `30편+`), 종료일 기준 상태 구성, **일반 기기 등록 2건 이상**·**현재 AI 연결 등록**·**과거 AI OAuth 승인 이력** 분리 집계
     - **뷰 B**: 묶음 등록(“한 번에 여러 개 등록”) — 보존 활성 기록 기준 첫 기록 당일 편수 분포(`1편` · `2~4편` · `5편+`)·묶음 성격 3분할(`완주 포함` · `아껴둔 이야기 전용` · `진행 중 조합`) 및 선택 기간 내 `하루 3편+` / `5편+` 묶음 기록 활동
     - **뷰 C**: 월간 꾸준 기록(“한 달에 최소 1개 이상 기록·수정”) — `신규 등록 계정` + `진행·완주 수정 전용 계정` 상호 배타 월별 추이, 직전 완료월 기준 `2개월 연속`·`3개월 연속+`·`최근 3개 완료월 중 2개월+ 꾸준 기록자`, 첫 기록 월별 `M0 → M1 → M2 → M3` 잔존표 및 첫날 묶음 등록 여부별 `M1` 잔존 비교(6개 표시 완료월 중 `M1`이 완료된 최대 5개 코호트 월 합산)
     - **뷰 D**: 장르별(`영화`·`시리즈`·`책`) 종료일 이전 **첫 완료 이력 기준** `진행 중 / 아껴둔 이야기 → 완주·완독` 도달률·소요 일수 중앙값(초기 이력 누락은 `판정 불가` 분리) 및 5대 취향 조합 비교표(**보유 현황은 조회 종료일 기준 조합**, **`M1` 다음 달 잔존은 첫 기록월 말 조합 고정**, **직전 완료월 유지율은 앞 완료월 활동자·앞 완료월 말 조합 고정**)
  3. **어드민 2차(`#367` · `#368`) 비차단 및 장애 격리**: 진행 중인 [`#367`](https://github.com/chawon/ott/issues/367)·[`#368`](https://github.com/chawon/ott/issues/368) 2차 일정을 유지하고 별도 실행 카드([`API #383`](https://github.com/chawon/ott/issues/383) · [`Web/PWA #384`](https://github.com/chawon/ott/issues/384))로 진행한다. 새 집계 호출이 실패해도 기존 `/admin/analytics` 분석 영역은 계속 정상 표시되어야 하며, 주간 브리핑 반영은 운영 집계 검증 후 별도 판단한다.

- **동작을 확인할 합성 시나리오와 기대 결과**:
  1. **해당 월말 생존 기록 기준 취향 집단 고정(다음 달 타 장르 추가·다음 달 소프트 삭제 모두 불변) vs 현재 보유 조합 분리**:
     - **사례 1-A (다음 달 타 장르 추가)**: `2026-11`에 일반 계정 `U1`·`U2`가 모두 **영화 1편씩만** 기록하고 `2026-12`에 `U1`만 **책 1권**을 추가(`U2` 미활동)한 뒤 `end=2027-01-01`로 조회하면, 현재 보유(`alive_at(01/01)`)는 `영화 전용 1명 · 영상+책 1명`이지만, `M1` 다음 달 잔존과 직전 완료월 유지율(`11월 → 12월`)은 `11월` 말 생존 기록(`alive_at(12/01)`) 기준 **`영화 전용 1 / 2 (50.0%)`, `영상+책 0 / 0 (`empty` · `대상 없음`)`**이다.
     - **사례 1-B (다음 달 기존 장르 삭제)**: 계정 `U3`가 `2026-11`에 **영화 1편 + 책 1권**을 기록하고, `2026-12`에 **영화 1편**을 추가한 뒤 `11월`에 남겼던 책을 `12/15`에 소프트 삭제(`deleted_at = 2026-12-15`)한 경우:
       - `end=2026-12-01` 조회: 현재 보유 = **`영상+책 1명 (2편)`**, `11월` 코호트(`M0`) 말일 조합 = **`영상+책 1명`** (`M1`은 `미도래`).
       - `end=2027-01-01` 조회: 현재 보유(`alive_at(01/01)`)는 책 삭제로 **`영화 전용 1명 (2편)`**이 되지만, `11월` 말 생존 기록(`created_at < 12/01 and deleted_at >= 12/01`)에는 `11월` 책이 그대로 식별되므로 **`M1` 다음 달 잔존과 직전 완료월 유지율(`11월 → 12월`) 모두 `영상+책 1 / 1 (100.0%)`, `영화 전용 0 / 0 (`empty` · `대상 없음`)`으로 `12/01` 조회 당시의 `11월` 집단이 그대로 유지**된다. *(단, 삭제 후 동일 작품 재저장으로 `deleted_at`이 다시 `null`이 되거나 동일 작품 병합·계정 탈퇴로 물리 삭제된 경우는 예외 한계로 명시)*
  2. **시리즈·책 수정 전용 월간 활성 · 종료 전 첫 완료 보존 · 종료 후 변경 및 늦은 동기화 상태 유입 차단**:
     - 시리즈 `L1`(`11/10 IN_PROGRESS` → `11/24 DONE` `14일` → `12/05 IN_PROGRESS` 복귀), 책 `L2`(`12/10 IN_PROGRESS` → `12/27 DONE`), 전체 이력이 `0건`인 순수 구 기록 책 `L3`(현재 `status='DONE'`, `updated_at < 12/26`), 그리고 **`11월` 생성 구 기록으로 종료일 전 이력은 `0건`이나 `12/25 밤` 오프라인 완료(`updated_at = 12/25 < 12/26`) 후 `12/27`에 서버 동기화되어 종료일 이후 이력(`recorded_at = 12/27 >= 12/26`)만 존재하는 책 `L4`(현재 `status='DONE'`)**에 대해 **`end=2026-12-26` 조회** 시:
       - `L1`: 종료 전 첫 완료(`11/24`)가 보존되어 **시리즈 완료 도달 `1 / 1 (100.0%, 중앙값 14.0일)`** 및 `11월` 완주 전환 `1명`에 남고, 뷰 A 상태 구성(`recordsByStatus`)에서는 `12/05` 마지막 스냅샷인 `IN_PROGRESS 1건`으로 표시된다.
       - `L2`: `12/27` 완료는 종료일 이후이므로 **책 완료 도달 `0 / 1 (0.0%)`**, 뷰 A 상태 구성 `IN_PROGRESS 1건`이다.
       - `L3`(전체 이력 `0건` & `updated_at < 12/26`): 뷰 A 상태 구성에서만 예외적으로 현재 `DONE 1건`을 사용하고, 완료 도달(`completionPacing`) 분모에서는 제외되어 `초기 이력 없음 · 판정 불가`로 분리된다.
       - **`L4`(종료 전 이력 `0건` & 종료 이후 이력 `1건`, `updated_at < 12/26`)**: 종료 이후 동기화된 현재 `DONE` 상태가 과거 조회로 유입되지 않도록 **뷰 A 상태 구성에서도 `indeterminateStatusRecords`(`상태 판정 불가 1건`)로 분리**되고, 완료 도달 분모에서도 제외(`초기 이력 없음 · 판정 불가 1건`)된다.
  3. **과거 감상일(`watched_at`) 소급 입력과 묶음 등록(`created_at`) 분리**: 신규 이용자가 `2026-12-20` 하루(KST) 동안 감상일(`watched_at`)이 `2021~2025년`인 영화 5편을 `봤어요(DONE)`로 연속 등록하면, 과거 연도별 분산이 아니라 **`2026-12-20` 첫 기록일 `5편 이상 묶음 등록(완주 포함 묶음)` `1명`** 및 구간 내 **`하루 5편+ 묶음 등록 계정` `1명`**으로 집계된다.
  4. **완료월 vs 진행 중 부분 당월 분리 및 미도래 코호트 표시**: `end=2026-12-26` 조회 시 완료월 기준선은 `2026-11`로 고정되고 `2026-12 (12/01 ~ 12/25 · 진행 중)`은 별도 참고 열로 분리된다. `2026-11` 첫 기록 코호트(`M0`)의 `M1`(`2026-12`) 칸은 `0%`가 아니라 **`미도래(not_reached)`**이며, 첫날 묶음·취향 조합의 `M1` 합산에서도 `2026-11` 코호트는 제외되고 `M1`이 완료된 `2026-06 ~ 2026-10`(최대 5개 코호트 월)만 합산된다.
  5. **`180일` 이벤트 정리와 무관한 장기 제외 일관성 및 개인정보 비노출**: 장기 기록 제외는 [`PR #380`](https://github.com/chawon/ott/pull/380)의 영구 기준(`EXCLUDED_ACCOUNTS` ∪ `ELIGIBLE_WATCH_LOGS`)만 사용하므로 `analytics_events`가 `180일` 만료로 정리된 뒤에도 과거 완료월 수치가 변하지 않는다. 응답과 로그에는 코드·계정·기기·메모 원문이 일절 포함되지 않는다.

- **담당 및 배정된 실행 카드**:
  - **기획 담당** — [#381 기획 검토 완료](https://github.com/chawon/ott/issues/381#issuecomment-8090910564)
  - **API** — [#383 집계 배포 및 운영 응답 확인](https://github.com/chawon/ott/issues/383#issuecomment-8092001341)
  - **Web/PWA** — [#384 관리자 보드 배포 및 접근 확인](https://github.com/chawon/ott/issues/384#issuecomment-8092058195)

---

## 공통 목표와 플랫폼 차이

- **[기능 기준표](../feature-matrix.md) 및 [실사용 분석 지표 기준](../realistic-analytics-metrics.md) 정합 불변식**:
  - **불변식 1 — 점수 모델·개별 이용자 감시 배제**: 개인을 서열화하는 복합 점수 모델을 만들지 않고([`realistic-analytics-metrics.md`](../realistic-analytics-metrics.md#L17-L24)), 코드·계정·기기·메모 원문은 응답과 로그에서 완전히 제외한다([`AGENTS.md`](../../AGENTS.md)).
  - **불변식 2 — `180일` 이벤트 만료에 흔들리지 않는 `#380` 영구 제외 기준 고정**: [`AnalyticsRetentionService.java`](../../apps/api/src/main/java/com/watchlog/api/service/AnalyticsRetentionService.java#L16-L45)는 `180일` 경과 `analytics_events`를 정리하므로, 일시적 `test=true` 이벤트로 `watch_logs` 계정을 제외하면 `180일` 뒤 과거 완료월 조회 결과가 달라진다. 따라서 본 보드의 기록·이력 제외는 **[`AnalyticsObservation.java`](../../apps/api/src/main/java/com/watchlog/api/service/AnalyticsObservation.java#L20-L58)의 영구 기준(`EXCLUDED_ACCOUNTS` ∪ `ELIGIBLE_WATCH_LOGS`)으로만 고정**하며, 운영 DB에 영속 기록을 남기는 운영·심사·합성 검증 계정은 승인된 비밀 저장소의 `ANALYTICS_EXCLUDED_PAIRING_CODES`(및 `CHATGPT_REVIEW_PAIRING_CODE`) 등록으로 영구 제외한다(자동화 합성 시험은 격리 DB에서만 수행).
  - **불변식 3 — 월말 생존 기록 기준 집단 고정(보장 범위 한정) 및 상태 표현 4종(`measured` · `empty` · `not_reached` · `indeterminate`)**: 모든 비율 지표는 `{ numerator, denominator, rate, availability }`를 함께 반환하며, 잔존·유지율 비교에서는 **해당 기준 월말 당시 살아 있던 기록(`alive_at(M_end)`)**으로 분모와 취향 집단을 함께 고정해 `100.0%` 초과 및 **다음 달 타 장르 추가나 보존된 이후 시점 소프트 삭제(`deleted_at >= M_end`)로 과거 집단이 바뀌는 왜곡을 방지**한다(단, 삭제 후 동일 작품 재저장으로 `deleted_at`이 `null`로 덮어써지거나 동일 작품 병합·계정 탈퇴로 물리 삭제된 경우는 스키마 한계로 예외 명시). 실제 `0.0%`(`measured`, `numerator=0, denominator>0`), 대상 없음(`empty`, `denominator=0` · 화면 `대상 없음 (0명) · —`), 미도래 완료월(`not_reached` · 화면 `미도래`), 초기·종료 전 이력 부재 등 근거 부족(`indeterminate` · 화면 `판정 불가`)을 명확히 구분한다.
  - **불변식 4 — 기존 4탭 어드민 보안·디자인·장애 격리 경계 유지**: Web `/admin/analytics` 단일 한국어(`locale="ko"`), 라이트 중립 팔레트(`#F8F6F2` · `#FFFFFF` · `#0F0F0F` · `#1E4D8C`, 통계 강조에 오렌지 `#FF9933` 면 채움 미사용, 모서리 `8px`), `Cache-Control: no-store`, `noindex`, 서비스 워커 캐시 제외, 제품 추적 미로드(`admin-boundary.test.mjs`)를 유지하고, `/retention` 조회 실패 시 해당 보드만 오류 안내를 표시해 기존 분석 보드 열람을 막지 않는다.

- **플랫폼별 지원 범위와 허용된 차이**:
  - **API (`#383`) · Web `/admin/analytics` (`#384`)**: 서버 동기화(`watch_logs` · `watch_log_history`) 데이터 기반 읽기 전용 집계 및 360px·1280px 반응형 보드 제공.
  - **Android · iPhone · iPad · Windows · macOS · 확장 프로그램 · 토스 인앱 · ChatGPT 앱**: 클라이언트 변경 `0건`. 동기화된 기록과 수정 이력이 이미 동일한 `watch_logs`·`watch_log_history`로 적재되므로 기존 설치 앱 활동도 자동 반영된다(동기화 전 로컬 전용 기록은 서버 집계 범위 밖임을 안내에 명시).

---

## 공통 계약

### 1. 엔드포인트 및 파라미터 계약

- **경로**: `GET /internal/admin/analytics/retention` (관리자 `X-Admin-Token` 검증 필수, 무인증 시 기존 관리자 분석과 동일한 차단 응답, Web 프록시 `/admin/api/analytics/retention` 경유, `Cache-Control: no-store`)
- **쿼리 파라미터 및 응답 메타데이터**:
  - `days`: 선택, 기본값 `28`, 허용값 `{7, 14, 28, 30, 90, 180}` (허용 외 값은 `400 unsupported_analytics_window`) — 뷰 B 기간 묶음 구간 `[from, to) = [end - days일 00:00 KST, end 00:00 KST)`에 사용
  - `end`: 선택, `YYYY-MM-DD` (기본값 = 조회 시점 KST 오늘 `today`, 허용 `end <= today`, 미래 날짜는 `400`) — 모든 시점 판정의 미포함 상한 `to = end 00:00 KST`
  - `scope`: 선택, 기본값 `all`, 허용값 `all | movie | series | book` (대소문자 정규화, 허용 외 값은 `400 unsupported_retention_scope`) — 뷰 A·B·C의 집계 대상 장르(`all`이면 전체, 그 외 `titles.type = scope`). **뷰 D(완주·완독 호흡 및 5대 취향 조합 비교표)는 상단 `scope` 전환과 무관하게 항상 전체 장르 비교 구역으로 유지**함을 응답 메타데이터와 화면 섹션 헤더에 명시한다.
  - 응답 상단에 `generatedAt`(조회 실행 KST 시각), `window: { days, from, to, end }`, `months: { anchorCompletedMonth, displayedCompletedMonths, m1EligibleCohortMonths, partialMonth }`, `scope`를 명시한다.
- **트랜잭션 격리**: `@Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)`로 한 번의 조회 전체가 동일한 DB 스냅샷 시점을 사용한다.

### 2. 공통 적격 모집단 · 시점별 생존 기록(`alive_at`) · 이력 재구성 규칙

1. **기본 적격 기록(`retained_eligible_logs`)과 시점 `T` 생존 기록(`alive_at(T)`) 분리**:
   - [`AnalyticsObservation.EXCLUDED_ACCOUNTS`](../../apps/api/src/main/java/com/watchlog/api/service/AnalyticsObservation.java#L20-L25) + [`ELIGIBLE_WATCH_LOGS`](../../apps/api/src/main/java/com/watchlog/api/service/AnalyticsObservation.java#L52-L58)(`excluded_accounts` 및 `analytics_excluded_watch_logs` 제외)와 `users`(`join users u on u.id = log.user_id` — 서버 전체 삭제 계정 제외), `titles`를 조인한 행 중 `log.user_id is not null` 이고 `log.created_at < to`(`end 00:00 KST` 미포함)인 기록을 `retained_eligible_logs`로 둔다.
   - 임의의 기준 경계 시각 `T <= to`에 대해 **시점 `T` 당시 남아 있던 생존 기록 집합 `alive_at(T)`**를 **`log.created_at < T` 이고 `(log.deleted_at is null or log.deleted_at >= T)`**(및 `titles.deleted_at is null or titles.deleted_at >= T`)로 정의한다:
     - **현재 보유 현황(`뷰 A`, `뷰 D`의 `currentHoldings` · `entryGenreBreakdown` · `completionPacing`)**: 조회 종료일 기준인 **`alive_at(to)`**(`active_logs_as_of_end`)를 사용한다.
     - **과거 월별 활동·코호트 분모·월말 취향 조합(`뷰 C`, `뷰 D`의 `priorToLastMonthRetention` · `firstMonthToM1Retention`) 및 생성월 생존 기준 묶음 등록(`뷰 B`)**: 각 월 `M = [M_start, M_cutoff)`(완료월은 `M_cutoff = M_end`, 진행 중 부분 당월은 `M_cutoff = to`)마다 **해당 월말 시점에 살아 있던 기록 `alive_at(M_cutoff)`**을 사용한다(개별 기록이 자기 생성월 말까지 살아남았는지 판정하는 식은 `log.deleted_at is null or log.deleted_at >= least(to, month_end(log.created_at))`). 이로써 같은 달 안의 오입력 즉시 삭제는 제외하면서도, **다음 달 이후에 발생한 소프트 삭제(`deleted_at >= M_end`) 때문에 과거 완료월(`M`)의 코호트 분모·첫날 묶음 편수·월말 취향 조합이 사후에 바뀌지 않는다**.
   - **삭제·복구·병합에 따른 ‘첫 기록’ 및 과거 재구성 범위 한정**:
     - 문서·API·화면 모두 ‘생애 최초’ 대신 **`보존 기록 기준 첫 기록일 / 첫 기록월`**로 표기한다.
     - [`SyncService.java`](../../apps/api/src/main/java/com/watchlog/api/service/SyncService.java#L339-L386)는 삭제된 기록과 동일 작품을 다시 저장하면 단일 `deleted_at` 컬럼을 `null`로 덮어쓰며, 동일 작품 병합([`AuthService.mergeUsers`](../../apps/api/src/main/java/com/watchlog/api/service/AuthService.java#L249-L280))의 중복 원본 행 삭제와 계정 탈퇴([`AccountDeletionService.java`](../../apps/api/src/main/java/com/watchlog/api/service/AccountDeletionService.java))는 물리 삭제다. 따라서 **① 월말 이전 삭제 후 이후 달에 동일 작품 재저장으로 `deleted_at`이 `null`로 복구된 경우, ② 동일 작품 병합 원본 물리 삭제, ③ 계정 탈퇴 물리 삭제**의 3가지 경우에는 과거 월말 상태도 재구성 결과에 영향을 받을 수 있음을 한계로 명시한다.
2. **시점 `T`(`to` 또는 `M_cutoff`) 이전 이력 재구성 및 늦은 오프라인 동기화 상태 유입 차단**:
   - 각 기록 `log`에 대해 **시점 `T` 이전 적격 이력**은 `watch_log_history` 중 `h.recorded_at >= log.created_at` 이고 **`h.recorded_at < T`** 인 스냅샷만 `recorded_at ASC, id ASC` 순으로 번호 매긴다(`rn = 1, 2, ..., k_before`), 또한 해당 `log.id`의 전체 `watch_log_history` 행 수 **`k_total = count(*)`**(종료일 이후 이력 `k_after = count(*) filter (where h.recorded_at >= T)` 포함)을 함께 확인한다:
     - **초기 스냅샷(`h_1`, `rn = 1`, `k_before >= 1`)**: 존재하면 `initial_status = h_1.status`로 확정한다. `k_before == 0`인 기록은 현재 `log.status`로 과거 시작 상태를 추정하지 않고 **`initial_status = null`(초기 이력 없음 · 판정 불가)**로 둔다.
     - **종료일(`T = to`) 기준 상태 구성(`recordsByStatus`) — 늦은 동기화 유입 차단**:
       1. `k_before >= 1`: 종료일 직전 마지막 스냅샷 **`h_{k_before}.status`**를 사용한다.
       2. **`k_before == 0` 이고 `k_total == 0`(해당 기록에 `watch_log_history`가 전체 기간 `0건`인 순수 무이력 구 기록 `L3`) 이면서 `log.updated_at < to`**: 예외적으로 현재 `log.status`를 사용한다.
       3. **`k_before == 0` 이면서 (`k_total > 0` 즉 종료일 이후 동기화·수정 이력이 존재하거나 `log.updated_at >= to`)인 기록(`L4` 포함)**: 오프라인 변경 시각(`log.updated_at < to`) 때문에 종료일 이후 서버에 동기화된 현재 `log.status`가 과거 조회로 유입되지 않도록 **`indeterminateStatusRecords`(`상태 판정 불가`)**로 분리한다.
     - **적격 후속 수정(`eligible_progress_updates`)**: **`rn >= 2`이면서 직전 스냅샷(`rn - 1`) 대비 `status`, `season_number`, `episode_number`, `rating`, `note` 중 하나 이상이 실제로 달라진(`IS DISTINCT FROM`) 스냅샷**만 후속 진행·완주 수정 활동(발생 시각 `h.recorded_at`)으로 인정한다(초기 생성 스냅샷 `rn = 1`과 내용 변경 없는 동일 값 재전송 제외).
   - **동일 작품 병합 이력의 보장 범위와 구분 불가 한계**:
     - 보장 범위: `excluded_accounts` 현재 소유 기록·이력 전체 제외, `제외 → 일반` 병합 중 서로 다른 작품·삭제 기록으로 이동해 `analytics_excluded_watch_logs`에 등록된 기록과 그 이력 전체 제외, 동일 작품 충돌 시 일반 대상 대표 기록(`target`)의 생성 시각보다 앞선 이동 이력(`h.recorded_at < target.created_at`) 배제.
     - **구분 불가 한계**: 동일 작품 병합 시 [`WatchLogHistoryService.mergeHistory`](../../apps/api/src/main/java/com/watchlog/api/service/WatchLogHistoryService.java#L29-L40)가 원본의 `watch_log_history`를 대표 기록(`target.id`)으로 이동시키며 `watch_log_history`에는 스냅샷별 작성자·출처 컬럼이 없다. 따라서 **`제외 → 일반` 동일 작품 병합 시 `target.created_at` 이후(`>= target.created_at`) 시각을 가진 이동 수정 스냅샷의 개별 출처는 대표 기록 본인의 수정과 분리해 제외할 수 없으며 대표 기록의 이력으로 함께 집계됨**을 한계로 명시한다.
3. **KST 완료월(`completedMonths`) · `M1` 적격 코호트 월 · 진행 중 부분월(`partialMonth`) 경계**:
   - `end`가 월 1일(`end.getDayOfMonth() == 1`, 예: `2027-01-01`)이면 직전 달(`2026-12`)까지가 닫힌 **완료월(`anchorCompletedMonth = YearMonth.from(end).minusMonths(1)`)**이고 `partialMonth = null`이다.
   - `end`가 월 2일 이후(`end.getDayOfMonth() > 1`, 예: `2026-12-26`)이면 `[2026-12-01, 2026-12-26)`은 **진행 중 부분월(`partialMonth`, `2026-12-01 ~ 2026-12-25`)**로 분리하고 확정 완료월 기준선은 **`anchorCompletedMonth = 2026-11`**이다.
   - 화면 표시 완료월 창(`displayedCompletedMonths`)은 최근 최대 **6개 완료월** `[anchorCompletedMonth - 5개월, anchorCompletedMonth]`이며, 첫날 묶음 비교와 취향 조합 비교의 **`M1` 다음 달 잔존 합산 대상 코호트(`m1EligibleCohortMonths`)는 이 6개 표시 월 안에서 `M1`까지 완료월로 도래한 `[anchorCompletedMonth - 5개월, anchorCompletedMonth - 1개월]`(최대 5개 코호트 월)로 동일하게 고정**한다(`M0 == anchorCompletedMonth` 코호트는 `M1` 미도래이므로 합산에서 제외).

### 3. 4대 뷰별 세부 지표 · 분모 · 분자 정의

#### 3-1. 뷰 A — 누적 타임라인 두께 & 연결 정착 스냅샷 (`scope` 적용 · 종료일 `alive_at(to)` 기준)

| 지표 그룹 | 분모 (모수) | 세부 버킷 / 분자 정의 | 불변식 및 시점·표시 규칙 |
| --- | --- | --- | --- |
| **보유 기록 편수 5구간 분포**<br>(`depthBuckets`) | `totalRecordedUsers`: `alive_at(to)` 중 해당 `scope` 기록을 `>= 1편` 보유한 고유 계정 수 (`totalActiveRecords`: 해당 기록 총합) | 계정별 보유 편수 `cnt` 기준 상호 배타 5구간:<br>• `1` (`1편 · 탐색`)<br>• `2_4` (`2~4편 · 초기`)<br>• `5_9` (`5~9편 · 취향 형성`)<br>• `10_29` (`10~29편 · 정착`)<br>• `30_plus` (`30편 이상 · 헤비`) | • 5구간 계정 수 합 == `totalRecordedUsers`<br>• `5편 이상 정착 기록자`(`settled5PlusUsers = 5_9 + 10_29 + 30_plus`) 요약 병기<br>• 계정당 보유 편수 중앙값(`medianRecordsPerUser`, `0명`이면 `null`·`—`) 반환 |
| **종료일 기준 상태별 기록 구성**<br>(`recordsByStatus`) | `totalActiveRecords` | `2-2`의 **종료일(`to`) 기준 상태**별 기록 수:<br>• `DONE` (`봤어요 / 읽었어요`)<br>• `IN_PROGRESS` (`보는 중 / 읽는 중`)<br>• `WISHLIST` (`아껴둔 이야기`)<br>• `indeterminateStatusRecords` (**종료 전 이력 `0건`이면서 종료 이후 이력이 존재하거나 `updated_at >= to`인 판정 불가 행**; 전체 이력 `0건`이고 `updated_at < to`인 순수 구 기록만 현재 상태 허용) | • `DONE + IN_PROGRESS + WISHLIST + indeterminateStatusRecords == totalActiveRecords`<br>• 오프라인 변경 후 종료일 이후에 늦게 동기화된 구 기록(`L4`)의 상태 유입 차단 |
| **기기 등록 · AI 연결 및 승인 분리**<br>(`connectionSnapshot`) | `totalRecordedUsers` *(동일 계정 집합 내 교집합만 집계, `0 <= 분자 <= totalRecordedUsers`)* | • **`multiRegisteredDeviceUsers` (`일반 기기 등록 2건 이상`)**: [`AuthService.pair`](../../apps/api/src/main/java/com/watchlog/api/service/AuthService.java#L115-L128) 재연결 시 등록 행이 추가될 수 있으므로 물리 기기 대수로 단정하지 않고, 조회 시점 현재 `user_devices`에 `coalesce(os, '') <> 'AI'` 등록이 **`2건 이상`** 있는 계정 수<br>• **`currentAiRegisteredUsers` (`현재 AI 연결 등록`)**: 조회 시점 현재 `user_devices`에 `os = 'AI'` 등록이 있는 계정 수<br>• **`approvedAiOauthUsers` (`AI 최초 승인 이력`)**: [`chatgpt_oauth_authorization_codes`](../../apps/api/src/main/java/com/watchlog/api/domain/ChatGptAuthorizationCodeEntity.java)(ChatGPT·공용 AI 승인 코드 공통 저장)에 **`created_at < to` 승인 이력**이 보존된 계정 수(기기 해제 후에도 남는 과거 승인 이력) | • **현재 등록(`user_devices`)** 두 항목에는 `현재 등록 기준 ({generatedAt} KST)` 배지를, **과거 승인 이력(`created_at < to`)** 항목에는 `종료일({end}) 이전 승인 기준` 배지를 구분 표시<br>• 기기 ID·User-Agent 원문 비노출 |

#### 3-2. 뷰 B — 묶음 등록 · 초기 몰입층 (`scope` 적용 · 구간 `[end - days, end) KST` · 생성월 생존 기록 기준)

| 지표 그룹 | 분모 (모수) | 세부 버킷 / 분자 정의 | 불변식 및 장르 차이 판독 포인트 |
| --- | --- | --- | --- |
| **첫 기록 당일 묶음 등록 분포**<br>(`firstDayBatch`) | `cohortNewRecorders`: 생성월 말(`least(to, month_end(created_at))`)까지 살아남은 해당 `scope` 기록(`surviving_logs`) 기준 첫 기록일(`first_day = min(kst_date(created_at))`)이 `[from, to)` 안에 있는 신규 기록 계정 수 | 해당 계정이 **`first_day` 당일(같은 KST 날짜)**에 등록한 `surviving_logs` 편수 기준 상호 배타 3구간:<br>• `single` (`첫날 1편`)<br>• `batch_2_4` (`첫날 2~4편 묶음`)<br>• `batch_5_plus` (`첫날 5편+ 묶음`)<br>**묶음(`>= 2편`) 초기 성격 3분할** (`batch_2_4 + batch_5_plus` 계정 대상, 초기 이력 `h_1` 기준):<br>• ① `withCompleted`: 첫날 기록 중 초기 상태(`initial_status`) `DONE`이 `>= 1편` 포함된 계정(과거 감상 아카이빙)<br>• ② `wishlistOnly`: 첫날 모든 기록의 초기 상태가 `WISHLIST`인 계정(아껴둔 이야기 묶음 적립)<br>• ③ `inProgressWithoutDone`: 첫날 초기 이력이 모두 존재하면서 `DONE` 없이 `IN_PROGRESS`(단독 또는 `WISHLIST` 혼합)인 계정<br>*(보조: 첫날 기록 중 초기 이력 누락 `initial_status is null`이 섞여 유형 확정이 불가능한 계정은 현재 상태로 추정하지 않고 `indeterminateBatchTypeUsers`로 분리)* | • `single + batch_2_4 + batch_5_plus == cohortNewRecorders`<br>• `withCompleted + wishlistOnly + inProgressWithoutDone + indeterminateBatchTypeUsers == (batch_2_4 + batch_5_plus)`<br>• 이후 달에 기록을 삭제해도 첫 기록월 당시 생존했던 묶음 편수는 유지됨 |
| **기간 내 하루 다건 묶음 활동**<br>(`periodBatch`) | • 계정 분모: `periodCreateUsers` (`[from, to)` 내 해당 `scope` `surviving_logs` `>= 1편` 생성 계정)<br>• 기록 분모: `periodCreatedRecords` (`[from, to)` 내 생성된 `surviving_logs` 수) | • **`day3PlusUsers`**: `[from, to)` 내 어느 하루(KST)라도 `>= 3편`을 등록한 고유 계정 수<br>• **`day5PlusUsers`**: `[from, to)` 내 어느 하루(KST)라도 `>= 5편`을 등록한 고유 계정 수<br>• **`recordsOn3PlusDays`**: 해당 계정의 `하루 >= 3편` 묶음 일자에 생성된 기록 편수 합계(`<= periodCreatedRecords`) | • `0 <= day5PlusUsers <= day3PlusUsers <= periodCreateUsers`<br>• 오프라인 다일 작성 후 일괄 동기화 시 동기화 수신일(`created_at`)로 합산될 수 있음을 안내에 병기 |

#### 3-3. 뷰 C — 월간 꾸준 기록 · 코호트 잔존 (`scope` 적용 · 월말 생존 기록 `alive_at(M_cutoff)` 기준)

1. **월별 활성 기록자 상호 배타 분해 (`monthlySeries`: 최근 6개 완료월 `displayedCompletedMonths` + 선택적 `partialMonth`)**:
   - 특정 KST 월 `M = [M_start, M_cutoff)`(완료월은 `M_cutoff = M_end`, 진행 중 당월은 `M_cutoff = to`)에서 **해당 월말 기준 생존 기록 `alive_at(M_cutoff)`(중 해당 `scope`)**을 대상으로 집계한다:
     - `createUsers`: `log ∈ alive_at(M_cutoff)` 중 `log.created_at ∈ [M_start, M_cutoff)`인 기록이 1건 이상 있는 계정 수
     - `progressOnlyUsers`: 월 `M`에 위 신규 생성(`createUsers`)은 **`0건`**이지만, `log ∈ alive_at(M_cutoff)`에 대한 적격 후속 수정(`eligible_progress_updates`, `rn >= 2` 실질 필드 변경, `h.recorded_at ∈ [M_start, M_cutoff)`)이 1건 이상 있는 계정 수(시리즈·책 장기 감상·완주 수정자 포착)
     - **`activeRecorders = createUsers + progressOnlyUsers`** (상호 배타 합)
     - 동일 `activeRecorders`를 생성월 생존 기록(`surviving_logs`: `deleted_at is null or deleted_at >= least(to, month_end(created_at))`) 기준 첫 기록월(`first_month = min(kst_month(created_at))`)로 재분해:
       - `firstMonthRecorders`: 해당 `scope` 첫 기록월이 `M`인 계정 수
       - `returningRecorders`: 첫 기록월이 `M`보다 이전 달(`< M`)이면서 월 `M`에 활성 기록(신규 또는 후속 수정)을 남긴 재방문 계정 수 (`firstMonthRecorders + returningRecorders == activeRecorders`)
     - 보조 행동 건수: `log ∈ alive_at(M_cutoff)` 중 초기 이력 `h_1.status IN ('IN_PROGRESS', 'WISHLIST')` 기록이 `M_cutoff` 이전 최초 완료 시각 `first_done_at ∈ [M_start, M_cutoff)`에 도달한 고유 계정 수(`completedTransitionUsers`) 병기
2. **직전 완료월(`anchorCompletedMonth`) 기준 꾸준 기록 핵심 코호트 3종 (`steadySummary`)**:
   - **`consecutive2MonthsUsers` (`2개월 연속 기록자`)**: `anchorCompletedMonth`와 `anchorCompletedMonth - 1` 두 완료월 모두 `activeRecorders`에 속한 고유 계정 수
   - **`consecutive3PlusMonthsUsers` (`3개월 연속+ 기록자`)**: `anchorCompletedMonth`, `-1`, `-2` 세 완료월 모두 연속으로 `activeRecorders`에 속한 고유 계정 수 (`<= consecutive2MonthsUsers`)
   - **`steady2Of3MonthsUsers` (`최근 3개월 중 2개월+ 꾸준 기록자`)**: 최근 3개 완료월(`anchorCompletedMonth`, `-1`, `-2`) 중 **최소 2개 완료월 이상** 활성 기록을 남긴 고유 계정 수 (`consecutive2MonthsUsers <= steady2Of3MonthsUsers`, 한 달 쉬고 복귀한 격월 기록자 포함)
3. **첫 기록 월별 잔존 코호트 표 (`cohortMatrix`, 6개 표시 완료월 `M0`) & 초기 묶음 등록 효과 비교 (`batchRetentionComparison`)**:
   - 각 표시 완료월 `M_c ∈ displayedCompletedMonths`에 해당 `scope` 생성월 생존 기록 기준 첫 기록을 남긴 코호트 집합 `C(M_c)`(`first_month == M_c`, 즉 `alive_at(M_{c,end})`가 비어 있지 않으면서 `M_c` 이전 어느 완료월 `M' < M_c`에서도 `alive_at(M'_{end})`에 속한 적이 없는 계정 집합 · `firstMonthRecorders`와 일치, 분모 `m0Users`)에 대해:
     - `m1`, `m2`, `m3`: `M_c + k`월이 `anchorCompletedMonth` 이하(완료월)이면 `C(M_c)` 중 `M_c + k`월 `activeRecorders`(`alive_at(M_{c+k,end})` 기준)에 속한 고유 계정 수(`numerator`), `denominator = m0Users`, `rate`(`m0Users == 0`이면 `availability: "empty"`, `m0Users > 0`이면 `availability: "measured"`), `M_c + k > anchorCompletedMonth`이면 **`availability: "not_reached"`(화면 `미도래`)**를 반환한다.
   - **첫날 `1편` vs `2편+ 묶음`(`5편+` 별도 행 병기) 등록자의 `M1` 잔존 비교 (`m1EligibleCohortMonths` 고정 합산)**:
     - **6개 표시 완료월 안에서 `M1`이 완료월로 도래한 코호트(`M_c ∈ m1EligibleCohortMonths`, 즉 `[anchorCompletedMonth - 5개월, anchorCompletedMonth - 1개월]` 최대 5개 코호트 월)만 합산**한다(`3-4.2`의 취향 조합 `M1` 잔존 비교와 동일한 코호트 집합 공유). 각 행은 `alive_at(M_{c,end})` 안에서 첫 기록 당일(`first_day`) 편수로 확정된 `M0` 계정(`denominator`, 이후 달에 삭제되어도 변하지 않음)과 그중 `M_c + 1`월에 활동한 계정(`numerator`)을 반환한다.

#### 3-4. 뷰 D — 장르별 완주·완독 호흡 & 5대 취향 조합 비교표 (`상단 scope와 무관하게 전체 고정 비교`)

1. **장르별(`movie` · `series` · `book`) 종료일 이전 첫 완료 이력 기준 완주·완독 호흡 (`completionPacing`)**:
   - **분모(`startedRecords`) 및 초기 이력 누락 분리**: 각 장르의 `alive_at(to)` 중 **종료일 이전 초기 스냅샷 `h_1`(`rn = 1`, `k_before >= 1`)이 실제로 존재**하고 `h_1.status = 'IN_PROGRESS'`(`보는 중 / 읽는 중` 시작)인 기록 집단과 `h_1.status = 'WISHLIST'`(`아껴둔 이야기` 시작)인 기록 집단을 각각 분모로 둔다. 종료일 이전 적격 이력이 없는(`k_before == 0`, 전체 무이력 `L3` 및 종료 후 늦은 동기화 `L4` 모두 포함) 기록은 현재 상태로 시작 상태를 추정하지 않고 분모에서 제외한 뒤 장르별 **`indeterminateInitialHistoryRecords`(`초기 이력 없음 · 판정 불가 {N}건`)**로 별도 반환한다(해당 행의 `startedRecords == 0`일 때 판정 불가 기록이 `> 0`이면 `availability: "indeterminate"`, `0`이면 `availability: "empty"`).
   - **분자(`completedRecords`) 및 최초 완료 시각(`first_done_at`)**: 분모(`startedRecords`) 기록 중 **`rn >= 2` 및 `h.recorded_at < to` 범위에서 `h.status = 'DONE'`인 스냅샷이 1건 이상 존재하는 기록**으로 판정하며, **`first_done_at = min(h.recorded_at) filter (where rn >= 2 and h.status = 'DONE' and h.recorded_at < to)`**로 고정한다.
     - `to`(`end 00:00 KST`) 이후에 발생한 완료는 포함되지 않으며, 반대로 `to` 이전에 일단 `DONE`에 도달한 뒤 다시 `IN_PROGRESS`로 되돌린 기록은 최초 완료 이력(`first_done_at`)이 그대로 1회 인정된다(현재 상태 구성은 뷰 A의 `recordsByStatus`에서 별도 표시).
   - **소요 기간(`medianDaysToDone`)**: 완주 도달 기록(`completedRecords`)들의 `greatest(0, kst_date(first_done_at) - kst_date(log.created_at))` 중앙값(`completedRecords == 0`이면 `null` · 화면 `—`).
2. **5대 취향 조합별 현재 보유 현황(`alive_at(to)`) vs 월말 생존 기준(`alive_at(M_end)`) 잔존·유지율 비교 (`genreMixComparison` · `entryGenreBreakdown`)**:
   - 특정 기준 경계 시각 `T_cutoff` 당시 살아 있던 계정별 기록 집합 **`alive_at(T_cutoff)`**(`log.created_at < T_cutoff and (log.deleted_at is null or log.deleted_at >= T_cutoff)`)에 포함된 장르 유무(`has_movie`, `has_series`, `has_book`)로 7개 비공집합 부분집합을 남김없이 덮는 **5대 상호 배타 조합**을 정한다:
     - `movie_only`(**영화 전용**: `영화>=1, 시리즈=0, 책=0`) · `series_only`(**시리즈 전용**: `영화=0, 시리즈>=1, 책=0`) · `book_only`(**책 전용**: `영화=0, 시리즈=0, 책>=1`) · `video_both`(**영화 + 시리즈**: `영화>=1, 시리즈>=1, 책=0`) · `video_and_book`(**영상 + 책 교차**: `책>=1` 이고 `영화>=1` 또는 `시리즈>=1`).
   - 다음 달의 신규 타 장르 추가뿐 아니라 **다음 달 이후의 소프트 삭제(`deleted_at >= M_end`)로도 과거 비교 집단이 바뀌지 않도록**, 현재 보유 현황은 `alive_at(to)`를 쓰고 과거 잔존·유지율 비교는 **해당 월말 생존 집합 `alive_at(M_end)`로 분모와 조합을 함께 확정**한다:

| 비교 구분 (API 필드 / 표 열 그룹) | 생존 기록·집단 확정 기준 `alive_at(T_cutoff)` | 분모 (`denominator`) | 분자 (`numerator`) 및 표시 규칙 |
| --- | --- | --- | --- |
| **① 조회 기준 보유 현황**<br>(`currentHoldings`) | **`alive_at(to)`** (`to = end 00:00 KST` 당시 생존 기록) | `alive_at(to)` 전체 적격 보유 계정(5대 조합 계정 합과 일치) | • 각 조합의 종료일 기준 보유 계정 수·전체 대비 비중(`%`)<br>• 해당 조합 계정의 1인당 보유 기록 수 **중앙값 · 평균**<br>*(참고용 보조 열이 필요할 경우 유지율과 섞지 않고 **`직전 완료월 활동 비중 (조회 기준 보유자 분모)`** `activeInLastMonthOfHolders`로 별도 명명)* |
| **② 직전 완료월 유지율**<br>(`priorToLastMonthRetention`) | **`alive_at(M_{prev,end})`** (`M_prev = anchorCompletedMonth - 1` 말일 `< M_last 1일 00:00 KST` 당시 생존 기록) | **`M_prev`에 전체 장르 기준 활성 기록(`alive_at(M_{prev,end})` 내 신규 생성 또는 후속 수정)을 남긴 계정**을 `alive_at(M_{prev,end})` 조합으로 분류한 계정 수 | 분모 계정 중 **직전 완료월(`M_last = anchorCompletedMonth`, `alive_at(M_{last,end})` 기준)에도 활성 기록을 남긴 계정 수** (`두 완료월 모두 활동한 사람 / 앞 완료월 활동자`, 분모 `0`이면 `empty` · `대상 없음`) |
| **③ `M1` 다음 달 잔존율**<br>(`firstMonthToM1Retention`) | **`alive_at(M_{0,end})`** (각 계정의 첫 정착 완료월 `M0` 말일 `< (M0 + 1개월) 1일 00:00 KST` 당시 생존 기록) | **6개 표시 완료월 중 `M1`이 도래한 `M0 ∈ m1EligibleCohortMonths`(최대 5개 코호트 월, `3-3.3`과 동일 코호트)** 계정을 각자의 **`alive_at(M_{0,end})` 조합**으로 분류한 계정 수 | 분모 계정 중 **각자의 다음 완료월(`M1 = M0 + 1개월`, `alive_at(M_{1,end})` 기준)에 활성 기록을 남긴 계정 수** *(예: `11월` 영화+책 기록 후 `12월` 영화 추가 및 `11월` 책 소프트 삭제 시 `12/01`·`01/01` 조회 모두 `11월` 조합은 `영상+책` 유지 → `영상+책 1/1 (100.0%)`, `영화 전용 0/0 (대상 없음)`)* |

   - **첫 기록 입문 장르(`entryGenreBreakdown`, 조회 기준 보유 계정 대상)**: `alive_at(to)` 보유 계정 각각의 가장 이른 기록(`created_at ASC, id ASC` 첫 행, 단 생성월 생존 기록 기준 첫 입문 장르가 필요할 경우 `surviving_logs` 첫 행과 구분 표기 가능하며 기본은 `currentHoldings`와 동일한 `alive_at(to)` 모수로 합계 일치 보장)의 `titles.type` 기준으로 **`영화로 시작` · `시리즈로 시작` · `책으로 시작`** 계정 수·비중 및 `to`까지 타 장르를 1편 이상 함께 보유한 계정 수(`expandedToOtherGenreUsers`)를 반환한다.

### 4. 검토한 대안과 결정 근거

1. **대안 A — 조회 종료일(`to`)에 남은 기록만으로 과거 월말 조합을 역산**:
   - 기각 근거: 첫 달 영화만 기록한 뒤 다음 달 책을 추가해 집단이 바뀌는 왜곡뿐 아니라, 첫 달 영화·책을 기록하고 다음 달 책을 소프트 삭제(`deleted_at = 다음 달`)했을 때 `12/01` 조회(`영상+책`)와 `01/01` 조회(`영화 전용`)에서 과거 첫 달 조합이 달라지는 문제가 생긴다. 따라서 현재 보유는 `alive_at(to)`를 유지하고, 과거 비교는 **해당 월말 생존 기록 `alive_at(M_end)`(`created_at < M_end and (deleted_at is null or deleted_at >= M_end)`)**으로 분모와 조합을 함께 고정한다(단일 `deleted_at` 복구 덮어쓰기 및 물리 삭제 예외만 한계로 명시).
2. **대안 B — 가중치 합산 ‘충성도 점수(0~100점)’ 및 상위 사용자 목록 노출**:
   - 기각 근거: [`realistic-analytics-metrics.md`](../realistic-analytics-metrics.md#L19) 비목표(“사용자 점수 모델을 만들지 않는다”) 및 [`AGENTS.md`](../../AGENTS.md) 개인정보 보호 원칙에 어긋난다.
3. **대안 C — 어드민 상단 5번째 독립 탭(`/admin/retention`) 신설 또는 `analytics_events` 단독 집계**:
   - 기각 근거: 360px 모바일 4탭 가독성을 유지하기 위해 `/admin/analytics` 내부 보드로 통합하며, `180일` 만료가 있는 `analytics_events`에 의존하지 않고 영구 도메인 테이블과 `#380` 영구 제외 기준을 사용해 과거 완료월 수치의 시간 불변성을 지킨다.

---

## 플랫폼별 반영

| 대상 | 변경과 소스 경로 | 검증 조건 | 상태와 근거 |
| --- | --- | --- | --- |
| **API ([#383](https://github.com/chawon/ott/issues/383))** | `GET /internal/admin/analytics/retention`(`days`, `end`, `scope`) 읽기 전용 집계 서비스·컨트롤러·DTO 신설 ([`AdminAnalyticsController.java`](../../apps/api/src/main/java/com/watchlog/api/web/AdminAnalyticsController.java), [`AnalyticsObservation.java`](../../apps/api/src/main/java/com/watchlog/api/service/AnalyticsObservation.java) `#380` 기준 재사용; 스키마 변경·쓰기·알림 발송 없음) | `#384`에 정상·빈 집합(`empty`)·미도래(`not_reached`)·판정 불가(`indeterminate`) 합성 응답 예시 선공유. 격리 PostgreSQL 16 테스트: ① `11월` 영화 2명 중 `12월` 1명만 책 추가(`M1` 잔존 `영화 전용 1/2`, `영상+책 empty`) 및 `11월` 영화+책 후 `12월` 책 소프트 삭제(`01/01` 조회 시 보유 `영화 전용 1명` vs `11월` 조합 `영상+책 1/1` 유지), ② 수정 전용 달·동일 값 재전송 미집계, ③ 첫 완료 후 상태 복귀·종료일 이후 변경 차단·전체 무이력 `L3` vs 종료 후 늦은 동기화 `L4`(`updated_at < to`, `recorded_at >= to` → `indeterminateStatusRecords` 분리), ④ 월초·월중 경계 및 `m1EligibleCohortMonths` 합산 일치, ⑤ `#380` 제외·빈 분모·실행 계획/처리 비용·기존 분석 회귀·식별자/메모 미노출, `Verify API` 통과 | [#383 운영 반영 완료](https://github.com/chawon/ott/issues/383#issuecomment-8092001341) |
| **Web/PWA ([#384](https://github.com/chawon/ott/issues/384))** | `/admin/api/analytics/retention` 프록시(`no-store`) 및 [`apps/web/app/admin/analytics/page.tsx`](../../apps/web/app/admin/analytics/page.tsx) 내 정착·장르별 잔존 보드(`전체 \| 영화 \| 시리즈 \| 책` 전환 + 뷰 D 전체 비교 유지 구역 명시, 분자·분모 병기, `실제 0%` / `대상 없음` / `미도래` / `판정 불가` / `조회 오류` 구분, 현재 등록 기기 vs 종료일 이전 승인 구분) | 360px·1280px 키보드·표 가독성·가로 넘침 없음·기간 전환/뒤로 가기·월초/월중 예시, `/retention` 실패 시 기존 분석 정상 열람(부분 실패 격리), `no-store`·검색/SW 캐시 제외·제품 추적 미로드(`admin-boundary.test.mjs`), 격리 API 대조 및 `Verify Web` 통과 | [#384 운영 반영 완료](https://github.com/chawon/ott/issues/384#issuecomment-8092058195) |
| **Android** | 변경 없음 (기존 동기화 `watch_logs`·`watch_log_history` 자동 반영) | 변경 없음 | 영향 없음 |
| **iPhone** | 변경 없음 (기존 동기화 데이터 자동 반영) | 변경 없음 | 영향 없음 |
| **iPad** | 변경 없음 (기존 동기화 데이터 자동 반영) | 변경 없음 | 영향 없음 |
| **Windows** | 변경 없음 (기존 동기화 데이터 자동 반영) | 변경 없음 | 영향 없음 |
| **macOS** | 변경 없음 (기존 동기화 데이터 자동 반영) | 변경 없음 | 영향 없음 |
| **확장 프로그램 (Chrome·Edge·Whale)** | 관리자 화면 비대상 | 변경 없음 | 영향 없음 |
| **토스 인앱** | 공개 번들에 관리자 화면 미포함 | 변경 없음 | 영향 없음 |
| **ChatGPT 앱 (원격 MCP)** | 공개 MCP 도구·응답 변경 없음 (뷰 A에서 현재 AI 등록과 종료일 이전 OAuth 승인 이력을 각각 읽기 전용 참조) | 기존 읽기 도구 및 심사 계정 동작 불변 | 영향 없음 |

---

## 출시와 복구

- **선행 변경과 적용 순서**:
  1. 선행 조건인 단일 운영자·병합 출처 제외(`V39.2`, [`PR #380`](https://github.com/chawon/ott/pull/380), `dc64470`)와 완료일 분석 기반([`PR #376`](https://github.com/chawon/ott/pull/376) · [`PR #377`](https://github.com/chawon/ott/pull/377))은 이미 운영에 반영되어 있다.
  2. 어드민 2차([`#367`](https://github.com/chawon/ott/issues/367) · [`#368`](https://github.com/chawon/ott/issues/368)) 일정은 그대로 유지하며, 본 건은 `#383` 합성 응답 공유 → API·Web 구현 및 격리 대조 → **검증된 동일 `main` 전체 SHA로 API 선배포 → 실응답 확인 → Web 배포** 순서를 지킨다(주간 브리핑 반영은 운영 수치 검증 뒤 별도 판단).
- **기존 데이터 보존 및 되돌리기(롤백) 안전성**:
  - 스키마 변경·쓰기·알림 발송이 없는 순수 읽기 전용 추가이며 Web에도 부분 실패 격리가 적용되므로, 이상 시 Web 이미지를 직전 SHA로 되돌리기만 하면 기존 `/admin/analytics`가 즉시 무중단 복구된다.

---

## 출시 후 개선 판단

- **확인 구간 및 활용 기준**:
  - 보드 배포 후 최근 6개 완료월(`M1` 합산은 도래 완료된 최대 5개 코호트 월) 기준 ① **첫날 묶음 등록(`2편+` / `5편+`) 집단과 단건(`1편`) 집단의 `M1` 잔존율 격차**, ② **`시리즈`·`책`에서 수정 전용 월간 기록자 비중과 종료 전 첫 완료 기준 소요 일수 중앙값**, ③ **첫 기록월(`M0`) 말 생존 기록 조합 기준 `영상 + 책` 교차 집단과 단일 장르 집단의 `M1` 잔존율 및 앞 완료월 생존 기록 기준 유지율**을 첫 기준선(Baseline)으로 확인한다.
- **확인 가능한 보장 범위와 구조적 집계 한계 명시**:
  1. **동기화 범위 및 늦은 동기화 상태 격리**: 서버 `watch_logs`·`watch_log_history` 기준이므로 기기 연결 전 로컬에만 머물러 서버로 전송되지 않은 순수 오프라인 기록은 제외되며, 오프라인 다일 작성 후 일괄 동기화된 기록은 서버 수신(`created_at`) 일자에 합산된다. 종료일 이전 이력이 없고 종료일 이후에야 동기화되어 이력이 생긴 구 기록(`L4`)은 오프라인 `updated_at < to`만으로 과거 상태를 단정하지 않고 `indeterminateStatusRecords`(`상태 판정 불가`)로 분리한다.
  2. **월말 생존 재구성과 단일 `deleted_at`·물리 삭제 한계**: `alive_at(M_end)`(`created_at < M_end and (deleted_at is null or deleted_at >= M_end)`) 기준으로 이후 달의 단순 소프트 삭제가 과거 월말 집단을 바꾸지 않게 보존하되, ① 월말 이전 삭제 후 이후 달에 동일 작품을 재저장해 단일 `deleted_at` 컬럼이 `null`로 덮어써진 경우([`SyncService.java`](../../apps/api/src/main/java/com/watchlog/api/service/SyncService.java#L339-L386)), ② 동일 작품 병합으로 중복 원본 행이 물리 삭제된 경우([`AuthService.mergeUsers`](../../apps/api/src/main/java/com/watchlog/api/service/AuthService.java#L249-L280)), ③ 계정 탈퇴로 물리 삭제된 경우([`AccountDeletionService.java`](../../apps/api/src/main/java/com/watchlog/api/service/AccountDeletionService.java))에는 과거 월말 분모·집단과 ‘보존 기록 기준 첫 기록일/월’이 달라질 수 있다.
  3. **동일 작품 병합 이력 출처 한계**: `제외 → 일반` 병합 중 서로 다른 작품·삭제 기록은 `analytics_excluded_watch_logs`로 이력까지 모두 제외되나, 동일 작품 충돌로 일반 대상 대표 기록(`target`)에 합쳐진([`WatchLogHistoryService.mergeHistory`](../../apps/api/src/main/java/com/watchlog/api/service/WatchLogHistoryService.java#L29-L40)) 스냅샷 중 `target.created_at` 이후 시각의 수정 이력은 별도 스냅샷 작성자 컬럼 없이는 개별 출처를 분리할 수 없어 대표 기록 이력에 포함된다.
  4. **현재 기기 등록 스냅샷**: `user_devices`는 이력 테이블이 아닌 현재 등록 상태이며 재연결 시 행이 추가될 수 있으므로 `일반 기기 등록 2건 이상` 및 `현재 AI 연결 등록`은 조회 시점(`generatedAt`) 현재 상태로만 해석하고, 종료일 이전 기준이 필요한 AI 승인은 `chatgpt_oauth_authorization_codes`(`created_at < to`)로 분리 판독한다.
- **후속 제품 기획 연결**:
  - 첫날 묶음 등록자의 `M1` 잔존율이 유의미하게 높게 확인되면 첫 기록 온보딩 직후 연속 기록 유도 동선을 검토하고, `시리즈`·`책`의 첫 완료 소요 일수 분포는 향후 기간형 달력·리스트 표현 기획의 정량 근거로 연결한다.

## 12월 26일 운영 반영

[기록 정착·잔존](https://ottline.app/admin/analytics?days=7&end=2026-12-26#record-retention)에서 매체별 보유 편수, 첫날 묶음, 수정만 한 달을 포함한 월별 활동, 첫 기록월 이후의 잔존율을 볼 수 있다. 매체를 바꿔도 완주·완독과 취향 조합 비교는 전체 기준을 유지한다.

- **병합과 검증** — [API #386](https://github.com/chawon/ott/pull/386)과 [Web #385](https://github.com/chawon/ott/pull/385)를 병합한 [`41bfa41`](https://github.com/chawon/ott/commit/41bfa417d536b7d2dc13dbc257d04b05a520548b)에서 [Verify API](https://github.com/chawon/ott/actions/runs/51941020876)와 [Verify Web](https://github.com/chawon/ott/actions/runs/51941004524)이 통과했다. [격리 검증](https://github.com/chawon/ott/pull/386#issuecomment-8091781809)에서 기간·매체·종료일 48개 조합, 360px와 1280px의 키보드 이동과 오류 복구, 지연 동기화와 월말 이후 삭제를 대조했다.
- **운영 확인** — [API 배포](https://github.com/chawon/ott/actions/runs/51941713495) 후 [운영 응답](https://github.com/chawon/ott/issues/383#issuecomment-8092001341)을 확인하고 같은 커밋으로 [Web을 배포](https://github.com/chawon/ott/actions/runs/51942095194)했다. 두 이미지와 앱 버전, Argo CD 동기화와 정상 상태, Pod 준비 상태를 확인했다. Web에서 운영 API의 월초·월중 응답 5건을 다시 읽어 기간과 합계를 대조했다.
- **접근 확인** — [관리자 페이지와 집계 경로](https://github.com/chawon/ott/issues/384#issuecomment-8092058195)는 외부 비로그인 요청을 Cloudflare Access로 보낸다. 내부 Web은 무인증 요청에 403과 `no-store`를 반환했다. 로그인 이후의 화면 검증은 격리 환경에서 진행했으며 운영 로그인 후 화면은 미확인이다. 주간 브리핑 발송은 변경하지 않았다.
