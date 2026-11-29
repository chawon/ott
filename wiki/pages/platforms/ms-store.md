# Microsoft Store

2026-11-18 기존 PWABuilder Edge PWA `1.0.1.0`에서 [Windows 네이티브 앱](windows-native.md) `2.0.0.0`으로 전환했다. 동일한 Store 제품에서 기존 사용자가 업데이트할 수 있다.

| 항목 | 현재 운영 기준 |
| --- | --- |
| Product ID | `9NSVNZGDMGF5` |
| 패키지 ID | `ChawonLee.ottline` |
| Package Family Name | `ChawonLee.ottline_ry7416pek43sa` |
| 현재 공개 버전 | `2.0.3.0`, x64·arm64 MSIXBundle. 11월 29일 한국·미국 카탈로그에서 유지 확인(`2.0.4.0` 심사 중). |
| 심사 중 버전 | `2.0.4.0`, Submission ID `1152921505702533827` (`Certification`, `Errors = 0`, `main` `e333197`, `오티티라인` 키워드 7/7·v2 등록정보 포함). |
| 스토어 제목 | 한국어 `ottline - 영화·드라마·책·독서 기록`, 영어 `ottline: Movie, TV & Book Log` |

Windows에서는 [Microsoft Store 제품 페이지](https://apps.microsoft.com/detail/9nsvnzgdmgf5?hl=ko-KR&gl=KR)에서 설치하거나 `winget install --id 9NSVNZGDMGF5 --source msstore`를 사용한다.

11월 28일 한국·미국 카탈로그가 제공한 번들은 `ChawonLee.ottline_2.0.3.0_neutral_~_ry7416pek43sa`이며 두 시장 모두 x64·arm64를 지원한다. 11월 26일 `2.0.2.0`이던 본부 기기의 기존 설치판도 `Get-AppxPackage -Name ChawonLee.ottline`에서 버전 `2.0.3.0`, `Arm64`, 서명 `Store`, 상태 `Ok`로 확인했다. 기존 기록·이력 보존과 기기 간 동기화는 Windows 담당이 검증 중이다. [한국 카탈로그](https://displaycatalog.mp.microsoft.com/v7.0/products?bigIds=9NSVNZGDMGF5&market=KR&languages=ko-KR) · [미국 카탈로그](https://displaycatalog.mp.microsoft.com/v7.0/products?bigIds=9NSVNZGDMGF5&market=US&languages=en-US) · [11월 26일 설치 버전과 인수 조건](https://github.com/chawon/ott/issues/161#issuecomment-7181905935)

11월 25일 `2.0.2.0`(제출 `1152921505702478292`)이 공개됐다. 11월 26일 Windows 담당이 PR #172 병합본 `7154328`을 `2.0.3.0`(제출 `1152921505702511198`)으로 제출해 11월 28일 공개됐다. 11월 28일에는 PR #186 병합본 `e333197`(타임라인·창 활성화 자동 동기화, 빠른 기록 UX 통일, `오티티라인` 키워드 7/7 및 한·영 v2 등록정보)을 `2.0.4.0`(제출 `1152921505702533827`, `Certification`, `Errors = 0`)으로 제출했으며, 11월 29일 시점 한국·미국 카탈로그 공개판은 아직 `2.0.3.0`이다. [패키지 해시와 제출 이력](../../../docs/changes/v2-follow-up.md#windows-후속-기능-통합-반영-2026-11-22-차기-v2020-후보) · [2.0.4.0 main CI](https://github.com/chawon/ott/actions/runs/46150384221)

11월 23일 한국·미국 카탈로그 모두 `ChawonLee.ottline_2.0.1.0_neutral_~_ry7416pek43sa`를 제공했다. 이 업데이트에는 서버 계정 삭제 수정이 포함되며, 같은 날 Store 설치판(`ChawonLee.ottline_2.0.1.0_arm64__ry7416pek43sa`)에서 서버 삭제 성공 시 로컬 초기화와 오프라인 실패 시 기록 보존 실기기 검증을 완료했다. [한국 카탈로그](https://displaycatalog.mp.microsoft.com/v7.0/products?bigIds=9NSVNZGDMGF5&market=KR&languages=ko-KR) · [미국 카탈로그](https://displaycatalog.mp.microsoft.com/v7.0/products?bigIds=9NSVNZGDMGF5&market=US&languages=en-US) · [검증 항목](../features/delete-sync.md#windows-확인-사항)

첫 네이티브 버전 `2.0.0.0`은 11월 18일 정식 설치와 기존 PWA 업데이트 후 브라우저 세션 이어받기를 확인했다. [전환 기록](../../../docs/windows-native-v2-transition.md)

## 패키징과 웹 유입

- 새 제출은 [`native-windows-release.yml`](../../../.github/workflows/native-windows-release.yml) 및 [`publish-msstore.ps1`](../../../apps/windows-native/scripts/publish-msstore.ps1)을 사용한다. 등록용 에셋은 [`packaging/StoreListing`](../../../apps/windows-native/packaging/StoreListing)에 있다.
- 웹 배너, 빠른 기록 저장 후 CTA, 서비스 소개 카드 및 브라우저 확장 연결의 Store 링크에는 각각 캠페인 `cid`가 붙는다. 웹 CTA 클릭과 Store 설치는 별도 지표다. [Web/API 배포 기록](../../../docs/desktop-acquisition-rollout-2026-11-18.md)
- 실제 앱의 빠른 기록 단축키는 `Ctrl+Shift+O`다. 한·영 웹 문구도 2026-11-19 배포된 [PR #138](https://github.com/chawon/ott/pull/138)에서 정정했다.

[초기 PWABuilder 계획](../../../docs/archive/desktop/ms-store-pwa-plan.md) · [이전 스토어 문구](../../../docs/archive/desktop/ms-store-listing-copy.md)
