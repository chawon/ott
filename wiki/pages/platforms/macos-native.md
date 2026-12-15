# macOS 네이티브 v2

2026년 12월 15일 한국·미국 Mac App Store에서 **`2.0.4`** 공개를 확인했다. macOS 14 이상에서 설치할 수 있다. 빌드 31의 복구, 느낌 지우기·CSV, 한·영 문구와 Spotlight 검색은 Mac TestFlight에서 확인했다. [스토어 확인 기록](../../log.md#2026-12-15-apple-204-공개-확인) · [플랫폼 현황](../../../docs/platforms.md)

[apps/macos-native](../../../apps/macos-native/)에서 1280px 데스크톱 레이아웃(홈·타임라인·2단 함께·2컬럼 작품 상세·내 서가·웹 기준 가이드/소개/FAQ/개인정보/문의함)·인트로 스플래시·상단 메뉴 막대 빠른 기록·Spotlight 검색·온디바이스 즉시 공유 카드를 구현하고, iOS v2와 함께 [apps/apple-core](../../../apps/apple-core/)의 SQLite 저장·Outbox 동기화·2단계 포스터 캐시·미래의 타임라인 복구(`#142`)를 사용한다.

## 개발·배포 상태

- [PR #137](https://github.com/chawon/ott/pull/137)이 `main`(`d0844fc`, 코드 `2634fdc`)에 병합됐다.
- **App Sandbox**(`com.apple.security.app-sandbox`, `network.client`, `files.user-selected.read-write`) 활성화 및 Release 권한 검증, `OttlineMacTests` 5/5 통과, [macOS SwiftUI CI](https://github.com/chawon/ott/actions/runs/44897582916) 통과, 맥 실기기 UI·기능 검수를 마쳤다.
- `2026-11-21` App Store Connect `ottline`(`app.ottline`, Apple ID `6780318110`)에 **macOS 플랫폼**을 추가하고, Release 빌드 **`2.0.0 (27)`** 및 한·영 `2560×1600` 스크린샷 각 5장·심사 메모를 입력해 최초 심사 제출을 완료했다.
- `2026-11-22` 사용자가 macOS·iOS·iPadOS 출시 완료를 확인했다. [출시 완료 카드](https://github.com/users/chawon/projects/1/views/2?pane=issue&itemId=313827691). Apple ID 기반 iOS 공개 조회는 Mac 빌드 번호의 검증 근거로 사용하지 않는다.
- `2026-11-23` **`2.0.1 (28)`**([PR #173](https://github.com/chawon/ott/pull/173), `main` `5567dd5`, 코드 `49e62c3`)을 병합해 서버 계정 삭제 오류 보존([#163](https://github.com/chawon/ott/issues/163))·함께 AI 큐레이터 제거·함께 종류 필터/정렬/반응 레이스 가드/오류 재시도·**데스크톱 위젯(`OttlineMacWidgetExtension`, `app.ottline.MacWidget`, App Group `3Z9ULN66D4.group.app.ottline`, Small/Medium/Large)**을 구현했다. `OttlineMacTests` 6/6·[main macOS CI `45190943508`](https://github.com/chawon/ott/actions/runs/45190943508)·`macOS 15.8.3` 데스크톱 위젯 실기기 확인을 마치고 Release **`2.0.1 (28)`**을 App Store Connect에 **심사 제출 완료**했다(`Waiting for Review`).
- `2026-11-24` 한국·미국 Mac App Store의 버전 기록에서 `2.0.1`(06:09 KST)을 확인했다. 데스크톱·알림 센터의 작은·중간·큰 위젯은 제출 전 macOS 15.8.3 서명 Release에서 등록·렌더링을 확인했다. [한국 Mac](https://apps.apple.com/kr/app/id6780318110?platform=mac) · [미국 Mac](https://apps.apple.com/us/app/id6780318110?platform=mac) · [담당 검증](https://github.com/chawon/ott/issues/163#issuecomment-7103719535)
- `2026-11-29` 후속 **`2.0.2 (29)`**([PR #203](https://github.com/chawon/ott/pull/203), `main` `2026028`, 코드 `d4c8629`, [#187](https://github.com/chawon/ott/issues/187))을 병합해 Spotlight 한글 브랜드 별칭(`오티티라인`, `오티티 라인`) 및 0건 브랜드 항목(`ottline-app:home`) 색인, 소개·개인정보 v2 문구·채널 링크 정렬(미출시 `ChatGPT` 제거)을 반영했다. `OttlineMacTests` 6/6·[병합본 macOS CI `46239216327`](https://github.com/chawon/ott/actions/runs/46239216327) 통과 후 Release **`2.0.2 (29)`**(`ottline.pkg`, `OttlineMacWidgetExtension`·App Sandbox 포함)을 업로드하고 KR/US 키워드(97바이트)·Mac 분리 설명을 입력해 **심사 제출 완료**(`16:58 KST`, `Waiting for Review`)했다. 11월 30일 공개 스토어 설명을 확인했다. 실기기 Spotlight 확인은 [#187](https://github.com/chawon/ott/issues/187)에서 추적한다.
- `2026-12-14` **`2.0.4 (31)`**([`4f22539`](https://github.com/chawon/ott/commit/4f2253933951e43371e2b3c33b045d449de8ee47), [#237](https://github.com/chawon/ott/issues/237) · [#266](https://github.com/chawon/ott/issues/266) · [#277](https://github.com/chawon/ott/issues/277) · [#187](https://github.com/chawon/ott/issues/187))의 [병합본 macOS CI `49124327905`](https://github.com/chawon/ott/actions/runs/49124327905)(9/9) 통과 후 Universal(`x86_64`·`arm64`) Release `ottline.pkg`를 업로드해 [Mac TestFlight 실기기 검증](https://github.com/chawon/ott/issues/277#issuecomment-7697732891)을 마치고 `21:03 KST` App Store Connect에 **심사 제출 완료**(`Waiting for Review`)했다.
- 개발 시작점은 [macOS 개발 가이드](../../../apps/macos-native/DEVELOPMENT.md)다.

## Web/API 연결과 출시 확인

- `2026-11-29` `macOS 15.8.3`에서 `/Applications/ottline.app`을 Mac App Store 공개 **`2.0.1 (28)`**(`_MASReceipt/receipt`, App Sandbox + App Group `3Z9ULN66D4.group.app.ottline`, `OttlineMacWidgetExtension.appex` `pluginkit` 등록)으로 업데이트했고, `ottline://quick`·`ottline://open?handoff=1` 단독 해석과 브라우저 연결·웹 스토어 링크(`#175`)·실기기 확인을 완료했다. [Mac 설치판 완료 카드](https://github.com/users/chawon/projects/1/views/2?pane=issue&itemId=313827720) · [#175 확인 공유](https://github.com/chawon/ott/issues/175#issuecomment-7251997929)
- 앱은 `X-Client-Platform: macos_native`를 전송하며 운영 API는 이 값을 지원한다(`macOS App · macOS`). [API/Web 반영 기록](../../../docs/desktop-acquisition-rollout-2026-11-18.md)
- `2.0.1`에서 계정 삭제 실패 시 기록과 연결을 보존하고 재시도를 안내한다. 11월 29일 공개 스토어 실기기 및 운영 API 검증을 완료해 `#163`을 종결했다. 브라우저 확장 스토어 패키지는 확장 담당과 별도로 추적한다. [실기기 완료 #163](https://github.com/chawon/ott/issues/163#issuecomment-7251997105) · [Web 반영 기록](../../../docs/web-api-rollout-2026-11-22.md) · [확장 진입](browser-extension.md)
- [공통 프로토콜·핸드오프](../../../docs/desktop-protocol-and-extension-bridge-plan-2026-11-18.md) · [v2 후속 작업](../../../docs/changes/v2-follow-up.md#2-apple-v2-업데이트-검증)
