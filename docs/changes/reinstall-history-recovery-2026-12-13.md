# 재설치·기기 변경 후 기록 수정 이력 복원 계약 보완

> 연결: [기획 이슈 #280](https://github.com/chawon/ott/issues/280) · [12월 12일 본부 검토](https://github.com/chawon/ott/issues/280#issuecomment-7650615532) · [12월 17일 본부 재검토](https://github.com/chawon/ott/pull/297#issuecomment-7794510415) · [선행 API 권한 반영 PR #292](https://github.com/chawon/ott/pull/292) (`146aab6` 운영 배포 완료) · [기기 복구 기준 #234](native-reinstall-and-device-recovery-2026-12-05.md)
>
> **2026년 12월 20일 본부 기획 인수 · 구현 전**
>
> [12월 17일 요청한 네 가지 보완](https://github.com/chawon/ott/pull/297#issuecomment-7794510415)을 확인했다. [공통 API 계약](../product-contracts.md)과 아래 복원 기준을 구현과 검증에 사용한다. 실제 복원은 API와 각 클라이언트에 구현한 뒤 합성 계정과 정식 설치판에서 확인한다.

최초 감사 기준은 [main `f54d3cb`](https://github.com/chawon/ott/commit/f54d3cb)이며, 12월 13일·17일 본부 검토([main `50f3c0c`](https://github.com/chawon/ott/commit/50f3c0c831a53e026b6218c1f6498a77076a6f83) 대조)에서 복원 중 편집 대조·미전송 편집 보존(`push` 0회·기기별 본문 커서 조율)·기존 설치판 이력 보존·계정별 전체 커서 분리·설치형 PWA 콜드 오프라인 열람 경로를 보완했다. 아래 신규 API와 저장 규칙은 운영에 반영하기 전이다.

## 사용자 문제와 완료 조건

- **현재 동작 (`main` `f54d3cb` 기준)**
  1. **재설치·새 기기 복구 후 서버 수정 이력 누락**:
     - 네이티브 재설치·기기 변경 복구 기준([`native-reinstall-and-device-recovery-2026-12-05.md`](native-reinstall-and-device-recovery-2026-12-05.md#L31-L36))과 Windows 실기기 검증([#238](https://github.com/chawon/ott/issues/238#issuecomment-7551106887))은 서버에 전송된 기록과 수정 이력의 복원을 요구한다.
     - 그러나 현재 전체 동기화 응답([`SyncPullChanges.java`](../../apps/api/src/main/java/com/watchlog/api/dto/SyncPullChanges.java#L5-L8))은 최신 상태의 `logs`와 `titles`만 전달하고 `watch_log_history`를 포함하지 않는다.
     - Windows Store `2.0.5.0`의 같은 PC 재설치에서 계정과 최신 기록은 돌아왔지만, 빈 로컬 DB에는 과거 수정 이력이 복원되지 않았다. Windows([`OttlineRepository.cs`](../../apps/windows-native/src/Ottline.Core/Data/OttlineRepository.cs#L1774-L1775))는 서버 이력 API를 호출하지 않고 로컬 `log_history`만 조회하며, [`ApplyPulledLog`](../../apps/windows-native/src/Ottline.Core/Local/OttlineDatabase.cs#L334-L354)가 최신 상태 1건만 임의 ID(`hist:...`)와 기록의 `updatedAt`(없으면 현재 시각)으로 합성한다. 이 행만으로는 서버의 원본 이력 ID·시각과 과거 편집을 복원할 수 없다.
  2. **기록별 단건 조회의 상한(50/200건)·오프라인 공백·파괴적 덮어쓰기**:
     - API `GET /api/logs/{id}/history?limit=`([`LogController.java`](../../apps/api/src/main/java/com/watchlog/api/web/LogController.java#L106-L117), [`WatchLogHistoryService.java`](../../apps/api/src/main/java/com/watchlog/api/service/WatchLogHistoryService.java#L44-L47))는 PR `#292`로 활성 기기·타임라인 소유권 검증이 적용됐으나, 페이지 커서가 없는 단일 배열이며 기본값 `50`건·상한 `200`건으로 잘린다(기본 요청은 51건부터, 최대 요청은 201건부터 한 번에 전부 조회할 수 없다).
     - Web([`title/[id]/page.tsx`](../../apps/web/app/[locale]/title/[id]/page.tsx#L439-L450)), Android([`OttlineRepository.kt`](../../apps/android-native/app/src/main/java/app/ottline/data/OttlineRepository.kt#L1755-L1840)), Apple([`TitleDetailScreen.swift`](../../apps/apple-core/Sources/OttlineCore/UI/Components/TitleDetailScreen.swift#L593-L606))은 사용자가 상세 화면을 직접 열 때만 기본 `50`건을 불러온다. 따라서 재설치·새 기기 연결 직후 열어 보지 않은 기록을 오프라인에서 보면 수정 이력이 비어 있고, Android(`replaceAllForLog`)와 Apple(`replaceHistoryForLog`)은 `50`건 응답으로 로컬 이력을 통째로 덮어써 `51`건 이후 이력이 유실될 수 있으며, Apple 상세 조회에는 요청 중 계정 전환·기기 해제·계정 삭제 시 지연 응답을 버리는 세션 가드가 빠져 있다.
- **변경 후 기대 동작 및 복원 범위**
  1. **복원 대상 범위**: 같은 기기 재설치(`device_local` 무조작 복원), 클라우드·코드 확인 후 새 기기 연결(`account_cloud` / `POST /api/auth/pair`), Web/PWA 새 브라우저 연결·저장소 초기화 후 재연결에서 **서버에 성공적으로 저장·동기화된 활성 기록(`deleted_at is null`)의 전체 원본 수정 이력 스냅샷**을 복원한다. 각 기록의 기존 `logId`와 각 이력 스냅샷의 서버 원본 `id`, `recordedAt`, 전체 필드값(`status`, `rating`, `note`, `spoiler`, `ott`, `seasonNumber`, `episodeNumber`, `seasonPosterUrl`, `seasonYear`, `origin`, `watchedAt`, `place`, `occasion`)을 원형 그대로 보존한다. (성공한 `sync/push` 이전의 기기 전용 미전송 편집은 서버에 없으므로 복원 범위에서 제외한다.)
  2. **기존 동기화 호환 + 별도 페이지 이어받기 + 상세 우선 처리**:
     - 기존 설치판의 `GET /api/sync/pull` 및 `GET /api/logs/{id}/history?limit=` 계약은 그대로 유지한다.
     - 서버에 활성 기기·타임라인 소유권이 적용된 커서 페이지네이션 엔드포인트 **`GET /api/logs/history/page?logId=&limit=&cursor=`**를 신설한다.
     - 새 클라이언트는 `sync/pull` 완료로 **홈·타임라인 첫 화면을 즉시 연 뒤**, 백그라운드에서 계정 전체 이력(`logId` 생략)을 페이지 단위로 이어받는다. 백필 완료 전에 사용자가 특정 기록 상세를 열면 해당 기록(`logId=<id>`)의 이력을 최우선으로 페이지 조회해 즉시 표시·저장한다.
  3. **완료 지점 분리·멱등 재수신·비파괴 보존·세션 가드**:
     - 본문과 이력의 진행 지점을 분리한다. 전체 이력의 마지막 페이지를 저장한 뒤 복원 중 다른 기기에서 바뀐 기록까지 대조한다. 마지막 페이지 수신이나 기록 상세 조회만으로 전체 복원을 완료로 표시하지 않는다.
     - 원본 `id` 기준 `UPSERT`로 재수신 중복을 `0건`으로 보장하고, 기존 로컬 이력과 미전송 편집(`outbox`)을 보존하며, 복원 자체로 새 편집이나 `outbox` 전송 대기 항목을 만들지 않는다.
     - 기기 해제(`401`), 계정 전환, 로컬 초기화, 계정 삭제가 요청 도중에 발생하면 뒤늦게 도착한 이력 응답을 로컬 DB와 화면에 절대 반영하지 않는다.
- **동작을 확인할 완료 조건 시나리오와 기대 결과**
  1. **경계 수량 및 동일 시각 대조 (`0 · 1 · 50 · 51 · 200 · 201`건)**: 합성 계정에서 기록별·계정별 수정 이력을 `0`, `1`, `50`, `51`, `200`, `201`건씩 만들고 **같은 마이크로초 시각(`recorded_at` 동일)**의 스냅샷을 포함해 서버에 저장한 뒤 빈 DB로 재설치·복원했을 때, 모든 페이지(`50/51` 기본 경계, `200/201` 최대 경계)를 끝까지 내려받아 **개수·원본 `id`·순서(`recordedAt DESC, id DESC`)·시각·전체 필드값**이 서버 원본과 1:1로 일치한다.
  2. **페이지 도중 오프라인·재시작·응답 유실 복구**: 다중 페이지 백필 도중 ① 오프라인 전환 → `in_progress` 유지(완료 오표시 금지) → 온라인 복귀 시 저장 커서부터 이어받아 완료, ② 1페이지 커밋 직후 앱 강제 종료·재시작 → 저장 커서부터 이어받아 전체 일치, ③ 1페이지 응답 유실(커서 미갱신 재요청) → 동일 `id` 재수신 중복 `0건` 및 전체 일치.
  3. **상세 우선 처리 및 오프라인 미완료 안내**: 백필 미완료 상태에서 특정 기록 상세를 열면 온라인 시 해당 기록(`logId=`) 이력이 즉시 우선 복원되고, 오프라인 시 로컬에 있는 이력을 보여 주되 미완료 상태임을 정직하게 안내한다(“수정 이력이 없어요”로 오인 표시 금지).
  4. **인증·소유권 및 수명주기 차단**: 미인증/누락/해제된 기기 요청은 `401`, 다른 계정 기록·삭제된 기록 `logId`는 빈 페이지(`items: []`, `nextCursor: null`), 계정 삭제(`DELETE /api/auth/account`) 후 재조회는 `401`을 반환한다. 클라이언트에서는 요청 진행 중 **기기 해제·계정 전환·로컬 초기화·계정 삭제**가 일어났을 때 늦은 응답이 로컬 DB·커서·UI에 반영되지 않음을 회귀 테스트로 확인한다.
  5. **기존 로컬 이력·미전송 편집 보존 및 무부작용**: 재설치 직후 오프라인에서 새 편집을 저장해 로컬 이력과 `outbox`를 만든 뒤 온라인 복귀했을 때, 복원 과정에서 새 `outbox`나 가짜 편집이 생기지 않고 미전송 편집·기존 로컬 이력이 보존된다.
  6. **서명 스토어 설치판 실기기 확인 연계**: 전체 복원은 [Windows #238](https://github.com/chawon/ott/issues/238)(서명 Store MSIX 재설치), [Android #236](https://github.com/chawon/ott/issues/236)(서명 Play 재설치·새 기기), [Apple #237](https://github.com/chawon/ott/issues/237)(서명 iPhone·iPad·Mac App Store 재설치·iCloud 새 기기)의 각 설치판에서 확인한다.
- **근거 기간/출처, 대상 사용자, 성공 지표**
  - **근거 출처**: `2026-12-09` Windows Store `2.0.5.0` ARM64 재설치 실기기 검증([#238](https://github.com/chawon/ott/issues/238#issuecomment-7551106887)), `2026-12-12` 본부 검토([#280](https://github.com/chawon/ott/issues/280#issuecomment-7650615532)), `2026-12-12` API 이력 권한 배포([PR #292](https://github.com/chawon/ott/pull/292) · `146aab6`), `main` `f54d3cb` 5개 플랫폼 소스 감사.
  - **대상 사용자**: 앱을 삭제·재설치하거나 기기를 변경하는 4대 네이티브 앱(`Windows` · `Android` · `iPhone/iPad` · `macOS`) 사용자 및 새 브라우저/PWA에 기존 계정을 연결하는 Web 사용자.
  - **성공 지표(계약 정합 지표, 현재값 → 목표값)**:
    - 빈 DB 재설치·새 기기 연결 후 `0/1/50/51/200/201`건 및 동일 시각 수정 이력의 원본 1:1 복원 통과 플랫폼 수: 현재 **0 / 5**(API + 4대 클라이언트) → 목표 **5 / 5**(`API`, `Windows`, `Android`, `Apple`, `Web/PWA`).
    - 페이지 중단·재수신·상세 우선 조회·세션 전환 경합 시 중복 이력 및 타 계정 오염 건수: 목표 **0건**.
    - 별도 분석 이벤트나 개인 식별 로그는 추가하지 않는다.
- **역할과 추적 카드**
  - **기획 담당**: 제품 기획 담당 · [#280](https://github.com/chawon/ott/issues/280)
  - **선행 완료**: API 기록별 이력 권한 경계 [PR #292](https://github.com/chawon/ott/pull/292) (`146aab6` 운영 배포 완료)
  - 본부가 구현을 승인하면 공통 API와 Web/PWA를 같은 커밋에서 검증한다. 운영은 API 확인 후 Web/PWA 순서로 반영한다. 네이티브 실기기 확인은 [Windows #238](https://github.com/chawon/ott/issues/238), [Android #236](https://github.com/chawon/ott/issues/236), [Apple #237](https://github.com/chawon/ott/issues/237)에서 추적한다.

## 공통 목표와 플랫폼 차이

- **기능 기준표의 관련 항목과 공통으로 유지할 데이터·행동 결과**
  - [기능 기준표](../feature-matrix.md) `2. 기록 저장·수정·이력`, `3. 계정·기기 연결`, `4. 동기화·오프라인`, `8. 삭제·초기화`, `10. 언어·접근성·상태 안내`에 해당한다.
  - 어느 플랫폼에서 재설치하거나 새 기기·새 브라우저를 연결하더라도, 서버에 전송된 수정 이력의 **`id`·`logId`·`recordedAt`·필드값·정렬 순서(`recordedAt DESC, id DESC`)**가 동일하게 복원되어야 하며, 완료 후에는 오프라인에서도 기록 상세의 전체 수정 이력을 열람할 수 있어야 한다.
- **플랫폼 특화·허용된 차이·명시적 미지원 대상과 사유**
  - **Web/PWA 적용 범위 포함**: Web/PWA는 OS 재설치 금고 대상은 아니지만, 새 브라우저·기기에서 `기록 연결 코드`로 연결하거나 브라우저 사이트 데이터 초기화 후 재연결할 때 빈 `IndexedDB`로 시작하며 설치형 PWA 오프라인 열람을 지원한다. 따라서 동일한 `GET /api/logs/history/page` 백그라운드 백필과 상세 우선 페이지 조회를 Web/PWA에도 함께 적용하고, 열린 화면에서 연결이 끊기는 경우와 앱을 완전히 닫고 오프라인에서 재실행하는 경우(시작 화면·한/영 작품 상세 주소)를 구분해 `IndexedDB`에 복원된 이력을 열람할 수 있게 한다.
  - **Windows `log_history` 테이블 스키마·합성 스냅샷 정리(플랫폼 특화 보완)**: Windows는 기존에 `ApplyPulledLog`가 원격 최신 상태 1건을 임의 ID(`hist:...`)와 기록의 `updatedAt`(없으면 현재 시각)으로 합성 삽입하고 `ORDER BY revision DESC, recorded_at DESC`로 정렬하며 `season_poster_url`·`season_year` 열이 빠져 있다. 이번 보완에서 서버 이력 열을 추가하고 원격 pull 시 합성 행 생성을 중단하며, 정렬은 마이크로초를 보존하는 UTC 시각·UUID 내림차순으로 통일한다.
  - **기존 설치판 업데이트 자가 보정(In-place Upgrade)**: 이미 앱을 설치해 사용 중인 사용자(특히 과거에 서버 이력을 한 번도 받지 않은 Windows `2.0.5.0` 사용자와 `50`건만 받았던 모바일·웹 사용자)도 새 버전 업데이트 후 `historyBackfillStatus != completed`이면 백그라운드 백필을 1회 수행해 누락된 서버 이력을 채운다(기존 로컬 이력·미전송 `outbox` 비파괴 보존).
  - **명시적 미지원 / 영향 없음**:
    - **확장 프로그램 (Chrome·Edge·Whale)**: 로컬 기록·이력 DB가 없으며 빠른 기록 프리필 전용이다.
    - **토스 인앱**: 별도 유지 번들로 현재 재설치 금고·오프라인 이력 저장소가 없다([채널 전략](v2-channel-strategy.md)).
    - **ChatGPT 앱**: 미운영·읽기 전용 채널로 최근 기록 요약(`timeline.list_recent_logs`)만 다루며 수정 이력 복원 대상이 아니다.
- **현재 확인 근거와 후속 추적 조건**
  - API([`WatchLogHistoryRepository.java`](../../apps/api/src/main/java/com/watchlog/api/repo/WatchLogHistoryRepository.java), [`WatchLogHistoryService.java`](../../apps/api/src/main/java/com/watchlog/api/service/WatchLogHistoryService.java), [`WatchLogCursor.java`](../../apps/api/src/main/java/com/watchlog/api/service/WatchLogCursor.java), [`V6__watch_log_history.sql`](../../apps/api/src/main/resources/db/migration/V6__watch_log_history.sql)) 및 4대 클라이언트 저장소 소스를 전수 확인했다. PR 병합·CI 통과와 실제 운영 배포·서명 스토어 설치판 재설치 확인을 분리해 추적한다.

## 공통 계약

### 1. API 계약 — `GET /api/logs/history/page` 신설 및 기존 계약 유지

- **기존 계약 100% 보존**:
  - `GET /api/sync/pull?since=`([`SyncPullChanges.java`](../../apps/api/src/main/java/com/watchlog/api/dto/SyncPullChanges.java)): `logs`와 `titles`만 반환하는 현재 구조·커서·응답 DTO를 변경하지 않는다.
  - `GET /api/logs/{id}/history?limit=`([`LogController.java`](../../apps/api/src/main/java/com/watchlog/api/web/LogController.java#L106-L117)): 구버전 설치판 호환을 위해 기존 배열 응답(기본 50, 상한 200, 활성 기기·소유권 검증)을 그대로 유지한다.
- **신규 엔드포인트**: `GET /api/logs/history/page?logId=&limit=&cursor=`
  - **인증 및 헤더**: `X-User-Id`, `X-Device-Id` 필수(`authService.requireActiveDevice(userId, deviceId)`). 누락·미등록·해제된 기기·삭제된 계정은 **`401 Unauthorized`**.
  - **응답 캐시 헤더**: `Cache-Control: private, no-store` (개인 기록 이력의 브라우저·프록시·SW 캐시 유출 방지).
  - **쿼리 파라미터**:
    - `logId` (선택, UUID): 생략 시 현재 계정(`l.userId = :userId and l.deletedAt is null`)의 **모든 활성 기록 이력**을 페이지 단위로 반환(전체 백필용). 지정 시 현재 계정의 **해당 활성 기록 1건**(`l.id = :logId and l.userId = :userId and l.deletedAt is null`)의 이력만 페이지 단위로 반환(상세 우선 복원·증분 갱신용). 타인 기록·미존재·소프트 삭제 기록은 존재 여부를 노출하지 않고 `200` `{ "items": [], "nextCursor": null }`을 반환한다.
    - `limit` (선택, 기본 **`50`**, 하한 `1`, 상한 **`200`**): `Math.max(1, Math.min(limit, 200))`로 클램프한다(계정 전체 백필 클라이언트는 `limit=200`, 상세 화면 우선 조회는 `limit=50` 권장).
    - `cursor` (선택, 불투명 문자열): 이전 응답의 `nextCursor`를 수정 없이 그대로 전달한다.
  - **정렬 및 키셋 커서 규약 (`WatchLogHistoryCursor`, [`WatchLogCursor.java`](../../apps/api/src/main/java/com/watchlog/api/service/WatchLogCursor.java) 패턴 준수)**:
    - 정렬 순서: **`ORDER BY h.recorded_at DESC, h.id DESC`** (기존 `GET /api/logs/{id}/history`와 완전 동일).
    - 키셋 조건: `(h.recorded_at < :cursorAt) OR (h.recorded_at = :cursorAt AND h.id < :cursorId)`.
    - 커서 인코딩: `base64url(no padding)`으로 `version("1")\nuserId(UUID)\nscope("all" | logId UUID)\nrecordedAt(UTC Instant, PostgreSQL 마이크로초 정밀도 보존)\nid(UUID)`를 묶는다.
    - 커서 검증: 형식 오류, 미지원 버전, 요청의 `X-User-Id` 계정 또는 `logId` 범위(`all` vs 특정 UUID)와 불일치하는 커서는 **`400 Bad Request`**를 반환한다(계정 A와 B의 전체 조회 범위가 모두 `all`이더라도 A의 커서로 B의 최신 이력을 건너뛰지 못하게 차단한다).
    - 페이지 경계 판정: `limit + 1`건을 조회해 초과 1건이 있으면 앞 `limit`건과 마지막 항목 기준 `nextCursor`를 반환하고, `limit`건 이하이면 `nextCursor: null`을 반환한다.
  - **응답 DTO (`WatchLogHistoryPageDto`)**:
    ```json
    {
      "items": [
        {
          "id": "<UUID>",
          "logId": "<UUID>",
          "recordedAt": "2026-12-12T10:15:30.123456Z",
          "status": "DONE",
          "rating": 5.0,
          "note": "...",
          "spoiler": false,
          "ott": "Netflix",
          "seasonNumber": null,
          "episodeNumber": null,
          "seasonPosterUrl": null,
          "seasonYear": null,
          "origin": "LOG",
          "watchedAt": "2026-12-10T12:00:00Z",
          "place": "HOME",
          "occasion": "ALONE"
        }
      ],
      "nextCursor": "<opaque-string-or-null>"
    }
    ```
    - 각 요소는 기존 [`WatchLogHistoryDto`](../../apps/api/src/main/java/com/watchlog/api/dto/WatchLogHistoryDto.java)와 100% 동일한 스키마를 재사용한다.
  - **DB 인덱스 보강 (비파괴 추가 마이그레이션)**:
    - 기존 `V6` 인덱스를 유지한다. `(log_id, recorded_at DESC, id DESC)`, `(recorded_at DESC, id DESC)` 및 활성 기록의 `(user_id, id)` 인덱스는 후보로 둔다. 계정별 분포와 이력 건수가 다른 합성 DB에서 전체·상세 조회의 실행 계획과 쓰기 비용을 비교한다. 실행 계획상 추가 인덱스가 필요할 때만 구현 시점의 다음 미사용 Flyway 마이그레이션 번호를 선택해 추가하고, 구 API 이미지의 읽기·쓰기를 재검증한다(기존 인덱스로 충분하면 마이그레이션을 추가하지 않는다).

### 2. 클라이언트 상태 머신·체크포인트 분리·비파괴 병합·세션 가드

1. **기록 본문과 이력 복원의 완료 지점 분리**:
   - 기록 본문 동기화 커서(`lastSyncSince` / `lastSyncAt` / `pendingFullPull`)와 별개로, 로컬 설정/DB에 계정 귀속 이력 복원 체크포인트를 둔다:
     - `historyBackfillUserId`: 현재 이력 백필이 귀속된 `userId`
     - `historyBackfillStatus`는 시작 전 `pending`, 전체 페이지 수신 중 `in_progress`, 변경분 확인 중 `reconciling`, 확인한 전달 시점까지 복원된 `completed`로 구분한다.
     - `historyBackfillCursor`는 `historyBackfillUserId`에 귀속된 마지막 전체 페이지의 `nextCursor`다. `in_progress`의 첫 요청만 빈 커서로 시작한다. 상세·변경분 요청은 전체 커서를 갱신하지 않는다.
   - **페이지 저장**은 이력 행, 다음 커서, 진행 상태를 한 로컬 DB 트랜잭션에 기록한다. 계정 전체 요청에서 `nextCursor`가 `null`인 페이지를 저장할 때 `reconciling`으로 전환한다. 쓰기 실패 시 이전 커서부터 다시 요청한다. 상세 요청이나 재시도 응답이 이미 진행된 전체 커서를 되돌리지 않게 한다.
   - **재개**할 때 마지막 커밋의 계정(`historyBackfillUserId`)과 상태를 확인한다. 계정 A와 B의 전체 조회 범위가 둘 다 `all`이더라도 현재 활성 계정과 `historyBackfillUserId`가 다르면 A의 커서를 절대 재사용하지 않고 **B의 첫 페이지(빈 커서)**부터 시작한다(상세 조회 커서도 전체 복원 요청에 재사용하지 않는다). `reconciling`이면 변경분 대조부터 재개한다. 오프라인·타임아웃·앱 종료·`401`·`5xx`는 완료 사유가 될 수 없다. 서버가 커서를 거절하면 범위와 계정을 다시 확인한 뒤 기존 행을 유지한 채 해당 범위의 처음부터 다시 읽는다.
2. **비차단 첫 화면 + 상세 우선 처리 + 이후 교차 기기 갱신**:
   - **1단계 (`sync/pull`)**: 재설치·새 기기 연결·계정 전환 직후 기존대로 `sync/pull (since = null)`로 `logs`·`titles`를 먼저 복원해 홈·타임라인 첫 화면을 즉시 표시한다.
   - **2단계 (백그라운드 계정 전체 백필)**: `sync/pull` 성공 직후 백그라운드 코루틴/태스크에서 `GET /api/logs/history/page?limit=200&cursor=...`를 순차 실행한다.
   - **3단계 (기록 상세 우선 처리)**: 사용자가 특정 기록 상세 화면을 열면, 백필 완료 여부와 무관하게 ① 로컬 DB의 기존 이력을 먼저 렌더하고, ② 온라인이면 `GET /api/logs/history/page?logId={log.id}&limit=50`을 최우선 실행해 로컬에 `UPSERT`한 뒤 화면을 갱신한다. `nextCursor != null`이면 해당 기록의 나머지 페이지도 이어받거나 사용자가 전체를 바로 볼 수 있도록 순차 적재한다.
   - **4단계 · 복원 중 변경분 확인 (전송 비실행 · 기기별 본문 커서 조율)**. 첫 본문 동기화 이후부터 모든 정상 `sync/pull`에서 전달된 변경 기록의 ID를 계정별 `pendingHistoryRefreshLogIds`에 남긴다. `updatedAt`의 대소만으로 건너뛰지 않는다. 본문 커서를 전진시키기 전에 대상 ID를 영속화한다. 서버에서 이미 수락된 이 기기의 편집도 원본 이력 대조 대상으로 둔다.
   - Web 전체 동기화([`sync.ts`](../../apps/web/lib/sync.ts#L435-L469))와 네이티브 전체 동기화는 대기 중인 편집 전송(`POST /api/sync/push`)을 함께 실행하므로, **이력 복원(`in_progress` 및 `reconciling`) 자체는 전체 동기화를 호출하거나 전송을 시작하지 않는다.** 전체 이력의 마지막 페이지를 저장한 뒤 수행하는 변경분 확인은 **`push`를 제외한 읽기 전용 본문 `pull` 단계**만 사용하며, 서버 [`SyncDeliveryStore.java`](../../apps/api/src/main/java/com/watchlog/api/service/SyncDeliveryStore.java#L49-L60)의 기기별 단일 `issued_cursor`와 충돌하지 않도록 별도의 비조율 `/api/sync/pull`을 호출하거나 `serverTime`을 버리지 않고 **기존 본문 동기화와 동일한 직렬화 잠금 및 기기 본문 커서(`lastSyncAt` / `lastSyncSince`)를 공유**한다(진행 중인 본문 `pull`이 있으면 그 완료 시점을 함께 쓰고, `outbox`에 대기 중인 기록의 로컬 본문·편집 내용은 기존 `pending` 보호 규칙대로 덮어쓰지 않은 채 `pendingHistoryRefreshLogIds`만 기록한다).
   - [서버가 발급한 전달 시점](../product-contracts.md#sync)까지 변경된 활성 기록은 각각 첫 페이지부터 끝까지 다시 읽는다. 복원 중 이미 본문 쪽에서 소비한 변경도 포함한다. 삭제된 기록은 복원·표시 대상에서 빼고 진행 중인 해당 이력 응답을 폐기한다. 본문 동기화와 경합할 때 새로 추가된 작업은 이전 작업의 완료로 지우지 않는다.
   - **완료 판정**. 위 시점까지 필요한 모든 이력과 대조 결과를 저장한 뒤 같은 트랜잭션에서 `completed`로 전환한다. 이후 변경은 다음 전달 시점의 작업으로 이어간다. 상세 조회에서 본 ID가 하나 있어도 그 뒤의 과거 페이지까지 받았다는 보장은 없다. 해당 기록을 끝까지 읽었다는 연속 범위의 근거가 없으면 `nextCursor == null`까지 받는다.
3. **원본 `id` 기준 멱등 `UPSERT`, 비파괴 보존, 무부작용 불변식**:
   - 모든 클라이언트는 서버 원본 `id`로 중복을 확인하고 같은 계정·기록에 속한 같은 서버 이력만 갱신한다. 다른 계정·기록이나 로컬 전용 행과 ID가 충돌하면 덮어쓰지 않고 출처별로 분리한다.
   - **부분 페이지로 `DELETE FROM watch_log_history WHERE log_id = ?` 금지**: Android(`replaceAllForLog`)·Apple(`replaceHistoryForLog`)의 단건 덮어쓰기 대신 `id` 기준 비파괴 `UPSERT`를 기본으로 사용한다.
   - **로컬 이력 보존**. 서버 원본과 로컬 편집을 구분한다. [Android는 `local:`](../../apps/android-native/app/src/main/java/app/ottline/data/OttlineRepository.kt#L987), [Apple은 UUID](../../apps/apple-core/Sources/OttlineCore/Data/OttlineRepository.swift#L1084-L1104)를 로컬 이력에도 쓴다. 기기에서 만든 편집과 서버가 확정한 이력의 대응을 입증할 때만 중복 표시를 합친다. 값이 같아도 서로 다른 시점의 편집일 수 있다. 확인되지 않은 행과 미전송 변경은 보존한다.
   - **Windows 구버전 이관**. 새 버전은 [원격 반영](../../apps/windows-native/src/Ottline.Core/Local/OttlineDatabase.cs#L334-L354) 시 합성 행을 만들지 않는다. 구버전은 [직접 저장](../../apps/windows-native/src/Ottline.Core/Local/OttlineDatabase.cs#L532)과 [합성 저장](../../apps/windows-native/src/Ottline.Core/Local/OttlineDatabase.cs#L1516)에 모두 `hist:` 형식을 쓴다. 접두사, 빈 `outbox`, 서버 이력 한 건의 도착을 근거로 기존 행을 삭제하지 않는다. 출처가 불확실한 행은 보존하고 서버 원본 대조 건수와 구분한다.
   - **무부작용(Read-Only Restoration)**: 이력 복원기는 이력 행과 복원 진행 상태·변경분 대조 목록만 갱신한다(변경분 확인용 읽기 전용 본문 `pull`도 `outbox` 대기 기록의 로컬 본문·편집을 덮어쓰지 않는다). 미전송 편집(`outbox`)이 있는 상태에서 이력 복원만 실행하면 **`POST /api/sync/push`는 `0회`**이고, `outbox` 대기열·순서·페이로드와 로컬 `logs`의 미전송 편집 내용·로컬 이력은 그대로 유지되어야 한다.
   - **정렬**은 서버 원문과 마이크로초 정밀도를 보존한다. UTC 시각 내림차순, 동시각은 서버 UUID 바이트 순서의 내림차순이다. 밀리초로 자르거나 소수점 자릿수가 다른 시각 원문을 그대로 문자열 비교하지 않는다.
4. **세션 세대(`sessionGeneration`) 가드 — 기기 해제·계정 전환·초기화·계정 삭제 시 지연 응답 차단**:
   - 모든 이력 HTTP 요청 시작 전에 현재 `(userId, deviceId, sessionGeneration)` 스냅샷을 캡처한다.
   - 응답 도착 후 로컬 DB 쓰기·커서 갱신·UI 반영 직전에 현재 활성 세션과 캡처 스냅샷이 여전히 일치하는지 확인한다. 도중에 **기기 해제(`401`), 다른 계정으로 전환/페어링, `이 기기 초기화`, `서버 데이터 전체 삭제`(`2xx`)**가 한 번이라도 발생해 `sessionGeneration`이나 `(userId, deviceId)`가 바뀌었으면 응답을 즉시 폐기한다.
   - `401 Unauthorized` 응답 시 백필을 즉시 중단(완료 처리 금지, 로컬 DB·`outbox` 삭제 금지)하고 기존 `#234`의 해제 기기 재연결 흐름으로 넘긴다.
   - 계정 전환 시 이전 작업을 취소하고 `sessionGeneration`을 증가시킨다. 이전 계정의 로컬 편집·이력·전송 대기열과 진행 상태를 새 계정에서 읽거나 전송하지 못하도록 분리한다. 이전 계정의 미전송 자료는 보존하고 같은 계정이 다시 연결된 뒤에만 이어간다. 계정별 분리가 불가능한 저장소에서는 기존 복구 절차에 따라 미전송 편집을 해결할 때까지 전환을 보류한다. 전환만으로 기존 계정의 저장소를 비우지 않는다.
   - 사용자가 명시한 기기 초기화와 성공한 서버 계정 삭제는 [기존 복구 기준](native-reinstall-and-device-recovery-2026-12-05.md)에 따라 대상 범위의 이력과 진행 상태도 지운다. 세션 검사와 쓰기 사이에 초기화가 끼어들지 않도록 같은 저장소에서 직렬화한다. 이미 교체된 세션의 늦은 `401`로 새 연결을 해제하지 않는다.

#### 본부 검토에서 추가한 회귀 조건

| 합성 사례 | 기대 결과 |
| --- | --- |
| 201건 중 첫 200건을 저장한 뒤 다른 기기가 최신 이력 한 건을 추가한다. 마지막 페이지 전에 본문 동기화가 그 변경을 먼저 받아도 같은 조건으로 확인한다. | 마지막 페이지까지 201건만 받은 상태는 미완료다. 앱을 종료하고 재실행해도 해당 기록을 다시 대조해 원본 202건이 한 번씩 남는다. |
| 상세 화면에서 51건 중 최근 50건만 받은 뒤 최신 이력 한 건을 추가한다. | 이미 받은 ID가 보이더라도 맨 뒤 한 건을 생략하지 않는다. 최종 52건의 ID와 값을 대조한다. |
| 같은 밀리초 안에서 1마이크로초 차이가 나는 두 이력에 시각 순서와 반대인 UUID를 쓴다. | 서버와 오프라인 조회의 순서가 일치한다. 동일 마이크로초에서만 UUID를 비교한다. |
| Windows 기존 DB에 직접 편집과 합성 행이 같이 있고 전송 대기열은 비어 있다. | 서버 첫 페이지 수신·재시도 후에도 원본과 대응이 입증되지 않은 기존 편집은 남아 있다. |
| A 계정에 미전송 편집이 있을 때 B로 전환하고 A의 이력 응답과 `401`이 뒤늦게 도착한다. | B의 화면·커서·연결은 그대로다. A로 돌아오면 A의 편집과 전송 대기열이 보존돼 있다. |
| 계정 A의 전체 조회(`all`) 첫 페이지를 저장해 다음 커서가 남은 상태에서, 그 커서 시각보다 최신 이력이 있는 계정 B로 전환한다. | 클라이언트는 A의 `all` 커서를 재사용하지 않고 B의 첫 페이지(빈 커서)부터 시작해 B의 최신 이력까지 빠짐없이 복원한다(교차 계정 커서가 서버에 전달되더라도 `400`으로 거절돼 최신 이력 누락 완료가 발생하지 않는다). |
| 미전송 편집(`outbox` 대기 항목과 수정된 로컬 본문·로컬 이력)이 있는 상태에서 이력 복원(`in_progress` → `reconciling` 변경분 확인 → `completed`)만 실행한다. | `POST /api/sync/push`는 `0회`이고 `outbox` 대기열과 로컬 미전송 편집 내용·상태는 그대로 유지되며, 기기별 본문 커서(`issued_cursor`) 불일치나 불필요한 전체 재조회가 발생하지 않는다. |

### 3. 검토한 대안과 결정 근거

| 대안 | 장점 | 한계 / 위험 | 판정 |
| --- | --- | --- | --- |
| **대안 A: 기존 `GET /api/sync/pull` 응답에 `history[]` 배열 추가** | 한 번의 요청으로 기록·이력 수신 | ① 기록이 많은 계정의 초기 `sync/pull` 페이로드 급증으로 첫 화면 표시 지연·타임아웃 위험, ② 구 설치판(`2.0.5.0` 등)과의 페이로드 부담·V33 전달 메타데이터 복잡도 증가, ③ 기록 본문과 이력의 재개 커서를 분리하기 어려움 | **미채택** |
| **대안 B: 기록 상세를 처음 열 때만 `GET /api/logs/{id}/history` 호출 (온디맨드 단독)** | 초기 네트워크 비용 최소 | ① 재설치 후 열어 보지 않은 기록을 오프라인에서 열면 이력이 0건, ② 기본 50건·상한 200건 제한으로 201건 이상 영구 누락, ③ 전체 복원 완료 시점을 정의할 수 없음 | **미채택** |
| **대안 C: 기존 `sync/pull` 유지 + `GET /api/logs/history/page` 별도 페이지 백필 + 상세 `logId=` 우선 처리 (채택)** | ① 구 설치판 100% 무영향, ② `sync/pull` 직후 첫 화면 비차단, ③ `limit=200` 페이지네이션으로 대용량 계정 전송량 제어 및 `0/1/50/51/200/201`건·동일 시각 무손실 복원, ④ 본문·이력 완료 커서 분리로 오프라인/중단 시 안전 재개, ⑤ 열어 본 기록은 즉시 우선 표시 | API 신규 읽기 엔드포인트 1개 및 클라이언트 백필 상태 관리 필요(단, 기존 `WatchLogHistoryDto`·`WatchLogCursor` 패턴 재사용으로 구현 복잡도 낮음) | **채택** |

### 4. 상세 화면 미완료·오프라인·재시도 확정 한·영 문구 ([DESIGN.md](../../DESIGN.md) 해요체 · `sentence case`)

해당 기록의 이력을 모두 받았다면 다른 기록을 복원하는 동안에도 기존 상세 화면을 유지한다. 해당 기록의 수신이 끝나지 않았거나 변경분이 남아 있다면 아래 안내를 표시한다. 서버에서 마지막 페이지까지 확인하기 전에 빈 목록을 이력 없음으로 표시하지 않는다.

| 상태 | 한국어 (`ko`, 해요체) | 영어 (`en`, `sentence case`) | 노출 조건 |
| --- | --- | --- | --- |
| 백필/상세 이력 불러오는 중 | `수정 이력을 불러오고 있어요.` | `Loading edit history.` | 해당 기록의 서버 이력 우선 조회 진행 중 |
| 오프라인·중단으로 전체 복원 미완료 | `오프라인이라 이전 수정 이력을 아직 다 불러오지 못했어요. 연결되면 자동으로 이어서 가져와요.` | `You’re offline, so older edit history hasn’t finished loading yet. It will resume automatically when you’re back online.` | 해당 기록의 전체 이력이나 변경분을 아직 다 받지 못했고 오프라인인 경우. 로컬 이력이 비어 있어도 같은 안내를 표시한다. |
| 일시 오류 + 다음 행동 | `수정 이력을 불러오지 못했어요. 연결을 확인하고 다시 시도해 주세요.` | `Couldn’t load edit history. Check your connection and try again.` | 온라인 오류(`5xx`/타임아웃) 시 표시 (`다시 시도` / `Try again` 버튼 함께 제공) |
| 재시도 버튼 | `다시 시도` | `Try again` | 오류 안내 하단/인라인 액션 |

### 5. 설치형 PWA 오프라인 열람 경로 (열린 화면 vs 완전 종료 후 재실행)

현행 서비스 워커([`sw.js`](../../apps/web/public/sw.js#L70-L93))는 `CacheStorage`에 공개 정적 자산만 프리캐시하고 Next.js 동적 HTML·RSC 응답을 저장하지 않으며, 오프라인 문서 탐색(`mode === "navigate"`) 시 `/account`만 정적 오프라인 번들([`OfflineAccount.tsx`](../../apps/web/components/OfflineAccount.tsx) · [`build-offline-account.mjs`](../../apps/web/scripts/build-offline-account.mjs))로 분기하고 한·영 시작 주소(`/`, `/en`)나 작품 상세 주소(`/title/{titleId}`, `/en/title/{titleId}`)에는 일반 오프라인 안내(`/offline/ko.html`, `/offline/en.html`)를 반환한다. 따라서 Web/PWA의 오프라인 이력 열람은 아래 두 경로를 구분해 구현·검증한다.

| 시나리오 | 진입 경로 | 동작 및 기대 결과 |
| --- | --- | --- |
| **① 열린 화면에서 네트워크가 끊긴 경우 (Warm session)** | 이미 열려 있는 작품 상세 화면(`/title/{titleId}`, `/en/title/{titleId}`)에서 오프라인 전환·재조회하거나, 열린 홈·타임라인 화면에서 오프라인 전환 후 로컬 기록을 선택 | 마운트된 앱이 현재 계정의 `IndexedDB`(`listLogsByTitleLocal` · `listHistoryLocal`, `requireLogCacheOwner`)에서 기록 본문과 저장된 수정 이력(`recordedAt DESC, id DESC`)을 즉시 표시한다. 열린 홈·타임라인에서 상세로 이동할 때도 Next.js RSC 요청 실패로 막히지 않고 로컬 `IndexedDB` 기록·이력 열람으로 이어진다. 해당 기록의 이력 복원이 완료됐으면 미완료 경고를 띄우지 않고, 미완료 상태일 때만 위 4절의 한·영 오프라인 미완료 안내를 표시한다. |
| **② 앱을 완전히 닫고 오프라인에서 다시 여는 경우 (Cold launch / `navigate`)** | **(a) 앱 시작·오프라인 화면 재실행**(`/`, `/ko`, `/en` 또는 `/account`, `/en/account`)에서 로컬 기록 목록을 펼쳐 작품 선택, 또는 **(b) 한·영 작품 상세 주소 직접 진입**(`/title/{titleId}`, `/ko/title/{titleId}`, `/en/title/{titleId}`) | 기존 [`OfflineAccount.tsx`](../../apps/web/components/OfflineAccount.tsx)·[`service-worker-cache.test.mjs`](../../apps/web/lib/service-worker-cache.test.mjs)의 캐시 격리 원칙(`CacheStorage`에는 개인 데이터·Next RSC 없이 고정 공개 정적 HTML/JS/CSS만 프리캐시, 모든 기록·이력은 `IndexedDB`에서만 조회)을 그대로 유지한다. `sw.js`가 시작 주소와 한·영 작품 상세 주소의 오프라인(및 연결 지연 타임아웃) `navigate`에 언어별 정적 오프라인 기록·이력 열람 문서를 반환하고, 정적 번들이 현재 계정 소유권을 확인한 뒤 `IndexedDB`의 기록 목록 또는 해당 `titleId`의 기록 본문과 복원된 수정 이력(`recordedAt DESC, id DESC`)을 읽기 전용으로 표시한다. |

- **콜드 오프라인 재실행의 상태별 기대 결과**:
  1. **복원 완료된 기록**: 로컬 기록 본문과 `IndexedDB`에 저장된 전체 수정 이력이 서버 원본과 동일한 마이크로초 UTC 시각·UUID 내림차순으로 모두 표시되며 미완료 경고가 노출되지 않는다.
  2. **복원 미완료 기록(백필 도중 앱 종료 후 오프라인 재실행)**: 이미 저장된 로컬 이력이 있으면 먼저 보여 주되 4절의 한·영 오프라인 미완료 안내를 함께 표시한다(로컬 이력이 0건이어도 `"수정 이력이 없어요"`로 오표시하지 않는다).
  3. **로컬 미존재 `titleId` 또는 계정 소유권 불일치**: 타 계정 데이터를 노출하지 않고, 이 기기에 저장된 해당 기록을 찾지 못했다는 한·영 안내와 로컬 기록 목록·`다시 열기` 이동 동선을 제공한다.
  4. **오프라인 무부작용 및 온라인 복귀**: 오프라인 정적 문서에서는 분석 이벤트나 동기화 요청을 보내지 않으며, 온라인 복귀 후 `다시 열기`를 실행하면 해당 경로의 정식 Next.js 화면으로 전환된다.

## 플랫폼별 반영

| 대상 | 변경과 소스 경로 | 검증 조건 | 상태와 근거 |
| --- | --- | --- | --- |
| API | ① [`LogController.java`](../../apps/api/src/main/java/com/watchlog/api/web/LogController.java): `GET /api/logs/history/page?logId=&limit=&cursor=` 추가(`requireActiveDevice`, `Cache-Control: private, no-store`), ② [`WatchLogHistoryService.java`](../../apps/api/src/main/java/com/watchlog/api/service/WatchLogHistoryService.java) · [`WatchLogHistoryRepository.java`](../../apps/api/src/main/java/com/watchlog/api/repo/WatchLogHistoryRepository.java) · 신규 `WatchLogHistoryCursor` · `WatchLogHistoryPageDto`: `logId` 선택 필터, `limit` `1..200`(기본 `50`), `(recorded_at DESC, id DESC)` 키셋 페이징, 잘못된/계정·범위 불일치 커서 `400`, ③ 실행 계획상 필요한 경우 구현 시점의 다음 미사용 Flyway 번호로 인덱스 추가(`V6` 기존 열 유지) | `./gradlew test` (실제 PostgreSQL 포함): ① `0/1/50/51/200/201`건 및 동일 마이크로초 시각 스냅샷 페이지네이션 누락·중복 `0건`, ② `logId` 유/무 범위 및 `userId` 일치·교차 계정 `all` 커서 `400`, ③ 미인증·해제 기기·삭제 계정 `401`, 타인/삭제 기록 `logId` 빈 페이지 `200`, ④ 기존 `GET /api/sync/pull` 및 `GET /api/logs/{id}/history` 회귀 통과 | 대기 ([#280](https://github.com/chawon/ott/issues/280)) |
| Web/PWA | ① API 호출 유틸 및 [`sync.ts`](../../apps/web/lib/sync.ts) · [`localStore.ts`](../../apps/web/lib/localStore.ts): `historyBackfill*` 체크포인트 분리(계정 소유권 `requireLogCacheOwner` + `sessionGeneration` 가드 + 계정 전환 시 `all` 커서 폐기), `sync/pull` 후 비차단 `GET /api/logs/history/page?limit=200` 백필, `push`를 시작하지 않고 기기별 본문 커서와 조율되는 읽기 전용 변경분 확인(`reconciling`), `upsertHistoryLocal` 멱등 병합, `listHistoryLocal`의 마이크로초를 보존하는 UTC 시각·UUID 내림차순 정렬 및 상한 제거, ② [`title/[id]/page.tsx`](../../apps/web/app/[locale]/title/[id]/page.tsx#L439-L450): 상세 진입 시 `logId=` 우선 페이지 조회·열린 화면 오프라인 전환(Warm) 열람·미완료/오프라인/재시도 안내 반영, ③ [`sw.js`](../../apps/web/public/sw.js#L70-L93) · [`build-offline-account.mjs`](../../apps/web/scripts/build-offline-account.mjs): `CacheStorage` 공개 정적 자산 격리를 유지한 채 앱 완전 종료 후 오프라인 재실행(Cold — 시작 화면·한/영 작품 상세 주소) 시 `IndexedDB` 기록·수정 이력 읽기 전용 열람 지원 | Web 테스트(`sync.test.mjs`, `service-worker-cache.test.mjs`, 설치형 PWA 브라우저 검증 등): `0/1/50/51/200/201`건·동일 시각·페이지 도중 오프라인/재시작/응답 유실·A→B 전환 시 B 첫 페이지 시작 및 지연 응답 차단·미전송 편집 상태에서 이력 복원 단독 실행 시 `push` 0회 및 대기열/편집 보존·열린 화면 오프라인 전환(Warm)과 앱 완전 종료 후 한/영 시작·작품 상세 주소 콜드 오프라인 재실행(Cold) 구분 확인 | 대기 ([#280](https://github.com/chawon/ott/issues/280)) |
| Android | ① [`OttlineApiClient.kt`](../../apps/android-native/app/src/main/java/app/ottline/data/remote/OttlineApiClient.kt) `getLogHistoryPage(logId, limit, cursor)` 추가, ② [`OttlineDatabase.kt`](../../apps/android-native/app/src/main/java/app/ottline/data/local/OttlineDatabase.kt#L384-L416) `WatchLogHistoryDao`: 마이크로초를 보존하는 UTC 시각·UUID 내림차순 정렬 및 비파괴 `upsertAll`(부분 페이지 `deleteByLogId` 제거), ③ [`OttlineRepository.kt`](../../apps/android-native/app/src/main/java/app/ottline/data/OttlineRepository.kt#L1740-L1845): 분리된 `historyBackfill*` 체크포인트·백그라운드 전체 백필·상세 우선 조회·`push` 비실행 변경분 조율·`sessionGeneration` 가드·임시 로컬 이력(`local:`) 안전 정리 | `./gradlew testDebugUnitTest` (`0/1/50/51/200/201`건·동일 시각·중단/재시작/응답 유실·A→B 전환 시 B 첫 페이지 시작 및 해제/삭제 차단·미전송 `outbox` 상태에서 `push` 0회 및 기존 로컬 이력 보존) + **서명 Play 설치판 재설치·Block Store 새 기기 검증([#236](https://github.com/chawon/ott/issues/236) 연계)** | 대기 ([#280](https://github.com/chawon/ott/issues/280) · [#236](https://github.com/chawon/ott/issues/236)) |
| iPhone | `apple-core` 공통 반영: ① [`OttlineApiClient.swift`](../../apps/apple-core/Sources/OttlineCore/Data/Remote/OttlineApiClient.swift#L319-L322) `getLogHistoryPage(logId:limit:cursor:)` 추가, ② [`OttlineDatabase.swift`](../../apps/apple-core/Sources/OttlineCore/Data/Local/OttlineDatabase.swift#L662-L725): 마이크로초를 보존하는 UTC 시각·UUID 내림차순 정렬 및 `id` 기준 비파괴 `upsertHistory`(부분 페이지 전체 삭제 제거), ③ [`OttlineRepository.swift`](../../apps/apple-core/Sources/OttlineCore/Data/OttlineRepository.swift) · [`TitleDetailScreen.swift`](../../apps/apple-core/Sources/OttlineCore/UI/Components/TitleDetailScreen.swift#L593-L606): `historyBackfill*` 체크포인트·백그라운드 백필·상세 우선 조회·`push` 비실행 변경분 조율·`sessionGeneration` 가드(요청 중 계정 전환/해제/삭제 시 폐기) 및 한·영 미완료 안내 | `OttlineCoreTests` 단위·동기화 회귀 테스트(`0/1/50/51/200/201`건·동일 시각·중단/재시작/응답 유실·A→B 첫 페이지 재시작·미전송 `outbox` `push` 0회 보존·세션 전환 차단) + **서명 App Store 설치판 재설치·iCloud 새 기기 검증([#237](https://github.com/chawon/ott/issues/237) 연계)** | 대기 ([#280](https://github.com/chawon/ott/issues/280) · [#237](https://github.com/chawon/ott/issues/237)) |
| iPad | iPhone과 동일(`apple-core` 공유) | iPad 서명 설치판 재설치·iCloud 새 기기 이력 복원 검증([#237](https://github.com/chawon/ott/issues/237) 연계) | 대기 ([#280](https://github.com/chawon/ott/issues/280) · [#237](https://github.com/chawon/ott/issues/237)) |
| Windows | ① [`OttlineApiClient.cs`](../../apps/windows-native/src/Ottline.Core/Remote/OttlineApiClient.cs) `GetLogHistoryPageAsync(logId, limit, cursor)` 추가, ② [`OttlineDatabase.cs`](../../apps/windows-native/src/Ottline.Core/Local/OttlineDatabase.cs#L114-L135): `log_history`에 `season_poster_url`·`season_year` 추가 마이그레이션, [`ApplyPulledLog`](../../apps/windows-native/src/Ottline.Core/Local/OttlineDatabase.cs#L334-L354) 원격 pull 시 합성 `hist:...` 생성 중단, `id` 기준 멱등 `UPSERT`, [`GetHistoryForTitle`](../../apps/windows-native/src/Ottline.Core/Local/OttlineDatabase.cs#L664-L674) 정렬을 마이크로초를 보존하는 UTC 시각·UUID 내림차순으로 변경, ③ [`OttlineRepository.cs`](../../apps/windows-native/src/Ottline.Core/Data/OttlineRepository.cs#L1774) · [`MainViewModel.cs`](../../apps/windows-native/src/Ottline.App/ViewModels/MainViewModel.cs#L2530-L2540): `historyBackfill*` 체크포인트·백그라운드 백필·상세 열기 시 `logId=` 우선 조회·`push` 비실행 변경분 조율·`sessionGeneration` 가드·오프라인 미완료 안내 | `dotnet test` (`0/1/50/51/200/201`건·동일 시각·중단/재시작/응답 유실·합성 행 중복 `0건`·A→B 첫 페이지 재시작·미전송 `outbox` `push` 0회 및 기존 로컬 이력 보존·세션 전환 차단) + **서명 Microsoft Store MSIX 같은 PC 재설치 실기기 대조([#238](https://github.com/chawon/ott/issues/238) 연계)** | 대기 ([#280](https://github.com/chawon/ott/issues/280) · [#238](https://github.com/chawon/ott/issues/238)) |
| macOS | `apple-core` 공통 반영 및 상세 화면 이력 로딩·오프라인 안내 공유 | macOS XCTest + **서명 Mac App Store 설치판 재설치·iCloud 새 Mac 검증([#237](https://github.com/chawon/ott/issues/237) 연계)** | 대기 ([#280](https://github.com/chawon/ott/issues/280) · [#237](https://github.com/chawon/ott/issues/237)) |
| 확장 프로그램 (Chrome·Edge·Whale) | 영향 없음 (로컬 기록·이력 저장소 없음) | 해당 없음 | 명시적 미지원 |
| 토스 인앱 | 영향 없음 (별도 번들 유지, 오프라인 이력 복원 미제공) | 해당 없음 | 명시적 미지원 |
| ChatGPT 앱 (미운영·읽기 전용 범위 확인) | 영향 없음 (`timeline.list_recent_logs` 최신 기록 조회 전용) | 해당 없음 | 명시적 미지원 |

## 출시와 복구

- **선행 변경과 적용 순서**
  1. **선행 완료**: API 기록별 이력 권한 경계([PR #292](https://github.com/chawon/ott/pull/292) · `146aab6` 운영 배포 완료).
  2. **1단계 — API 배포 및 실제 운영 확인**: `GET /api/logs/history/page`와 (실행 계획상 필요한 경우) 구현 시점의 다음 미사용 번호로 추가한 인덱스 마이그레이션을 `main` 전체 SHA로 운영 배포하고, 격리된 합성 계정에서 `0/1/50/51/200/201`건·동일 시각·`401` 해제 기기·타인/삭제 `logId` 빈 응답·잘못된/타 계정 커서 `400` 및 기존 `/api/sync/pull`·`/api/logs/{id}/history` 무회귀를 확인한다.
  3. **2단계 — Web/PWA 배포**: API 운영 검증을 마친 같은 `main` 전체 SHA로 Web/PWA를 배포하고, 새 브라우저 페어링·미전송 편집 보존(`push` 0회)·열린 화면 및 설치형 PWA 완전 종료 후 콜드 오프라인 열람(한·영 시작 화면·작품 상세 주소)·계정 전환 시 첫 페이지 시작과 지연 응답 차단을 확인한다.
  4. **3단계 — Windows · Android · Apple 네이티브 순차 출시 및 서명 설치판 실기기 확인**:
     - API 배포 완료 후 세 네이티브 팀이 병렬로 구현·CI 검증한다(특히 Windows는 현재 서버 이력 조회 자체가 없으므로 최우선 적용).
     - 각 스토어 서명 설치판에서 합성 계정 다중 수정 → 빈 DB 재설치(및 새 기기 연결) → 원본 이력 개수·`id`·순서·시각·값 1:1 대조 결과를 [Windows #238](https://github.com/chawon/ott/issues/238), [Android #236](https://github.com/chawon/ott/issues/236), [Apple #237](https://github.com/chawon/ott/issues/237)에 각각 기록해 전체 복원을 종결한다.
- **배포 SHA·스토어 버전·실행 및 검증 링크 (구현 후 갱신)**
  - API 운영 배포 SHA (`GET /api/logs/history/page`, 인덱스 추가 시 실제 마이그레이션 번호): 미반영
  - Web/PWA 운영 배포 SHA: 미반영
  - Windows Microsoft Store 서명 설치판 검증 (`#238` 연계): 미반영
  - Android Google Play 서명 설치판 검증 (`#236` 연계): 미반영
  - Apple App Store (iPhone·iPad·macOS) 서명 설치판 검증 (`#237` 연계): 미반영
- **기존 데이터 보존, 되돌리는 조건과 방법, 남은 확인**
  - **데이터 보존**: 읽기 전용 신규 엔드포인트와 검증된 추가 인덱스만 도입하며 기존 `watch_logs`·`watch_log_history` 행을 변경하지 않는다. 구 설치판은 계속 기존 `sync/pull`과 `/api/logs/{id}/history`를 문제없이 사용한다.
  - **되돌리는 조건과 방법**: API 배포 직후 대용량 계정 조회 지연·오류가 확인되면 Web/클라이언트 백필을 중단하고 API를 검증된 직전 `main` SHA로 재배포한다(구 API와 호환을 확인한 추가 인덱스는 유지한다). 특정 클라이언트에서 백필 오류나 중복 표시가 발생하면 해당 클라이언트의 백그라운드 백필 트리거만 비활성화한 패치로 안전하게 되돌릴 수 있으며 기존 기록·로컬 이력·`outbox`는 보존된다.

### 12월 26일 계정 연결과 재시도 검증

[계정 병합 이력 보존 #358](https://github.com/chawon/ott/issues/358)과 [Web 중복 방지 #360](https://github.com/chawon/ott/issues/360)을 먼저 반영했다. 재설치 후 전체 이력을 가져오는 [#280](https://github.com/chawon/ott/issues/280)은 별도 작업이다. 이번 배포로 과거에 삭제된 이력이 복구되지는 않는다.

[API #361](https://github.com/chawon/ott/pull/361)과 [Web #362](https://github.com/chawon/ott/pull/362)를 병합한 [`3afdfe4f9ded753f05c23c07b91c2bf5ef1ebf47`](https://github.com/chawon/ott/commit/3afdfe4f9ded753f05c23c07b91c2bf5ef1ebf47)에서 [API CI](https://github.com/chawon/ott/actions/runs/51900683988)와 [Web CI](https://github.com/chawon/ott/actions/runs/51900667491)를 통과했다. [API 운영 배포](https://github.com/chawon/ott/actions/runs/51901425043) 후 준비 상태와 버전, 기록·이력·동기화의 인증 처리를 확인하고 같은 커밋으로 [Web을 배포](https://github.com/chawon/ott/actions/runs/51901758447)했다. 운영 계정에 테스트 기록을 쓰지 않았다.

| 검증 환경 | 확인 결과 |
| --- | --- |
| 배포 전후 운영 Pod에서 각각 가져온 API 실행 파일과 격리 PostgreSQL 16 | 같은 작품을 양쪽에서 세 번씩 저장했다. 원본 최신·대상 최신·동률 모두 기존 버전에서 이력 3개만 남았고 새 버전에서 기존 이력 6개의 ID·시각·값을 모두 보존했다. 병합 실패 시 두 계정이 그대로 남았다. |
| 운영 Web에서 제공하는 화면과 격리 API, Chromium 한·영 390px | 오프라인에서 메모를 수정하고 코드로 연결했다. 서버가 편집을 수락한 직후 응답을 끊고 브라우저를 재실행했다. 재전송 후 같은 작품 1건, 별도 도서 1건, 이력 7건과 미전송 0건을 확인했다. 메모 수정 전 평점 4.5와 3을 각각 유지했다. |
| 공개 사이트와 운영 클러스터 | 한·영 내 공간과 타임라인이 열렸다. 두 이미지 태그와 `APP_VERSION`을 대조하고 Pod 준비 상태 및 Argo CD 동기화를 확인했다. |

서버에 이력 210건이 남은 합성 계정에서 기존 상세 API는 최대 200건을 반환했다. [기존 연결 계약](../product-contracts.md)에 따라 연결 요청 자체가 두 번 성공하면 일반 기기도 두 개 발급된다. 같은 편집의 재전송으로 기록이나 이력이 늘어나지는 않는다.

## 출시 후 개선 판단

- **확인 구간과 집계 한계**
  - API·Web 배포 및 4대 네이티브 스토어 공개 후 **28일(KST)** 동안 운영자·QA 계정을 제외한 [`/admin/feedback`](../product-contracts.md#feedback)(내 문의함)의 “재설치 후 수정 이력 누락/중복” 문의 추이와 API `/api/logs/history/page` 응답 지연·오류율(HTTP `5xx`·`400`·`401` 추이, 개인 기록 내용·식별자 로그 제외)을 점검한다.
- **유지·추가 개선·되돌림 조건과 다음 검토 시점**
  - **유지 조건**: 서명 설치판 실기기 재설치 대조(`#238` · `#236` · `#237`) 통과, 재설치 후 이력 누락/중복 문의 `0건`, `/api/logs/history/page` 안정 지연 유지.
  - **추가 개선 검토 조건**: 초다건 계정(수천 건 이상 이력)에서 초기 백필 네트워크 요청 수 절감이나 `since` 기반 서버 증분 이력 조회 필요성이 실측으로 확인될 때 별도 후속 최적화안으로 검토한다.
  - **다음 검토 시점**: API·Web 및 4대 네이티브 서명 설치판 실기기 검증 완료 후 28일 차 주간 점검.
