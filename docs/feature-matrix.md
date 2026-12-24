# 공통 기능 기준과 플랫폼별 차이

- **1차 감사 기준일**: `2026-11-22` (본부 검토 반영 보완판). 11월 28일 Windows `2.0.3.0` 공개와 기존 ARM64 설치판 업데이트를 확인했다. [Microsoft Store 근거](../wiki/pages/platforms/ms-store.md)
- 11월 24일 Apple 항목을 `2.0.1` 공개판과 병합본 `5567dd5`의 CI 결과로 갱신했다. [Apple 출시·검증 기록](https://github.com/chawon/ott/issues/163#issuecomment-7119018051)
- **기준 소스 / 운영 반영**: `main` [`4db7be6`](https://github.com/chawon/ott/commit/4db7be6) · Web·API 통합 운영 반영 [`c693fd8`](web-api-rollout-2026-11-22.md) · Windows 후속 병합 [`b6baa17`](https://github.com/chawon/ott/commit/b6baa17)([PR #156](https://github.com/chawon/ott/pull/156), [main CI](https://github.com/chawon/ott/actions/runs/45000851496))
- **연결 업무**: [기획 이슈 #157 (1차 감사)](https://github.com/chawon/ott/issues/157) · [기획 이슈 #158 (다음 사이클 제안)](https://github.com/chawon/ott/issues/158) · [기획 이슈 #159 (경쟁 리서치)](https://github.com/chawon/ott/issues/159)

- 11월 26일 한국·미국 Google Play에서 `2.0.5` 공개를 확인했다. 아래 Android 열의 공개 상태는 해당 버전의 게시 기록을 가리킨다. 이어받기 보완 `2.0.6 (30)`은 서명 후보이며 설치판 검증은 #149에서 이어간다. [Android 인수](https://github.com/chawon/ott/issues/149#issuecomment-7182015348)

이 문서는 목표 지원 범위와 확인된 차이를 관리한다. 앱 버전·공개 상태는 [플랫폼 현황](platforms.md), 세부 데이터 의미는 [공통 계약](product-contracts.md)을 따른다.

## 기록 방식

정책과 반영 상태를 두 축으로 기록한다.

| 축 | 값과 의미 |
| --- | --- |
| 목표 지원 범위 | **공통 필수**: 해당 기능을 지원하는 앱의 결과·데이터 의미를 맞춘다. **플랫폼 특화**: OS·입력·화면에 맞춘 확장이다. **명시적 미지원**: 해당 채널의 역할 밖이며 사유가 있다. **종료**: 제거와 이전 앱 호환을 추적한다. |
| 실제 반영 상태 | **미확인**, **대기**, **구현 중**, **PR 검증**, **병합**, **배포/심사**, **공개 확인**, **실사용 확인**. 각 값에 기준 SHA·버전·날짜 또는 근거 링크를 붙인다. |
| 차이 판정 | **허용된 차이**: 제품/플랫폼 사유가 합의됐다. **추가 반영 필요**: 공통 목표를 아직 충족하지 못했다. **확인 필요**: 근거가 부족하다. **종료 이행 중**: 이전 설치판과 호환하며 제거한다. |

`미확인`을 미지원으로 처리하지 않는다. PR 병합·CI 통과를 공개 출시나 실기기 확인으로 처리하지 않는다. 프로젝트 카드의 네 가지 상태는 업무의 진행을 나타내며 위 반영 근거를 함께 남긴다.

## 채널별 지원 범위 기준

| 대상 | 함께 유지할 경험 | 플랫폼에 맞춰 확인할 부분 |
| --- | --- | --- |
| Web/PWA | 기록·수정 이력·계정 연결·동기화·공개 대화의 공통 의미 | 창 폭·키보드/터치, 브라우저 저장소, 설치형 PWA 캐시·재진입·오프라인 범위 |
| Android 폰·태블릿 | 같은 계정·기록·동기화·함께 동작 | 폰/태블릿·폴더블의 화면 전환, OS 권한·알림·기존 TWA 복구 |
| iPhone | 같은 계정·기록·동기화·함께 동작 | 작은 화면·OS 공유/확장과 이전 Expo 설치판 업데이트 |
| iPad | iPhone과 같은 데이터·행동 결과 | 가로/세로·Split View·2단 탐색과 선택 상태 |
| macOS | 같은 기록·연결·함께의 의미 | 큰 창·키보드·메뉴 막대·Spotlight·브라우저 이어받기 |
| Windows | 같은 기록·연결·함께의 의미 | 큰 창·키보드·스토어 패키지·브라우저/PWA 이어받기 |
| Chrome·Edge·Whale 확장 | Web/앱 빠른 기록으로 제목·플랫폼을 전달하는 보조 진입 | 브라우저 권한·패키지·기존 세 스토어 게시·설치 결과. 전체 기록 앱의 화면 집합을 요구하지 않는다. |
| 토스 인앱 | 채널 전략에 정한 검색·기록·타임라인과 연결의 핵심 흐름 | 별도 공개 번들·인앱 환경. 추가 기능은 해당 채널의 채택 범위를 먼저 정한다. |
| ChatGPT 앱 | 동기화한 타임라인을 읽기 전용으로 연결한다. 메모·장소·상황은 선택 동의한 경우에만 공유한다. | 첫 기록은 ottline에서 직접 저장한다. [운영 서버와 디렉터리 공개판](changes/chatgpt-next-version-244-2026-12-19.md#12월-19일-운영-인수)을 구분해 확인한다. |

상세 채널 범위는 [확장·토스·ChatGPT 전략](changes/v2-channel-strategy.md)을 따른다. Web과 PWA, Android 폰과 태블릿처럼 소스를 공유하는 대상도 설치·화면·캐시·OS 조건이 다르면 검증 근거를 나눈다.

## 기능별 공통 기준

| 기능 | 목표 범위 | 함께 유지할 의미·완료 결과 | 차이와 검증에서 확인할 것 |
| --- | --- | --- | --- |
| 1. 검색과 작품 선택 | 공통 필수 | 기존 작품·시즌·책 판본 ID를 보존하고 언어/출처 계약을 따른다. | `X-Book-Search-Capability`, TMDB/Google Books 출처 표기와 KO/EN, 이전 앱 호환 |
| 2. 기록 저장·수정·이력 | 공통 필수 | 상태·감상 시점·TPO·느낌·시즌/에피소드와 수정 이력의 의미를 맞춘다. | 폼 배치·입력 방식은 플랫폼에 맞추고 서버 이력 포함 대조 |
| 3. 계정·기기 연결 | 공통 필수 | 같은 계정의 기록을 이어 쓰며 기존 데이터와 미동기화 변경을 보존한다. | 코드 입력·복구 카드·브라우저 이어받기·확장 브리지와 실패 후 재시도 |
| 4. 동기화·오프라인 | 공통 필수 | 로컬 우선 저장, outbox, push/pull, 중복 방지·충돌 복구 계약을 유지한다. | push/pull 계약 일치, 기존 미반영 기록 복구, 충돌 해소 안전성, 오프라인·재접속 검증 |
| 5. 함께 목록·상세·댓글·반응 | 공통 필수(2단은 플랫폼 특화) | 선택한 이야기와 댓글·반응 대상이 일치하고 저장 뒤 같은 작품 이야기 연결을 이어간다. | 작은 창은 목록→상세, 큰 창은 목록/상세 2단. 검색·필터·정렬·선택 경합·오류 상태 |
| 6. 함께 큐레이터 종료 | 종료 | 신규 질문 생성·게시를 종료하고 개인 기록·대화·댓글·보관 자료는 보존한다. | 구형 앱의 빈 배열 호환, 플랫폼별 fallback·질문 UI·조회 제거 |
| 7. 리포트·서가·공유·추천 | 공통 필수(OS 공유는 플랫폼 특화) | 같은 기록을 기준으로 해석하며 KDC 서가·공유 카드·내보내기·미래의 타임라인 복구 계약을 맞춘다. | 서버 리포트/KDC/추천 복구(동일 요청 재시도·타임아웃), OS별 이미지 저장/공유 |
| 8. 삭제·초기화 | 공통 필수 | 사용자용 개별 기록 삭제를 제공하지 않고, 로컬 초기화와 서버 계정 전체 삭제를 구분한다. | 실패 시 로컬 데이터와 UI 상태 정직한 보존(성공 안내 오노출 금지), 설치판 검증 |
| 9. 기기 표기·계측 | 공통 필수 | 폰/태블릿/데스크톱을 구분해 표시하면서 기존 플랫폼·계정 집계 계약을 보존한다. | 기기 라벨 판별, 플랫폼/OS/기기 유형 계측 정합성 |
| 10. 언어·접근성·상태 안내 | 공통 필수 | KO(해요체)/EN(`sentence case`), 표준 용어(`복구 카드`·`기록 연결 코드`·`내 공간`/`My space`·`함께 나누기`), 영상·책 대칭 문구와 조회 중·부재·오류(다음 행동 포함)·저장 상태의 의미를 맞춘다. | 타 언어 하드코딩 문구 0건, 공개 안내(`/about`·`/guide`·`/faq`) 정합성, 접근성 속성, 키보드/터치 조작 |

---

## 플랫폼별 1차 감사 현황 (`main` `4db7be6`, `2026-11-22`)

> 정책 표기: **공통 필수**, **플랫폼 특화**, **명시적 미지원**, **종료**.
> 실제 반영 상태는 **소스 병합 · CI · 스토어/운영 공개 · 실기기/실사용 확인**을 분리해 기록하며, 미검증 항목은 **미확인**으로 둔다.

| 기능 | API (`c693fd8`) | Web / PWA (`c693fd8`) | Android 폰·태블릿 (`2.0.5` 공개) | iPhone · iPad (`2.0.1` 공개) | macOS (`2.0.1` 공개) | Windows (`2.0.3.0` 공개) | 보조 채널 (확장 · 토스 · ChatGPT) |
| --- | --- | --- | --- | --- | --- | --- | --- |
| **1. 검색·선택** | **공개 확인** (TMDB·Kakao/Google Books·ISBN 보존) | **공개 확인** (Pod 검증; 출처 표기·부분 실패 안내; 설치 PWA **미확인**) | **공개 확인** (`2.0.5` `37eda7f` 소스 확인; 출처·`sourceUrl` 구현; 실기기 **미확인**) | **공개 확인** (`2.0.0` 소스·CI 확인; TMDB/Google Books 출처 포함) | **공개 확인** (`2.0.0` `apple-core` 공유) | **추가 반영 필요** (검색 동작하나 `sourceUrl` 미파싱, TMDB·Google Books 출처 표기 누락) | 확장: **플랫폼 특화**(OTT 6종 캡처) / 토스: 공개 번들 **미확인** / ChatGPT: **명시적 미지원** |
| **2. 저장·수정·이력** | **공개 확인** (이력 조회 [#292](https://github.com/chawon/ott/pull/292) [운영 반영](https://github.com/chawon/ott/actions/runs/48976022566/attempts/2)) | **공개 확인** (전 필드·TPO·시즌/에피소드·이력·FirstLogActivation) | **공개 확인** (전 필드·TPO·시즌/에피소드·서버 이력·FirstLogActivation) | **공개 확인** (전 필드·TPO·시즌/에피소드·서버 이력·FirstLogActivation) | **공개 확인** (`apple-core` 공유·FirstLogActivation) | **추가 반영 필요** (기본/TPO·로컬 이력 지원; **시즌/에피소드 UI 미바인딩**, **서버 이력 조회 미호출**) | 확장: **플랫폼 특화**(웹 프리필) / 토스: 실번들 **미확인** / ChatGPT: **명시적 미지원**(읽기 전용) |
| **3. 계정·기기 연결** | **공개 확인** (**추가 반영 필요**: 신규 등록 고아 기록 귀속 `#155`) | **공개 확인** (페어링·복구 카드·`?native_handoff=1`·Windows 확장 브리지; macOS 브리지·배너는 설치판 검증 대기) | **공개 확인** (페어링·복구 카드·TWA 복구·위젯·공유; 이어받기 보완 `#154`는 `2.0.6` 서명 후보, Chrome 복귀 실기기 확인 대기) | **공개 확인** (페어링·복구 카드·Expo 이전·위젯·공유·Siri. 기존 Expo 설치에서 업데이트할 때 미동기화 기록 보존은 실기기 확인 대기) | **공개 확인** (페어링·복구 카드·메뉴 막대·Spotlight. `2.0.0 (27)` 스토어판의 빠른 기록 URL 실행 확인. `2.0.1` Safari·Chrome 이어받기와 입력값은 실기기 확인 대기) | **실사용 확인** (`2.0.0.0` PWA→네이티브 핸드오프 확인; 위젯·트레이·단축키; 확장→앱 프리필 실기기 **미확인**) | 확장: Chrome `0.1.0` 공개(소스 `0.1.1`; Edge/Whale **미확인**; `capture_source_url`/`tabs` 미정리) / 토스: **미확인** / ChatGPT: OAuth 유지(**미운영**) |
| **4. 동기화·오프라인** | **공개 확인** (`/sync/push`·`/sync/pull`·`stale` 판정) | **실사용 확인**. 설치 PWA에서 충돌 후 후속 기록이 한 번 전송됐다. `33942ae`에서 삭제 기록 정정과 미전송 편집 보존도 확인했다. [설치 PWA 검증](https://github.com/chawon/ott/issues/162#issuecomment-7162996402) · [기존 캐시 복구](changes/api-active-log-lists-182-2026-11-26.md) | **공개 확인** (Room·outbox·WorkManager·중복 병합 `#134`) | **공개 확인** (SQLite·outbox·LWW pull·충돌 처리) | **공개 확인** (`apple-core` 공유) | **공개 확인**. PR #172의 삭제·편집 경합 보완을 포함한 `2.0.3.0`이 공개됐다. 기존 ARM64 설치판 업데이트를 확인했고 교차 기기 검증은 진행 중이다. [공개·설치 근거](../wiki/pages/platforms/ms-store.md) | 확장·ChatGPT: **명시적 미지원** / 토스: 실번들 **미확인** |
| **5. 함께·댓글·반응** | **공개 확인** (목록·상세·댓글·`PUT /reactions`·`/discussions/connection`) | **공개 확인** (`c693fd8` 2단·4상태·`/discussions/connection`; 설치 PWA·태블릿 터치 **미확인**) | **공개 확인** (`2.0.5` `>=700dp` 2단·경합 안전·반응; 저장 후 `/discussions/connection` 미전환) | **공개 확인** (iPad 700pt 이상 2단, `/discussions/connection`, 직접 링크와 오류·재시도. 가로·세로·Split View 전환 시 선택 유지는 공개 설치판 확인 대기) | **공개 확인** (2단, `/discussions/connection`, 영화·시리즈·책 필터와 정렬, 작품 전환 시 댓글·반응 일치, 오류·재시도) | **공개 확인 (실기기 확인 대기)** (`2.0.2.0`에 `#156` `>=980px` 2단·`PUT /reactions`·내 반응 조회·댓글·경합 가드 반영 공개 완료; 공개 설치판 실기기 **미확인**; 저장 후 `/discussions/connection`·종류 필터 미포함) | 확장·ChatGPT: **명시적 미지원** / 토스: 실번들 **미확인** |
| **6. 함께 큐레이터 종료** | **공개 확인** (`c693fd8` `200 []`·쓰기 `410`·자동화 제거·보관 보존) | **공개 확인** (`c693fd8` UI/조회/이벤트 제거·BFF `410`; 설치 PWA **미확인**) | **공개 확인** (`2.0.5` `#148` 완전 제거·회귀 테스트; 실기기 **미확인**) | **공개 확인** (`2.0.1`에서 큐레이터 화면·조회 제거. 공개 설치판에서 한국어·영어 및 요청 확인 대기) | **공개 확인** (`2.0.1`에서 큐레이터 화면·조회 제거. 공개 설치판에서 한국어·영어 및 요청 확인 대기) | **공개 확인 (실기기 확인 대기)** (`2.0.2.0`에 `#156` 배너·조회·fallback 전면 제거 반영 공개 완료; 공개 설치판 실기기 확인 대기) | 확장·ChatGPT: **명시적 미지원** / 토스: 출시 브랜치 부재 기록, 실번들 **미확인** |
| **7. 리포트·서가·공유·추천** | **공개 확인** ([이야기 티켓 발행·조회·닫기](changes/story-ticket-sharing-2026-12-06.md#12월-14일-운영-확인), 리포트·KDC·추천 `requestId`/일 3회) | **공개 확인** (이야기 티켓 발행·수신, 리포트·KDC·공유 카드·CSV·추천 복구 `#145`; 설치 PWA·운영 횟수 실측 **미확인**) | **공개 확인** (리포트·KDC·공유 카드·CSV·추천 `125s` 복구) | **공개 확인** (리포트·KDC·공유 카드·CSV·추천 90초 복구. 격리 계정에서 생성 1회 차감·동일 요청 재시도 추가 차감 0회 확인. 공개 앱의 응답 유실 복구 확인 대기) | **공개 확인** (`apple-core` 공유·온디바이스 공유 카드. 데스크톱·알림 센터 위젯 3종은 macOS 15.8.3 서명 Release에서 확인) | **공개 확인 + 추가 반영 필요** (`2.0.2.0`에 `#156` 추천 복구·`60s` 타임아웃·영속 요청 복구 반영 공개 완료, 실기기 확인 대기; **서버 리포트·KDC 분류 API 미연동**) | 확장: **명시적 미지원** / 토스: 이미지 저장·텍스트 공유(실번들 **미확인**) / ChatGPT: 읽기 전용 조회(**미운영**) |
| **8. 삭제·초기화** | **공개 확인** (개별 삭제 없음·`DELETE /api/auth/account`) | **공개 확인** (개별 삭제 없음·로컬 초기화 vs 서버 삭제 실패 보존) | **공개 확인** (개별 삭제 없음·로컬 초기화 vs 서버 삭제 실패 보존) | **공개 확인** (`2.0.1`에서 실패 시 기록·연결·입력 보존과 오류·재시도, 서버 2xx 후 초기화. 공개 설치판 실기기 검증은 `#163`) | **공개 확인** (`2.0.1`에서 실패 시 기록·연결·입력 보존과 오류·재시도, 서버 2xx 후 초기화. 공개 설치판 실기기 검증은 `#163`) | **실사용 확인** (`2.0.1.0` `#140` 수정 공개 및 11월 23일 Store 설치판 `arm64`에서 삭제 성공 로컬 초기화·오프라인 실패 보존 실기기 확인 완료) | 확장·ChatGPT: **명시적 미지원** / 토스: **미확인** |
| **9. 기기 표기·계측** | **공개 확인** (`c693fd8` iPad/Android Tablet 판별·QA 13종 검증) | **공개 확인** (새 라벨 문자열 호환; **추가 반영 필요**: iPadOS 데스크톱 Safari `osFamily="macos"` 불일치) | **공개 확인** (`2.0.5` `android_native` + Tablet UA + 계측; 실기기 `#147` **미확인**) | **공개 확인** (iPad UA와 계측. 격리 계정 API에서 `iPad App · iPadOS`를 확인했다. 공개 설치판의 기존 기기 ID는 `#147`에서 확인) | **공개 확인** (`macos_native`와 계측. 격리 계정 API에서 `macOS App · macOS`를 확인했다. 공개 설치판 확인 대기) | **공개 확인 (`2.0.2.0` · `#161`, 실기기 확인 대기)** (`2.0.2.0`에 `#168` 동적 `UA`/`windowsAppVersion`, `first_log_create`/`log_create`, `X-Client-Id`/`sessionId`/`locale` 보정 반영 공개 완료; 공개 설치판 실기기 확인 대기) | 확장·토스·ChatGPT: 별도 채널 집계(토스 실측 **미확인**) |
| **10. 언어·접근성·상태** | **공개 확인** (`Accept-Language` KO/EN) | **공개 확인** (KO/EN·접근성·오류/부재 상태) | **공개 확인** (KO/EN·상태 안내·Compose semantics) | **공개 확인** (KO/EN·접근성. 함께 조회 및 계정 삭제 실패 시 오류와 재시도 안내 추가) | **공개 확인** (KO/EN·접근성. 함께 조회 및 계정 삭제 실패 시 오류와 재시도 안내 추가) | **부분 개선 + 추가 반영 필요** (`#156`에서 공통 5종 풋터·안내 4종·문의함 병합; 일부 런타임 토스트·리캡 문구 한국어 하드코딩 및 접근성 속성 보강 필요) | 확장: `_locales` KO/EN / 토스: **미확인** / ChatGPT: KO/EN(**미운영**) |

---

## 차이 대장 (1차 감사 반영 · `2026-11-22`, 기준 `main` `4db7be6`)

차이마다 **영향 사용자·기능, 목표 지원 범위, 현재 버전/근거, 허용 사유 또는 누락, 담당·관련 카드, 재검토 조건**을 기록한다.

### A. 최우선 조치 필요 (데이터 신뢰·계정 삭제 안전성·권한 경계 확인)

| 항목 | 영향 사용자·기능 | 목표 지원 범위 | 현재 버전·근거 (`main` `4db7be6`) | 차이 판정 및 사유/누락 | 담당·관련 카드 | 재검토 시점·조건 |
| --- | --- | --- | --- | --- | --- | --- |
| **Windows 동기화와 기존 미반영 기록 복구** | 같은 기록을 Windows·모바일·웹에서 보는 사용자 | 공통 필수 | `2.0.2.0`의 [push 계약 복구 #168](https://github.com/chawon/ott/pull/168)에 구버전 ID의 삭제 반영과 삭제·편집 경합 처리를 추가했다. [PR #172](https://github.com/chawon/ott/pull/172) · [병합본 `7154328` CI](https://github.com/chawon/ott/actions/runs/45615633182) | **공개 확인**. 11월 28일 한국·미국 카탈로그와 본부 ARM64 설치판에서 `2.0.3.0`을 확인했다. [공개·설치 근거](../wiki/pages/platforms/ms-store.md) | Windows 담당 · [#161](https://github.com/chawon/ott/issues/161) · [#158](https://github.com/chawon/ott/issues/158) | 기존 기록·이력이 남고 최신 감상이 모바일·웹에 한 번씩 반영됨을 확인할 때 |
| **Web 동기화 충돌 후 대기열 복구** | 여러 기기에서 같은 기록을 수정하는 사용자 | 공통 필수 | `stale` 거절 시 계정·기록 ID·서버 최신 버전·대상 outbox 작업을 확인하고 해소한다. | **실사용 확인**. 11월 25일 운영 `8c8b064`에서 설치 PWA가 충돌 뒤 후속 기록을 한 번 전송했고 재시작 후 대기열이 비었다. [설치 PWA 검증](https://github.com/chawon/ott/issues/162#issuecomment-7162996402) | Web/PWA 담당 · [#162](https://github.com/chawon/ott/issues/162) | 11월 25일 인수 완료. 11월 26일 기존 설치판의 캐시 정정과 미전송 편집 보존도 확인했다. [기존 캐시 복구](changes/api-active-log-lists-182-2026-11-26.md) |
| **Apple(iOS/iPadOS/macOS) 서버 계정 삭제 실패 UI 오류** | Apple 앱에서 서버 계정 전체 삭제 중 네트워크/HTTP 오류를 겪는 사용자 | 공통 필수 | `2.0.0 (27)`에서 실패 시에도 성공을 표시하던 UI를 수정했다. `2.0.1` 공개, 병합본 macOS 6/6·iOS 20/20 통과. [공개 및 CI 근거](https://github.com/chawon/ott/issues/163#issuecomment-7119018051) | **공개 설치판 확인 필요 (높음)**. 오프라인 실패 시 로컬 데이터·연결·입력을 유지하고 재시도를 안내한다. 서버 2xx 뒤에만 로컬을 초기화한다. | Apple 공통 담당 · [#163](https://github.com/chawon/ott/issues/163) (`2.0.1` 묶음) | iPhone·iPad·Mac 스토어 설치판에서 실패 보존·재시도·정상 초기화를 확인할 때 |
| **API 신규 계정 등록 고아 기록 귀속 방지** | 신규 계정 등록 경로 | 공통 필수 | `c693fd8` 운영 중 기준 시점 고아 기록은 0건([운영 기록](web-api-rollout-2026-11-22.md#데이터-보존)). | **추가 반영 필요**. 독립 API 안전성 이슈로 추적 중. | API 담당 · [#155](https://github.com/chawon/ott/issues/155) | `#155` PR·CI·운영 배포 확인 시 |
| **API 기록 이력 조회 권한 경계 검증** | 기록 수정 이력 조회 경로 | 공통 필수 | 활성 기기에서 해당 타임라인의 기록만 조회한다. | 12월 12일 [#292](https://github.com/chawon/ott/pull/292) [운영 반영](https://github.com/chawon/ott/actions/runs/48976022566/attempts/2). 배포한 실행 파일을 격리 DB에서 검증하고 구버전 요청 코드를 대조했다. [운영 검증](../wiki/log.md#2026-12-12-기록-수정-이력-조회) [#280](https://github.com/chawon/ott/issues/280)의 재설치 후 전체 이력 복원은 별도다. | API 담당 · 본부 | 승인된 검증 계정으로 기존 설치판의 이력 표시와 기기 연결 해제 확인 시 |
| **네이티브 앱(4대 OS) 재설치·기변 시 무로그인 자격 증명 복구** | `기록 연결 코드` 미보관 상태에서 앱 재설치·기기 변경하는 사용자 (`3. 계정·기기 연결` · `8. 삭제·초기화`) | 공통 필수(같은 기기 무조작 복구) / 플랫폼 특화(클라우드 새 기기 1회 확인) | iOS/iPadOS는 `ThisDeviceOnly` 키체인을 사용한다. Android·macOS·Windows는 같은 기기 재설치 복원과 새 기기 구분을 실기기에서 확인해야 한다 (`main` `9b3e12a`). [변경안](changes/native-reinstall-and-device-recovery-2026-12-05.md) | **추가 반영 필요**. 같은 기기·사용자 귀속을 확인하면 무조작 복구하고, 클라우드 금고(`account_cloud`, `deviceId` 제외) 새 기기는 1회 확인 후 `POST /api/auth/pair`로 새 기기 등록(API 변경 불필요). 수정 이력 전체 복원은 [#280](https://github.com/chawon/ott/issues/280)으로 연계 추적한다. | 제품 기획 [#234](https://github.com/chawon/ott/issues/234) · Android [#236](https://github.com/chawon/ott/issues/236) · Apple [#237](https://github.com/chawon/ott/issues/237) · Windows [#238](https://github.com/chawon/ott/issues/238) | 4대 네이티브 업데이트 백필·재설치 복구·초기화/계정삭제 분리 실기기 확인 시 |
| **재설치·기기 변경·새 브라우저 연결 후 기록 수정 이력 전체 복원** | 빈 DB 재설치·기변·새 브라우저 연결 사용자 (`2. 기록 저장·수정·이력` · `4. 동기화·오프라인`) | 공통 필수(기존 `sync/pull` 호환·별도 페이지 전체 백필·상세 우선 조회·멱등/세션 가드) | `GET /api/sync/pull`은 최신 기록·작품만 전송하고 `GET /api/logs/{id}/history`는 커서 없는 배열(기본 50·상한 200)이며, Windows(`2.0.5.0`)는 서버 이력을 호출하지 않고 로컬 합성 행만 저장해 재설치 시 수정 이력이 유실됨 (`main` `f54d3cb`). 선행 권한 경계 [#292](https://github.com/chawon/ott/pull/292)는 `146aab6` 운영 배포 완료. [변경안](changes/reinstall-history-recovery-2026-12-13.md) | **추가 반영 필요**. 기존 `sync/pull` 유지 + `GET /api/logs/history/page?logId=&limit=&cursor=`(`(recordedAt DESC, id DESC)` 키셋, 기본 50·상한 200) 신설, 본문·이력 완료 지점 분리, 복원 중 변경분 대조, 원본 `id` 멱등 `UPSERT`·로컬 미전송 보존·세션 전환 차단 및 `0/1/50/51/200/201`건·동일 시각 검증 적용. | 제품 기획 [#280](https://github.com/chawon/ott/issues/280) · API·Windows([#238](https://github.com/chawon/ott/issues/238))·Android([#236](https://github.com/chawon/ott/issues/236))·Apple([#237](https://github.com/chawon/ott/issues/237))·Web 담당 | API 선배포·검증 → Web 배포 → Windows·Android·Apple 서명 설치판 재설치 이력 1:1 대조 완료 시 |

### B. 1차 핵심 대조 사례 3건 및 플랫폼 정합성 공백

| 항목 | 영향 사용자·기능 | 목표 지원 범위 | 현재 버전·근거 (`main` `4db7be6`) | 차이 판정 및 사유/누락 | 담당·관련 카드 | 재검토 시점·조건 |
| --- | --- | --- | --- | --- | --- | --- |
| **월간 달력과 회상 카드** | 타임라인에서 날짜별 기록과 지난 감상을 찾는 사용자 | 공통 API·Web/PWA·Android·iPhone·iPad·macOS·Windows | [12월 21일 API·Web/PWA `b93b5b7`](changes/monthly-calendar-and-recall-2026-11-24.md#12월-21일-운영-확인) · [12월 22일 Android `2.0.12 (36)`](changes/monthly-calendar-and-recall-2026-11-24.md#12월-22일-android-공개와-설치판-검증) | 기기 시간대별로 조회하며 [Web `62d07da`](changes/ux-copy-and-content-alignment-2026-12-06.md#12월-21일-web-운영-확인)에서 회상 시점을 표시한다. 휴대폰 PWA 확인이 남았다. Android는 한·미 Play 공개 후 휴대폰에서 확인했다. TalkBack 상세 복귀와 폴더블·태블릿은 검증 중이다. [iPhone·iPad 2.0.5](changes/monthly-calendar-and-recall-2026-11-24.md#12월-23일-apple-심사-접수)는 한·미에 공개됐다. [Mac 2.0.5와 Windows 2.0.7.0](changes/monthly-calendar-and-recall-2026-11-24.md#12월-24일-mac과-windows-공개-확인)도 한·미에 공개됐다. Mac은 TestFlight 검증을 마쳤고 정식판 업데이트 확인이 남았다. Windows는 한·영 내레이터와 [ARM64 정식판 업데이트](https://github.com/chawon/ott/issues/347#issuecomment-8018290733)를 확인했다. x64는 패키지만 검증했다. | [API #344](https://github.com/chawon/ott/issues/344) · [Android #345](https://github.com/chawon/ott/issues/345) · [Apple #346](https://github.com/chawon/ott/issues/346) · [Windows #347](https://github.com/chawon/ott/issues/347) | 앱별 설치·공개 확인. 1월 19일 이후 이미지 저장·공유 검토 |
| **인기 시리즈의 시즌 표시** | 첫 기록과 검색창에서 인기 작품을 고르는 사용자 | 공통 API·Web/PWA | [12월 19일 운영 `4fdcd2c`](changes/popular-series-season-2026-12-19.md) | 최신 공개 시즌을 표시하고 초안은 내 진도를 우선한다. 기존 설치판의 작품 정보와 수정 방식을 유지한다. | [API #311](https://github.com/chawon/ott/issues/311) · [Web #312](https://github.com/chawon/ott/issues/312) | 네이티브에서 같은 목록을 적용할 때 시즌 선택과 이전 회차 해제를 함께 확인 |
| **첫 기록의 책 선택** | 기록이 없는 한·영 방문자 | 공통 API·Web/PWA 우선 | [12월 18일 운영 `b1b71a9`](changes/first-log-book-popular-rail-2026-12-06.md#12월-18일-운영-확인) | 최근 대화와 인기 도서에서 같은 판본은 한 번만 표시한다. 표지를 누르면 저장 전 초안이 열린다. | [API #255](https://github.com/chawon/ott/issues/255) · [Web #256](https://github.com/chawon/ott/issues/256) | 12월 19일~2027년 1월 15일의 표지 선택·직접 검색·첫 저장을 보고 네이티브 확대 판단 |
| **첫 기록 전후 홈의 ‘함께’** | 새로 시작하거나 작품을 담아 둔 사용자 | Web/PWA·Android 우선 | Web `2fb25fd` 운영 확인. Android `2.0.11 (35)` 한국·미국 Play 공개 확인. 정식 설치판 실기기 확인 대기. [홈 변경과 검증](changes/home-record-state-2026-12-16.md) | 첫 로컬 저장부터 미리보기를 숨긴다. ‘함께’ 탭은 유지한다. | [Web #304](https://github.com/chawon/ott/issues/304) · [Android #305](https://github.com/chawon/ott/issues/305) | 두 플랫폼 공개 후 14~28일간 첫 저장과 ‘함께’ 이용을 확인한 뒤 Apple·Windows 확대 판단 |
| **함께 큐레이터 종료 (공통)** | 전 플랫폼 `함께` 사용자 | 종료 | API·Web `c693fd8` 운영 완료. Android `2.0.5`·Windows `2.0.2.0`(`#156`, `2026-11-25` 공개)·Apple `2.0.1` 모두 공개판에 UI·조회 제거 반영 완료(실기기 확인 대기). 토스 출시 브랜치는 부재 기록(실번들 미확인). | **종료 이행 중**. Windows(`2.0.2.0`)·Apple(`2.0.1`)·Android(`2.0.5`) 공개 설치판의 UI·조회 0건 및 PWA·토스 실사용 확인이 남았다. | 관리 본부 · [공통 종료 카드](https://github.com/users/chawon/projects/1/views/2?pane=issue&itemId=313278873) · [Apple 제거](https://github.com/users/chawon/projects/1/views/2?pane=issue&itemId=313279211) | 모든 활성 스토어 공개판에서 큐레이터 조회·UI 0건 및 실기기 확인 시 |
| **큰 화면 함께 2단 (공통)** | 태블릿·데스크톱 `함께` 사용자 | 플랫폼 특화(배치) / 공통 필수(탐색 결과) | Web `c693fd8` 운영 완료. Android `2.0.5`·Windows `2.0.2.0`(`#156`, `>=980px` 2단·`PUT /reactions`·경합 가드, `2026-11-25` 공개)·Apple `2.0.1` 모두 공개 완료. iPad의 창 너비 전환·선택 유지, macOS의 종류 필터·정렬·댓글 및 반응 전환·재시도를 반영했다. | **허용된 차이(화면 폭 분기) + 공개 설치판 확인 대기(macOS·iPad `2.0.1`, Android `2.0.5`, Windows `2.0.2.0`, 설치형 PWA)**. | 관리 본부 · [공통 2단 카드](https://github.com/users/chawon/projects/1/views/2?pane=issue&itemId=313284669) · [iPad 점검](https://github.com/users/chawon/projects/1/views/2?pane=issue&itemId=313285015) | macOS/iPad `2.0.1`·Android `2.0.5`·Windows `2.0.2.0` 공개 설치판 탐색 검증 및 설치형 PWA/태블릿 확인 시 |
| **iPad·Android 태블릿 기기 표기** | 멀티 기기 연결 기기 목록·계측 | 공통 필수 | API `c693fd8` 운영 반영(QA 13종 통과). Apple 격리 계정 API에서 iPad·macOS 분류 확인. Android `2.0.5` UA 코드 일치. Web 표시 호환. **Web 계측**: iPadOS 데스크톱 Safari에서 `deviceType="tablet"` vs `osFamily="macos"` 불일치. | **확인 필요(실앱 `#147`) + 추가 반영 필요(Web iPadOS `osFamily`, Windows 버전/계측 필드 정합)**. | API·각 플랫폼 담당 · [#147](https://github.com/chawon/ott/issues/147) | iPad `2.0.1`·Android `2.0.5` 실기기 `/api/auth/devices` 및 Web 계측 정합 확인 시 |
| **Windows 추가 기능 정합성 묶음 (`#156` 이후 잔여)** | Windows 네이티브 기록·서가·영어 사용자 | 공통 필수 | `#156`으로 추천 복구(`#142`)·큐레이터 제거·함께 2단·`PUT /reactions`·공통 5종 풋터/안내가 병합됨. 잔여 공백: **시즌/에피소드 UI 미바인딩, 서버 이력·서버 리포트·KDC 분류 API 미연동, 검색 출처(`sourceUrl`/TMDB·Google Books) 표기 누락, 일부 영어 모드 한국어 하드코딩, 접근성 속성 보강**. | **추가 반영 필요**. 공개판 `2.0.3.0`의 #161 교차 동기화 검증 후 우선순위를 정한다. | Windows 담당 · [#158](https://github.com/chawon/ott/issues/158) | 기존 설치판의 기록 보존과 교차 동기화를 확인한 뒤 |
| **저장 뒤 같은 작품 이야기 연결 (`/discussions/connection`)** | 기록 저장 직후 공개 대화로 이어지는 사용자 | 공통 필수 | Web(`c693fd8`)·iOS/iPadOS/macOS(`2.0.0`) 구현 완료. Android는 일반 작품 조회 사용(다른 사람 댓글 유무 미판별). Windows 미구현. | **추가 반영 필요**. 큐레이터 종료 이후 `함께` 자생 연결의 핵심 경로. | Android·Windows 담당 · [#158](https://github.com/chawon/ott/issues/158) 3순위(가설) | Android·Windows 전환 및 실기기 확인 시 |
| **macOS 서비스 안내 및 웹→앱 브리지** | macOS 웹/확장 방문자 | 플랫폼 특화 | Web `/about`·`/guide`의 macOS·iPhone·iPad 안내 및 ChatGPT 제외는 `c693fd8` 반영 완료. Mac `2.0.0 (27)` 스토어 설치판에서 URL로 빠른 기록 앱 실행을 확인했다. Safari·Chrome의 기존 세션과 빠른 기록 입력값, Web 글로벌 배너·확장 연결은 담당 카드에서 검증한다. | **확인 필요(실기기 검증 대기)**. Mac 스토어 설치판 이어받기 확인 후 활성화 합의됨. | macOS·Web 담당 · [Web 안내](https://github.com/users/chawon/projects/1/views/2?pane=issue&itemId=313827749) · [Mac 설치판](https://github.com/users/chawon/projects/1/views/2?pane=issue&itemId=313827720) | Mac App Store 설치판 Safari/Chrome 이어받기·`ottline://quick` 검증 완료 시 |
| **확장·토스·ChatGPT 채널 범위** | 보조 채널 사용자 | 플랫폼 특화 / 명시적 미지원 | 확장: 소스 `0.1.1`에 `capture_source_url`·`tabs` 권한 미정리, Chrome 공개 `0.1.0`, Edge·Whale 버전 미확인. 토스: `chore/toss-inapp-current-release-20260517` 별도 번들(실번들·사용량 미확인). ChatGPT: 미운영(응답 축소·재제출 자료 미착수). | **허용된 차이(채널 역할 분화) + 확인 필요(스토어/라이브 번들 실측)**. | 확장·토스·ChatGPT 담당 · [채널 전략](changes/v2-channel-strategy.md) | 각 채널 실기기·콘솔 확인 완료 시 |
| **전 플랫폼 서비스 문구·용어·안내 정합성 및 `/about` 기기별 우선 안내** | 한국어·영어 전 채널 사용자 및 `/about` 방문자 (`10. 언어·접근성·상태 안내` · `3. 계정·기기 연결` · `5. 함께`) | 공통 필수(표준 용어·어조·매체 대칭) / 플랫폼 특화(기기별 스토어 첫 선택·오프라인 범위) | 1차 감사(`ed62672`) 및 12월 19일 2차 감사(`f970a0a`) 결과를 12월 24일 공개판(`main` `89d2209`)과 재대조했다. **Web/PWA는 12월 19일 [`ece9f67`](changes/ux-copy-and-content-alignment-2026-12-06.md#12월-19일-web-운영-확인)([#261](https://github.com/chawon/ott/issues/261))·`41e8129`([#244](https://github.com/chawon/ott/issues/244))에 이어 12월 21일 [`62d07da`](changes/ux-copy-and-content-alignment-2026-12-06.md#12월-21일-web-운영-확인)([#264](https://github.com/chawon/ott/issues/264)·[#339](https://github.com/chawon/ott/issues/339) 종결)로 1·2차 문구, 한·영 FAQ 7·8번, `#233` 오프라인 `내 공간` 링크 보존, 달력·회상 3구간 문구까지 운영 반영을 마쳤다.** 네이티브 공개판(`Android 2.0.12`, `iPhone·iPad·Mac 2.0.5`, `Windows 2.0.7.0`)은 1차 핵심 용어([#265](https://github.com/chawon/ott/issues/265)·[#266](https://github.com/chawon/ott/issues/266)·[#267](https://github.com/chawon/ott/issues/267) 종결)와 신규 월간 달력·회상 한·영 명칭·상세 복귀가 반영됐고, 기존 화면의 2차 보완 항목(3종 네이티브 소개 `토스 인앱`→`ChatGPT용 ottline` 교체, 스플래시 합쇼체, macOS 출시 전 문구, Android 가이드 저장 안내·가로 댓글 버튼 줄바꿈 `#265`, Windows 영문 XAML 2곳·`"나의 기록실"` 기본값·시청 배너 영문 분기 `#359`)과 브라우저 확장(`0.1.0`/`0.1.1`, `#268`) 문구 교정이 남아 있다. 현행 숫자형 CSV 열·셀 값은 [#263](https://github.com/chawon/ott/issues/263)으로 분리 유지한다. [변경안](changes/ux-copy-and-content-alignment-2026-12-06.md) | **Web 운영 공개 완료(`ece9f67` · `62d07da`) + 네이티브 2차·확장 잔여 추적**. 추가 Web 재배포는 불필요하며, 남은 네이티브 4-2절 항목과 브라우저 확장 문구는 각 플랫폼 차기 릴리스에서 [#259](https://github.com/chawon/ott/issues/259)로 추적한다. | 제품 기획 [#259](https://github.com/chawon/ott/issues/259) · Web [#261](https://github.com/chawon/ott/issues/261)(종결)·[#264](https://github.com/chawon/ott/issues/264)(종결)·[#339](https://github.com/chawon/ott/issues/339)(종결) · Android [#265](https://github.com/chawon/ott/issues/265) · Apple [#266](https://github.com/chawon/ott/issues/266) · Windows [#267](https://github.com/chawon/ott/issues/267)(종결)·[#359](https://github.com/chawon/ott/issues/359) · 확장 [#268](https://github.com/chawon/ott/issues/268) | 네이티브 차기 스토어판 및 확장 업데이트에서 남은 2차 보완 항목 반영·실기기 확인 시 |
| **Windows 느낌 점수(`4.5`/`1.5` vs `5.0`/`1.0`) 교차 기기 해석·지우기 동기화 및 CSV 열·셀 값 기준** | 다중 기기 동기화·느낌 지우기 및 CSV 내보내기·스프레드시트 사용자 (`2. 기록 저장·수정·이력` · `4. 동기화·오프라인` · `7. 리포트·공유` · `10. 언어·상태 안내`) | 공통 필수(교차 기기 느낌 경계 `4.5`·`3.0` 일치, `clearRating` 지우기/미변경 구분, CSV 기존 열 위치 보존 + `평점`·`느낌` 병기·수식 방어) / 허용된 차이(플랫폼별 CSV 보조 메타데이터 열 유지) | 12월 11일 API·Web 운영 반영. 12월 13일 [네이티브 소스 통합](changes/feeling-score-and-csv-contract-2026-12-08.md#출시와-복구). 기존 설치판은 느낌 경계와 CSV 구성이 다를 수 있다. | [Windows ARM64 2.0.6.0](https://github.com/chawon/ott/issues/275#issuecomment-7977714942)에서 업데이트 후 기존 점수·기록 ID 보존, 명시적 지우기의 기기 간 반영과 한·영 CSV N열을 확인했다. x64는 패키지 검증까지 마쳤다. Android·Apple의 정식 설치판 검증은 계속한다. | [공통 #263](https://github.com/chawon/ott/issues/263) · [Windows #275](https://github.com/chawon/ott/issues/275) · [Android #276](https://github.com/chawon/ott/issues/276) · [Apple #277](https://github.com/chawon/ott/issues/277) | API 선배포·검증 → Web 배포 → 네이티브 출시 및 경계값·오프라인 지우기·CSV 열 위치 검증 완료 시 |

---

## 1차 감사 미확인 목록 (본부·플랫폼 담당 검증 인계)

소스·PR·CI 통과만으로 완료 처리하지 않는 실사용·배포 확인 항목이다.

1. **Web / 설치형 PWA (`c693fd8`)**: 공개 Cloudflare 경유 브라우저 화면, 설치형 PWA 독립 창 설치·업데이트·종료/재실행·오프라인 재진입, 큰 화면 2단 창 크기 전환·태블릿 터치/확대, 추천 응답 유실 복구 및 실제 운영 OpenAI 생성 횟수 실측.
2. **Android.** 공개 `2.0.5 (29)`의 태블릿 기기 표기(#147), 함께 2단, 큐레이터 제거 및 이전 설치판 업데이트를 실기기에서 확인한다. `2.0.6 (30)`은 Play 반영 후 실제 Chrome에서 복귀했을 때 기존 기록·미전송 변경 보존과 실패 후 재시도를 확인한다. [이어받기 #149](https://github.com/chawon/ott/issues/149#issuecomment-7182015348)
3. **iOS / iPadOS (`2.0.1` 공개)**. 기존 Expo `1.0.4 (24)`에서 업데이트할 때 계정·기록·미동기화 변경 보존(`312000240`), 기존 기기 ID·표기(`#147`), 앱에서 추천 응답 유실 후 복구(`312248018`)를 확인한다. 삭제 실패·성공(`#163`), 큐레이터 제거, iPad 창 너비 전환 시 선택 유지도 공개 설치판에서 확인한다.
4. **macOS (`2.0.1` 공개)**. `2.0.0 (27)` 스토어판에서는 빠른 기록 URL로 앱을 여는 데까지 확인했다. `2.0.1`에서는 Safari·Chrome의 기존 기록·빈 세션·미동기화 기록 이어받기와 빠른 기록 화면의 제목·플랫폼(`313827720`), 기기 표기, 계정 삭제 실패·성공(`#163`), 함께 필터·정렬·큐레이터 제거를 확인한다.
5. **Windows.** `2.0.1.0`에서 계정 삭제를 검증했고, `2.0.2.0`에 함께 2단·큐레이터 제거·추천 복구가 포함됐다. 11월 28일 공개 `2.0.3.0`의 기존 ARM64 설치판 업데이트를 확인했다. 기존 기록·이력 보존과 모바일·웹 교차 동기화, 추천 복구·함께 2단·공통 안내·큐레이터 제거, 확장 → Web → `ottline://quick` 동작은 공개 설치판에서 확인한다. [공개·설치 근거](../wiki/pages/platforms/ms-store.md) · [동기화 검증 #161](https://github.com/chawon/ott/issues/161)
6. **보조 채널**: Edge Add-ons·Whale Store 최신 게시 버전 및 설치판 동작, 토스 콘솔 현재 라이브 번들·iOS/Android 토스 앱 검색→저장→재진입·사용량, ChatGPT Plugins 콘솔 기존 제출 건 상태.

---

기획 담당은 차이 대장을 관리하고 본부가 담당별 반영과 공통 완료를 판정한다. 이후 감사·실기기 확인과 PR·출시 결과가 쌓이면 위 기준표와 대장의 근거를 갱신한다.
