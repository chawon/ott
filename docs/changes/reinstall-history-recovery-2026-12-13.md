# 재설치·기기 변경 후 기록 수정 이력 복원 계약 보완

> 연결: [기획 이슈 #280](https://github.com/chawon/ott/issues/280) · [12월 12일 본부 검토](https://github.com/chawon/ott/issues/280#issuecomment-7650615532) · [선행 API 권한 반영 PR #292](https://github.com/chawon/ott/pull/292) (`146aab6` 운영 배포 완료) · [기기 복구 기준 #234](native-reinstall-and-device-recovery-2026-12-05.md)
>
> 기획 검토 기준은 `main` [`f54d3cb`](https://github.com/chawon/ott/commit/f54d3cb)이다.

## 사용자 문제와 완료 조건

- **현재 동작 (`main` `f54d3cb` 기준)**
  1. **재설치·새 기기 복구 후 서버 수정 이력 누락**:
     - 네이티브 재설치·기기 변경 복구 기준([`native-reinstall-and-device-recovery-2026-12-05.md`](native-reinstall-and-device-recovery-2026-12-05.md#L31-L36))과 Windows 실기기 검증([#238](https://github.com/chawon/ott/issues/238#issuecomment-7551106887))은 서버에 전송된 기록과 수정 이력의 복원을 요구한다.
     - 그러나 현재 전체 동기화 응답([`SyncPullChanges.java`](../../apps/api/src/main/java/com/watchlog/api/dto/SyncPullChanges.java#L5-L8))은 최신 상태의 `logs`와 `titles`만 전달하고 `watch_log_history`를 포함하지 않는다.
     - Windows Store `2.0.5.0`의 같은 PC 재설치에서 계정과 최신 기록은 돌아왔지만, 빈 로컬 DB에는 과거 수정 이력이 복원되지 않았다. Windows([`OttlineRepository.cs`](../../apps/windows-native/src/Ottline.Core/Data/OttlineRepository.cs#L1774-L1775))는 서버 이력 API를 호출하지 않고 로컬 `log_history`만 조회하며, [`ApplyPulledLog`](../../apps/windows-native/src/Ottline.Core/Local/OttlineDatabase.cs#L334-L354)가 최신 상태 1건만 임의 ID(`hist:...`)와 현재 시각으로 합성 저장해 원본 이력 ID·시각·과거 스냅샷이 모두 유실된다.
  2. **기록별 단건 조회의 상한(50/200건)·오프라인 공백·파괴적 덮어쓰기**:
     - API `GET /api/logs/{id}/history?limit=`([`LogController.java`](../../apps/api/src/main/java/com/watchlog/api/web/LogController.java#L106-L117), [`WatchLogHistoryService.java`](../../apps/api/src/main/java/com/watchlog/api/service/WatchLogHistoryService.java#L44-L47))는 PR `#292`로 활성 기기·타임라인 소유권 검증이 적용됐으나, 페이지 커서가 없는 단일 배열이며 기본값 `50`건·상한 `200`건으로 잘린다(`51`건·`201`건 이상 전체 조회 불가).
     - Web([`title/[id]/page.tsx`](../../apps/web/app/[locale]/title/[id]/page.tsx#L439-L450)), Android([`OttlineRepository.kt`](../../apps/android-native/app/src/main/java/app/ottline/data/OttlineRepository.kt#L1755-L1840)), Apple([`TitleDetailScreen.swift`](../../apps/apple-core/Sources/OttlineCore/UI/Components/TitleDetailScreen.swift#L593-L606))은 사용자가 상세 화면을 직접 열 때만 기본 `50`건을 불러온다. 따라서 재설치·새 기기 연결 직후 열어 보지 않은 기록을 오프라인에서 보면 수정 이력이 비어 있고, Android(`replaceAllForLog`)와 Apple(`replaceHistoryForLog`)은 `50`건 응답으로 로컬 이력을 통째로 덮어써 `51`건 이후 이력이 유실될 수 있으며, Apple 상세 조회에는 요청 중 계정 전환·기기 해제·계정 삭제 시 지연 응답을 버리는 세션 가드가 빠져 있다.
- **변경 후 기대 동작 및 복원 범위**
  1. **복원 대상 범위**: 같은 기기 재설치(`device_local` 무조작 복원), 클라우드·코드 확인 후 새 기기 연결(`account_cloud` / `POST /api/auth/pair`), Web/PWA 새 브라우저 연결·저장소 초기화 후 재연결에서 **서버에 성공적으로 저장·동기화된 활성 기록(`deleted_at is null`)의 전체 원본 수정 이력 스냅샷**을 복원한다. 각 기록의 기존 `logId`와 각 이력 스냅샷의 서버 원본 `id`, `recordedAt`, 전체 필드값(`status`, `rating`, `note`, `spoiler`, `ott`, `seasonNumber`, `episodeNumber`, `seasonPosterUrl`, `seasonYear`, `origin`, `watchedAt`, `place`, `occasion`)을 원형 그대로 보존한다. (성공한 `sync/push` 이전의 기기 전용 미전송 편집은 서버에 없으므로 복원 범위에서 제외한다.)
  2. **기존 동기화 호환 + 별도 페이지 이어받기 + 상세 우선 처리**:
     - 기존 설치판의 `GET /api/sync/pull` 및 `GET /api/logs/{id}/history?limit=` 계약은 그대로 유지한다.
     - 서버에 활성 기기·타임라인 소유권이 적용된 커서 페이지네이션 엔드포인트 **`GET /api/logs/history/page?logId=&limit=&cursor=`**를 신설한다.
     - 새 클라이언트는 `sync/pull` 완료로 **홈·타임라인 첫 화면을 즉시 연 뒤**, 백그라운드에서 계정 전체 이력(`logId` 생략)을 페이지 단위로 이어받는다. 백필 완료 전에 사용자가 특정 기록 상세를 열면 해당 기록(`logId=<id>`)의 이력을 최우선으로 페이지 조회해 즉시 표시·저장한다.
  3. **완료 지점 분리·멱등 재수신·비파괴 보존·세션 가드**:
     - 기록 본문 동기화 커서(`lastSyncSince` / `lastSyncAt`)와 이력 복원 진행 지점(`historyBackfillStatus`, `historyBackfillCursor`, `historyBackfillUserId`)을 분리한다. `nextCursor == null` 응답을 로컬 DB에 커밋하기 전에는 오프라인·중단·오류 상태에서 절대 완료 처리하지 않는다.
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
  - **후속 실행 및 실기기 확인**: 본부 검토·승인 후 **API 담당**(페이지네이션 엔드포인트·인덱스) 선행 구현·배포 → **Windows 담당**([#238](https://github.com/chawon/ott/issues/238) 연계) · **Android 담당**([#236](https://github.com/chawon/ott/issues/236) 연계) · **Apple 공통 담당**([#237](https://github.com/chawon/ott/issues/237) 연계) · **Web/PWA 담당** 순으로 반영한다.

## 공통 목표와 플랫폼 차이

- **기능 기준표의 관련 항목과 공통으로 유지할 데이터·행동 결과**
  - [기능 기준표](../feature-matrix.md) `2. 기록 저장·수정·이력`, `3. 계정·기기 연결`, `4. 동기화·오프라인`, `8. 삭제·초기화`, `10. 언어·접근성·상태 안내`에 해당한다.
  - 어느 플랫폼에서 재설치하거나 새 기기·새 브라우저를 연결하더라도, 서버에 전송된 수정 이력의 **`id`·`logId`·`recordedAt`·필드값·정렬 순서(`recordedAt DESC, id DESC`)**가 동일하게 복원되어야 하며, 완료 후에는 오프라인에서도 기록 상세의 전체 수정 이력을 열람할 수 있어야 한다.
- **플랫폼 특화·허용된 차이·명시적 미지원 대상과 사유**
  - **Web/PWA 적용 범위 포함**: Web/PWA는 OS 재설치 금고 대상은 아니지만, 새 브라우저·기기에서 `기록 연결 코드`로 연결하거나 브라우저 사이트 데이터 초기화 후 재연결할 때 빈 `IndexedDB`로 시작하며 설치형 PWA 오프라인 열람을 지원한다. 따라서 동일한 `GET /api/logs/history/page` 백그라운드 백필과 상세 우선 페이지 조회를 Web/PWA에도 함께 적용한다.
  - **Windows `log_history` 테이블 스키마·합성 스냅샷 정리(플랫폼 특화 보완)**: Windows는 기존에 `ApplyPulledLog`가 원격 최신 상태 1건을 임의 ID(`hist:...`)와 현재 시각으로 합성 삽입하고 `ORDER BY revision DESC, recorded_at DESC`로 정렬하며 `season_poster_url`·`season_year` 열이 빠져 있다. 이번 보완에서 서버 이력 열을 추가하고 원격 pull 시 합성 행 생성을 중단하며, 정렬을 `recorded_at DESC, id DESC`로 통일한다.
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
    - 커서 인코딩: `base64url(no padding)`으로 `version("1")\nscope("all" | logId UUID)\nrecordedAt(UTC Instant, PostgreSQL 마이크로초 정밀도 보존)\nid(UUID)`를 묶는다.
    - 커서 검증: 형식 오류, 미지원 버전, 요청의 `logId` 범위(`all` vs 특정 UUID)와 불일치하는 커서는 **`400 Bad Request`**를 반환한다.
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
    - 기존 `V6`의 `(log_id, recorded_at desc)`에 더해 키셋 페이징과 계정 조인 성능을 보장하는 인덱스(`watch_log_history (log_id, recorded_at desc, id desc)`, `watch_log_history (recorded_at desc, id desc)` 및 필요 시 `watch_logs (user_id, id) where deleted_at is null`)를 추가 마이그레이션(`V37`)으로 둔다. 기존 테이블 열·데이터 변경이 없어 구 API 이미지 롤백과 호환된다.

### 2. 클라이언트 상태 머신·체크포인트 분리·비파괴 병합·세션 가드

1. **기록 본문과 이력 복원의 완료 지점 분리**:
   - 기록 본문 동기화 커서(`lastSyncSince` / `lastSyncAt` / `pendingFullPull`)와 별개로, 로컬 설정/DB에 계정 귀속 이력 복원 체크포인트를 둔다:
     - `historyBackfillUserId`: 현재 이력 백필이 귀속된 `userId`
     - `historyBackfillStatus`: `pending` | `in_progress` | `completed`
     - `historyBackfillCursor`: 마지막으로 로컬 DB 커밋까지 마친 페이지의 `nextCursor` (`null`이면 첫 페이지부터)
   - **완료 판정 불변식**: `GET /api/logs/history/page`가 **`nextCursor == null`을 반환하고 해당 페이지 항목을 로컬 DB에 커밋한 트랜잭션 안에서만** `historyBackfillStatus = completed`로 전이한다. 네트워크 끊김, 타임아웃, 앱 종료, `401`/`5xx`, 또는 상세 화면 일부 조회만으로는 절대 `completed`로 표시하지 않는다.
   - **재개 규칙**: 페이지 `N`의 응답을 로컬 DB에 커밋할 때 `historyBackfillCursor = pageN.nextCursor`를 함께 저장(원자적 또는 DB 커밋 직후 저장)한다. 도중 오프라인·재시작·응답 유실이 발생하면 다음 온라인 복귀 또는 앱 재실행 시 저장된 `historyBackfillCursor`부터 이어받는다.
2. **비차단 첫 화면 + 상세 우선 처리 + 이후 교차 기기 갱신**:
   - **1단계 (`sync/pull`)**: 재설치·새 기기 연결·계정 전환 직후 기존대로 `sync/pull (since = null)`로 `logs`·`titles`를 먼저 복원해 홈·타임라인 첫 화면을 즉시 표시한다.
   - **2단계 (백그라운드 계정 전체 백필)**: `sync/pull` 성공 직후 백그라운드 코루틴/태스크에서 `GET /api/logs/history/page?limit=200&cursor=...`를 순차 실행한다.
   - **3단계 (기록 상세 우선 처리)**: 사용자가 특정 기록 상세 화면을 열면, 백필 완료 여부와 무관하게 ① 로컬 DB의 기존 이력을 먼저 렌더하고, ② 온라인이면 `GET /api/logs/history/page?logId={log.id}&limit=50`을 최우선 실행해 로컬에 `UPSERT`한 뒤 화면을 갱신한다. `nextCursor != null`이면 해당 기록의 나머지 페이지도 이어받거나 사용자가 전체를 바로 볼 수 있도록 순차 적재한다.
   - **4단계 (백필 완료 후 타 기기 수정 반영)**: 백필이 `completed`된 뒤 다른 기기에서 기록이 수정되어 `sync/pull`로 해당 기록의 최신 상태(`updatedAt` 변경)를 받으면, 해당 `logId`를 로컬 `pendingHistoryRefreshLogIds`에 기록해 `GET /api/logs/history/page?logId={log.id}&limit=50`으로 새 스냅샷만 멱등 보충한다(이미 로컬에 존재하는 서버 `id`에 도달하거나 `nextCursor == null`이면 조기 종료).
3. **원본 `id` 기준 멱등 `UPSERT`, 비파괴 보존, 무부작용 불변식**:
   - 모든 클라이언트는 로컬 이력 테이블에 서버 스냅샷을 **`id`(서버 UUID) 기본키 기준 `UPSERT` (`INSERT OR REPLACE` / `bulkPut`)**로 반영한다.
   - **부분 페이지로 `DELETE FROM watch_log_history WHERE log_id = ?` 금지**: Android(`replaceAllForLog`)·Apple(`replaceHistoryForLog`)의 단건 덮어쓰기 대신 `id` 기준 비파괴 `UPSERT`를 기본으로 사용한다.
   - **임시 로컬 이력(`local-hist-*`) 정리 조건**: 아직 `outbox`에 미전송 편집이 남아 있는 기록의 로컬 이력은 절대 삭제하지 않는다. 해당 `logId`에 미전송 `outbox`가 없고 서버 이력이 반영되어 **동일 내용의 확정 스냅샷이 서버 이력에 존재함**이 확인된 경우에만 임시 로컬 스냅샷을 정리해 중복 표시를 막는다.
   - **Windows 합성 스냅샷 중복 방지**: Windows [`ApplyPulledLog`](../../apps/windows-native/src/Ottline.Core/Local/OttlineDatabase.cs#L334-L354)는 원격 `sync/pull` 반영 시 가짜 `hist:...` 행을 새로 만들지 않는다. 기존 `2.0.5.0`에서 이미 만들어진 원격 합성 행은 해당 `logId`의 서버 이력이 1건 이상 커밋될 때(미전송 `outbox`가 없는 조건에서) 정리한다.
   - **무부작용(Read-Only Restoration)**: 이력 복원은 로컬 이력 테이블과 `historyBackfill*` 체크포인트만 갱신한다. `logs` 테이블의 내용·`updatedAt`, `outbox` 대기열, `sync/push`를 절대 건드리지 않는다.
   - **결정론적 로컬 정렬**: 모든 클라이언트는 서버 `recordedAt` 원문(마이크로초 정밀도)을 보존하고, 조회 시 **`recordedAt` 내림차순 → 시각 동일 시 원본 `id` 내림차순**으로 정렬해 서버와 100% 같은 순서를 유지한다.
4. **세션 세대(`sessionGeneration`) 가드 — 기기 해제·계정 전환·초기화·계정 삭제 시 지연 응답 차단**:
   - 모든 이력 HTTP 요청 시작 전에 현재 `(userId, deviceId, sessionGeneration)` 스냅샷을 캡처한다.
   - 응답 도착 후 로컬 DB 쓰기·커서 갱신·UI 반영 직전에 현재 활성 세션과 캡처 스냅샷이 여전히 일치하는지 확인한다. 도중에 **기기 해제(`401`), 다른 계정으로 전환/페어링, `이 기기 초기화`, `서버 데이터 전체 삭제`(`2xx`)**가 한 번이라도 발생해 `sessionGeneration`이나 `(userId, deviceId)`가 바뀌었으면 응답을 즉시 폐기한다.
   - `401 Unauthorized` 응답 시 백필을 즉시 중단(완료 처리 금지, 로컬 DB·`outbox` 삭제 금지)하고 기존 `#234`의 해제 기기 재연결 흐름으로 넘긴다.
   - `이 기기 초기화`·`서버 데이터 전체 삭제`(`2xx`)·계정 전환 시 진행 중 이력 요청을 취소하고 `sessionGeneration`을 증가시키며 로컬 이력 테이블과 `historyBackfill*`·`pendingHistoryRefreshLogIds`를 함께 초기화한다.

### 3. 검토한 대안과 결정 근거

| 대안 | 장점 | 한계 / 위험 | 판정 |
| --- | --- | --- | --- |
| **대안 A: 기존 `GET /api/sync/pull` 응답에 `history[]` 배열 추가** | 한 번의 요청으로 기록·이력 수신 | ① 기록이 많은 계정의 초기 `sync/pull` 페이로드 급증으로 첫 화면 표시 지연·타임아웃 위험, ② 구 설치판(`2.0.5.0` 등)과의 페이로드 부담·V33 전달 메타데이터 복잡도 증가, ③ 기록 본문과 이력의 재개 커서를 분리하기 어려움 | **미채택** |
| **대안 B: 기록 상세를 처음 열 때만 `GET /api/logs/{id}/history` 호출 (온디맨드 단독)** | 초기 네트워크 비용 최소 | ① 재설치 후 열어 보지 않은 기록을 오프라인에서 열면 이력이 0건, ② 기본 50건·상한 200건 제한으로 201건 이상 영구 누락, ③ 전체 복원 완료 시점을 정의할 수 없음 | **미채택** |
| **대안 C: 기존 `sync/pull` 유지 + `GET /api/logs/history/page` 별도 페이지 백필 + 상세 `logId=` 우선 처리 (채택)** | ① 구 설치판 100% 무영향, ② `sync/pull` 직후 첫 화면 비차단, ③ `limit=200` 페이지네이션으로 대용량 계정 전송량 제어 및 `0/1/50/51/200/201`건·동일 시각 무손실 복원, ④ 본문·이력 완료 커서 분리로 오프라인/중단 시 안전 재개, ⑤ 열어 본 기록은 즉시 우선 표시 | API 신규 읽기 엔드포인트 1개 및 클라이언트 백필 상태 관리 필요(단, 기존 `WatchLogHistoryDto`·`WatchLogCursor` 패턴 재사용으로 구현 복잡도 낮음) | **채택** |

### 4. 상세 화면 미완료·오프라인·재시도 확정 한·영 문구 ([DESIGN.md](../../DESIGN.md) 해요체 · `sentence case`)

백그라운드 이력 백필이 완료된 상태에서는 기존 상세 화면 이력 영역을 그대로 사용한다. **이력 복원이 아직 끝나지 않았거나(`historyBackfillStatus != completed`) 상세 우선 조회가 실패한 경우에만** 아래 비침습 안내를 표시해 “이력이 없음”과 “아직 다 불러오지 못함”을 구분한다.

| 상태 | 한국어 (`ko`, 해요체) | 영어 (`en`, `sentence case`) | 노출 조건 |
| --- | --- | --- | --- |
| 백필/상세 이력 불러오는 중 | `수정 이력을 불러오고 있어요.` | `Loading edit history.` | 해당 기록의 서버 이력 우선 조회 진행 중 |
| 오프라인·중단으로 전체 복원 미완료 | `오프라인이라 이전 수정 이력을 아직 다 불러오지 못했어요. 연결되면 자동으로 이어서 가져와요.` | `You’re offline, so older edit history hasn’t finished loading yet. It will resume automatically when you’re back online.` | `historyBackfillStatus != completed`이고 해당 기록 우선 조회가 오프라인으로 실패한 경우(로컬 이력이 0건이어도 `수정 이력이 없어요` 대신 표시) |
| 일시 오류 + 다음 행동 | `수정 이력을 불러오지 못했어요. 연결을 확인하고 다시 시도해 주세요.` | `Couldn’t load edit history. Check your connection and try again.` | 온라인 오류(`5xx`/타임아웃) 시 표시 (`다시 시도` / `Try again` 버튼 함께 제공) |
| 재시도 버튼 | `다시 시도` | `Try again` | 오류 안내 하단/인라인 액션 |

## 플랫폼별 반영

| 대상 | 변경과 소스 경로 | 검증 조건 | 상태와 근거 |
| --- | --- | --- | --- |
| API | ① [`LogController.java`](../../apps/api/src/main/java/com/watchlog/api/web/LogController.java): `GET /api/logs/history/page?logId=&limit=&cursor=` 추가(`requireActiveDevice`, `Cache-Control: private, no-store`), ② [`WatchLogHistoryService.java`](../../apps/api/src/main/java/com/watchlog/api/service/WatchLogHistoryService.java) · [`WatchLogHistoryRepository.java`](../../apps/api/src/main/java/com/watchlog/api/repo/WatchLogHistoryRepository.java) · 신규 `WatchLogHistoryCursor` · `WatchLogHistoryPageDto`: `logId` 선택 필터, `limit` `1..200`(기본 `50`), `(recorded_at DESC, id DESC)` 키셋 페이징, 잘못된/범위 불일치 커서 `400`, ③ Flyway `V37` 키셋 인덱스 추가(`V6` 기존 열 유지) | `./gradlew test` (실제 PostgreSQL 포함): ① `0/1/50/51/200/201`건 및 동일 마이크로초 시각 스냅샷 페이지네이션 누락·중복 `0건`, ② `logId` 유/무 범위 일치·교차 커서 `400`, ③ 미인증·해제 기기·삭제 계정 `401`, 타인/삭제 기록 `logId` 빈 페이지 `200`, ④ 기존 `GET /api/sync/pull` 및 `GET /api/logs/{id}/history` 회귀 통과 | 대기 ([#280](https://github.com/chawon/ott/issues/280)) |
| Web/PWA | ① API 호출 유틸 및 [`sync.ts`](../../apps/web/lib/sync.ts) · [`localStore.ts`](../../apps/web/lib/localStore.ts): `historyBackfill*` 체크포인트 분리(계정 소유권 `requireLogCacheOwner` + `sessionGeneration` 가드), `sync/pull` 후 비차단 `GET /api/logs/history/page?limit=200` 백필 및 `upsertHistoryLocal` 멱등 병합, `listHistoryLocal`의 `(recordedAt DESC, id DESC)` 정렬 및 상한 제거, ② [`title/[id]/page.tsx`](../../apps/web/app/[locale]/title/[id]/page.tsx#L439-L450): 상세 진입 시 `logId=` 우선 페이지 조회 및 미완료·오프라인·재시도 안내 문구 반영 | Web 테스트(`sync.test.mjs` 등): `0/1/50/51/200/201`건·동일 시각·페이지 도중 오프라인/재시작/응답 유실·계정 전환/기기 해제/계정 삭제 지연 응답 차단·미전송 편집 보존·설치형 PWA 오프라인 열람 확인 | 대기 ([#280](https://github.com/chawon/ott/issues/280)) |
| Android | ① [`OttlineApiClient.kt`](../../apps/android-native/app/src/main/java/app/ottline/data/remote/OttlineApiClient.kt) `getLogHistoryPage(logId, limit, cursor)` 추가, ② [`OttlineDatabase.kt`](../../apps/android-native/app/src/main/java/app/ottline/data/local/OttlineDatabase.kt#L384-L416) `WatchLogHistoryDao`: `ORDER BY recordedAt DESC, id DESC` 정렬 및 비파괴 `upsertAll`(부분 페이지 `deleteByLogId` 제거), ③ [`OttlineRepository.kt`](../../apps/android-native/app/src/main/java/app/ottline/data/OttlineRepository.kt#L1740-L1845): 분리된 `historyBackfill*` 체크포인트·백그라운드 전체 백필·상세 우선 조회·`sessionGeneration` 가드·임시 로컬 이력(`local-hist-*`) 안전 정리 | `./gradlew testDebugUnitTest` (`0/1/50/51/200/201`건·동일 시각·중단/재시작/응답 유실·계정 전환/해제/삭제 차단·기존 로컬 이력 및 `outbox` 보존) + **서명 Play 설치판 재설치·Block Store 새 기기 검증([#236](https://github.com/chawon/ott/issues/236) 연계)** | 대기 ([#280](https://github.com/chawon/ott/issues/280) · [#236](https://github.com/chawon/ott/issues/236)) |
| iPhone | `apple-core` 공통 반영: ① [`OttlineApiClient.swift`](../../apps/apple-core/Sources/OttlineCore/Data/Remote/OttlineApiClient.swift#L319-L322) `getLogHistoryPage(logId:limit:cursor:)` 추가, ② [`OttlineDatabase.swift`](../../apps/apple-core/Sources/OttlineCore/Data/Local/OttlineDatabase.swift#L662-L725): `ORDER BY recorded_at DESC, id DESC` 정렬 및 `id` 기준 비파괴 `upsertHistory`(부분 페이지 전체 삭제 제거), ③ [`OttlineRepository.swift`](../../apps/apple-core/Sources/OttlineCore/Data/OttlineRepository.swift) · [`TitleDetailScreen.swift`](../../apps/apple-core/Sources/OttlineCore/UI/Components/TitleDetailScreen.swift#L593-L606): `historyBackfill*` 체크포인트·백그라운드 백필·상세 우선 조회·`sessionGeneration` 가드(요청 중 계정 전환/해제/삭제 시 폐기) 및 한·영 미완료 안내 | `OttlineCoreTests` 단위·동기화 회귀 테스트(`0/1/50/51/200/201`건·동일 시각·중단/재시작/응답 유실·세션 전환 차단) + **서명 App Store 설치판 재설치·iCloud 새 기기 검증([#237](https://github.com/chawon/ott/issues/237) 연계)** | 대기 ([#280](https://github.com/chawon/ott/issues/280) · [#237](https://github.com/chawon/ott/issues/237)) |
| iPad | iPhone과 동일(`apple-core` 공유) | iPad 서명 설치판 재설치·iCloud 새 기기 이력 복원 검증([#237](https://github.com/chawon/ott/issues/237) 연계) | 대기 ([#280](https://github.com/chawon/ott/issues/280) · [#237](https://github.com/chawon/ott/issues/237)) |
| Windows | ① [`OttlineApiClient.cs`](../../apps/windows-native/src/Ottline.Core/Remote/OttlineApiClient.cs) `GetLogHistoryPageAsync(logId, limit, cursor)` 추가, ② [`OttlineDatabase.cs`](../../apps/windows-native/src/Ottline.Core/Local/OttlineDatabase.cs#L114-L135): `log_history`에 `season_poster_url`·`season_year` 추가 마이그레이션, [`ApplyPulledLog`](../../apps/windows-native/src/Ottline.Core/Local/OttlineDatabase.cs#L334-L354) 원격 pull 시 합성 `hist:...` 생성 중단, `id` 기준 멱등 `UPSERT`, [`GetHistoryForTitle`](../../apps/windows-native/src/Ottline.Core/Local/OttlineDatabase.cs#L664-L674) 정렬을 `ORDER BY recorded_at DESC, id DESC`로 변경, ③ [`OttlineRepository.cs`](../../apps/windows-native/src/Ottline.Core/Data/OttlineRepository.cs#L1774) · [`MainViewModel.cs`](../../apps/windows-native/src/Ottline.App/ViewModels/MainViewModel.cs#L2530-L2540): `historyBackfill*` 체크포인트·백그라운드 백필·상세 열기 시 `logId=` 우선 조회·`sessionGeneration` 가드·오프라인 미완료 안내 | `dotnet test` (`0/1/50/51/200/201`건·동일 시각·중단/재시작/응답 유실·합성 행 중복 `0건`·기존 로컬 이력 및 `outbox` 보존·세션 전환 차단) + **서명 Microsoft Store MSIX 같은 PC 재설치 실기기 대조([#238](https://github.com/chawon/ott/issues/238) 연계)** | 대기 ([#280](https://github.com/chawon/ott/issues/280) · [#238](https://github.com/chawon/ott/issues/238)) |
| macOS | `apple-core` 공통 반영 및 상세 화면 이력 로딩·오프라인 안내 공유 | macOS XCTest + **서명 Mac App Store 설치판 재설치·iCloud 새 Mac 검증([#237](https://github.com/chawon/ott/issues/237) 연계)** | 대기 ([#280](https://github.com/chawon/ott/issues/280) · [#237](https://github.com/chawon/ott/issues/237)) |
| 확장 프로그램 (Chrome·Edge·Whale) | 영향 없음 (로컬 기록·이력 저장소 없음) | 해당 없음 | 명시적 미지원 |
| 토스 인앱 | 영향 없음 (별도 번들 유지, 오프라인 이력 복원 미제공) | 해당 없음 | 명시적 미지원 |
| ChatGPT 앱 (미운영·읽기 전용 범위 확인) | 영향 없음 (`timeline.list_recent_logs` 최신 기록 조회 전용) | 해당 없음 | 명시적 미지원 |

## 출시와 복구

- **선행 변경과 적용 순서**
  1. **선행 완료**: API 기록별 이력 권한 경계([PR #292](https://github.com/chawon/ott/pull/292) · `146aab6` 운영 배포 완료).
  2. **1단계 — API 배포 및 실제 운영 확인**: `GET /api/logs/history/page` + `V37` 인덱스 마이그레이션을 `main` 전체 SHA로 운영 배포하고, 격리된 합성 계정에서 `0/1/50/51/200/201`건·동일 시각·`401` 해제 기기·타인/삭제 `logId` 빈 응답·잘못된 커서 `400` 및 기존 `/api/sync/pull`·`/api/logs/{id}/history` 무회귀를 확인한다.
  3. **2단계 — Web/PWA 배포**: API 운영 검증을 마친 같은 `main` 전체 SHA로 Web/PWA를 배포하고, 새 브라우저 페어링·오프라인 열람·계정 전환 지연 응답 차단을 확인한다.
  4. **3단계 — Windows · Android · Apple 네이티브 순차 출시 및 서명 설치판 실기기 확인**:
     - API 배포 완료 후 세 네이티브 팀이 병렬로 구현·CI 검증한다(특히 Windows는 현재 서버 이력 조회 자체가 없으므로 최우선 적용).
     - 각 스토어 서명 설치판에서 합성 계정 다중 수정 → 빈 DB 재설치(및 새 기기 연결) → 원본 이력 개수·`id`·순서·시각·값 1:1 대조 결과를 [Windows #238](https://github.com/chawon/ott/issues/238), [Android #236](https://github.com/chawon/ott/issues/236), [Apple #237](https://github.com/chawon/ott/issues/237)에 각각 기록해 전체 복원을 종결한다.
- **배포 SHA·스토어 버전·실행 및 검증 링크 (구현 후 갱신)**
  - API 운영 배포 SHA (`GET /api/logs/history/page`, `V37`): 미반영
  - Web/PWA 운영 배포 SHA: 미반영
  - Windows Microsoft Store 서명 설치판 검증 (`#238` 연계): 미반영
  - Android Google Play 서명 설치판 검증 (`#236` 연계): 미반영
  - Apple App Store (iPhone·iPad·macOS) 서명 설치판 검증 (`#237` 연계): 미반영
- **기존 데이터 보존, 되돌리는 조건과 방법, 남은 확인**
  - **데이터 보존**: 읽기 전용 신규 엔드포인트와 추가 인덱스(`V37`)만 도입하며 기존 `watch_logs`·`watch_log_history` 행을 변경하지 않는다. 구 설치판은 계속 기존 `sync/pull`과 `/api/logs/{id}/history`를 문제없이 사용한다.
  - **되돌리는 조건과 방법**: API 배포 직후 대용량 계정 조회 지연·오류가 확인되면 Web/클라이언트 백필을 중단하고 API를 검증된 직전 `main` SHA로 재배포한다(`V37` 인덱스는 기존 쿼리와 무충돌이므로 down-migration하지 않는다). 특정 클라이언트에서 백필 오류나 중복 표시가 발생하면 해당 클라이언트의 백그라운드 백필 트리거만 비활성화한 패치로 안전하게 되돌릴 수 있으며 기존 기록·로컬 이력·`outbox`는 보존된다.

## 출시 후 개선 판단

- **확인 구간과 집계 한계**
  - API·Web 배포 및 4대 네이티브 스토어 공개 후 **28일(KST)** 동안 운영자·QA 계정을 제외한 [`/admin/feedback`](../product-contracts.md#feedback)(내 문의함)의 “재설치 후 수정 이력 누락/중복” 문의 추이와 API `/api/logs/history/page` 응답 지연·오류율(HTTP `5xx`·`400`·`401` 추이, 개인 기록 내용·식별자 로그 제외)을 점검한다.
- **유지·추가 개선·되돌림 조건과 다음 검토 시점**
  - **유지 조건**: 서명 설치판 실기기 재설치 대조(`#238` · `#236` · `#237`) 통과, 재설치 후 이력 누락/중복 문의 `0건`, `/api/logs/history/page` 안정 지연 유지.
  - **추가 개선 검토 조건**: 초다건 계정(수천 건 이상 이력)에서 초기 백필 네트워크 요청 수 절감이나 `since` 기반 서버 증분 이력 조회 필요성이 실측으로 확인될 때 별도 후속 최적화안으로 검토한다.
  - **다음 검토 시점**: API·Web 및 4대 네이티브 서명 설치판 실기기 검증 완료 후 28일 차 주간 점검.
