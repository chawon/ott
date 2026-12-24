# 전 플랫폼 서비스 문구·용어·안내 정합성 전수 점검 및 상시 관리 기준 (2026-12-06)

## 사용자 문제와 완료 조건

- **현재 동작 (`main` [`ed62672`](https://github.com/chawon/ott/commit/ed62672) 기준)**
  1. **핵심 용어 불일치**: [`DESIGN.md`](../../DESIGN.md#10-voice--tone) 제10절은 개인 보관용 연결 코드 이미지를 **`복구 카드`(`recovery card`)**, 코드 자체를 **`기록 연결 코드`(`record connection code`)**, 개인 관리 화면을 **`내 공간`(`My space`)**으로 규정한다. 그러나 Web(`ko.json`), Android(`MySpaceScreen.kt`, `HomeScreen.kt`, `CardExporter.kt`), iOS/iPadOS(`MySpaceScreen.swift`, `InfoPlist.strings`), macOS(`MacMySpaceAndDialogs.swift`), Windows(`OttlineStrings.cs` — `#252` 병합본 `SingleDeviceHintTitle` 포함) 한국어 화면에 **`보관 카드`**가 노출되고, iOS/macOS 섹션 제목에는 **`복구 코드`**, Android `MySpaceScreen.kt` 상단에는 `나만의 수첩 설정` / `PERSONAL NOTEBOOK`, iOS/macOS/Windows 상단·FAQ에는 `나의 공간`과 영문 `My Space`(대문자 S)가 섞여 있다.
  2. **공개 공유 표현·구 명칭·내부 용어 잔존**: Android 기록창·안내(`QuickRecordDialog.kt`, `SubScreens.kt`)와 Web 기록 가이드(`guides.ts`)에 보정 전 표현인 `"함께 화면에도 나누기"` / `"‘함께’ 화면"`이 남아 있고, Web 타임라인 카드 단독 공유 버튼(`LogCard.tsx` → `en.json` `QuickLogCard.shareToPublic`)에 `"Also share in Together"`가 노출되며 Windows 영문은 `"Share to Together"`를 쓴다. Web 다운로드 파일명은 구 명칭 `watchlog-export-*.csv`·`watchlog-timeline-*.csv`(`ottline-code-card-*.png`)를 쓰고, 브라우저 확장 팝업(`_locales`)은 내부 컴포넌트명 `QuickLog`, iOS FAQ(`SubScreens.swift`)는 `‘낙장불입’ 원칙`, Web `/public` 메타 타이틀과 Windows `함께` 제목은 `함께 하는 발자취` / `Together Footprints` / `Shared Footprints`를 노출한다.
  3. **매체·환경 오안내 및 서비스 소개 순서**: Apple 공용 `OttlineStrings.reactionLabel`이 `titleType`을 무시해 **책(독서) 이야기에서도 `"나도 봤어요"`**를 표시한다. Web `PwaInstallBanner`의 데스크톱 전용 `browser-pwa`(Linux·ChromeOS) 분기는 모바일 문구(`"홈 화면에 추가"` / `"Add to Home Screen"`)를 출력하고, Web `/about`은 데스크톱 방문자에게도 첫 카드로 `"웹과 설치형 PWA"`를 먼저 보여주며 Windows 스토어 버튼만 동사 없는 `"Microsoft Store"`로 표기한다([기획 #258](https://github.com/chawon/ott/issues/258) → [Web 실행 #261](https://github.com/chawon/ott/issues/261)). Web·Windows 타임라인 부제는 `"내가 본 것들이..."` / `"Everything you’ve watched..."`로 책 기록을 빠뜨리고 있다.
  4. **타 언어 모드 하드코딩 노출**: Windows 네이티브(`MainWindow.xaml.cs` 10곳, `MainViewModel.cs` 6곳)는 영어(`en`) 설정에서도 한국어 `~습니다` 토스트를 띄우며 코드 복사 토스트에 연결 코드 원문을 노출한다. Web 타임라인(`timeline/page.tsx`)은 서버 조회 실패 기본값으로 영문 `"Failed to load records"`를 하드코딩한다.
  5. **한국어 어미 혼용, 오프라인 안내 경계, 영어 `sentence case`·직역 위반**: Web `/me/report`(한 화면 내 해요체·합쇼체 혼재 및 영문 단답 오류), Web `/[locale]/offline`(`ko.json`/`en.json` `Offline`의 격식체 — 운영 [`sw.js`](../../apps/web/public/sw.js)가 콜드 진입 시 반환하는 [`/offline/ko.html`](../../apps/web/public/offline/ko.html)·[`/offline/en.html`](../../apps/web/public/offline/en.html)과 문구 불일치), Web `QuickLogCard`·`Account`·확장 설명문·iOS FAQ·Windows 위젯/스포일러 안내에 `~습니다`/`~입니다`가 섞여 있고, 전 플랫폼 영문 풋터 `"About Service"`(직역) · `"Privacy Policy"`, Web 댓글창 `"Leave Opinion"` 등 다수 제목·버튼이 Title Case로 남아 있다.
- **변경 후 기대 동작 및 범위**
  - Web/PWA, Android, iPhone·iPad, macOS, Windows, 브라우저 확장의 **실제 렌더링 경로 전체**에서 핵심 용어(`내 공간`/`My space`, `복구 카드`/`recovery card`, `기록 연결 코드`, `함께 나누기`/`Share in Together`), 해요체·영어 `sentence case`, 매체 대칭성(영상/책), 실제 배포 동작에 맞는 오프라인 안내, 서비스 소개 기기별 첫 선택([#261](https://github.com/chawon/ott/issues/261))을 일관되게 맞춘다.
  - **범위 제외·별도 검토 분리 ([#263](https://github.com/chawon/ott/issues/263))**: 현재 숫자형 Web CSV를 유지한 채 UI 문구 교정을 즉시 진행할 수 있도록, **CSV 내부 열 이름(`CSV.*`)과 셀 값 변환(`export.ts` 및 네이티브 `CsvExporter`)은 이번 변경에서 제외하고 현행 그대로 유지**한다. Windows의 느낌 저장 점수(`4.5`/`1.5` vs 타 플랫폼 `5.0`/`1.0`) 교차 기기 해석과 CSV 열·셀 값 기준은 별도 기획 이슈 **[#263](https://github.com/chawon/ott/issues/263)**에서 분리 검토한다.
  - 제품 기획 담당이 기능 기획과 릴리스 전후에 문구·콘텐츠를 선제 점검하는 **상시 문구 관리 기준**을 운영 문서([`product-planning.md`](../product-planning.md), [`feature-matrix.md`](../feature-matrix.md))에 고정한다.
- **동작을 확인할 시나리오와 결과**
  1. 한국어·영어 전 플랫폼 `내 공간`(`My space`)에서 영역명(`내 공간` — `나의 공간`·`나만의 수첩 설정`·`My Space` 미사용), 연결 코드 안내(`기록 연결 코드` / `record connection code`), 개인 보관 이미지(`복구 카드` / `recovery card`)가 일치한다.
  2. Apple(`iPhone·iPad·macOS`) `함께`의 책 이야기 상세에서 반응 칩이 `나도 읽었어요` / `Read it too`, `저장해둘래요` / `Save for later`로 표시된다.
  3. Windows 앱을 영어(`en`)로 전환한 뒤 CSV·복구 카드·공유 카드 저장/복사, 프로필·설정 저장, 날짜 입력 오류 시 한국어 토스트가 0건이며, 코드 복사 토스트에 코드 원문이 노출되지 않는다.
  4. Web에서 연결이 끊긴 첫 진입(콜드 내비게이션)에는 서비스 워커의 오프라인 안내가 불가능한 타임라인 열람이나 미공개 기능을 약속하지 않고 연결 확인 후 다시 열기를 안내하며, 이미 열어 둔 화면에서만 로컬 보관·동기화 대기를 안내한다.
  5. 한국어·영어 `/about`([#261](https://github.com/chawon/ott/issues/261))에서 방문 기기에 맞는 앱 받기가 첫 선택으로, `웹에서 계속하기` / `Continue on the web`이 보조 선택으로 제공된다.
- **근거·대상 사용자·성공 지표**
  - **근거**: `2026-12-06~08` `main` [`ed62672`](https://github.com/chawon/ott/commit/ed62672) 전 플랫폼 소스·메시지 전수 정적 대조, [`DESIGN.md`](../../DESIGN.md#10-voice--tone) · `.omd/preferences.md` 대조 및 본부 1·2차 검토 반영.
  - **대상 사용자**: 한국어·영어로 Web/PWA, 네이티브 4종, 브라우저 확장을 이용하거나 `/about`·`/guide`·`/faq`로 첫 진입하는 전체 사용자.
  - **성공 지표**: ① 전 플랫폼 라이브 렌더링 경로 내 `보관 카드`·`나의 공간`·`"함께 화면"`·`"About Service"`·`"Leave Opinion"`·타 언어 하드코딩 토스트 **잔존 `0건`**(코드·런타임 테스트 기준), ② `/about` 방문 세션 대비 스토어 이동(`*_store_cta_click`, `placement="about_platform_card"`) 및 웹 진입 유지율(운영자·자동화 테스트 제외, 배포 후 14일 관찰 — [#175](https://github.com/chawon/ott/issues/175) 연계).
- **연결 카드**: 기획 상위 [#259](https://github.com/chawon/ott/issues/259) · 서비스 소개 기획 [#258](https://github.com/chawon/ott/issues/258)(종결) → Web 실행 [#261](https://github.com/chawon/ott/issues/261) · CSV 및 Windows 느낌 점수 분리 검토 [#263](https://github.com/chawon/ott/issues/263) · 본부 배분 플랫폼별 실행 카드(Web/PWA · Android · Apple 공통 · Windows · 브라우저 확장).

---

## 공통 목표와 플랫폼 차이

- **관련 기능 기준표 항목**: [`10. 언어·접근성·상태 안내`](../feature-matrix.md) · [`3. 계정·기기 연결`](../feature-matrix.md) · [`5. 함께 목록·상세·댓글·반응`](../feature-matrix.md).
- **공통 필수 유지 사항**
  1. **표준 용어 8종 고정**:
     | 개념 | 한국어 표준 | 영어 표준 (`sentence case`) | 금지·폐기 표현 |
     | --- | --- | --- | --- |
     | 개별 감상 항목 / 전체 흐름 | `기록` / `타임라인` | `record` / `timeline` | `발자취`, `날적이`, `아카이브`, `QuickLog`(사용자 노출 시), `log`(명사 단독 노출 지양) |
     | 개인 설정·연결 영역 | `내 공간` | `My space` | `설정` / `Settings`(주 메뉴), **`나의 공간`**, `My Space`(대문자 S), `나만의 수첩 설정` / `PERSONAL NOTEBOOK` |
     | 기기 간 연결 식별 코드 | `기록 연결 코드` | `record connection code` | `복구 코드`, `페어링 코드`(사용자 화면) |
     | 연결 코드 개인 보관 이미지 | `복구 카드` | `recovery card` | `보관 카드`, `연결 코드 보관 카드`, `Record Connection Card` |
     | 감상 공유용 이미지 | `공유 카드` | `share card` | — |
     | 공개 이야기 발행 / 완료 | `함께 나누기` / `함께 나눴어요` | `Share in Together` / `Shared in Together`(또는 `Shared with everyone`) | `함께 화면에도 나누기`, `‘함께’ 화면`, `Also share in Together`(단독 버튼), `Share to Together` |
     | TPO 입력·수정 / 저장 회상 | 입력 `그날의 순간` / 회상 `그날의 온기` | 입력 `The moment` / 홈 대표 회상 `A moment kept` | 입력·목록 전면에 은유 남발 |
     | 홈 진행 중 패널 | `아직 못다 한 이야기` | `Stories still unfolding` | 개인 패널 제목에 `함께` 사용 |
  2. **어조·문장 규칙**: 한국어 UI·안내·오류·토스트는 자연스러운 **해요체(`~해요`, `~했어요`, `~해 주세요`)**, 영어 UI 제목·버튼·라벨은 **짧은 일상어와 `sentence case`**(고유명사 `ottline`, `Google Play`, `App Store`, `Mac App Store`, `Microsoft Store`, `KDC`, `CSV`, `Toss`, `OpenAI`와 대문자 스타일 eyebrow `MY SPACE` 등 제외)로 통일한다. 오류 문구는 원인과 함께 **실제로 가능한 다음 행동**을 포함한다.
  3. **배포된 화면 능력에 맞춘 정직한 안내 원칙 (오프라인·후보 기능 경계)**:
     - **Web 콜드 진입 오프라인 화면**: 운영 서비스 워커([`apps/web/public/sw.js`](../../apps/web/public/sw.js#L70-L98))는 연결이 끊긴 상태의 새 페이지 탐색(`mode === "navigate"`)에 독립 문서([`/offline/ko.html`](../../apps/web/public/offline/ko.html), [`/offline/en.html`](../../apps/web/public/offline/en.html), `/account`는 `account-{ko,en}.html`)를 반환한다. 12월 11일 운영 반영된 오프라인 AI 추천 질문 복사([PR #233](https://github.com/chawon/ott/pull/233))에 맞춰 `public/offline/{ko,en}.html`의 `내 공간` / `My space` 이동 링크는 그대로 보존하되, 콜드 진입에서 불가능한 전체 타임라인 열람이나 자동 재연결은 약속하지 않고 **인터넷 연결 확인 후 다시 열기 + 오프라인 `내 공간` 추천 질문 복사** 범위만 정직하게 안내한다(`/[locale]/offline`의 `Offline` 네임스페이스 및 `en.html` 제목도 동일 기준으로 일치).
     - **Web 이미 열어 둔 화면의 오프라인 전환**: 이미 로드된 홈·타임라인·내 공간에서 네트워크가 끊긴 경우에만 기존 `HomeTimelineView.tsx` 상태 배너(`"기록은 이 기기에 보관했어요. 인터넷에 연결되면 다시 전할게요."`)처럼 로컬 보관·동기화 대기를 안내한다.
     - **미공개 후보 기능 사전 안내 금지**: 아직 운영에 공개되지 않은 후보 기능은 실제 운영 배포 완료 전까지 도움말·FAQ·오프라인 화면에 미리 노출하지 않는다.
- **허용된 차이 (문서 성격 및 플랫폼 고유 요소)**
  - **법적 고지·기계 가독 문서 예외**: Web `/privacy`(`Privacy` 네임스페이스 본문)와 [`apps/web/public/llms.txt`](../../apps/web/public/llms.txt)는 약관·법령 고지 및 외부 크롤러 색인 문서이므로 격식체(`~합니다`)를 허용한다(단, 영문 풋터 링크 라벨과 페이지 제목 대소문자는 UI 규칙과 맞춘다).
  - **OS 고유 단축키·네이티브 전체 오프라인**: 네이티브 앱(`Android`·`iPhone/iPad`·`macOS`·`Windows`)은 로컬 DB(`Room`/`SQLite`)로 콜드 실행 시에도 오프라인 타임라인 열람이 가능하므로 웹 콜드 진입 폴백과 다르며, 단축키(`⌘N`, `Ctrl+K`, `Ctrl+Shift+O`, `Win + W`)와 OS 권한 문구는 각 OS에 맞추되 핵심 용어(`복구 카드`, `공유 카드`, `내 공간`)는 공통 표준을 따른다.
  - **미사용 레거시 메시지 키 분리**: Web `ko.json`·`en.json`의 `AppHeader.navAccountModern`, `Common.addMoreDetails`, `HomePage.emptyFootprints` 등 현재 v2 컴포넌트가 참조하지 않는 구버전 키는 라이브 결함과 구분해 정리한다.

---

## 공통 계약

- **API·DB·동기화·CSV 데이터 계약 변경 없음**: 서버 API 스키마, DB 컬럼(`rating`, `origin`, `pairingCode` 등), 로컬 저장소 내부 호환 키(`localStorage`의 `watchlog.userId` 등), 동기화 `outbox`/`push`/`pull` 계약은 **일절 변경하지 않는다**.
- **CSV 열·셀 값 계약 유지 ([#263](https://github.com/chawon/ott/issues/263) 출시 완료 기준 보존)**
  - 플랫폼 간 느낌 점수 경계와 CSV `평점`(`Rating`)·`느낌`(`Feeling`) 병기 계약은 별도 기획 이슈 **[#263](https://github.com/chawon/ott/issues/263)**([변경안](feeling-score-and-csv-contract-2026-12-08.md))에 따라 API·Web(`#274`)·Windows(`2.0.6.0`)·Android(`2.0.10`/`2.0.11`)·Apple(`2.0.4`)에 이미 반영됐다.
  - 따라서 **본 문구 변경안(`#259` · `#264`)에서는 Web `export.ts`·`CSV.*` 및 각 네이티브 `CsvExporter`의 열·셀 값 구조를 변경하지 않고 그대로 보존**하며, 다운로드 파일명 브랜드 접두어(`watchlog-export-*.csv` / `watchlog-timeline-*.csv` → `ottline-export-*.csv` / `ottline-timeline-*.csv`, `ottline-code-card-*.png` → `ottline-recovery-card-*.png`)와 도움말/FAQ의 CSV 안내 문구(숫자 평점·세 가지 느낌 포함 명시)만 정합화한다.
- **스토어 전환 계측 계약 보존 (`#258` → `#261`)**: `/about`의 기기별 첫 선택 스토어 링크도 기존 `StoreCampaignLink` 및 `buildNativeStoreUrl`(`campaign: "about_platform_card"`) 규격을 그대로 사용하며 개인·계정 식별자를 외부 URL에 포함하지 않는다.

---

## 영역별 확정 문구 대조표

### 1. 서비스 소개 (`/about`, `/en/about`) 기기별 우선 안내 및 통일 문구 ([#258](https://github.com/chawon/ott/issues/258) 확정 → [Web 실행 #261](https://github.com/chawon/ott/issues/261))

- 섹션 제목(`About.platformsTitle`): `"웹에서 시작해, 더 다양한 곳으로"` / `"Started on the web, opened in more places"` → **`"어디서든 같은 타임라인으로"`** / **`"One timeline across your devices"`**
- 방문 환경 판별은 기존 [`apps/web/lib/store-acquisition.mjs`](../../apps/web/lib/store-acquisition.mjs) (`getInstallBannerMode` / `appleDevice` — iPadOS 데스크톱 보기의 `Macintosh` + `maxTouchPoints > 1`을 `ios-appstore`로 구분)를 재사용한다.

| 방문 환경 | 먼저 보여 줄 주 선택 (한국어 / 영어) | 함께 제공할 보조 선택 (한국어 / 영어) | 목적지 규칙 |
| --- | --- | --- | --- |
| **Windows 데스크톱** (`windows-store`) | `Microsoft Store에서 Windows 앱 받기` / `Get the Windows app from Microsoft Store` | `웹에서 계속하기` / `Continue on the web` | Microsoft Store(`cid=about_platform_card`) / 같은 언어 홈(`/` · `/en`) |
| **macOS 데스크톱** (`macos-appstore`) | `Mac App Store에서 Mac 앱 받기` / `Get the Mac app on the Mac App Store` | `웹에서 계속하기` / `Continue on the web` | Mac App Store(`?platform=mac`) / 같은 언어 홈 |
| **iPhone · iPad** (`ios-appstore`, iPad 데스크톱 보기 포함) | `App Store에서 iPhone·iPad 앱 받기` / `Get the iPhone & iPad app on the App Store` | `웹에서 계속하기` / `Continue on the web` | App Store / 같은 언어 홈 |
| **Android** (`android-play`) | `Google Play에서 Android 앱 받기` / `Get the Android app on Google Play` | `웹에서 계속하기` / `Continue on the web` | Google Play(`utm_campaign=about_page`) / 같은 언어 홈 |
| **Linux · ChromeOS (설치 가능)** (`browser-pwa` + `beforeinstallprompt` 수신) | `웹 앱 설치하기` / `Install web app` | `웹에서 계속하기` / `Continue on the web` | 브라우저 설치 프롬프트 호출 / 같은 언어 홈 |
| **Linux · ChromeOS (설치 미지원) · 초기 SSR · 기기 미판별 · 인앱/설치됨** | `웹에서 계속하기` / `Continue on the web` | `다른 기기용 앱 보기` / `See apps for other devices` | 같은 언어 홈 / `#platforms` 목록 이동 |

- 하단 전체 플랫폼 카드 격자 버튼 문구도 동사형으로 통일한다:
  - Windows(`About.platformWindowsLink`): `"Microsoft Store"` → **`"Microsoft Store에서 받기"`** / **`"Get it from Microsoft Store"`**
  - Android(`About.platformAndroidLink`): **`"Google Play에서 받기"`** / **`"Get it on Google Play"`**
  - iPhone·iPad(`About.platformIosLink`): **`"App Store에서 받기"`** / **`"Get it on the App Store"`**
  - macOS(`About.platformMacosLink`): **`"Mac App Store에서 받기"`** / **`"Get it on the Mac App Store"`**
  - 웹(`About.platformWebLink`): **`"웹에서 열기"`** / **`"Open on the web"`**

### 2. Web / PWA 라이브 화면 문구 교정표

| 위치 (`ko.json` / `en.json` / 컴포넌트) | 현재 문구 (문제점) | 변경 확정 문구 (KO 해요체 / EN `sentence case`) |
| --- | --- | --- |
| `Account.recoveryCardHelp` ~ `statusRecoveryCardFailed` (`ko.json`) | `보관 카드 저장`, `보관 카드를 만들고 있어요…`, `ottline 보관 카드`, `보관 카드를 저장했어요.` (`DESIGN.md` 용어 위반) | **`복구 카드 저장`**, **`복구 카드를 만들고 있어요…`**, **`ottline 복구 카드`**, **`복구 카드를 저장했어요.`**, **`복구 카드를 저장하지 못했어요. 다시 시도해 주세요.`** (`recoveryCardHelp`도 `복구 카드`로 정정) |
| `Account.recoveryCardFooter`, `resetConfirm`, `deleteAccountConfirm` (`ko.json`) | `~전송되지 않습니다.`, `~삭제됩니다. 계속할까요?` (어미 혼용) | **`이 이미지는 이 기기에서만 만들어지며 서버로 전송되지 않아요.`**, **`이 브라우저에 보관된 기록과 캐시를 비울까요? 서버에 동기화된 기록은 남아요.`**, **`서버에 저장된 기록, 댓글, 문의, 분석 데이터와 연결된 모든 기기를 삭제해요. 되돌릴 수 없어요. 계속할까요?`** |
| `account/page.tsx` · `timeline/page.tsx` 다운로드 파일명 | `watchlog-export-*.csv`, `watchlog-timeline-*.csv`, `ottline-code-card-*.png` (구 브랜드 파일명) | 파일명만 **`ottline-export-*.csv`**, **`ottline-timeline-*.csv`**, **`ottline-recovery-card-*.png`**로 정정 (**CSV 열 이름·숫자형 셀 값 `export.ts`는 현행 유지** · [#263](https://github.com/chawon/ott/issues/263) 분리) |
| `AppFooter.linkAboutModern`, `linkPrivacyModern` (`en.json`) | `"About Service"` (직역·Title Case), `"Privacy Policy"` (Title Case) | **`"About ottline"`**, **`"Privacy policy"`** (`Privacy.title` 본문 제목도 `"Privacy policy"` 권장) |
| `QuickLogCard.shareToPublic` (`en.json`) | `"Also share in Together"` (`LogCard.tsx` 단독 버튼에서 부자연스러움) | **`"Share in Together"`** |
| `QuickLogCard` 오류·빈 상태·보조 라벨 (`ko.json` / `en.json`) | KO `검색 결과가 없습니다.`, `타이틀 정보를 불러오는데 실패했습니다.`, `기록 저장 중 오류가 발생했습니다.` / EN `"New Book"`, `"New Video"`, `"Custom Input"`, `"Open Timeline"`, `"More to Keep"` | KO **`검색 결과가 없어요. 다른 제목으로 찾아보세요.`**, **`작품 정보를 불러오지 못했어요. 잠시 뒤 다시 시도해 주세요.`**, **`기록을 저장하지 못했어요. 잠시 뒤 다시 시도해 주세요.`** / EN **`"New book"`**, **`"New video"`**, **`"Custom input"`**, **`"Open timeline"`**, **`"More to keep"`** |
| `Timeline` (`ko.json` / `en.json` / `timeline/page.tsx`) | KO `내가 본 것들이 시간 순서로 모여요`(책 누락), `timeline/page.tsx` `"Failed to load records"` 영문 하드코딩 / EN `"My Timeline"`, `"{nickname}'s Timeline"`, `"My Usage Report"`, `"Sync Complete"`, `"Everything..."` | KO 부제 **`보고 읽은 기록이 시간 순서로 모여요`**, 조회 오류 **`기록을 불러오지 못했어요. 이 기기에 저장된 기록은 그대로이며, 잠시 뒤 다시 시도해 주세요.`** / EN **`"My timeline"`**, **`"{nickname}'s timeline"`**, **`"My usage report"`**, **`"Synced"`**, 부제 **`"What you watched and read, in chronological order"`**, 오류 **`"Could not load records from the server. Saved records on this device stay safe—try again in a moment."`** |
| `Public` · `DiscussionDetail` · `CommentsPanel` (`ko.json` / `en.json`) | KO `함께 하는 발자취` / EN `"Together Footprints"`, `"Most Comments"`, `"View Title Detail →"`, `"Together Records"`, `"My Comment"`, `"View More"`, `"Leave Opinion"`, `"Mention Title"`, `"Post Comment"` | KO 메타 제목 **`함께 나누는 이야기`** / EN **`"Shared stories"`**, **`"Most comments"`**, **`"Open title details →"`**, **`"Shared thoughts"`**, **`"My comment"`**, **`"Show more"`**, **`"Leave a thought"`**, **`"Mention a title"`**, **`"Post comment"`** |
| `Report` (`ko.json` / `en.json`) | KO `개인 리포트입니다.`, `리포트 데이터가 없습니다.`, `한곳에 모았습니다.`, `후보가 없습니다.`, `모았습니다.`, `장르는 {genre}입니다.`, `풍성해집니다.` / EN `"Failed to load report."`, `"No report data available."` | KO **`{persona} 시선으로 돌아보는 내 리포트예요.`**, **`아직 집계할 기록이 없어요. 첫 기록을 남기면 리포트가 채워져요.`**, **`서버에 동기화된 기록으로 정리한 리포트예요.`**, **`이 기기에 저장된 기록으로 먼저 정리한 리포트예요.`**, **`한곳에 모았어요.`**, **`지금 이어볼 시리즈가 없어요.`**, **`한 장에 모았어요.`**, **`이번 달 가장 많이 남긴 장르는 {genre}예요. 총 {count}번 기록했어요.`**, **`풍성해져요.`** / EN **`"Could not load your report. Check your connection and try again."`**, **`"No records for a report yet. Leave your first record to start building it."`** |
| `Offline` (`ko.json` / `en.json`) 및 `public/offline/{ko,en,account-en}.html` | `ko.json` `오프라인 상태입니다` / `자동으로 다시 연결됩니다.` vs `en.html` `"You are offline"` 불일치 | `#233` 오프라인 `내 공간` 추천 질문 복사 링크(`<a href="/account">내 공간</a>` / `<a href="/en/account">My space</a>`)는 `public/offline/{ko,en}.html`에서 그대로 유지하고(`test-ai-timeline-copy.mjs` 회귀 보존), `Offline.title`·`en.html`·`account-en.html` 상태 문구를 KO **`지금은 오프라인이에요`** / EN **`"You’re offline right now"`**로 통일한다. `Offline.description`은 KO **`인터넷 연결을 확인한 뒤 다시 열어 주세요. 오프라인에서도 내 공간에서 이 기기의 기록으로 추천 질문을 복사할 수 있어요.`** / EN **`"Check your internet connection, then try again. While offline, you can still open My space to copy a recommendation prompt from this device’s records."`**로 정합화 |
| `PwaInstall` (`browser-pwa` Linux·ChromeOS 전용 분기) | `홈 화면에 추가` / `설치하면 홈 화면에서 바로 열 수 있어요.` / `"Add to Home Screen"` | KO **`웹 앱으로 설치`** / **`설치하면 데스크톱에서 앱처럼 바로 열 수 있어요.`** · EN **`"Install web app"`** / **`"Install to open ottline like an app on your desktop."`** *(12월 19일 `#261` `ece9f67` 반영 완료)* |
| `apps/web/lib/guides.ts` (`ott-watch-log`, `movie-series-log`) | `"‘함께’ 화면에 공개되고"`, `"‘함께’ 화면에 공개돼요"` (`pref_mw7fslb1_463fe81f` 보정 누락) | **`"‘함께’에 공개되고"`**, **`"‘함께’에 공개돼요"`** |

### 3. 네이티브 4종 및 브라우저 확장 1차 문구 교정표

| 플랫폼 및 파일 | 현재 문구 (문제점) | 변경 확정 문구 |
| --- | --- | --- |
| **Android** (`MySpaceScreen.kt`, `HomeScreen.kt`, `CardExporter.kt`, `QuickRecordDialog.kt`, `TogetherScreen.kt`, `SubScreens.kt`, `res/values/strings.xml`) | `MySpaceScreen.kt` 상단 `나만의 수첩 설정` / `PERSONAL NOTEBOOK`(`h1` `내 공간`과 용어 충돌); `보관 카드 이미지로 저장`·`보관 카드를 갤러리에 저장했어요.`·`보관 카드 저장하러 가기`·`연결 코드 개인 보관 카드`; `함께 화면에도 나누기` / `Also share in Together`·`함께 화면을 불러오지 못했어요`; 리캡 카드·위젯 설명 `~모았습니다`/`~위젯입니다` | 표준 용어 **`내 공간`** / **`My space`** 단일 기준 적용(`나만의 수첩 설정` 제거, 상단 구분 라벨 유지 시에도 **`내 공간`** / **`MY SPACE`** 또는 Web과 같은 보조 설명 `내 프로필과 기록, 기기 연결을 한곳에서 살펴봐요.` 사용 — `나의 공간` 미사용); 전 구간 **`복구 카드`**(`복구 카드 이미지로 저장`, `복구 카드를 갤러리에 저장했어요.`, `복구 카드 저장하러 가기`, `개인 복구 카드`); 공유 **`함께 나누기`** / **`Share in Together`**, 오류 **`함께 나눈 이야기를 불러오지 못했어요. 연결을 확인하고 다시 시도해 주세요.`**; 리캡·위젯 설명 해요체 통일 *(12월 15일 `2.0.10` / 12월 16일 `2.0.11` 공개판 반영 완료 · [#265](https://github.com/chawon/ott/issues/265))* |
| **Apple 공용·iOS·iPadOS·macOS** (`OttlineStrings.swift`, `MySpaceScreen.swift`, `SubScreens.swift`, `CardExporter.swift`, `InfoPlist.strings`, `MacMySpaceAndDialogs.swift`, `MacSecondaryPages.swift`, `OttlineMacApp.swift`) | `reactionLabel`이 책에도 `나도 봤어요` / EN `Done`·`Save`, KO `저장할래요`; `나의 공간` 표기 및 영문 `"My Space"` 대문자 혼용; `기기 연결 · 복구 코드`; `보관 카드 저장`·`보관 카드 PNG 저장…`·`기록 연결 보관 카드`/`Record Connection Card`; 카드 안내 `"Go to My Space → Link with code"`; iOS FAQ `‘낙장불입’ 원칙` 및 합쇼체 | `reactionLabel`에서 `titleType == .book`일 때 **`나도 읽었어요`** / **`Read it too`**, 영상 **`나도 봤어요`** / **`Watched it too`**, 저장 **`저장해둘래요`** / **`Save for later`**; 영역명 **`내 공간`** / **`My space`** 통일(`나의 공간`·`My Space` 제거); 섹션 제목 **`기기 연결 · 기록 연결 코드`**; 전 구간 **`복구 카드`** / **`ottline recovery card`**; 카드 안내 **`내 공간에서 기록 연결 코드를 입력해 주세요`** / **`Open My space and enter this record connection code`**; FAQ `낙장불입` 제거 및 해요체 통일 *(12월 15일 `2.0.4` 공개판 반영 완료 · [#266](https://github.com/chawon/ott/issues/266))* |
| **Windows** (`MainWindow.xaml.cs`, `MainViewModel.cs`, `OttlineStrings.cs`) | ① `MainWindow.xaml.cs`(10곳)·`MainViewModel.cs`(6곳) 토스트가 한국어 `~습니다` 하드코딩(영어 모드 미번역 + 코드 복사 시 코드 원문 화면 출력), ② `보관 카드 저장` 및 `#252` `SingleDeviceHintTitle`(`보관 카드를 남겨두세요`), `나의 공간` eyebrow, `함께 하는 발자취`/`Shared Footprints`, 타임라인 부제 독서 누락, `Share to Together`, ③ `About Service`, `Privacy Policy`, `My Usage Report`, `Total Records`, `View All →`, `My Record`, `+ Quick Record`, `My Timeline` 등 영문 Title Case 및 위젯·스포일러 합쇼체 | ① 16개 토스트 전량 `OttlineStrings` 한·영(해요체 / `sentence case`) 이전 및 연결 코드 복사 토스트를 **`연결 코드를 복사했어요.`** / **`Copied connection code.`**로 변경(원문 미출력), ② **`복구 카드 저장`** 및 **`새 PC나 다른 기기에서도 이어볼 수 있도록 복구 카드를 남겨두세요`**, 영역명 **`내 공간`**, **`함께 나누는 이야기`** / **`Shared stories`**, 타임라인 부제 영상·책 병기, **`Share in Together`**, ③ 영문 **`About ottline`**, **`Privacy policy`**, **`My usage report`**, **`Total records`**, **`View all →`**, **`My record`**, **`+ Quick record`**, **`My timeline`** 등 `sentence case` 및 한국어 해요체 일괄 반영 *([#267](https://github.com/chawon/ott/issues/267) `2.0.6.0` 반영 완료 · 잔여 바인딩은 아래 4-2절 추적)* |
| **브라우저 확장** (`apps/browser-extension/_locales/ko/messages.json`, `en/messages.json`) | KO `~바로 연결합니다.`(합쇼체), `QuickLog에 미리 채워드려요.`(내부 용어) / EN `ottline QuickLog`, `Send this title to your log`, `save the log yourself` | KO 설명 **`OTT 작품 페이지의 제목을 읽어 ottline 기록 창으로 바로 이어드려요.`**, 팝업 **`지원하는 스트리밍 작품 페이지에서 제목을 읽어 기록 창에 미리 채워드려요.`** / EN **`ottline record window`**, **`Send this title to your timeline`**, **`save the record yourself`** |

### 4. 12월 19일 2차 전수 감사 기록 및 12월 24일 공개판 대조 현황

12월 중순 신규 기능 출시(이야기 티켓 `#249`, 느낌·CSV `#263`, 재설치 자동 복구 `#236`~`#238`, 홈 ‘함께’ 숨김·‘아껴둔 이야기’ `#304`·`#305`, 첫 기록 책 탭 표지 레일 `#256`, 인기 시리즈 최신 시즌 `#312`, 기기별 소개 및 ChatGPT용 ottline `#261`·`#244`) 직후인 **12월 19일(`main` [`f970a0a`](https://github.com/chawon/ott/commit/f970a0a))에 발견한 감사 기록**과, **12월 24일 최신 공개판(`main` [`89d2209`](https://github.com/chawon/ott/commit/89d220940628889f2832f5bda482faf7f69665dc) — Web `62d07da`, Android `2.0.12`, iPhone·iPad·Mac `2.0.5`, Windows `2.0.7.0`, 확장 `0.1.0`)에서 실제 소스로 재확인한 반영·잔여 상태**를 분리해 기록한다.

#### 4-1. Web/PWA ([`#264`](https://github.com/chawon/ott/issues/264) · [`#339`](https://github.com/chawon/ott/issues/339) 운영 반영 완료) 및 브라우저 확장(미반영)

| 위치 (`apps/web/` · `apps/browser-extension/`) | 12월 19일 감사 당시 발견 현상 (`f970a0a`) | 확정 교정 기준 및 **12월 24일 공개판 확인 결과** |
| --- | --- | --- |
| [`og/share-card/route.tsx`](../../apps/web/app/[locale]/og/share-card/route.tsx) (`/about` 공유 카드 샘플) | `"듄: 파트 두"`(제목 오타) + `ratingBestVideo`(`"최고!"` / `"Amazing!"` 구형 v1 느낌 노출) | **반영 완료 (`12/21 Web 62d07da`)** · `"듄: 파트 투"` 및 v2 3단계 느낌(`인생책`/`Life-changing`, `최고예요`/`Excellent`) 일치 |
| [`account/page.tsx`](../../apps/web/app/[locale]/account/page.tsx) · [`ProfileEditor.tsx`](../../apps/web/components/ProfileEditor.tsx) | TSX 인라인에 `"나의 공간"`, `"나의 프로필"`, `"보관 카드로 저장해 주세요."`, `"보관한 보관 카드에서"`, `"함께 화면에는 공개되지 않아요."` 잔존 | **반영 완료 (`12/21 Web 62d07da`)** · `"내 공간"`, `"내 프로필"`, `"복구 카드"`, `"‘함께’에는 공개되지 않아요."` 및 다운로드 파일명(`ottline-*.csv`, `ottline-recovery-card-*.png`) 반영 |
| [`guide/[slug]/page.tsx`](../../apps/web/app/[locale]/guide/[slug]/page.tsx) · [`guides.ts`](../../apps/web/lib/guides.ts) | 상세 상단 뒤로가기 버튼 28자 SEO `<title>` 노출, `book-log` `#256` 표지 레일 미반영, `복구 카드` 미언급 및 `"히스토리"` 외래어 잔존 | **반영 완료 (`12/21 Web 62d07da`)** · 뒤로가기 `기록 가이드` / `Recording guides`, `book-log` 표지 레일 진입, `복구 카드`(`recovery card`) 병기, `"지난 기록"` 반영 |
| [`faq/page.tsx`](../../apps/web/app/[locale]/faq/page.tsx) · `FAQ.*` (`ko.json` / `en.json`) · [`llms.txt`](../../apps/web/public/llms.txt) · [`sitemap.ts`](../../apps/web/app/sitemap.ts) | 답변 `text-neutral-700` 다크 모드 가독성 불량, EN Title Case·직역, `복구 카드`·재설치 복구·상세 수정 정정·CSV `느낌` 누락 및 AI `1.1.0` 안내 미반영 | **반영 완료 (`12/21 Web 62d07da` · `#264`+`#339`)** · `text-muted-foreground`(명암비 4.5:1+), 한·영 FAQ 1~8번(7번 공유 카드 기기 저장·외부 전송 구분, 8번 내 공간 질문 복사 항목 선택 vs 승인 화면 선택 동의 구분) 및 FAQPage JSON-LD·사이트맵 21개 URL·`llms.txt` 12개 링크 반영 |
| `Offline` (`ko.json` / `en.json`) 및 [`public/offline/{ko,en,account-en}.html`](../../apps/web/public/offline/ko.html) | 콜드 오프라인 상태 문구 불일치 | **반영 완료 (`12/21 Web 62d07da`)** · `지금은 오프라인이에요` / `You’re offline right now` 통일 및 **`#233` 오프라인 `내 공간`/`My space` 추천 질문 복사 링크 보존** 확인 |
| `CommentsPanel.loginRequired` · `About.tip1`·`platformWindowsDesc` · [`story-ticket/copy.ts`](../../apps/web/lib/story-ticket/copy.ts) | `"계정 연결이 필요해요"` 사실 오류, 1번 팁 중복·Windows 책 누락, 티켓 영상 전용 표현·`"오티티라인"`·`"Reaction"`/`"Log as..."` | **반영 완료 (`12/21 Web 62d07da`)** · 세션 준비 실패 안내, 이야기 티켓 팁·Windows 영상/책 병기, 티켓 한·영 매체 대칭 및 `ottline`·`Feeling`·`Keep as read/watched` 반영 |
| [`ai/approvalCopy.ts`](../../apps/web/lib/ai/approvalCopy.ts) · [`ai/copy.ts`](../../apps/web/lib/ai/copy.ts) · [`chatgpt/copy.ts`](../../apps/web/lib/chatgpt/copy.ts) · [`app/chatgpt/page.tsx`](../../apps/web/app/chatgpt/page.tsx) | 승인 화면 영문 `"ratings"`/`"reaction(s)"` 혼용, 한국어 `"기록이 ${count}편"`·`"책 한 편"` 단위 오용, `/chatgpt` 영문 제목 고정·`/ko/account` 경로 | **반영 완료 (`12/21 Web 62d07da`)** · 영문 `feeling(s)` 통일, 한국어 수량 단위 `건`/`하나`, `/chatgpt` `ChatGPT용 ottline` 및 정규 로케일 경로 반영 |
| `FirstLogActivation` · `AndroidWatchReminderCard` · `PwaInstall.playTitle` · 기타 어미/대소문자/네트워크 오류 폴백 | `"opens the (regular) logging flow"`, 합쇼체 잔존, 영문 프리셋 Title Case, 네트워크 오류 시 `"Failed to fetch"` 원문 노출 | **반영 완료 (`12/21 Web 62d07da`)** · `record window` 일상어 교체, 해요체·`sentence case` 통일, 현지화 오류 폴백 적용 |
| **브라우저 확장** ([`ko/messages.json`](../../apps/browser-extension/_locales/ko/messages.json), [`en/messages.json`](../../apps/browser-extension/_locales/en/messages.json), [`popup.html`](../../apps/browser-extension/popup.html), Web [`seo.ts:142`](../../apps/web/lib/seo.ts)) | KO 합쇼체·`QuickLog` 내부 용어, EN `"ottline - Streaming Log Helper"`, `"Log with ottline"`, `popup.html` 대문자 `OTTLINE` | **미반영 · 차기 확장 업데이트 대기 (`12/24` 확인)** · Web `seo.ts:109` 설명문(`"Start video and book records without sign-up"`)은 `62d07da`에서 반영됐으며, `seo.ts:142` 확장 이름(`"ottline - Streaming Log Helper"`)은 현행 공개 확장(`0.1.0`) 이름과 일치하도록 유지하고 확장 패키지 갱신(`ottline - Streaming record helper`, `Record with ottline`, 소문자 `ottline`) 시 함께 맞춘다 |

#### 4-2. 네이티브 4종 기존 화면 잔여 보완표 (`12/24` 공개판 `Android 2.0.12` · `Apple 2.0.5` · `Windows 2.0.7.0` 기준 미반영)

12월 22~24일 한·미 스토어에 공개된 `Android 2.0.12`, `iPhone·iPad·macOS 2.0.5`, `Windows 2.0.7.0`은 월간 달력·회상 카드 전용 릴리스로 진행되어, 12월 19일 2차 감사에서 확인한 아래 기존 화면 문구와 Android 가로 상세 댓글 버튼 점검([#265](https://github.com/chawon/ott/issues/265#issuecomment-7906020683))은 현행 공개판(`89d2209`)에 아직 반영되지 않았다. 각 플랫폼의 차기 스토어 릴리스에 묶어 반영한다.

| 플랫폼 및 파일 (`89d2209` 공개판 확인) | 현행 공개판 잔존 문구 / 현상 | 차기 릴리스 확정 교정 기준 (상태) |
| --- | --- | --- |
| **iOS · macOS · Windows 공통 소개 `토스 인앱` 교체** ([`SubScreens.swift:2151`](../../apps/ios-native/Sources/OttlineApp/UI/Screens/SubScreens.swift), [`MacSecondaryPages.swift:948-978`](../../apps/macos-native/Sources/OttlineMacApp/UI/MacSecondaryPages.swift), [`InfoPagesContent.cs:451-514`](../../apps/windows-native/src/Ottline.Core/Domain/InfoPagesContent.cs)) | Web `#261`에서 교체된 `토스 인앱` / `토스 미니앱` / `Toss in-app` 카드와 소개 문구가 `Apple 2.0.5` · `Windows 2.0.7.0` 안에 그대로 남아 있음 | **미반영 (차기 릴리스)** · 토스 항목을 제거하고 운영 Web과 동일한 **`ChatGPT용 ottline`** / **`ottline for ChatGPT`** 안내(승인 화면 `기록 연결 코드` 입력, 읽기 전용, 메모·장소·상황 선택 동의)로 통일 |
| **4대 네이티브 공통 스플래시 · 재설치 복구 FAQ · 영문 정책 링크** (`OttlineCommonComponents.kt:399`, `OttlineCommonComponents.swift:165`, `MainViewModel.cs:670`, 각 앱 FAQ/내 공간) | 스플래시 `"그날의 온기를 다시 꺼내봅니다."` 합쇼체 잔존, FAQ/분실 안내에 같은 기기 재설치 자동 복구(`#236`~`#238`) 미반영, Android·iOS 영어 모드에서 한국어 `/privacy`·`/` 호출 | **미반영 (차기 릴리스)** · 스플래시 **`"지나간 장면과 문장,\n그날의 온기를 다시 꺼내 봐요."`**, 같은 기기 자동 복구와 새 기기·타 OS용 **`복구 카드`** 구분 안내, `locale == "en"` 시 `/en/privacy`·`/en` 연결 |
| **Android (`2.0.12` 공개판 기준 잔여)** ([`SubScreens.kt`](../../apps/android-native/app/src/main/java/app/ottline/ui/screens/SubScreens.kt), [`MySpaceScreen.kt`](../../apps/android-native/app/src/main/java/app/ottline/ui/screens/MySpaceScreen.kt), `HomeScreen.kt`, `OttlineStrings.kt`, 작품 상세 가로 댓글 영역) | 가이드 `"하나만 누르면 즉시 이 기기에 저장돼요"`(초안 후 `기록 남기기` 저장 계약과 불일치·책 누락), 페어링/프로필 원문 오류 노출, 리캡·KDC 영문 Title Case 및 휴대폰 가로(`~891×411dp`) 작품 상세 오른쪽 댓글 ‘남기기’ 줄바꿈([#265](https://github.com/chawon/ott/issues/265#issuecomment-7906020683)) | **미반영 (차기 릴리스 · `#265` 추적)** · 상태 선택 후 **`‘기록 남기기’` / `‘Keep this record’`** 저장 안내 및 영상·책 병기, 친화 오류+다음 행동 매핑, `sentence case`, 가로 화면·큰 글씨 댓글 버튼 줄바꿈·터치 영역 점검 |
| **Apple 공통 · iPhone · iPad (`2.0.5` 공개판 기준 잔여)** ([`RecoveryPromptSheet.swift`](../../apps/apple-core/Sources/OttlineCore/UI/Components/RecoveryPromptSheet.swift), [`SubScreens.swift`](../../apps/ios-native/Sources/OttlineApp/UI/Screens/SubScreens.swift), `OttlineNativeFeatures.swift`, `QuickLogWidget.swift`, `TogetherScreen.swift`) | 공용 복구 배너 `"다른 OS나 새 PC에서도"`, iOS 가이드 `기록 남기기` 누락·구 섹션명·요약 3카드 합쇼체·FAQ CSV 문답 누락, 단축어·위젯 한국어 고정, `함께` 상단 `"같이 보는 이야기"` 및 알림 `"OTT Recap"` | **미반영 (차기 릴리스 · `#266` 추적)** · 복구 배너 기기 중립 문구, 가이드 실제 섹션명·`‘기록 남기기’` 명시·해요체·CSV FAQ 추가, App Intents·위젯 `en` 현지화, **`함께 나누는 이야기` / `"Shared stories"`** |
| **macOS (`2.0.5` 공개판 기준 잔여)** ([`MacSecondaryPages.swift`](../../apps/macos-native/Sources/OttlineMacApp/UI/MacSecondaryPages.swift), `QuickLogMacWidget.swift`, `MacMySpaceAndDialogs.swift`) | `"macOS 앱 연결은 Mac App Store 출시 후 지원해요."` 구형 안내 및 가이드 `‘함께’ 화면` 잔존, 구형 소개 제목·스토어 버튼, 위젯 한국어 고정, `"My Bookshelf"` Title Case | **미반영 (차기 릴리스 · `#266` 추적)** · 출시 전 문구 삭제, `‘함께’ 화면` → **`‘함께’`**, 소개 섹션 제목·동사형 스토어 버튼·`ChatGPT용 ottline` 통일, 위젯 영문 현지화 및 `"My bookshelf"` 적용 |
| **Windows (`2.0.7.0` 공개판 기준 잔여)** ([`MainViewModel.cs`](../../apps/windows-native/src/Ottline.App/ViewModels/MainViewModel.cs), [`MainWindow.xaml:474`](../../apps/windows-native/src/Ottline.App/MainWindow.xaml), `DomainModels.cs`, `OttlineRepository.cs`) | 영어 모드 시청 알림 배너 한국어 노출, 기본 닉네임 `"나의 기록실"` 영문 화면·PNG 노출, 타임라인 제목 `"My Timeline"`, 한국어 모드 XAML `"WINDOWS DESKTOP OTT WATCH DETECTED"` 등 영문 고정, 위젯 도서 `"이어보는 작품"` | **미반영 (차기 릴리스 · [#359](https://github.com/chawon/ott/issues/359) 배정)** · 시청 배너·기본 프로필·Netflix 가져오기 한·영 분기(`내 기록실` / `My timeline`), **`"My timeline"`**, XAML 2곳 `OttlineStrings` 바인딩, 위젯 매체 대칭 |

#### 4-3. 12월 24일 5대 플랫폼 월간 달력·회상 카드 공개판 한·영 명칭·상세 복귀 대조 결과 ([`#158` 기준표](https://github.com/chawon/ott/issues/158#issuecomment-7903188748) · [본부 요청](https://github.com/chawon/ott/issues/158#issuecomment-8018249783))

12월 21~24일 공개된 5대 플랫폼(`Web 62d07da`, `Android 2.0.12`, `iPhone·iPad 2.0.5`, `macOS 2.0.5`, `Windows 2.0.7.0`)의 달력·회상 소스를 확정 기준표와 대조한 결과는 아래와 같다.

| 점검 항목 | 확정 기준 (`KO` / `EN`) | 5대 공개판 대조 결과 (`89d2209`) |
| --- | --- | --- |
| 보기 전환 · 위시리스트 토글 | `타임라인 보기` (`목록` / `달력`) · `아껴둔 이야기 포함`<br>`Timeline view` (`List` / `Calendar`) · `Include saved for later` | **5대 플랫폼 전량 일치 반영 완료** (`wishlist` 내부 용어 노출 `0건`) |
| 상태 안내 · 빈 달 · 날짜 건수 | 오프라인·부분 확인·오류·미연결·확정 빈 달(`이달에 남겨둔 기록이 아직 없어요.`) 분리 · `{date}, 기록 {count}건` / `{date}, 1 record \| {count} records` | **5대 플랫폼 전량 일치 반영 완료** *(Apple `2.0.5`는 미연결 로컬 전용 기기의 빈 날짜 선택 시 로컬 확정에 맞춰 `emptyDay`를 표시하며 허용 범위)* |
| 회상 카드 제목 · 3구간 시점 · 닫기 | `다시 꺼내 보는 기억` (`1년 전 이맘때` · `반년 전 이맘때` · `한 달 전 이맘때`) · `회상 카드 닫기`<br>`A memory from your timeline` (`Around a year ago` · `Around six months ago` · `Around a month ago`) · `Dismiss memory card` | **5대 플랫폼 전량 일치 반영 완료** (홈·상세의 `그날의 온기` / `The moment`와 역할 분리 유지) |
| 달력·회상 → 작품 상세 복귀 라벨 | 달력·회상 진입 시 `달력으로 돌아가기` / `Back to calendar` (목록 진입과 구분) | **전 플랫폼 반영 완료 (플랫폼 아이콘 관례 차이 허용)** · Web·Android·iPhone·iPad·macOS는 화살표 아이콘 + `달력으로 돌아가기` / `Back to calendar`, Windows WPF(`2.0.7.0`)는 기존 상세 뒤로가기(`← 타임라인`)와 일관되게 텍스트 화살표 접두어 `← 달력으로 돌아가기` / `← Back to calendar` 사용(행 열기 보조 접근성 이름 `기록 펼치기` / `Open record` 포함) |

---

## 플랫폼별 반영

| 대상 | 변경과 소스 경로 | 검증 조건 | 12월 24일 공개 상태와 근거 (`89d2209`) |
| --- | --- | --- | --- |
| API | 변경 없음 (`apps/api`) | 기존 CI 유지 | 해당 없음 (표시 문자열만 변경) |
| Web/PWA | **운영 반영 완료 (`#261` · `#244` · `#264` · `#339`)**: [`about/page.tsx`](../../apps/web/app/[locale]/about/page.tsx), [`ai/connect/page.tsx`](../../apps/web/app/[locale]/ai/connect/page.tsx), [`llms.txt`](../../apps/web/public/llms.txt), [`sitemap.ts`](../../apps/web/app/sitemap.ts), [`ko.json`](../../apps/web/messages/ko.json), [`en.json`](../../apps/web/messages/en.json), [`public/offline/{ko,en,account-en}.html`](../../apps/web/public/offline/ko.html)(`#233` `내 공간` 링크 보존), [`og/share-card/route.tsx`](../../apps/web/app/[locale]/og/share-card/route.tsx), [`account/page.tsx`](../../apps/web/app/[locale]/account/page.tsx), [`ProfileEditor.tsx`](../../apps/web/components/ProfileEditor.tsx), [`guide/[slug]/page.tsx`](../../apps/web/app/[locale]/guide/[slug]/page.tsx), [`guides.ts`](../../apps/web/lib/guides.ts), [`faq/page.tsx`](../../apps/web/app/[locale]/faq/page.tsx), [`story-ticket/copy.ts`](../../apps/web/lib/story-ticket/copy.ts), [`ai/approvalCopy.ts`](../../apps/web/lib/ai/approvalCopy.ts), [`ai/copy.ts`](../../apps/web/lib/ai/copy.ts), [`chatgpt/copy.ts`](../../apps/web/lib/chatgpt/copy.ts), [`app/chatgpt/page.tsx`](../../apps/web/app/chatgpt/page.tsx), [`MonthlyCalendar.tsx`](../../apps/web/components/timeline-v2/MonthlyCalendar.tsx), [`timeline/page.tsx`](../../apps/web/app/[locale]/timeline/page.tsx) *(10열 CSV `export.ts`·`CSV.*` 보존)* | `Verify Web`, KO/EN·라이트/다크 `/about`·`/account`·`/faq`(문답 8개·JSON-LD)·`/guide/*`·티켓·AI 승인·타임라인 달력·오프라인 화면 확인 | **운영 공개 완료 (`ece9f67` · `41e8129` · `62d07da`, `#261`·`#264`·`#339` 종결)** · 추가 Web 재배포 불필요(`seo.ts:142` 확장 이름만 [#268](https://github.com/chawon/ott/issues/268) 갱신 시 동기화) |
| Android | **반영 완료 (`2.0.10`~`2.0.12`)**: 1차 `내 공간`·`복구 카드`·`함께 나누기`([#265](https://github.com/chawon/ott/issues/265)) 및 `2.0.12` 월간 달력·회상 한·영 문구([#345](https://github.com/chawon/ott/issues/345))<br>**미반영 잔여 (차기 릴리스)**: 4-2절 [`SubScreens.kt`](../../apps/android-native/app/src/main/java/app/ottline/ui/screens/SubScreens.kt)·[`MySpaceScreen.kt`](../../apps/android-native/app/src/main/java/app/ottline/ui/screens/MySpaceScreen.kt)·스플래시·`sentence case` 및 가로 화면 상세 댓글 ‘남기기’ 줄바꿈([#265](https://github.com/chawon/ott/issues/265#issuecomment-7906020683)) | `./gradlew testDebugUnitTest assembleDebug` 통과, KO/EN 가이드·내 공간 오류·스플래시·가로 상세 댓글 버튼 및 Play 정식판 업그레이드 실기기 확인 | 1차 및 달력 문구 `2.0.12` Play 공개 확인 · 4-2절 2차 보완 및 `#265` 실기기 점검 대기 |
| iPhone | **반영 완료 (`2.0.4`~`2.0.5`)**: 1차 책 반응 `나도 읽었어요`·`내 공간`·`복구 카드`([#266](https://github.com/chawon/ott/issues/266)) 및 `2.0.5` 월간 달력·회상 한·영 문구([#346](https://github.com/chawon/ott/issues/346))<br>**미반영 잔여 (차기 릴리스)**: 4-2절 [`SubScreens.swift`](../../apps/ios-native/Sources/OttlineApp/UI/Screens/SubScreens.swift)(`ChatGPT용 ottline` 교체·가이드·요약 3카드·FAQ·`/en` 링크), [`RecoveryPromptSheet.swift`](../../apps/apple-core/Sources/OttlineCore/UI/Components/RecoveryPromptSheet.swift), 스플래시, 위젯·단축어 `en` 현지화, `TogetherScreen.swift` | Apple 단위·UI 테스트 통과, KO/EN 소개·가이드·FAQ·위젯·단축어 액션명 일치 및 정식 설치판 실기기 확인 | 1차 및 달력 문구 `2.0.5` App Store 공개 확인 ([#266](https://github.com/chawon/ott/issues/266) · [#346](https://github.com/chawon/ott/issues/346)) · 4-2절 2차 보완 차기 릴리스 대기 |
| iPad | iPhone과 동일 공용 소스(`apps/apple-core`, `apps/ios-native`) | iPad 한·영 소개·가이드·위젯·2단 `함께` 제목 확인 | iPhone `2.0.5`와 동일 (1차·달력 반영 완료, 4-2절 차기 릴리스 대기) |
| Windows | **반영 완료 (`2.0.6.0`~`2.0.7.0`)**: 1차 16개 한·영 토스트·`복구 카드`·`내 공간`([#267](https://github.com/chawon/ott/issues/267) 종결, `2.0.6.0` ARM64 정식판 인수) 및 `2.0.7.0` 월간 달력·회상 한·영 문구([#347](https://github.com/chawon/ott/issues/347) 종결)<br>**미반영 잔여 (차기 릴리스 · [#359](https://github.com/chawon/ott/issues/359))**: 4-2절 [`InfoPagesContent.cs`](../../apps/windows-native/src/Ottline.Core/Domain/InfoPagesContent.cs)(`ChatGPT용 ottline` 교체·자동 복구 FAQ), [`MainViewModel.cs`](../../apps/windows-native/src/Ottline.App/ViewModels/MainViewModel.cs)(시청 배너 영문·`"My timeline"`·스플래시·위젯), [`MainWindow.xaml`](../../apps/windows-native/src/Ottline.App/MainWindow.xaml)(XAML 영문 2곳), `"나의 기록실"` 영문 노출 차단 | `dotnet test` 통과, `en` 모드 시청 배너·`My space` 기본 프로필·PNG 한국어 `0건` 및 `ko` 모드 XAML 영문 하드코딩 `0건` 확인 | 1차(`2.0.6.0` `#267` 종결) 및 달력 문구(`2.0.7.0` `#347` 종결) Store 공개·ARM64 정식판 확인 완료 · 4-2절 2차 보완 [#359](https://github.com/chawon/ott/issues/359) 대기 |
| macOS | **반영 완료 (`2.0.4`~`2.0.5`)**: 1차 책 반응·`내 공간`·`복구 카드`([#266](https://github.com/chawon/ott/issues/266)) 및 `2.0.5` 월간 달력·회상 한·영 문구([#346](https://github.com/chawon/ott/issues/346))<br>**미반영 잔여 (차기 릴리스)**: 4-2절 [`MacSecondaryPages.swift`](../../apps/macos-native/Sources/OttlineMacApp/UI/MacSecondaryPages.swift)(`ChatGPT용 ottline` 교체·출시 전 안내 삭제·`‘함께’ 화면` 제거·동사형 스토어 버튼), `QuickLogMacWidget.swift`(`en` 현지화), 스플래시, `"My Bookshelf"` `sentence case` | macOS 빌드·XCTest 통과, KO/EN 소개(`토스`·출시 전 문구 `0건`)·가이드(`‘함께’ 화면` `0건`)·위젯 및 정식 설치판 업데이트 확인 | 1차 및 달력 문구 `2.0.5` Mac App Store 한·미 공개 확인(`12/24`, [#346](https://github.com/chawon/ott/issues/346)) · 4-2절 2차 보완 차기 릴리스 대기 |
| 확장 프로그램 (Chrome·Edge·Whale) | [`ko/messages.json`](../../apps/browser-extension/_locales/ko/messages.json), [`en/messages.json`](../../apps/browser-extension/_locales/en/messages.json), [`popup.html`](../../apps/browser-extension/popup.html), `extension.test.mjs` (+ Web [`seo.ts:142`](../../apps/web/lib/seo.ts)) | 확장 테스트 통과 및 KO/EN 팝업·스토어 메타에서 `QuickLog`·`Log Helper`·대문자 `OTTLINE` 미노출 확인 | **미반영** (공개 `0.1.0` / 소스 `0.1.1`) · [#268](https://github.com/chawon/ott/issues/268) 패키지 갱신 시 함께 반영 ([#259](https://github.com/chawon/ott/issues/259)) |
| 토스 인앱 | 별도 출시 브랜치 번들 (공개 소개 페이지에서는 `#261`로 노출 제외, WebView 배너 억제 감지만 유지) | 별도 번들 갱신 시에만 표준 용어 확인 | 현행 별도 유지 ([채널 전략](v2-channel-strategy.md)) |
| ChatGPT용 ottline | `1.0.3`(`12/19 15:43 KST`)·`1.1.0`(`12/19 22:27 KST`, `41e8129`, [#244](https://github.com/chawon/ott/issues/244) 종결) 공식 게시에 이어, `12/21` Web `62d07da`([#264](https://github.com/chawon/ott/issues/264)·[#339](https://github.com/chawon/ott/issues/339))로 영문 `feeling(s)` 통일·수량 단위 `건`·`/chatgpt` 한국어 제목/경로·FAQ 8번까지 반영 완료 | 기존 OAuth/MCP 프로토콜 무변경 및 공개 `/chatgpt`·`/ai/connect`·`/faq` 한·영 일치 확인 | **운영 공개 완료 (`41e8129` · `62d07da`)** |

---

## 기획팀 상시 문구·콘텐츠 관리 규약 (Ongoing Copy Governance)

제품 오너가 어색한 문구나 오래된 안내를 먼저 발견하지 않도록, 제품 기획 담당은 아래 두 단계를 상시 의무로 수행한다.

1. **신규 기획·변경안 단계 사전 확정**
   - 새로운 화면·기능·외부 안내를 제안할 때 변경안 본문에 **한국어(해요체) / 영어(`sentence case`) 확정 문구표**(주 행동 버튼, 빈 상태, 불러오는 중, 오류+다음 행동, 완료 토스트, 메타 설명)를 반드시 포함한다.
   - 영상과 책을 함께 다루는 기능은 두 매체의 동사·상태·느낌(`봤어요`/`읽었어요`, `볼만해요`/`무난해요`, `나도 봤어요`/`나도 읽었어요`)이 모두 대칭으로 정의되었는지 확인하고, 아직 운영에 배포되지 않은 후보 기능은 공개 안내·도움말에 미리 적지 않는다.
2. **월간 및 스토어 릴리스 전 6대 전수 대조 점검**
   - ① 표준 용어 8종 위반(`보관 카드`, `나의 공간`, `복구 코드`, `함께 화면`, `발자취`, `QuickLog`, `My Space` 등) 검색 `0건`
   - ② 한국어 UI 내 합쇼체(`~습니다`, `~입니다`) 및 반말 혼입 여부(법적 고지 제외)
   - ③ 영어 UI 제목·버튼의 불필요한 Title Case 및 직역(`About Service`, `Leave Opinion`류) 여부
   - ④ 언어 전환(`ko` ↔ `en`) 시 반대 언어 하드코딩 문자열(토스트·폴백 오류) 노출 `0건`
   - ⑤ 오류·오프라인 안내가 실제 배포된 화면에서 가능한 행동만 정직하게 안내하는지 여부
   - ⑥ 공개 안내 표면(`/about`, `/faq`, `/guide`, `llms.txt`, 스토어 설명)이 현재 출시된 플랫폼·동작과 일치하는지 대조

---

## 출시와 복구

### 12월 21일 Web 운영 확인

[Web #264](https://github.com/chawon/ott/issues/264) · [AI 연결 안내 #339](https://github.com/chawon/ott/issues/339) · [PR #349](https://github.com/chawon/ott/pull/349) · [병합 커밋 `62d07da`](https://github.com/chawon/ott/commit/62d07da5b078b78592fd36395163ffad6833f9b6) · [main 검사](https://github.com/chawon/ott/actions/runs/50752567190) · [Web 배포](https://github.com/chawon/ott/actions/runs/50753527186)

12월 21일 16시 45분 15초(KST)에 공개 버전 주소에서 Web `62d07da`를 처음 확인했다. 같은 날 16시 45분 18초에 아래 공개 주소의 한·영 응답을 확인했다. API는 `b93b5b7`을 유지했고 데이터베이스 변경은 없었다.

- [타임라인](https://ottline.app/timeline)과 [영어 타임라인](https://ottline.app/en/timeline)에서 목록과 달력을 전환하고 ‘아껴둔 이야기 포함’을 선택했다. 회상 카드의 제목은 ‘다시 꺼내 보는 기억’이다. 기존 API의 `candidate.window`에 따라 1년 전·반년 전·한 달 전을 구분한다. 홈과 상세의 ‘그날의 온기’는 유지했다.
- [FAQ](https://ottline.app/faq)와 [영어 FAQ](https://ottline.app/en/faq)의 질문과 답변 각 8개가 검색용 구조화 데이터와 일치했다. 카드 저장과 외부 전송을 구분하고, 연결 없이 질문을 복사할 때와 AI 읽기 권한을 승인할 때 각각 어디서 선택하는지 안내한다. 두 언어의 [AI 연결 안내](https://ottline.app/ai/connect)에서 `https://ottline.app/mcp`를 확인했다.
- [서비스 소개](https://ottline.app/about)의 언어별 기능 목록 6개, [사이트맵](https://ottline.app/sitemap.xml)의 공개 주소 21개와 [llms.txt](https://ottline.app/llms.txt)의 링크 12개를 대조했다. [IndexNow](https://github.com/chawon/ott/actions/runs/50753527186/job/156615757003)가 URL 21개를 접수했다(HTTP 200). [AI 유입 #226](https://github.com/chawon/ott/issues/226)과 [검색 유입 #190](https://github.com/chawon/ott/issues/190)에서는 12월 19일 ChatGPT 1.1.0 게시와 이번 Web 반영 시각을 구분한다.
- 운영 Web Pod에 연결한 브라우저에서 API 응답을 합성 데이터로 대체해 한·영 2→3건 전환과 회상 세 구간, 키보드 복귀, 주간 닫기와 이전 계정 응답 폐기를 확인했다. 같은 Pod에서 공개 URL 21개와 비공개 경로 11개·리디렉션 3개의 검색 노출 설정을 확인했다. [격리 검증](https://github.com/chawon/ott/issues/264#issuecomment-7904031114)에서는 실제 API와 합성 계정으로 회상 세 구간, CSV 원점수와 느낌, 복구 카드, 설치형 Chromium 오프라인 재실행과 재연결을 확인했다. 실제 휴대폰 설치판과 화면 읽기 음성은 별도 확인이 필요하다.
- Web 교체 중 새 Pod가 서비스에 연결된 시각은 16시 45분 14초였다. 교체 전후 공개 버전 조회 41회가 모두 200이었다. 첫 영어 FAQ 브라우저 검사에서 한 번 불일치가 있었으나 공개 HTML과 구조화 데이터는 일치했다. 별도 브라우저 세션에서 화면 로딩을 마친 뒤 한국어·영어 각 3회 모두 8문항이 일치했다.

복구가 필요하면 [직전 Web `b93b5b7`](https://github.com/chawon/ott/actions/runs/50732048179)으로 되돌린 뒤 달력과 FAQ, 내 공간의 오프라인 안내를 확인한다.

### 12월 19일 Web 운영 확인

[Web #261](https://github.com/chawon/ott/issues/261) · [PR #320](https://github.com/chawon/ott/pull/320) · [병합 커밋 `ece9f67`](https://github.com/chawon/ott/commit/ece9f6755cdcefc07f3ff5b8bea66804cf07e25d) · [Web CI](https://github.com/chawon/ott/actions/runs/50462324504) · [운영 배포](https://github.com/chawon/ott/actions/runs/50462877034)

2026년 12월 19일 17시 03분 55초(KST)에 운영 버전 확인 주소에서 Web `ece9f67`을 처음 확인했다. API는 `4fdcd2c`를 유지했다. [ChatGPT용 ottline 1.0.3의 디렉터리 공개 확인](https://github.com/chawon/ott/issues/227#issuecomment-7862574795)은 같은 날 15시 43분이었다. Web 공개 시각은 [스토어 이동 #175](https://github.com/chawon/ott/issues/175)와 [AI 연결 측정 #226](https://github.com/chawon/ott/issues/226)에 별도로 기록한다.

- [서비스 소개](https://ottline.app/about#platforms)와 [영어 소개](https://ottline.app/en/about#platforms)에서 기기에 맞는 스토어와 같은 언어의 웹 홈을 함께 제공한다. Linux·ChromeOS에서는 브라우저가 설치를 지원하고 설치 요청을 받을 준비가 되면 웹 앱 설치 버튼이 나타난다. 이미 설치한 환경과 인앱 브라우저에서는 웹 진입과 전체 앱 목록을 우선한다.
- [기획 확정안](https://github.com/chawon/ott/issues/261#issuecomment-7863246770)과 [마케팅 확인](https://github.com/chawon/ott/issues/261#issuecomment-7863301582)에 따라 여섯 번째 토스 카드를 **ChatGPT용 ottline** / **ottline for ChatGPT**로 교체했다. [한국어](https://ottline.app/ai/connect)와 [영어](https://ottline.app/en/ai/connect) 연결 안내에 기록 연결 코드를 ottline 승인 화면에 입력하도록 명시했다. ChatGPT용 ottline 1.0.3은 기본 기록만 읽으며 메모·장소·상황은 전달하지 않는다. 공용 원격 MCP 주소는 두 언어 모두 `https://ottline.app/mcp`다.
- [격리 검증](https://github.com/chawon/ott/issues/261#issuecomment-7863439204)에서 스토어·설치 72개 시나리오와 Linux Chromium 설치 프롬프트, 독립 창을 확인했다. 운영에서는 Chromium의 기기 정보를 바꿔 한국어·영어 14가지 경우의 추천 목적지와 웹 진입 링크를 확인했다. 360px·1280px 화면에서 6개 카드, 같은 언어로 연결되는 안내, 공식 디렉터리 목적지, JSON-LD와 `llms.txt`를 대조했다. 각 운영체제의 실기기 스토어 설치는 확인하지 않았다.
- 운영 MCP 메타데이터에서 공용 주소가 일치했고 `/chatgpt/mcp`의 읽기 도구는 기존 입력 5개를 유지했다. [다음 버전 #244](https://github.com/chawon/ott/issues/244)는 이번 배포에서 제외했다.

복구가 필요하면 [이전 Web `4fdcd2c`](https://github.com/chawon/ott/actions/runs/50456006566)로 되돌리고 한·영 소개와 스토어 링크를 다시 확인한다. 이번 변경에는 데이터베이스 변경이 없다.

### 기존 출시 계획과 복구 기준

- **선행 변경과 적용 순서**: API·CSV 데이터 의존성이 없으므로 서비스 소개([#261](https://github.com/chawon/ott/issues/261))와 Web 문구 정비는 12월 11일 AI 인수 일정([#223](https://github.com/chawon/ott/issues/223) · [#225](https://github.com/chawon/ott/issues/225))과 조율해 검증된 `main` 전체 SHA로 운영 배포한다(`#233` 오프라인 복사 관련 안내는 해당 기능 운영 배포 이후에만 노출). 네이티브 4종(`Android`, `iPhone/iPad`, `macOS`, `Windows`)과 브라우저 확장은 각 플랫폼의 차기 스토어 릴리스에 포함해 반영하며, CSV 열·셀 값과 Windows 느낌 점수 정합성은 분리된 [#263](https://github.com/chawon/ott/issues/263)에서 별도 진행한다.
- **기존 데이터 보존과 되돌림**: 로컬 DB·`IndexedDB`·`outbox`·연결 코드·스토어 캠페인 규격·현행 숫자형 CSV 구조를 전혀 변경하지 않으므로 기존 기록·기기 연결·스프레드시트 활용은 100% 보존된다. 회귀 발견 시 해당 플랫폼 PR 커밋만 즉시 되돌릴 수 있다.

---

## 출시 후 개선 판단

- **확인 구간과 방법**: Web 운영 배포 직후 한국어·영어 `/about`, `/account`, `/me/report`, `/public`, 콜드 진입 오프라인 폴백 화면을 확인하고, 배포 후 **14일 동안** `/about` 기기별 스토어 클릭 이벤트(`placement="about_platform_card"`, 운영자·자동화 테스트 제외)와 문의함(`/feedback`)의 용어·연결 혼선 문의를 관찰한다([#175](https://github.com/chawon/ott/issues/175) 연계).
- **다음 정기 점검 시점**: 12월 21~24일 공개된 5대 플랫폼 월간 달력·회상 카드(`#176` · `#324` · `#345`~`#347`)의 한·영 명칭과 상세 복귀 대조는 위 4-3절에서 마쳤으며, 다음에는 재설치 수정 이력 복원([#280](https://github.com/chawon/ott/issues/280)), QR 기기 연결([#165](https://github.com/chawon/ott/issues/165)), AI 추천 작품 담기(`#335`~`#337`) 및 네이티브 4-2절·브라우저 확장 차기 릴리스 후보 검증 시 위 **6대 전수 대조 점검**을 재실행해 회귀 `0건`을 유지한다.
