# ottline v2 후속 작업

개편 이후 작업의 착수점이다. 각 항목을 진행할 때 연결된 코드와 PR의 최신 상태를 확인하고, 완료한 결과와 다음 확인을 이 문서 또는 해당 변경안에 남긴다.

## 2026-11-22 Web·API 운영 반영

PR #145·#150·#151·#152·#153을 `c693fd8`로 병합해 API → 실제 API 확인 → 같은 SHA Web 순서로 배포했다. 함께 상세 초기 상태·큰 화면 2단·큐레이터 종료, iPad/Android 태블릿 표기, Apple 서비스 안내·ChatGPT 노출 제외와 추천 복구를 포함한다. [통합 검증·운영 근거](../web-api-rollout-2026-11-22.md)를 따른다. 실제 설치형 PWA·Mac 설치판 연결·공개 앱의 기기 표기는 각 담당 카드의 남은 검증으로 유지한다. 기존 계정 등록의 고아 기록 귀속 문제는 [별도 API #155](https://github.com/chawon/ott/issues/155)다.

## 1. Windows 서버 계정 삭제 수정

Windows의 서버 계정 삭제에서 요청 경로와 실패 처리의 불일치가 확인됐다. [삭제 정책과 증거](../../wiki/pages/features/delete-sync.md#windows-확인-사항)

- 소스는 [Windows API 클라이언트](../../apps/windows-native/src/Ottline.Core/Remote/OttlineApiClient.cs), [Windows 저장소](../../apps/windows-native/src/Ottline.Core/Data/OttlineRepository.cs), [설정 ViewModel](../../apps/windows-native/src/Ottline.App/ViewModels/MainViewModel.cs)이다. `DELETE /api/auth/account`를 호출하고 서버 성공(2xx)을 확인한 뒤에 로컬 초기화와 성공 안내를 실행한다.
- HTTP 오류와 네트워크 실패에는 로컬 기록·이력·미동기화 변경(`outbox`)·연결 상태가 보존돼야 한다. 성공 시 초기화와 안내, 실패 시 보존과 재시도를 테스트용 계정 또는 모의 API로 확인한다.
- [Windows 개발 가이드](../../apps/windows-native/README.md)의 테스트와 패키지 검증을 사용한다. 코드 병합, 스토어 업데이트와 설치 확인을 각각 기록한다.

### 진행 현황 (`2026-11-23`)

- **PR / 병합 커밋**: [PR #140](https://github.com/chawon/ott/pull/140) 병합 완료 (`main` `1fb24ee`, 코드 커밋 `e8b9f24`, 기준 `e93f3e4`)
- **구현 완료**:
  - `OttlineApiClient.DeleteServerAccountAsync()` 요청 경로를 `DELETE /api/auth/account`로 수정하고 구조화된 결과(`Deleted` / `NotConnected` / `HttpError` / `NetworkError`) 반환, 미연결(`UserId`/`DeviceId` 누락) 가드 및 예외 처리 추가 (`UnlinkDeviceAsync`도 `DELETE /api/auth/devices/{id}`로 정정)
  - `OttlineRepository.DeleteServerAccountAsync()`에서 서버 2xx 응답 확인 후에만 로컬 DB(`logs`, `log_history`, `titles`, `outbox`)와 계정·프로필·동기화 설정을 초기화하고 새 `DeviceId` 발급(언어·테마 등 기기 환경설정은 유지); HTTP 오류·네트워크 실패 시 모든 로컬 데이터와 연결 상태 보존
  - `MainViewModel`·`MainWindow`에 미연결/진행 중 버튼 비활성화(`CanDeleteServerAccount`), 중복 실행 방지, 한·영 확인 대화상자 및 성공·실패(보존 및 재시도 안내) 토스트 반영
- **완료한 검증 및 스토어 제출**:
  - **단위·모의 API 테스트 (`Ottline.Tests`)**: 모의 `HttpMessageHandler` 테스트 5건 추가 포함 **19/19 통과** (성공 `200`/`204`, HTTP 오류 `401`/`404`/`500` 보존+재시도, `HttpRequestException`/타임아웃 보존+재시도, 미연결 계정 무호출 보존, `UnlinkDevice` 경로)
  - **GitHub Actions (`Native Windows CI`)**: PR #140 Run [`44696668066`](https://github.com/chawon/ott/actions/runs/44696668066) 및 `main` (`1fb24ee`) Run [`44697026662`](https://github.com/chawon/ott/actions/runs/44697026662) 모두 성공
  - **Microsoft Store 제출 (`v2.0.1.0`)**: `main` `1fb24ee`에서 `ottline-2.0.1.0.msixbundle` (`x64` `81.42 MB` + `arm64` `77.48 MB`, 총 `158.90 MB`, SHA-256 `6F450DDC0E664EC8FF33CF1579DD0815FBFB6793013AB132C2B9A5A5C6B114B2`) 빌드·검증 후 Partner Center `9NSVNZGDMGF5`에 제출 완료 — Submission ID `1152921505702457337`, 11월 20일 제출 당시 `Certification` (`Errors: 0`, `Desktop` 전용)
  - **11월 23일 공개 확인.** 한국·미국 Microsoft Store 카탈로그에서 `2.0.1.0` x64·arm64 패키지를 확인했다. [제품과 카탈로그 근거](../../wiki/pages/platforms/ms-store.md)
  - **11월 23일 스토어 설치판 실기기 검증 완료.** Microsoft Store 공개 패키지 `ChawonLee.ottline_2.0.1.0_arm64__ry7416pek43sa` 업데이트 후 온라인 `서버 데이터 전체 삭제` 성공·로컬 초기화와 오프라인 실패 시 로컬 기록·연결 상태 보존을 사용자 실기기에서 확인했다. Project 카드(`Windows 계정 삭제 요청과 실패 처리 수정`)를 **`완료`**로 전환했다.
- **남은 확인**: 없음 (`v2.0.1.0` 공개 게시 및 스토어 설치판 실기기 검증 완료)

### Windows 후속 기능 통합 반영 (`2026-11-22`, 차기 `v2.0.2.0` 후보)

- **PR / 병합 커밋**: [PR #156](https://github.com/chawon/ott/pull/156) 병합 완료 (`main` `b6baa17`, 순차 커밋 `38deac2` · `2800702` · `c50b6c5` · `ce860a9`)
- **반영 내용**:
  - **내 미래는? 15초 제한·복구 (`#142` · 카드 `312248008`)**: 요청별 타임아웃(기본 15s / `/state` 15s / `/generate` 60s), 계정·언어별 `(RequestId, BaselineGenerationId)` 영속 복구, 더블탭 병합, `202`/일시 네트워크 장애 폴링, 기존 추천 보존 및 한/영 상태 안내.
  - **함께 큐레이터 제거 (카드 `313279209`)**: 큐레이터 배너, `/api/curated-contents` 조회, 하드코딩 기본 질문 fallback 전면 제거.
  - **함께 2단 목록·상세 (카드 `313285008`)**: `TogetherSpreadCoordinator` 기반 `>= 980px` 2단 독립 스크롤 / `< 980px`(`MinWidth=800`) 단일 전환(선택·검색·정렬 유지), 빠른 A→B 선택 시퀀스·취소 가드, `GET /api/discussions/{id}` · `GET /reactions/me` · `PUT /reactions` · `POST /comments`(`syncLog`) 서버 계약 정합성 보강 및 딥링크 지원.
  - **공통 5종 풋터 및 앱 내 안내 화면**: 전 탭 공통 풋터(`기록 가이드 · 서비스 소개 · 자주 묻는 질문 · 개인정보처리방침 · 문의하기`) 및 앱 내 4종 안내 화면(+ 내 문의함) 구현.
- **완료한 검증**:
  - **단위·모의 API (`Ottline.Tests`, Release)**: **43/43 통과** (`0 warnings, 0 errors`).
  - **GitHub Actions (`Native Windows CI`)**: PR #156 Run [`44999550244`](https://github.com/chawon/ott/actions/runs/44999550244) 및 `main` (`b6baa17`) Run [`45000851496`](https://github.com/chawon/ott/actions/runs/45000851496) 모두 통과.
  - **운영 API(`https://ottline.app`) 임시 계정 실측**: 추천 생성 `quota.used 0→1` (`9995ms`), 응답 유실+재시작 복구 `1→2` (`8550ms`, 중복 차감 0), 동일 `requestId` 멱등성 `3→3`, 함께 46건 조회(`/api/curated-contents` 0호출)·`PUT /reactions` ON→OFF 확인 후 `DeleteServerAccountAsync()` (`HTTP 200`)로 임시 계정 정리 완료.
  - **패키지·실행 검증**: `x64`+`arm64` MSIXBundle(`159.02 MB`, SHA-256 `1D3697AB30C8A83FA9128FBF7E39A2B162D479FD10DFCC7A9CD9FC52099B45B2`) 무결성 검증 및 `win-arm64` 실앱 실행 사용자 검수 통과.
- **남은 확인**:
  - **Microsoft Store `v2.0.2.0` 심사 제출 완료 (`2026-11-23`)**: [PR #168](https://github.com/chawon/ott/pull/168)([#161](https://github.com/chawon/ott/issues/161))을 `main` `fa09d2e`(코드 `be854a4`)로 병합하고 `main` `Native Windows CI`([`45116276550`](https://github.com/chawon/ott/actions/runs/45116276550), `Ottline.Tests` **59/59**)·운영 API 임시 계정 실검증(7/7, `DELETE /api/auth/account` HTTP 200 정리)을 통과한 뒤, PR #156 + PR #168 통합본 `ottline-2.0.2.0.msixbundle`(`x64` `81.50 MB` + `arm64` `77.56 MB`, 총 `159.06 MB`, SHA-256 `C4622C9CEE02D199B2FA835B1C5199E5BC0DEC7A36E8721568B75787626DD24A`)을 Partner Center `9NSVNZGDMGF5`에 제출했다(Submission ID **`1152921505702478292`**, 상태 **`Certification`**, `Errors: 0`).
  - **11월 23일 본부 검증.** `fa09d2e`의 격리 DB에서 구버전 `local-log:…`와 그 정식 ID가 같은 감상 기록을 가리킬 때, 서버 삭제 후에도 Windows 활성 기록이 1건 남고 복구 완료 표시와 커서가 저장됐다. 다음 증분 동기화 후에도 1건이 남았다. 정식 ID 대조군은 통과했다. [#161 재현 결과](https://github.com/chawon/ott/issues/161#issuecomment-7092864246)
  - **후속 `2.0.3.0` 후보.** Windows 담당은 `fix/windows-legacy-delete-reconcile`의 `d23a56c`([PR #172](https://github.com/chawon/ott/pull/172), 기준 `85e6f23`)로 로컬 MSIX를 빌드했다. Windows CI 63건과 본부의 기존 재현 2건·담당 회귀 4건이 통과했다. 최초 복구와 이미 복구를 끝낸 설치판 모두에서 삭제가 적용됐다. [Windows CI](https://github.com/chawon/ott/actions/runs/45132795005) · [패키지 검증](https://github.com/chawon/ott/issues/161#issuecomment-7094633513)
  - **11월 25일 후보 병합.** 삭제와 동시에 편집한 감상의 전송·기존 이력 보존을 확인했다. `2.0.3.0` 후보가 `main` `7154328`에 병합됐고 x64·arm64 MSIX 검증을 통과했다. [본부 재검토](https://github.com/chawon/ott/pull/172#pullrequestreview-6053103163) · [main CI](https://github.com/chawon/ott/actions/runs/45615633182)
  - **Microsoft Store `v2.0.3.0` 심사 제출 완료 (`2026-11-26`)**: `v2.0.2.0`(`1152921505702478292`) `Published` 공개 확인 후, [PR #172](https://github.com/chawon/ott/pull/172) 병합본 `main` `7154328`(코드 `83cfa65`, 작업 시점 `main` `c44fc94`, `Ottline.Tests` **65/65**, `main` CI [`45615633182`](https://github.com/chawon/ott/actions/runs/45615633182))에서 빌드·검증한 `ottline-2.0.3.0.msixbundle`(`x64` `81.50 MB`, SHA-256 `2605CED75E081BA355F920802969375D1FB06F21459DBB2E700CA7A7417B5C4B` + `arm64` `77.56 MB`, SHA-256 `F390F3344C007179768304E2AC1ACB232705952009EEAFB2B861B984702C635D`, 총 `159.06 MB`, SHA-256 `6BDFFA58CB6EE063AFA268F24776DD72232D2407293EB3600A288941B5902E22`)을 Partner Center `9NSVNZGDMGF5`에 제출했다(Submission ID **`1152921505702511198`**, 상태 **`Certification`**, `Errors: 0`, `Desktop` 전용).
  - **11월 28일 공개·설치 확인.** 한국·미국 카탈로그의 `2.0.3.0`(x64·arm64)과 본부 ARM64 기기의 Store 설치판 업데이트를 확인했다. 기존 기록과 이력이 남고 새 감상이 모바일·웹에 한 번씩 반영되는지 확인하는 작업은 #161에서 이어간다. 함께 2단·큐레이터 제거·추천 복구도 공개 설치판에서 확인할 항목이다. [공개·설치 근거](../../wiki/pages/platforms/ms-store.md) · [#161 인수 조건](https://github.com/chawon/ott/issues/161#issuecomment-7181905935)
  - **Microsoft Store `v2.0.4.0` 심사 제출 완료 (`2026-11-28` 제출 · `2026-11-29` `Certification` 확인)**: `2.0.3.0` 실기기 교차 동기화에서 확인된 타임라인·창 활성화 자동 동기화 누락과 빠른 기록 입력 UX 5종([#185](https://github.com/chawon/ott/issues/185)), 그리고 `오티티라인` 키워드·v2 한·영 스토어 등록정보 정비([#187](https://github.com/chawon/ott/issues/187))를 [PR #186](https://github.com/chawon/ott/pull/186)으로 `main` `e333197`(본부 보강 `5f159dc`·`81e1e32` 포함, `main` CI [`46150384221`](https://github.com/chawon/ott/actions/runs/46150384221), `Ottline.Tests` **73/73**)에 병합한 뒤, `ottline-2.0.4.0.msixbundle`(`x64` `81.51 MB`, SHA-256 `AEC33B9757159BDBB87070A8E7314173919BA6B7402A282B6703EC61A218DA6E` + `arm64` `77.56 MB`, SHA-256 `D96025677C72CF14DB4BBC05A508AE6CC93A6D41A28B0E8F9496685D7D880D44`, 총 `159.07 MB`, SHA-256 `309D01AA6B049A57B333BE06DCD0EB709B3057F97869776EF8ABAAF0DA676CD6`)을 `-ApplyDefaultListing`과 함께 Partner Center `9NSVNZGDMGF5`에 제출했다(Submission ID **`1152921505702533827`**, 상태 **`Certification`**, `Errors: 0`, `Desktop` 전용, KO 키워드 7/7 `오티티라인` 포함 및 한·영 설명 반영 확인).
  - **12월 1~2일 공개 및 12월 6일 실기기 검증 완료 (`#161` 종결).** Partner Center 제출 `1152921505702533827`이 12월 1일 `Pass with required fix`(정책 `10.1.1.1`: 다음 제출 시 `BaseListing.Title`의 설명형 부제를 제거해 `ottline`으로 정리 필요)로 통과해 12월 2일 한국·미국 Microsoft Store(`ChawonLee.ottline_2.0.4.0_neutral_~_ry7416pek43sa`, `ottline(오티티라인)` 설명 포함)에 `Published` 공개됐다. 12월 6일 ARM64 Store 정식 설치판(`ChawonLee.ottline` `2.0.4.0`, `SignatureKind: Store`)에서 `2.0.3.0 → 2.0.4.0` 업데이트 후 기존 기록·수정 이력 보존, Windows↔Android 양방향 자동 교차 동기화(수동 `지금 동기화` 없이 타임라인·창 복귀 자동 pull), 빠른 기록 UX 및 함께 2단·큐레이터 미노출을 확인해 `#161`을 완료로 종결했다. 차기 작업은 [#238](https://github.com/chawon/ott/issues/238)과 차기 스토어 제출 시 제목 `ottline` 정리로 이어간다. [#161 종결](https://github.com/chawon/ott/issues/161#issuecomment-7453770405)

## 2. Apple v2 업데이트 검증

[PR #137](https://github.com/chawon/ott/pull/137) 병합 완료 (`main` `d0844fc`, 코드 HEAD `2634fdc`). `2026-11-22` 사용자가 **macOS·iOS·iPadOS 출시 완료**를 확인했다. 제출 버전은 모두 **`2.0.0 (27)`**이며, 기존 설치판 업데이트·스토어 설치판 연결 검증과 가이드 반영은 아래 담당 업무에서 이어간다.

### 출시 완료와 후속 담당 업무 (`2026-11-22`)

- [출시 완료 카드](https://github.com/users/chawon/projects/1/views/2?pane=issue&itemId=313827691)는 완료로 기록한다. [Apple 한국 공개 조회](https://itunes.apple.com/lookup?id=6780318110&country=kr&entity=software)에서도 iOS `2.0.0`, `iosUniversal`, 공개 시각 `2026-11-22 08:11 KST`를 확인했다. 공개 조회에 없는 빌드 번호와 macOS 출시 여부는 제출 기록과 사용자 확인을 각각 근거로 삼는다.
- 설치 링크는 [iPhone·iPad App Store](https://apps.apple.com/app/id6780318110)와 [Mac App Store](https://apps.apple.com/app/id6780318110?platform=mac)다. 동일 Apple ID `6780318110`이며 최소 지원은 iOS/iPadOS `16.0`, macOS `14.0`이다.

| 담당 역할 | 남은 업무와 완료 조건 | 프로젝트 카드 |
| --- | --- | --- |
| Web/PWA 담당 | 한국어·영어 서비스 소개(`/about`)와 관련 가이드에 macOS·iPhone·iPad, 스토어 링크와 연결 코드로 기록 이어쓰기 안내를 반영한다. Web의 macOS 열기·설치 분기는 스토어 설치판 인수 검증과 맞춘다. PR·CI·공개 Web 배포 확인을 남긴다. | [서비스 소개·가이드 반영](https://github.com/users/chawon/projects/1/views/2?pane=issue&itemId=313827749) |
| Apple 공통 담당 | 기존 Expo `1.0.4`에서 공개 SwiftUI 앱으로 업데이트할 때 계정·기록·미동기화 변경을 보존하는지 iPhone·iPad에서 확인하고 macOS 결과를 취합한다. | [출시 후 업데이트·데이터 보존 검증](https://github.com/users/chawon/projects/1/views/2?pane=issue&itemId=312000240) |
| macOS 담당 | Mac App Store 설치판에서 Safari·Chrome 이어받기(`?native_handoff=1` → `ottline://open?handoff=1`), `ottline://quick`과 제목·플랫폼 전달을 검증한다. 실제 설치 출처·빌드·OS·브라우저 결과를 남긴다. | [Mac 설치판 연결 검증](https://github.com/users/chawon/projects/1/views/2?pane=issue&itemId=313827720) |
| 브라우저 확장 담당 | Chrome·Edge·Whale의 기존 스토어 설치판에서 Web → Windows 및 macOS 빠른 기록 전달과 게시 버전을 확인한다. | [확장 연결·스토어 갱신](https://github.com/users/chawon/projects/1/views/2?pane=issue&itemId=312000267) |
| Apple 공통 담당·iOS 담당 | 공개 `2.0.1`을 설치한 iPhone·iPad·Mac에서 큐레이터 제거를 확인한다. iPad 담당은 가로·세로와 Split View 전환 시 목록 선택·상세가 유지되는지 확인한다. | [Apple 큐레이터 제거](https://github.com/users/chawon/projects/1/views/2?pane=issue&itemId=313279211) · [iPad 함께 2단 점검](https://github.com/users/chawon/projects/1/views/2?pane=issue&itemId=313285015) |

공개 서비스 가이드의 Apple 안내는 [11월 22일 Web 배포](../web-api-rollout-2026-11-22.md)에 반영했다. macOS 담당은 Safari·Chrome에서 기존 기록을 이어받는지 확인해 Web/PWA 담당과 결과를 공유한다. 아래 운영 API 검증에서 추천 생성 1회 차감과 같은 요청 재시도 시 추가 차감 0회를 확인했다. 공개 앱에서 응답 유실 후 복구하는 동작은 Apple 담당이 검증한다. [Apple 추천 복구 카드](https://github.com/users/chawon/projects/1/views/2?pane=issue&itemId=312248018)

### iOS / iPadOS · macOS 진행 현황 (`2026-11-21`)

- **PR / 병합 커밋**: [PR #137](https://github.com/chawon/ott/pull/137) 병합 완료 (`main` `d0844fc`, 제출 기준 커밋 `2634fdc`)
- **주요 반영 내역**:
  - 공용 `OttlineCore`: `ObservableObject` 메인 스레드 비동기 통합 발행(`AppPreferences`·`OttlineRepository` AB-BA 데드락 방지), 미래의 타임라인 90초 타임아웃·언어별 `requestId` 복구(`#142`), 2단계 포스터 캐시(`NSCache` + 디스크 LRU), 커스텀 드롭다운(`OttlineSelectDropdown`), `QuickRecordSheet` 초기 상태 즉시 반영 및 macOS 포커스 점프 방지
  - iOS / iPadOS(`apps/ios-native`): 최소 지원 OS `iOS 16.0` 하향, 온디바이스 즉시 공유 카드, 도킹 하단 바, arm64 Debug 스택 오버플로우 해결(`OttlineDeferredSection`), iPad `서가` 중복·iPhone 영어 `Together` 필터 잘림 수정
  - macOS(`apps/macos-native`): **App Sandbox**(`com.apple.security.app-sandbox`) 활성화 및 검증, 온디바이스 즉시 공유 카드(`1080×1920` / `1080×1350`), 전 메뉴 `1280px` 폭 통일 및 2컬럼 작품 상세, 인트로 스플래시, `함께` 내부 스크롤바 정리, 웹 기준 가이드·소개·FAQ·개인정보·문의함 5종 페이지 구현
- **완료한 검증 및 스토어 제출**:
  - **단위 테스트**: `OttlineTests` (iOS) **18/18 통과**, `OttlineMacTests` (macOS App Sandbox 서명 환경) **5/5 통과**
  - **GitHub Actions CI**: `Native iOS v2 CI (SwiftUI)` Run [`44897582945`](https://github.com/chawon/ott/actions/runs/44897582945) · `Native macOS v2 CI (SwiftUI)` Run [`44897582916`](https://github.com/chawon/ott/actions/runs/44897582916) 모두 통과
  - **실기기 검증**: iPhone X (`iOS 16.7.16`), iPad 10세대, macOS(App Sandbox 빌드)에서 핵심 흐름·공유 카드·UI 확인 완료
  - **App Store 제출 (`2.0.0`, build `27`)**:
    - **iOS / iPadOS**: `app.ottline` `2.0.0 (27)`(`MinimumOSVersion 16.0`, Widget·Share 익스텐션 포함) 업로드 및 한·영 스크린샷(iPhone 6.3" / iPad 13")·ASO 제목/부제 반영 후 **심사 제출 완료**
    - **macOS**: `app.ottline` (`id6780318110` macOS 플랫폼 신규 추가) `2.0.0 (27)`(`LSMinimumSystemVersion 14.0`, App Sandbox Release 권한 검증) 업로드 및 한·영 스크린샷(`2560×1600` 각 5장)·심사 메모 입력 후 **최초 심사 제출 완료**
- **당시 남은 확인의 인계**: 심사·공개 대기는 `2026-11-22` 사용자 출시 확인으로 갱신했다. 공개 스토어판 업데이트·macOS 연결·웹/확장 활성화는 위 출시 후 담당 업무에서 추적한다. [macOS 플랫폼 상태](../../wiki/pages/platforms/macos-native.md)

### iOS / iPadOS · macOS `2.0.1 (28)` 후속 통합 반영 (`2026-11-23`)

- **PR / 병합 커밋**: [PR #173](https://github.com/chawon/ott/pull/173) 병합 완료 (`main` `5567dd5`, 코드 커밋 `49e62c3`)
- **주요 반영 내역**:
  - **서버 계정 삭제 실패 보존 ([#163](https://github.com/chawon/ott/issues/163))**: `OttlineRepository.deleteServerAccountAndLocalData()`에 미연결(`not_connected`) 가드 및 `performServerAccountDeletion(locale:)` 결과를 추가하고 `MySpaceScreen.swift`·`MacMySpaceAndDialogs.swift`의 `try?`를 제거했다. HTTP 오류(`401`/`404`/`500`)·오프라인 시 로컬 DB·연결 정보·`devices`·프로필 상태를 보존하고 시트 내 KO/EN 오류/재시도 안내를 표시하며, 서버 2xx 성공 확인 후에만 초기화·성공 토스트를 실행한다.
  - **함께 AI 큐레이터 제거 (카드 `313279211`)**: iPhone·iPad(`TogetherScreen.swift`), macOS(`MacTimelineAndTogetherViews.swift`), `OttlineCore`(`CuratedContentItem`, `getCuratedContents`)의 큐레이터 UI·상태·조회 호출을 전면 제거하고 정적 CI 차단 가드를 추가했다. 구 Expo(`apps/native`)에는 큐레이터 미탑재를 확인했다.
  - **iPad·macOS 함께 2단 정합성 및 동반 보강 (카드 `313285015` + `#163`)**: 공용 `TogetherFilterSort`·`TogetherReactionGuard` 도입, iPad 가로·세로/Split View(`>= 700pt` 2단 ↔ 단일) 선택 연속성 및 직접 상세 링크 진입 지원, macOS `MacTogetherSpreadView` 종류 필터·정렬·검색 초기화·`CommentsPanelView.id(disc.id)`·반응 레이스 가드·신고·오류/재시도 보강, `PublicDiscussionDetailScreen` `404` vs 일반 오류 구분 및 `CommentsPanelView` 취소 가드·재시도를 반영했다.
  - **macOS 데스크톱 위젯 (`OttlineMacWidgetExtension`, `app.ottline.MacWidget`)**: App Sandbox + App Group(`3Z9ULN66D4.group.app.ottline`) 기반 `.systemSmall`·`.systemMedium`·`.systemLarge` 위젯과 `ottline://title/<id>`·`ottline://public/<id>` 딥링크 파싱을 추가하고, `macOS 15.8.3` 실기기에서 `chronod`·`NotificationCenter` 갤러리 등록·실시간 타임라인 렌더링·사용자 확인을 마쳤다.
- **완료한 검증 및 App Store Connect 업로드**:
  - **정적 계약·단위 테스트**: `verify-ios-project.sh`·`verify-macos-project.sh` 통과, `OttlineTests` **20/20 통과**, `OttlineMacTests` **6/6 통과**.
  - **GitHub Actions CI**: PR #173 [Native iOS v2 CI `45183376281`](https://github.com/chawon/ott/actions/runs/45183376281) · [Native macOS v2 CI `45183376159`](https://github.com/chawon/ott/actions/runs/45183376159) 성공, `main` (`5567dd5`) [Native macOS v2 CI `45190943508`](https://github.com/chawon/ott/actions/runs/45190943508) 6/6 및 [iOS CI `45190943521`](https://github.com/chawon/ott/actions/runs/45190943521) 20/20 통과.
  - **운영 API(`https://ottline.app`) 격리 계정 실측**: `GET /api/curated-contents` KO/EN `200 []`, `#147` 기기 표기 `[('iPad App', 'iPadOS'), ('macOS App', 'macOS')]`, `#142` `내 미래는?` `quota.used 0→1` (`10445ms`, `items=6`)·동일 `requestId` 멱등 재시도 `1→1` (`653ms`, `+0` 차감)·`/state` 복구·EN 로케일 격리(`hasBatch=false`) 확인 후 `DELETE /api/auth/account` (`200`, `222ms`)로 임시 계정 정리 완료.
  - **Mac App Store `2.0.0 (27)` 설치판 확인 (`/Applications/ottline.app`, `_MASReceipt`, `macOS 15.8.3`)**: `NSWorkspace` URL 해석 및 `ottline://quick?quick=1&title=Dune&platform=Netflix&type=video` 프로토콜 기동 확인.
  - **App Store Connect 업로드 및 심사 제출 (`2.0.1`, build `28`)**: `Ottline 2.0.1 (28).xcarchive`(`OttlineApp.ipa`, `EXPORT SUCCEEDED`) 및 `OttlineMac 2.0.1 (28).xcarchive`(`ottline.pkg`, `OttlineMacWidgetExtension` 포함, `EXPORT SUCCEEDED`) 모두 업로드 후 **iOS/iPadOS·macOS `2.0.1 (28)` 심사 제출 완료**(`2026-11-23 23:22 KST`, `Waiting for Review`).
  - **11월 24일 공개 확인.** 한국·미국 스토어의 `2.0.1` 버전 기록은 Mac 06:09 KST, iPhone·iPad 08:25 KST다. [한국 Mac](https://apps.apple.com/kr/app/id6780318110?platform=mac) · [미국 Mac](https://apps.apple.com/us/app/id6780318110?platform=mac) · [iPhone](https://apps.apple.com/kr/app/id6780318110) · [iPad](https://apps.apple.com/us/app/id6780318110?platform=ipad)
  - **11월 29일 시뮬레이터 + 운영 API 실검증 (`2.0.1 (28)` 동일 소스 `49e62c3`, `main` `e333197` 기준 Apple diff `0`줄).** `iPhone 17 Pro`(`iOS 26.3`)·`iPad Pro 11-inch (M5)`(`iPadOS 26.3`) 시뮬레이터와 `macOS 15.8.3`에서 `OttlineTests` **20/20**·`OttlineMacTests` **6/6**을 재확인하고, 격리 테스트 계정으로 실제 운영 API(`https://ottline.app`) 대상 4종(총 8/8)을 모두 통과했다: ① **`#163` + `#147`**: `iOS App/iOS`·`iPad App/iPadOS` 기기 표기 확인, 오프라인 삭제 실패(KO/EN) 시 로컬 기록 2건·`outbox`·세션·서버(`200`) 보존 및 성공 토스트 미노출, 온라인 재시도 `DELETE /api/auth/account` `200` 후 초기화 및 `401` 정리 확인; ② **`#22` + `#27`**: 한(`30`건)·영(`7`건) `함께` 조회 중 `/api/curated-contents` 호출 `0`건, iPhone/iPad 실행 스크린샷 큐레이터 미노출 및 iPad 2단 목록·상세·`ottline://public/<id>` 직접 선택 일치·`500pt↔740/834/1194pt` 연속성 확인; ③ **`#13` (`#142`)**: 완료 기록 5건 동기화 후 첫 생성 중 연결 단절 모사 → 재진입 복구(`items=6`, `quota.used 0→1`, iPhone `11629ms` / iPad `9475ms`), 동일 `requestId` 멱등 재시도(`1→1`), EN 로케일 격리(`hasBatch=false`) 및 `401` 정리 확인; ④ **`#2` + `#171`**: 구 Expo `1.0.4 (24)` SQLite·Keychain의 과거 시각 오프라인 편집 시드 → `LegacyIosMigrator` 인플레이스 마이그레이션(`migrated_logs=1`, `migrated_outbox=1`) → 온라인 동기화(`outbox 2→0`) 후 페어링 타 기기 증분 `/api/sync/pull`에서 복구 메모 수신 및 `401` 정리 확인.
- **11월 29일 공개 스토어 `2.0.1 (28)` 실기기 검증 완료 및 `#163` 종결.** `macOS 15.8.3`에서 `/Applications/ottline.app`을 Mac App Store 공개 **`2.0.1 (28)`**(`_MASReceipt/receipt`, App Sandbox + App Group `3Z9ULN66D4.group.app.ottline`, `OttlineMacWidgetExtension.appex` `pluginkit` 등록, 임시 로컬본 제거 후 `ottline://quick`·`ottline://open?handoff=1` 단독 해석)으로 업데이트·확인하고, 사용자 실기기(Mac·iPhone·iPad 공개 `2.0.1`) 최종 확인을 마쳤다. 이에 따라 [`#163`](https://github.com/chawon/ott/issues/163#issuecomment-7251997105)을 종결하고 Apple 검증 카드 6건(출시 후 데이터 보존 `#2` · 내 미래는? 복구 `#13` · 큐레이터 제거 `#22` · iPad 함께 2단 `#27` · Mac 설치판 연결 `#31` · 계정 삭제 `#163`)을 모두 **`완료`**로 전환했으며 결과를 [`#158`](https://github.com/chawon/ott/issues/158#issuecomment-7251997689)·[`#175`](https://github.com/chawon/ott/issues/175#issuecomment-7251997929)에 공유했다. 브라우저 확장 스토어 패키지는 아래 3절(확장 담당 카드 `312000267`)에서 별도 추적한다.

### iOS / iPadOS · macOS `2.0.2 (29)` 오티티라인 Spotlight·문구 반영 및 심사 제출 (`2026-11-29`)

- **PR / 병합 커밋**: [PR #203](https://github.com/chawon/ott/pull/203) 병합 완료 (`main` `2026028`, 코드 커밋 `d4c8629`, [#187](https://github.com/chawon/ott/issues/187) · 프로젝트판 카드 `#62`)
- **주요 반영 내역**:
  - **Spotlight 한글 브랜드 별칭 및 0건 브랜드 항목 색인 (`SpotlightIndexManager.swift`)**: `brandSearchKeywords`에 `["ottline", "오티티라인", "오티티 라인", "오트라인"]`를 정의해 `"오티티라인"`·`"오티티 라인"`을 기존 `"오트라인"`보다 앞순위로 색인하고, `ottline-app:home`(`app.ottline.brand`) 브랜드 항목을 추가해 기록이 0건인 기기에서도 Spotlight 검색에 `ottline`이 노출되도록 보강했다(`CFBundleDisplayName = ottline` 유지, `INAlternativeAppNames` 미사용).
  - **앱 내 소개·가이드·개인정보 문구 정렬 (`SubScreens.swift`, `MacSecondaryPages.swift`)**: 한국어 소개에 `ottline(오티티라인)`을 병기하고 `기록 연결 코드`/`record connection code`로 통일했으며, `iPhone · iPad (App Store)` + `macOS (Mac App Store)` + `Windows (Microsoft Store)` 링크를 분리하고 미출시 `ChatGPT`를 제거했다.
  - **정적 가드·단위 테스트 및 버전 `2.0.2 (29)`**: `verify-ios-project.sh`·`verify-macos-project.sh`에 `"오티티라인"`·`"오티티 라인"` 필수 검사 및 `ChatGPT` 금지 가드를 추가하고, `OttlineCoreTests`·`OttlineMacTests`에 브랜드 키워드 순서·0건 브랜드 항목·App Store Connect KR/US 키워드 `97/100` UTF-8 바이트 한도 검증을 추가했다.
- **완료한 검증 및 App Store Connect 심사 제출**:
  - **로컬·시뮬레이터 검증**: `verify-ios-project.sh` + `OttlineTests` **20/20 통과** (`iPhone 17 Pro`, iOS 26.3) + `ottline://open/about` 한국어(`KO`)·영어(`EN`) 화면 렌더링 확인, `verify-macos-project.sh` + `OttlineMacTests` **6/6 통과**.
  - **GitHub Actions CI**: PR #203 [Native iOS v2 CI `46237555502`](https://github.com/chawon/ott/actions/runs/46237555502) · [Native macOS v2 CI `46237555490`](https://github.com/chawon/ott/actions/runs/46237555490) 통과, `main` (`2026028`) [Native macOS v2 CI `46239216327`](https://github.com/chawon/ott/actions/runs/46239216327) 통과([iOS CI `46239216364`](https://github.com/chawon/ott/actions/runs/46239216364) 실행 중).
  - **App Store Connect 업로드 및 심사 제출 (`2.0.2`, build `29`)**: `Ottline 2.0.2 (29).xcarchive` (`OttlineApp.ipa`, `OttlineWidgetExtension`·`OttlineShareExtension` 포함, `Upload succeeded` / `EXPORT SUCCEEDED`) 및 `OttlineMac 2.0.2 (29).xcarchive` (`ottline.pkg`, `OttlineMacWidgetExtension`·App Sandbox·`3Z9ULN66D4.group.app.ottline` 포함, `Upload succeeded` / `EXPORT SUCCEEDED`) 업로드 후, 확정 KR/US 키워드(각 97/100 UTF-8 bytes)와 iPhone·iPad / Mac 분리 한국어 설명을 반영해 **iOS/iPadOS · macOS `2.0.2 (29)` 심사 제출 완료**(`2026-11-29 16:58 KST`, `Waiting for Review`).
- **남은 확인**: 심사 승인·공개 후 App Store(`id6780318110`)·Mac App Store(`id6780318110?platform=mac`) 공개 페이지 설명 및 실기기 Spotlight(`오티티라인`, `오티티 라인`) 검색 결과를 확인하고 카드 `#62`를 완료로 전환한다.

## 3. 브라우저 확장·토스·ChatGPT 앱

Windows PC를 사용하는 검증에서 스토어 설치 확장 → Web → Windows 앱 빠른 기록도 확인한다. Chrome·Edge·Whale은 기존 등록 항목의 갱신으로 진행한다. ChatGPT 앱의 읽기 전용 재제출 준비와 토스 공개판 확인은 별도로 진행할 수 있다. [채널별 작업과 출시 기준](v2-channel-strategy.md)
