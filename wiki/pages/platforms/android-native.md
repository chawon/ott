# Android 앱

Kotlin · Jetpack Compose · Room · WorkManager 기반의 Google Play용 앱. `2026-11-09`부터 기존 Bubblewrap TWA를 네이티브 앱으로 이전했다.

## 운영 상태

기준일 2026-11-29.

| 항목 | 확인 내용 |
|---|---|
| 최신 배포 기록 | `2.0.7` (`versionCode=31`) Google Play `production` 트랙 업로드 성공(`2026-11-29`, `status=completed`, `rollout=1.0`, `editId=03627120200961988785`). 현재 한국·미국 스토어 공개판은 **`2.0.6` (`versionCode=30`)** 확인 완료(`2026-11-29`)이며, `2.0.7` 심사·공개 게시 및 실기기 확인(`#149`, `#192`, `#201`) 대기 중이다. [한국 Play](https://play.google.com/store/apps/details?id=app.ottline&hl=ko&gl=KR) · [미국 Play](https://play.google.com/store/apps/details?id=app.ottline&hl=en&gl=US) |
| 최신 업로드 근거 | `main` `383df99`([PR #202](https://github.com/chawon/ott/pull/202) `fd2d4e4` + [PR #205](https://github.com/chawon/ott/pull/205) `383df99`), 서명 AAB SHA-256 `b5b4214359bb3a202c581d8fafdfa5adc3e0735953c366fcb2a2d9abca22d0f4`, 아티팩트 `ottline-native-release-2.0.7-31`. [2.0.7 Play 업로드 CI](https://github.com/chawon/ott/actions/runs/46253645968) · [이력 중복 #201](https://github.com/chawon/ott/issues/201) · [신고 메뉴 #192](https://github.com/chawon/ott/issues/192) |
| 앱 식별자 | `app.ottline`, Debug 기본 `app.ottline.dev` |
| 스토어 분류·태그 | 앱 · 카테고리 `라이프스타일` · 태그 5종(`노트`, `도서/참고자료`, `라이프스타일`, `영화`, `영화 티켓, 후기, 평점` — `2026-11-29` `TV 가이드` 해제 및 기록·도서·영화 태그 반영) |
| 한국어 등록정보 | `2026-11-29` 한국 Google Play 공개 페이지(`hl=ko&gl=KR`)에서 **`ottline(오티티라인)`** 병기 짧은 설명(65자) 및 v2 상세 설명(`‘기록 남기기’`, `‘내 공간’의 기록 연결 코드`) 실제 공개 반영 확인 완료. [ASO #187](https://github.com/chawon/ott/issues/187) |
| 지원 버전 | 최소 Android 7.0(API 24), `targetSdk=36`, `compileSdk=36` |
| 소스와 검증 | [apps/android-native](../../../apps/android-native/), [Android 빌드·릴리스 워크플로](../../../.github/workflows/native-android-release.yml) |

최신 프로덕션 업로드 근거는 [빌드·배포 실행 46253645968](https://github.com/chawon/ott/actions/runs/46253645968) (`main` `383df99`, 아티팩트 `ottline-native-release-2.0.7-31`), 현재 스토어 공개판 근거는 [빌드·배포 실행 46215052317](https://github.com/chawon/ott/actions/runs/46215052317) (`main` `dc0df52` / Android 소스 `392d0b7`, 아티팩트 `ottline-native-release-2.0.6-30`)이다. 로컬 빌드와 서명 절차는 [Android 개발 가이드](../../../apps/android-native/README.md)를 참고한다.

## 주요 진입점과 데이터

- [LauncherActivity.kt](../../../apps/android-native/app/src/main/java/app/ottline/LauncherActivity.kt)와 [OttlineAppRoot.kt](../../../apps/android-native/app/src/main/java/app/ottline/ui/OttlineAppRoot.kt)에서 딥링크와 화면을 연결한다.
- [QuickRecordDialog.kt](../../../apps/android-native/app/src/main/java/app/ottline/ui/screens/QuickRecordDialog.kt)는 작품 선택 후 최초 기록을 저장하고 별도 단계에서 장소·상황·메모 등 부가 정보를 보완한다. `2.0.4`는 서버 동기화 뒤 정규 ID가 바뀌어도 기존 기록에 부가 정보를 저장하고 이미 생긴 로컬 중복을 병합한다. [PR #134](https://github.com/chawon/ott/pull/134)
- [OttlineRepository.kt](../../../apps/android-native/app/src/main/java/app/ottline/data/OttlineRepository.kt)는 Room의 기록과 outbox를 관리한다. WorkManager가 연결 복구 시 서버와 동기화한다.

## 기존 TWA 사용자 이전

설치 토큰에 서버 매핑이 있으면 업데이트한 앱이 먼저 기존 기기 세션을 복원하고 기록을 동기화한다. 서버에서 세션을 복원할 수 없으면 기존 TWA가 사용한 브라우저에서 `?native_handoff=1`을 열어 웹의 계정·기록을 동기화한 뒤 `ottline://open`으로 복귀한다. 네이티브 `2.0.0`에서 이미 새 기록을 작성한 경우 연결 코드로 계정을 병합한다. [Android 전환 및 복구 가이드](../../../docs/android-native-v2-transition.md)

| 버전 | 출시 변경 | 증빙 |
|---|---|---|
| `2.0.0 (24)` | Play 앱을 Bubblewrap TWA에서 네이티브로 전환 | [42550886641](https://github.com/chawon/ott/actions/runs/42550886641) |
| `2.0.1 (25)` | TWA 세션·기록 복구 | [42564729159](https://github.com/chawon/ott/actions/runs/42564729159) |
| `2.0.2 (26)` | Play 인앱 리뷰와 스토어 평가 진입점 | [43023168335](https://github.com/chawon/ott/actions/runs/43023168335) |
| `2.0.3 (27)` | 웹 Play 유입, Install Referrer와 계정 핸드오프 | [43028828768](https://github.com/chawon/ott/actions/runs/43028828768) |
| `2.0.4 (28)` | 빠른 기록의 중복 생성 방지와 기존 중복 정리 | [44111552653](https://github.com/chawon/ott/actions/runs/44111552653) |
| `2.0.5 (29)` | 태블릿 3단 홈·2단 함께·상단 헤더, 큐레이터 제거, 웹 컬러 정렬, 미래의 타임라인 복구, 탭 포커스 수정, 시청 알림 20분 | [44981269777](https://github.com/chawon/ott/actions/runs/44981269777) |
| `2.0.6 (30)` | 웹 기록 이어받기 완료·재시도 상태 분리 및 R8/AndroidX 정비 (11월 29일 한국·미국 공개 확인) | [46215052317](https://github.com/chawon/ott/actions/runs/46215052317) |
| `2.0.7 (31)` | 작품 상세 다듬기 수정 이력 중복 제거·자가 치유(#201), 대화방·댓글 신고 `48dp` `⋮ 더보기` 전환(#192) (Play `production` 업로드 완료, 심사·공개 게시 대기) | [46253645968](https://github.com/chawon/ott/actions/runs/46253645968) |

## 연결된 기기 표시

API는 기존 `2.0.4` 앱의 `ottline-android/` User-Agent를 인식해 웹에서도 연결 기기를 `Android App · Android`로 표시한다. `2.0.5 (29)`(`main` `37eda7f`, [PR #136](https://github.com/chawon/ott/pull/136)·[PR #148](https://github.com/chawon/ott/pull/148))부터는 `X-Client-Platform: android_native` 헤더와 `sw600dp+` 태블릿 User-Agent(`Mobile` 제외, `Tablet` 표기)를 함께 전송한다. 운영 API의 태블릿 기기 라벨 구분 표기는 후속 API 작업으로 추적한다.

## 관련 문서

- [ottline v2](../features/ottline-v2.md)
- [TWA 이력](../../archive/twa.md)
- [Web/PWA](pwa.md)
