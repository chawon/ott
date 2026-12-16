# 첫 기록 전후의 홈과 ‘함께’

[기획 검토 #303](https://github.com/chawon/ott/issues/303#issuecomment-7733221991) · [Web/PWA #304](https://github.com/chawon/ott/issues/304) · [Android #305](https://github.com/chawon/ott/issues/305)

## 홈에 표시하는 내용

자신의 기록을 보러 온 사용자가 홈에서 다른 사람의 이야기를 반복해서 보게 되는 문제를 줄인다. ‘함께’ 탭은 모든 상태에서 이용할 수 있다.

| 기기 상태 | 홈 |
| --- | --- |
| 최초 조회나 복원 중이고 기록이 아직 없음 | 첫 기록 추천과 ‘함께’ 미리보기를 보류한다. 이미 보이는 개인 기록은 동기화 중에도 유지한다. |
| 기록 0건이 확인됨 | 첫 기록 추천을 유지하고 실제 공개 이야기만 최대 4건 보여 준다. 글이 없거나 조회에 실패하면 목록을 숨긴다. 추천도 숨겨진 경우 ‘함께’ 링크만 남긴다. |
| 보고 싶어요·읽고 싶어요만 있음 | ‘아껴둔 이야기’(Saved for later)에 최근 담은 영상과 책을 최대 4건 보여 준다. 메모를 고쳐도 담은 순서를 유지한다. |
| 진행·완료 기록이 있음 | 기존 개인 홈을 표시한다. |

첫 로컬 저장부터 오프라인에서도 홈 하단 미리보기를 숨긴다. 추천용 인기 작품을 공개 이야기 목록에 넣지 않는다. 기록 ID와 기기 연결, 동기화 대기열, 공통 API와 저장 형식은 유지한다. 데이터 이전은 필요 없다. Web에서 문제가 생기면 이전 운영 커밋 `53ad93f`를 재배포할 수 있다. Google Play 공개 이후의 수정은 더 높은 버전 코드로 제출한다.

## 2026년 12월 16일 출시와 확인

- [Web #307](https://github.com/chawon/ott/pull/307)의 [병합 CI](https://github.com/chawon/ott/actions/runs/49684399964)와 [운영 배포](https://github.com/chawon/ott/actions/runs/49685216099)를 확인했다. 운영 Web은 `2fb25fd9fedf1c12bcb366283366dd6ad30c79d7`, 공통 API는 기존 `53ad93f`다. [운영 설정](https://github.com/chawon/ott/commit/b941f6ac23094d8c9408bfc1466f4a77631c6964)과 이미지·앱 버전이 일치했고 Argo CD 상태는 `Synced`와 `Healthy`였다.
- [한국어 홈](https://ottline.app/) 390px와 [영어 홈](https://ottline.app/en) 1440px에서 첫 기록 추천 및 실제 공개 목록과 일치하는 미리보기를 확인했다. 새 Chromium 프로필에서 서버 쓰기를 차단하고 첫 작품을 담았다. 초안일 때는 저장되지 않았으며 오프라인에서 담은 작품과 대기열이 각각 1건씩 유지됐다. 새로고침 후 ‘아껴둔 이야기’가 나타나고 홈 미리보기용 공개 글과 인기작은 다시 요청하지 않았다.
- 같은 운영 Web 컨테이너와 합성 API로 [홈 회귀 테스트](https://github.com/chawon/ott/blob/2fb25fd9fedf1c12bcb366283366dd6ad30c79d7/apps/web/scripts/test-home-record-state.mjs) 8건을 통과했다. 전환 중 버전 조회에서 일시적으로 502가 발생했다. 이후 09시 41분 57초부터 09시 43분 18초까지(KST) 공개 버전·한·영 홈·공개 목록 확인이 5회 연속 통과했다. [Web 배포 설정](../../deploy/oke/web-deployment.yaml)의 준비 상태 점검은 #304 후속 검토에 남겼다.
- [설치형 Chromium 검증](https://github.com/chawon/ott/issues/304#issuecomment-7734206061)에서 오프라인 첫 저장과 연결 복구 후 같은 프로필 재실행을 확인했다. Android·iOS 실기기의 모바일 브라우저 확인은 #304에 남긴다.
- [Android #308](https://github.com/chawon/ott/pull/308)의 [병합 CI](https://github.com/chawon/ott/actions/runs/49684389923)가 통과했다. [서명 빌드 첫 실행](https://github.com/chawon/ott/actions/runs/49684823211/attempts/1)은 대화방 더보기 메뉴 테스트에서 시간 초과가 발생했다. [같은 커밋의 두 번째 실행](https://github.com/chawon/ott/actions/runs/49684823211/attempts/2)에서 단위 테스트·린트·서명 빌드와 R8 검증을 통과했다. `app.ottline 2.0.11 (35)`의 AAB 서명을 검증하고 [이전 제출본](https://github.com/chawon/ott/actions/runs/49119801172)과 업로드 인증서가 일치하는지 확인했다.
- Android팀이 09시 55분 52초(KST)에 `main` `f5628c4`에서 `app.ottline 2.0.11 (35)`를 Google Play 정식 트랙에 제출했다. [Play 배포](https://github.com/chawon/ott/actions/runs/49687079240)에서 `production`·`completed`·100%를 확인했다. 사전 검증한 `2fb25fd`와 Android 소스, 출시 워크플로, 서명 AAB가 일치했다.
- [Android팀 제출 보고](https://github.com/chawon/ott/issues/305#issuecomment-7755184884) 당시 09시 56분에는 이전 버전이 표시됐다. 본부가 12시 39분(KST)에 [한국](https://play.google.com/store/apps/details?id=app.ottline&hl=ko&gl=KR)·[미국](https://play.google.com/store/apps/details?id=app.ottline&hl=en&gl=US) Google Play에서 모두 `2.0.11`을 확인했다. 정확한 공개 시작 시각은 확인되지 않았다.
- 정식 설치판에서 업데이트 후 기록·기기 연결 유지, 한·영 화면과 700dp 전후 배치, 오프라인 첫 저장, 재설치 복원과 대화방 더보기 메뉴는 [Android #305](https://github.com/chawon/ott/issues/305)에서 확인한다.

## 확대 판단

Apple·Windows는 기존 홈을 유지한다. 두 플랫폼의 공개를 확인한 다음 날인 2026년 12월 17일을 관찰 첫날로 잡는다(KST). 12월 30일까지 14일간의 결과를 직전 14일과 비교한다. 필요하면 2027년 1월 13일까지 28일로 늘려 직전 28일과 비교한다. 운영자와 QA를 제외하고 첫 기록 전환, 기존 기록 사용자의 ‘함께’ 탭 진입·참여, 담은 작품만 있는 사용자의 후속 기록을 [#169](https://github.com/chawon/ott/issues/169) 기준으로 점검한다. 출시 시점에는 효과를 판단하지 않는다.
