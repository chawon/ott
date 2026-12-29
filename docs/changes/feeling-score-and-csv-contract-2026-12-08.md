# 교차 기기 느낌 점수(`rating`) 저장·지우기·해석 기준 및 CSV 내보내기 열·셀 값 정합

## 사용자 문제와 완료 조건

- **현재 동작 (`main` `19af5be` 기준)**
  1. **교차 기기 느낌 점수 저장·읽기 버킷 불일치**:
     - Web([`utils.ts`](../../apps/web/lib/utils.ts#L151-L193)), Android([`DomainHelpers.kt`](../../apps/android-native/app/src/main/java/app/ottline/domain/DomainHelpers.kt#L187-L217)), Apple([`DomainHelpers.swift`](../../apps/apple-core/Sources/OttlineCore/Domain/DomainHelpers.swift#L20-L56))은 v2 3단계 느낌을 **`5.0` · `3.0` · `1.0`**(미선택 `null`)으로 저장하고, 읽을 때는 `rating >= 5.0`(Android `>= 4.99`)일 때만 상단 느낌(`최고예요` / `인생책`)으로 표시한다. 읽기 전용 MCP DTO([`ChatGptTimelineLogDto.java`](../../apps/api/src/main/java/com/watchlog/api/dto/ChatGptTimelineLogDto.java#L28-L32))도 `>= 5`만 `5`로 변환한다.
     - 반면 Windows([`DomainHelpers.cs`](../../apps/windows-native/src/Ottline.Core/Domain/DomainHelpers.cs#L177-L197) `RecordFeelings.ToPayloadValues`)는 `SATISFIED`(`최고예요` / `인생책`)를 **`4.5`**, `NEUTRAL`(`볼만해요` / `무난해요`)을 **`3.0`**, `DISAPPOINTED`(`아쉬워요`)를 **`1.5`**로 저장하며, 읽을 때는 `>= 4.0` → `SATISFIED`, `>= 2.5` → `NEUTRAL`, `> 0.0` → `DISAPPOINTED`로 해석한다. 또한 Windows 기존 기록을 편집하거나 `함께` 반응(`ApplyDiscussionReactionLocalFirst`)을 남길 때 느낌을 바꾸지 않아도 `SaveLogLocalFirst`([`OttlineRepository.cs`](../../apps/windows-native/src/Ottline.Core/Data/OttlineRepository.cs#L1899-L2032))가 기존 `rating`(예: 구버전 별점 `4.0`, `2.0` 또는 Web에서 저장한 `5.0`)을 `(4.5, 3.0, 1.5)`로 덮어쓴다.
     - API 응답 DTO([`WatchLogDto.java`](../../apps/api/src/main/java/com/watchlog/api/dto/WatchLogDto.java#L12-L39), [`SyncLogDto.java`](../../apps/api/src/main/java/com/watchlog/api/dto/SyncLogDto.java#L12-L40))는 `Double rating`만 전달하고 로컬 `reaction` 문자열을 전달하지 않는다. 그 결과 Windows 공개판(`2.0.0.0`~`2.0.5.0`, 새 기록 기본값 `DONE` + `SATISFIED`)에서 **`최고예요` / `인생책`(`4.5`)**으로 저장·동기화한 기록을 Web·Android·iPhone·iPad·Mac에서 열면 **`볼만해요` / `무난해요`(`3` 버킷)**로 한 단계 낮아져 보이고, 구버전 v1 별점 `4.0`·`2.5`도 Windows와 타 플랫폼에서 서로 다른 느낌으로 표시된다.
  2. **기존 기록에서 ‘느낌 지우기’와 ‘느낌 미변경’의 서버 미구분**:
     - Web([`RecordFeelings.tsx`](../../apps/web/components/RecordFeelings.tsx#L46-L54)), Android([`QuickRecordDialog.kt`](../../apps/android-native/app/src/main/java/app/ottline/ui/screens/QuickRecordDialog.kt#L1584-L1635)), Apple([`OttlineCommonComponents.swift`](../../apps/apple-core/Sources/OttlineCore/UI/Components/OttlineCommonComponents.swift#L1796-L1798)), Windows 모두 편집 화면에서 선택된 느낌을 지우는 동작(`느낌 선택 지우기` / `Clear feeling` 또는 선택 토글 해제)을 제공한다.
     - 그러나 현재 REST 수정([`LogService.java`](../../apps/api/src/main/java/com/watchlog/api/service/LogService.java#L239-L250))과 동기화 반영([`SyncService.java`](../../apps/api/src/main/java/com/watchlog/api/service/SyncService.java#L295-L301), [`#L350`](../../apps/api/src/main/java/com/watchlog/api/service/SyncService.java#L350))은 `rating != null`일 때만 점수를 갱신하고 `rating == null`은 구버전·부분 수정 요청의 ‘미변경’으로 취급한다. 그 때문에 기존 기록에서 느낌을 지워 `rating: null`을 전송해도 서버에는 원래 점수가 그대로 남아 다른 기기나 전체 재동기화 시 지운 느낌이 되살아난다.
  3. **4대 플랫폼 CSV 내보내기 열·셀 값 및 수식 주입 방어 불일치**:
     - Web([`export.ts`](../../apps/web/lib/export.ts#L16-L90)): 9개 열(`A`~`I`열, `E열 = 평점 / Rating`)에 원시 숫자(`5`, `4.5`, `3`, `1.5`, `1`, `""`)만 출력해 스프레드시트 숫자 정렬·평균 계산은 가능하지만 v2 느낌 문구(`최고예요` / `인생책` 등)가 없고, 문자열 셀의 수식 주입 선두 문자(`=`, `+`, `-`, `@`, `\t`, `\r`) 방어가 빠져 있다.
     - Android([`DomainHelpers.kt`](../../apps/android-native/app/src/main/java/app/ottline/domain/DomainHelpers.kt#L774-L804)): 13개 열(`느낌` / `Feeling`)에 느낌 문구만 출력해 숫자 정렬·계산용 원시 `rating`이 유실되며, 한국어 모드에서도 `유형`·`상태`·`장소`·`상황` 셀에 내부 코드(`movie`, `DONE`, `HOME`, `ALONE`)를 그대로 출력한다.
     - Apple([`DomainHelpers.swift`](../../apps/apple-core/Sources/OttlineCore/Domain/DomainHelpers.swift#L1501-L1557)): 9개 열에 타임라인 핵심 필드인 **`기록일` / `Date`가 빠져 있고**, 5번째 열(`E열`) 이름은 `평점` / `Rating`인데 셀 값은 문자열 느낌 문구를 넣어 숫자 계산이 깨지며, 책 기록에도 어울리지 않는 `시청처` 열 이름과 수식 주입 방어 누락이 있다.
     - Windows([`DomainHelpers.cs`](../../apps/windows-native/src/Ottline.Core/Domain/DomainHelpers.cs#L794-L840)): 앱 언어 설정(`ko`/`en`)과 무관하게 영어 고정 13개 열과 내부 코드(`SATISFIED`, `DONE`, `HOME`, `ALONE`)만 출력하고 원시 숫자 `Rating` 열이 없다.
- **변경 후 기대 동작 및 범위**
  1. **신규·명시적 선택 저장값 표준화 (`5.0` · `3.0` · `1.0`), 원시 숫자 보존, 명시적 느낌 지우기(`clearRating: true`) 구분**:
     - Windows `RecordFeelings.ToPayloadValues`를 `(5.0, 3.0, 1.0)`으로 통일해 전 플랫폼 신규·재선택 저장값을 일치시킨다. 서버·로컬 DB의 기존 원시 숫자(`4.5`, `4.0`, `2.0`, `1.5` 등) 일괄 덮어쓰기 마이그레이션은 수행하지 않는다.
     - 쓰기 입력 DTO([`UpdateWatchLogRequest`](../../apps/api/src/main/java/com/watchlog/api/dto/UpdateWatchLogRequest.java), [`SyncLogPayload`](../../apps/api/src/main/java/com/watchlog/api/dto/SyncLogPayload.java))에 하위 호환 선택 필드 **`Boolean clearRating`**(생략 시 `null` = 미지움)을 추가해 **신규 미선택(`rating: null`)**, **기존 느낌 미변경(`clearRating` 생략/`false`, 구버전 `rating: null` 포함 → 서버 원점수 보존)**, **기존 느낌 지우기(`rating: null, clearRating: true` → 서버 `rating = null` 갱신 및 이력 기록)**를 명확히 분리한다.
  2. **모든 화면·공유 카드·CSV·API(MCP)의 정확한 읽기 경계 단일화 (`4.5` · `3.0`)**:
     - `4.5`와 `3.0`은 2진 부동소수점(`double` / JS `number`)과 10진 `BigDecimal` 모두에서 오차 없이 정확히 표현되므로, `4.99`·`4.49`·`2.99` 같은 근사 임계값을 쓰지 않고 원시값을 읽는 **전 플랫폼 화면·공유 카드·CSV·API `ChatGptTimelineLogDto`**의 경계를 정확히 맞춘다.
     - 유한 실수 `0.0 < rating <= 5.0` 범위에서 **`4.5 <= rating <= 5.0` → 상단(`5` / `SATISFIED`)**, **`3.0 <= rating < 4.5` → 중간(`3` / `NEUTRAL`)**, **`0.0 < rating < 3.0` → 하단(`1` / `DISAPPOINTED`)**, 범위 밖(`null`, `NaN`, `<= 0.0`, `> 5.0`) → **미선택(`null`)**으로 통일한다.
  3. **기존 열 위치를 보존하는 CSV `평점`(`Rating`) + `느낌`(`Feeling`) 병기 및 수식 주입 방어**:
     - **Web CSV 기존 1~9열(`A`~`I`열) 위치 100% 보존**: 현재 `E열`(5번째 열)의 숫자형 `평점` / `Rating`을 포함한 기존 `A`~`I`열 순서·헤더명·셀 형식을 그대로 유지하고, **`느낌` / `Feeling` 열을 마지막 10번째 열(`J열`) 끝에 추가**해 기존 `E열` 참조 수식·정렬·가져오기가 깨지지 않게 한다.
     - Android·Windows도 기존 1~13열(`A`~`M`열) 위치를 유지한 채 원시 숫자 `평점` / `Rating`을 마지막 **14번째 열(`N열`)**에 추가하고, Apple은 기존 1~9열(`A`~`I`열) 위치를 유지하면서 `E열`(`평점` / `Rating`)을 원시 숫자로 정상화하고 `F열` 한국어 헤더를 `플랫폼`으로 교정한 뒤 누락됐던 `기록일` / `Date`(`10번째 J열`)와 `느낌` / `Feeling`(`11번째 K열`)을 끝에 추가한다.
     - 4대 플랫폼 문자열 셀 모두 선두 수식 문자(`=`, `+`, `-`, `@`, `\t`, `\r`) 앞에 `'`를 붙여 방어하고, 양수(`0.0 < rating <= 5.0`)만 담는 숫자 `평점` / `Rating` 셀은 숫자 서식을 유지한다.
- **동작을 확인할 완료 조건 시나리오와 기대 결과**
  1. **교차 기기 읽기 경계 일치**: `5.0`, `4.5`, 경계 바로 아래 값 `4.49`(및 `4.4`, `4.0`), `3.0`, 경계 바로 아래 값 `2.99`(및 `2.5`, `1.5`, `1.0`, `0.5`), 범위 밖 `0.0`·`5.01`·`null`에 대해 Web·Android·iPhone·iPad·Mac·Windows 화면·CSV와 API `ChatGptTimelineLogDto`가 모두 동일한 버킷 결과를 반환한다. 소수 둘째 자리 사례는 읽기 경계 단위 테스트로 확인하고, DB 왕복은 저장 정밀도에 맞는 `4.4`·`4.5`·`2.9`·`3.0` 등을 사용한다.
  2. **오프라인 느낌 지우기 → 저장 → 연속 편집·재시도 → 타 기기 조회**:
     - 기기 A가 오프라인 상태에서 기존 점수(`4.5` 또는 `5.0`) 기록의 느낌을 지우고 저장하면 로컬 기록과 로컬 수정 이력에 `rating: null`이 즉시 반영되고 outbox에 `rating: null, clearRating: true`가 기록된다.
     - 온라인 전환 전 같은 기록의 메모를 추가로 수정해도 outbox의 `clearRating: true`가 유지되며, 온라인 `sync/push` 및 응답 유실 가정 동일 `updatedAt` 재시도 시 중복 이력 없이 1회 반영된 뒤 기기 B(구 설치판 포함) `sync/pull`과 `GET /api/logs`에서 `rating: null`(느낌 미표시)로 일치한다.
  3. **구버전·미변경 수정의 원점수 보존**:
     - `clearRating`을 보내지 않는 구버전 클라이언트가 `rating: null`을 포함한 메모·상태 수정(`PATCH /api/logs/{id}` 또는 `POST /api/sync/push`)을 보내거나, 새 클라이언트(Windows 포함)에서 느낌 버튼을 건드리지 않고 메모·장소·`함께` 반응만 갱신하면 기존 원점수(`4.5`, `4.0`, `2.0` 등)를 보존한다. 기기 A가 느낌을 지운 뒤, 변경을 아직 내려받지 않은 기기 B가 메모만 저장해도 서버의 지운 상태가 유지되는지 확인한다.
  4. **Web 및 네이티브 CSV 열 위치·한/영 헤더·숫자 셀 검증**:
     - Web KO/EN CSV에서 `A`~`I`열(특히 `E열 = 평점 / Rating` 원시 숫자 `5`, `4.5`, `4`, `3`, `1.5`, `""`)의 열 번호·헤더명·숫자 정렬 및 `AVERAGE(E2:E10)` 계산이 기존과 동일하게 동작하고, `J열`(`느낌` / `Feeling`)에서 `5.0`과 `4.5`가 모두 `최고예요`(책 `인생책`, 영문 `Excellent` / `Life-changing`)로 출력되며, `=SUM(1,2)` 메모가 `'=SUM(1,2)`로 방어된다.
- **근거 기간/출처, 대상 사용자, 성공 지표**
  - **근거 출처**: `2026-12-06`~`2026-12-09` 전 플랫폼·API 정적 소스 및 테스트 감사(`main` `ed62672`~`19af5be`), [#259 본부 2차 검토](https://github.com/chawon/ott/issues/259#issuecomment-7456450985), [PR #270 본부 1차 검토](https://github.com/chawon/ott/pull/270#pullrequestreview-6259100172), [디자인 기준](../../DESIGN.md), [공통 API와 데이터 계약](../product-contracts.md).
  - **대상 사용자**: 다중 기기 동기화 사용자(Windows `2.0.0.0`~`2.0.5.0` 및 구버전 별점 기록 보유자 포함), 기록 느낌 수정·지우기 사용자, CSV 내보내기·스프레드시트 수식 활용 사용자.
  - **성공 지표(계약 정합 지표, 현재값 → 목표값)**:
    - 전 채널(`Web` · `Android` · `Apple` · `Windows` · `API MCP`) 간 읽기 경계 불일치 구간 수: 현재 **3개 구간**(`[2.5, 3.0)`, `[4.0, 4.5)`, `[4.5, 5.0)` 및 Android `4.99`/`2.99` 미세 오차) → 목표 **0개**(전 구간 정확히 `4.5`·`3.0` 일치).
    - 기존 기록 느낌 지우기 시 서버·타 기기 동기화 반영 및 구버전 미변경 원점수 보존 통과율: 현재 지우기 동기화 미지원 → 목표 **오프라인 지우기·재시도·타 기기 반영 및 구버전 보존 회귀 테스트 100% 통과**.
    - 4대 플랫폼 CSV의 기존 열 위치 보존 + `평점`(원시 숫자)·`느낌`(문구) 병기 + 한/영 표시 문구 + 수식 주입 방어 충족 플랫폼 수: 현재 **0 / 4** → 목표 **4 / 4**.
    - 별도 사용자 행동 이벤트는 추가 수집하지 않는다.
- **역할과 추적 카드**
  - **기획 담당**: 제품 기획 담당 · 기획 상위 이슈 [#263](https://github.com/chawon/ott/issues/263)
  - **본부 및 플랫폼 실행 카드**: 화면 문구 정합 실행 카드([#264](https://github.com/chawon/ott/issues/264)~[#267](https://github.com/chawon/ott/issues/267))와는 **별도 후속 묶음**으로 진행하며, 본부 승인 후 **API 담당** → **Web/PWA 담당** → **Windows 담당** · **Android 담당** · **Apple 공통 담당** 실행 카드로 배분한다.

## 공통 목표와 플랫폼 차이

- **기능 기준표의 관련 항목과 공통으로 유지할 데이터·행동 결과**
  - [기능 기준표](../feature-matrix.md) `2. 기록 저장·수정·이력`, `4. 동기화·오프라인`, `7. 리포트·서가·공유·추천`, `10. 언어·접근성·상태 안내`에 해당한다.
  - 어느 기기에서 기록을 남기거나 수정·지우기·조회하더라도 같은 기록은 **정확히 같은 3단계 느낌 아이콘과 매체별 문구(또는 미선택 상태)**로 일치해야 하며, 구버전 클라이언트의 부분 수정으로 기존 숫자 `rating`과 `watch_log_history`가 훼손되지 않아야 한다.
  - 어느 플랫폼에서 CSV를 내려받더라도 **기존 열 위치를 흔들지 않고** 현재 언어(`ko`/`en`)의 표준 표시 용어, 통일 읽기 버킷 기준 `느낌`(`Feeling`), 스프레드시트 계산이 가능한 원시 숫자 `평점`(`Rating`), UTF-8 BOM + `CRLF` + 수식 주입 방어를 공통으로 보장한다.
- **플랫폼 특화·허용된 차이·명시적 미지원 대상과 사유**
  - **CSV 기존 열 순서 및 보조 메타데이터 열 보유 허용(열 인덱스 하위 호환)**:
    - 기존 스프레드시트 수식·매크로가 열 위치(예: Web `E열 = 평점/Rating`)를 참조하는 흐름을 보호하기 위해 각 플랫폼의 기존 열 순서를 그대로 유지하고 새 열은 **오른쪽 끝 열**에 추가한다. 플랫폼별 보조 열(Android `연도`·`저자/제작`·`시즌`·`회차`, Apple `연도`, Windows `시즌`·`회차`·`스포일러`·`수정본`)과 Web 기존 헤더명(`날짜`, `구분`, `누구와` / `Date`, `Category`, `Occasion`) 유지도 **허용된 차이**로 둔다.
  - **구 설치판 혼재 기간 호환**:
    - 구버전 Windows(`2.0.0.0`~`2.0.5.0`)가 보내는 `4.5`·`3.0`·`1.5`는 새 읽기 경계(`>= 4.5` · `>= 3.0` · `> 0.0`)에서 즉시 `최고예요`/`볼만해요`/`아쉬워요`로 표시되고, 새 Windows가 보내는 `5.0`·`3.0`·`1.0`도 구 Windows 설치판(`>= 4.0` · `>= 2.5` · `> 0.0`)에서 동일한 느낌으로 읽힌다.
    - 구 설치판에서도 `GET /api/sync/pull` 및 `GET /api/logs` 응답의 `"rating": null`을 로컬에 적용해 새 기기에서 지운 느낌이 미선택으로 보이는지 확인한다(Windows의 `Rating`과 `Reaction` 모두 `null`). 구 설치판에서 직접 지우는 동작은 앱 업데이트 후부터 서버에 반영된다.
  - **명시적 미지원 / 영향 없음**:
    - **확장 프로그램 (Chrome·Edge·Whale)**: 제목·플랫폼 프리필만 전달하며 `rating` 저장·표시와 CSV 내보내기를 다루지 않는다.
    - **토스 인앱**: 별도 채널 번들 유지 대상으로 CSV 내보내기를 제공하지 않으며, 추후 번들 갱신 시 동일 읽기 경계(`4.5`·`3.0`)와 `clearRating`을 적용한다.
    - **ChatGPT 앱**: 현재 미운영 채널이나 서버 `ChatGptTimelineLogDto`의 읽기 경계를 정확히 `4.5`·`3.0`으로 함께 맞춰 둔다.
- **현재 확인 근거와 후속 추적 조건**
  - `main` `19af5be` 기준 API 쓰기·재시도 경로([`LogService.java`](../../apps/api/src/main/java/com/watchlog/api/service/LogService.java#L216-L270), [`SyncService.java`](../../apps/api/src/main/java/com/watchlog/api/service/SyncService.java#L295-L435), [`SyncDeliveryDatabaseTest.java`](../../apps/api/src/test/java/com/watchlog/api/service/SyncDeliveryDatabaseTest.java))와 4대 플랫폼 저장·동기화·CSV 경로를 전수 대조했다. 코드 병합·CI 통과와 운영 API·Web 배포 및 스토어 출시 확인을 분리해 기록한다.

## 공통 계약

### 1. `rating` 저장·미변경 보존·명시적 지우기(`clearRating`) 계약

- **DB 스키마 및 읽기 응답 DTO 변경 없음**: `watch_logs.rating`·`watch_log_history.rating`(`numeric(2,1)`, nullable)과 `WatchLogDto`·`SyncLogDto`(`Double rating`)는 그대로 유지한다.
- **쓰기 입력 DTO 확장(하위 호환 선택 필드)**:
  - [`UpdateWatchLogRequest`](../../apps/api/src/main/java/com/watchlog/api/dto/UpdateWatchLogRequest.java)(`PATCH /api/logs/{id}`)와 [`SyncLogPayload`](../../apps/api/src/main/java/com/watchlog/api/dto/SyncLogPayload.java)(`POST /api/sync/push`)에 **`Boolean clearRating`**(선택, 기본 `null`) 필드를 추가한다.
- **동작별 요청·서버·로컬 처리 규약**

| 사용자 동작 | 클라이언트 로컬 저장 및 요청 payload | 서버(`LogService` · `SyncService`) 처리 | 이력 및 타 기기 결과 |
| --- | --- | --- | --- |
| **신규 기록 — 느낌 선택** | 로컬 `rating = 5.0 \| 3.0 \| 1.0`, `clearRating: false`(또는 생략) | 새 행 `setRating(toRating(rating))` | `rating = 5.0 \| 3.0 \| 1.0` 저장·동기화 |
| **신규 기록 — 느낌 미선택** | 로컬 `rating = null`, `clearRating` 생략/`false` | 새 행 `rating = null` 생성(동일 작품 기존 행이 이미 서버에 있던 `existingByTitle` 병합 시에는 서버의 기존 `rating` 보존) | 신규 기록은 `rating = null`로 저장·동기화 |
| **기존 기록 — 느낌 새로 선택·변경** | 로컬 `rating = 5.0 \| 3.0 \| 1.0`, `clearRating: false`(또는 생략; 이전에 대기 중이던 `clearRating: true`가 있으면 해제) | `existing.setRating(toRating(rating))` | 새 표준 점수(`5.0`·`3.0`·`1.0`)로 갱신 및 이력 추가 |
| **기존 기록 — 느낌 미변경 편집** (메모·상태·날짜·TPO 수정, `함께` 반응 갱신, **구버전 클라이언트 요청**) | 새 클라이언트는 로컬의 원점수를 유지한다. 대기 중인 느낌 변경이 없으면 요청의 `rating`과 `clearRating`을 생략하거나 `rating: null, clearRating: false`를 보낸다. 구버전의 `rating` 생략 또는 `null`도 같은 의미다. | `rating == null && !Boolean.TRUE.equals(clearRating)`이면 **서버의 현재 평점을 유지**한다. 구버전 요청에 숫자가 있으면 기존 계약에 따라 그 값을 적용한다. | 메모를 저장해도 타 기기에서 더 최근에 고르거나 지운 느낌을 되돌리지 않는다. |
| **기존 기록 — 느낌 명시적 지우기** (`느낌 선택 지우기` / `Clear feeling` 또는 선택된 느낌 토글 해제) | 로컬 `rating = null` + 로컬 이력(`rating = null`) 즉시 반영, outbox/요청에 **`rating: null, clearRating: true`** 저장. **오프라인 중 같은 기록의 메모 등을 추가 편집해도 새 느낌을 선택하기 전까지 outbox의 `clearRating: true`를 유지** | `Boolean.TRUE.equals(clearRating) && rating == null`이면 **`existing.setRating(null)`** 적용 (`clearRating == true && rating != null` 모순 입력은 REST `400` / Sync `invalid_log_payload` 거절) | 서버 `watch_logs.rating = null`·`watch_log_history.rating = null` 반영 후 타 기기 `sync/pull`에 `"rating": null` 전달 |

- **오프라인 연속 편집**. 아직 반영이 확인되지 않은 느낌 선택·재선택·지우기는 같은 기록의 후속 메모·상태 수정을 대기열에 합칠 때도 유지한다. 다음 명시적 느낌 변경은 앞선 선택 또는 지우기를 대체한다.

- **동일 시각(`updatedAt`) 멱등 재시도 및 동률 충돌 규칙 ([`SyncService.handleEqualLog`](../../apps/api/src/main/java/com/watchlog/api/service/SyncService.java#L414-L435))**:
  - `Boolean.TRUE.equals(p.clearRating())`: `p.rating() == null && existing.getRating() == null`일 때만 동일 요청 재시도로 수락(추가 행 갱신·이력·전달 receipt 미생성)하고, `existing.getRating() != null`이면 동률 충돌이므로 `stale`로 거절해 커밋된 서버 상태를 보호한다.
  - `p.rating() != null && !Boolean.TRUE.equals(p.clearRating())`: `existing.getRating() != null && existing.getRating().compareTo(BigDecimal.valueOf(p.rating()).setScale(1, RoundingMode.HALF_UP)) == 0`일 때만 동일 재시도로 수락한다.
  - `p.rating() == null && !Boolean.TRUE.equals(p.clearRating())`: 기존과 동일하게 미변경(일치)으로 판정한다.

### 2. 통일 읽기 경계(Read Display Bucket) 계약 — 정확한 `4.5` · `3.0`

`4.5`($9 \times 2^{-1}$), `3.0`($3 \times 2^{0}$), `5.0`, `0.0`은 IEEE-754 2진 부동소수점(`double` / JS `number`)과 `BigDecimal` 모두에서 정확히 같은 값으로 표현된다. 원시 `rating`을 읽는 **모든 화면·공유 카드·CSV 내보내기·API(`ChatGptTimelineLogDto`)**는 근사값(`4.99`, `4.49`, `2.99`) 없이 아래의 단일 수학 구간을 사용한다.

- **유효 범위**: 유한 실수 `0.0 < rating <= 5.0`
  - **상단 (`5` / `SATISFIED`)**: **`4.5 <= rating <= 5.0`** (`rating >= 4.5`) → 한국어 영상 `최고예요` / 책 `인생책`, 영어 영상 `Excellent` / 책 `Life-changing`
  - **중간 (`3` / `NEUTRAL`)**: **`3.0 <= rating < 4.5`** (`rating >= 3.0 && rating < 4.5`) → 한국어 영상 `볼만해요` / 책 `무난해요`, 영어 영상 `Worth watching` / 책 `Not bad`
  - **하단 (`1` / `DISAPPOINTED`)**: **`0.0 < rating < 3.0`** → 한국어 공통 `아쉬워요`, 영어 공통 `Disappointing`
  - **미선택 (`null`)**: `rating == null`, 비유한값(`NaN`, `±Infinity`), `rating <= 0.0`, `rating > 5.0` → 표시 안 함(CSV `느낌`/`Feeling` 및 `평점`/`Rating` 빈 셀 `""`)

#### 경계값 및 경계 바로 아래 값 공통 검증표 (화면 · CSV · MCP 공통 필수)

| 입력 `rating` | 구간 판정 사유 | 화면·MCP 버킷 (`value` / Windows) | 한국어 문구 (영상 / 책) | 영어 문구 (영상 / 책) |
| --- | --- | --- | --- | --- |
| `null`, `NaN`, `-1.0`, **`0.0`** | 미선택 또는 하한(`> 0.0`) 이하 | **`null`** | `""` (미표시) | `""` (미표시) |
| `0.1`, `0.5`, `1.0`, **`1.5`**, `2.0`, `2.5`, `2.9`, **`2.99`** | `0.0 < rating < 3.0` (`3.0` 바로 아래 포함, Windows 구 하단 `1.5` 포함) | **`1` / `DISAPPOINTED`** | `아쉬워요` / `아쉬워요` | `Disappointing` / `Disappointing` |
| **`3.0`**, `3.5`, `4.0`, `4.4`, **`4.49`** | `3.0 <= rating < 4.5` (`4.5` 바로 아래 및 구 별점 `4.0` 포함) | **`3` / `NEUTRAL`** | `볼만해요` / `무난해요` | `Worth watching` / `Not bad` |
| **`4.5`**, `4.8`, **`5.0`** | `4.5 <= rating <= 5.0` (Windows 구 상단 `4.5` 및 표준 `5.0` 포함) | **`5` / `SATISFIED`** | `최고예요` / `인생책` | `Excellent` / `Life-changing` |
| **`5.01`**, `6.0`, `Infinity` | 상한(`<= 5.0`) 초과 또는 비유한값 | **`null`** | `""` (미표시) | `""` (미표시) |

- **연말 결산·리포트 대표 포스터 동률 정렬 유지**: [`yearEndRecap.ts`](../../apps/web/lib/yearEndRecap.ts#L96-L104), [`AnalyticsService.java`](../../apps/api/src/main/java/com/watchlog/api/service/AnalyticsService.java#L381-L382), [`PersonalReportBuilder`](../../apps/android-native/app/src/main/java/app/ottline/domain/DomainHelpers.kt#L578)의 원시 `bestRating` 정렬 식과 기존 단위 테스트(`DONE + 4.5 > DONE + 4.0 > DONE + 3.0`)는 그대로 유지한다.

### 3. CSV 내보내기 열 위치 호환 · 셀 값 · 문구 계약

- **공통 포맷·보안 규칙**:
  - 인코딩: UTF-8 BOM(`\uFEFF`), 줄바꿈: `CRLF`(`\r\n`), 구분자: `,`, RFC 4180 쌍따옴표 이스케이프(`"` → `""`).
  - **수식 주입 방어(4대 플랫폼 문자열 셀 공통)**: 문자열 셀 값이 `=`, `+`, `-`, `@`, `\t`, `\r` 중 하나로 시작하면 앞에 작은따옴표 `'`를 붙인다.
  - **숫자 `평점` / `Rating` 셀 형식**: 유효 범위 `0.0 < rating <= 5.0` 안의 저장된 원시 양수를 `InvariantCulture`(소수점 `.`, 정수일 때 불필요한 `.0` 생략: `5`, `4.5`, `4`, `3.5`, `3`, `1.5`, `1`, 유효 범위 밖 또는 `null`은 빈 셀 `""`)로 출력하고 문자열 접두사 `'`를 붙이지 않아 스프레드시트 숫자 열 계산을 보존한다.
- **Web CSV 열 위치(`A`~`J`열) · 한/영 헤더 · 셀 형식 호환 기준표**

| 열 위치 (Excel / 0-based) | 기존 Web CSV (`9열`) | 변경 후 Web KO 헤더 (`10열`) | 변경 후 Web EN 헤더 (`10열`) | 셀 값 및 호환 기준 |
| --- | --- | --- | --- | --- |
| `A열` (`0`) | `날짜` / `Date` | `날짜` | `Date` | `YYYY-MM-DD` (위치·형식 불변) |
| `B열` (`1`) | `구분` / `Category` | `구분` | `Category` | `영화`·`시리즈`·`책` / `Movie`·`Series`·`Book` (불변) |
| `C열` (`2`) | `제목` / `Title` | `제목` | `Title` | 작품명, 선두 수식 문자 `'` 방어 적용 (위치 불변) |
| `D열` (`3`) | `상태` / `Status` | `상태` | `Status` | 매체별 상태 표시 문구 (불변) |
| **`E열` (`4`)** | **`평점` / `Rating` (숫자)** | **`평점`** | **`Rating`** | **원시 숫자(`5`, `4.5`, `4`, `3`, `1.5`, `1`, 미선택 `""`) — 기존 `E열` 위치·숫자 서식 100% 보존** |
| `F열` (`5`) | `장소` / `Place` | `장소` | `Place` | 장소 표시 문구 (위치 불변) |
| `G열` (`6`) | `누구와` / `Occasion` | `누구와` | `Occasion` | 상황 표시 문구 (위치 불변) |
| `H열` (`7`) | `플랫폼` / `Platform` | `플랫폼` | `Platform` | 플랫폼명, 선두 수식 문자 `'` 방어 적용 (위치 불변) |
| `I열` (`8`) | `메모` / `Note` | `메모` | `Note` | 메모 원문, 선두 수식 문자 `'` 방어 적용 (위치 불변) |
| **`J열` (`9`, 끝에 추가)** | *(신설)* | **`느낌`** | **`Feeling`** | **통일 읽기 경계(`>= 4.5` · `>= 3.0` · `> 0.0`) 기준 한·영 매체별 느낌 문구(미선택 `""`)** |

- **4대 플랫폼 확정 한·영 열 헤더 순서 요약 (`DESIGN.md` 용어 · 기존 열 인덱스 보존 기준)**

| 플랫폼 | 한국어(`ko`) CSV 열 헤더 순서 | 영어(`en`) CSV 열 헤더 순서 | 기존 열 위치 호환 및 변경 사항 |
| --- | --- | --- | --- |
| **Web/PWA** (`export.ts`, `messages/{ko,en}.json`) | `날짜,구분,제목,상태,평점,장소,누구와,플랫폼,메모,느낌` (`A`~`J`, 10열) | `Date,Category,Title,Status,Rating,Place,Occasion,Platform,Note,Feeling` | 기존 `A`~`I`열(`E열 = 평점/Rating` 숫자) 위치·헤더 100% 유지 + `J열` 끝에 `느낌`/`Feeling` 추가 + 문자열 셀 수식 주입 방어 |
| **Android** (`DomainHelpers.kt` `CsvExporter`) | `기록일,유형,제목,연도,저자/제작,상태,느낌,플랫폼,장소,상황,시즌,회차,메모,평점` (`A`~`N`, 14열) | `Date,Type,Title,Year,Author/Creator,Status,Feeling,Platform,Place,Occasion,Season,Episode,Note,Rating` | 기존 `A`~`M`열(1~13열) 위치 유지 + `N열` 끝에 원시 숫자 `평점`/`Rating` 추가 + `유형`·`상태`·`장소`·`상황` KO/EN 표시 문구화 + `\r\n` 줄바꿈 통일 |
| **Apple 공통** (`DomainHelpers.swift` `CsvExporter`) | `제목,유형,연도,상태,평점,플랫폼,장소,상황,메모,기록일,느낌` (`A`~`K`, 11열) | `Title,Type,Year,Status,Rating,Platform,Place,Occasion,Note,Date,Feeling` | 기존 `A`~`I`열 위치 유지(`E열 평점/Rating`을 원시 숫자로 정상화, `F열` KO `시청처`→`플랫폼` 표준 용어 교정) + `J열 기록일/Date`(`YYYY-MM-DD`)·`K열 느낌/Feeling`(문구) 끝에 추가 + 문자열 셀 수식 주입 방어 |
| **Windows** (`DomainHelpers.cs` `CsvExporter`) | `기록일,제목,유형,상태,느낌,플랫폼,장소,상황,시즌,회차,메모,스포일러,수정본,평점` (`A`~`N`, 14열) | `Date,Title,Type,Status,Feeling,Platform,Place,Occasion,Season,Episode,Note,Spoiler,Revision,Rating` | 기존 `A`~`M`열(1~13열) 위치 유지 + 앱 언어(`ko`/`en`)별 헤더·표시 문구 적용(`SATISFIED`·`DONE`·`HOME` 내부 코드 노출 제거) + `N열` 끝에 원시 숫자 `평점`/`Rating` 추가 |

### 4. 검토한 대안과 결정 근거

1. **기존 느낌 지우기 신호 대안 비교**
   - **대안 1-A (채택: `UpdateWatchLogRequest`·`SyncLogPayload`에 선택 필드 `Boolean clearRating` 추가)**: 구버전·부분 수정 요청의 `rating: null`(`clearRating` 생략 = 미변경, 원점수 보존)과 사용자의 명시적 느낌 지우기(`rating: null, clearRating: true` = 서버 `null` 반영)를 충돌 없이 구분하며, DB 마이그레이션이나 읽기 응답 DTO 변경 없이 오프라인 지우기·연속 편집·동일 시각 재시도를 안전하게 처리한다.
   - **대안 1-B (미채택: `rating: 0.0` 등 특수 숫자로 지우기 전달)**: 구버전 클라이언트나 외부 스크립트에서 `0.0`이 DB에 저장되거나 유효 범위 검증과 섞일 위험이 있어 명시적 불리언 플래그보다 불투명하다.
   - **대안 1-C (미채택: 현 API를 유지해 기존 기록 느낌 지우기 미지원)**: 이미 4대 플랫폼 편집 UI에 모두 노출된 `느낌 선택 지우기` / 토글 해제 동작이 로컬에서만 지워지고 서버·타 기기에는 남는 불일치를 방치하게 되므로, 이번 계약에서 함께 해결한다.
2. **읽기 경계 및 CSV 열 위치 대안 비교**
   - **읽기 경계**: `4.49`·`2.99` 허용 오차를 두면 클라이언트(`double`)와 API(`BigDecimal`) 사이에 `[4.49, 4.5)`·`[2.99, 3.0)` 불일치 구간이 생긴다. `4.5`와 `3.0`은 2진 부동소수점으로 정확히 표현되므로 전 채널 정확히 `4.5`·`3.0` 경계를 쓰는 안을 채택한다.
   - **Web CSV 열 위치**: `상태`와 `평점` 사이에 `느낌`을 삽입하면 기존 `E열`(`평점`/`Rating`)을 참조하던 스프레드시트 수식이 문자열 열을 읽게 된다. 별도 구형/신형 2종 다운로드 옵션을 늘리는 대신 기존 `A`~`I`열 순서를 그대로 보존하고 `J열` 끝에 `느낌`/`Feeling`을 추가해 단일 파일로 하위 호환과 가독성을 모두 충족한다.

## 플랫폼별 반영

| 대상 | 변경과 소스 경로 | 검증 조건 | 상태와 근거 |
| --- | --- | --- | --- |
| API | ① [`UpdateWatchLogRequest.java`](../../apps/api/src/main/java/com/watchlog/api/dto/UpdateWatchLogRequest.java)·[`SyncLogPayload.java`](../../apps/api/src/main/java/com/watchlog/api/dto/SyncLogPayload.java)에 `Boolean clearRating` 추가, ② [`LogService.java`](../../apps/api/src/main/java/com/watchlog/api/service/LogService.java#L239-L265)·[`SyncService.java`](../../apps/api/src/main/java/com/watchlog/api/service/SyncService.java#L295-L435)에 `clearRating == true`(`setRating(null)`), `clearRating` 생략/`false` + `rating == null`(원점수 보존), 모순 입력(`clearRating == true && rating != null`) 거절 및 `handleEqualLog` 동일 시각 재시도·충돌 분기 반영, ③ [`ChatGptTimelineLogDto.java`](../../apps/api/src/main/java/com/watchlog/api/dto/ChatGptTimelineLogDto.java#L28-L32) `feeling(BigDecimal)` 경계를 정확히 `0 < rating <= 5.0` 내 `>= 4.5` → `5`, `>= 3.0` → `3`, `< 3.0` → `1`로 수정 | `./gradlew test`에서 ① `PATCH`·`sync/push` 명시적 지우기(`clearRating: true`) 시 DB·이력·`sync/pull` `rating: null` 반영, ② 동일 `updatedAt` 지우기 재시도 멱등성(중복 이력 0건) 및 동률 충돌 `stale`, ③ 구버전 요청(`clearRating` 생략, `rating: null`) 메모 수정 시 원점수(`4.5`, `4.0`) 보존, ④ `ChatGptTimelineLogDto` 경계값(`5.01`, `5.0`, `4.5`, `4.49`, `3.0`, `2.99`, `0.0`, `null`) 단위 테스트 통과 | 12월 11일 운영 `986ffa4` ([#273](https://github.com/chawon/ott/issues/273)) |
| Web/PWA | ① [`utils.ts`](../../apps/web/lib/utils.ts#L165-L193) `ratingDisplay`: 정확히 `0 < rating <= 5` 유한 실수 가드 및 `rating >= 4.5` → `5`, `rating >= 3.0` → `3`, `< 3.0` → `1` 적용 + 번역 미주입 영문 fallback 문구 표준화(`Excellent`·`Worth watching`·`Not bad`), ② [`QuickLogCard.tsx`](../../apps/web/components/QuickLogCard.tsx#L958-L1005)·[`title/[id]/page.tsx`](../../apps/web/app/[locale]/title/[id]/page.tsx#L645-L685)·outbox 병합 경로: 기존 기록에서 느낌을 지웠을 때 `rating: null, clearRating: true` 전송 및 오프라인 후속 메모 수정 시 `clearRating: true` 보존(느낌 미변경 편집은 기존 원시 `rating` 유지), ③ [`export.ts`](../../apps/web/lib/export.ts#L4-L90)·[`ko.json`](../../apps/web/messages/ko.json#L863-L873)·[`en.json`](../../apps/web/messages/en.json#L863-L873): 기존 `A`~`I`열(`E열 = 평점/Rating` 숫자) 유지 + `J열`(10번째 열)에 `CSV.feeling`(`느낌` / `Feeling`) 추가 + 문자열 셀 수식 주입 선두 문자(`=`, `+`, `-`, `@`, `\t`, `\r`) `'` 방어 | Web 빌드·테스트 통과; ① 경계값표(`4.5` vs `4.49`, `3.0` vs `2.99`, `0`, `5.01`) 검증, ② 오프라인 느낌 지우기 → 메모 추가 수정 → 재시도 → 타 기기 `rating: null` 반영 및 미변경 편집 원점수 보존 확인, ③ KO/EN CSV 열 위치(`A`~`I` 불변, `E열` 숫자 셀, `J열` 느낌 문구, 수식 방어) 대조 검증 및 설치형 PWA 확인 | 12월 11일 운영 `986ffa4` ([#274](https://github.com/chawon/ott/issues/274)) |
| Android | ① [`DomainHelpers.kt`](../../apps/android-native/app/src/main/java/app/ottline/domain/DomainHelpers.kt#L192-L217) `RecordFeelings.resolveFeeling`: `4.99`·`2.99`를 제거하고 정확히 `0.0 < rating <= 5.0` 내 `rating >= 4.5 -> 5`, `rating >= 3.0 -> 3`, `else -> 1` 적용(`isPresetScore`의 `5.0, 3.0, 1.0`은 유지), ② `QuickRecordDialog.kt`·`OttlineRepository.kt` outbox: 기존 기록 느낌 지우기 시 `rating = null, clearRating = true` 전송 및 오프라인 연속 수정 시 유지(느낌 미변경 편집은 원점수 유지), ③ [`DomainHelpers.kt`](../../apps/android-native/app/src/main/java/app/ottline/domain/DomainHelpers.kt#L774-L804) `CsvExporter`: 기존 1~13열(`A`~`M`) 유지 + `N열`(14번째 열) 끝에 원시 숫자 `평점`/`Rating` 추가 + `유형`·`상태`·`장소`·`상황` KO/EN 표시 문구화 + `\r\n` 적용 | `./gradlew testDebugUnitTest` 통과(경계값표 `4.5`/`4.49`/`3.0`/`2.99`, 오프라인 느낌 지우기 outbox `clearRating: true` 보존·재시도, KO/EN CSV `A`~`N` 열 위치·숫자 `N열`·수식 방어 검증) | [소스 병합 #295](https://github.com/chawon/ott/pull/295) · [출시 검증 #276](https://github.com/chawon/ott/issues/276) |
| iPhone | `apple-core` 공통 수정 반영: ① [`DomainHelpers.swift`](../../apps/apple-core/Sources/OttlineCore/Domain/DomainHelpers.swift#L36-L41) `ratingToFeelingValue`: 정확히 `0.0 < r <= 5.0` 내 `r >= 4.5 -> 3`, `r >= 3.0 -> 2`, `else -> 1`, ② `SyncLogPayload`·`OttlineRepository.swift` outbox: 기존 기록 느낌 지우기 시 `rating: nil, clearRating: true` 전송 및 오프라인 후속 편집 시 유지, ③ [`DomainHelpers.swift`](../../apps/apple-core/Sources/OttlineCore/Domain/DomainHelpers.swift#L1501-L1557) `CsvExporter`: 기존 `A`~`I`열 위치 유지(`E열 평점/Rating` 원시 숫자로 정상화, `F열` KO `시청처`→`플랫폼`) + `J열 기록일/Date`(`YYYY-MM-DD`)·`K열 느낌/Feeling`(문구) 끝에 추가 + 문자열 셀 수식 주입 `'` 방어 | iOS 단위 테스트 통과(경계값표 `4.5`/`4.49`/`3.0`/`2.99`, 오프라인 지우기 `clearRating: true`, KO/EN CSV `A`~`K` 열 위치·`E열` 숫자·수식 방어 검증) | [소스 병합 #298](https://github.com/chawon/ott/pull/298) · [출시 검증 #277](https://github.com/chawon/ott/issues/277) |
| iPad | iPhone과 동일(`apple-core` 및 `OttlineApp` 타깃 공유) | iPad 시뮬레이터/실기기에서 `4.5` 기록 표시, 느낌 지우기 동기화, CSV 내보내기 확인 | [소스 병합 #298](https://github.com/chawon/ott/pull/298) · [출시 검증 #277](https://github.com/chawon/ott/issues/277) |
| Windows | ① [`DomainHelpers.cs`](../../apps/windows-native/src/Ottline.Core/Domain/DomainHelpers.cs#L177-L197): `ToPayloadValues`를 `(5.0, "SATISFIED")` · `(3.0, "NEUTRAL")` · `(1.0, "DISAPPOINTED")`로 변경하고, `ResolveRecordFeeling`은 로컬 `reaction`이 없을 때 정확히 `0.0 < rating <= 5.0` 내 `>= 4.5` → `SATISFIED`, `>= 3.0` → `NEUTRAL`, `< 3.0` → `DISAPPOINTED`로 통일, ② [`OttlineRepository.cs`](../../apps/windows-native/src/Ottline.Core/Data/OttlineRepository.cs#L1899-L2032)·[`MainViewModel.cs`](../../apps/windows-native/src/Ottline.App/ViewModels/MainViewModel.cs#L2614-L2696)·`OttlineApiClient.cs`: 느낌 미변경 편집·`함께` 반응 갱신 시 `existing.Rating` 원점수 보존, 기존 기록 느낌 지우기 시 로컬 `Rating = null, Reaction = null` 및 outbox/`sync/push` `rating: null, clearRating: true`(오프라인 연속 편집 시 유지) 반영, ③ [`DomainHelpers.cs`](../../apps/windows-native/src/Ottline.Core/Domain/DomainHelpers.cs#L794-L840) `CsvExporter.ExportLogsToCsv(logs, locale)` 및 [`MainWindow.xaml.cs`](../../apps/windows-native/src/Ottline.App/MainWindow.xaml.cs#L711): 기존 1~13열(`A`~`M`) 순서 유지 + KO/EN 헤더·표시 문구 적용 + `N열`(14번째 열) 끝에 원시 숫자 `평점`/`Rating` 추가 | `dotnet test` 통과(`ToPayloadValues` `5.0/3.0/1.0`, 경계값표 `4.5`/`4.49`/`3.0`/`2.99`, 미변경 편집 `4.0`/`4.5` 원점수 보존, 오프라인 느낌 지우기 `clearRating: true` push·재시도, KO/EN CSV `A`~`N` 열 위치·수식 방어 검증) | [소스 병합 #296](https://github.com/chawon/ott/pull/296) · [출시 검증 #275](https://github.com/chawon/ott/issues/275) |
| macOS | `apple-core` 공통 `RecordFeelings`·`OttlineRepository`·`CsvExporter` 반영([`MacMySpaceAndDialogs.swift`](../../apps/macos-native/Sources/OttlineMacApp/UI/MacMySpaceAndDialogs.swift#L515)) | macOS 빌드·테스트 및 KO/EN CSV 파일 저장·느낌 지우기 동기화 검증 | [소스 병합 #298](https://github.com/chawon/ott/pull/298) · [출시 검증 #277](https://github.com/chawon/ott/issues/277) |
| 확장 프로그램 (Chrome·Edge·Whale) | 영향 없음 (`rating` 저장·해석 및 CSV 내보내기 기능 미포함) | 해당 없음 | 명시적 미지원 |
| 토스 인앱 | 현재 별도 번들에 CSV 내보내기 없음. 추후 토스 번들 갱신 시 Web과 동일한 `ratingDisplay` 경계(`4.5`·`3.0`)와 `clearRating` 적용 | 토스 번들 후속 갱신 시 확인 ([채널 전략](v2-channel-strategy.md)) | 보류 (채널 전략 따름) |
| ChatGPT 앱 (미운영·읽기 전용 범위 확인) | 현재 미운영 채널이나 서버 `ChatGptTimelineLogDto`의 정확한 `4.5`·`3.0` 경계 반영으로 Web MCP 래퍼([`mcpServer.ts`](../../apps/web/lib/chatgpt/mcpServer.ts#L74-L85))까지 동일 구간으로 정합됨 | API 단위 테스트로 경계값표 전체 `{1, 3, 5, null}` 직렬화 확인 | 운영 API `986ffa4`에 읽기 경계를 반영했다. [API 검증](https://github.com/chawon/ott/actions/runs/48772588164) |

## 출시와 복구

- **선행 변경과 적용 순서**
  1. 본 작업([#263](https://github.com/chawon/ott/issues/263))은 현재 집행 중인 전 플랫폼 화면 문구 카드([#264](https://github.com/chawon/ott/issues/264)~[#267](https://github.com/chawon/ott/issues/267))와 **별도 후속 트랙**으로 진행한다.
  2. Web과 네이티브 앱의 ‘기존 기록 느낌 지우기 동기화’가 API의 `clearRating` 처리에 의존하므로 반드시 **① API 배포 → 실제 운영 API 검증(지우기 `clearRating: true`, 동일 시각 재시도, 구버전 `rating: null` 미변경 원점수 보존) → ② 같은 검증된 `main` 전체 SHA로 Web/PWA 배포 → ③ Windows · Android · Apple 네이티브 스토어 순차 출시** 순서를 지킨다.
  3. 스토어 심사·업데이트 시차에는 구 설치판의 `rating` 생략·`null` 요청이 기존 점수를 유지하고, 새 설치판의 `clearRating: true` 요청이 실제로 서버 값을 지우는지 함께 확인한다.
- **배포 SHA·스토어 버전·검증 기록란 (구현 후 갱신)**
  - API는 `986ffa4b9e298768c19eb6842555d0301e229de3`로 배포했다. [운영 배포](https://github.com/chawon/ott/actions/runs/48773506973)
  - Web/PWA는 운영 API 검증 후 같은 `986ffa4b9e298768c19eb6842555d0301e229de3`로 배포했다. [운영 배포](https://github.com/chawon/ott/actions/runs/48774083279)
  - 12월 13일 [통합 커밋 `29060e8`](https://github.com/chawon/ott/commit/29060e832e2c43eb588363c77894873c464311e5)의 28개 변경 파일과 전체 트리가 사전 통합본과 일치했다. 아래 버전은 출시 후보이며 재설치 후 [전체 수정 이력 복원 #280](https://github.com/chawon/ott/issues/280)은 별도 작업이다.
  - Windows `2.0.6.0` · [병합 후 CI](https://github.com/chawon/ott/actions/runs/49115093877) · [패키지](https://github.com/chawon/ott/actions/runs/49115270784). Store 서명 전 x64·ARM64 패키지가 제출용 번들 안의 파일과 일치했다. 구버전 메모를 복구할 때 대기열에 명시적 지우기 요청이 없으면 빈 평점만으로 서버의 점수를 지우지 않는다. [수정 `a6b23e5`](https://github.com/chawon/ott/commit/a6b23e56e8a4a9dc1596985432fe0886f6f4261a) 후 Windows ARM64 Release 테스트 145건이 통과했다.
  - Android `2.0.10 (34)` · [병합 후 CI](https://github.com/chawon/ott/actions/runs/49115182180) · [AAB](https://github.com/chawon/ott/actions/runs/49115331654). 서명한 `app.ottline` 번들의 앱 ID·버전과 173개 파일을 검증했다. `2.0.8 (32)`와 업로드 인증서가 같다. [개발 앱 실기기 검증](https://github.com/chawon/ott/issues/276#issuecomment-7672479800)에서 원점수 보존, 오프라인 지우기·재선택, 한·영 14열 CSV를 확인했다. Play 서명판을 기존 설치판 위에 업데이트해 기록과 연결 보존을 확인한다.
  - iPhone·iPad·Mac `2.0.4 (31)` · [기존 후보 아카이브 검사](https://github.com/chawon/ott/actions/runs/49115310155/attempts/1)에서 같은 기기 재설치 테스트가 한 차례 실패했다. [Apple팀](https://github.com/chawon/ott/issues/277#issuecomment-7674438936)은 오프라인 전송 실패 처리 중에 들어온 온라인 재시도가 사라지는 경우를 재현했다. [#299](https://github.com/chawon/ott/pull/299)에서 대기 중인 요청을 이어 실행하도록 수정하고 테스트용 SQLite 연결을 파일 삭제 전에 닫았다.
  - 12월 14일 [Play 배포](https://github.com/chawon/ott/actions/runs/49119801172) 버전 `2.0.10 (34)`의 한국·미국 공개를 확인했다. [Windows 제출](https://github.com/chawon/ott/issues/275#issuecomment-7683551346) 이후 21시 18분(KST) [한국](https://displaycatalog.mp.microsoft.com/v7.0/products?bigIds=9NSVNZGDMGF5&market=KR&languages=ko-KR)·[미국](https://displaycatalog.mp.microsoft.com/v7.0/products?bigIds=9NSVNZGDMGF5&market=US&languages=en-US) Microsoft Store의 두 SKU에서 모두 `ChawonLee.ottline_2.0.6.0_neutral_~_ry7416pek43sa`(x64·arm64)를 확인했다. [정식 설치판 확인 현황](../platforms.md)
  - Apple 서명 빌드 기준은 [`4f22539`](https://github.com/chawon/ott/commit/4f2253933951e43371e2b3c33b045d449de8ee47)이다. [iOS](https://github.com/chawon/ott/actions/runs/49124327855) · [macOS](https://github.com/chawon/ott/actions/runs/49124327905) · [미서명 iOS 아카이브](https://github.com/chawon/ott/actions/runs/49124349641). 12월 14일 병합 후 iOS 38건과 macOS 9건, 아카이브 전 iOS 38건이 통과했다. 세 실행 모두 열린 SQLite 파일 삭제 경고가 없었다. 회귀 테스트는 오프라인 전송 실패 후 원래 계정으로 재전송하고 전체 기록을 한 번 받아 대기열을 비우는지 확인한다. 서명 실기기에서 재설치 후 같은 경로와 [느낌 지우기·재선택 및 한·영 CSV 11열](https://github.com/chawon/ott/issues/277#issuecomment-7672418702)을 확인한다.
  - 12월 14일 `2.0.4 (31)` iOS·iPadOS(`OttlineApp.ipa`)와 macOS(`ottline.pkg`, Universal `x86_64`·`arm64`)를 TestFlight에 업로드했고, [Mac TestFlight 실기기 검증](https://github.com/chawon/ott/issues/277#issuecomment-7697732891)에서 `2.0.2 (29)` 업데이트 후 세션·연결 코드 보존과 Keychain 기반 오프라인 복구, 오프라인 `느낌 선택 지우기`·메모 수정 후 온라인 동기화, 한·영 11열 CSV(UTF-8 BOM·CRLF·수식 방어·느낌 일치)를 확인했다. 21시 03분(KST) [심사에 제출했다](https://github.com/chawon/ott/issues/277#issuecomment-7698210007).
  - 12월 15일 10시 22분(KST) 한국·미국의 [iPhone·iPad와 Mac 공개 페이지](../../wiki/log.md#2026-12-15-apple-204-공개-확인)에서 `2.0.4`를 확인했다. iPhone·iPad 정식 설치판의 기존 기록과 연결 유지, 오프라인 느낌 지우기와 동기화 재시도, 한·영 CSV의 E열 숫자 평점·J열 기록일·K열 느낌은 [#277](https://github.com/chawon/ott/issues/277)에서 확인한다.
  - 12월 23일 Windows팀이 [Windows 11 ARM64 Store 서명판 `2.0.5.0 → 2.0.6.0`](https://github.com/chawon/ott/issues/275#issuecomment-7977601588)에서 기기 연결·기록 ID·수정 이력과 메모 편집 후 원점수 보존, 5·3·1점 선택, 느낌 지우기 후 다른 기기와 Web 반영을 확인했다. 한·영 CSV에서 A~M열과 N열 숫자 평점도 확인해 [#275를 완료했다](https://github.com/chawon/ott/issues/275#issuecomment-7977714942). 점수별 경계값, 오프라인 연속 편집과 재시도, 수식 방어는 [자동 테스트](../../apps/windows-native/tests/Ottline.Tests/FeelingScoreAndCsvContractTests.cs)로 확인했다. x64는 패키지 검사까지 마쳤다.
- **기존 데이터 보존, 되돌리는 조건과 방법, 남은 확인**
  - **데이터 보존**: DB 일괄 마이그레이션이 없으며 구버전 `rating: null` 요청은 기존과 동일하게 원점수를 유지하므로, 배포나 롤백 과정에서 기존 기록·수정 이력·기기 연결 ID 손실이 없다.
  - **되돌리는 방법**. Web/PWA 또는 네이티브에 이 기능이 공개된 뒤에는 설치된 버전과 오프라인 대기열이 계속 `clearRating: true`를 보낼 수 있다. 이 기간 API는 지우기와 재시도를 처리하는 검증된 버전으로 되돌리거나 그 처리를 유지한 수정판을 배포한다. 그보다 이전 API는 새 요청을 처리하지 못해 지우기가 누락될 수 있다. 공개 전에는 Web/PWA를 먼저 복구한 뒤 API를 이전 검증 버전으로 되돌릴 수 있다. 네이티브 화면 변경은 다음 스토어 패치에 반영한다.
  - **남은 실사용 확인**. Windows·macOS Excel, Apple Numbers, Google Sheets에서 Web CSV의 한글 열기, E열 수식 호환, 문자열 수식 방어를 확인한다.

## 출시 후 개선 판단

- **확인 구간과 점검 방법**
  - 각 플랫폼 배포·스토어 공개 후 **14일 동안** [`/admin/feedback`](../product-contracts.md#feedback)(내 문의함)의 기록 동기화·느낌 표시/지우기·CSV 내보내기 관련 사용자 문의를 확인한다(운영자·테스트 계정이 남긴 점검 문의는 제외).
- **유지·추가 개선·되돌림 조건과 다음 검토 시점**
  - **유지 조건**: 다중 기기 동기화 시 느낌 강등(`4.5` → `볼만해요`) 또는 지운 느낌 재출현 제보 0건, Web CSV 기존 `E열` 숫자 수식 깨짐 및 한글 인코딩 이상 0건.
  - **추가 개선 검토 조건**: CSV에 도서 `ISBN` 등 추가 메타데이터 열 요청이나 외부 기록 가져오기([#164](https://github.com/chawon/ott/issues/164)) 착수 시 본 열 위치 계약을 기준으로 매핑한다.
  - **다음 검토 시점**: API·Web 배포 및 4대 네이티브 스토어 차기 버전 공개 완료 후 첫 주간 점검.

## 12월 11일 운영 배포

API와 Web을 차례로 병합해 공통 배포 커밋 `986ffa4b9e298768c19eb6842555d0301e229de3`를 확정했다. `main`에서 API와 Web CI가 모두 통과했다. [API #278](https://github.com/chawon/ott/pull/278) · [Web #281](https://github.com/chawon/ott/pull/281) · [API CI](https://github.com/chawon/ott/actions/runs/48772588164) · [Web CI](https://github.com/chawon/ott/actions/runs/48772530778)

- 운영 API에서 구버전의 메모 수정이 4.5점을 보존하고 명시적 지우기가 평점을 비우는 것을 확인했다. 같은 시각의 지우기 요청을 두 번 수락했고 이력은 한 건만 늘었다. 두 번째 기기가 증분 조회로 지운 값을 받았다. [API 운영 배포](https://github.com/chawon/ott/actions/runs/48773506973)
- Chromium으로 공개 사이트 ottline.app에서 한·영 CSV를 내려받았다. E열의 4.5와 3, J열의 해당 언어 느낌을 확인했다. 오프라인에서 느낌을 지우고 메모를 수정한 뒤 연결을 복구하자 두 번째 기기에 두 변경이 도착했고, 다시 다운로드한 CSV의 해당 기록은 E열과 J열이 모두 비었다. [Web 운영 배포](https://github.com/chawon/ott/actions/runs/48774083279)

로컬 기록이 비어 있는 Chromium 프로필에서 기기를 연결한 상태로 책 상세 주소를 직접 여는 검증도 진행했다. 한 번의 측정에서 제목은 약 3초, 수정 버튼은 약 28초에 새로고침 없이 나타났다.

Argo CD는 `Synced / Healthy`, API와 Web Pod는 각각 1/1 Ready였고 재시작은 0회였다. 두 이미지와 `APP_VERSION`이 배포 커밋과 일치했다. 검증 전용 계정·기기·기록·이력·제목을 정리했다. 배포 시작 전에 존재한 기록과 이력의 건수도 다시 대조해 일치를 확인했다.
