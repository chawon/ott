# iOS·iPadOS 네이티브 v2

2026년 11월 30일 한국·미국 App Store의 iPhone·iPad 공개판은 **`2.0.2 (29)`**이다. 새로운 스토어 설명을 확인했고, 공개판 실기기에서 Spotlight 브랜드 검색을 이어서 확인한다. [플랫폼 현황](../../../docs/platforms.md) · [2.0.2 제출](https://github.com/chawon/ott/issues/187#issuecomment-7252832171)

## 운영 앱

| 항목 | 확인 내용 |
| --- | --- |
| App Store | 공개 버전 `2.0.2`, 제출 빌드 `29`. [iPhone](https://apps.apple.com/kr/app/id6780318110?platform=iphone) · [iPad](https://apps.apple.com/kr/app/id6780318110?platform=ipad) · [빌드 제출](https://github.com/chawon/ott/issues/187#issuecomment-7252832171) |
| 소스 | [apps/ios-native](../../../apps/ios-native/)와 공용 [apps/apple-core](../../../apps/apple-core/) |
| 앱 식별자 | Bundle ID `app.ottline`, Apple ID `6780318110` |
| 기술·지원 OS | SwiftUI, SwiftPM 공용 코어, SQLite·Outbox 동기화. iOS/iPadOS `16.0+` |
| 검증·배포 | [SwiftUI iOS CI](../../../.github/workflows/native-ios-v2-ci.yml), [서명·TestFlight 워크플로우](../../../.github/workflows/native-ios-v2-release.yml), App Store Connect |
| 개발 시작 | [SwiftUI 개발 및 배포 가이드](../../../apps/ios-native/DEVELOPMENT.md) |

한국·미국 iPhone·iPad 스토어의 `2.0.1` 버전 기록은 `2026-11-24 08:25 KST`다. [한국 iPhone](https://apps.apple.com/kr/app/id6780318110) · [미국 iPad](https://apps.apple.com/us/app/id6780318110?platform=ipad) · [macOS 버전 기록](macos-native.md)

## SwiftUI v2 전환과 검증 근거

- [PR #137](https://github.com/chawon/ott/pull/137)(`main` `d0844fc`, 코드 `2634fdc`)으로 iOS·macOS·공통 SwiftPM 패키지가 main에 통합됐다.
- Expo SecureStore·SQLite 이전, WidgetKit, 공유 확장, Siri 단축어, Handoff, iPad 2컬럼 레이아웃, 2단계 포스터 캐시, 온디바이스 공유 카드 생성, 미래의 타임라인 복구(`#142`), `ObservableObject` 메인 스레드 발행 안전화를 구현했다.
- `2026-11-21` `OttlineTests` 18/18·[iOS SwiftUI CI](https://github.com/chawon/ott/actions/runs/44897582945) 통과 및 실기기(iPhone X `iOS 16.7.16`, iPad 10세대) 검증을 마쳤다. Release `2.0.0 (27)`(`OttlineWidgetExtension`·`OttlineShareExtension` 포함)과 한·영 스크린샷을 App Store Connect에 제출했다.
- `2026-11-22` 사용자 출시 확인을 반영했다. 공개 스토어판의 기존 Expo 인플레이스 업데이트 시 계정·기록·미동기화 변경 보존은 [출시 후 검증](https://github.com/users/chawon/projects/1/views/2?pane=issue&itemId=312000240)에서 확인한다.
- `2026-11-23` **`2.0.1 (28)`**([PR #173](https://github.com/chawon/ott/pull/173), `main` `5567dd5`, 코드 `49e62c3`)을 병합해 서버 계정 삭제 오류 보존([#163](https://github.com/chawon/ott/issues/163))·함께 AI 큐레이터 제거·iPad 함께 2단 정합성(가로/세로/Split View 선택 연속성·직접 링크·오류/재시도·반응 레이스 가드)을 반영했다. `OttlineTests` 20/20·[PR iOS CI `45183376281`](https://github.com/chawon/ott/actions/runs/45183376281) 통과 후 Release **`2.0.1 (28)`**을 App Store Connect에 **심사 제출 완료**했다(당시 `Waiting for Review`).
- `2026-11-24` 공개를 확인했다. 병합본 iOS 테스트 20개가 통과했다. [병합본 CI](https://github.com/chawon/ott/actions/runs/45190943521)
- `2026-11-29` `iPhone 17 Pro`(`iOS 26.3`)·`iPad Pro 11-inch (M5)`(`iPadOS 26.3`) 시뮬레이터 + 운영 API(`https://ottline.app`) 격리 검증(`#163` 삭제 보존·재시도, `#22` 큐레이터 `0`호출, `#27` iPad 2단 직접 링크·폭 전환, `#142` 단절 복구 `quota.used 0→1`, `#2`/`#171` 구 Expo `1.0.4` 마이그레이션 및 과거 시각 오프라인 편집 증분 수신)과 공개 App Store `2.0.1` 실기기 최종 확인을 완료해 `#163`을 종결했다. [운영 API 검증](https://github.com/chawon/ott/issues/163#issuecomment-7248092045) · [실기기 완료 #163](https://github.com/chawon/ott/issues/163#issuecomment-7251997105) · [후속 작업](../../../docs/changes/v2-follow-up.md#2-apple-v2-업데이트-검증)
- `2026-11-29` 후속 **`2.0.2 (29)`**([PR #203](https://github.com/chawon/ott/pull/203), `main` `2026028`, 코드 `d4c8629`, [#187](https://github.com/chawon/ott/issues/187))을 병합해 Spotlight 한글 브랜드 별칭(`오티티라인`, `오티티 라인`) 및 0건 브랜드 항목(`ottline-app:home`) 색인, 소개·가이드·개인정보 v2 문구 정렬(미출시 `ChatGPT` 제거)을 반영했다. `OttlineTests` 20/20·[PR iOS CI `46237555502`](https://github.com/chawon/ott/actions/runs/46237555502) 통과 후 Release **`2.0.2 (29)`**(`OttlineApp.ipa`)을 업로드하고 KR/US 키워드(97바이트)·iPhone/iPad 분리 설명을 입력해 **심사 제출 완료**(`16:58 KST`, `Waiting for Review`)했다. 11월 30일 공개 스토어 설명을 확인했다. 실기기 Spotlight 확인은 [#187](https://github.com/chawon/ott/issues/187)에서 추적한다.
- `2026-12-14` **`2.0.4 (31)`**([`4f22539`](https://github.com/chawon/ott/commit/4f2253933951e43371e2b3c33b045d449de8ee47), [#200](https://github.com/chawon/ott/issues/200) · [#237](https://github.com/chawon/ott/issues/237) · [#266](https://github.com/chawon/ott/issues/266) · [#277](https://github.com/chawon/ott/issues/277))의 [병합본 iOS CI `49124327855`](https://github.com/chawon/ott/actions/runs/49124327855)(38/38)와 [미서명 아카이브 검사 `49124349641`](https://github.com/chawon/ott/actions/runs/49124349641) 통과 후 Release `OttlineApp.ipa`를 TestFlight에 업로드하고 `21:03 KST` App Store Connect에 **심사 제출 완료**(`Waiting for Review`)했다. 현재 공개판은 `2.0.2`이며 승인·공개 후 iPhone·iPad 실기기(`#200`·`#237`·`#266`·`#277`·`#187`)와 스토어 노출을 확인한다.

## 이전 Expo 설치판

[archive/ios-expo](../../../archive/ios-expo/)는 이전 Expo React Native 앱의 소스다. `1.0.4 (24)`의 EAS 제출 기록과 데이터 이전 근거를 보존한다. 현재 SwiftUI 앱의 빌드·배포 시작점은 위 가이드를 따른다.

- [Expo 개발·배포 가이드](../../../archive/ios-expo/DEVELOPMENT.md) · [EAS 빌드 24](https://expo.dev/accounts/ergate23/projects/ottline/builds/057972ad-3c10-4a59-9e5b-ef051c1a160d)
- [카카오 도서 검색 및 iOS 1.0.4 배포 기록](../../../docs/native-kakao-books.md) · [영어 도서 검색의 기존 앱 호환](../../../docs/google-books-en-search.md)
- [1.0 출시 체크리스트](../../../docs/archive/ios/ios-app-store-launch-checklist.md) · [초기 Expo TestFlight 제출 이력](../../../docs/archive/ios/ios-testflight-review-notes.md)

## 관련 플랫폼

- [macOS 네이티브](macos-native.md)
- [Android 네이티브](android-native.md)
