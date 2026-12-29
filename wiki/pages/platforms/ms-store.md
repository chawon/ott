# Microsoft Store

2026-11-18 기존 PWABuilder Edge PWA `1.0.1.0`에서 [Windows 네이티브 앱](windows-native.md) `2.0.0.0`으로 전환했다. 동일한 Store 제품에서 기존 사용자가 업데이트할 수 있다.

| 항목 | 현재 운영 기준 |
| --- | --- |
| Product ID | `9NSVNZGDMGF5` |
| 패키지 ID | `ChawonLee.ottline` |
| Package Family Name | `ChawonLee.ottline_ry7416pek43sa` |
| 현재 공개 버전 | `2.0.7.0`, x64·ARM64 MSIXBundle. 12월 24일 11시 49분(KST) [한국](https://displaycatalog.mp.microsoft.com/v7.0/products?bigIds=9NSVNZGDMGF5&market=KR&languages=ko-KR)·[미국](https://displaycatalog.mp.microsoft.com/v7.0/products?bigIds=9NSVNZGDMGF5&market=US&languages=en-US) 카탈로그에서 확인했다. |
| 공개판 빌드와 제출 | [병합본 `cd7b2f0`](https://github.com/chawon/ott/commit/cd7b2f087f81df37a6d676309e7a6206e9a881a4) · [패키지](https://github.com/chawon/ott/actions/runs/51241823189) · [Windows팀 재접수](https://github.com/chawon/ott/issues/347#issuecomment-7979471450) `1152921505702806830` · [공개 확인](https://github.com/chawon/ott/issues/347#issuecomment-8018186782) |
| 2.0.6.0 빌드와 제출 | [통합 소스 `29060e8`](https://github.com/chawon/ott/commit/29060e832e2c43eb588363c77894873c464311e5) · [패키지](https://github.com/chawon/ott/actions/runs/49115270784) · [Windows 제출](https://github.com/chawon/ott/issues/275#issuecomment-7683551346) `1152921505702695574` |
| 2.0.6.0 실기기 확인 | 12월 23일 [ARM64의 2.0.5.0 → 2.0.6.0 업데이트](https://github.com/chawon/ott/issues/275#issuecomment-7977601588)에서 기록·이력과 기기 연결 유지, 느낌 지우기 동기화, 한·영 CSV와 복사·저장 알림을 확인했다. |
| 제출 담당 | 본부는 병합본과 패키지 검증 결과를 인계하고 Windows팀은 Partner Center 제출과 인증·공개·설치판 확인을 담당한다. |
| 2.0.7.0 실기기 확인 | [ARM64 정식판](https://github.com/chawon/ott/issues/347#issuecomment-8018208181)에서 2.0.6.0 → 2.0.7.0 업데이트 후 기기 연결·기록·수정 이력·미전송 상태를 유지했고 재연결 후 다른 기기에 한 번 반영됐다. [응답 유실은 자동 검사에서 확인했다](https://github.com/chawon/ott/issues/347#issuecomment-8018290733). x64는 패키지만 확인했다. |
| 스토어 제목 | 한국어·영어 모두 `ottline`. 12월 8일 한국(`ko-KR`)·미국(`en-US`) 카탈로그에서 `ProductTitle`·`ShortTitle` 반영을 확인했다(정책 `10.1.1.1` 조치 완료). |

Windows에서는 [Microsoft Store 제품 페이지](https://apps.microsoft.com/detail/9nsvnzgdmgf5?hl=ko-KR&gl=KR)에서 설치하거나 `winget install --id 9NSVNZGDMGF5 --source msstore`를 사용한다.

12월 8일 20:56 KST Partner Center Submission ID `1152921505702614581`의 `Published`(오류 `0`건) 전환과 한국(`KR`/`ko-KR`)·미국(`US`/`en-US`) 카탈로그에서 `ChawonLee.ottline_2.0.5.0_neutral_~_ry7416pek43sa (x64, arm64)` 및 `ProductTitle = "ottline"`·`ShortTitle = "ottline"` 반영을 확인했다(12월 1일 정책 `10.1.1.1` 조치 완료). 같은 날 ARM64 실기기 Store 정식 설치판(`ChawonLee.ottline` `2.0.5.0`, `Arm64`, `SignatureKind: Store`, `Status: Ok`)에서 `2.0.4.0 → 2.0.5.0` 업데이트 후 로컬 DB 보존과 Windows 자격 증명 관리자(`ottline:vault.device_local`, 사용자 SID 범위·`pairingCode` 포함) 자동 백필을 비파괴로 확인했다. 같은 PC 삭제·재설치 및 브라우저 `Windows ↔ Web` 교차 동기화 실기기 검증은 [#238](https://github.com/chawon/ott/issues/238)에서 이어 진행한다. [한국 카탈로그](https://displaycatalog.mp.microsoft.com/v7.0/products?bigIds=9NSVNZGDMGF5&market=KR&languages=ko-KR) · [미국 카탈로그](https://displaycatalog.mp.microsoft.com/v7.0/products?bigIds=9NSVNZGDMGF5&market=US&languages=en-US)

12월 2일 20:03 KST 한국·미국 카탈로그에서 `ChawonLee.ottline_2.0.4.0_neutral_~_ry7416pek43sa`와 한국어 `ottline(오티티라인)` 짧은·상세 설명을 확인했다. 12월 3일 같은 버전과 설명을 재확인했다. [한국 카탈로그](https://displaycatalog.mp.microsoft.com/v7.0/products?bigIds=9NSVNZGDMGF5&market=KR&languages=ko-KR) · [미국 카탈로그](https://displaycatalog.mp.microsoft.com/v7.0/products?bigIds=9NSVNZGDMGF5&market=US&languages=ko-KR) · [최초 공개 확인](https://github.com/chawon/ott/issues/187#issuecomment-7343474251)

12월 6일 ARM64 기기의 Store 정식 설치판(`ChawonLee.ottline` `2.0.4.0`, `Arm64`, `SignatureKind: Store`, `Status: Ok`)에서 `2.0.3.0 → 2.0.4.0` 업데이트 후 기존 기록·수정 이력 보존, Windows↔Android 양방향 자동 교차 동기화(타임라인·창 활성화 자동 pull), 빠른 기록 UX 및 함께 2단·큐레이터 미노출 실기기 검증을 완료해 `#161`을 종결했다. [실기기 검증 완료 #161](https://github.com/chawon/ott/issues/161#issuecomment-7453770405) · [후속 재설치 복구 #238](https://github.com/chawon/ott/issues/238)

같은 날(12월 6일) [PR #252](https://github.com/chawon/ott/pull/252) 병합본 `main` `66d9700`([병합본 CI](https://github.com/chawon/ott/actions/runs/47647262848), 단위 테스트 `86/86` 통과)으로 같은 PC 재설치 복구([#238](https://github.com/chawon/ott/issues/238))와 정책 `10.1.1.1` 제목 정리를 반영한 `2.0.5.0` MSIXBundle(`ottline-2.0.5.0.msixbundle`, `159.11 MB`, SHA-256 `0646BBAB0B065A672715F1EB65110BD7FDE823695B3DEB56E1105FC535413BBD`, Store Publisher `CN=A486532B-583B-4088-AFDE-FC4377E51968`)을 빌드·검증해 Partner Center Submission ID `1152921505702614581`로 제출했다. 제출 프리뷰에서 모든 언어(`ko`·`en`)의 `BaseListing.Title`·`ShortTitle`·`VoiceTitle`이 `ottline`이며 `Desktop` 전용·오류 `0`건으로 `Certification` 단계에 진입한 것을 확인했다. Store 정식 공개 완료 후 `2.0.4.0 → 2.0.5.0` 업데이트 및 같은 PC 재설치 복구 실기기 검증은 [#238](https://github.com/chawon/ott/issues/238)에서 이어 진행한다.

11월 25일 `2.0.2.0`(제출 `1152921505702478292`)이 공개됐다. 11월 26일 Windows 담당이 PR #172 병합본 `7154328`을 `2.0.3.0`(제출 `1152921505702511198`)으로 제출해 11월 28일 공개됐다. 11월 28일에는 PR #186 병합본 `e333197`(타임라인·창 활성화 자동 동기화, 빠른 기록 UX 통일, `오티티라인` 키워드 7/7 및 한·영 v2 등록정보)을 `2.0.4.0`(제출 `1152921505702533827`)으로 제출했다. 11월 29일 카탈로그는 `2.0.3.0`을 제공했다. [패키지 해시와 제출 이력](../../../docs/changes/v2-follow-up.md#windows-후속-기능-통합-반영-2026-11-22-차기-v2020-후보) · [2.0.4.0 main CI](https://github.com/chawon/ott/actions/runs/46150384221)

11월 23일 한국·미국 카탈로그 모두 `ChawonLee.ottline_2.0.1.0_neutral_~_ry7416pek43sa`를 제공했다. 이 업데이트에는 서버 계정 삭제 수정이 포함되며, 같은 날 Store 설치판(`ChawonLee.ottline_2.0.1.0_arm64__ry7416pek43sa`)에서 서버 삭제 성공 시 로컬 초기화와 오프라인 실패 시 기록 보존 실기기 검증을 완료했다. [한국 카탈로그](https://displaycatalog.mp.microsoft.com/v7.0/products?bigIds=9NSVNZGDMGF5&market=KR&languages=ko-KR) · [미국 카탈로그](https://displaycatalog.mp.microsoft.com/v7.0/products?bigIds=9NSVNZGDMGF5&market=US&languages=en-US) · [검증 항목](../features/delete-sync.md#windows-확인-사항)

첫 네이티브 버전 `2.0.0.0`은 11월 18일 정식 설치와 기존 PWA 업데이트 후 브라우저 세션 이어받기를 확인했다. [전환 기록](../../../docs/windows-native-v2-transition.md)

## 패키징과 웹 유입

- 새 제출은 [`native-windows-release.yml`](../../../.github/workflows/native-windows-release.yml) 및 [`publish-msstore.ps1`](../../../apps/windows-native/scripts/publish-msstore.ps1)을 사용한다. 등록용 에셋은 [`packaging/StoreListing`](../../../apps/windows-native/packaging/StoreListing)에 있다.
- 웹 배너, 빠른 기록 저장 후 CTA, 서비스 소개 카드 및 브라우저 확장 연결의 Store 링크에는 각각 캠페인 `cid`가 붙는다. 웹 CTA 클릭과 Store 설치는 별도 지표다. [Web/API 배포 기록](../../../docs/desktop-acquisition-rollout-2026-11-18.md)
- 실제 앱의 빠른 기록 단축키는 `Ctrl+Shift+O`다. 한·영 웹 문구도 2026-11-19 배포된 [PR #138](https://github.com/chawon/ott/pull/138)에서 정정했다.

[초기 PWABuilder 계획](../../../docs/archive/desktop/ms-store-pwa-plan.md) · [이전 스토어 문구](../../../docs/archive/desktop/ms-store-listing-copy.md)
