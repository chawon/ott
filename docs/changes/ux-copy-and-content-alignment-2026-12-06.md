# 전 플랫폼 서비스 문구·용어·안내 정합성 전수 점검 및 상시 관리 기준 (2026-12-06)

## 사용자 문제와 완료 조건

- **현재 동작 (`main` [`ab7b638`](https://github.com/chawon/ott/commit/ab7b638) 기준)**
  1. **핵심 용어 불일치**: [`DESIGN.md`](../../DESIGN.md#10-voice--tone) 제10절은 개인 보관용 연결 코드 이미지를 **`복구 카드`(`recovery card`)**, 코드 자체를 **`기록 연결 코드`(`record connection code`)**로 규정하나, Web(`ko.json`), Android(`MySpaceScreen.kt`, `HomeScreen.kt`, `CardExporter.kt`), iOS/iPadOS(`MySpaceScreen.swift`, `InfoPlist.strings`), macOS(`MacMySpaceAndDialogs.swift`), Windows(`OttlineStrings.cs`) 한국어 화면에 **`보관 카드`**가 그대로 노출되고 iOS/macOS 섹션 제목에 **`복구 코드`**가 섞여 있다.
  2. **공개 공유 표현·구 명칭·내부 용어 잔존**: Android 기록창·안내(`QuickRecordDialog.kt`, `SubScreens.kt`)와 Web 기록 가이드(`guides.ts`)에 보정 전 표현인 `"함께 화면에도 나누기"` / `"‘함께’ 화면"`이 남아 있고, Web 타임라인 카드 단독 공유 버튼(`LogCard.tsx` → `en.json` `QuickLogCard.shareToPublic`)에 `"Also share in Together"`가 노출되며 Windows 영문은 `"Share to Together"`를 쓴다. Web CSV 내보내기 파일명은 구 명칭 `watchlog-*.csv`(열 제목 `"평점"`/`"Rating"`), 브라우저 확장 팝업(`_locales`)은 내부 컴포넌트명 `QuickLog`, iOS FAQ(`SubScreens.swift`)는 `‘낙장불입’ 원칙`, Web `/public` 메타 타이틀과 Windows `함께` 제목은 `함께 하는 발자취` / `Together Footprints` / `Shared Footprints`, Android `내 공간` 상단은 `나만의 수첩 설정` / `PERSONAL NOTEBOOK`을 노출한다.
  3. **매체·환경 오안내 및 서비스 소개 순서**: Apple 공용 `OttlineStrings.reactionLabel`이 `titleType`을 무시해 **책(독서) 이야기에서도 `"나도 봤어요"`**를 표시한다. Web `PwaInstallBanner`의 데스크톱 전용 `browser-pwa`(Linux·ChromeOS) 분기는 모바일 문구(`"홈 화면에 추가"` / `"Add to Home Screen"`)를 출력하고, Web `/about`은 Windows·Mac 방문자에게도 첫 카드로 `"웹과 설치형 PWA"`를 먼저 보여주며 Windows 스토어 버튼만 동사 없는 `"Microsoft Store"`로 표기한다([기획 요청 #258](https://github.com/chawon/ott/issues/258)). Web·Windows 타임라인 부제는 `"내가 본 것들이..."` / `"Everything you’ve watched..."`로 책 기록을 빠뜨리고 있다.
  4. **타 언어 모드 하드코딩 노출**: Windows 네이티브(`MainWindow.xaml.cs` 10곳, `MainViewModel.cs` 6곳)는 영어(`en`) 설정에서도 한국어 `~습니다` 토스트를 띄우며 코드 복사 토스트에 연결 코드 원문을 노출한다. Web 타임라인(`timeline/page.tsx`)은 서버 조회 실패 기본값으로 영문 `"Failed to load records"`를 하드코딩한다.
  5. **한국어 어미 혼용과 영어 `sentence case`·직역 위반**: Web `/me/report`(한 화면 내 해요체·합쇼체 혼재 및 영문 단답 오류), Web `/offline`(격식체·로컬 열람 안내 누락), Web `QuickLogCard`·`Account`·확장 설명문·iOS FAQ·Windows 위젯/스포일러 안내에 `~습니다`/`~입니다`가 섞여 있고, 전 플랫폼 영문 풋터 `"About Service"`(직역) · `"Privacy Policy"`, Web 댓글창 `"Leave Opinion"` 등 다수 제목·버튼이 Title Case로 남아 있다.
- **변경 후 기대 동작 및 범위**
  - Web/PWA, Android, iPhone·iPad, macOS, Windows, 브라우저 확장의 **실제 렌더링 경로 전체**에서 핵심 용어·해요체·영어 `sentence case`·매체 대칭성(영상/책)·오류 다음 행동 안내·서비스 소개 기기별 첫 선택([#258](https://github.com/chawon/ott/issues/258))을 일관되게 맞춘다.
  - 제품 기획 담당이 기능 기획과 릴리스 전후에 문구·콘텐츠를 선제 점검하는 **상시 문구 관리 기준**을 운영 문서([`product-planning.md`](../product-planning.md), [`feature-matrix.md`](../feature-matrix.md))에 고정한다.
- **동작을 확인할 시나리오와 결과**
  1. 한국어·영어 전 플랫폼 `내 공간`에서 연결 코드 안내가 `기록 연결 코드` / `record connection code`, 개인 보관 이미지가 `복구 카드` / `recovery card`(영어 영역명 `My space`)로 일치한다.
  2. Apple(`iPhone·iPad·macOS`) `함께`의 책 이야기 상세에서 반응 칩이 `나도 읽었어요` / `Read it too`, `저장해둘래요` / `Save for later`로 표시된다.
  3. Windows 앱을 영어(`en`)로 전환한 뒤 CSV·복구 카드·공유 카드 저장/복사, 프로필·설정 저장, 날짜 입력 오류 시 한국어 토스트가 0건이며, 코드 복사 토스트에 코드 원문이 노출되지 않는다.
  4. 한국어·영어 `/about`(`#258`)에 Windows·macOS·iPhone/iPad·Android·Linux/ChromeOS 환경으로 진입했을 때 기기에 맞는 앱 받기가 첫 선택으로, `웹에서 계속하기` / `Continue on the web`이 보조 선택으로 함께 제공되며 레이아웃 흔들림(CLS) 없이 같은 언어 경로로 연결된다.
  5. Web `/me/report`, `/offline`, `/timeline`, `/public`, `/guide`, 댓글창과 풋터에서 한국어 합쇼체 혼용, 영문 Title Case(`About Service`, `Leave Opinion` 등), 영문 오류 하드코딩이 해소된다.
- **근거·대상 사용자·성공 지표**
  - **근거**: `2026-12-06` `main` [`ab7b638`](https://github.com/chawon/ott/commit/ab7b638) 전 플랫폼 소스·메시지 전수 정적 대조 및 [`DESIGN.md`](../../DESIGN.md#10-voice--tone) · `.omd/preferences.md` 대조.
  - **대상 사용자**: 한국어·영어로 Web/PWA, 네이티브 4종, 브라우저 확장을 이용하거나 `/about`·`/guide`·`/faq`로 첫 진입하는 전체 사용자.
  - **성공 지표**: ① 전 플랫폼 라이브 렌더링 경로 내 `보관 카드`·`"함께 화면"`·`"About Service"`·`"Leave Opinion"`·타 언어 하드코딩 토스트 **잔존 `0건`**(코드·런타임 테스트 기준), ② `/about` 방문 세션 대비 스토어 이동(`*_store_cta_click`, `placement="about_platform_card"` 등) 및 웹 진입 유지율(운영자·자동화 테스트 제외, 배포 후 14일 관찰 — 현재 기기별 첫 카드 전환 기준선은 미분리 상태로 [#175](https://github.com/chawon/ott/issues/175)와 함께 관찰).
- **연결 카드**: 기획 상위 [#259](https://github.com/chawon/ott/issues/259) · 서비스 소개 데스크톱 우선 안내 [#258](https://github.com/chawon/ott/issues/258) · 본부 배분 플랫폼별 실행 카드(Web/PWA · Android · Apple 공통 · Windows · 브라우저 확장).

---

## 공통 목표와 플랫폼 차이

- **관련 기능 기준표 항목**: [`10. 언어·접근성·상태 안내`](../feature-matrix.md) · [`3. 계정·기기 연결`](../feature-matrix.md) · [`5. 함께 목록·상세·댓글·반응`](../feature-matrix.md) · [`7. 리포트·서가·공유·추천`](../feature-matrix.md).
- **공통 필수 유지 사항**
  1. **표준 용어 8종 고정**:
     | 개념 | 한국어 표준 | 영어 표준 (`sentence case`) | 금지·폐기 표현 |
     | --- | --- | --- | --- |
     | 개별 감상 항목 / 전체 흐름 | `기록` / `타임라인` | `record` / `timeline` | `발자취`, `날적이`, `아카이브`, `QuickLog`(사용자 노출 시), `log`(명사 단독 노출 지양) |
     | 개인 설정·연결 영역 | `내 공간` | `My space` | `설정` / `Settings`(주 메뉴), `My Space`(대문자 S), `나만의 수첩 설정` |
     | 기기 간 연결 식별 코드 | `기록 연결 코드` | `record connection code` | `복구 코드`, `페어링 코드`(사용자 화면) |
     | 연결 코드 개인 보관 이미지 | `복구 카드` | `recovery card` | `보관 카드`, `연결 코드 보관 카드`, `Record Connection Card` |
     | 감상 공유용 이미지 | `공유 카드` | `share card` | — |
     | 공개 이야기 발행 / 완료 | `함께 나누기` / `함께 나눴어요` | `Share in Together` / `Shared in Together`(또는 `Shared with everyone`) | `함께 화면에도 나누기`, `‘함께’ 화면`, `Also share in Together`(단독 버튼), `Share to Together` |
     | TPO 입력·수정 / 저장 회상 | 입력 `그날의 순간` / 회상 `그날의 온기` | 입력 `The moment` / 홈 대표 회상 `A moment kept` | 입력·목록 전면에 은유 남발 |
     | 홈 진행 중 패널 | `아직 못다 한 이야기` | `Stories still unfolding` | 개인 패널 제목에 `함께` 사용 |
  2. **어조·문장 규칙**: 한국어 UI·안내·오류·토스트는 자연스러운 **해요체(`~해요`, `~했어요`, `~해 주세요`)**, 영어 UI 제목·버튼·라벨은 **짧은 일상어와 `sentence case`**(고유명사 `ottline`, `Google Play`, `App Store`, `Mac App Store`, `Microsoft Store`, `KDC`, `CSV`, `Toss`, `OpenAI`와 의도된 대문자 eyebrow 제외)로 통일한다. 오류 문구는 원인과 함께 **바로 가능한 다음 행동**(`다시 시도`, `로컬 기록 안전 안내` 등)을 포함한다.
- **허용된 차이 (문서 성격 및 플랫폼 고유 요소)**
  - **법적 고지·기계 가독 문서 예외**: Web `/privacy`(`Privacy` 네임스페이스 본문)와 [`apps/web/public/llms.txt`](../../apps/web/public/llms.txt)는 약관·법령 고지 및 외부 크롤러 색인 문서이므로 격식체(`~합니다`)를 허용한다(단, 영문 풋터 링크 라벨과 페이지 제목 대소문자 기준은 UI 규칙과 맞춘다).
  - **OS 고유 단축키·시스템 권한 문구**: macOS `⌘N`, Windows `Ctrl+K`·`Ctrl+Shift+O`·`Win + W`, iOS 사진 보관함 권한 팝업(`NSPhotoLibraryAddUsageDescription`)은 각 OS 동작을 설명하되 핵심 제품 용어(`복구 카드`, `공유 카드`, `내 공간`)는 공통 표준을 따른다.
  - **미사용 레거시 메시지 키 분리**: Web `ko.json`·`en.json`의 `AppHeader.navAccountModern`, `Common.addMoreDetails`, `HomePage.emptyFootprints` 등 현재 v2 컴포넌트가 참조하지 않는 구버전 키는 라이브 결함과 구분해 정리(삭제 또는 v2 문구 동기화)한다.

---

## 공통 계약

- **API·DB·동기화 계약 변경 없음**: 본 변경안은 클라이언트 표시 문자열, CSV 내보내기 파일명·표시 헤더, `/about` 플랫폼 안내 순서·보조 링크만 다루며, 서버 API 스키마, DB 컬럼(`rating`, `origin`, `pairingCode` 등), 로컬 저장소(`IndexedDB` 키 `watchlog.*` 내부 스토리지 호환 키 포함), 동기화 `outbox`/`push`/`pull` 계약은 **일절 변경하지 않는다**.
- **기존 설치판 및 내보내기 호환 주의사항**
  - **내부 스토리지 키 보존**: `localStorage`의 `watchlog.userId` 등 내부 식별 키는 기존 브라우저·PWA·네이티브 이어받기 호환을 위해 절대 변경하지 않는다. 사용자에게 내려받는 **외부 파일명**만 `watchlog-export-*.csv` / `watchlog-timeline-*.csv` → `ottline-export-*.csv` / `ottline-timeline-*.csv`, `ottline-code-card-*.png` → `ottline-recovery-card-*.png`로 정정한다.
  - **CSV 열 제목**: 사용자 다운로드용 CSV(`CSV.rating`)의 열 이름을 `평점` / `Rating` → `느낌` / `Feeling`으로 정정한다(기존 넷플릭스 가져오기 파서는 넷플릭스 원본 CSV 열만 읽으므로 영향 없음).
  - **스토어 전환 계측 계약 보존 (`#258`)**: `/about`의 기기별 첫 선택 스토어 링크도 기존 `StoreCampaignLink` 및 `buildNativeStoreUrl`(`campaign: "about_platform_card"`) 규격을 그대로 사용하며 개인·계정 식별자를 외부 URL에 포함하지 않는다.

---

## 영역별 확정 문구 대조표

### 1. 서비스 소개 (`/about`, `/en/about`) 기기별 우선 안내 및 통일 문구 ([#258](https://github.com/chawon/ott/issues/258))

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
| `account/page.tsx` · `timeline/page.tsx` · `CSV.rating` | `watchlog-export-*.csv`, `watchlog-timeline-*.csv`, `ottline-code-card-*.png`, 열 `평점`/`Rating` | 파일명 **`ottline-export-*.csv`**, **`ottline-timeline-*.csv`**, **`ottline-recovery-card-*.png`**, 열 **`느낌`** / **`Feeling`** |
| `AppFooter.linkAboutModern`, `linkPrivacyModern` (`en.json`) | `"About Service"` (직역·Title Case), `"Privacy Policy"` (Title Case) | **`"About ottline"`**, **`"Privacy policy"`** (`Privacy.title` 본문 제목도 `"Privacy policy"` 권장) |
| `QuickLogCard.shareToPublic` (`en.json`) | `"Also share in Together"` (`LogCard.tsx` 단독 버튼에서 부자연스러움) | **`"Share in Together"`** |
| `QuickLogCard` 오류·빈 상태·보조 라벨 (`ko.json` / `en.json`) | KO `검색 결과가 없습니다.`, `타이틀 정보를 불러오는데 실패했습니다.`, `기록 저장 중 오류가 발생했습니다.` / EN `"New Book"`, `"New Video"`, `"Custom Input"`, `"Open Timeline"`, `"More to Keep"` | KO **`검색 결과가 없어요. 다른 제목으로 찾아보세요.`**, **`작품 정보를 불러오지 못했어요. 잠시 뒤 다시 시도해 주세요.`**, **`기록을 저장하지 못했어요. 잠시 뒤 다시 시도해 주세요.`** / EN **`"New book"`**, **`"New video"`**, **`"Custom input"`**, **`"Open timeline"`**, **`"More to keep"`** |
| `Timeline` (`ko.json` / `en.json` / `timeline/page.tsx`) | KO `내가 본 것들이 시간 순서로 모여요`(책 누락), `timeline/page.tsx` `"Failed to load records"` 영문 하드코딩 / EN `"My Timeline"`, `"{nickname}'s Timeline"`, `"My Usage Report"`, `"Sync Complete"`, `"Everything..."` | KO 부제 **`보고 읽은 기록이 시간 순서로 모여요`**, 조회 오류 **`기록을 불러오지 못했어요. 이 기기에 저장된 기록은 그대로이며, 잠시 뒤 다시 시도해 주세요.`** / EN **`"My timeline"`**, **`"{nickname}'s timeline"`**, **`"My usage report"`**, **`"Synced"`**, 부제 **`"What you watched and read, in chronological order"`**, 오류 **`"Could not load records from the server. Saved records on this device stay safe—try again in a moment."`** |
| `Public` · `DiscussionDetail` · `CommentsPanel` (`ko.json` / `en.json`) | KO `함께 하는 발자취` / EN `"Together Footprints"`, `"Most Comments"`, `"View Title Detail →"`, `"Together Records"`, `"My Comment"`, `"View More"`, `"Leave Opinion"`, `"Mention Title"`, `"Post Comment"` | KO 메타 제목 **`함께 나누는 이야기`** / EN **`"Shared stories"`**, **`"Most comments"`**, **`"Open title details →"`**, **`"Shared thoughts"`**, **`"My comment"`**, **`"Show more"`**, **`"Leave a thought"`**, **`"Mention a title"`**, **`"Post comment"`** |
| `Report` (`ko.json` / `en.json`) | KO `개인 리포트입니다.`, `리포트 데이터가 없습니다.`, `한곳에 모았습니다.`, `후보가 없습니다.`, `모았습니다.`, `장르는 {genre}입니다.`, `풍성해집니다.` / EN `"Failed to load report."`, `"No report data available."` | KO **`{persona} 시선으로 돌아보는 내 리포트예요.`**, **`아직 집계할 기록이 없어요. 첫 기록을 남기면 리포트가 채워져요.`**, **`서버에 동기화된 기록으로 정리한 리포트예요.`**, **`이 기기에 저장된 기록으로 먼저 정리한 리포트예요.`**, **`한곳에 모았어요.`**, **`지금 이어볼 시리즈가 없어요.`**, **`한 장에 모았어요.`**, **`이번 달 가장 많이 남긴 장르는 {genre}예요. 총 {count}번 기록했어요.`**, **`풍성해져요.`** / EN **`"Could not load your report. Check your connection and try again."`**, **`"No records for a report yet. Leave your first record to start building it."`** |
| `Offline` (`ko.json` / `en.json`) | `오프라인 상태입니다` / `네트워크가 복구되면 자동으로 다시 연결됩니다.` (로컬 열람 안내 누락·합쇼체) | KO **`지금은 인터넷에 연결되어 있지 않아요`** / **`이 기기에 저장된 기록은 그대로 볼 수 있어요. 연결이 돌아오면 자동으로 동기화할게요.`** · EN **`"You’re offline right now"`** / **`"Records saved on this device stay available. We’ll sync automatically when you’re back online."`** |
| `PwaInstall` (`browser-pwa` Linux·ChromeOS 전용 분기) | `홈 화면에 추가` / `설치하면 홈 화면에서 바로 열 수 있어요.` / `"Add to Home Screen"` | KO **`웹 앱으로 설치`** / **`설치하면 데스크톱에서 앱처럼 바로 열 수 있어요.`** · EN **`"Install web app"`** / **`"Install to open ottline like an app on your desktop."`** |
| `apps/web/lib/guides.ts` (`ott-watch-log`, `movie-series-log`) | `"‘함께’ 화면에 공개되고"`, `"‘함께’ 화면에 공개돼요"` (`pref_mw7fslb1_463fe81f` 보정 누락) | **`"‘함께’에 공개되고"`**, **`"‘함께’에 공개돼요"`** |

### 3. 네이티브 4종 및 브라우저 확장 문구 교정표

| 플랫폼 및 파일 | 현재 문구 (문제점) | 변경 확정 문구 |
| --- | --- | --- |
| **Android** (`MySpaceScreen.kt`, `HomeScreen.kt`, `CardExporter.kt`, `QuickRecordDialog.kt`, `TogetherScreen.kt`, `SubScreens.kt`, `res/values/strings.xml`) | `나만의 수첩 설정` / `PERSONAL NOTEBOOK`; `보관 카드 이미지로 저장`·`보관 카드를 갤러리에 저장했어요.`·`보관 카드 저장하러 가기`·`연결 코드 개인 보관 카드`; `함께 화면에도 나누기` / `Also share in Together`·`함께 화면을 불러오지 못했어요`; 리캡 카드·위젯 설명 `~모았습니다`/`~위젯입니다` | 상단 eyebrow **`나의 공간`** / **`MY SPACE`**; 전 구간 **`복구 카드`**(`복구 카드 이미지로 저장`, `복구 카드를 갤러리에 저장했어요.`, `복구 카드 저장하러 가기`, `개인 복구 카드`); 공유 **`함께 나누기`** / **`Share in Together`**, 오류 **`함께 나눈 이야기를 불러오지 못했어요. 연결을 확인하고 다시 시도해 주세요.`**; 리캡·위젯 설명 해요체 통일 |
| **Apple 공용·iOS·iPadOS·macOS** (`OttlineStrings.swift`, `MySpaceScreen.swift`, `SubScreens.swift`, `CardExporter.swift`, `InfoPlist.strings`, `MacMySpaceAndDialogs.swift`, `MacSecondaryPages.swift`, `OttlineMacApp.swift`) | `reactionLabel`이 책에도 `나도 봤어요` / EN `Done`·`Save`, KO `저장할래요`; `기기 연결 · 복구 코드`; `보관 카드 저장`·`보관 카드 PNG 저장…`·`기록 연결 보관 카드`/`Record Connection Card`; 카드 안내 `"Go to My Space → Link with code"`; 영문 `"My Space"` 대문자 혼용; iOS FAQ `‘낙장불입’ 원칙` 및 `~남깁니다`/`~실행할 수 있습니다` | `reactionLabel`에서 `titleType == .book`일 때 **`나도 읽었어요`** / **`Read it too`**, 영상 **`나도 봤어요`** / **`Watched it too`**, 저장 **`저장해둘래요`** / **`Save for later`**; 섹션 제목 **`기기 연결 · 기록 연결 코드`**; 전 구간 **`복구 카드`** / **`ottline recovery card`**; 카드 안내 **`내 공간에서 기록 연결 코드를 입력해 주세요`** / **`Open My space and enter this record connection code`**; 영문 **`My space`** 통일; FAQ에서 `낙장불입` 제거 및 해요체 통일 |
| **Windows** (`MainWindow.xaml.cs`, `MainViewModel.cs`, `OttlineStrings.cs`) | ① `MainWindow.xaml.cs`(10곳)·`MainViewModel.cs`(6곳) 토스트가 한국어 `~습니다` 하드코딩(영어 모드 미번역 + 코드 복사 시 코드 원문 화면 출력), ② `보관 카드 저장`, `함께 하는 발자취`/`Shared Footprints`, 타임라인 부제 독서 누락, `Share to Together`, ③ `About Service`, `Privacy Policy`, `My Usage Report`, `Total Records`, `View All →`, `My Record`, `+ Quick Record`, `My Timeline` 등 영문 Title Case 및 위젯·스포일러 합쇼체 | ① 16개 토스트 전량 `OttlineStrings` 한·영(해요체 / `sentence case`) 이전 및 연결 코드 복사 토스트를 **`연결 코드를 복사했어요.`** / **`Copied connection code.`**로 변경(원문 미출력), ② **`복구 카드 저장`**, **`함께 나누는 이야기`** / **`Shared stories`**, 타임라인 부제 영상·책 병기, **`Share in Together`**, ③ 영문 **`About ottline`**, **`Privacy policy`**, **`My usage report`**, **`Total records`**, **`View all →`**, **`My record`**, **`+ Quick record`**, **`My timeline`** 등 `sentence case` 및 한국어 해요체 일괄 반영 |
| **브라우저 확장** (`apps/browser-extension/_locales/ko/messages.json`, `en/messages.json`) | KO `~바로 연결합니다.`(합쇼체), `QuickLog에 미리 채워드려요.`(내부 용어) / EN `ottline QuickLog`, `Send this title to your log`, `save the log yourself` | KO 설명 **`OTT 작품 페이지의 제목을 읽어 ottline 기록 창으로 바로 이어드려요.`**, 팝업 **`지원하는 스트리밍 작품 페이지에서 제목을 읽어 기록 창에 미리 채워드려요.`** / EN **`ottline record window`**, **`Send this title to your timeline`**, **`save the record yourself`** |

---

## 플랫폼별 반영

| 대상 | 변경과 소스 경로 | 검증 조건 | 상태와 근거 |
| --- | --- | --- | --- |
| API | 변경 없음 (`apps/api`) | 기존 CI 유지 | 해당 없음 (표시 문자열 변경만 수행) |
| Web/PWA | [`apps/web/app/[locale]/about/page.tsx`](../../apps/web/app/[locale]/about/page.tsx), [`apps/web/messages/ko.json`](../../apps/web/messages/ko.json), [`apps/web/messages/en.json`](../../apps/web/messages/en.json), [`apps/web/lib/guides.ts`](../../apps/web/lib/guides.ts), [`apps/web/lib/export.ts`](../../apps/web/lib/export.ts), [`apps/web/app/[locale]/account/page.tsx`](../../apps/web/app/[locale]/account/page.tsx), [`apps/web/app/[locale]/timeline/page.tsx`](../../apps/web/app/[locale]/timeline/page.tsx) | KO/EN `/about` 6개 환경 시나리오([#258](https://github.com/chawon/ott/issues/258)), `npm run test:seo`, `test:store-acquisition-runtime`, 빌드·타입 검사 및 KO/EN 화면 확인 | 기획 확정 ([#258](https://github.com/chawon/ott/issues/258) · [#259](https://github.com/chawon/ott/issues/259)) · 본부 카드 배분 대기 |
| Android | [`MySpaceScreen.kt`](../../apps/android-native/app/src/main/java/app/ottline/ui/screens/MySpaceScreen.kt), [`HomeScreen.kt`](../../apps/android-native/app/src/main/java/app/ottline/ui/screens/HomeScreen.kt), [`QuickRecordDialog.kt`](../../apps/android-native/app/src/main/java/app/ottline/ui/screens/QuickRecordDialog.kt), [`TogetherScreen.kt`](../../apps/android-native/app/src/main/java/app/ottline/ui/screens/TogetherScreen.kt), [`SubScreens.kt`](../../apps/android-native/app/src/main/java/app/ottline/ui/screens/SubScreens.kt), [`CardExporter.kt`](../../apps/android-native/app/src/main/java/app/ottline/ui/util/CardExporter.kt), [`strings.xml`](../../apps/android-native/app/src/main/res/values/strings.xml) | `./gradlew testDebugUnitTest assembleDebug` 통과, KO/EN `내 공간`·기록창·복구 카드 이미지 문구 확인 | 기획 확정 ([#259](https://github.com/chawon/ott/issues/259)) · 본부 카드 배분 대기 |
| iPhone | [`OttlineStrings.swift`](../../apps/apple-core/Sources/OttlineCore/UI/I18n/OttlineStrings.swift), [`MySpaceScreen.swift`](../../apps/ios-native/Sources/OttlineApp/UI/Screens/MySpaceScreen.swift), [`SubScreens.swift`](../../apps/ios-native/Sources/OttlineApp/UI/Screens/SubScreens.swift), [`CardExporter.swift`](../../apps/ios-native/Sources/OttlineApp/UI/Util/CardExporter.swift), [`Info.plist`](../../apps/ios-native/Sources/OttlineApp/Info.plist), [`ko.lproj/InfoPlist.strings`](../../apps/ios-native/Sources/OttlineApp/Resources/ko.lproj/InfoPlist.strings) | Apple 단위·UI 테스트 통과, KO/EN 책 이야기 반응(`나도 읽었어요` / `Read it too`)·`복구 카드`·`My space`·FAQ 문구 확인 | 기획 확정 ([#259](https://github.com/chawon/ott/issues/259)) · 본부 카드 배분 대기 |
| iPad | iPhone과 동일 공용 소스(`apps/apple-core`, `apps/ios-native`) | 700pt 이상 2단 `함께`에서 책 이야기 반응 라벨과 `My space` 2열 카드 문구 KO/EN 확인 | 기획 확정 ([#259](https://github.com/chawon/ott/issues/259)) · 본부 카드 배분 대기 |
| Windows | [`OttlineStrings.cs`](../../apps/windows-native/src/Ottline.Core/I18n/OttlineStrings.cs), [`MainWindow.xaml.cs`](../../apps/windows-native/src/Ottline.App/MainWindow.xaml.cs), [`MainViewModel.cs`](../../apps/windows-native/src/Ottline.App/ViewModels/MainViewModel.cs) | `dotnet test` 통과(토스트 한·영 단위 테스트 추가), 영어(`en`) 모드에서 한국어 토스트 0건·코드 원문 미노출·`sentence case` 확인 | 기획 확정 ([#259](https://github.com/chawon/ott/issues/259)) · 본부 카드 배분 대기 |
| macOS | [`OttlineStrings.swift`](../../apps/apple-core/Sources/OttlineCore/UI/I18n/OttlineStrings.swift), [`MacMySpaceAndDialogs.swift`](../../apps/macos-native/Sources/OttlineMacApp/UI/MacMySpaceAndDialogs.swift), [`MacSecondaryPages.swift`](../../apps/macos-native/Sources/OttlineMacApp/UI/MacSecondaryPages.swift), [`OttlineMacApp.swift`](../../apps/macos-native/Sources/OttlineMacApp/OttlineMacApp.swift) | macOS 빌드·테스트 통과, 메뉴 막대·`My space`·복구 카드 PNG 제목·책 이야기 반응 KO/EN 확인 | 기획 확정 ([#259](https://github.com/chawon/ott/issues/259)) · 본부 카드 배분 대기 |
| 확장 프로그램 (Chrome·Edge·Whale) | [`ko/messages.json`](../../apps/browser-extension/_locales/ko/messages.json), [`en/messages.json`](../../apps/browser-extension/_locales/en/messages.json) | 확장 테스트 통과 및 KO/EN 팝업에서 `QuickLog` 미노출 확인 | 기획 확정 ([#259](https://github.com/chawon/ott/issues/259)) · 차기 확장 업데이트 묶음 반영 |
| 토스 인앱 | 별도 출시 브랜치 번들 | 차기 토스 번들 갱신 시 본 표준 용어(`복구 카드`, `함께 나누기`) 동일 적용 확인 | 확인 필요 ([채널 전략](v2-channel-strategy.md)) |
| ChatGPT 앱 (미운영·읽기 전용 범위 확인) | [`apps/web/lib/chatgpt/copy.ts`](../../apps/web/lib/chatgpt/copy.ts) | 이미 `복구 카드`, `기록 연결 코드`, `내 공간`/`My space`, `Privacy policy`(`sentence case`)를 준수함을 확인(`server.recentLogsDescription`은 모델용 도구 설명으로 유지) | 정합 확인 완료 (`ab7b638`) |

---

## 기획팀 상시 문구·콘텐츠 관리 규약 (Ongoing Copy Governance)

제품 오너가 어색한 문구나 오래된 안내를 먼저 발견하지 않도록, 제품 기획 담당은 아래 두 단계를 상시 의무로 수행한다.

1. **신규 기획·변경안 단계 사전 확정**
   - 새로운 화면·기능·외부 안내를 제안할 때 변경안 본문에 **한국어(해요체) / 영어(`sentence case`) 확정 문구표**(주 행동 버튼, 빈 상태, 불러오는 중, 오류+다음 행동, 완료 토스트, 메타 설명)를 반드시 포함한다.
   - 영상과 책을 함께 다루는 기능은 두 매체의 동사·상태·느낌(`봤어요`/`읽었어요`, `볼만해요`/`무난해요`, `나도 봤어요`/`나도 읽었어요`)이 모두 대칭으로 정의되었는지 확인한다.
2. **월간 및 스토어 릴리스 전 6대 전수 대조 점검**
   - ① 표준 용어 8종 위반(`보관 카드`, `복구 코드`, `함께 화면`, `발자취`, `QuickLog`, `My Space` 등) 검색 `0건`
   - ② 한국어 UI 내 합쇼체(`~습니다`, `~입니다`) 및 반말 혼입 여부(법적 고지 제외)
   - ③ 영어 UI 제목·버튼의 불필요한 Title Case 및 직역(`About Service`, `Leave Opinion`류) 여부
   - ④ 언어 전환(`ko` ↔ `en`) 시 반대 언어 하드코딩 문자열(토스트·폴백 오류) 노출 `0건`
   - ⑤ 오류 상태 문구에 사용자 데이터 보존 여부와 즉시 가능한 다음 행동 안내 포함 여부
   - ⑥ 공개 안내 표면(`/about`, `/faq`, `/guide`, `llms.txt`, 스토어 설명)이 현재 출시된 플랫폼·동작과 일치하는지 대조

---

## 출시와 복구

- **선행 변경과 적용 순서**: API 의존성이 없으므로 **Web/PWA([#258](https://github.com/chawon/ott/issues/258) 포함)**는 검증 직후 `main` 전체 SHA로 단독 운영 배포할 수 있다. 네이티브 4종(`Android`, `iPhone/iPad`, `macOS`, `Windows`)과 브라우저 확장은 각 플랫폼의 진행 중 마이너 릴리스(또는 전용 문구·접근성 PR)에 묶어 스토어 심사에 반영한다.
- **기존 데이터 보존과 되돌림**: 로컬 DB·`IndexedDB`·`outbox`·연결 코드·스토어 캠페인 규격을 건드리지 않으므로 기존 기록과 기기 연결은 100% 보존된다. 특정 문구 변경이나 `/about` 카드 순서에서 레이아웃·테스트 회귀가 발견되면 해당 플랫폼 PR 커밋만 즉시 되돌릴 수 있다.

---

## 출시 후 개선 판단

- **확인 구간과 방법**: Web 운영 배포 직후 한국어·영어 `/about`, `/account`, `/me/report`, `/public`, `/offline` 실제 화면을 확인하고, 배포 후 **14일 동안** `/about` 기기별 스토어 클릭 이벤트(`placement="about_platform_card"`, 운영자·자동화 테스트 제외)와 문의함(`/feedback`)의 용어·연결 혼선 문의를 관찰한다([#175](https://github.com/chawon/ott/issues/175) 연계).
- **다음 정기 점검 시점**: 2027년 1월 월간 달력(`#176`) 및 재설치 복구(`#236`~`#238`) 출시 후보 검증 시 위 **6대 전수 대조 점검**을 재실행해 회귀 `0건`을 유지한다.
