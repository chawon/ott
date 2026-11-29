# 2026 연말 결산 카드 유입 문구 및 첫 기록 분리 측정안 (2026-11-29)

- **기준일**: `2026-11-29` (`main` [`96b89eb`](https://github.com/chawon/ott/commit/96b89eb))
- **담당 역할**: 마케팅 담당 (`플랫폼=공통`, `우선순위=긴급`)
- **상위·연계 이슈**: [공통 #194 (12월 신규 기능 1순위)](https://github.com/chawon/ott/issues/194) · [API #195](https://github.com/chawon/ott/issues/195) · [Web/PWA #196](https://github.com/chawon/ott/issues/196) · [마케팅 #197](https://github.com/chawon/ott/issues/197) · [기획 백로그 #189](https://github.com/chawon/ott/issues/189) · [스토어·브랜드 ASO #187](https://github.com/chawon/ott/issues/187) · [웹→Apple 실험 #175](https://github.com/chawon/ott/issues/175)
- **연결 프로젝트 카드**: [연말 결산 마케팅 #197 (`321883018`)](https://github.com/users/chawon/projects/1/views/2?pane=issue&itemId=321883018) · [채널별 기준선 카드 `313863452`](https://github.com/users/chawon/projects/1/views/2?pane=issue&itemId=313863452) · [출시 안내·실험 카드 `313863479`](https://github.com/users/chawon/projects/1/views/2?pane=issue&itemId=313863479)
- **기준 문서**: [DESIGN.md](../../DESIGN.md) · [2026 상반기 리캡 보관 기록](../archive/campaigns/2026-h1-recap.md) · [다음 개선 사이클 제안서](../changes/next-cycle-proposal-2026-11-22.md) · [마케팅 운영](../marketing-operations.md) · [채널별 기준선 (2026-11-24)](acquisition-baseline-2026-11-24.md) · [스토어 노출·오티티라인 ASO (2026-11-28)](store-search-visibility-and-ko-brand-aso-2026-11-28.md)

> **목적과 실행 경계**: 이 문서는 12월 신규 기능 1순위([#194](https://github.com/chawon/ott/issues/194))인 **2026 연말 결산과 공유 카드**의 API([#195](https://github.com/chawon/ott/issues/195))·Web/PWA([#196](https://github.com/chawon/ott/issues/196)) 우선 출시에 맞춰, ① `1건부터 시작` 흐름의 한·영 제품·캠페인 문구, ② B·C 카드 예시, 한국어 `오티티라인`·영어 `2026 RECAP` 서명 및 프라이버시 고지, ③ 연말 카드 유입 방문·첫 기록 저장 세션·카드 생성/저장/공유 실행의 **3단 분리 측정 규격**, ④ `12월 1일` 첫 점검 및 `#175`(`~12/09` KST) 비간섭 일정을 정리합니다. 외부 캠페인 게시는 실제 Web 운영 반영 확인과 계정 소유자 승인 후 진행합니다.

---

## 1. 첫 공개 범위와 제품·문구 원칙 (`#194` 확정 기준)

| 항목 | 첫 공개 기준 (`API #195` · `Web/PWA #196` 선행) | 문구·표현 반영 원칙 |
| --- | --- | --- |
| **일정·노출 창** | `2026-12-01` 첫 점검 → **12월 첫 주 Web 공개 목표** → 노출 종료안 **`2027-01-10 23:59:59` KST** (`[공개 시각, 2027-01-11 00:00)` KST 반열린 구간, `12/01` 점검에서 API·Web과 최종 확정) | 종료 후에는 상단 배너·연말 섹션이 내려가고 일반 `/me/report`로 복귀함을 전제로 기간 한정 문구 구성 |
| **집계 기간 구분 (KST)** | **12월**: `2026-01-01 ~ 조회일(오늘)` / **2027년 1월**: `2026-01-01 ~ 2026-12-31` | 12월에는 한 해가 끝난 것처럼 단정하지 않고 **‘올해 지금까지’**(`so far in 2026`)로 표기; 1월에는 전년도 기록 추가 시 **`그날의 순간`(`The moment`)에서 2026년 감상일 확인** 안내를 명시 |
| **참여 조건 (`1건부터 시작`)** | 2026년 영화·시리즈·책의 `봤어요·읽었어요` 또는 `보는 중·읽는 중` 기록 **1건**부터 결산과 공유 카드를 오픈. `0건` 신규 방문자는 작품 하나를 골라 명시적 **‘기록 남기기’**(`Keep this record`)로 저장한 뒤 카드 오픈 *(다작품 일괄 선택·`인생 작품 4선`은 후속 후보)* | `1건` 기록도 온전한 한 해 이야기로 존중하며, `"기록이 부족해요"`나 `메모 남긴 비율 0%` 같은 결핍·채점형 문구를 카드 전면에 두지 않음 |
| **대상 상태 경계** | `보고 싶어요`·`읽고 싶어요`와 삭제된 기록은 결산 집계에서 제외(서버·로컬 기준 일치) | 0건 안내에서 "올해 본 영화·시리즈나 읽은 책"처럼 실제 감상 기록 중심으로 안내 |
| **카드 중심·프라이버시** | 작품 포스터·표지(1~6개, 포스터 없는 작품 타이틀 카드 포함)와 제목, 브랜드 서명을 중심에 둠. **장소·상황(`그날의 순간`)은 당사자 선택 시에만 포함**. 비공개 메모·`기록 연결 코드`·계정/기기 식별자는 이미지와 링크에서 완전 제외 | 공유 전 미리보기에서 장소·상황 선택 토글을 **기본 비선택(`OFF`)**으로 두고 비공개 정보 미포함 안내를 바로 아래에 표시 |
| **부분 로컬 캐시 안내** | 서버 조회 실패·부분 캐시 폴백 시 해당 기기에 있는 기록 범위만 집계됨(`#196`) | 로컬 폴백 시 "이 기기에 저장된 기록 기준" 안내를 솔직하게 노출해 계정 전체 집계로 오해하지 않게 함 |

---

## 2. Web/PWA 화면과 공유 카드 검수 기준

아래 문구는 [Web 구현](https://github.com/chawon/ott/pull/206)의 실제 한국어·영어 표시를 기준으로 합니다. 외부 게시 원고는 3장을 사용합니다. [디자인 기준](../../DESIGN.md#10-voice--tone) · [기획 확정안](../changes/year-end-recap-2026-11-29.md).

| 요소 | 한국어 | English |
| --- | --- | --- |
| **배너** | 2026년 내 타임라인에 쌓인 이야기를 돌아볼까요? / 연말 결산 보기 | Ready to look back on your 2026 timeline? / View 2026 recap |
| **리포트 제목·기간** | 2026년 연말 결산 / 올해 지금까지 / 2026년 한 해 동안 | Your 2026 recap / 2026 so far / All of 2026 |
| **기록 0건 → 첫 기록** | 2026년 기억에 남은 한 편부터 남겨볼까요? / 한 편 기록하기 → 기록 남기기 | Start your 2026 recap with one title / Keep your first title → Keep this record |
| **1월 날짜 확인** | 2026년에 보고 읽은 날짜를 확인해 주세요. | Check that the watch or read date is in 2026. |
| **기기 기록 기준 안내** | 이 기기에 저장된 기록 기준이에요. | This recap uses records saved on this device. |
| **미리보기와 동작** | 공유 카드 미리보기 / 이미지 저장 / 이미지 공유 | Preview share card / Save image / Share image |
| **장소·상황 선택** | 장소·상황 카드에 담기 | Include place and occasion |

### 2-1. 카드 예시와 서명

| 카드 | 1건 예시 | 다건 예시 |
| --- | --- | --- |
| **B · 시네마 필름 (Cinema film)** | 2:3 표지 한 장을 필름 프레임에 배치합니다. | 대표 표지를 중심으로 나머지 표지를 필름 프레임에 배치합니다. |
| **C · 오픈 엽서 & 티켓 (Postcard & ticket)** | 2:3 표지 한 장을 엽서처럼 배치하고 아래에 기억 보관표를 둡니다. | 여러 표지를 펼쳐 배치하고 아래에 기억 보관표를 둡니다. |

두 카드 모두 공식 `ottline` 로고와 하단 서명 **한국어 `오티티라인` · 영어 `2026 RECAP`**을 사용합니다. 포스터가 없는 작품은 제목이 있는 대체 표지로 표시합니다. 장소·상황은 미리보기에서 선택할 때만 포함하고, 캠페인 URL은 시스템 공유나 게시 문구에 넣습니다. 실제 검수에는 공개 전 비교 PNG와 기획 확인 기록을 사용합니다. [B·C 비교 PNG](https://github.com/chawon/ott/actions/runs/46244149795/artifacts/15303546951) · [기획 최종 확인](https://github.com/chawon/ott/issues/189#issuecomment-7254494775).

---

## 3. 공개 후 외부 캠페인 문구 초안 (실제 공개 확인 + 소유자 승인 후 사용)

> 아래 초안은 API·Web 운영 배포 완료와 실제 한·영 카드 샘플 검수가 끝난 뒤, 계정 소유자의 최종 확인을 거쳐 게시합니다.

### 3-1. 한국어 소셜 초안 (`스레드` · `인스타그램` 캡션 겸용, 12월 기준)

```text
올해 지금까지 내가 본 영화, 드라마, 읽은 책을 한 장의 포스터 카드로 모아볼 수 있는
2026 연말 결산 카드를 웹에서 먼저 열었어요.

회원가입도, 여러 편을 한꺼번에 고를 필요도 없어요.
올해 기억에 남은 작품 딱 한 편만 찾아 ‘기록 남기기’를 누르면
나만의 2026 연말 카드를 바로 만들어 볼 수 있어요.

비공개 메모나 개인 정보는 카드에 담기지 않고,
어디서 어떤 상황이었는지(‘그날의 순간’)도 내가 원할 때만 골라 넣을 수 있어요.

👇 가입 없이 올해 기억에 남은 작품 1편부터 남겨보기
https://ottline.app/?utm_source=threads&utm_medium=social&utm_campaign=recap_2026_threads&utm_content=year_end_post
```
*(인스타그램 프로필/스토리 링크에는 `utm_source=instagram&utm_campaign=recap_2026_instagram&utm_content=story_link`를 사용하고, 1월 게시 시 "올해 지금까지"를 "2026년 한 해 동안"으로 바꾸고 `2026년 감상일` 확인 안내를 덧붙입니다.)*

### 3-2. 한국어 블로그·커뮤니티 짧은 안내 초안 (`네이버 블로그` 등, 12월 기준)

```text
제목: 2026년 내가 본 영화·드라마·책 한 장으로 정리하기 — 오티티라인(ottline) 연말 결산 카드

올해 넷플릭스·티빙·극장에서 본 영화와 드라마, 읽은 책을 한눈에 돌아보고 싶다면
오티티라인(ottline) 웹에서 2026 연말 결산 카드를 바로 만들어 보실 수 있어요.

- 가입 없이 시작: 올해 기억에 남은 작품 한 편을 찾아 ‘기록 남기기’만 누르면 바로 연말 카드가 열려요.
- 올해 지금까지 집계: 12월에는 2026년 1월 1일부터 오늘까지 남긴 영화·시리즈·책 기록을 포스터 중심으로 모아줘요.
- 안심 공유: 비공개 메모와 기록 연결 코드는 이미지·링크에서 제외되며, 장소·상황은 공유 전 미리보기에서 직접 선택할 때만 포함돼요.

👉 웹에서 내 2026 연말 카드 만들기: https://ottline.app/?utm_source=naver_blog&utm_medium=blog&utm_campaign=recap_2026_naverblog&utm_content=year_end_post
```

### 3-3. English social / community draft (December version)

```text
We just opened the 2026 year-end recap card on ottline web.

You don't need an account or a long backlog to try it—search one movie, TV series, or book that stayed with you so far in 2026, tap ‘Keep this record’, and open a poster recap card right away.

Your private notes and record connection code are never included in the card or link, and top place/occasion details stay off unless you opt in before sharing.

Try it on the web (no sign-up needed):
https://ottline.app/en?utm_source=reddit&utm_medium=social&utm_campaign=recap_2026_reddit&utm_content=year_end_post
```
*(In January 2027, switch "so far in 2026" to "in 2026" and note opening `The moment` to confirm a 2026 date.)*

---

## 4. 채널별 캠페인 링크 규격 및 3단 분리 측정 설계

### 4-1. 채널별 구별되는 `utm_campaign` 링크 규격 (`PII 0건`)

[`AcquisitionAnalyticsQuery.java`](../../apps/api/src/main/java/com/watchlog/api/service/AcquisitionAnalyticsQuery.java#L178-L196)는 `bySource`와 `byCampaign`을 각각 1차원 합계로 반환합니다. 같은 출처(`threads`, `reddit`, `naver_blog` 등)에 일반 시딩(`v2_seed_*`)이나 자연 유입이 섞이더라도 **연말 결산 캠페인 유입과 첫 기록 세션을 채널별로 바로 판별**할 수 있도록, 모든 전달 경로에 구별되는 **`recap_2026_*`** 캠페인 값을 부여합니다.

- **허용 파라미터**: [`analytics.ts`](../../apps/web/lib/analytics.ts#L187-L191)가 수집하는 표준 `utm_source`, `utm_medium`, `utm_campaign`, `utm_content`만 사용합니다.
- **절대 금지 파라미터**: `userId`, `clientId`, `deviceId`, `pairingCode`, `recordId`, `nickname` 등 개인·기기·기록 식별자는 어떤 링크에도 넣지 않습니다.

| 전달 경로 | 자체 집계 귀속 (`channel` / `source` / 고유 `campaign`) | 표준 캠페인 URL |
| --- | --- | --- |
| **제품 내 공유 시트 (KO)** | `referral` / `recap_share` / `recap_2026_card_share` | `https://ottline.app/?utm_source=recap_share&utm_medium=share_card&utm_campaign=recap_2026_card_share&utm_content=ko_web_share` |
| **제품 내 공유 시트 (EN)** | `referral` / `recap_share` / `recap_2026_card_share` | `https://ottline.app/en?utm_source=recap_share&utm_medium=share_card&utm_campaign=recap_2026_card_share&utm_content=en_web_share` |
| **스레드 (Threads)** | `social` / `threads` / `recap_2026_threads` | `https://ottline.app/?utm_source=threads&utm_medium=social&utm_campaign=recap_2026_threads&utm_content=year_end_post` |
| **인스타그램 프로필·스토리** | `social` / `instagram` / `recap_2026_instagram` | `https://ottline.app/?utm_source=instagram&utm_medium=social&utm_campaign=recap_2026_instagram&utm_content=story_link` |
| **X (Twitter)** | `social` / `x` / `recap_2026_x` | `https://ottline.app/?utm_source=x&utm_medium=social&utm_campaign=recap_2026_x&utm_content=year_end_post` |
| **네이버 블로그** | `referral` / `naver_blog` / `recap_2026_naverblog` | `https://ottline.app/?utm_source=naver_blog&utm_medium=blog&utm_campaign=recap_2026_naverblog&utm_content=year_end_post` |
| **영문 커뮤니티·소셜 (Reddit)** | `social` / `reddit` / `recap_2026_reddit` | `https://ottline.app/en?utm_source=reddit&utm_medium=social&utm_campaign=recap_2026_reddit&utm_content=year_end_post` |

### 4-2. 3개 관찰 영역 분리 보고 규칙 (`#197` 핵심 요건)

서로 다른 출처와 단위의 수치를 합산하거나 가짜 순차 전환율로 환산하지 않고, 아래 **3개 영역을 항상 별도 표로 분리 보고**합니다.

| 보고 영역 | 기준 출처 (Source of Truth) | 기본 단위 / 분모 | 관찰 지표 및 해석 경계 |
| --- | --- | --- | --- |
| **① 연말 카드·캠페인 경유 웹 방문** | `/internal/admin/analytics/acquisition` (`byCampaign`: `recap_2026_*` 각 행) | **웹 세션** (`web`·`pwa`·`twa`, `appOpenSessions`) | 채널별 `appOpenSessions`와 `engagedSessions`를 분리 기록. 링크 없는 카드(`오티티라인` 또는 `2026 RECAP` 서명)를 보고 직접 검색해 들어온 방문은 UTM에 잡히지 않으므로, **GSC·네이버 서치어드바이저의 `오티티라인`·`ottline` 브랜드 검색 노출·클릭**을 별도 보조 지표로 병기(인과 단정 금지) |
| **② 첫 기록을 저장한 세션** | `/internal/admin/analytics/acquisition` (`byCampaign`: `recap_2026_*` 각 행) | **웹 세션** (`firstLogSessions`) | 해당 캠페인 경유 웹 세션 중 명시적 `기록 남기기`로 `first_log_create`가 발생한 **`firstLogSessions`**(보조: `logCreateSessions`)을 분리 보고. 고유 사람 수나 네이티브 앱 설치 수로 바꾸어 부르지 않으며, [`#169`](https://github.com/chawon/ott/issues/169) 계측 경계를 준수 |
| **③ 연말 결산 열람 · 카드 생성 · 이미지 저장 · 공유 실행** | `/internal/admin/analytics/overview`의 `eventBreakdown`에서 연말 이벤트별 집계. `/internal/admin/analytics/events`에서 `recapKey=2026-YEAR` 속성 확인 | **이벤트 건수 (`events`)** 및 **수행 주체 (`actors`)** 병기 | **열람 / 미리보기 생성 / 이미지 저장 / 시스템 공유**를 각각 집계합니다. 연말 이벤트명으로 상반기와 구분하고, 시연·QA 이벤트는 운영 보고에서 제외합니다. |

### 4-3. Web 구현 계측 이벤트

[Web 구현](../../apps/web/components/YearEndRecapSection.tsx)은 연말 키 `2026-YEAR`를 사용합니다. [배너 구현](../../apps/web/components/SeasonalRecapNotice.tsx)은 노출·클릭·닫기를 각각 기록합니다.

| 동작 | 운영 확인에 사용할 이벤트 |
| --- | --- |
| 상단 배너 노출·클릭·닫기 | `year_end_recap_notice_impression` · `year_end_recap_notice_click` · `year_end_recap_notice_dismiss` |
| 연말 결산 영역 노출 | `year_end_recap_impression` |
| 결산 화면에서 첫 대상 기록 저장 | `year_end_recap_first_record` |
| 미리보기 이미지 생성 성공 | `year_end_recap_card_generate` |
| PNG 저장 | `year_end_recap_card_download` |
| 시스템 공유 성공 | `year_end_recap_card_web_share` |

`recapKey`, `totalLogs`, `posterCount`, `source`(`server` 또는 `local`)를 확인합니다. 카드 이벤트의 `theme`은 `film` 또는 `postcard`이고, `includeMoment`는 선택 여부만 기록합니다. 이미지 저장과 시스템 공유는 각각의 이벤트로 집계합니다.

---

## 5. `12월 1일` 첫 점검 일정 및 `#175`(`~12/09` KST) 공존 운영안

### 5-1. 주요 마일스톤

| 시점 (KST) | 마일스톤 | 마케팅 확인·공유 항목 |
| --- | --- | --- |
| **`2026-12-01` (화)** | **1차 합동 점검** (`본부`·`기획`·`API`·`Web`·`마케팅`) | ① 연말 키 `2026-YEAR` 및 공개/종료 시각(`[공개 시각, 2027-01-11 00:00 KST)`) 확인, ② 카드 생성·저장·공유 이벤트와 속성의 운영 수집 확인 범위 합의, ③ B·C 예시와 한·영 서명, `recap_2026_*` 링크 검수 |
| **12월 첫 주 (공개 직후)** | **운영 반영 실화면 검수** | 본부 인수(동일 SHA API → 실제 API 응답 확인 → Web 배포) 완료 후 공개 `ottline.app`에서 ① `0건`→`기록 남기기`→카드 열기, ② `1건`·`다건(1~6포스터)`·포스터 없는 작품, ③ B·C 스타일 선택과 KO `오티티라인`·EN `2026 RECAP` 서명, ④ 비공개 메모·연결 코드 미포함 및 장소·상황 기본 `OFF`, ⑤ 공유 시트 UTM(`recap_2026_card_share`) 정상 수집 확인 |
| **공개 검증 + 승인 이후** | **외부 안내 게시 확정** | 계정 소유자 게시 승인 후 3장 초안으로 외부 채널 안내 시작(아래 `#175` 공존 원칙 적용) |
| **`T+48시간` 및 주간** | **초기·정기 분리 보고** | 3단 분리표(① 캠페인 웹 방문 / ② 첫 기록 저장 세션 / ③ 열람·생성·저장·공유)를 비공개 기준선 카드(`313863452`)에 기록하고 공개 가능한 정성 요약 공유 |
| **`2027-01-01` (금)** | **연도 전환 경계 확인** | 1월 집계 범위(`2026-01-01 ~ 2026-12-31` KST)와 1월용 문구(`2026년 감상일` 확인 안내) 전환 여부 점검 |
| **`2027-01-11` (월) 이후** | **종료 복귀 확인 및 마감 보고** | 노출 종료 시각 이후 상단 배너·연말 섹션 숨김 및 일반 `/me/report` 정상 복귀 확인, 시즌 최종 결과 보고 |

### 5-2. `#175` Apple 관찰 구간(`2026-11-26 ~ 2026-12-09` KST) 비간섭 원칙

현재 진행 중인 [#175 웹→Apple 스토어 안내 실험](https://github.com/chawon/ott/issues/175)은 `2026-11-26 00:00` ~ `2026-12-10 00:00`(KST, 완료 14일, `12/03` 중간 점검 · `12/10` 1차 보고) 구간을 관찰하고 있습니다.

1. **`12월 9일(KST)`까지 게시 시 웹 링크만 사용**: 관찰 구간 중 외부 안내를 게시할 경우, 모든 연말 캠페인 링크는 **웹 랜딩(`https://ottline.app/...` + `utm_campaign=recap_2026_*`)**으로만 연결하고 캠페인 토큰 없는 Apple App Store / Mac App Store 직접 링크(`id6780318110`)는 넣지 않습니다.
2. **`#175` 1차 보고(`12/10`) 시 구간·캠페인 분리 표기**: 연말 결산 공개 시각과 외부 게시 시각을 `#175` 실험 로그에 기록하고, `utm_campaign=recap_2026_*` 경유 웹 세션이 전체 웹 트래픽·첫 기록 세션에 미친 변동을 분리 표기해 웹→Apple CTA 실험 해석이 왜곡되지 않게 관리합니다.
3. **기존 외부 시딩과의 분리**: 일반 서비스 시딩은 `v2_seed_*`, 연말 결산 캠페인은 `recap_2026_*`로 접두어를 완전히 분리해 같은 출처(`threads`, `naver_blog`, `reddit`)에서도 두 캠페인이 섞이지 않게 합니다.
