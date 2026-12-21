# 2027년 1월 제품 계획 제안서 — 새해 회상 정착과 다중 기기·2단계 확장

> **2026년 12월 20일 본부 결정과 21일 공개 현황**
>
> 12월 21일 [월간 기록 달력과 회상 카드 1단계](monthly-calendar-and-recall-2026-11-24.md#12월-21일-운영-확인)를 Web/PWA에 공개했다. [월 조회 API #323](https://github.com/chawon/ott/issues/323)와 [Web/PWA #324](https://github.com/chawon/ott/issues/324)에 인수 근거를 남겼다. 같은 날 [네이티브 앱 구현](monthly-calendar-and-recall-2026-11-24.md#네이티브-앱-인수-기준)을 요청했다. 12월 22일부터 1월 18일까지 Web 이용 현황을 함께 확인한다. 이력 복원은 기획을 마쳤으며 구현과 설치판 검증이 남아 있다. 나머지 후보는 관찰 결과와 선행 조건에 따라 [본부 #158](https://github.com/chawon/ott/issues/158)에서 순서를 정한다. [12월 19일 기획 제안](https://github.com/chawon/ott/issues/158#issuecomment-7866573967)을 기준으로 했다.
>
> **연결 문서**: [다음 사이클 제안서 (`2026-11`)](next-cycle-proposal-2026-11-22.md) · [기회 백로그 6선](product-opportunity-backlog-2026-11-29.md) · [월간 기록 달력 변경안](monthly-calendar-and-recall-2026-11-24.md) · [홈 상태와 ‘아껴둔 이야기’](home-record-state-2026-12-16.md) · [재설치 복구 안전망](native-reinstall-and-device-recovery-2026-12-05.md) · [수정 이력 복원 계약](reinstall-history-recovery-2026-12-13.md) · [QR 기기 연결 초안](qr-device-pairing-2026-11-22.md) · [문구 정합성 기준](ux-copy-and-content-alignment-2026-12-06.md) · [플랫폼 현황](../platforms.md) · [디자인 기준](../../DESIGN.md)

---

## 1. 12월 → 1월 전략 전환: ‘데려와서 첫 기록 남기기’에서 ‘돌아와서 계속 쌓기’로

### 1-1. 12월 출시와 선행 조건 확인 (12월 20일 기준)

1. **월간 기록 달력(`#176`) 선행 관문 `100%` 해소 완료**:
   - 데이터 안전성 4대 관문인 Web 충돌 복구([#162](https://github.com/chawon/ott/issues/162)), API 삭제 목록 제외·과거 동기화([#171](api-sync-delivery-171-2026-11-25.md) · [#182](api-active-log-lists-182-2026-11-26.md)), Apple `2.0.1` 실기기 계정 삭제 검증([#163](https://github.com/chawon/ott/issues/163#issuecomment-7251997105)), Windows `2.0.4.0` 실기기 교차 동기화 검증([#161](https://github.com/chawon/ott/issues/161))과 선행 기술 검토([API #179](https://github.com/chawon/ott/issues/179) · [Web/PWA #180](https://github.com/chawon/ott/issues/180))가 모두 완료되었다.
2. **12월 유입·첫 기록·보존 파이프라인 전량 운영 배포 완료 (`12/01 ~ 12/19`)**:
   - **2026 연말 결산 & 공유 카드 (`12/01~15`)**: API·Web 공개(`#194`)에 이어 Android `2.0.10`([#199](https://github.com/chawon/ott/issues/199)) · iPhone/iPad `2.0.4`([#200](https://github.com/chawon/ott/issues/200)) 스토어 공개 완료.
   - **네이티브 재설치 복구 1차 & 느낌·CSV 정합화 (`12/08~20`)**: 4대 네이티브 무로그인 자격 증명 금고 백필·복구([#234](native-reinstall-and-device-recovery-2026-12-05.md) → Windows `2.0.5.0`/`2.0.6.0` `#238`, Android `2.0.10` `#236`, Apple `2.0.4` `#237`) 및 느낌 점수 보존·명시적 지우기·10열 CSV 계약([#263](feeling-score-and-csv-contract-2026-12-08.md) 종결 → Web `986ffa4` `#274`, 네이티브 `#275`~`#277`) 공개 완료. 재설치 후 과거 수정 이력 복원 계약([#280](reinstall-history-recovery-2026-12-13.md), `1726a0a`)도 12월 20일 본부 기획 인수를 마쳐 바로 구현 단계로 넘어갈 수 있다.
   - **외부 AI 공용 연결 & ChatGPT용 ottline 공식 게시 완료 (`12/11 & 12/19`)**: 공용 원격 MCP·오프라인 추천 질문 복사(`88d3bd6`, [#223](https://github.com/chawon/ott/issues/223)), ChatGPT 디렉터리 `1.0.3` 최초 공개(`15:43 KST`, [#227](https://github.com/chawon/ott/issues/227#issuecomment-7862574795))에 이어, 같은 날 `22:27 KST`에 공용 3갈래 연결·선택 동의·첫 기록 귀환을 반영한 **`1.1.0`**(`41e8129`)의 OpenAI 심사 승인과 디렉터리 공식 게시까지 완료되어 [#244](chatgpt-next-version-244-2026-12-19.md#12월-19일-110-승인과-공식-게시)가 종결되었다. 휴대폰의 첫 기록 저장 후 같은 대화에서 다시 조회하는 과정은 [#223](https://github.com/chawon/ott/issues/223)에서 확인한다.
   - **지인 추천 `이야기 티켓` 1단계 (`12/14`)**: API·Web `53ad93f` 운영 배포 완료([변경안](story-ticket-sharing-2026-12-06.md#12월-14일-운영-확인), `#248`·`#249`, 측정 `#250`).
   - **첫 기록 후 홈 ‘함께’ 숨김 & `‘아껴둔 이야기’` (`12/16`)**: Web `2fb25fd`([#304](https://github.com/chawon/ott/issues/304)) · Android `2.0.11`([#305](https://github.com/chawon/ott/issues/305)) 공개 완료([홈 변경안](home-record-state-2026-12-16.md), `보고 싶어요·읽고 싶어요`만 있는 사용자에게 최대 4건 노출, `12/17 ~ 12/30` 14일 1차 관찰 중).
   - **첫 기록 `책` 탭 표지 레일 · 인기 시리즈 최신 시즌 · `/about` 기기별 첫 안내 (`12/18~19`)**: 책 탭 인기·최근 도서 표지 레일(`b1b71a9`, [#256](first-log-book-popular-rail-2026-12-06.md#12월-18일-운영-확인)), 인기 시리즈 최신 공개 시즌 표시(`4fdcd2c`, [#312](popular-series-season-2026-12-19.md)), 서비스 소개 기기별 스토어 첫 선택(`ece9f67`, [#261](https://github.com/chawon/ott/issues/261))까지 예정일(`12/21`)보다 앞서 모두 운영에 반영되었다. *(현재 Web에 열려 있는 단기 품질 카드는 함께 목록 스크롤 버그 [#315](https://github.com/chawon/ott/issues/315)와 한·영 문구 1·2차 통합 [#264](https://github.com/chawon/ott/issues/264) · [PR #322](https://github.com/chawon/ott/pull/322) 2건뿐이다.)*

### 1-2. 2027년 1월 핵심 목표

- 운영 기준선([유입·반복 기준선](../marketing/acquisition-baseline-2026-11-24.md))에서 확인된 두 번째 핵심 병목은 **“단일 날짜에 첫 기록만 남기고 2주차 이후 돌아오지 않는 이탈”**이다.
- 12월 신규 채널(ChatGPT `1.1.0`·Claude 연결, 연말 결산 카드, 이야기 티켓, 책·시리즈 첫 기록 레일, `/about` 스토어 안내)로 유입된 사용자들이 **새해 1월부터 다시 앱을 열어 타임라인을 이어 가도록 ‘회상(감상 후 달력·기억 카드로 돌아보기) + 무결성·다중 기기 연결(이력 보존·QR 스캔) + 찜 소화(아껴둔 이야기 완주 전환)’ 루프**를 완성하는 것을 1월의 최우선 목표로 둔다.

---

## 2. 2027년 1월 제품 우선순위 (12월 21일 기준)

| 순위 | 과제명 | 목표 시점 (KST) | 대상 플랫폼 | 핵심 사용자 가치 및 12월 연계 고리 | 준비 상태 · 선행 조건 |
| --- | --- | --- | --- | --- | --- |
| **1순위** | [월간 기록 달력과 회상 카드](monthly-calendar-and-recall-2026-11-24.md) | 12월 21일 Web 공개 및 네이티브 구현 요청 | [API #344](https://github.com/chawon/ott/issues/344) · [Android #345](https://github.com/chawon/ott/issues/345) · [Apple #346](https://github.com/chawon/ott/issues/346) · [Windows #347](https://github.com/chawon/ott/issues/347) | 7열 달력에 감상일·독서일별 포스터와 표지를 표시하고 과거 완료 기록 한 건을 다시 열 수 있게 한다. | 기획 #176, 기술 검토 #179·#180, 선행 검증 #161·#162·#163·#171·#182 완료. Web #315·#264는 별도 추적 |
| **2순위** | **재설치 후 `기록 수정 이력` 복원([#280](reinstall-history-recovery-2026-12-13.md)) 구현 & 계측([#169](https://github.com/chawon/ott/issues/169)) 매듭 → `QR 코드 기기 연결`([#165](qr-device-pairing-2026-11-22.md))** | **1월 초~하순** *(이력 복원 구현 → 계측·QR 검토 → 구현)* | **API + Web/네이티브 4종** | **복구 무결성 마감 & 크로스 OS 2번째 기기 연결.** `#236`~`#238`의 남은 완료 조건인 수정 이력 복원을 마치고, 타 OS 간(`Web/Windows ↔ iPhone`, `Android ↔ iPad/Mac`) 연결을 카메라 스캔 한 번으로 단축 | **`#280` 기획 인수 완료(`1726a0a`)** · `#165` 초안 병합 완료(`#169` 연결 시도/성공 분모 확정 및 단기 만료·1회성 API 검토 선행) |
| **3순위** | **`‘아껴둔 이야기’`([#304](https://github.com/chawon/ott/issues/304)·[#305](https://github.com/chawon/ott/issues/305)) 관찰 판정 연계 홈 정렬 및 완료 기록 보유자용 꺼내 보기(`A-3`)** | **1월 중순** *(`12/30` · `01/13` 관찰 직후)* | **Apple · Windows 정렬 / Web 경량 실험** | **찜 기록의 실제 감상 전환 확대.** `12/16` 선출시된 `WISHLIST` 전용 홈 `‘아껴둔 이야기’` 실측 후 Apple·Windows 적용 및 완료 기록 보유자의 예전 `WISHLIST` 저부담 재노출 여부 결정 | `12/17 ~ 12/30`(14일, 필요시 `~01/13` 28일) 관찰 진행 중 · 추가 API 변경 불필요 |
| **조건부 4순위** | **12월 출시 6종의 만기일별 실측 판정 기반 ‘네이티브 2단계 확장 & 시즌 전환’** | **1월 초~말** *(아래 3-4절 판정 달력 순)* | **Android · iPhone/iPad · macOS · Windows · ChatGPT** | 감이 아닌 **출시 후 14~28일 실측 전환 데이터**로 검증된 과제만 네이티브·상시 기능으로 승격 | `12/30`~`01/31` 만기 도래 순 데이터 점검(네이티브 차기 릴리스에 `#259` 2차 문구 보완표 묶음 반영) |

---

## 3. 트랙별 세부 실행 기준과 가드레일

### 3-1. [1순위] 월간 기록 달력과 회상 카드 인수 기준

- **확정 범위 및 배포 순서 ([`#176` 정책](https://github.com/chawon/ott/issues/176#issuecomment-7123200833) · [`API #179`](https://github.com/chawon/ott/issues/179) · [`Web #180`](https://github.com/chawon/ott/issues/180))**:
  1. **보기 전환과 상태 정책**: `/timeline` 상단 `목록 | 달력` 전환에서 기본은 `봤어요·읽었어요`(`DONE`) + `보는 중·읽는 중`(`IN_PROGRESS`)을 `watchedAt` 기기 현지 날짜 칸에 배치하고, `보고 싶어요·읽고 싶어요`(`WISHLIST`)는 필터 선택 시 함께 표시한다. 월간 달력 이미지 공유는 1단계 반응을 본 뒤 후속 단계로 분리한다.
  2. **현지 반열린 월 조회와 빈 달 판정 (`API 선배포 → 실제 API 확인 → 동일 SHA Web 배포`)**: 기기 시간대 기준 `[현지 월초 00:00, 다음 달 월초 00:00)` UTC 구간으로 소프트 삭제 제외 현행 기록을 완전 조회한다. 부분 캐시·오프라인·요청 실패(`unknown`)를 절대 빈 달로 단정하지 않으며, 해당 계정·시간대·월·필터 전체 응답이 완료되고 활성 기록이 `0건`일 때만 빈 달을 표시한다. 회상 카드 자격(`eligible` / `ineligible` / `unknown`)은 실제 카드 노출·클릭과 분리 계측한다([`#169`](https://github.com/chawon/ott/issues/169) 연계).
  3. **회상 카드 후보 구간과 선정 순서**
     - 현재 기기 현지 날짜(`today`) 기준 **`1년 전(±3일)` → `6개월 전(±3일)` → `1개월 전(±2일)`** 순서로 현재 계정의 활성 완료(`DONE`) 기록(`watchedAt` 현지 날짜)을 확인해 **첫 매칭 구간에서 1건**만 고른다.
     - 같은 구간에 후보가 여러 건이면 **메모 또는 장소·상황이 있는 기록 우선 → 최신 `watchedAt` → 안정적 기록 ID 순**으로 고정한다. 세 구간 모두 완료 기록이 없거나 부분 캐시로 확신할 수 없을 때는 카드를 렌더링하지 않으며, 사용자가 닫은 기록은 같은 현지 달력 주간 동안 다시 띄우지 않는다.
  4. **1단계 한·영 확정 문구표 ([`DESIGN.md`](../../DESIGN.md#10-voice--tone) · [`#259` 상시 문구 규약](ux-copy-and-content-alignment-2026-12-06.md) 적용)**:

     | 화면 요소 | 한국어 확정 문구 (해요체 · 무압박) | 영어 확정 문구 (`sentence case`) |
     | --- | --- | --- |
     | 보기 전환 탭 | `목록` / `달력` | `List` / `Calendar` |
     | 위시리스트 포함 토글 | `아껴둔 이야기 포함` | `Include saved for later` |
     | 월 조회 중 상태 | `이달의 기록을 불러오고 있어요…` | `Loading records for this month…` |
     | 미확인 · 오프라인 부분 캐시 안내 (다음 행동 포함) | `이 기기에 보관된 기록만 먼저 보여드리고 있어요. 인터넷 연결을 확인한 뒤 다시 불러와 주세요.` (`다시 불러오기`) | `Showing records saved on this device first. Check your connection and reload to check earlier records.` (`Reload`) |
     | 확정된 빈 달 안내 (`0건` 확인 완료 시) | `이달에 남겨둔 기록이 아직 없어요.` (`기록 남기기`) | `No records kept for this month yet.` (`Keep a record`) |
     | 저부담 회상 카드 상단 · 구간 라벨 · 닫기 | `다시 꺼내 보는 기억` · `1년 전 이맘때` / `반년 전 이맘때` / `한 달 전 이맘때` · `aria-label="회상 카드 닫기"` | `A memory from your timeline` · `Around a year ago` / `Around six months ago` / `Around a month ago` · `aria-label="Dismiss memory card"` |

### 3-2. [2순위] `#280` 수정 이력 복원 완결 및 `#169` → `#165` QR 코드 기기 연결 전환

- **재설치 복구 트랙의 깔끔한 종결 (`#280` → `#236`·`#237`·`#238`)**:
  - 12월에 스토어 반영된 OS 금고 자동 복구(`#236` Android `2.0.10`, `#237` Apple `2.0.4`, `#238` Windows `2.0.5.0`/`2.0.6.0`)가 최종 완료되려면 재설치·새 기기 연결 뒤에도 과거 수정 스냅샷이 복원돼야 한다([본부 `#238` 확인](https://github.com/chawon/ott/issues/238#issuecomment-7551106887)).
  - 12월 20일 본부 기획 인수를 마친 [#280 변경안(`1726a0a`)](reinstall-history-recovery-2026-12-13.md)에 따라 API → Web·네이티브 순으로 이력 복원을 구현해 매듭짓는다(네이티브 차기 빌드 반영 시 [`#259` 2차 문구 보완표](ux-copy-and-content-alignment-2026-12-06.md)를 함께 묶어 심사 횟수를 아낀다).
- **크로스 OS 연결 마찰 해소 (`#169` → `#165`)**:
  - 같은 기기·생태계 복구 이후 남는 핵심 다중 기기 장벽은 **`Web/Windows ↔ iPhone`, `Android ↔ iPad/Mac` 등 타 OS 간 8자리 수동 코드 입력**이다.
  - [#169](https://github.com/chawon/ott/issues/169)에서 `first_log_create` 서버 첫 기록 귀속과 기기 연결 시도·성공·실패 분모를 먼저 확정한 뒤, [QR 기기 연결 초안](qr-device-pairing-2026-11-22.md)의 4대 기술 조건(단기 만료·1회성 토큰, URL/로그 비노출, 로컬 기록 보유 기기 병합 확인, 구형 앱 코드 호환)을 API·모바일 구현 카드로 분리한다.

### 3-3. [3순위] `‘아껴둔 이야기’`(`#304`·`#305`) 관찰 판정 연계 홈 정렬 및 `A-3` 경량 확장 판단

- **선출시 범위(`12/16`)와 남은 가설(`A-3`)의 명확한 구분**:
  - 12월 16일 배포된 [#304](https://github.com/chawon/ott/issues/304)(Web) · [#305](https://github.com/chawon/ott/issues/305)(Android `2.0.11`)는 **진행·완료 기록이 아직 없고 `보고 싶어요·읽고 싶어요`(`WISHLIST`)만 담은 사용자**에게 홈에서 `‘아껴둔 이야기’`(`Saved for later`, 최대 4건)를 보여 준다.
  - 반면 이미 완료(`DONE`) 기록을 쌓고 있는 기존 사용자가 `이야기 티켓`(`#249`)이나 AI 추천으로 담아 둔 예전 `WISHLIST`는 현재 홈에서 다시 마주칠 접점이 없다([기회 백로그 `A-3`](product-opportunity-backlog-2026-11-29.md#후보-a-3-아껴둔-작품보고-싶어요읽고-싶어요-가벼운-꺼내-보기)).
- **2단계 데이터 기반 실행 순서**:
  1. 먼저 `12/17 ~ 12/30`(14일, 필요시 `~01/13` 28일) 관찰 결과로 **Apple·Windows 홈의 첫 기록 후 ‘함께’ 숨김 및 `‘아껴둔 이야기’` 정책 정렬 여부**를 확정한다.
  2. 같은 관찰에서 `WISHLIST` 기록의 후속 상태 전환(`보는 중`·`봤어요` → 명시적 **`기록 남기기`**) 수요가 확인되면, 서버 변경 없이 완료 기록 보유자에게도 주말 등에 예전 `WISHLIST` 1~2건을 방해 없이 꺼내 보여 주는 경량 확장을 검토한다(`WISHLIST` `0건` 시 비노출, 독촉·부채감 문구 금지).

### 3-4. [조건부 4순위] 2027년 1월 데이터 판정 달력 (12월 출시 6종 만기일별 승격 판단)

출시 직후 조기 단정을 피하고, 각 변경안에 약속된 완료 관찰 구간(운영자·QA 제외, KST 기준)이 차는 순서대로 본부와 승격 여부를 판정한다.

| 판정 목표일 (KST) | 관찰 대상 (출시일 · 기준 SHA/버전) | 관찰 구간 | 판정할 다음 행동 |
| --- | --- | --- | --- |
| **`2026-12-30` (1차) / `2027-01-13` (2차)** | 홈 ‘함께’ 미리보기 숨김 & `‘아껴둔 이야기’` ([Web #304](https://github.com/chawon/ott/issues/304) `2fb25fd` · [Android #305](https://github.com/chawon/ott/issues/305) `2.0.11`, `12/16` 공개) | 14일 / 28일 (`12/17~`) | Apple(`iPhone·iPad·Mac`)·Windows 홈 동일 정책 확대 여부 및 완료 기록 보유자용 `A-3` 경량 확장 여부 |
| **`~2027-01-02` (14일)** | `/about` 기기별 앱 받기 첫 안내 ([Web #261](https://github.com/chawon/ott/issues/261) `ece9f67` · [#175](https://github.com/chawon/ott/issues/175)) 및 AI 연결·ChatGPT `1.1.0` 공식 게시 ([#223](https://github.com/chawon/ott/issues/223) · [#244](https://github.com/chawon/ott/issues/244) `41e8129`, `12/19 22:27 KST` 게시 · [#226](https://github.com/chawon/ott/issues/226)) | 14일 (`12/19~`) | `placement="about_platform_card"` 스토어 이동·웹 진입 유지율 확인 및 `1.0.3`(`15:43 KST`)/`1.1.0`(`22:27 KST`) [공개 시점별 유입·첫 기록 전환 비교](https://github.com/chawon/ott/issues/226#issuecomment-7868010795) |
| **`~2027-01-11` (28일)** | 지인 추천 `이야기 티켓` 1단계 ([Web #249](https://github.com/chawon/ott/issues/249) `53ad93f` · 측정 [#250](https://github.com/chawon/ott/issues/250), `12/14` 공개) | [12월 15일~1월 11일 관찰, 1월 12일 판독](https://github.com/chawon/ott/issues/250#issuecomment-7720081550) | 실제 수신 열람 → 감상처 이동·첫 기록 전환 확인 시 **Android · iPhone/iPad 공유 시트 2단계 확대** 여부 |
| **`~2027-01-15` (28일)** | 첫 기록 `책` 탭 인기·최근 도서 표지 레일 ([API #255](https://github.com/chawon/ott/issues/255) · [Web #256](https://github.com/chawon/ott/issues/256) `b1b71a9`, `12/18` 공개) | 28일 (`12/19~01/15`) | **4대 네이티브 첫 방문 책 탭 확대** 여부 및 정보나루 KDC 필터/`hotTrend` 미세 조정 여부 |
| **`2027년 1월 중순`** | 인기 시리즈 최신 공개 시즌 표시 ([API #311](https://github.com/chawon/ott/issues/311) · [Web #312](https://github.com/chawon/ott/issues/312) `4fdcd2c`, `12/19` 공개) | 28일 관찰 병행 | 네이티브 인기 목록 적용 여부(시즌 선택·이전 회차 해제 보존 함께 검증) |
| **`2027년 1월 말` (시즌 종료)** | 2026 연말 결산 & 공유 카드 ([#194](https://github.com/chawon/ott/issues/194) · [#199](https://github.com/chawon/ott/issues/199) · [#200](https://github.com/chawon/ott/issues/200) · [#197](https://github.com/chawon/ott/issues/197)) | 연말~1월 시즌 마감 | 시즌 종료 처리 및 상시 취향 공유 수요 확인 시 **`내 공간` 비공개 ‘인생 작품 4선 선반 & 취향 명함 공유 카드’(`B-4`)** 2월 기획 승격 여부 |

---

## 4. 1월에도 보류(후순위)를 유지하는 항목

- **외부 기록 가져오기 (`Import`, [#164](https://github.com/chawon/ott/issues/164))**: 해외 서비스(Letterboxd·Goodreads) 유입 비중이 유의미하게 커지거나 자체 CSV 판본·회차 메타 보강 수요가 확인되기 전까지는 기존 보류 판정을 유지한다.
- **진행 중 시리즈·책 ‘한 걸음 이어 적기’ (`B-6`) 및 `수정 이력` 재감상 구분 (`A-2`)**: 독립 API 기록 이력 조회 권한 경계([PR #292](https://github.com/chawon/ott/pull/292) `146aab6`, `12/12` 운영 반영)와 이력 복원 계약([#280](reinstall-history-recovery-2026-12-13.md) `1726a0a`, `12/20` 기획 인수)이 확정되었으나, 각각 Windows 시즌/회차 UI 바인딩 정합(`#158` 잔여 항목)과 `#280` 실제 배포·설치판 검증 완료 이후인 2월 이후 중기 백로그로 유지한다.

---

## 5. 관리 본부의 착수 결정과 인수 순서 ([#158](https://github.com/chawon/ott/issues/158))

1. **12월 21일** [월 조회 API #323](https://github.com/chawon/ott/issues/323)의 시간대·페이지·회상 응답을 [Web/PWA #324](https://github.com/chawon/ott/issues/324)에서 대조했다. 한·영 화면과 설치형 PWA의 부분 캐시·오프라인·재연결, 월 이동과 동시 편집을 확인했다.
2. **운영 확인**을 위해 [같은 커밋](monthly-calendar-and-recall-2026-11-24.md#12월-21일-운영-확인)으로 API를 먼저 배포하고 실제 월 조회를 확인한 뒤 Web을 배포했다. 12월 21일 네이티브 앱에도 달력과 회상 카드를 바로 구현하도록 요청했다. Web의 온전한 28일(KST) 지표는 1월 19일 이후 이미지 저장·공유 판단에 사용한다.
3. **후속 과제**인 수정 이력 복원(#280)과 계측(#169)은 각각 검증 근거를 확인한다. QR 기기 연결(#165)과 Apple·Windows 홈 변경은 선행 조건과 3-4절 관찰 결과에 맞춰 별도로 결정한다.
