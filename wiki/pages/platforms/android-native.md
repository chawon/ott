# Android 앱

Kotlin · Jetpack Compose · Room · WorkManager 기반의 Google Play용 앱. `2026-11-09`부터 기존 Bubblewrap TWA를 네이티브 앱으로 이전했다.

## 운영 상태

기준일 2026-12-22.

| 항목 | 확인 내용 |
|---|---|
| 최신 배포 기록 | 12월 22일 16시 57분(KST) [한국](https://play.google.com/store/apps/details?id=app.ottline&hl=ko&gl=KR)·[미국](https://play.google.com/store/apps/details?id=app.ottline&hl=en&gl=US) Google Play에서 **`2.0.12 (36)`** 공개를 확인했다. [달력·회상 카드와 설치판 검증](../../../docs/changes/monthly-calendar-and-recall-2026-11-24.md#12월-22일-android-공개와-설치판-검증) |
| 최신 업로드 근거 | `main` `65781d7` · [Play 배포](https://github.com/chawon/ott/actions/runs/50991878523) · [제출 보고](https://github.com/chawon/ott/issues/345#issuecomment-7940094788) · [공개 확인](https://github.com/chawon/ott/issues/345#issuecomment-7942360698) · [실기기 검증](https://github.com/chawon/ott/issues/345#issuecomment-7944391178) |
| 직전 배포 기록 | 12월 16일 12시 39분(KST) [한국](https://play.google.com/store/apps/details?id=app.ottline&hl=ko&gl=KR)·[미국](https://play.google.com/store/apps/details?id=app.ottline&hl=en&gl=US) Google Play에서 **`2.0.11 (35)`** 공개를 확인했다. 업데이트와 오프라인 저장·복원은 [Android #305](https://github.com/chawon/ott/issues/305)에서 확인한다. |
| 직전 업로드 근거 | `main` `f5628c4` · [Play 배포](https://github.com/chawon/ott/actions/runs/49687079240) · [Android팀 제출 보고](https://github.com/chawon/ott/issues/305#issuecomment-7755184884) |
| 2.0.10 배포 기록 | 12월 14일 [한국](https://play.google.com/store/apps/details?id=app.ottline&hl=ko&gl=KR)·[미국](https://play.google.com/store/apps/details?id=app.ottline&hl=en&gl=US) Google Play에서 **`2.0.10 (34)`** 공개를 확인했다. 기존 정식 설치판의 업데이트 검증은 [Android #276](https://github.com/chawon/ott/issues/276)에서 이어간다. |
| 2.0.10 업로드 근거 | `main` `ff6903b` · [Play 배포](https://github.com/chawon/ott/actions/runs/49119801172) · [팀 제출 보고](https://github.com/chawon/ott/issues/276#issuecomment-7673987540) |
| 2.0.8 배포 기록 | **`2.0.8 (32)`**을 12월 2일 01:06 KST Google Play `production`에 업로드하고, 12월 2일 09:09 KST 한국·미국 공개판을 확인했다. 12월 2일 20:48 KST `SM-S937N`(Android 17) 휴대폰 실기기에서 Play `2.0.7 (31) → 2.0.8 (32)` 업데이트·세션 유지, 큐레이터 미노출, 휴대폰 `⋮ 더보기` `48dp`·한·영 TalkBack([#192](https://github.com/chawon/ott/issues/192#issuecomment-7344472627)), `다듬기` 수정 이력 중복 제거([#201](https://github.com/chawon/ott/issues/201#issuecomment-7344472201)), 로컬 ‘봤어요’ 전환 시 이어보기 알림(`id=4201`) 자동 취소·오프라인 억제([#209](https://github.com/chawon/ott/issues/209#issuecomment-7344471462)) 검증을 완료했다. 실기기 Chrome 이어받기([#149](https://github.com/chawon/ott/issues/149))와 `>=700dp` 태블릿 레이아웃 확인은 별도 추적한다. [한국 Play](https://play.google.com/store/apps/details?id=app.ottline&hl=ko&gl=KR) · [미국 Play](https://play.google.com/store/apps/details?id=app.ottline&hl=en&gl=US) |
| 2.0.8 업로드 근거 | `main` `8db065b`([PR #208](https://github.com/chawon/ott/pull/208)), 서명 AAB SHA-256 `4382eae980aa3b2f19d79dd0603b7d4adfd1c365caa27e79398cf9e65cb9bd17`, `editId=00433148180994386717`, 아티팩트 `ottline-native-release-2.0.8-32`. [2.0.8 Play 업로드 CI](https://github.com/chawon/ott/actions/runs/46685663158) · [이어보기 알림 #209](https://github.com/chawon/ott/issues/209) · [상위 이슈 #207](https://github.com/chawon/ott/issues/207) |
| 앱 식별자 | `app.ottline`, Debug 기본 `app.ottline.dev` |
| 스토어 분류·태그 | 앱 · 카테고리 `라이프스타일` · 태그 5종(`노트`, `도서/참고자료`, `라이프스타일`, `영화`, `영화 티켓, 후기, 평점` — `2026-11-29` `TV 가이드` 해제 및 기록·도서·영화 태그 반영) |
| 한국어 등록정보 | `2026-11-29` 한국 Google Play 공개 페이지(`hl=ko&gl=KR`)에서 **`ottline(오티티라인)`** 병기 짧은 설명(65자) 및 v2 상세 설명(`‘기록 남기기’`, `‘내 공간’의 기록 연결 코드`) 실제 공개 반영 확인 완료. [ASO #187](https://github.com/chawon/ott/issues/187) |
| 지원 버전 | 최소 Android 7.0(API 24), `targetSdk=36`, `compileSdk=36` |
| 소스와 검증 | [apps/android-native](../../../apps/android-native/), [Android 빌드·릴리스 워크플로](../../../.github/workflows/native-android-release.yml) |

이전 공개판 `2.0.8 (32)`의 [빌드·배포 실행](https://github.com/chawon/ott/actions/runs/46685663158)은 `main` `8db065b`의 `ottline-native-release-2.0.8-32`이다. 직전 `2.0.7 (31)`의 [배포 실행](https://github.com/chawon/ott/actions/runs/46253645968)은 `main` `383df99`의 `ottline-native-release-2.0.7-31`이며, 이어받기 보완을 먼저 배포한 [2.0.6 실행](https://github.com/chawon/ott/actions/runs/46215052317)은 `main` `dc0df52`에서 Android 소스 `392d0b7`과 동일한 코드를 빌드했다. 로컬 빌드와 서명 절차는 [Android 개발 가이드](../../../apps/android-native/README.md)를 참고한다.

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
| `2.0.7 (31)` | 작품 상세 다듬기 수정 이력 중복 제거·자가 치유(#201), 대화방·댓글 신고 `48dp` `⋮ 더보기` 전환(#192) (11월 30일 한국·미국 공개 확인) | [46253645968](https://github.com/chawon/ott/actions/runs/46253645968) |
| `2.0.8 (32)` | 알림 조회 전 `syncOutbox()` 선행, 로컬 ‘봤어요’·위시리스트·삭제 시리즈 이어보기 알림 억제 및 상태 전환·원격 동기화 시 기존 알림 자동 취소, 로컬 리포트 최신 기록 판정(#209, 12월 2일 한국·미국 공개 확인) | [46685663158](https://github.com/chawon/ott/actions/runs/46685663158) |
| `2.0.10 (34)` | 연말 결산 카드, 재설치 복구, 한·영 문구, 느낌 원점수 보존·명시적 지우기와 CSV 평점 N열 | [Play 배포](https://github.com/chawon/ott/actions/runs/49119801172) · [Android #276](https://github.com/chawon/ott/issues/276) |
| `2.0.11 (35)` | 첫 기록 후 홈 ‘함께’ 미리보기 숨김, 최근 담은 작품 최대 4건을 ‘아껴둔 이야기’에 표시 | [Play 배포](https://github.com/chawon/ott/actions/runs/49687079240) · [Android #305](https://github.com/chawon/ott/issues/305) |
| `2.0.12 (36)` | 타임라인 목록·월간 달력 전환, 날짜별 기록과 회상 카드 | [Play 배포](https://github.com/chawon/ott/actions/runs/50991878523) · [Android #345](https://github.com/chawon/ott/issues/345) |

## 연결된 기기 표시

API는 기존 `2.0.4` 앱의 `ottline-android/` User-Agent를 인식해 웹에서도 연결 기기를 `Android App · Android`로 표시한다. `2.0.5 (29)`(`main` `37eda7f`, [PR #136](https://github.com/chawon/ott/pull/136)·[PR #148](https://github.com/chawon/ott/pull/148))부터는 `X-Client-Platform: android_native` 헤더와 `sw600dp+` 태블릿 User-Agent(`Mobile` 제외, `Tablet` 표기)를 함께 전송한다. 운영 API의 태블릿 기기 라벨 구분 표기는 후속 API 작업으로 추적한다.

## 관련 문서

- [ottline v2](../features/ottline-v2.md)
- [TWA 이력](../../archive/twa.md)
- [Web/PWA](pwa.md)
