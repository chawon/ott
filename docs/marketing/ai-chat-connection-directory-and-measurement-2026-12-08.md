# AI 채팅 타임라인 연결 한·영 안내, 외부 디렉터리 제출 시트 및 분리 측정안 (2026-12-08)

2026년 12월 20일 기준으로 [ChatGPT용 ottline `1.0.3` 공식 게시](https://github.com/chawon/ott/issues/227#issuecomment-7862574795)(`2026-12-19 15:43 KST`), [`1.1.0` 공식 게시](https://github.com/chawon/ott/issues/244)(`2026-12-19 22:27 KST`), [공식 MCP Registry 게시](https://github.com/chawon/ott/issues/243#issuecomment-7669070892), [무료 카탈로그 운영 범위](https://github.com/chawon/ott/issues/243#issuecomment-7669178750), **Claude 공식 커넥터 디렉터리 제출 완료**(`2026-12-20 20:37 KST`, [#242](https://github.com/chawon/ott/issues/242))를 반영했습니다.

- **담당 역할**: 마케팅 담당 (`플랫폼=공통`, `담당 역할=마케팅 담당`)
- **상위·연계 이슈**: [본부 출시 #223](https://github.com/chawon/ott/issues/223) · [API #224](https://github.com/chawon/ott/issues/224) · [Web/PWA #225](https://github.com/chawon/ott/issues/225) · [마케팅 총괄·측정 #226](https://github.com/chawon/ott/issues/226) · [Claude 공식 제출 #242](https://github.com/chawon/ott/issues/242) · [공식 MCP Registry·오픈 카탈로그 #243](https://github.com/chawon/ott/issues/243) · [ChatGPT 재심사 #227](https://github.com/chawon/ott/issues/227) · [ChatGPT 차기 버전 #244](https://github.com/chawon/ott/issues/244) · [Web 서비스 소개 #261](https://github.com/chawon/ott/issues/261)
- **기준 문서**: [1차 AI 연결 변경안](../changes/ai-chat-timeline-connection-2026-12-04.md) · [AI 디렉터리·무코드 온보딩 확정안](../changes/ai-directory-discovery-and-onboarding-2026-12-06.md) · [ChatGPT 재심사 준비·접수 기록](../changes/chatgpt-resubmission-prep-2026-12-04.md) · [DESIGN.md](../../DESIGN.md) · [마케팅 운영](../marketing-operations.md) · [플랫폼 현황](../platforms.md) · [오티티라인 브랜드 ASO](store-search-visibility-and-ko-brand-aso-2026-11-28.md)

> 12월 9일 측정안 검토, 11일 공용 연결 배포, 12일 Claude 재조회 확인, 13일 공식 MCP Registry 게시, 19일 ChatGPT용 ottline `1.0.3`·`1.1.0` 공식 게시, **20일 Claude 공식 커넥터 디렉터리 제출 완료(`2026-12-20 20:37 KST`, 심사 대기)** 결과를 반영했습니다. 각 디렉터리의 심사와 게시 여부는 3-3절에서 구분합니다.
> - **운영 확인 후 공개 원칙**: `12월 11일(금)` 본부가 동일 검증 커밋 `88d3bd6`으로 API → 실제 응답 확인 → Web을 운영 반영하고 실연결을 인수한 경로만 공개 안내합니다.
> - **심사형 디렉터리 비노출 경계**: **OpenAI ChatGPT용 ottline**은 `1.0.3`([#227](https://github.com/chawon/ott/issues/227), `2026-12-19 15:43 KST`)에 이어 `1.1.0`([#244](https://github.com/chawon/ott/issues/244), `2026-12-19 22:27 KST`)까지 공식 게시되었습니다(`§1-4`는 `12/19 17:03:55 KST` `ece9f67` 배포 당시의 `1.0.3` 과거 기록으로만 보존하며, 현재 홍보·안내는 `1.1.0` 기준 [한국어 안내](https://ottline.app/ai/connect) · [영문 안내](https://ottline.app/en/ai/connect)를 사용). **Claude 공식 디렉터리([#242](https://github.com/chawon/ott/issues/242))**는 `2026-12-20 20:37 KST` 실기기 통과(`Web 9706239` · `API 41e8129`) 후 공식 제출 완료(심사 대기) 상태이며, **승인일과 실제 공개 URL 확인 전까지 공식 등재로 표기하지 않습니다.**
> - **오프라인 복사 범위 정합 (`#259`)**: Web/PWA `내 공간`의 오프라인 추천 질문 복사는 **이미 열어 둔 `내 공간` 및 설치형 PWA 캐시 경로(`/account` · `/en/account`)** 기준으로 안내하며, 미캐시 콜드 오프라인 진입에서도 타임라인을 열 수 있는 것처럼 과장하지 않습니다.

---

## 1. 실제 구현(`PR #232` · `PR #233` · `PR #332` · `PR #334`, `Web 9706239`) 기준 한·영 사용자 안내 (`#226`)

모든 한·영 안내 문구는 [DESIGN.md](../../DESIGN.md)의 해요체·sentence case 및 전 플랫폼 표준 용어(`내 공간` / `My space`, `기록 연결 코드` / `record connection code`, `복구 카드` / `recovery card`, `연결된 기기` / `Connected devices`, `기록 남기기` / `Keep this record`, 영상 `최고예요·볼만해요·아쉬워요` / 책 `인생책·무난해요·아쉬워요`)를 따릅니다.

### 1-1. `내 공간` 3사(`ChatGPT · Claude · Gemini`) 추천 질문 복사 안내

> 실제 Web 화면 기준(`PR #233` `AiTimelineCopy`): 제목 `AI 추천 질문 복사` / `Copy a recommendation prompt`, 선택 토글 `메모·장소·상황도 포함하기` / `Include notes, places, and occasions`(기본 해제), 버튼 `추천 질문 복사` / `Copy recommendation prompt`.

- **한국어 (`ko`) 안내 초안**
  > **ChatGPT · Claude · Gemini에 내 기록 붙여넣기**
  > 별도 연결이나 계정 가입 없이도 `내 공간`의 **‘AI 추천 질문 복사’**에서 이 기기에 남긴 영화·시리즈·책 기록을 추천 질문으로 복사할 수 있어요.
  > - **기본 공유 범위**: 작품명·매체·상태·느낌(`최고예요·볼만해요·아쉬워요`, 책 `인생책·무난해요·아쉬워요`)만 담겨요.
  > - **사적 맥락 선택**: `메모·장소·상황도 포함하기`는 기본 해제되어 있고, 내가 직접 켰을 때만 포함돼요(`기록 연결 코드`와 개인 식별 정보는 절대 포함되지 않아요).
  > - **붙여넣기**: **‘추천 질문 복사’**를 누른 뒤 평소 쓰는 ChatGPT·Claude·Gemini 채팅창에 붙여넣으면 이미 감상을 마친 작품을 제외하고 취향에 맞는 다음 작품을 추천받을 수 있어요.
  > - **열어 둔 `내 공간`·설치형 앱 오프라인 지원**: 이미 열어 둔 `내 공간`이나 설치형 웹 앱의 `/account` 경로에서는 인터넷 연결이 끊겨 있어도 이 기기에 저장된 기록으로 질문을 복사할 수 있어요. 기록이 아직 없다면 먼저 작품 한 편을 찾아 **‘기록 남기기’**를 눌러 주세요.

- **English (`en`) guide draft**
  > **Paste your timeline into ChatGPT, Claude, or Gemini**
  > You don’t need an account or remote setup to get tailored recommendations. Open **My space** and use **Copy a recommendation prompt** to turn the movies, series, and books saved on this device into a ready-to-paste prompt.
  > - **Default scope**: Only titles, media types, statuses, and reactions (`Excellent`, `Worth watching`, `Disappointing`; books: `Life-changing`, `Not bad`, `Disappointing`) are copied.
  > - **Optional personal context**: **Include notes, places, and occasions** is off by default and included only when you turn it on. Your record connection code and account identifiers are never copied.
  > - **Paste and ask**: Select **Copy recommendation prompt**, then paste it into ChatGPT, Claude, or Gemini to skip titles you already finished and ask what to watch or read next.
  > - **Works offline in My space**: If **My space** is already open or installed as a web app (`/en/account`), you can still copy a prompt from local records offline. If your timeline is empty, leave one record first to generate a prompt.

### 1-2. 공용 읽기 전용 원격 연결(`https://ottline.app/mcp`) 및 Claude 커스텀 연결 안내

> 실제 Web·API 계약 기준(`PR #232` · `PR #233` · `PR #332` · `PR #334`, [approvalCopy.ts](../../apps/web/lib/ai/approvalCopy.ts#L10-L29)): 공용 연결 주소 `https://ottline.app/mcp`, 안내 페이지 `https://ottline.app/ai/connect` · `https://ottline.app/en/ai/connect`, OAuth 2.1 PKCE 발급자 `https://ottline.app/ai/oauth`, 도구 `timeline.list_recent_logs`(읽기 전용).

- **한국어 (`ko`) 안내 초안**
  > **AI와 내 타임라인 연결하기 (`ottline (오티티라인)`)**
  > Claude 등 원격 연결을 지원하는 AI에 아래 공용 주소를 등록하면 매번 복사하지 않고도 내 타임라인을 불러와 대화할 수 있어요. *(안내 페이지: `https://ottline.app/ai/connect`)*
  > - **원격 연결 주소**: `https://ottline.app/mcp`
  > - **내 상황에 맞는 3가지 연결 방법**:
  >   1. **이 브라우저에 기록이 있다면**: **‘이 브라우저의 내 타임라인 바로 연결하기’**를 눌러 코드 입력 없이 바로 연결해요(로컬 전용 상태라면 **‘이 브라우저의 기록을 동기화하고 연결하기’**로 이 브라우저의 기록과 수정 이력을 먼저 동기화해요).
  >   2. **ottline이 처음이라면**: **‘새 타임라인 만들기’**를 눌러 가입 없이 새 타임라인과 **8자리 `기록 연결 코드`**를 먼저 만들어요. 같은 브라우저에서만 기록할 거라면 바로 연결을 마쳐도 되고, **PC에서 새 타임라인을 만든 뒤 휴대폰 앱이나 다른 브라우저에서 이어 쓸 사람(또는 시크릿 창을 닫을 예정인 경우)은 승인 완료 전(`새 타임라인이 준비됐어요` 단계)에 `코드 복사` 또는 `복구 카드 저장`으로 8자리 코드를 미리 보관**해 둘 수 있어요(승인 창이 열려 있는 동안에는 그 창의 `내 공간`에서도 다시 확인할 수 있어요).
  >   3. **다른 기기(모바일·데스크톱 앱)에서 쓰고 있다면**: **‘다른 기기에 쓰던 기록 연결 코드가 있어요’**를 펼쳐 기존 기기 `내 공간`의 8자리 `기록 연결 코드`를 입력하고 **‘코드로 연결하기’**를 눌러요.
  > - **읽기 전용 및 동의 기본값**: 연결된 AI는 기본적으로 **작품, 상태, 느낌, 플랫폼과 날짜(감상일)**만 읽을 수 있어요. **`메모·장소·상황도 포함하기`**는 기본 해제이며 직접 허용할 때만 제공돼요. 외부 AI는 기록을 추가하거나 바꿀 수 없고, 남기고 싶은 작품은 ottline에서 직접 **‘기록 남기기’**를 눌러 저장해요.
  > - **언제든 연결 해제**: **`내 공간 → 연결된 기기`**에서 연결을 끊으면 해당 AI의 조회와 토큰 갱신이 즉시 중단되며, 내 기록은 그대로 유지돼요.

- **English (`en`) guide draft**
  > **Use your timeline with AI (`ottline`)**
  > In Claude or another AI client that supports remote connections, add the address below to read your synced movie, series, and book records during a chat. *(Connection page: `https://ottline.app/en/ai/connect`)*
  > - **Remote connection address**: `https://ottline.app/mcp`
  > - **Three ways to connect**:
  >   1. **Already logging in this browser**: Select **Connect my timeline from this browser** to approve without typing a code (if your records are local-only, select **Sync this browser’s records and connect** to sync your records and edit history first).
  >   2. **New to ottline**: Select **Create a new timeline** to create an empty timeline and an **8-character record connection code** with no sign-up. If you’ll keep recording in this browser, you can finish right away; **if you’re creating a new timeline on PC (or in a private window) and plan to continue on your phone or in another browser, copy the 8-character code (`Copy code`) or save a recovery card (`Save recovery card`) on the “Your new timeline is ready” step before finishing approval** (while that window stays open, you can also check it in **My space**).
  >   3. **Using another device or native app**: Open **I have a record connection code from another device**, enter the 8-character record connection code from **My space**, and select **Connect with a code**.
  > - **Read-only access and consent defaults**: By default, connected AI apps can read only **titles, status, ratings, platforms, and dates**. **Include notes, places, and occasions** is unchecked by default and shared only when you turn it on. Connected AI apps cannot create or edit records—open ottline and select **Keep this record** to save anything new.
  > - **Disconnect any time**: Remove the AI entry under **My space > Connected devices** to revoke access and refresh tokens immediately while keeping all of your records intact.

### 1-3. 기록이 없는 사용자(`0편`)의 첫 기록 귀환 안내

> 실제 Web 구현 기준(`PR #233` · `PR #332` · `PR #334`, [`apps/web/app/[locale]/ai/first-record/page.tsx`](../../apps/web/app/%5Blocale%5D/ai/first-record/page.tsx) · [firstRecordCopy.ts](../../apps/web/lib/ai/firstRecordCopy.ts#L5-L64)): 조건 없는 조회로 실제 0편(`empty_timeline`)일 때만 **‘첫 기록 남기러 가기’**(`Leave your first record`) 링크 노출 → `/ai/first-record` 또는 `/en/ai/first-record`에서 연결된 브라우저 타임라인을 확인한 뒤 **‘작품 골라 첫 기록 남기기’**(`Choose a title to record`)로 기록 초안 진입.

- **한국어 (`ko`)**:
  - **승인한 바로 그 브라우저인 경우 (`ready`)**: AI 응답이나 위젯의 **‘첫 기록 남기러 가기’**를 눌러 열린 화면에서 이 브라우저가 AI에 연결한 타임라인과 이어진 것이 확인되면, **‘작품 골라 첫 기록 남기기’**에서 영화·시리즈·책 한 편을 찾아 **‘기록 남기기’**를 눌러 저장해요. 저장한 뒤 사용하던 AI 대화에서 다시 조회하면 방금 남긴 기록을 바로 읽을 수 있어요.
  - **휴대폰 앱 내 브라우저 등 다른 브라우저에서 원래 코드가 있는 경우 (`paired_by_code`)**: 첫 기록 화면(`/ai/first-record`)의 **‘원래 승인할 때 확인한 기록 연결 코드가 있어요’**에서, 입력 전에 원래 AI를 승인하던 화면·그때 저장한 `복구 카드`·또는 아직 열려 있는 승인 창의 `내 공간`에서 확인한 8자리 코드인지 먼저 확인(**‘원래 AI를 승인할 때 확인한 코드예요.’**)하고 **‘코드로 타임라인 연결하기’**로 직접 연결할 수 있어요. **원래 승인한 타임라인의 코드가 맞을 때만** 첫 기록을 남긴 뒤 재연결 없이 같은 대화에서 바로 다시 조회할 수 있어요. 다른 타임라인의 코드였거나 원래 타임라인인지 확인되지 않은 상태에서는 같은 대화에서 바로 조회되지 않으므로, 사용하던 AI의 연결 설정에서 `ottline`을 원하는 타임라인으로 다시 연결해 주세요.
  - **원래 코드가 없거나 어느 코드인지 확실하지 않은 경우**: 첫 기록 화면의 **‘원래 코드가 없거나 어느 코드인지 확실하지 않아요’** 안내에 따라, 지금 사용 중인 휴대폰의 AI 연결 설정에서 `ottline`을 해제한 뒤 다시 연결(승인)해 주세요. 휴대폰에 이미 열려 있는 타임라인이나 미동기화 기록이 있으면 그 타임라인(또는 `내 공간`의 코드)을 선택할 수 있고, 새 타임라인을 만들면 승인 화면에서 받은 새 8자리 `기록 연결 코드`를 보관해 다른 창에서 열린 첫 기록 화면에 입력하거나 승인한 브라우저에서 첫 기록을 남길 수 있어요. *(기기를 해제한 뒤 아직 동기화되지 않은 기록이 남아 있다면 `내 공간`에서 원래 타임라인을 다시 연결해 이어서 볼 수 있어요.)*
- **English (`en`)**:
  - **Same browser where you approved (`ready`)**: Select **Leave your first record** in the AI response or widget. When ottline confirms this browser is linked to the timeline you connected to your AI, select **Choose a title to record**, save one movie, series, or book with **Keep this record**, and ask the same AI chat to read your timeline again.
  - **Another browser or mobile in-app browser with your original code (`paired_by_code`)**: On the first-record screen (`/en/ai/first-record`), under **I have the record connection code from my original approval**, first confirm that the 8-character code came from your original AI approval screen, the recovery card you saved then, or **My space** in that still-open approval window (**This is the code from my original AI approval.**), and connect directly with **Connect timeline with code**. **The same AI chat can read your saved first record without reconnecting only if that code came from your originally approved timeline.** If it belongs to a different timeline or the original timeline cannot be confirmed, it won’t appear in that chat automatically—reconnect `ottline` to the timeline you want in your AI’s connection settings.
  - **No original code or not sure which code it is**: Following **I don’t have the original code or I’m not sure**, open your AI’s connection settings on your phone, disconnect `ottline`, and reconnect (re-approve) it. If your phone already has an open timeline or unsynced records, choose that timeline (or its code in **My space**); if you create a new timeline, save the new 8-character record connection code from the approval screen to enter if the first-record link opens in another window, or save your first record in the browser you approved from. *(If this device was disconnected with unsynced records waiting, reconnect your original timeline in **My space** to see them again.)*

### 1-4. [과거 자료 · `1.0.3` 당시 기록] ChatGPT용 ottline 초기 공개 초안 (현재 홍보 재사용 금지 — 현행 `1.1.0` 안내 참조)

> **현재 운영 기준 (`1.1.0`, `2026-12-19 22:27 KST` 공식 게시 · `Web/API 41e8129`~) — 이전 문구 재사용 금지**:
> 현재 홍보·스토어·외부 안내에는 아래 `1.0.3` 당시 초안을 재사용하지 않고 **[현재 한국어 안내 (`https://ottline.app/ai/connect`)](https://ottline.app/ai/connect)**와 **[영문 안내 (`https://ottline.app/en/ai/connect`)](https://ottline.app/en/ai/connect)**(서비스 소개: [`/about`](https://ottline.app/about) · [`/en/about`](https://ottline.app/en/about), 구현 원문: [`ko.json`](../../apps/web/messages/ko.json) · [`en.json`](../../apps/web/messages/en.json))를 따릅니다.
> - **`1.1.0` 현행 범위 ([#244](https://github.com/chawon/ott/issues/244))**: 공용 3갈래 연결·빈 타임라인 첫 기록 귀환을 지원하며, **메모·장소·상황은 기본 제외되고 사용자가 승인 화면에서 `메모·장소·상황도 포함하기`(`Include notes, places, and occasions`)를 직접 선택한 경우에만 공유**됩니다.
>   - **KO 현행 (`AiConnect.chatgptAccess`)**: `ChatGPT는 읽기 전용으로 작품명·연도·종류·표지·상태·느낌·플랫폼·감상일을 확인해요. 메모·장소·상황은 기본적으로 제외돼요. 승인 화면에서 ‘메모·장소·상황도 포함하기’를 선택한 경우에만 공유돼요.`
>   - **EN 현행 (`AiConnect.chatgptAccess`)**: `ChatGPT has read-only access to titles, years, media types, covers, statuses, feelings, platforms, and dates. Notes, places, and occasions are off by default. They’re shared only if you select “Include notes, places, and occasions” on the approval page.`
> - **과거 기록 보존 목적**: 아래 `1-4`, `1-4-1`, `1-4-2` 본문은 `2026-12-19 15:43 KST` `1.0.3` 최초 게시([디렉터리](https://chatgpt.com/plugins/plugin_asdk_app_69e47fae02948191b2d0187c2d7939ec)) 직후 `17:03:55 KST` Web `ece9f67`([#261](https://github.com/chawon/ott/issues/261)) 배포 시점의 이력 대조용 과거 자료로만 보존합니다.

- **한국어 (`ko`)**
  > **ChatGPT용 ottline (`1.0.3`)**
  > ChatGPT에서 `ottline`을 열고 연결하면 동기화된 내 영화·시리즈·책 기록을 바탕으로 이미 본 작품을 빼고 다음 볼 작품이나 읽을 책을 추천받을 수 있어요. *(안내: [ChatGPT 디렉터리에서 보기](https://chatgpt.com/plugins/plugin_asdk_app_69e47fae02948191b2d0187c2d7939ec))*
  > - **연결 방법**: ChatGPT에서 ottline을 열고 최근 기록이나 추천을 요청하면 **`ottline 승인 화면`**이 열려요. 기록이 있는 기기의 `내 공간`이나 보관해 둔 `복구 카드`에서 확인한 **`기록 연결 코드`**를 **`ottline 승인 화면`**에 입력해 주세요(ChatGPT 대화창에는 코드를 입력하지 않아요). 승인 화면·대화·위젯은 브라우저 언어에 맞춰 한국어·영어로 전환돼요.
  > - **읽기 전용 · 기본 정보만 공유**: 작품명, 연도, 종류, 상태, 세 가지 느낌, 플랫폼, 감상일만 확인해요. **개인 감상 메모와 장소·상황은 전달되지 않아요.** 새 기록은 ottline에서 직접 **‘기록 남기기’**를 눌러 저장하고, 연결은 **`내 공간 → 연결된 기기`**에서 언제든 해제할 수 있어요.

- **English (`en`)**
  > **ottline for ChatGPT (`1.0.3`)**
  > Open `ottline` in ChatGPT to read your synced movie, TV series, and book records and ask what to watch or read next without repeating titles you already finished. *([Open in ChatGPT directory](https://chatgpt.com/plugins/plugin_asdk_app_69e47fae02948191b2d0187c2d7939ec))*
  > - **How to connect**: Open ottline in ChatGPT and ask for your recent records or recommendations to open the **ottline approval page**. Enter the **record connection code** from **My space** or your saved **recovery card** on the **ottline approval page** (never paste the code into ChatGPT chat). Approval screens, responses, and widgets switch automatically between Korean and English.
  > - **Read-only and basic fields only**: ChatGPT can read titles, release years, media types, statuses, feelings, platforms, and dates. **Personal notes, places, and occasions are not shared.** Open ottline and select **Keep this record** to save anything new, and disconnect anytime under **My space → Connected devices**.

#### 1-4-1. [과거 자료 · `1.0.3` / `Web ece9f67` 당시] 서비스 소개(`/about` · `/en/about` · `llms.txt`) `06`번 카드 초기 교체 기록

2026년 12월 19일 제품 오너 확정(**안 A**)과 제품 기획 문구 확정안([`#261` 댓글](https://github.com/chawon/ott/issues/261#issuecomment-7863246770): 앱 주체 구별·`ottline 승인 화면` 코드 입력 위치 명시·중복 제거 및 영상/책 대칭)을 `12/19 17:03:55 KST` Web `ece9f67`에 1차 반영했던 과거 기록입니다. `/about`과 `/en/about`의 `#platforms` `06`번 카드(`토스 인앱` / `Toss in-app`)를 **ChatGPT용 ottline(`1.0.3`)**으로 1:1 교체하고 소개 페이지에서 토스 인앱 링크를 내렸으며, 당시에는 [#244](https://github.com/chawon/ott/issues/244) `1.1.0` 게시 이전이라 `1.0.3` 범위만 기재했습니다. 같은 날 `41e8129` 배포 및 `22:27 KST` `1.1.0` 공식 게시 이후 현재 서비스 소개 문구는 [`https://ottline.app/about`](https://ottline.app/about) · [`https://ottline.app/en/about`](https://ottline.app/en/about)의 선택 동의 기준(`메모·장소·상황은 직접 동의한 경우에만 공유돼요` / `Notes, places, and occasions are shared only if you opt in.`)으로 갱신되었습니다.

| 위치 / 키 | 한국어 (`ko`) | 영어 (`en`) | 비고 |
| --- | --- | --- | --- |
| `06`번 카드 제목 (`About.platformChatgptTitle`) | `ChatGPT용 ottline` | `ottline for ChatGPT` | [about/page.tsx:180-192](../../apps/web/app/%5Blocale%5D/about/page.tsx) |
| `06`번 카드 설명 (`About.platformChatgptDesc`) | `ChatGPT에서 ottline을 열고, ottline 승인 화면에 기록 연결 코드를 입력하면 내 타임라인을 바탕으로 다음 볼 작품이나 읽을 책을 물어볼 수 있어요. 읽기 전용으로 기본 기록만 확인하며 메모·장소·상황은 전달되지 않아요.` | `Open ottline in ChatGPT and enter your record connection code on the ottline approval page to ask what to watch or read next from your timeline. Read-only access to basic records—notes, places, and occasions are not shared.` | 당시 공개판 `1.0.3` 기준 기록 *(현재 `1.1.0`은 선택 동의 반영)* |
| `06`번 카드 주 버튼 (`About.platformChatgptLink`, 외부 링크) | `ChatGPT에서 열기` | `Open in ChatGPT` | `https://chatgpt.com/plugins/plugin_asdk_app_69e47fae02948191b2d0187c2d7939ec` |
| `06`번 카드 보조 버튼 (`About.platformChatgptGuideLink`, `IntlLink`) | `AI 연결 안내` | `AI connection guide` | `/ai/connect` (EN `/en/ai/connect`) |
| `About.description` (`ko.json:582` · `en.json:582`) | `ottline(오티티라인)은 넷플릭스·티빙·디즈니+ 등 OTT 시청 기록과 영화·드라마·책 독서 기록을 가입 없이 비공개 타임라인에 모으는 무료 기록 서비스예요. 웹과 설치형 PWA, iPhone·iPad·macOS·Android·Windows 앱에서 같은 기록을 이어 쓰고, ChatGPT용 ottline을 연결해 다음 볼 작품이나 읽을 책도 추천받아 볼 수 있어요.` | `ottline is a free, private-first personal timeline for OTT watch history, movies, TV series, and books—with no mandatory sign-up or star-rating pressure. Start on the web, continue across the installable PWA, iPhone, iPad, macOS, Android, and Windows apps, and connect ottline in ChatGPT for recommendations from your timeline.` | `SoftwareApplicationJsonLd`([about/page.tsx:197-200](../../apps/web/app/%5Blocale%5D/about/page.tsx))에 공통 사용 |
| `apps/web/public/llms.txt:6` | `ottline은 한국어와 영어로 제공되며 Web, 설치형 PWA, Android, iPhone·iPad(iOS/iPadOS), macOS, Windows, 브라우저 확장에서 같은 기록 흐름을 이어가고, 공식 디렉터리의 ChatGPT용 ottline(ottline 승인 화면에서 기록 연결 코드 입력)과 원격 MCP 연결로 읽기 전용 조회·추천을 지원합니다.` | — | 해당 문서의 기존 종결형(`~합니다`) 유지, 토스 인앱 제거 |

- **구현 주의**: `apps/web/lib/store-acquisition.mjs:82`(`TossApp|apps-in-toss`)는 토스 인앱 WebView 내 스토어 배너 억제 로직이므로 그대로 유지합니다. 외부 링크에는 `기록 연결 코드`나 계정·기기 식별자를 붙이지 않습니다.
- **네이티브 후속 검토 후보 (`#261` 범위 외, 본부·네이티브 차기 릴리스 검토용)**: 아래 3개 네이티브 서비스 소개 파일에도 `토스 인앱` / `토스 미니앱` 표기가 남아 있습니다.
  - [SubScreens.swift](../../apps/ios-native/Sources/OttlineApp/UI/Screens/SubScreens.swift) (`L2151`)
  - [MacSecondaryPages.swift](../../apps/macos-native/Sources/OttlineMacApp/UI/MacSecondaryPages.swift) (`L948-965`)
  - [InfoPagesContent.cs](../../apps/windows-native/src/Ottline.Core/Domain/InfoPagesContent.cs) (`L451, L463, L502, L514`)

#### 1-4-2. [과거 자료 · `1.0.3` / `Web ece9f67` 당시] AI 연결 안내(`/ai/connect` · `/en/ai/connect`) 초기 두 경로 기록

`12/19 17:03:55 KST` Web `ece9f67` 배포 당시 [`apps/web/app/[locale]/ai/connect/page.tsx`](../../apps/web/app/%5Blocale%5D/ai/connect/page.tsx)에 적용했던 `1.0.3` 기준 초기 두 경로 기록입니다. 같은 날 `41e8129` 배포 및 `22:27 KST` `1.1.0` 공식 게시 이후 현재 운영 문구는 **[현재 한국어 안내 (`https://ottline.app/ai/connect`)](https://ottline.app/ai/connect)**와 **[영문 안내 (`https://ottline.app/en/ai/connect`)](https://ottline.app/en/ai/connect)**(`메모·장소·상황은 기본적으로 제외 · 승인 화면에서 직접 선택한 경우에만 공유`)로 대체되었습니다.

| 영역 | 한국어 (`ko`, 해요체) | 영어 (`en`, `sentence case`) |
| --- | --- | --- |
| 페이지 제목 (`h1`) | `AI와 내 타임라인 연결하기` | `Use your timeline with AI` |
| 도입 안내 | `사용하는 AI 환경에 맞는 방법으로 ottline 타임라인을 읽기 전용으로 연결할 수 있어요.` | `Connect your ottline timeline in read-only mode using the method that fits your AI app.` |
| **1. ChatGPT용 ottline** (`1.0.3` 당시 기록) | **제목**: `ChatGPT용 ottline`<br>**연결 방법**: `ChatGPT에서 ottline을 열고 최근 기록이나 추천을 요청하면 ottline 승인 화면이 열려요. 기록이 있는 기기의 ‘내 공간’이나 보관해 둔 복구 카드에서 확인한 기록 연결 코드를 ottline 승인 화면에 입력해 주세요.`<br>**공유 범위**: `읽기 전용으로 작품명·연도·종류·상태·세 가지 느낌·플랫폼·감상일만 확인하며, 메모·장소·상황은 전달되지 않아요.`<br>**링크 버튼**: `ChatGPT에서 열기` (`https://chatgpt.com/plugins/plugin_asdk_app_69e47fae02948191b2d0187c2d7939ec`) | **Title**: `ottline for ChatGPT`<br>**How to connect**: `Open ottline in ChatGPT and ask for your recent records or recommendations to open the ottline approval page. Enter the record connection code from My space or your saved recovery card on the ottline approval page.`<br>**Shared scope**: `Read-only access covers titles, years, media types, statuses, feelings, platforms, and dates. Notes, places, and occasions are not shared.`<br>**Action link**: `Open in ChatGPT` (`https://chatgpt.com/plugins/plugin_asdk_app_69e47fae02948191b2d0187c2d7939ec`) |
| **2. 원격 MCP 주소로 연결** (`{endpoint}`) | **제목**: `원격 MCP 주소로 연결`<br>**연결 방법**: `원격 MCP 연결을 직접 추가할 수 있는 AI 앱에서는 아래 주소를 입력해 주세요. 이어서 열리는 ottline 승인 화면에서 연결할 타임라인과 읽기를 허용할 범위를 고를 수 있어요.`<br>**주소 표시**: `{endpoint}` (`https://ottline.app/mcp`) | **Title**: `Connect with a remote MCP URL`<br>**How to connect**: `In AI apps where you can add a remote MCP connection yourself, enter the address below. On the ottline approval page that opens, choose which timeline to connect and what it may read.`<br>**Address**: `{endpoint}` (`https://ottline.app/mcp`) |
| 공통 하단 보호·해제 안내 | `AI 연결은 모두 읽기 전용이에요. 새 기록은 ottline에서 직접 ‘기록 남기기’로 저장하고, 연결은 언제든 ‘내 공간 → 연결된 기기’에서 해제할 수 있어요.` | `All AI connections are read-only. Save new records in ottline with ‘Keep this record’, and disconnect anytime under My space → Connected devices.` |

---

## 2. Claude 공식 커넥터 디렉터리 제출 시트 (`#242`)

`12월 11일(금)` 본부 운영 인수(`88d3bd6`), `12월 12일(토)` 운영 Claude 1시간+ 재조회 실연결 확인, **`12월 20일(일)` PC 새 Chrome 시크릿 및 휴대폰 Claude 앱 내 임베디드 Chrome 실기기 점검(`#330` · `#328`, `Web 9706239` · `API 41e8129`) 통과**를 마친 뒤, **`2026년 12월 20일 20:37 KST`** 채널 소유자가 [`https://claude.ai/directory/manage`](https://claude.ai/directory/manage)에서 공식 제출을 완료했습니다(현재 심사 대기 중).

### 2-1. 포털 제출 메타데이터 기록 (`2026-12-20 20:37 KST` 제출 완료)

| 포털 항목 | 제한 / 규격 | 실제 제출값 (EN · 포털 기본) | 한국어 대조 · 병기 안내 (KO) | 확인 결과 |
| --- | --- | --- | --- | --- |
| **Display Name** | 브랜드명 | `ottline` | `ottline (오티티라인)` *(설명 하단 병기)* | `7자` |
| **URL Slug** | 게시 후 불변 | `ottline` | `ottline` | `7자` |
| **Tagline** | **포털 최대 `200자`** | `Read your movie, TV series, and book timeline in Claude to ask what to watch or read next.` | `영화·시리즈·책 감상 타임라인으로 대화하는 ottline (오티티라인)` | EN **`90 / 200자`** |
| **Category** | 디렉터리 분류 | `Media & Entertainment` | 미디어·엔터테인먼트 | 공식 카테고리 선택 |
| **Remote MCP URL** | `Streamable HTTP` HTTPS | `https://ottline.app/mcp` | `https://ottline.app/mcp` | 라이브 읽기 전용 도구 1개(`timeline.list_recent_logs`, 쓰기 0개) 캡처 통과 |
| **Authentication** | OAuth 2.0/2.1 PKCE | `Always required` · `Dynamic Client Registration` (RFC 7591) · 관리자 가이드 `https://ottline.app/en/ai/connect` | 동일 | `401 WWW-Authenticate` `resource` 완전 일치 |
| **Author & Author URL** | 작성자 + 고정 UTM (PII 0건) | `chawon lee` — `https://ottline.app/?utm_source=claude&utm_medium=ai_directory&utm_campaign=ai_directory_claude` | 동일 (`ko` 자동 협상) | 고정 UTM 접수 확인 |
| **Company / Website** | 운영 주체 | `ottline` / `https://ottline.app` | 동일 | — |
| **Documentation URL** | 공개 연결 안내 | `https://ottline.app/en/ai/connect` | `https://ottline.app/ai/connect` | 공개 확인 |
| **Privacy Policy URL** | 공개 정책 | `https://ottline.app/privacy` | `https://ottline.app/privacy` | 공개 확인 |
| **Support Contact** | 운영 지원 | `contact@ottline.app` | `contact@ottline.app` | — |
| **Brand Icon** | 파비콘 기본 권장 | 서버 기본 파비콘 자동 연동 *(보조 자산: [app-icon-512.png](../../apps/web/public/brand/v2/app-icon-512.png) · [app-icon.svg](../../apps/web/public/brand/v2/app-icon.svg))* | 동일 | 포털 권장 기본값 적용 |

### 2-2. 포털 Full Description (`<= 2,000자`)

- **EN (`1,429자`, 실제 제출본)**:
  ```text
  ottline is a personal timeline for the movies, TV series, and books you watch and read. Connect ottline to Claude so you can talk about your taste and get recommendations without re-explaining what you have already watched or read.

  What you can do in Claude
  - Browse recent movie, series, and book records with titles, release years, media types, statuses (watched, watching, want to watch / read, reading, want to read), qualitative reactions, platforms, and dates.
  - Filter by media type, status, or streaming platform—and optionally by place or occasion when you grant additional context access.
  - Ask Claude for what to watch or read next while skipping titles you already finished, or pick from your saved watchlist and reading list.
  - New to ottline? Start a new timeline right from the connection screen with no sign-up required, save your connection code, and open ottline to leave your first record.

  Privacy and read-only control
  - Read-only by design: Claude cannot create, edit, or delete your timeline. Whenever you want to save a recommended title, open ottline and choose Keep this record yourself.
  - Notes, places, and occasions stay off by default and are shared only if you explicitly enable them during approval.
  - Disconnect any time under My space > Connected devices in ottline to revoke access and refresh tokens immediately.

  Available in English and Korean (ottline · 오티티라인 — 영화·시리즈·책 감상 및 독서 기록 타임라인).
  ```

- **KO (`667자`, 한국어 안내·소개 대조용)**:
  ```text
  ottline (오티티라인)은 내가 본 영화·시리즈와 읽은 책을 한곳에 모아두는 개인 감상 타임라인이에요. Claude에 ottline을 연결하면 이미 본 작품을 매번 설명하지 않고도 내 취향에 맞는 영화 추천과 독서 기록 대화를 나눌 수 있어요.

  Claude에서 할 수 있는 일
  - 최근 남긴 영화·시리즈·책 기록을 작품명, 연도, 매체, 상태(봤어요·보는 중·보고 싶어요 / 읽었어요·읽는 중·읽고 싶어요), 세 가지 느낌(최고예요·볼만해요·아쉬워요 / 인생책·무난해요·아쉬워요), 플랫폼, 날짜와 함께 불러와요.
  - 매체·상태·플랫폼별로 걸러 보거나, 추가 동의를 켠 경우 장소·상황·메모 맥락까지 참고해 다음 볼 영화나 읽을 책을 물어볼 수 있어요.
  - ottline이 처음이어도 연결 화면에서 ‘새 타임라인 만들고 바로 연결하기’로 코드 없이 시작해 첫 기록을 남길 수 있어요.

  읽기 전용 보호와 연결 해제
  - 읽기 전용 연결이라 대화 중 원치 않는 작품이 내 타임라인에 자동 저장되지 않아요. 남기고 싶은 작품은 ottline에서 직접 ‘기록 남기기’로 깔끔하게 보관해요.
  - 메모·장소·상황은 기본 해제이며 직접 허용할 때만 공유돼요.
  - 언제든 ottline의 ‘내 공간 → 연결된 기기’에서 연결을 해제해 접근과 갱신을 즉시 중단할 수 있어요.
  ```

### 2-3. 검색어(ASO), 캡처 4컷(`>= 1000px` PNG) 및 심사 체크리스트

- **핵심 검색어(ASO)**:
  - **EN**: `movie`, `movies`, `tv series`, `book`, `books`, `watchlist`, `reading log`, `reading list`, `media tracker`, `what to watch`, `what to read`, `personal timeline`, `recommendations`
  - **KO**: `오티티라인`, `영화 추천`, `책 추천`, `드라마 추천`, `독서 기록`, `영화 기록`, `시청 기록`, `보고 싶은 영화`, `읽고 싶은 책`, `인생책`, `취향 분석`, `감상 타임라인`
- **제출용 실연결 스크린샷 4컷 (`1000px` 이상 PNG · 합성 데모 계정 사용, 실제 개인 기록·토큰·코드 노출 금지)**:
  1. **컷 1 — OAuth 3갈래 승인 화면**: `https://ottline.app/ai/oauth/authorize`에서 기본 읽기 범위, `Include notes, places, and occasions` 기본 해제, 3가지 연결 방법 노출.
  2. **컷 2 — 기시청 제외 추천 대화**: Claude 대화창에서 `timeline.list_recent_logs` 실행 후 영화·시리즈·책 기록 요약(위젯 포함)과 이미 본 작품을 제외한 새 추천 응답.
  3. **컷 3 — `0편` 빈 타임라인 첫 기록 유도**: 빈 합성 계정 조회 시 `Your timeline is empty` 및 **`Leave your first record`**(`첫 기록 남기러 가기`) 링크 노출 → `/en/ai/first-record` 또는 `/ai/first-record` 이동.
  4. **컷 4 — 첫 기록 저장 후 재조회 및 해제 안내**: ottline에서 명시적 `Keep this record`(`기록 남기기`)로 1편 저장한 뒤 같은 Claude 대화에서 해당 작품이 즉시 조회되는 화면 + `My space > Connected devices` 해제 경로.
- **제출 전 게이트 확인표**:
  - [x] 소유자 유료 Claude 계정(Pro/Max/Team/Enterprise)의 `claude.ai/directory/manage` 접근 및 웹·모바일 실연결 확인 환경 기록 (`12/20`, `Web 9706239` · `API 41e8129` PC Chrome 시크릿 + 휴대폰 Claude 앱 임베디드 Chrome `#330`·`#328` 통과)
  - [x] 운영 배포 후 `https://ottline.app/mcp`의 `401 WWW-Authenticate` 메타데이터, OAuth 토큰 회전 갱신, 해제 후 `401`/`invalid_grant` 실응답 확인
  - [x] 포털 비공개 심사란에만 전용 합성 계정(`Demo-Main`, 실개인 기록 `0건`) 접속 정보와 단계별 재현 안내 입력 완료 (`2026-12-20 20:37 KST`, Git 저장소 커밋 금지 준수)
  - [ ] 보완 요청 · 승인일 · 실제 디렉터리 공개 URL을 [#242](https://github.com/chawon/ott/issues/242)에 각각 분리 기록 후 [#226](https://github.com/chawon/ott/issues/226)에 인계 *(승인 전까지 공식 등재 표기 비노출 유지)*

---

## 3. 공식 MCP Registry 게시 기록과 무료 카탈로그 점검표 (#243 · #226)

### 3-1. Official MCP Registry에 게시한 `server.json` (#243)

2026년 12월 13일 17:36 KST에 `app.ottline/ottline` 버전 `0.1.0`을 게시했습니다. [Registry 최신 항목](https://registry.modelcontextprotocol.io/v0.1/servers/app.ottline%2Fottline/versions/latest)과 [검색 결과](https://registry.modelcontextprotocol.io/v0.1/servers?search=app.ottline%2Fottline)에서 `active`와 `isLatest=true`, 원격 주소 및 캠페인 링크를 확인했습니다. 아래 설정은 게시 시점의 서버 정보와 일치합니다.

```json
{
  "$schema": "https://static.modelcontextprotocol.io/schemas/2025-12-11/server.schema.json",
  "name": "app.ottline/ottline",
  "title": "ottline",
  "description": "Read your synced movie, series, and book timeline from ottline with OAuth 2.1.",
  "version": "0.1.0",
  "websiteUrl": "https://ottline.app/?utm_source=mcp_registry&utm_medium=ai_directory&utm_campaign=ai_directory_mcp_registry",
  "remotes": [
    {
      "type": "streamable-http",
      "url": "https://ottline.app/mcp"
    }
  ]
}
```

#### 게시 후 관리

- [도메인 소유권 확인](https://github.com/chawon/ott/issues/243#issuecomment-7669070892)에 사용한 `ottline.app` 루트의 `v=MCPv1` TXT 레코드를 유지합니다. 인증용 개인 키는 문서와 작업 로그에 남기지 않습니다.
- 서버 버전을 올릴 때 [운영 코드](../../apps/web/lib/ai/mcpServer.ts#L37)와 `server.json`의 버전을 함께 바꾸고, 게시 후 최신 항목에서 버전과 주소를 대조합니다.

### 3-2. 오픈 카탈로그 순차 등록 절차 및 한·영 소개 문안 (`#243`)

| 순서 | 채널 | 공식 절차 및 운영 특성 (`2026-12` 기준) | 사용할 Website URL (고정 UTM · PII 0건) | 추적 기록 항목 |
| --- | --- | --- | --- | --- |
| **1** | **Official MCP Registry** | [0.1.0 게시 완료](https://github.com/chawon/ott/issues/243#issuecomment-7669070892) | `https://ottline.app/?utm_source=mcp_registry&utm_medium=ai_directory&utm_campaign=ai_directory_mcp_registry` | [공개 항목](https://registry.modelcontextprotocol.io/v0.1/servers/app.ottline%2Fottline/versions/latest) · 12월 13일 17:36 KST |
| **2** | **Glama** (`glama.ai`) | 자동 색인과 연결 검사 결과를 확인한 뒤 미등재 시 무료 제출 경로를 점검합니다. | `https://ottline.app/?utm_source=glama&utm_medium=ai_directory&utm_campaign=ai_directory_glama` | 색인 확인일 · 스캔 통과 여부 · 공개 URL |
| **3** | **Smithery** (`smithery.ai`) | 자동 색인 여부와 무료 등록 경로를 확인합니다. | `https://ottline.app/?utm_source=smithery&utm_medium=ai_directory&utm_campaign=ai_directory_smithery` | 반영일 · 공개 URL |
| **4** | **PulseMCP** (`pulsemcp.com`) | 자동 색인 여부와 무료 등록 경로를 확인합니다. | 별도 링크를 지정할 수 있는지 먼저 확인합니다. | 반영일 · 공개 URL |

[12월 13일 무료 등록 원칙](https://github.com/chawon/ott/issues/243#issuecomment-7669178750)에 따라 유료 제출이 필요한 MCP.so는 대상에서 제외했습니다. 자동 색인된 페이지가 Registry의 원래 링크를 그대로 사용하면 `mcp_registry`로 집계될 수 있습니다. 카탈로그별 출처는 공개 페이지의 실제 링크와 유입 값이 일치할 때만 구분합니다.

#### 무료 카탈로그용 소개

- **EN** · Ask your AI for recommendations based on the movies, series and books in your ottline timeline. The connection is read-only. Notes, places and occasions are shared only if you opt in. You can start a new timeline without a code or connect an existing one.
- **KO** · ottline(오티티라인)에 기록한 영화·시리즈·책을 바탕으로 AI에 추천을 요청해 보세요. AI는 기록을 읽을 수만 있어요. 메모·장소·상황은 직접 허용할 때만 제공해요. 코드 없이 새 타임라인을 시작하거나 기존 타임라인을 연결할 수 있어요.

### 3-3. 카탈로그 등재 · 공식 디렉터리 · 실클라이언트 지원 구분 기록표

> **사실 표기 원칙 (`#243` · `marketing-operations.md`)**: 카탈로그 등재는 공식 제휴나 클라이언트 기본 탑재를 의미하지 않습니다. 아래 표의 **‘실제 연결·조회 확인 환경’** 칸은 실제 검증을 완료한 클라이언트·OS·날짜만 기록합니다.

| 클라이언트 / 채널 | 구분 | 등록·심사 상태 (`12/20` 기준) | 실제 연결·조회 확인 환경 | 공개 URL / 비고 |
| --- | --- | --- | --- | --- |
| **ChatGPT용 ottline** | 공식 디렉터리 | **`Published` (`1.0.3` `12/19 15:43 KST` [#227](https://github.com/chawon/ott/issues/227) · `1.1.0` `12/19 22:27 KST` [#244](https://github.com/chawon/ott/issues/244) 완료)** | `1.0.3` 실연결·조회(`b1b71a9`) 및 `1.1.0` 공용 연결·선택 동의·첫 기록 동선(`41e8129`) 운영 게시 확인 완료 | [공식 디렉터리](https://chatgpt.com/plugins/plugin_asdk_app_69e47fae02948191b2d0187c2d7939ec) |
| **Claude** | 공식 디렉터리 + 커스텀 커넥터 | **`Submitted / Under Review` (`2026-12-20 20:37 KST` 공식 제출 완료, [#242](https://github.com/chawon/ott/issues/242))** | `12/11` 운영 배포(`88d3bd6`) · `12/12` 1시간+ 재조회 · **`12/20` `Web 9706239` · `API 41e8129` PC Chrome 시크릿 + 휴대폰 Claude 앱 내 임베디드 Chrome (`#330` 첫 기록 저장·재조회, `#328` 연결 해제 후 로딩 종료·차단) 실기기 통과** | 커스텀 연결은 실연결 확인 기반 안내, 공식 등재는 승인·공개 URL 확인 후 표기 |
| **Official MCP Registry** | 오픈 카탈로그 | 12월 13일 버전 `0.1.0` 게시 (`status: active`) | `https://ottline.app/mcp` 미인증 요청 401 및 OAuth 메타데이터 200 확인 (`12/15` 외부 `mcpservers.org`·`contextdog.com` 자동 색인 확인) | [공개 항목](https://registry.modelcontextprotocol.io/v0.1/servers/app.ottline%2Fottline/versions/latest) |
| **Glama · Smithery · PulseMCP** | 오픈 카탈로그 | [무료 등재 확인 중](https://github.com/chawon/ott/issues/243#issuecomment-7669178750) | 개별 클라이언트에서 연결 여부는 미확인 | 공개 주소를 확인한 뒤 채널별로 기록 |
| **Perplexity · Grok · Mistral Le Chat · Raycast** | 외부 AI 클라이언트 | 미확인 | **미확인** *(클라이언트별 실제 원격 MCP 연결·조회 확인 전 지원 표기 금지)* | 확인 완료 클라이언트만 별도 기록 |
| **Google Gemini Connected Apps** | 개발자 프리뷰 콘솔 | **소유자 계정 프리뷰 자격·콘솔 확인 대기** ([#226](https://github.com/chawon/ott/issues/226)) | `developers.google.com/connected-apps` 및 `gemini.google.com/devmode` 확인 후 테스트 범위 확정 | 미개방 구간은 `12/11` 운영 `내 공간` 질문 복사로 즉시 대응 |

---

## 4. 고정 UTM 규격 및 분리 측정표 (`#226`)

### 4-1. 고정 UTM 규격표 (`PII · 연결 코드 · 계정/기기 식별자 · 토큰 0건`)

모든 외부 링크는 [AcquisitionAnalyticsQuery.java](../../apps/api/src/main/java/com/watchlog/api/service/AcquisitionAnalyticsQuery.java)와 [analytics.ts](../../apps/web/lib/analytics.ts)가 수집하는 표준 `utm_source`·`utm_medium`·`utm_campaign`만 사용하며, `Referer`가 비어 있는 AI 위젯·데스크톱 앱에서도 동일한 고정값으로 귀속됩니다.

| 전달 경로 | 고정 URL | `utm_source` | `utm_medium` | `utm_campaign` | 현행 `AcquisitionAnalyticsQuery` 귀속 참고 |
| --- | --- | --- | --- | --- | --- |
| **공용 MCP 텍스트·위젯 `0편` 첫 기록 귀환 (KO)** | `https://ottline.app/ai/first-record?utm_source=mcp_widget&utm_medium=ai_connector&utm_campaign=ai_first_record` | `mcp_widget` | `ai_connector` | `ai_first_record` | `PR #233` `paths.ts` 구현 일치 (`byCampaign=ai_first_record`, `bySource=mcp_widget`, `byChannel=referral`) |
| **공용 MCP 텍스트·위젯 `0편` 첫 기록 귀환 (EN)** | `https://ottline.app/en/ai/first-record?utm_source=mcp_widget&utm_medium=ai_connector&utm_campaign=ai_first_record` | `mcp_widget` | `ai_connector` | `ai_first_record` | `byLocale=en`으로 한·영 분리 집계 |
| **Claude 디렉터리 Website URL** | `https://ottline.app/?utm_source=claude&utm_medium=ai_directory&utm_campaign=ai_directory_claude` | `claude` | `ai_directory` | `ai_directory_claude` | `byChannel=ai_referral`, `bySource=claude`, `byCampaign=ai_directory_claude` |
| **Official MCP Registry Website URL** | `https://ottline.app/?utm_source=mcp_registry&utm_medium=ai_directory&utm_campaign=ai_directory_mcp_registry` | `mcp_registry` | `ai_directory` | `ai_directory_mcp_registry` | `bySource=mcp_registry`, `byCampaign=ai_directory_mcp_registry` (`byChannel=referral`) |
| **Glama 프로필 URL** | `https://ottline.app/?utm_source=glama&utm_medium=ai_directory&utm_campaign=ai_directory_glama` | `glama` | `ai_directory` | `ai_directory_glama` | `bySource=glama`, `byCampaign=ai_directory_glama` (`byChannel=referral`) |
| **Smithery 프로필 URL** | `https://ottline.app/?utm_source=smithery&utm_medium=ai_directory&utm_campaign=ai_directory_smithery` | `smithery` | `ai_directory` | `ai_directory_smithery` | `bySource=smithery`, `byCampaign=ai_directory_smithery` (`byChannel=referral`) |
| **PulseMCP** | 공개 주소 및 링크 편집 가능 여부 확인 대기 | 미정 | 미정 | 미정 | 전용 링크가 확인되기 전에는 별도 캠페인으로 집계하지 않습니다. |

> **집계 해석 주의**: 현행 `AcquisitionAnalyticsQuery.channelForKnownSource`는 `chatgpt`·`perplexity`·`claude`·`gemini`·`copilot` 5종만 `ai_referral`로 분류하고 `mcp_widget`과 오픈 카탈로그 출처는 `referral`로 분류합니다. 따라서 운영 보고 시에는 `byChannel` 합산에 의존하지 않고 **`byCampaign`과 `bySource` 각 행을 기준 축**으로 분리 보고하며, 출처가 비어 있는 방문은 `unknown` 또는 `direct`로 유지합니다.

### 4-2. 출시 후 완료 28일(KST) 3트랙 분리 측정표 (`12/09` 본부 리뷰 · 추출 근거 대조 반영)

- **관찰 구간**:
  - **트랙 1(`내 공간` 복사) 및 공용 연결 기본 구간**: `[2026-12-11 운영 공개 시각, 공개 + 완료 28일)` KST (`88d3bd6`)
  - **ChatGPT용 ottline (`1.0.3` [#227](https://github.com/chawon/ott/issues/227) · `1.1.0` [#244](https://github.com/chawon/ott/issues/244))**: `[2026-12-19 15:43, 2027-01-16 15:43)` KST (`bySource=chatgpt` / `byChannel=ai_referral` 자연 유입과 별도 외부 런칭 홍보 `chatgpt_launch_*` 캠페인을 분리 집계; `2026-12-19 22:27 KST` `1.1.0` 공식 게시 시점부터 버전 구간을 분리 대조)
    - **`2026-12-19 17:03:55 KST` Web `ece9f67` 공개 경계**: `/about` · `/en/about` · `/ai/connect` · `/en/ai/connect`([#261](https://github.com/chawon/ott/issues/261) 종결) 반영 시점부터 Web 안내 영향을 분리 대조
    - **`2026-12-19 17:19 KST` 외부 출시 홍보 게시 완료**: **Threads**(`chatgpt_launch_threads_202612`) · **X**(`chatgpt_launch_x_202612`, KR `launch_post_ko` / EN `launch_post`); **디스콰이엇**·**네이버 블로그**는 미게시 상태로 구분
  - **Claude 공식 커넥터 디렉터리 ([#242](https://github.com/chawon/ott/issues/242))**: `2026-12-20 20:37 KST` 공식 제출·접수 완료(`utm_campaign=ai_directory_claude` 등록 완료). 28일 관찰 창은 Anthropic 심사 승인 및 실제 공개 URL 확인 시각부터 기산합니다.
  - 디렉터리마다 실제 공개 URL 확인일부터 28일을 계산합니다. [공식 MCP Registry](https://github.com/chawon/ott/issues/243#issuecomment-7669070892)의 첫 관찰 기간은 2026년 12월 13일 17:36부터 2027년 1월 10일 17:36 직전까지(KST)입니다. `ai_directory_mcp_registry` 캠페인과 `mcp_registry` 출처를 대조합니다.
- **공통 제외 기준**: 운영자(`EXCLUDED_ADMIN_ID`), QA 계정, 심사용 합성 데모 계정(`Demo-Main` · `Demo-Empty` · `Demo-Isolation`), 테스트 토큰/세션 제외. 프롬프트 원문, 메모 내용, 연결 코드, 내부 ID는 공개 보고 및 분석 이벤트에서 완전 제외.
- **수집 상태 구분 원칙 (`12/09` 본부 리뷰 · `12/11` 운영 인수 반영)**: 현재 이벤트·집계 쿼리로 직접 확인 가능한 **세션 카운트·캠페인 귀환 지표**와, 별도 진입 이벤트 또는 검증된 DB 추출 쿼리가 확보되기 전까지 **`미측정`** 으로 유지할 **비율·집단 전환율·재조회율**을 명확히 분리합니다.

| 관찰 트랙 / 집단 | 핵심 지표 | 측정 상태 (`12/13`) | 분모 (단위 명시) | 분자 (단위 명시) | 실제 수집 근거 및 분리·해석 규칙 |
| --- | --- | --- | --- | --- | --- |
| **트랙 1 · `내 공간` 추천 질문 복사** | **① 온라인 복사 실행 규모 · 선택 맥락 비율** | **측정 가능** *(세션 절대 건수 · `12/11` 운영 확인)* | 선택 맥락 비율 분모: 온라인 `ai_prompt_copy` (`properties.success = true`) 발생 고유 세션 수 (`session_id`) *(절대 세션 건수는 단일 지표)* | ① 온라인 `ai_prompt_copy` (`properties.success = true`) 발생 고유 세션 수 (`session_id`)<br>② 선택 맥락 비율 분자: 동일 조건 중 `properties.includeContext = true` 세션 수 | [복사 이벤트 호출](https://github.com/chawon/ott/blob/97062396c830518c2a87bfb4069298a910497687/apps/web/app/%5Blocale%5D/account/page.tsx#L808-L815)은 **온라인일 때만** `ai_prompt_copy`를 전송하며, `12/11` 운영 검증에서 `userId`·`clientId` `null` 및 `success`·`includeContext` 적재를 확인. 고유 사람 수로 환산하지 않으며 오프라인 복사와 외부 붙여넣기 완료는 범위 밖 |
| **트랙 1 · `내 공간` 추천 질문 복사** | **② `내 공간` 전체 진입 대비 복사 활용률** | **`미측정`** *(별도 진입 이벤트/추출 근거 확보 시 전환)* | *(보류 — 기간 내 `/account`, `/en/account` 전체 진입 웹/PWA 고유 세션 수)* | 온라인 `ai_prompt_copy` (`properties.success = true`) 발생 고유 세션 수 (`session_id`) | [세션 진입 수집](https://github.com/chawon/ott/blob/97062396c830518c2a87bfb4069298a910497687/apps/web/lib/analytics.ts#L450-L477)과 [랜딩 추출](https://github.com/chawon/ott/blob/97062396c830518c2a87bfb4069298a910497687/apps/api/src/main/java/com/watchlog/api/service/AcquisitionAnalyticsQuery.java#L83-L117)의 `app_open` `landingPath`는 **해당 세션의 최초 랜딩 경로**만 남기므로, 홈(`/`)에서 `내 공간`(`/account`)으로 내부 이동한 전체 세션을 분모로 셀 수 없음. 별도 진입 이벤트나 추출 근거 확보 전까지 활용률 산출 보류 |
| **트랙 2 · 디렉터리/귀환 웹 유입** | **디렉터리별 유입 및 `0편` 귀환 웹 세션** | **측정 가능** *(웹 세션 단위 · `12/11` 운영 확인)* | — *(채널·캠페인별 독립 웹 세션 지표)* | ① `utm_campaign=ai_first_record` (`utm_source=mcp_widget`) 진입 `appOpenSessions` · `engagedSessions` · `firstLogSessions`<br>② 각 디렉터리 고정 `byCampaign`(`ai_directory_*`)·`bySource` 웹 세션 | [첫 기록 경로](../../apps/web/lib/ai/paths.ts#L13-L20)와 [랜딩 추출](https://github.com/chawon/ott/blob/97062396c830518c2a87bfb4069298a910497687/apps/api/src/main/java/com/watchlog/api/service/AcquisitionAnalyticsQuery.java#L94-L125) 기준 `12/11` 격리 API·운영 데스크톱 검증 통과. 웹 방문 세션(`session_id`)과 실제 첫 저장 계정 수는 합산하지 않음 |
| **트랙 2 · 집단 ① 기존 기록 보유 연결** *(연결 시점 활성 기록 `≥ 1편`)* | **원격 실조회율 및 7일+ 재조회율** | **`미측정`** *(추출 쿼리 연결·검증 전 산출 보류)* | *(보류 — 기간 내 공용 OAuth 연결 완료 기존 기록 보유 계정 수)* | *(보류 — ① `GET /api/ai/timeline/logs` 실조회 `≥ 1회` 계정 수, ② 연결 7일 이후 재조회 계정 수)* | [온보딩 이력](https://github.com/chawon/ott/blob/97062396c830518c2a87bfb4069298a910497687/apps/api/src/main/java/com/watchlog/api/service/PublicAiOnboardingService.java#L107-L113) (`public_ai_onboardings`)은 `key_hash`·`request_hash`·`user_id`·`device_id`를, [읽기 API](https://github.com/chawon/ott/blob/97062396c830518c2a87bfb4069298a910497687/apps/api/src/main/java/com/watchlog/api/web/PublicAiTimelineController.java#L29-L42)는 [조회 결과(`items`, `emptyReason`)](https://github.com/chawon/ott/blob/97062396c830518c2a87bfb4069298a910497687/apps/api/src/main/java/com/watchlog/api/web/AiTimeline.java#L66-L70)를 반환하며, 두 이력을 집계표의 집단 분모·실조회율로 연결하는 추출 쿼리와 검증 결과가 아직 없음. 검증 전까지 **`미측정`** 유지(집단 ②와 합산 금지) |
| **트랙 2 · 집단 ② 신규 생성 `0편` 연결** *(공용 OAuth 신규 계정)* | **① 발견 → 신규 `0편` 연결 전환율<br>② 7일 내 첫 저장 · ③ AI 재조회율** | **`미측정`** *(추출 쿼리 연결·검증 전 산출 보류)* | *(보류 — ① 출처별 승인 화면 도달 세션, ② 7일 관찰 완료 신규 연결 계정 수, ③ 첫 저장 완료 계정 수)* | *(보류 — ① 신규 `0편` 연결 계정 수, ② 7일 내 `first_log_create`/직접 저장 확인 계정 수, ③ 첫 저장 후 AI 재조회 계정 수)* | 승인 화면 도달 분모, `public_ai_onboardings` 기반 신규 `0편` vs 기존 `≥ 1편` 연결 계정 분류, `first_log_create` 및 이후 `/api/ai/timeline/logs` 재조회를 연결하는 검증된 추출 쿼리가 확보되기 전까지 전환율·실조회율을 **`미측정`** 으로 유지 |

> **운영 참고치 표기 원칙**: 후속 추출 근거가 검증되기 전이라도 운영 점검 시 `public_ai_onboardings` 누적 건수나 연결된 AI 기기 등록 스냅샷을 참고할 수 있으나, 이를 `미측정` 항목(전환율·실조회율·재조회율)의 대체값으로 보고하지 않습니다.

---

## 5. 실행·추적 현황 체크리스트 (`2026-12-20` 갱신)

- [x] **`12/09(수)` 마감 산출물 인계 (본 PR)**: 한·영 사용자 안내 초안, Claude 공식 제출 시트(`#242`), 공식 MCP Registry `server.json` 및 오픈 카탈로그 등록안(`#243`), 고정 UTM 규격 및 3트랙 분리 측정표(`#226`).
- [x] **`12/09` 본부 측정 리뷰 반영**: `ai_prompt_copy` 온라인 복사 세션의 확인 가능 범위와 `내 공간` 전체 진입 활용률·연결 집단·재조회 지표의 `미측정` 경계 정렬.
- [x] **`12/11(금)` 공용 AI 연결 운영 배포 인수 ([`88d3bd6`](https://github.com/chawon/ott/commit/88d3bd6))**: API·Web 운영 배포, `ai_first_record` 귀환 및 `ai_prompt_copy` 수집 확인, 한·영 오프라인 복사 확인([#223 인수](https://github.com/chawon/ott/issues/223#issuecomment-7620907671)).
- [x] **`12/12(토)` 운영 Claude 1시간+ 재조회 실사용 확인** ([#242 인계](https://github.com/chawon/ott/issues/242#issuecomment-7646210914)).
- [x] [공식 MCP Registry 게시 확인](https://github.com/chawon/ott/issues/243#issuecomment-7669070892) · 12월 13일 `0.1.0` (`12/15` `mcpservers.org`·`contextdog.com` 자동 색인 확인)
- [x] **ChatGPT용 ottline `1.0.3` · `1.1.0` 승인·게시 완료** (`1.0.3`: `12/19 15:43 KST` [#227](https://github.com/chawon/ott/issues/227#issuecomment-7862574795) · `1.1.0`: `12/19 22:27 KST` [#244](https://github.com/chawon/ott/issues/244) · [공식 디렉터리](https://chatgpt.com/plugins/plugin_asdk_app_69e47fae02948191b2d0187c2d7939ec))
- [x] **Web 서비스 소개·AI 연결 안내 운영 배포 완료** (`12/19 17:03:55 KST`, Web `ece9f67`, [PR #320](https://github.com/chawon/ott/pull/320) · [#261](https://github.com/chawon/ott/issues/261) 종결)
- [x] **1차 외부 런칭 홍보 게시 완료** (`12/19 17:19 KST`, Threads `chatgpt_launch_threads_202612` · X `chatgpt_launch_x_202612`; 디스콰이엇·네이버 블로그는 추가 게시 시 시각 별도 기록)
- [x] **Claude 공식 커넥터 디렉터리 공식 제출 완료** (`12/20 20:37 KST`, `Web 9706239` · `API 41e8129` PC·모바일 실기기 통과 후 [`claude.ai/directory/manage`](https://claude.ai/directory/manage) 접수 완료 · 심사 대기)
- [ ] **남은 실행 항목**
  1. **`#242` Claude 심사 결과·보완 대응 및 승인 후 공개 URL 확인·28일 측정 기산**: 승인일과 실제 공개 URL을 확인해 `#242`·`#226`에 기록하고, 그 시점부터 공식 등재 표기 해제 및 28일 창(`ai_directory_claude`) 기산.
  2. [무료 카탈로그 #243](https://github.com/chawon/ott/issues/243#issuecomment-7669178750)에서 Glama·Smithery·PulseMCP의 색인 여부를 점검합니다. 미등재 채널은 무료 제출이 가능할 때만 진행하고, 공개 URL과 실제 링크를 기록합니다.
  3. **Google Gemini 개발자 프리뷰 확인**: 소유자 계정의 [`developers.google.com/connected-apps`](https://developers.google.com/connected-apps) · [`gemini.google.com/devmode`](https://gemini.google.com/devmode) 접근 확인.
  4. **후속 추출 근거·쿼리 검증 (`#226` / `#169`)**: `내 공간` 진입 분모, `public_ai_onboardings` 기반 집단 분리, `/api/ai/timeline/logs` 실조회·재조회 추출 쿼리 대조 후 `미측정` 항목 전환 여부 확정.
