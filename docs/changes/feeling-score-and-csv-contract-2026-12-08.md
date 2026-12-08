# 교차 기기 느낌 점수(`rating`) 저장·해석 기준 및 CSV 내보내기 열·셀 값 정합

## 사용자 문제와 완료 조건

- **현재 동작 (`main` `aacb615` 기준)**
  1. **교차 기기 느낌 점수 저장·읽기 버킷 불일치**:
     - Web([`utils.ts`](../../apps/web/lib/utils.ts#L151-L161)), Android([`DomainHelpers.kt`](../../apps/android-native/app/src/main/java/app/ottline/domain/DomainHelpers.kt#L187)), Apple([`DomainHelpers.swift`](../../apps/apple-core/Sources/OttlineCore/Domain/DomainHelpers.swift#L20-L50))은 v2 3단계 느낌을 **`5.0` · `3.0` · `1.0`**(미선택 `null`)으로 저장하고, 읽을 때도 **`rating >= 5.0`(Android `>= 4.99`)**일 때만 상단 느낌(`최고예요` / `인생책`)으로 표시한다. 읽기 전용 MCP DTO([`ChatGptTimelineLogDto.java`](../../apps/api/src/main/java/com/watchlog/api/dto/ChatGptTimelineLogDto.java#L28-L32))도 `>= 5`만 `5`로 변환한다.
     - 반면 Windows([`DomainHelpers.cs`](../../apps/windows-native/src/Ottline.Core/Domain/DomainHelpers.cs#L177-L197) `RecordFeelings.ToPayloadValues`)는 `SATISFIED`(`최고예요` / `인생책`)를 **`4.5`**, `NEUTRAL`(`볼만해요` / `무난해요`)을 **`3.0`**, `DISAPPOINTED`(`아쉬워요`)를 **`1.5`**로 저장하며, 읽을 때는 `>= 4.0` → `SATISFIED`, `>= 2.5` → `NEUTRAL`, `> 0.0` → `DISAPPOINTED`로 해석한다. 또한 Windows 기존 기록을 편집하거나 `함께` 반응(`ApplyDiscussionReactionLocalFirst`)을 남길 때 느낌을 바꾸지 않아도 `SaveLogLocalFirst`([`OttlineRepository.cs`](../../apps/windows-native/src/Ottline.Core/Data/OttlineRepository.cs#L1413))가 기존 `rating`(예: 구버전 별점 `4.0`, `2.0` 또는 Web에서 저장한 `5.0`)을 `(4.5, 3.0, 1.5)`로 덮어쓴다.
     - API 전송 DTO([`WatchLogDto.java`](../../apps/api/src/main/java/com/watchlog/api/dto/WatchLogDto.java#L12-L39), [`SyncLogDto.java`](../../apps/api/src/main/java/com/watchlog/api/dto/SyncLogDto.java#L12-L40), [`SyncLogPayload.java`](../../apps/api/src/main/java/com/watchlog/api/dto/SyncLogPayload.java#L10-L24))는 `Double rating`만 전달하고 로컬 `reaction` 문자열을 전달하지 않는다. 그 결과 Windows 공개판(`2.0.0.0`~`2.0.5.0`, 새 기록 기본값 `DONE` + `SATISFIED`)에서 **`최고예요` / `인생책`(`4.5`)**으로 저장·동기화한 기록을 Web·Android·iPhone·iPad·Mac에서 열면 **`볼만해요` / `무난해요`(`3` 버킷)**로 한 단계 낮아져 보이고, 반대로 구버전 v1 별점 `4.0`·`2.5`는 Windows와 타 플랫폼에서 서로 다른 느낌으로 표시된다.
  2. **4대 플랫폼 CSV 내보내기 열·셀 값 및 수식 주입 방어 불일치**:
     - Web([`export.ts`](../../apps/web/lib/export.ts#L16-L90)): 9개 열(`평점` / `Rating`)에 원시 숫자(`5`, `4.5`, `3`, `1.5`, `1`, `""`)만 출력해 스프레드시트 숫자 정렬·평균 계산은 가능하지만 v2 느낌 문구(`최고예요` / `인생책` 등)가 보이지 않고, 자유 입력 셀의 수식 주입 선두 문자(`=`, `+`, `-`, `@`, `\t`, `\r`) 이스케이프가 빠져 있다.
     - Android([`DomainHelpers.kt`](../../apps/android-native/app/src/main/java/app/ottline/domain/DomainHelpers.kt#L774-L804)): 13개 열(`느낌` / `Feeling`)에 느낌 문구만 출력해 숫자 정렬·계산용 원시 `rating`이 유실되며, 한국어 모드에서도 `유형`·`상태`·`장소`·`상황` 셀에 내부 코드(`movie`, `DONE`, `HOME`, `ALONE`)를 그대로 출력한다.
     - Apple([`DomainHelpers.swift`](../../apps/apple-core/Sources/OttlineCore/Domain/DomainHelpers.swift#L1501-L1557)): 9개 열에 타임라인 핵심 필드인 **`기록일` / `Date`가 빠져 있고**, 열 이름은 `평점` / `Rating`인데 셀 값은 문자열 느낌 문구를 넣어 숫자 계산이 깨지며, 책 기록에도 어울리지 않는 `시청처` 열 이름과 수식 주입 방어 누락이 있다.
     - Windows([`DomainHelpers.cs`](../../apps/windows-native/src/Ottline.Core/Domain/DomainHelpers.cs#L794-L840)): 앱 언어 설정(`ko`/`en`)과 무관하게 영어 고정 13개 열과 내부 코드(`SATISFIED`, `DONE`, `HOME`, `ALONE`)만 출력하고 원시 숫자 `Rating` 열이 없다.
- **변경 후 기대 동작 및 범위**
  1. **신규·명시적 선택 저장값 표준화 (`5.0` · `3.0` · `1.0` · `null`)**: Windows `RecordFeelings.ToPayloadValues`를 `(5.0, 3.0, 1.0)`으로 통일해 전 플랫폼 신규 느낌 저장값을 일치시키고, 느낌 버튼을 건드리지 않은 편집·`함께` 반응 갱신에서는 기존 `rating` 원시 숫자(`4.5`, `4.0`, `2.0` 등)를 덮어쓰지 않고 보존한다. 서버 DB 일괄 덮어쓰기 마이그레이션은 수행하지 않는다.
  2. **전 채널 통일 읽기 버킷 (`0 < rating <= 5`, 유한 실수 기준)**:
     - **`rating >= 4.5`**(부동소수점 비교 `>= 4.49`, `BigDecimal` 정확 비교 `>= 4.5`) → 상단 버킷(`5` / `SATISFIED`: 영상 `최고예요` · `Excellent`, 책 `인생책` · `Life-changing`)
     - **`3.0 <= rating < 4.5`**(부동소수점 비교 `>= 2.99`) → 중간 버킷(`3` / `NEUTRAL`: 영상 `볼만해요` · `Worth watching`, 책 `무난해요` · `Not bad`)
     - **`0 < rating < 3.0`** → 하단 버킷(`1` / `DISAPPOINTED`: 공통 `아쉬워요` · `Disappointing`)
     - **`null`, 비유한값, `<= 0`, `> 5`** → 미선택(`null`)
     - Web `ratingDisplay`의 번역 미주입 fallback 영문 문구(`Amazing!`, `Good`, `Worth reading`)도 표준 영문(`Excellent`, `Worth watching`, `Not bad`)과 일치시킨다.
  3. **CSV 내보내기 `느낌`(`Feeling`) + `평점`(`Rating`) 2열 병기 및 공통 형식·보안 정합**:
     - 기존 스프레드시트의 숫자 열 정렬·평균·조건식 호환과 v2 느낌 문구 가독성을 동시에 만족하도록 Web·Android·Apple·Windows 모든 CSV에 **사람이 읽는 `느낌`(`Feeling`, 통일 읽기 버킷 문구)** 열과 **손실 없는 원시 숫자 `평점`(`Rating`, `5`·`4.5`·`4`·`3`·`1.5`·`1`·`""`)** 열을 나란히 둔다.
     - Apple CSV에 누락된 `기록일`(`Date`, `YYYY-MM-DD`) 열을 선두에 추가하고 `시청처`를 `플랫폼`으로 바로잡으며, Android·Windows CSV의 열 헤더(Windows)와 `유형`·`상태`·`장소`·`상황`·`느낌` 셀 값을 현재 앱 언어(`ko`/`en`)의 표준 표시 문구로 출력한다.
     - Web과 Apple의 문자열 셀에도 선두 수식 문자(`=`, `+`, `-`, `@`, `\t`, `\r`) 앞에 `'`를 붙이는 수식 주입 방어를 적용한다(유효 양수 `0 < rating <= 5`만 출력하는 `평점`/`Rating` 셀은 숫자형 유지를 위해 접두사 제외).
- **동작을 확인할 시나리오와 결과**
  1. Windows `2.0.0.0`~`2.0.5.0`에서 `최고예요`(`4.5`)와 `아쉬워요`(`1.5`)로 저장된 기록을 동기화한 뒤 Web·Android·iPhone·iPad·Mac·Windows에서 열면 모두 동일한 느낌 아이콘·문구(`최고예요` / `인생책`, `아쉬워요`)로 표시되고, 원시 `rating` 값(`4.5`, `1.5`)은 수정 전까지 그대로 유지된다.
  2. Windows 새 버전에서 새 기록을 `최고예요`로 저장하면 로컬 SQLite·`outbox`·`POST /api/sync/push` 모두 `rating: 5.0`을 전송하고, 구버전 별점(`4.0`, `2.0`) 기록에서 메모만 수정하거나 `함께` 반응을 남길 때는 기존 `4.0`·`2.0`이 보존된다.
  3. 같은 계정(`5.0`, `4.5`, `4.0`, `3.0`, `1.5`, `null` 기록 포함)에서 Web·Android·Apple·Windows로 CSV를 내보내 Excel·Numbers·Google Sheets에서 열면:
     - `느낌`(`Feeling`) 열에서 `5.0`과 `4.5`가 모두 `최고예요`(책은 `인생책`, 영문 `Excellent` / `Life-changing`)로 동일하게 읽힌다.
     - `평점`(`Rating`) 열에서 `5`, `4.5`, `4`, `3`, `1.5`, 빈 셀이 숫자형으로 인식되어 내림차순 정렬과 `AVERAGE` 계산이 오류 없이 동작한다.
     - 메모나 제목이 `=SUM(1,2)`, `@cmd`, `+1`, `-1`로 시작하는 기록은 4대 플랫폼 모두 문자열 앞에 `'`가 붙어 수식이 실행되지 않는다.
- **근거 기간/출처, 대상 사용자, 성공 지표**
  - **근거 출처**: `2026-12-06`~`2026-12-08` 전 플랫폼 정적 소스·단위 테스트 감사(`main` `ed62672`~`aacb615`), [#259 본부 2차 검토](https://github.com/chawon/ott/issues/259#issuecomment-7456450985), [디자인 기준](../../DESIGN.md), [공통 API와 데이터 계약](../product-contracts.md).
  - **대상 사용자**: Windows 공개판(`2.0.0.0`~`2.0.5.0`)과 Web·모바일·Mac을 함께 쓰는 다중 기기 동기화 사용자, 구버전 v1 별점 기록 보유 사용자, 타임라인 CSV 내보내기·스프레드시트 활용 사용자.
  - **성공 지표(코드·계약 정합 지표, 현재값 → 목표값)**:
    - 교차 기기 느낌 버킷 불일치 구간(`0.5` 단위 저장값 `0.5..5.0` 중 플랫폼 간 표시 버킷이 달라지는 값 수 / 10개): 현재 **3개**(`4.5`, `4.0`, `2.5`) → 목표 **0개**(전 플랫폼 + MCP DTO 동일 버킷).
    - 4대 플랫폼 CSV 중 `느낌` 문구와 숫자 `평점`을 모두 제공하고 수식 주입 방어·한/영 표시 문구를 충족하는 플랫폼 비율: 현재 **0 / 4** → 목표 **4 / 4**.
    - 별도 사용자 행동 이벤트는 추가 수집하지 않는다(CSV 내보내기는 로컬 파일 생성 동작).
- **역할과 추적 카드**
  - **기획 담당**: 제품 기획 담당 · 기획 상위 이슈 [#263](https://github.com/chawon/ott/issues/263) (선행 문구 정합 [#259](https://github.com/chawon/ott/issues/259)에서 분리)
  - **본부 및 플랫폼 실행 카드**: 본부 검토·승인 후 **Windows 담당** · **Web/PWA 담당** · **Android 담당** · **Apple 공통 담당** · **API 담당**(읽기 전용 `ChatGptTimelineLogDto` 유지보수 정합) 실행 카드로 배분(또는 기존 문구 실행 카드 [#264](https://github.com/chawon/ott/issues/264)~[#267](https://github.com/chawon/ott/issues/267)과 분리/병행 여부를 본부가 결정).

## 공통 목표와 플랫폼 차이

- **기능 기준표의 관련 항목과 공통으로 유지할 데이터·행동 결과**
  - [기능 기준표](../feature-matrix.md) `2. 기록 저장·수정·이력`, `4. 동기화·오프라인`, `7. 리포트·서가·공유·추천`, `10. 언어·접근성·상태 안내`에 해당한다.
  - 어느 기기에서 기록을 남기거나 다시 열어 보더라도 **같은 기록은 같은 3단계 느낌 아이콘과 매체별 문구**로 읽혀야 하며, 기존에 저장된 숫자 `rating`과 수정 이력(`watch_log_history`)을 훼손하지 않아야 한다.
  - 어느 플랫폼에서 CSV를 내려받더라도 **현재 언어(`ko`/`en`)의 표준 표시 용어**, **같은 느낌 문구(`느낌`/`Feeling`)**, **스프레드시트 계산이 가능한 원시 숫자(`평점`/`Rating`)**, **UTF-8 BOM + `CRLF` + 수식 주입 방어**를 공통으로 보장한다.
- **플랫폼 특화·허용된 차이·명시적 미지원 대상과 사유**
  - **CSV 확장 열의 플랫폼별 보유 허용(하위 호환)**:
    - 공통 필수 10개 의미 열(`날짜/기록일`, `구분/유형`, `제목`, `상태`, `느낌`, `평점`, `플랫폼`, `장소`, `누구와/상황`, `메모`)을 모든 플랫폼이 포함하되, 이미 각 플랫폼 CSV가 제공하던 보조 메타데이터 열(Android `연도`·`저자/제작`·`시즌`·`회차`, Apple `연도`, Windows `시즌`·`회차`·`스포일러`·`수정본`)과 Web 기존 열 헤더명(`날짜`, `구분`, `누구와` / `Date`, `Category`, `Occasion`)은 기존 스프레드시트 사용자의 열 참조를 깨지 않기 위해 유지한다(**허용된 차이**).
  - **Windows 구 설치판(`2.0.0.0`~`2.0.5.0`) 혼재 기간 호환**:
    - 사용자가 Windows 앱을 아직 업데이트하지 않은 동안에도 구 설치판이 전송하는 `4.5`·`3.0`·`1.5`는 통일 읽기 버킷(`>= 4.5` · `>= 3.0` · `> 0`)을 통해 새 Web·Android·Apple에서 즉시 `최고예요`/`볼만해요`/`아쉬워요`로 정확히 표시된다. 반대로 새 Windows 앱이 전송하는 `5.0`·`3.0`·`1.0`도 구 Windows 설치판(`>= 4.0` · `>= 2.5` · `> 0`)에서 동일한 3단계 느낌으로 읽힌다(양방향 하위 호환).
  - **명시적 미지원 / 영향 없음**:
    - **확장 프로그램 (Chrome·Edge·Whale)**: 제목·플랫폼 프리필만 전달하며 `rating` 저장·표시와 CSV 내보내기를 다루지 않는다.
    - **토스 인앱**: 별도 채널 번들 유지 대상으로 현재 CSV 내보내기를 제공하지 않는다(채널 재개 시 동일 읽기 버킷 적용).
    - **ChatGPT 앱**: 현재 미운영(심사 탈락 후 미서비스) 채널이나, 유지보수 대상인 서버 `ChatGptTimelineLogDto`의 읽기 버킷만 `>= 4.5`로 함께 맞춰 둔다.
- **현재 확인 근거와 후속 추적 조건**
  - 본 문서의 라인·동작 근거는 `main` `aacb615` 소스와 각 플랫폼 단위 테스트([`OttlineCoreTest.kt`](../../apps/android-native/app/src/test/java/app/ottline/OttlineCoreTest.kt#L183-L212), [`OttlineCoreTests.swift`](../../apps/ios-native/Tests/OttlineTests/OttlineCoreTests.swift#L12-L33), [`OttlineCoreTests.cs`](../../apps/windows-native/tests/Ottline.Tests/OttlineCoreTests.cs#L36-L45))에서 전수 확인했다. 구현 PR 병합·CI 통과와 실제 배포·스토어 출시 확인을 분리해 추적한다.

## 공통 계약

### 1. `rating` 저장(Write) 및 비파괴 보존 계약

- **API·DB 스키마 변경 없음**: `watch_logs.rating` 및 `watch_log_history.rating`(`numeric(2,1)`), REST/Sync DTO(`Double rating`)는 그대로 유지한다. 별도 `reaction` 필드를 서버 wire 계약에 추가하지 않는다.
- **신규·명시적 선택 시 표준 저장값**:
  - 상단(`최고예요` / `인생책` · `Excellent` / `Life-changing`, `SATISFIED`) → **`5.0`**
  - 중간(`볼만해요` / `무난해요` · `Worth watching` / `Not bad`, `NEUTRAL`) → **`3.0`**
  - 하단(`아쉬워요` · `Disappointing`, `DISAPPOINTED`) → **`1.0`**
  - 미선택 / 선택 지우기 → **`null`**
- **기존 원시 숫자 비파괴 보존 규칙**:
  - 서버 DB나 로컬 DB에 이미 저장된 `4.5`, `4.0`, `3.5`, `2.5`, `2.0`, `1.5`, `0.5` 등의 값을 일괄 마이그레이션으로 덮어쓰지 않는다(구버전 v1 별점 기록과 `watch_log_history` 스냅샷 보존, 불필요한 `updatedAt` 동기화 폭주 방지).
  - 기존 기록을 수정할 때 사용자가 **느낌 선택 버튼을 직접 클릭해 변경하거나 지우지 않았다면** 기존 `log.rating` 숫자를 그대로 유지한다(현재 Web `RecordFeelings.tsx`·Android `QuickRecordDialog.kt`·Apple `OttlineCommonComponents.swift`가 따르는 비파괴 규칙을 Windows `MainViewModel.cs`·`OttlineRepository.SaveLogLocalFirst`·`ApplyDiscussionReactionLocalFirst`에도 동일하게 적용).
  - 사용자가 느낌 버튼을 명시적으로 클릭해 다시 선택하면 표준값(`5.0` · `3.0` · `1.0` · `null`)으로 저장한다.

### 2. 통일 읽기 버킷(Read Display Bucket) 계약

유효 범위는 **유한 실수 `0 < rating <= 5.0`**이며, 범위를 벗어난 값(`null`, `NaN`, `<= 0`, `> 5.0`)은 **미선택(`null`)**으로 처리한다. IEEE-754 부동소수점 오차를 피하기 위해 `double`/`number` 클라이언트는 `4.49`·`2.99` 허용 오차를, 서버 `BigDecimal`은 정확한 소수(`4.5`, `3.0`) 비교를 사용한다.

| 저장된 `rating` 값 (예시) | 생성 출처 | 통일 표시 버킷 | 한국어 표시 문구 (영상 / 책) | 영어 표시 문구 (영상 / 책) |
| --- | --- | --- | --- | --- |
| `5.0`, **`4.5`** (`rating >= 4.5`, float `>= 4.49`) | v2 표준 상단(`5.0`), **Windows `2.0.0`~`2.0.5` 상단(`4.5`)**, 구 v1 별점 `4.5`·`5.0` | **상단 (`5` / `SATISFIED`)** | `최고예요` / `인생책` | `Excellent` / `Life-changing` |
| `4.0`, `3.5`, `3.0` (`3.0 <= rating < 4.5`, float `>= 2.99`) | v2 표준 중간(`3.0`), 구 v1 별점 `3.0`~`4.0` | **중간 (`3` / `NEUTRAL`)** | `볼만해요` / `무난해요` | `Worth watching` / `Not bad` |
| `2.5`, `2.0`, **`1.5`**, `1.0`, `0.5` (`0 < rating < 3.0`) | v2 표준 하단(`1.0`), **Windows `2.0.0`~`2.0.5` 하단(`1.5`)**, 구 v1 별점 `0.5`~`2.5` | **하단 (`1` / `DISAPPOINTED`)** | `아쉬워요` / `아쉬워요` | `Disappointing` / `Disappointing` |
| `null`, `<= 0`, `> 5.0`, `NaN` | 느낌 미선택 또는 비정상 값 | **미선택 (`null`)** | 표시 안 함 (CSV 빈 셀 `""`) | 표시 안 함 (CSV 빈 셀 `""`) |

- **연말 결산·리포트 대표 포스터 동률 정렬과의 관계**: [`yearEndRecap.ts`](../../apps/web/lib/yearEndRecap.ts#L96-L104), [`AnalyticsService.java`](../../apps/api/src/main/java/com/watchlog/api/service/AnalyticsService.java#L381-L382), [`PersonalReportBuilder`](../../apps/android-native/app/src/main/java/app/ottline/domain/DomainHelpers.kt#L578)의 원시 `bestRating`(`rating >= 3 ? rating : 0`) 정렬 식과 기존 단위 테스트(`DONE + 4.5 > DONE + 4.0 > DONE + 3.0`)는 변경하지 않는다. Windows 신규 저장이 `5.0`으로 통일되면 앞으로 Windows에서 남기는 `최고예요` 기록도 타 플랫폼 `5.0` 기록과 동등한 점수로 비교된다.

### 3. CSV 내보내기 열·셀 값·문구 계약

- **공통 포맷·보안 규칙**:
  - 인코딩: UTF-8 BOM(`\uFEFF`), 줄바꿈: `CRLF`(`\r\n`), 구분자: `,`, RFC 4180 쌍따옴표 이스케이프(`"` → `""`).
  - **수식 주입 방어(4대 플랫폼 공통)**: 문자열 셀 값이 `=`, `+`, `-`, `@`, `\t`, `\r` 중 하나로 시작하면 앞에 작은따옴표 `'`를 붙인다. 숫자 열인 `평점`(`Rating`)은 유효 범위 `0 < rating <= 5.0`의 양수만 `InvariantCulture`(소수점 `.`, 정수일 때 불필요한 `.0` 생략: `5`, `4.5`, `3`, `1.5`, `1`, 미선택은 빈 셀 `""`)로 출력해 스프레드시트 숫자 서식을 유지한다.
- **확정 한·영 열 헤더 및 셀 문구 표 (`DESIGN.md` 용어 · `sentence case` 기준)**

| 플랫폼 | 한국어(`ko`) CSV 열 헤더 순서 | 영어(`en`) CSV 열 헤더 순서 | 셀 값 기준 |
| --- | --- | --- | --- |
| **Web/PWA** (`export.ts`, `messages/{ko,en}.json`) | `날짜,구분,제목,상태,느낌,평점,장소,누구와,플랫폼,메모` (10열; 기존 9열 헤더명 보존 + `느낌` 추가) | `Date,Category,Title,Status,Feeling,Rating,Place,Occasion,Platform,Note` | `날짜`: `YYYY-MM-DD`, `구분`·`상태`·`장소`·`누구와`: 현재 언어 표시 문구, `느낌`: 통일 읽기 버킷 문구(미선택 `""`), `평점`: 원시 숫자(미선택 `""`) |
| **Android** (`DomainHelpers.kt` `CsvExporter`) | `기록일,유형,제목,연도,저자/제작,상태,느낌,평점,플랫폼,장소,상황,시즌,회차,메모` (14열; `평점` 추가) | `Date,Type,Title,Year,Author/Creator,Status,Feeling,Rating,Platform,Place,Occasion,Season,Episode,Note` | `유형`(`영화`·`시리즈`·`책` / `Movie`·`Series`·`Book`)·`상태`·`장소`·`상황`을 내부 enum 코드 대신 현재 언어 표준 문구로 출력, `느낌` + 원시 숫자 `평점` 병기, 줄바꿈 `\r\n` 통일 |
| **Apple 공통** (`DomainHelpers.swift` `CsvExporter`) | `기록일,제목,유형,연도,상태,느낌,평점,플랫폼,장소,상황,메모` (11열; `기록일`·`느낌` 추가, `시청처` → `플랫폼`) | `Date,Title,Type,Year,Status,Feeling,Rating,Platform,Place,Occasion,Note` | 누락된 `기록일`(`YYYY-MM-DD`) 선두 추가, 기존 `평점` 문구 열을 `느낌`(문구) + `평점`(원시 숫자) 2열로 분리, 영상·책 공용 용어 `플랫폼` 적용 |
| **Windows** (`DomainHelpers.cs` `CsvExporter`) | `기록일,제목,유형,상태,느낌,평점,플랫폼,장소,상황,시즌,회차,메모,스포일러,수정본` (14열; `locale` 반영 + `평점` 추가) | `Date,Title,Type,Status,Feeling,Rating,Platform,Place,Occasion,Season,Episode,Note,Spoiler,Revision` | 앱 언어(`ko`/`en`)별 헤더 적용, `유형`·`상태`·`느낌`·`장소`·`상황`을 내부 wire 코드(`SATISFIED`, `DONE`, `HOME`) 대신 현재 언어 표준 문구로 출력, 원시 숫자 `평점`(`Rating`) 병기 |

### 4. 검토한 대안과 결정 근거

1. **읽기 버킷 임계값 대안 비교**
   - **대안 A (채택: `>= 4.5` → 상단, `>= 3.0` → 중간, `0 < r < 3.0` → 하단)**: Windows `2.0.0`~`2.0.5`가 저장한 모든 값(`4.5`, `3.0`, `1.5`)과 표준 v2 값(`5.0`, `3.0`, `1.0`)을 100% 원래 선택한 느낌으로 복원하면서, 기존 Web·Android·Apple 사용자 타임라인에서 구 v1 별점 `4.0`을 `볼만해요` / `무난해요`로 보여 주던 기존 해석과 단위 테스트(`OttlineCoreTest.kt` `4.0 → 무난해요`)를 흔들지 않는다. 구 v1 별점 `4.5`(5점 만점의 90%)가 상단 느낌(`최고예요` / `인생책`)으로 읽히는 것도 사용자 감상 강도와 자연스럽게 부합한다.
   - **대안 B (미채택: Windows 기존 기준 `>= 4.0` → 상단, `>= 2.5` → 중간으로 전 플랫폼 이동)**: 구 v1에서 `4.0`점(무난히 좋음)이나 `2.5`점(절반 이하)을 준 기존 Web·모바일 사용자의 오래된 기록이 갑자기 `인생책`·`볼만해요`로 한 단계씩 상향 표시되어 기존 타임라인 회상 경험이 변한다. Windows v2는 `4.0`이나 `2.5`를 저장한 적이 없으므로 `>= 4.5` / `>= 3.0`만으로 Windows 교차 기기 문제가 완전히 해결된다.
   - **대안 C (미채택: 서버 DB에서 `rating = 4.5`를 일괄 `5.0`으로 마이그레이션 또는 API에 `reaction` 컬럼 신설)**: DB 숫자만으로 구 v1 별점 `4.5`와 Windows v2 `4.5`를 구분할 수 없어 일괄 치환 시 과거 별점 이력이 손상되며, API DTO 변경은 구 설치 바이너리 호환과 동기화 복잡도를 불필요하게 높인다.
2. **CSV 열 구성 대안 비교**
   - **대안 1 (채택: `느낌`/`Feeling` 문구 열 + `평점`/`Rating` 원시 숫자 열 병기)**: 스프레드시트 숫자 정렬·평균 계산 호환, 과거 별점 원시 데이터 무손실 보존, `5.0`(Web)과 `4.5`(기존 Windows)의 동일한 느낌 문구 표시를 모두 충족한다.
   - **대안 2 (미채택: 단일 열에 프리셋은 문구, 비프리셋 `4.5`는 숫자 혼합 출력)**: [#259 본부 2차 검토](https://github.com/chawon/ott/issues/259#issuecomment-7456450985)에서 확인된 대로 같은 `최고예요`가 Web 저장분은 문구, Windows 저장분은 숫자 `4.5`로 갈라지고 스프레드시트 숫자 열 계산도 깨진다.
   - **대안 3 (미채택: 숫자 열을 없애고 문구 열만 제공)**: 기존 Web CSV를 엑셀·시트에서 숫자로 정렬·집계하던 활용 경로가 깨지고 구버전 별점(`4.0`, `3.5`, `2.0` 등)을 내보낼 방법이 사라진다.

## 플랫폼별 반영

| 대상 | 변경과 소스 경로 | 검증 조건 | 상태와 근거 |
| --- | --- | --- | --- |
| API | [`ChatGptTimelineLogDto.java`](../../apps/api/src/main/java/com/watchlog/api/dto/ChatGptTimelineLogDto.java#L28-L32) `feeling(BigDecimal)` 상단 임계값을 `>= 4.5`(유효 범위 `0 < rating <= 5.0`)로 정합화. 일반 REST/Sync DTO·DB 스키마 변경 없음 | `./gradlew test`에서 `5.0`·`4.5`→`5`, `4.0`·`3.0`→`3`, `2.5`·`1.5`·`1.0`→`1`, `null`·`<=0`·`>5`→`null` 단위 테스트 통과 | 대기 ([#263](https://github.com/chawon/ott/issues/263)) |
| Web/PWA | ① [`utils.ts`](../../apps/web/lib/utils.ts#L165-L193) `ratingDisplay`: 유효 범위(`0 < rating <= 5`, `Number.isFinite`) 가드 추가, 임계값 `>= 4.49` → `5` / `>= 2.99` → `3` / 그 외 → `1`, 번역 미주입 영문 fallback 문구 표준화(`Excellent`·`Worth watching`·`Not bad`), ② [`export.ts`](../../apps/web/lib/export.ts#L4-L90) 및 [`ko.json`](../../apps/web/messages/ko.json#L863-L873)·[`en.json`](../../apps/web/messages/en.json#L863-L873) `CSV.feeling`(`느낌` / `Feeling`) 열 추가(`상태`와 `평점` 사이) + 문자열 셀 수식 주입 선두 문자(`=`, `+`, `-`, `@`, `\t`, `\r`) `'` 방어 추가 | Web 빌드·단위 테스트 통과; KO/EN CSV 내보내기에서 `5.0`·`4.5` 모두 `느낌`=`최고예요`/`인생책` 및 `평점`=`5`/`4.5` 숫자 유지, `=SUM(1,2)` 메모 방어 확인; 설치형 PWA 캐시 갱신 후 동일 동작 확인 | 대기 ([#263](https://github.com/chawon/ott/issues/263)) |
| Android | ① [`DomainHelpers.kt`](../../apps/android-native/app/src/main/java/app/ottline/domain/DomainHelpers.kt#L192-L217) `RecordFeelings.resolveFeeling`: 상단 임계값 `rating >= 4.49 -> 5`로 조정(`isPresetScore`의 `5.0, 3.0, 1.0`은 유지해 `4.5` 편집 전 원시값 보존 유지), ② [`DomainHelpers.kt`](../../apps/android-native/app/src/main/java/app/ottline/domain/DomainHelpers.kt#L774-L804) `CsvExporter.buildCsv`: `느낌` 뒤에 원시 숫자 `평점`(`Rating`) 열 추가(14열, 숫자 셀은 `sanitizeCell` 접두사 제외), `유형`·`상태`·`장소`·`상황`을 KO/EN 표시 문구로 출력, 줄바꿈 `\r\n` 적용, ③ [`OttlineCoreTest.kt`](../../apps/android-native/app/src/test/java/app/ottline/OttlineCoreTest.kt#L183-L212) 갱신 | `./gradlew testDebugUnitTest` 통과(`4.5`→`5`, `4.0`→`3`, `1.5`→`1`, KO/EN CSV 14열·수식 방어·숫자 `평점` 검증) | 대기 ([#263](https://github.com/chawon/ott/issues/263)) |
| iPhone | `apple-core` 공통 수정 반영: ① [`DomainHelpers.swift`](../../apps/apple-core/Sources/OttlineCore/Domain/DomainHelpers.swift#L36-L41) `ratingToFeelingValue`: 유효 범위 `0 < r <= 5.0`, `r >= 4.49 -> 3`, `r >= 2.99 -> 2`, 그 외 `1`, ② [`DomainHelpers.swift`](../../apps/apple-core/Sources/OttlineCore/Domain/DomainHelpers.swift#L1501-L1557) `CsvExporter`: `기록일`/`Date`(`YYYY-MM-DD`) 선두 추가, `느낌`/`Feeling`(문구) + `평점`/`Rating`(원시 숫자) 2열 분리, `시청처`→`플랫폼`, 문자열 셀 수식 주입 `'` 방어 추가, ③ [`OttlineCoreTests.swift`](../../apps/ios-native/Tests/OttlineTests/OttlineCoreTests.swift#L12-L33) 및 CSV 테스트 갱신 | iOS 단위 테스트 통과 및 KO/EN CSV 공유 시트 파일 검증 | 대기 ([#263](https://github.com/chawon/ott/issues/263)) |
| iPad | iPhone과 동일(`apple-core` 및 `OttlineApp` 타깃 공유) | iPad 시뮬레이터/실기기에서 `4.5` 기록 표시 및 CSV 내보내기 확인 | 대기 ([#263](https://github.com/chawon/ott/issues/263)) |
| Windows | ① [`DomainHelpers.cs`](../../apps/windows-native/src/Ottline.Core/Domain/DomainHelpers.cs#L177-L197): `ToPayloadValues`를 `(5.0, "SATISFIED")` · `(3.0, "NEUTRAL")` · `(1.0, "DISAPPOINTED")`로 변경하고, `ResolveRecordFeeling`은 로컬 `reaction`이 없을 때 유효 범위 `0 < rating <= 5.0`에서 `>= 4.49` → `SATISFIED`, `>= 2.99` → `NEUTRAL`, 그 외 → `DISAPPOINTED`로 통일(기존 로컬 SQLite에 `reaction="SATISFIED"`와 `rating=4.5`가 함께 있는 행도 동일하게 `SATISFIED`로 해석), ② [`OttlineRepository.cs`](../../apps/windows-native/src/Ottline.Core/Data/OttlineRepository.cs#L1395-L1528) 및 [`MainViewModel.cs`](../../apps/windows-native/src/Ottline.App/ViewModels/MainViewModel.cs#L2618-L2702): 기존 기록 편집·`함께` 반응 갱신 시 사용자가 느낌을 명시적으로 변경하지 않았으면 기존 `existing.Rating` 원시값 보존, ③ [`DomainHelpers.cs`](../../apps/windows-native/src/Ottline.Core/Domain/DomainHelpers.cs#L794-L840) `CsvExporter.ExportLogsToCsv(logs, locale)` 및 [`MainWindow.xaml.cs`](../../apps/windows-native/src/Ottline.App/MainWindow.xaml.cs#L704): KO/EN 헤더·표시 문구 적용 및 원시 숫자 `평점`/`Rating` 열 추가(14열) | `dotnet test` 통과(`ToPayloadValues` `5.0/3.0/1.0`, 비파괴 편집 `4.0`/`4.5` 보존, `sync/push` payload, KO/EN CSV 14열 및 수식 주입 방어 검증) | 대기 ([#263](https://github.com/chawon/ott/issues/263)) |
| macOS | `apple-core` 공통 `RecordFeelings`·`CsvExporter` 반영([`MacMySpaceAndDialogs.swift`](../../apps/macos-native/Sources/OttlineMacApp/UI/MacMySpaceAndDialogs.swift#L515)에서 동일 `CsvExporter.buildCsv` 호출) | macOS 빌드·테스트 및 KO/EN CSV 파일 저장 검증 | 대기 ([#263](https://github.com/chawon/ott/issues/263)) |
| 확장 프로그램 (Chrome·Edge·Whale) | 영향 없음 (`rating` 저장·해석 및 CSV 내보내기 기능 미포함) | 해당 없음 | 명시적 미지원 |
| 토스 인앱 | 현재 별도 번들에 CSV 내보내기 없음. 추후 토스 번들 갱신 시 Web과 동일한 `ratingDisplay` 임계값(`>= 4.49`) 적용 | 토스 번들 후속 갱신 시 확인 ([채널 전략](v2-channel-strategy.md)) | 보류 (채널 전략 따름) |
| ChatGPT 앱 (미운영·읽기 전용 범위 확인) | 현재 미운영 채널이나 서버 `ChatGptTimelineLogDto` 및 Web MCP 래퍼([`mcpServer.ts`](../../apps/web/lib/chatgpt/mcpServer.ts#L74-L85)는 API의 `{1, 3, 5}` 버킷 응답을 그대로 사용)가 API 항목 수정으로 자동 정합됨 | API 단위 테스트로 `{1, 3, 5, null}` 직렬화 확인 | 대기 (API 항목에 포함) |

## 출시와 복구

- **선행 변경과 적용 순서**
  1. DB 마이그레이션이나 API wire 스키마 변경이 없으므로 **각 플랫폼이 독립적으로 병렬 구현·출시할 수 있다**.
  2. 권장 반영 순서는 **① Web/PWA(및 API `ChatGptTimelineLogDto`) → ② Windows → ③ Android · Apple(iOS/iPadOS/macOS)**이다.
     - Web/PWA가 읽기 버킷(`>= 4.49`)을 먼저 배포하면, 아직 구버전 Windows(`2.0.5.0` 이하)를 쓰는 사용자의 기존·신규 `4.5` 기록도 웹에서 즉시 `최고예요` / `인생책`으로 정상 표시된다.
     - Windows 새 버전이 배포되기 전에 구 Windows 설치판이 새 Web/모바일의 `5.0`·`3.0`·`1.0`을 pull하더라도 기존 Windows 읽기 식(`>= 4.0` · `>= 2.5` · `> 0`)에서 동일한 3단계 느낌으로 동작한다.
  3. 본부에서 이미 발행한 문구 정합 실행 카드([#264](https://github.com/chawon/ott/issues/264)~[#267](https://github.com/chawon/ott/issues/267))와 같은 스토어 릴리스에 묶을지, 별도 후속 PR로 나눌지는 각 플랫폼의 현재 작업 진행 상태에 맞춰 본부가 조정한다.
- **배포 SHA·스토어 버전·검증 기록란 (구현 후 갱신)**
  - API / Web 배포 SHA: 미반영 (구현·검증 후 전체 SHA 기록)
  - Windows Microsoft Store 버전: 미반영 (`2.0.5.0` 이후 차기 버전 기록)
  - Android Google Play 버전: 미반영
  - Apple App Store (iOS/iPadOS/macOS) 버전: 미반영
- **기존 데이터 보존, 되돌리는 조건과 방법, 남은 확인**
  - **데이터 보존**: 서버 `watch_logs`·`watch_log_history`와 각 앱 로컬 DB의 기존 `rating` 숫자를 일괄 변경하지 않으므로, 어느 시점에 앱이나 웹을 이전 이미지로 롤백하더라도 원본 기록·수정 이력·기기 연결 ID 손실이 없다.
  - **되돌리는 방법**: Web/API는 이전 검증된 `main` SHA 이미지로 재배포하고, 네이티브 앱은 해당 커밋 revert 후 다음 스토어 패치로 되돌릴 수 있다(새 Windows가 저장한 `5.0`·`3.0`·`1.0`은 되돌린 뒤에도 모든 플랫폼에서 유효한 표준 점수다).
  - **남은 실기기·실사용 확인**: Windows 공개판 업데이트 후 기존 `4.5` 로컬 기록의 동기화·표시 유지, Excel(Windows/macOS)·Apple Numbers·Google Sheets에서 한국어·영어 CSV 열림(한글 인코딩·숫자 `평점` 평균 수식·수식 주입 방어) 확인.

## 출시 후 개선 판단

- **확인 구간과 점검 방법**
  - 각 플랫폼 배포·스토어 공개 후 **14일 동안** [`/admin/feedback`](../product-contracts.md#feedback)(내 문의함)의 기록 동기화·느낌 표시·CSV 내보내기 관련 사용자 문의를 확인한다(운영자·테스트 계정이 남긴 점검 문의는 제외). CSV 파일 생성은 로컬 동작이므로 별도 개인 식별 로그나 파일 내용 집계를 수집하지 않는다.
- **유지·추가 개선·되돌림 조건과 다음 검토 시점**
  - **유지 조건**: 다중 기기 동기화 시 Windows·Web·모바일 간 느낌 강등(`최고예요` → `볼만해요`) 제보 0건 및 Excel/Sheets/Numbers에서 숫자 `평점` 계산·한글 열림 이상 0건.
  - **추가 개선 검토 조건**: CSV에 도서 `ISBN`이나 시리즈·책 보조 열을 전 플랫폼 동일 순서로 완전히 통일해 달라는 사용자 요청 또는 가져오기(Import) 기획 수요가 확인될 때 별도 변경안으로 검토한다.
  - **다음 검토 시점**: Web 및 4대 네이티브 스토어 차기 버전 공개 완료 후 첫 주간 점검.
