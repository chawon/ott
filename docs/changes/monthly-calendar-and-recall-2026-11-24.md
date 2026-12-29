# 포스터/표지 월간 기록 달력 및 저부담 회상 카드 기획 변경안

> **12월 21일 Web/PWA 공개 · 12월 22일 Android 공개 · 12월 23일 iPhone·iPad 공개 · 12월 24일 Mac·Windows 공개 확인** · 작성일 `2026-11-24` · 기준 `main` [`81b0a0c`](https://github.com/chawon/ott/commit/81b0a0c) · 연결: [#176](https://github.com/chawon/ott/issues/176) · [#158](https://github.com/chawon/ott/issues/158) · [#159](https://github.com/chawon/ott/issues/159) · [#169](https://github.com/chawon/ott/issues/169) · 기술 검토: [API #179](https://github.com/chawon/ott/issues/179) · [Web/PWA #180](https://github.com/chawon/ott/issues/180)

> **2026년 12월 20일 본부 결정**. 12월 21일 Web/PWA 1단계를 [공개했다](#12월-21일-운영-확인). 기술 검토는 [API #179](https://github.com/chawon/ott/issues/179)와 [Web #180](https://github.com/chawon/ott/issues/180), 구현과 검증은 [월 조회 API #323](https://github.com/chawon/ott/issues/323)와 [Web/PWA #324](https://github.com/chawon/ott/issues/324)에서 추적한다. [1월 제품 계획](january-2027-product-plan-2026-12-06.md)의 첫 단계에 해당한다.

---

## 제품 오너 확정 정책 (`2026-11-24`, [#176 본부 회신](https://github.com/chawon/ott/issues/176#issuecomment-7123200833))

1. **표시 상태 정책**: 기본 달력에는 **`봤어요·읽었어요`와 `보는 중·읽는 중`**을 표시한다. **`보고 싶어요·읽고 싶어요`(위시리스트)**는 사용자가 필터에서 선택하면 표시한다.
2. **1단계 Web/PWA 범위**: 첫 Web/PWA 버전에는 **월간 달력과 저부담 회상 카드**를 포함한다. **월간 달력 이미지 저장·공유(렌더링 검토·공유 계측 포함)는 사용 반응을 본 뒤 추가하는 후속 단계**로 분리한다.

---

## 사용자 문제와 기존 화면과의 구분

### 현재 동작과 문제
- **기존 Web 홈 ([HomeTimelineView.tsx](../../apps/web/components/timeline-v2/HomeTimelineView.tsx))**:
  - 홈에는 이미 완료(`DONE`) 기록만 월 단위로 묶어 대표작과 요약을 보여주는 **월별 보기**와, 장소(`place`)·상황(`occasion`) 기준으로 `/timeline` 필터 링크를 제공하는 **‘다시 만나는 그날’** 진입이 존재한다.
- **기존 `/timeline` 목록 ([timeline/page.tsx](../../apps/web/app/%5Blocale%5D/timeline/page.tsx))**:
  - 현행 타임라인 목록은 마지막 **수정일(`updatedAt`)** 순으로 월 그룹을 나누며 50건씩 페이지 조회한다.
- **남아 있는 사용자 문제**:
  - 완료+진행 중 감상·독서 기록을 **감상·독서 날짜(`watchedAt`)별 일별 포스터/표지 달력**으로 한눈에 돌아보는 경험이 없다.
  - 홈의 ‘다시 만나는 그날’(장소·상황별 필터 목록 진입)과 달리, **과거 특정 시점의 완료 기록 1건을 직접 꺼내어 바로 해당 작품 상세·수정 이력으로 이어주는 개별 기억 회상 카드**가 없다.

### 기존 기능 vs 새 2순위 기능 구분

| 구분 | 기존 Web 홈 기능 (유지) | 새 2순위 기능 (`#176`, 1단계 Web/PWA) |
| --- | --- | --- |
| **월간 탐색** | 홈의 **완료 기록 월별 보기** (완료 기록만 월 단위로 묶은 요약·대표작) | **`/timeline` 상단 `목록 \| 달력` 전환** — 완료+진행 중 기록(위시리스트는 필터 선택)을 `watchedAt` 기준 **일별 7열 포스터/표지 달력**으로 표시 |
| **회상 진입** | 홈의 **‘다시 만나는 그날’** (장소·상황별 필터가 걸린 타임라인 목록으로 이동) | **타임라인 내 저부담 회상 카드** — 과거 특정 완료 기록 1건(작품·감상일·실제 있는 TPO/메모)을 보여주고 바로 **해당 작품 상세·수정 이력**으로 연결 |

### 검증할 가설
- **가설**: 기존 목록·홈 흐름을 해치지 않으면서 타임라인에 **일별 포스터/표지 월간 달력**과 과거 완료 기록 보유자 대상 **저부담 회상 카드**를 제공하면, "새로 기록할 때만 여는 앱"에서 "기억을 돌아보기 위해 다시 여는 앱"으로 사용 맥락이 확장되어 탐색 참여와 반복 기록에 긍정적 영향을 줄 것이다. *(경쟁사 기능 관찰만으로 효과를 단정하지 않고 출시 후 지표로 검증한다.)*

---

## 기대 사용자 흐름과 정책 (1단계 Web/PWA)

### 1) 월간 기록 달력 (`/timeline` 상단 `목록 | 달력` 보기 전환)
- **기본 상태와 필터 연동**:
  - 기존 `전체 / 영상 / 책` 필터와 연동한다.
  - **기본 달력 표시 상태**: `봤어요·읽었어요` + `보는 중·읽는 중`.
  - **위시리스트 선택 필터**: 사용자가 필터에서 `보고 싶어요·읽고 싶어요`를 선택하면 해당 기록도 함께 표시한다.
- **날짜 배치 기준**:
  - 목록의 마지막 수정일(`updatedAt`)과 구분해, 달력은 **`watchedAt`(감상·독서 날짜)**에 해당하는 **현재 기록 1건**을 배치한다(과거 수정 이력은 작품 상세에서 확인).
- **하루에 여러 기록(2건 이상)이 있는 날**:
  - 날짜 칸에는 대표 포스터/표지 1장을 보여주고 작은 건수 표기(예: `+1`, `+2`)로 추가 기록이 있음을 알린다.
  - 대표 이미지 우선순위: **포스터/표지가 있는 완료 기록 우선 → 최신 감상일 및 안정적 순서**.
  - 날짜를 선택하면 그날 남긴 전체 기록(제목·상태·실제 있는 **TPO(장소·상황)**·메모)에 접근하고 각 작품 상세·수정 이력으로 이동할 수 있다.
- **포스터·메모 부재 처리**:
  - 포스터/표지가 없거나 오프라인·요청 실패로 이미지를 불러올 수 없을 때는 빈칸 대신 따뜻한 중립 카드 위에 짧은 제목을 표시한다.
  - 메모가 없는 기록도 온전한 기록으로 취급하며, "메모가 없어요" 같은 결핍 문구를 노출하지 않는다(`.omd/preferences.md` 기준).
- **데스크톱·태블릿 vs 모바일 경험 분리 (`.omd/preferences.md` 기준)**:
  - **데스크톱·태블릿**: 넉넉한 여백 위에 7열 월간 달력 + 선택한 날짜의 기록 요약 패널을 함께 배치한다.
  - **모바일 (`390px` 포함)**: 좁은 7열 칸에 텍스트를 밀어 넣지 않고 포스터/표지 썸네일 중심으로 간결히 보여주고, 날짜 탭 시 하단 시트 또는 아래 일별 목록에서 편하게 상세 이동한다.
  - 작품 상세로 이동했다가 뒤로 돌아오면 보고 있던 **월·필터·선택 날짜·스크롤 위치**를 복구한다.

### 2) 저부담 회상 카드 ("지난 기억 꺼내 보기")
- **노출 조건 (엄격한 비침해 원칙)**:
  - 기기 현지 날짜를 기준으로 1년 전(±3일), 6개월 전(±3일), 1개월 전(±2일) 순으로 현재 계정의 실제 완료 기록을 찾는다. 처음 일치한 구간에서 메모·장소·상황 중 하나라도 있는 기록을 우선하고, 이어서 최신 `watchedAt`과 안정적인 기록 ID 순으로 한 건을 고른다. 부분 캐시로 순서를 확정할 수 없으면 카드를 숨긴다.
  - 신규 사용자, 최근 기록만 있는 사용자, 진행 중·위시리스트만 있는 사용자, 부분 캐시에 과거 완료 후보가 확인되지 않은 상태에서는 **카드를 노출하지 않는다**(억지 빈 카드 금지).
- **표시 내용과 동작**:
  - 포스터/표지(없으면 제목 대체) + 작품 제목 + 감상 날짜 + 실제 있는 **TPO(장소·상황)**·메모 발췌를 보여준다.
  - 탭하면 해당 작품 상세 및 정확한 수정 이력으로 연결된다. 닫은 기록은 같은 현지 달력 주간에 다시 표시하지 않는다. 푸시 알림이나 강제 배너를 사용하지 않는다.

### 3) 현지 날짜·시간대 경계 정책 및 검증 예시 ([recordDate.ts](../../apps/web/lib/recordDate.ts))
- 날짜 편집·표시는 **현재 기기의 현지 날짜**를 사용하며, 기존 기록의 날짜를 편집하지 않으면 원래 시각·오프셋을 보존한다. 한국어·영어 언어 설정과 기기 시간대는 독립이다.
- **필수 검증 예시**:
  1. **자정·월말 경계**: `2026-11-30 15:00 UTC`에 저장된 기록은 **서울(KST)** 기기에서는 `12월 1일` 칸에, **로스앤젤레스(PST)** 기기에서는 `11월 30일` 칸에 표시된다. (서울 기준 2026년 11월은 `10월 31일 15:00 UTC` 이상 ~ `11월 30일 15:00 UTC` 미만; LA 기준은 서머타임 해제 포함 `11월 1일 07:00 UTC` 이상 ~ `12월 1일 08:00 UTC` 미만.)
  2. **여행 중 시간대 변경·직접 날짜 입력**: 사용자가 날짜 선택으로 직접 입력한 `2026-11-01`은 현재 기기의 현지 `11월 1일`로 취급해야 하며(UTC 자정 해석으로 미국 서부 기기에서 `10월 31일`로 밀리지 않아야 함), `11월 30일` 기록의 날짜를 `12월 1일`로 수정하고 달력으로 돌아오면 11월 30일 칸에서 빠지고 12월 1일 칸에 반영돼야 한다(다른 기기의 편집·삭제 반영 포함).

### 4) 아직 받지 못한 과거 월(부분 캐시) vs 확정된 빈 달 상태 구분
현행 타임라인은 50건씩 페이지 조회하므로, 첫 50건만 받은 브라우저나 일부 캐시만 남은 오프라인 기기에서 **아직 불러오지 못한 과거 월을 "기록이 없는 빈 달"로 오표시해서는 안 된다.**

| 화면 상태 | 판정 기준 | 기대 안내와 동작 |
| --- | --- | --- |
| **1. 조회 중** | 해당 계정·시간대·월 범위 기록을 서버에서 불러오는 중 | 스켈레톤/조회 중 상태 표시(빈 달 문구 노출 금지) |
| **2. 미확인 / 오프라인 부분 캐시** | 오프라인·조회 실패·월 범위 전체 수신이 끝나지 않아 해당 월이 비었는지 확정할 수 없는 상태 | *"이 기기에 저장된 기록만 표시 중이에요. 이전 기록을 아직 불러오지 못했어요."* 수준의 중립 안내 + 재시도 제공. 이미 기기에 있는 기록은 그대로 보여주되 **빈 달로 단정하지 않음** |
| **3. 확정된 빈 달** | 같은 계정·시간대·월·필터 범위의 전체 조회가 완료되어 실제 기록이 `0건`임이 확인된 상태 | 따뜻한 빈 달 한 문장(*"이달에 남겨둔 기록이 아직 없어요"* / *"No records kept for this month yet"*)과 기존 `기록 남기기` 진입 안내 |

### 5) 브랜드·톤·무압박 정책 ([DESIGN.md](../../DESIGN.md))
- 빈 날짜·빈 달에 "기록 없음"·"연속 기록 끊김"·"목표 미달" 같은 **스트릭·결핍 압박 문구 금지**.
- 크림 배경(`#F8F6F2`), 흰색 카드(`#FFFFFF`), `8px` 모서리를 유지하고, 오렌지(`#FF9933`)는 최종 액션(`기록 남기기`)과 포커스에만 사용(달력 칸·통계에 오렌지 면 채움 금지; 월 이동·선택 날짜·보기 전환은 네이비 `#1E4D8C`와 중립색).

---

## 완료 조건 (기획 인수 기준)

1. **기존 흐름 보존**: 타임라인 `목록` 보기(검색·필터·스크롤·상세 이동)와 홈의 기존 월별 보기·‘다시 만나는 그날’이 깨지지 않는다.
2. **확정 상태 정책 일치**: 같은 날 완료 영상·진행 중 책·위시리스트가 각 1건 있을 때, 기본 달력은 2건(대표 1장 + `+1`)을 보여주고 위시리스트 필터 선택 시 3건(대표 1장 + `+2`)과 해당 날짜 전체 목록을 제공한다.
3. **시간대·편집 정합성**: 위 자정·월말(서울/LA)·직접 입력·날짜 변경(`11/30`→`12/1`) 및 타 기기 편집·삭제 반영 시 양쪽 월과 날짜 칸이 정확히 갱신된다.
4. **부분 캐시·오프라인 구분**: 50건을 초과한 계정이나 오프라인 부분 캐시 기기에서 미조회 과거 월이 "빈 달"로 오표시되지 않으며, 전체 조회가 끝난 빈 달에서만 빈 달 안내가 표시된다.
5. **회상 카드 정확성**: 과거 완료 기록이 없는 조건(신규·최근 기록만·진행 중/위시리스트만·부분 캐시 후보 없음)에서는 노출되지 않고, 실제 후보가 있을 때만 정확한 작품 상세·수정 이력으로 이동하며 닫기 동작이 유지된다.
6. **접근성·반응형·KO/EN**: 한·영 모바일(`390px`)·데스크톱, 키보드 탐색(월 이동·날짜 이동·Enter 선택·Escape 닫기·포커스 복귀), 스크린 리더 날짜/건수 안내, `prefers-reduced-motion`, 상세→뒤로가기 복귀가 정상 동작한다.

---

## 단계별 플랫폼 범위

12월 21일 제품 오너가 Web에서 한 달의 기록을 한눈에 확인한 뒤 네이티브 앱에도 바로 적용하기로 했다. 화면 구현과 Web 이용 관찰을 병행한다. 월간 이미지 저장·공유는 기존 일정대로 28일 관찰 후 판단한다.

| 단계 | 대상 | 포함 범위 |
| --- | --- | --- |
| **1단계 (선검증 · Web/PWA)** | **Web/PWA** | 타임라인 `목록 \| 달력` 전환(완료·진행 중 기본, 위시리스트 선택 필터), 일별 요약, 저부담 회상 카드(과거 완료 기록 보유 대상) |
| **12월 21일 구현 요청** | [Android #345](https://github.com/chawon/ott/issues/345) · [iPhone·iPad·Mac #346](https://github.com/chawon/ott/issues/346) · [Windows #347](https://github.com/chawon/ott/issues/347) | 목록·달력 전환, 일별 기록과 상세 복귀, 회상 카드. 기기별 화면 구성과 입력 방식은 각 앱에 맞춘다. |
| **1월 19일 이후 검토** | Web/PWA와 네이티브 앱 | 월간 이미지 저장·공유와 관련 계측·안내 |
| **명시적 미지원** | **브라우저 확장 · 토스 인앱 · ChatGPT 앱** | 보조 진입·별도 채널 역할 범위 밖 |

---

## 네이티브 앱 인수 기준

[API #344](https://github.com/chawon/ott/issues/344) · [Android #345](https://github.com/chawon/ott/issues/345) · [Apple #346](https://github.com/chawon/ott/issues/346) · [Windows #347](https://github.com/chawon/ott/issues/347)

- 각 팀은 이미 운영 중인 [월 조회·회상 계약](../product-contracts.md#월간-달력과-회상)을 사용한다. 위 완료 조건을 적용하고 기존 연결, 기록과 수정 이력 ID, 전송 대기열을 보존한다. 날짜 변경·삭제로 월이 바뀌면 양쪽 월을 다시 확인한다.
- [API #344](https://github.com/chawon/ott/issues/344)에서 네이티브 이벤트 수신과 집계를 분리한다. 앱은 월 조회와 화면을 먼저 구현할 수 있다. 신규 이벤트는 운영 수신을 확인한 뒤 전송하고 Web/PWA의 28일 집계와 구분한다.
- 각 담당은 한·영 화면, 월 경계와 부분 캐시, 상세 복귀, 오프라인 재시도 결과를 전용 PR의 검증 커밋과 함께 남긴다. Android의 휴대폰·큰 화면, Apple의 iPhone·iPad·Mac, Windows의 창 크기·배율과 키보드를 구분한다. 각 앱의 설치판 검증과 스토어 공개는 별도로 확인한다.

### 12월 23일 Apple 심사 접수

[PR #353](https://github.com/chawon/ott/pull/353)을 [`56df1ba`](https://github.com/chawon/ott/commit/56df1bacecf1e49d843a91f61f5d97699cc16175)에 병합했다. [서명 빌드의 기준 `e8d38ac`](https://github.com/chawon/ott/commit/e8d38acff0f6109ad000e1f8d4c2e83bb13988f1)과 Apple 공통·iOS·macOS 소스가 일치한다. 병합 후 [iOS 49건](https://github.com/chawon/ott/actions/runs/51092542993)과 [macOS 12건](https://github.com/chawon/ott/actions/runs/51092542939)이 통과했다. [iOS 2.0.5 (32) 아카이브 검사](https://github.com/chawon/ott/actions/runs/51092793182)에서 시뮬레이터 49건과 미서명 아카이브 생성이 통과했다. 이 검사에서는 TestFlight에 다시 업로드하지 않았다.

| [Apple팀 검증 환경](https://github.com/chawon/ott/issues/346#issuecomment-7955905165) | 확인 범위 |
| --- | --- |
| iPhone, TestFlight `2.0.5 (32)` | 업데이트 후 연결·기록 유지, 작은 화면과 큰 글씨에서 날짜·건수, VoiceOver, 달력·회상 상세 복귀를 확인했다. |
| Mac, TestFlight `2.0.4 (31) → 2.0.5 (32)` | 연결·기록·수정 이력 유지, 오프라인 편집 후 재접속 시 한 번 반영, 가용 폭 780pt 전후 레이아웃, 키보드와 VoiceOver, 출발 행 포커스를 확인했다. |
| iPad, 시뮬레이터 | 49건이 통과했다. 한·영 회전과 창 너비 700pt 전후 전환, 상세 복귀를 시뮬레이터에서 확인했다. 영어 화면을 좁혔을 때 긴 목록의 위치가 바뀌었다. 외장 키보드와 실기기 확인이 남았다. |

기록·이력 ID 대조, 전송 대기열 재시도, 월 조회 중 409 재조회와 계정 변경 전 응답 폐기는 격리 시험에서 확인했다.

본부는 iPad 실기기 확인을 후속으로 두고 [기존 빌드로 심사 제출을 요청했다](https://github.com/chawon/ott/issues/346#issuecomment-7956259927). Apple팀은 12월 23일 00시 29분(KST)에 [iOS·iPadOS와 macOS의 TestFlight 2.0.5 (32)를 심사에 제출했다](https://github.com/chawon/ott/issues/346#issuecomment-7956902480). 두 플랫폼 모두 승인 후 자동 출시하도록 설정했다.

[PR #355](https://github.com/chawon/ott/pull/355)는 두 앱의 `project.yml`에서 버전과 빌드 번호만 제출본에 맞췄다. 병합본 `576d9fe`의 [iOS](https://github.com/chawon/ott/actions/runs/51098978056)와 [macOS](https://github.com/chawon/ott/actions/runs/51098977732) 검사도 통과했다. [회상 카드 노출 판정](https://github.com/chawon/ott/pull/353#issuecomment-7956152688)을 보완하고 [#344의 운영 수신](https://github.com/chawon/ott/issues/344#issuecomment-7903020240)을 확인할 때까지 신규 계측은 끈 상태를 유지한다.

### 12월 23일 Apple 공개와 후속 확인

[한국 iPhone](https://apps.apple.com/kr/app/id6780318110?platform=iphone)·[iPad](https://apps.apple.com/kr/app/id6780318110?platform=ipad)와 [미국 iPhone](https://apps.apple.com/us/app/id6780318110?platform=iphone)·[iPad](https://apps.apple.com/us/app/id6780318110?platform=ipad)에서 2.0.5 공개를 확인했다. [한국](https://itunes.apple.com/lookup?id=6780318110&country=kr&entity=software)과 [미국](https://itunes.apple.com/lookup?id=6780318110&country=us&entity=software) 버전 정보의 출시 시각은 06:38:03(KST)이다. 정오에 [한국 Mac](https://apps.apple.com/kr/app/id6780318110?platform=mac)과 [미국 Mac](https://apps.apple.com/us/app/id6780318110?platform=mac)은 2.0.4였다. 당시 Mac은 기존 제출을 유지했다.

[Apple팀의 iPad 시뮬레이터 검증](https://github.com/chawon/ott/issues/346#issuecomment-7958270259)에서 같은 날 기록 30건을 열면 두 단 달력의 월 밖 빈칸이 늘어나는 현상을 확인했다. [2.0.6에서 우선 수정하기로 했다](https://github.com/chawon/ott/issues/346#issuecomment-7977230472). [달력 높이 #356](https://github.com/chawon/ott/pull/356#issuecomment-7977228856)과 [회상 카드 노출 #357](https://github.com/chawon/ott/pull/357#issuecomment-7977229573)은 iOS 검사를 통과했다. 당시 macOS에서는 두 화면 검사 모두 Metal 오류로 중단됐고 [12월 26일 재검증](#12월-26일-apple-보완판-심사-제출)에서 통과했다.

### 12월 23일 Windows 검증

[PR #354 `60ebcb0`](https://github.com/chawon/ott/pull/354#issuecomment-7957177227)에서 조건 초기화, 월 조회 후 목록 갱신, 상세를 열었던 행 복귀를 확인했다. [CI 162건과 x64·ARM64 패키지 검사](https://github.com/chawon/ott/actions/runs/51093626549)가 통과했다. Windows팀은 격리된 시연 창에서 [한·영 내레이터 음성](https://github.com/chawon/ott/issues/347#issuecomment-7977591862)을 직접 확인했다. 날짜와 건수(0건·14건, 아껴둔 이야기 포함 전후 2건→3건), 회상 카드 닫기, 상세에서 뒤로 가기나 Esc로 복귀한 행의 제목과 동작이 읽혔다.

[PR #354](https://github.com/chawon/ott/pull/354) 병합본 [`cd7b2f0`](https://github.com/chawon/ott/commit/cd7b2f087f81df37a6d676309e7a6206e9a881a4)의 [Windows CI](https://github.com/chawon/ott/actions/runs/51241778546)와 [2.0.7.0 제출용 빌드](https://github.com/chawon/ott/actions/runs/51241823189)에서 각각 162건을 통과했다. [번들](https://github.com/chawon/ott/actions/runs/51241823189/artifacts/17623414120) 안의 x64·ARM64 패키지와 개별 파일이 일치했다. 번들 SHA-256은 `c5920cf6f7a27338c5a0e53705986797292bf71664cf54ade9a3a159ee39d9cc`다.

12월 23일 13시 05분(KST)에 본부가 Microsoft Store 인증을 요청했다. 13시 08분에 제출 번호 `1152921505702806564`가 `CommitStarted`에서 `CommitFailed`로 바뀌었다. 오류는 기존 리소스와의 충돌을 뜻하는 `InvalidState` 한 건이었다. 충돌 대상은 확인되지 않았다. [Windows팀에 현재 제출 확인과 재처리를 요청했다](https://github.com/chawon/ott/issues/347#issuecomment-7978874791). 당시 한국·미국 공개판은 2.0.6.0이었다.

### 12월 24일 Mac과 Windows 공개 확인

[한국](https://apps.apple.com/kr/app/id6780318110?platform=mac)·[미국](https://apps.apple.com/us/app/id6780318110?platform=mac) Mac App Store의 Mac용 버전 기록에 [2.0.5](https://github.com/chawon/ott/issues/346#issuecomment-8018187526)가 표시됐다. 출시 시각은 12월 24일 02시 29분 26초(KST)다. 빌드 32에서 수행한 TestFlight 검증과 별도로 Apple팀이 정식판 업데이트 후 기기 연결, 기록·이력과 미전송 대기열 보존을 확인한다.

[Windows팀이 12월 23일 재접수한 제출](https://github.com/chawon/ott/issues/347#issuecomment-7979471450) 번호는 `1152921505702806830`이다. 병합본의 번들과 x64·ARM64 패키지 해시가 팀의 제출 기록과 일치했다. 12월 24일 11시 49분(KST) [한국](https://displaycatalog.mp.microsoft.com/v7.0/products?bigIds=9NSVNZGDMGF5&market=KR&languages=ko-KR)·[미국](https://displaycatalog.mp.microsoft.com/v7.0/products?bigIds=9NSVNZGDMGF5&market=US&languages=en-US) Microsoft Store 카탈로그에서 [2.0.7.0](https://github.com/chawon/ott/issues/347#issuecomment-8018186782)의 x64·ARM64 공개를 확인했다.

[Windows팀이 Windows 11 ARM64 정식판](https://github.com/chawon/ott/issues/347#issuecomment-8018208181)에서 [2.0.6.0](https://github.com/chawon/ott/issues/275#issuecomment-7977601588)을 삭제하지 않고 2.0.7.0으로 업데이트했다. 기기 연결, 기록 ID와 수정 이력, 미전송 상태가 유지됐다. 한·영 화면에서 월 이동·날짜 선택과 상세 복귀를 확인했다. 오프라인 편집 후 앱을 완전히 종료하고 다시 열어도 편집이 남았고, 재연결 뒤 다른 기기에 한 번만 반영됐다.

[본부 인수](https://github.com/chawon/ott/issues/347#issuecomment-8018290733)에서 응답 유실은 [기록 재전송과 타 기기 조회 자동 검사](https://github.com/chawon/ott/blob/cd7b2f087f81df37a6d676309e7a6206e9a881a4/apps/windows-native/tests/Ottline.Tests/FeelingScoreAndCsvContractTests.cs#L626-L667)로 확인했다. 정식판에서 응답을 강제로 끊는 시험은 하지 않았다. x64는 패키지만 검증했다. #344 신규 계측은 운영 수신 확인 전까지 꺼 둔다.

### 12월 28일 Apple 모바일 공개 확인

12월 28일 12시 33분(KST)에 [한국 iPhone](https://apps.apple.com/kr/app/id6780318110?platform=iphone)·[iPad](https://apps.apple.com/kr/app/id6780318110?platform=ipad)와 [미국 iPhone](https://apps.apple.com/us/app/id6780318110?platform=iphone)·[iPad](https://apps.apple.com/us/app/id6780318110?platform=ipad)의 최신 공개 버전은 **2.0.6**이었다. Apple 조회 API의 [한국](https://itunes.apple.com/lookup?country=kr&id=6780318110)·[미국](https://itunes.apple.com/lookup?country=us&id=6780318110) 출시 시각은 모두 12월 27일 07시 01분(KST)이다. iPad 실기기의 두 단 달력과 외장 키보드 확인은 남아 있다.

같은 시각 [한국 Mac](https://apps.apple.com/kr/app/id6780318110?platform=mac)·[미국 Mac](https://apps.apple.com/us/app/id6780318110?platform=mac)의 최신 공개 버전은 **2.0.5**였다. Apple팀은 2.0.6 공개 후 정식판 업데이트와 서가 분류를 확인한다. 여섯 공개 페이지의 앱 이름과 부제는 [제출 문구](https://github.com/chawon/ott/issues/187#issuecomment-8087430792)와 일치했다.

### 12월 26일 Apple 보완판 심사 제출

[Apple팀의 제출 보고](https://github.com/chawon/ott/issues/346#issuecomment-8087433150)에 따르면 16시 14분(KST) iOS·iPadOS와 macOS의 **2.0.6 (33)**이 모두 심사 대기(`Waiting for Review`) 상태였다. 양쪽 모두 승인 후 자동 출시하도록 설정했다. 본부가 16시 28분에 확인한 [한국 iPhone](https://apps.apple.com/kr/app/id6780318110?platform=iphone)·[iPad](https://apps.apple.com/kr/app/id6780318110?platform=ipad)·[Mac](https://apps.apple.com/kr/app/id6780318110?platform=mac)과 [미국 iPhone](https://apps.apple.com/us/app/id6780318110?platform=iphone)·[iPad](https://apps.apple.com/us/app/id6780318110?platform=ipad)·[Mac](https://apps.apple.com/us/app/id6780318110?platform=mac)의 공개판은 모두 2.0.5였다.

- [병합본 `75a94f7`](https://github.com/chawon/ott/commit/75a94f7fdc41d830120032b24c0f434d240b717d)에 [두 단 달력의 빈칸 높이](https://github.com/chawon/ott/pull/356), [회상 카드 노출 판정](https://github.com/chawon/ott/pull/357), [Mac 서가 분류](https://github.com/chawon/ott/pull/364) 수정을 포함했다. [iOS](https://github.com/chawon/ott/actions/runs/51904933997)와 [macOS](https://github.com/chawon/ott/actions/runs/51904934093) 검사를 통과했다. [버전 PR #374](https://github.com/chawon/ott/pull/374#issuecomment-8087633072)의 `c9099d4`는 두 앱의 버전과 빌드 번호만 바꿨다. [#344](https://github.com/chawon/ott/issues/344)의 운영 수신을 확인할 때까지 신규 계측은 꺼 둔다.
- [한·미 등록 문구](https://github.com/chawon/ott/issues/187#issuecomment-8087633438)는 두 플랫폼 모두 제출 화면에서 저장 후 다시 열어 확인했다. 공개 후에는 마케팅팀이 스토어의 이름과 부제를 대조한다.
- [Apple팀](https://github.com/chawon/ott/issues/346#issuecomment-8087633788)은 Mac 정식판 2.0.5에서 2.0.6으로 업데이트한 뒤 기기 연결, 기록·수정 이력 ID, 미전송 대기열 보존과 [서가의 미분류·재시도](https://github.com/chawon/ott/issues/363)를 확인한다. iPad 실기기와 외장 키보드 확인도 남았다. [Mac 최소 창의 상단 문구 잘림](https://github.com/chawon/ott/issues/373#issuecomment-8087632742)은 다음 정기 업데이트에서 다룬다.

### 12월 22일 Android 공개와 설치판 검증

[Android #345](https://github.com/chawon/ott/issues/345)의 [PR #350](https://github.com/chawon/ott/pull/350)을 `2965779`에 병합했다. [병합 후 CI](https://github.com/chawon/ott/actions/runs/50967825979)와 [2.0.12 (36) 서명 빌드](https://github.com/chawon/ott/actions/runs/50967891720)가 통과했다. 기존 Play 2.0.11 (35) 제출본과 업로드 인증서가 일치했다. 본부는 Play 업로드를 생략하고(`track=none`) [Android팀에 정식 제출을 요청했다](https://github.com/chawon/ott/issues/345#issuecomment-7936592616). 월 조회와 회상에는 기존 운영 API를 사용한다.

[Android 17 별도 디버그 앱](https://github.com/chawon/ott/issues/345#issuecomment-7905951457)에서 세로 한 단과 가로 두 단, 회전과 상세 복귀, 한·영 접근성 이름을 확인했다. [최종 보완](https://github.com/chawon/ott/issues/345#issuecomment-7936143079)에서는 가로 목록 맨 위 복귀와 월 전환, 조회 중 빈 달 안내가 나타나지 않는지 자동 검사했다.

Android팀이 12월 22일 15시 38분(KST)에 [`main` `65781d7`에서 정식 트랙에 제출했다](https://github.com/chawon/ott/actions/runs/50991878523). [제출 보고](https://github.com/chawon/ott/issues/345#issuecomment-7940094788)와 [스토어 공개 보고](https://github.com/chawon/ott/issues/345#issuecomment-7942360698)를 대조했다. 16시 57분에 [한국](https://play.google.com/store/apps/details?id=app.ottline&hl=ko&gl=KR)·[미국](https://play.google.com/store/apps/details?id=app.ottline&hl=en&gl=US) Google Play에서 **2.0.12 (36)** 공개를 확인했다. 본부는 18시 02분에 두 스토어의 버전과 정식 트랙 상태(`completed`)를 다시 확인했다. Play에 등록된 AAB와 서명 후보의 SHA-256이 일치했다.

| [Android팀 검증 환경](https://github.com/chawon/ott/issues/345#issuecomment-7944391178) | 확인한 결과 |
| --- | --- |
| Android 17 휴대폰, Play 정식 앱 `2.0.11 (35) → 2.0.12 (36)` | 기존 기기 연결과 기록, 알림 채널과 예약이 유지됐다. 달력에서 월과 날짜를 선택하고 상세에서 돌아왔을 때 이전 상태가 유지됐다. 회상 카드, 가로 두 단과 멀티윈도우도 확인했다. |
| 정식 앱의 TalkBack | 한·영 음성 합성과 날짜 간 포커스 이동을 확인했다. 실제 안내 문구를 듣고 상세에서 돌아온 뒤 포커스가 복원되는지 확인하는 일이 남았다. |
| 별도 앱 `app.ottline.dev`, 합성 계정 | 오프라인 편집 후 앱을 업데이트해도 연결 정보와 기록·이력 ID, 미전송 편집이 유지됐다. 서버 오류 두 차례와 추가 편집 후 재연결했을 때 서버가 변경을 한 번 수락했고 대기열이 비었다. 정식 앱에서는 내부 DB와 미전송 편집을 직접 대조하지 않았다. |

[Android #345](https://github.com/chawon/ott/issues/345)에서 TalkBack 확인과 폴더블 접기·펼치기, 태블릿의 600dp·700dp 화면 전환을 이어간다. [#344](https://github.com/chawon/ott/issues/344)의 운영 수신을 확인하기 전까지는 신규 달력·회상 이벤트 전송을 보류했다.

## 선행 기술 검토 연결 (`#179` · `#180`)

- **[API 검토 #179](https://github.com/chawon/ott/issues/179)** *(11월 25일 기술 검토 완료)*: 50건 초과·1년 전 과거 월의 누락 없는 조회 방법과 비용, 시간대별 월 경계(`[시작, 다음 달 시작)`)와 빈 달 판정 조건, 1단계 계측(`#169` 대조).
- **[Web/PWA 검토 #180](https://github.com/chawon/ott/issues/180)** *(11/24 기술 의견 완료)*: 홈 기존 기능과의 구분, 50건 이후/오프라인 부분 캐시 재현, 서울/LA(서머타임 포함) 시간대 경계, 회상 카드·키보드·뒤로 복귀 검증 방법 정리 완료.

---

## 출시와 복구 · 1단계 성공 지표 (공유 지표 제외)

- **착수 및 배포 순서**. API #171, Web #162, [목록·설치 PWA #182](https://github.com/chawon/ott/issues/182#issuecomment-7183186703), [Windows #161](https://github.com/chawon/ott/issues/161#issuecomment-7453770405)와 Apple #163 검증을 마쳤다. [월 조회 API #323](https://github.com/chawon/ott/issues/323)의 월 범위·완전성·오류 응답 예시를 [Web/PWA #324](https://github.com/chawon/ott/issues/324)에 먼저 연결했다. 본부가 같은 커밋으로 API를 배포해 실제 월 조회를 확인한 뒤 Web을 배포했다.
- **되돌림 조건**: 기존 목록 타임라인과 분리된 보기 전환으로 제공해 기록·동기화 데이터에 영향을 주지 않는다. 성능 저하나 4주 관찰 후 활용도 미흡 시 `달력` 전환과 회상 카드 노출을 제거해 즉시 복구할 수 있다.
- **1단계 성공 지표 (Web/PWA 출시 후 완료된 28일 KST, 관리자·테스트 제외, `#169`·`#179` 확정 정의 기준)**:
  - **자기 선택 편향 분리**: 달력 조회자와 비조회자의 단순 재방문율 비교로 인과를 단정하지 않는다.
  - **달력 탐색 지표** *(분모: 달력 진입이 노출된 Web/PWA 사용자 기준 · 현재 `미측정`)*:
    - 달력 열기 도달률, 월 이동 비율, 날짜 선택 비율 (리렌더·뒤로 복귀 중복 집계 제외)
  - **회상 카드 이용 지표** *(분모: 과거 완료 기록을 보유해 회상 카드 노출 자격을 충족한 Web/PWA 사용자 기준 · 현재 `미측정`)*:
    - 회상 카드 상세 진입률 = 관찰 기간에 회상 카드를 통해 해당 기록의 상세를 한 번 이상 연 고유 사용자 수 ÷ 같은 기간에 회상 카드 노출 자격을 충족한 Web/PWA 고유 사용자 수
  - **반복 기록 관찰**: 도입 전후 동일 기준(관리자 제외, 완료된 주간 코호트) 비교 또는 제한 노출 실험으로 2~4주차 재기록 추이 확인(표본이 작으면 절대 건수와 표본 한계 병기).
  - *(후속 지표 분리)*: 월간 달력 공유 이미지 생성·공유 계측과 마케팅 공유 유입 안내는 공유 기능을 추가하는 후속 단계에서 별도 정의한다.

## 12월 21일 운영 확인

[API #342](https://github.com/chawon/ott/pull/342)와 [Web #343](https://github.com/chawon/ott/pull/343)을 병합하고 [`b93b5b7504ec6a4e8b8789d09a4ea8e897093f93`](https://github.com/chawon/ott/commit/b93b5b7504ec6a4e8b8789d09a4ea8e897093f93)에서 [API 검사](https://github.com/chawon/ott/actions/runs/50731055726)와 [Web 검사](https://github.com/chawon/ott/actions/runs/50731053252)를 통과했다.

- [API 배포](https://github.com/chawon/ott/actions/runs/50731762101) 후 V38·V39 적용과 인덱스 3개의 유효 상태를 확인했다. V39는 9ms가 걸렸다. 0.2초 간격으로 확인한 표본에는 기록 테이블 잠금 대기가 없었다. 임시 계정으로 서울·로스앤젤레스 월 경계, 페이지 이어 읽기, 영상·책, 빈 달, 1년 전 기록을 대조했다. 조회 사이에 기록을 추가하면 이전 커서는 409를 반환했고 다시 조회하면 새 기록까지 표시됐다. 인증 없는 요청은 401이었다.
- [Web/PWA 배포](https://github.com/chawon/ott/actions/runs/50732048179) 후 운영 [한국어](https://ottline.app/timeline)와 [영어](https://ottline.app/en/timeline)에서 Chromium 390px·1280px로 목록과 달력 전환, 회상 카드, 이전 달 이동, 위시리스트 선택 전후 2건과 3건, 날짜 열기와 키보드 포커스 복귀를 확인했다. 임시 계정과 기록, 동기화 정보는 검증 후 제거했다.
- Web 교체 직후 공개 버전 경로에서 502가 한 번 발생했다. 이후 버전 경로 10회와 한·영 타임라인 각 4회 모두 200을 반환했다. 원인은 미확정이며 다음 배포에서 Web의 트래픽 수신 시점과 준비 상태를 대조한다.
- 설치형 Chromium의 오프라인 재실행과 재연결은 [격리 검증](https://github.com/chawon/ott/issues/324#issuecomment-7901098919)에서 확인했다. 실제 휴대폰 설치판과 화면 읽기 음성은 추가 확인이 필요하다.
- 2026년 12월 22일부터 2027년 1월 18일까지 온전한 28일(KST)을 집계한다. [본부 #158](https://github.com/chawon/ott/issues/158)에서 1월 19일 이후 달력 탐색과 회상 자격 대비 상세 진입을 검토해 월간 이미지 저장·공유 여부를 결정한다.

## 12월 29일 네이티브 이벤트 운영 수신

[API #348](https://github.com/chawon/ott/pull/348)을 병합한 [`e584255`](https://github.com/chawon/ott/commit/e58425563a577c584f3a9cd4d1c739889f469ced)에서 [API 테스트 367건](https://github.com/chawon/ott/actions/runs/52421988562)이 통과했다. [격리 검증](https://github.com/chawon/ott/issues/344#issuecomment-8169383991)에서는 달력 4종·회상 3종과 교차 플랫폼 구분, 이전 설치판 호환, 운영자 제외를 대조했다.

- [운영 API](https://github.com/chawon/ott/actions/runs/52422940498)의 V40·V41 적용과 플랫폼 제약 검증을 확인했다. [본부 수신 검사](https://github.com/chawon/ott/issues/344#issuecomment-8170160470)에서 플랫폼별로 `test:true`인 달력 열기와 회상 자격을 한 번씩 보냈다. 최초 8건만 수락했고 같은 8건의 재전송에는 모두 `accepted:false`를 반환했다. 확인 후 합성 이벤트 8건을 정리했다.
- Web 기본 조회, 종료일 지정 조회와 출시 보드의 28일 집계가 배포 전후에 일치했다. [같은 커밋의 Web 배포](https://github.com/chawon/ott/actions/runs/52423411658) 후에도 세 응답을 재확인했다.
- [Android](https://github.com/chawon/ott/issues/345#issuecomment-8170166451)·[Apple](https://github.com/chawon/ott/issues/346#issuecomment-8170166960)·[Windows](https://github.com/chawon/ott/issues/347#issuecomment-8170167456) 담당에게 수신 확인을 전달했다. 앱의 실제 전송 시작 버전과 재시도 결과는 플랫폼별로 확인한다.
