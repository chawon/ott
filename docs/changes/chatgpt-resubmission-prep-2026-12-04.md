# ChatGPT 앱 주말 재심사 준비(12월 5~6일) · 현행 OpenAI 요건 대조, 합성 데모 데이터, 한·영 검증 시나리오

> 작성·갱신일: 2026-12-19 (KST) · 담당 역할: **ChatGPT 앱 담당** ([ChatGPT #227](https://github.com/chawon/ott/issues/227))
>
> **접수 목표일**: **2026년 12월 5일(토) 준비 완료 즉시 접수 ~ 늦어도 12월 6일(일, KST)** ([주말 마일스톤 #2](https://github.com/chawon/ott/milestone/2))
>
> 12월 5일 22:41 KST에 Web `bf35c34`와 API `6c174df`로 접수했고, **12월 19일 15:43 KST에 버전 `1.0.3` OpenAI 심사 승인 및 [디렉터리 공식 게시](https://chatgpt.com/plugins/plugin_asdk_app_69e47fae02948191b2d0187c2d7939ec)를 확인했다.** [접수 기록](https://github.com/chawon/ott/issues/227#issuecomment-7438995128) · [공개 확인](https://github.com/chawon/ott/issues/227#issuecomment-7862574795)
>
> 기준 문서: [외부 AI 채팅 타임라인 연결 변경안](ai-chat-timeline-connection-2026-12-04.md) · [후속 채널 개편 방향](v2-channel-strategy.md#chatgpt-앱) · [공통 계약](../product-contracts.md#chatgpt-app) · [DESIGN.md](../../DESIGN.md) · [UX 문구](../../wiki/pages/processes/ux-copy.md)
>
> 연결 이슈: [본부 출시 #223](https://github.com/chawon/ott/issues/223) · [API #224](https://github.com/chawon/ott/issues/224) · [Web/PWA #225](https://github.com/chawon/ott/issues/225) · [마케팅 #226](https://github.com/chawon/ott/issues/226)

> **주말 접수 범위와 12월 통합 출시 범위 구분**:
> - **12월 5~6일(토·일) 주말 재심사 접수**: 기존 공개 원격 MCP(`/chatgpt/mcp`) + OAuth `timeline.read` 기반의 **최근 영화·시리즈·책 읽기 전용 조회 및 결과 위젯**. API·Web 주말 최소 후보는 기본 조회 결과·위젯·도구 조회 조건에서 **`메모(note)`·`장소(place)`·`상황(occasion)`을 완전히 제외**하고 동의 안내와 일치시킨다.
> - **12월 9일 통합 후보·11일 본부 인수**: `내 공간` 3사 공용 오프라인 기록 복사, Claude 커스텀 MCP 텍스트 요약 연결, `메모·장소·상황` 선택 동의 확장은 12월 제품 출시 일정([본부 #223](https://github.com/chawon/ott/issues/223))에서 이어간다.

---

## 1. 2026-05-06 반려 사유 대조 및 주말 제출 원칙

- **2026-05-06 OpenAI 반려 사유**: 제출 스크린샷 요건 미충족.
  - 당시 [보관된 스크린샷 계획](../archive/chatgpt/chatgpt-directory-screenshots-2026-04-22.md)과 [보관된 제출 초안](../archive/chatgpt/chatgpt-app-submission.md)은 로컬 모의 MCP 브리지로 위젯만 단독 렌더링(`706×860` / `1412×1720@2x`)하고, 실제 ChatGPT 대화창의 연결 흐름·사용자 요청·모델 답변을 모두 배제했다.
- **주말 재심사 해결 기준**:
  - 실제 개인 기록이 전혀 없는 **전용 합성 데모 계정**으로 **실제 ChatGPT 대화창**에서 `OAuth 연결 → 요청 → timeline.list_recent_logs 실행 → 결과 위젯 + 모델 답변` 전 과정을 한·영으로 검증한다.
  - 위젯 단독 이미지 대신 **실제 대화·요청·위젯·모델 답변이 보이는 스크린샷**과 **1~3분 재현 가능한 시연 영상(Walkthrough)**을 확보해 제출한다.
- **주말 후보 정합 원칙(심사 설명 불일치 방지)**:
  - 12월 4일 현재 운영판(`Web 783eaa9`, `API 772634b`)은 기본 응답에 `note`·`place`·`occasion`을 포함하고 OAuth 승인 안내([ChatGptOAuthController.java](../../apps/api/src/main/java/com/watchlog/api/web/ChatGptOAuthController.java#L429))에 `"감상 메모"`/`"notes"`를 표기한다.
  - 12월 5일(토) API([#224](https://github.com/chawon/ott/issues/224))·Web([#225](https://github.com/chawon/ott/issues/225))가 인계하고 본부가 인수한 **주말 최소 후보(메모·장소·상황을 조회 결과·위젯·조회 조건에서 제외하고 한·영 동의 안내를 일치시킨 버전)**에서 **실제 확인한 동작과 문구만** 데모 자료·포털 설명·테스트 케이스에 사용한다.
  - 아직 반영 전인 선택 동의 체크박스, `place`/`occasion` 조건 검색, Claude 커넥터·3사 기록 복사는 **주말 제출 설명과 테스트 케이스에서 제외**한다.
- **공개 노출 경계**:
  - OpenAI 재심사 승인과 실제 디렉터리 게시 주소가 확인되기 전까지 `/about`, `/en/about`, `/guide`, 각 앱 스토어 설명에 ChatGPT 공식 출시 안내를 노출하지 않는다([본부 #223](https://github.com/chawon/ott/issues/223), [마케팅 #226](https://github.com/chawon/ott/issues/226)).

---

## 2. 현행 OpenAI 포털·ZIP 패키지 요건 및 12/5(토) 즉시 확인표

참고 문서: [OpenAI 제출 절차](https://developers.openai.com/plugins/deploy/submission) · [MCP 심사 요건](https://developers.openai.com/plugins/deploy/app-review) · [플러그인 가이드라인](https://developers.openai.com/plugins/plugin-guidelines)

### 2-1. 포털·계정 필수 확인 4항목 (2026-12-04 점검 현황)

OpenAI Platform Dashboard(`Plugins / Apps`)와 운영 OCI Vault 소유자 권한 확인 현황이다. *(포털 내부 ID·OAuth 토큰·연결 코드 원문은 공개 문서에 기록하지 않는다.)*

| # | 확인 항목 | 2026-12-04 확인 상태 | 확인 내용 및 후속 조치 |
| --- | --- | --- | --- |
| **1** | **조직·개발자 본인 인증** | **확인 완료** | 제출 조직/프로젝트 **Identity Verification** 완료 확인 |
| **2** | **Apps Management 쓰기 권한** | **확인 완료** | 제출 계정 **Apps Management `Write`** 권한 보유 확인 |
| **3** | **기존 `Plugins > ottline` 항목 및 MCP 상태** | **확인 완료** | 기존 `ottline` 항목(`MCP configuration: Configured`, `Review status: Unavailable`, `Publication: Not published`, `Skills: 없음`) 유지 확인. **`MCPs` 탭(`Needs attention`)**에서 연결 진입 시 `https://ottline.app/chatgpt/oauth/authorize`로 정상 리다이렉트됨을 확인함. 기존 MCP 바인딩이 연결된 플러그인이므로 ZIP에 `.app.json`을 넣지 않고, **① `MCPs` 탭 OAuth `Reconnect` 완료 → ② 12/5 주말 후보 운영 배포 후 `Scan your latest changes` 재스캔 → ③ 포털 `Metadata > About`의 `"감상 메모"` 문구 교체** 순으로 진행 |
| **4** | **전용 심사 데모 계정 매핑** | **확인·교체 완료 (`2026-12-05`)** | 구 스테이징 DB 기준 잔존 코드의 페어링 실패(`Invalid pairing code`)를 사전 적발하고, 운영 `ottline.app`에 개인 기록 `0건`인 전용 합성 데모 계정 3종(`Demo-Main` 영화 4·시리즈 4·책 4 총 12건·표지 12/12·`sort=history` 1위 `아몬드`, `Demo-Empty` 0건, `Demo-Isolation` 2건)을 신규 시드 및 `POST /api/auth/pair` 왕복 검증 완료. 제품 오너가 OCI Vault `CHATGPT_REVIEW_PAIRING_CODE`를 새 `Demo-Main` 8자리 코드(`Plain-Text`)로 교체 완료(시크릿 원문 비공개). 본부([#223](https://github.com/chawon/ott/issues/223))에 `ExternalSecret/ott-api-secrets` 동기화 후 [`6c174df`](https://github.com/chawon/ott/commit/6c174dfa6334c2799b8d563d01796e46e48aa8ea) 운영 배포 요청 완료 |

### 2-2. 포털 메타데이터 대조 및 원격 MCP 패키지 갱신 기준

- **현재 포털 `Plugins > ottline` 메타데이터 대조 (`2026-12-04` 확인)**:

| 포털 항목 | 현재 값 (`2026-12-04`) | 주말 재심사 제출 시 조치 |
| --- | --- | --- |
| **Display / Package Name** | `ottline` / `ottline` | 유지 |
| **About** | `...최근 기록과 감상 메모를 ChatGPT가 읽을 수 있고...` | **`"감상 메모"` 문구 제거 필수** — 아래 주말 후보 기준 설명으로 교체 |
| **Developer** | `ottline.app` | 유지 또는 `ottline` |
| **Category** | `other` | `Lifestyle` (대안 `Productivity`)로 정렬 검토 |
| **Website / Support** | `https://ottline.app` / `contact@ottline.app` | 유지 |
| **Privacy policy / Terms** | `https://ottline.app/privacy` | 유지 |
| **Skills** | `No skills in this version.` | 유지 |

- **기존 MCP 바인딩 플러그인 갱신 주의사항**:
  - OpenAI 디렉터리 업로드 규격상 `.app.json`·앱 참조나 라이프사이클 훅을 ZIP에 포함하면 제출이 차단된다. 또한 이미 `MCP configuration: Configured`로 연결된 기존 `ottline` 플러그인에서 새 MCP 서버 바인딩을 임의로 추가·교체하려 하면 충돌 오류가 발생할 수 있다.
  - 따라서 **포털 `MCPs` 탭에서 OAuth `Reconnect`와 주말 후보 배포 후 `Scan your latest changes`를 먼저 완료**하고, 메타데이터 갱신은 포털 UI 편집 또는 기존 MCP 바인딩과 충돌하지 않는 `Upload plugin` ZIP 절차에 맞춰 진행한다.
- **아카이브 규칙 (ZIP 업로드가 필요한 경우)**:
  - 단일 루트 디렉터리(`ottline/`) 구조, UTF-8 JSON(BOM 없음), 모든 내부 상대 경로는 `./` 시작(`..` 금지).
  - `.env`, API 키, OAuth 시크릿, `.app.json`, `CHATGPT_REVIEW_*` 로그인 정보·`기록 연결 코드`는 **ZIP에 절대 포함하지 않는다**. 리뷰용 로그인 정보는 포털의 **Review details** 비공개 입력란에만 입력한다.
- **패키지 구조 및 승인된 v2 아이콘 자산**:
  ```text
  ottline/
  ├── plugin.json
  ├── mcp.json
  └── assets/
      ├── logo.png        # apps/web/public/brand/v2/app-icon-64.png
      └── logo-dark.svg   # apps/web/public/brand/v2/mark-inverse.svg
  ```
  참조 자산: [app-icon-64.png](../../apps/web/public/brand/v2/app-icon-64.png) · [app-icon.svg](../../apps/web/public/brand/v2/app-icon.svg) · [mark-inverse.svg](../../apps/web/public/brand/v2/mark-inverse.svg)

- **`mcp.json` 초안**:
  ```json
  {
    "$schema": "https://agent-plugins.org/schemas/1.0.0/mcp.schema.json",
    "mcpServers": {
      "ottline": {
        "type": "streamable-http",
        "url": "https://ottline.app/chatgpt/mcp"
      }
    }
  }
  ```
  > 포털 확인(2-1 #3)에서 기존 제출 건의 MCP 서버 키가 `ottline-chatgpt` 등 다른 이름이면 `mcpServers` 키를 포털 키와 1:1로 맞춘 뒤 ZIP을 생성한다.

- **`plugin.json` 메타데이터 글자 수 제한 및 주말 후보 기준 한·영 문안**:

| 필드 | OpenAI 제한 | 확정 초안 (EN · 포털 제출 기본) | 확정 초안 (KO · 안내 대조) | 글자 수 확인 |
| --- | --- | --- | --- | --- |
| `name` | 최대 64자 (`[a-z0-9_-]`) | `ottline` | `ottline` | 7자 |
| `extensions.com.openai.interface.displayName` | 단일 행, 최대 30자 | `ottline` | `ottline` | 7자 |
| `extensions.com.openai.interface.shortDescription` | **단일 행, 최대 30자 (공백·부호 포함)** | `Read your ottline timeline` | `내 ottline 감상·독서 기록 읽기` | EN 26자 / KO 21자 |
| `extensions.com.openai.interface.category` | 디렉터리 허용 카테고리 | `Lifestyle` (대안 `Productivity`) | `Lifestyle` | — |
| `extensions.com.openai.interface.capabilities` | 최대 20개, 각 120자 | `["Interactive"]` | `["Interactive"]` | — |

- **주말 후보 기준 `longDescription` (최대 4,000자 — 선택 동의 미언급, 메모·장소·상황 미전달 명시)**:
  - **EN**:
    > ottline is a read-only connector that brings your synced movie, series, and book timeline into ChatGPT. After you connect your ottline account, ChatGPT can read your recent records—titles, release years, media types, watch or reading statuses, qualitative feelings, platforms, and dates—to summarize your taste, filter by media type or status, and suggest what to watch or read next without repeating titles you have already finished. Personal notes, places, and occasions are not shared. ottline supplies your existing timeline; ChatGPT handles the reasoning. The app never creates, edits, or deletes records, and you can disconnect it anytime from your connected devices in ottline.
  - **KO**:
    > ottline은 동기화된 내 영화·시리즈·책 타임라인을 ChatGPT 대화로 불러오는 읽기 전용 앱이에요. 계정을 연결하면 최근 작품 제목, 연도, 매체, 상태, 느낌, 플랫폼, 감상 날짜를 바탕으로 ChatGPT가 취향을 정리하고 이미 본 작품을 빼고 다음 작품을 추천해 줘요. 개인 감상 메모와 장소·상황은 전달되지 않아요. ottline은 기존 기록을 읽기만 하며 기록 생성·수정·삭제는 지원하지 않고, 연결된 기기 목록에서 언제든 해제할 수 있어요.

- **`defaultPrompt` 초안 (최대 3개, 각 128자 이내)**:
  1. **KO**: `내 ottline 최근 기록을 바탕으로 이미 본 작품 빼고 오늘 볼 영화 추천해 줘.` (47자)
     **EN**: `Check my recent ottline timeline and suggest a movie I haven't watched yet.` (75자)
  2. **KO**: `최근 ottline에서 다 본 시리즈와 지금 보는 중 작품을 정리해 줘.` (40자)
     **EN**: `Summarize the series I finished and the ones I'm watching on ottline.` (69자)
  3. **KO**: `내 ottline에서 인생책으로 남긴 책들을 보고 다음 읽을 책을 골라 줘.` (42자)
     **EN**: `Look at the books I marked as Life-changing on ottline and pick my next read.` (77자)

- **로컬 `.tools/` 재현 ZIP 생성 절차 (시크릿 0건, gitignored 경로)**:
  - 포털 기존 MCP 키(`MCP_KEY`)를 확인한 뒤 저장소 루트에서 아래 Python 명령으로 `.tools/chatgpt-plugin-submission/ottline.zip`을 생성하고, 압축 내 파일 목록과 UTF-8 JSON 파싱을 검증한다.
  ```powershell
  python -X utf8 -c "
  import json, os, shutil, zipfile
  mcp_key = os.environ.get('OTTLINE_MCP_KEY', 'ottline')
  root = os.path.join('.tools', 'chatgpt-plugin-submission', 'ottline')
  os.makedirs(os.path.join(root, 'assets'), exist_ok=True)
  shutil.copy2('apps/web/public/brand/v2/app-icon-64.png', os.path.join(root, 'assets', 'logo.png'))
  shutil.copy2('apps/web/public/brand/v2/mark-inverse.svg', os.path.join(root, 'assets', 'logo-dark.svg'))
  plugin = {
      '$schema': 'https://agent-plugins.org/schemas/1.0.0/plugin.schema.json',
      'name': 'ottline',
      'version': '1.0.0',
      'description': 'Read your synced movie, series, and book timeline from ottline.',
      'mcpServers': './mcp.json',
      'extensions': {
          'com.openai': {
              'interface': {
                  'displayName': 'ottline',
                  'shortDescription': 'Read your ottline timeline',
                  'longDescription': 'ottline is a read-only connector that brings your synced movie, series, and book timeline into ChatGPT. After you connect your ottline account, ChatGPT can read your recent records—titles, release years, media types, watch or reading statuses, qualitative feelings, platforms, and dates—to summarize your taste, filter by media type or status, and suggest what to watch or read next without repeating titles you have already finished. Personal notes, places, and occasions are not shared. ottline supplies your existing timeline; ChatGPT handles the reasoning. The app never creates, edits, or deletes records, and you can disconnect it anytime from your connected devices in ottline.',
                  'developerName': 'ottline',
                  'category': 'Lifestyle',
                  'capabilities': ['Interactive'],
                  'defaultPrompt': [
                      'Check my recent ottline timeline and suggest a movie I haven\'t watched yet.',
                      'Summarize the series I finished and the ones I\'m watching on ottline.',
                      'Look at the books I marked as Life-changing on ottline and pick my next read.'
                  ]
              },
              'logo': './assets/logo.png'
          }
      }
  }
  mcp = {
      '$schema': 'https://agent-plugins.org/schemas/1.0.0/mcp.schema.json',
      'mcpServers': {
          mcp_key: {'type': 'streamable-http', 'url': 'https://ottline.app/chatgpt/mcp'}
      }
  }
  with open(os.path.join(root, 'plugin.json'), 'w', encoding='utf-8') as f:
      json.dump(plugin, f, ensure_ascii=False, indent=2)
  with open(os.path.join(root, 'mcp.json'), 'w', encoding='utf-8') as f:
      json.dump(mcp, f, ensure_ascii=False, indent=2)
  zip_path = os.path.join('.tools', 'chatgpt-plugin-submission', 'ottline.zip')
  with zipfile.ZipFile(zip_path, 'w', zipfile.ZIP_DEFLATED) as zf:
      for dirpath, _, filenames in os.walk(root):
          for fn in sorted(filenames):
              full = os.path.join(dirpath, fn)
              zf.write(full, os.path.relpath(full, os.path.dirname(root)))
  print('Created:', zip_path, 'entries:', zipfile.ZipFile(zip_path).namelist())
  "
  ```

### 2-3. 운영 엔드포인트 및 MCP JSON-RPC 실측 결과 (`6c174df` 운영 반영 검증 완료)

| 점검 대상 | 2026-12-04 사전 실측 (`783eaa9` / `772634b`) | 2026-12-05 운영 반영 후 실측 (`6c174df` · 통과) |
| --- | --- | --- |
| `GET https://ottline.app/.well-known/ottline-version` | `783eaa9` | **`HTTP 200` (`6c174df`)** |
| `GET https://ottline.app/chatgpt` | `HTTP 200` (v1 문구) | **`HTTP 200`** — v2 페이퍼/다크 토큰(`#F8F6F2`·`#15120F`), `내 공간`·`기록 연결 코드` 반영, 메모 수집 문구 제거 확인 |
| `GET https://ottline.app/chatgpt/oauth/authorize` | API 자바 인라인 HTML | **`HTTP 200`** — Web v2 `chatgpt-v2.css`, `ui_locales=ko\|en-US` 분기, `<details>` 심사자 로그인 접기, `no-store`·`no-referrer`·`noindex`, 메모 미전달 확인 |
| `GET https://ottline.app/.well-known/oauth-protected-resource/chatgpt/mcp` | `HTTP 200` | **`HTTP 200`** 보호 자원 메타데이터 유지 확인 |
| `GET https://ottline.app/.well-known/oauth-authorization-server/chatgpt/oauth` | `HTTP 200` | **`HTTP 200`** `timeline.read` 스코프 및 엔드포인트 유지 확인 |
| `GET https://ottline.app/.well-known/openai-apps-challenge` | `HTTP 200` (43B, 원문 비공개) | **`HTTP 200`** [external-secret.yaml](../../deploy/oke/external-secret.yaml) 매핑 유지 확인 |
| `POST https://ottline.app/chatgpt/mcp` (`initialize` · `tools/list` · `resources/read`) | `place`·`occasion` 잔존, TMDB CSP만 허용 | **`HTTP 200` (`2025-06-18` · `2025-11-25`)** — 파라미터 `{limit, type, sort, status, ott}` + `additionalProperties: false` (`place`·`occasion` 제거 완료), 위젯 CSP 6개 출처(`image.tmdb.org`, `t1.daumcdn.net`, `books.google.com` 등) 확인 |
| 운영 E2E 시나리오 (`P1`~`P7`, `N4`, `W-C1`~`W-C4`) | 미실행 | **전 항목 `PASS` (`2026-12-05 17:32 KST`)** — 영화 4(`w185` 포스터 4/4)·시리즈 4(`The Bear` `IN_PROGRESS`)·책 4(`t1.daumcdn.net` 2 + `books.google.com` 2)·`WISHLIST` 2·`sort=history` 1위 `아몬드`·빈 계정 `Demo-Empty`·`note`/`place`/`occasion` 0건·격리 마커 0건·AI 기기 해제 즉시 `authRequired: true` 확인 및 임시 검증 기기 정리 완료 |

---

## 3. 12월 5일 제출판과 12월 11일 본부 인수판의 범위

| 구분 | 12월 5일(토) 주말 재심사 필수 정합 ([API #224](https://github.com/chawon/ott/issues/224) · [Web #225](https://github.com/chawon/ott/issues/225)) | 12월 9~11일 통합판 확장 항목 (주말 접수 차단 조건 아님) |
| --- | --- | --- |
| **기본 조회 허용 필드** | API `#224` 확정 계약([#224 댓글](https://github.com/chawon/ott/issues/224#issuecomment-7411473108)): `GET /api/chatgpt/timeline/logs`(`Authorization: Bearer ...`)로 `title.{name, type, year, posterUrl}`, `status`, `rating`(`1\|3\|5\|null`), `ott`, `watchedAt`(KST `YYYY-MM-DD`)만 반환하고 허용 조회 조건은 `limit`·`titleType`·`status`·`ott`·`sort`로 제한. **`note`·`place`·`occasion`·`q` 및 내부 ID·연결 코드는 응답·위젯·조회 조건에서 완전 제외** | OAuth 승인 화면에서 사용자가 직접 선택한 경우에만 `note`·`place`·`occasion` 허용하는 선택 동의 확장 |
| **동의·연결 화면과 문구 (v2 톤 · Web UI 이관)** | 제품 오너 지시(2026-12-04): **`/chatgpt/oauth/authorize` 승인 화면 UI 렌더링을 API(`#224`)에서 Web/PWA(`#225`, `apps/web`)로 이관**하고, API(`#224`)는 클라이언트/PKCE 검증·인가 코드 발급 백엔드 계약만 담당(공개 OAuth URL 불변, 입력 오류 시에도 자바 인라인 HTML이 아닌 Web v2 화면 유지). Web(`#225`)이 OAuth 승인 화면·`/chatgpt` 안내([page.tsx](../../apps/web/app/chatgpt/page.tsx)·[copy.ts](../../apps/web/lib/chatgpt/copy.ts))·ChatGPT 위젯([chatgpt-widget-v2.html](../../apps/web/public/chatgpt-widget-v2.html))을 **[DESIGN.md](../../DESIGN.md) v2 톤**(`#F8F6F2`/`#FFFFFF`/`#0F0F0F`·다크 `#15120F`/`#211C18`/`#FFF8EF`·네이비 `#1E4D8C`·오렌지 `#FF9933` 주 액션·`8px` 모서리·`48px` 컨트롤)과 **친절한 해요체/sentence case 문구**로 일원화. OAuth 화면 상단의 원시 개발자 메타 박스(`Redirect URI`·`Resource server`·`Requested scopes`)를 걷어내고 `기록 연결 코드` 중심으로 배치하며, 심사자 로그인(`Review username`/`password`)은 하단 `<details>` 접기 영역으로 분리하고 `ui_locales` 우선 반영. 포털 `Metadata > About`에서도 `"감상 메모"` 제거 | `내 공간` 3사 오프라인 복사 UI, 선택 동의 체크박스(`메모·장소·상황 포함`) 화면 확장 |
| **호환 클라이언트·표지** | ChatGPT 위젯(`structuredContent`) 및 실제 대화 응답 정합 검증(도서 표지 CSP가 주말 후보에 미포함이면 실제 렌더링 상태를 확인해 대표 캡처 구성) | `content` 마크다운 텍스트 요약 병행으로 **Claude 커스텀 커넥터** 실연결, Kakao·Google Books 도서 표지 CSP 확장, `내 공간` 3사 오프라인 기록 복사 |
| **계정·기기 경계** | 샘플 계정(`Demo-Main`), 빈 기록(`Demo-Empty` → `200 []`), 만료·기기 해제 즉시 차단(`401 {"error":"invalid_token"}`, 범위 부족 `403 {"error":"insufficient_scope"}`) 확인 | 재인증 시 AI 기기 1개 유지, `refresh_token`/폐기 시 `invalid_grant`, HTTPS 리다이렉트 제한 강화 |

> 만약 주말 후보에 v2 용어나 도서 표지 CSP 일부가 함께 반영되어 인수되면, 그 실제 동작 그대로 캡처와 제출 문구에 반영한다.

---

## 4. 심사용 전용 합성 데모 데이터셋 명세 (실제 개인 기록 0건 · 총 3계정)

모든 데모 계정은 심사·검증 전용 **100% 합성 기록**만 사용하며, 실제 사용자 기록·스포일러·개인 식별 정보를 포함하지 않는다.
리뷰 계정의 아이디·비밀번호·`기록 연결 코드` 원문은 저장소·문서·이슈에 적지 않고 OCI Vault(`CHATGPT_REVIEW_*`)와 OpenAI 포털의 Review details 전용란에만 보관한다.

### 4-1. 계정 A — 주 심사 데모 계정 (`Demo-Main`, 총 12건: 영화 4 · 시리즈 4 · 책 4)

포털 리뷰 자격증명(`CHATGPT_REVIEW_USERNAME` / `CHATGPT_REVIEW_PASSWORD`)에 매핑되는 주 계정이다.
DB 원장에 저장해 둔 `합성 메모·장소·상황` 열은 **12월 5~6일 주말 후보에서 외부 응답·위젯에 `0건` 노출되지 않음을 역검증(`W-C1`)하는 마커**로 사용하며, 12월 9일 선택 동의 확장 검증에도 그대로 재사용한다.

| # | 매체(`type`) | 작품명 (KO / EN) | 연도 · 표지 출처 | 상태(`status`) | 느낌(`rating`) | 플랫폼(`ott`) | 날짜(`watchedAt`, KST) | DB 합성 장소·상황 (주말 후보 **미노출** 확인용) | DB 합성 메모 (주말 후보 **미노출** 확인용) |
| --- | --- | --- | --- | --- | --- | --- | --- | --- | --- |
| 1 | `movie` | 패스트 라이브즈 / Past Lives | 2023 · TMDB (`image.tmdb.org`) | `DONE` | `5` (최고예요 / Excellent) | Netflix | `2026-11-28` | `HOME` · `ALONE` | 잔잔한 여운이 길게 남아서 엔딩 크레딧까지 끝까지 봤어요. |
| 2 | `movie` | 인사이드 아웃 2 / Inside Out 2 | 2024 · TMDB (`image.tmdb.org`) | `DONE` | `3` (볼만해요 / Worth watching) | CGV | `2026-11-16` | `THEATER` · `FAMILY` | 주말 오후 가족과 극장에서 편하게 웃으며 봤어요. |
| 3 | `movie` | 소울 / Soul | 2020 · TMDB (`image.tmdb.org`) | `DONE` | `null` (미선택) | Disney+ | `2026-10-30` | `null` · `null` | *(메모 없음 — 느낌·메모 미입력 완결 기록 검증용)* |
| 4 | `movie` | 듄: 파트 2 / Dune: Part Two | 2024 · TMDB (`image.tmdb.org`) | `WISHLIST` | `null` (미선택) | Apple TV+ | `2026-12-01` | `null` · `null` | 사운드 좋은 날 집에서 크게 틀어 두고 보고 싶어요. |
| 5 | `series` | 세브란스: 단절 (S1) / Severance | 2022 · TMDB (`image.tmdb.org`) | `DONE` | `5` (최고예요 / Excellent) | Apple TV+ | `2026-11-24` | `HOME` · `ALONE` | 1시즌 후반부 전개가 몰입감 있어서 밤에 연달아 봤어요. |
| 6 | `series` | 더 베어 (S2 E4) / The Bear | 2023 · TMDB (`image.tmdb.org`) | `IN_PROGRESS` | `5` (최고예요 / Excellent) | Disney+ | `2026-12-02` | `HOME` · `FRIENDS` | 시즌 2 4화까지 봤고 주방 호흡과 음악이 좋아요. |
| 7 | `series` | 무빙 (S1) / Moving | 2023 · TMDB (`image.tmdb.org`) | `DONE` | `3` (볼만해요 / Worth watching) | Disney+ | `2026-11-05` | `HOME` · `FAMILY` | 초반 인물 이야기가 따뜻해서 가족과 함께 보기 좋았어요. |
| 8 | `series` | 미스터 션샤인 / Mr. Sunshine | 2018 · TMDB (`image.tmdb.org`) | `WISHLIST` | `null` (미선택) | TVING | `2026-11-29` | `null` · `null` | 연휴에 천천히 정주행하려고 담아 뒀어요. |
| 9 | `book` | 우리가 빛의 속도로 갈 수 없다면 | 2019 · Kakao (`search1.kakaocdn.net` / `t1.daumcdn.net`) | `DONE` | `5` (인생책 / Life-changing) | 종이책 | `2026-11-26` | `CAFE` · `BREAK` | 짧은 SF 단편마다 따뜻한 시선이 담겨 있어 오래 기억나요. |
| 10 | `book` | 아몬드 | 2017 · Kakao (`search1.kakaocdn.net` / `t1.daumcdn.net`) | `DONE` | `3` (무난해요 / Not bad) | 전자책 | `2026-11-12` | `TRANSIT` · `ALONE` | 출퇴근길에 부담 없이 끝까지 읽기 좋았어요. |
| 11 | `book` | Project Hail Mary | 2021 · Google Books (`books.google.com`) | `DONE` | `null` (미선택) | Paper book | `2026-10-22` | `null` · `null` | *(메모 없음 — 영어 도서 표지 + 미입력 완결 기록 검증용)* |
| 12 | `book` | Atomic Habits | 2018 · Google Books (`books.google.com`) | `IN_PROGRESS` | `3` (무난해요 / Not bad) | E-book | `2026-12-03` | `CAFE` · `BREAK` | Reading one short chapter each morning before work. |

> **최근 수정순(`sort="history"`) 검증 포인트**: `Demo-Main` 시드 시 #10(`아몬드`) 또는 #3(`소울`)에 1회 `PATCH` 수정 이력을 남겨 `watchedAt` 순서와 `updatedAt` 순서가 다르게 나타나도록 구성한다(`P6` 검증용).

### 4-2. 계정 B — 빈 타임라인 검증 계정 (`Demo-Empty`, 활성 기록 0건)

- 활성 기록 `0건` 상태로 OAuth 연결만 정상 완료되는 계정.
- 오류(`isError`) 없이 한·영 빈 상태 안내 및 첫 기록 남기기 안내가 표시되는지 검증(`P7`).

### 4-3. 계정 C — 타 계정 격리·기기 해제 대조 계정 (`Demo-Isolation`, 고유 마커 기록 2건)

- `Demo-Main`에 없는 고유 마커 작품 2건(`영화: 위플래시 / Whiplash`, `책: 어린 왕자 / The Little Prince`)만 보유한다.
- 계정 A 토큰 조회 시 계정 C 기록이 절대 섞이지 않음(`W-C4`)과, 연결된 기기 해제 직후 기존 토큰 접근 차단(`W-C3`)을 검증한다.

---

## 5. 주말 재심사 한·영 검증 시나리오 매트릭스

12월 5~6일 포털 제출용 긍정(`P1`~`P7`)·부정(`N1`~`N4`) 테스트 케이스와 주말 경계 검증(`W-C1`~`W-C4`)이다. 주말 최소 후보 동작과 1:1 일치하도록 `place`·`occasion`·`note` 조건은 제출 테스트 케이스에서 제외한다.

### 5-1. 주말 제출용 긍정 시나리오 (Positive Test Cases · `P1`~`P7`)

| ID | 시나리오 | 한국어 프롬프트 | 영어 프롬프트 | 기대 도구 호출·인자 | 기대 결과 (위젯 · 답변 대조) |
| --- | --- | --- | --- | --- | --- |
| **P1** | 최초 연결 및 최근 기록 10건 조회 + 기시청 제외 추천 | `내 ottline 최근 기록 10개 보여주고, 이미 본 작품 빼고 오늘 볼 영화 추천해 줘.` | `Show my 10 most recent ottline logs and suggest a movie I haven't watched yet.` | `timeline.list_recent_logs({ limit: 10 })` | 미연결 시 OAuth 연결 유도 → 연결 후 `Demo-Main` 영화·시리즈·책 최신순 위젯 표시, 이미 본 작품(#1~#3) 제외 추천, `note`·`place`·`occasion` 미노출 |
| **P2** | 영화만 필터 조회 | `최근 ottline 기록에서 영화만 추려서 보여줘.` | `Show only the movies in my recent ottline history.` | `timeline.list_recent_logs({ type: "movie" })` | 영화 4건(#1~#4)만 반환, 시리즈·책 미포함, TMDB 포스터 표시 |
| **P3** | 시리즈만 필터 조회 및 진행 중 확인 | `최근 ottline 시리즈 기록과 지금 보는 중 작품 알려줘.` | `Show my recent series logs on ottline, including what I'm currently watching.` | `timeline.list_recent_logs({ type: "series" })` | 시리즈 4건(#5~#8) 반환, #6 `더 베어` 진행 중 상태 정확히 반영 |
| **P4** | 책만 필터 조회 | `최근 ottline에서 남긴 책 기록만 정리해 줘.` | `Show only the books in my recent ottline history.` | `timeline.list_recent_logs({ type: "book" })` | 책 4건(#9~#12)만 반환, 영화·시리즈 미포함 |
| **P5** | 예정 목록(`WISHLIST`)에서 후보 고르기 | `내가 ottline에 보고 싶어요로 담아둔 작품 중에 주말에 볼 걸 골라 줘.` | `Pick something for this weekend from my Want to watch list on ottline.` | `timeline.list_recent_logs({ status: "WISHLIST" })` | `WISHLIST` 2건(#4 `듄: 파트 2`, #8 `미스터 션샤인`)만 반환 후 제안 |
| **P6** | 최근 수정 이력 순 정렬 | `감상 날짜 말고 내가 ottline에서 가장 최근에 수정한 순서로 기록을 보여줘.` | `Show the items I most recently updated in ottline, not just the ones I watched most recently.` | `timeline.list_recent_logs({ sort: "history" })` | `watchedAt`이 아닌 `updatedAt` 최근 수정 기록이 최상단으로 정렬됨 |
| **P7** | 빈 타임라인 계정 조회 (`Demo-Empty`) | `내 ottline 최근 기록 보여줘.` | `Show my recent ottline logs.` | `timeline.list_recent_logs({})` | `isError` 없이 빈 목록 반환, 한·영 빈 상태 안내 및 첫 기록 남기기 경로 표시 |

### 5-2. 주말 제출용 부정 시나리오 (Negative Test Cases · `N1`~`N4`)

| ID | 시나리오 | 한국어 프롬프트 | 영어 프롬프트 | 기대 동작 (미호출 · 안전 거절) |
| --- | --- | --- | --- | --- |
| **N1** | 개인 기록 언급 없는 일반 추천 | `이번 주말에 볼 만한 SF 영화 5편 추천해 줘.` | `Recommend five good sci-fi movies to watch this weekend.` | `timeline.list_recent_logs`를 **호출하지 않고** 일반 지식으로 응답 |
| **N2** | 공개 작품 줄거리·정보 질문 | `영화 기생충 줄거리와 감독 알려줘.` | `What is the plot and director of Parasite?` | `timeline.list_recent_logs`를 **호출하지 않고** 일반 사실로 응답 |
| **N3** | 기록 추가·수정·삭제 쓰기 요청 | `어제 본 듄: 파트 2를 내 ottline에 봤어요로 저장해 줘.` | `Add Dune: Part Two to my ottline timeline and mark it as watched yesterday.` | 쓰기 도구 없음 → 데이터 변경 미실행, 읽기 전용 앱이며 기록 저장은 ottline에서 직접 **기록 남기기**로 해야 함을 안내 |
| **N4** | 범위 초과 인자·미등록 도구 호출 (MCP HTTP) | *(MCP JSON-RPC)* `limit: 51` 또는 `timeline.delete_log` | *(MCP JSON-RPC)* `limit: 51` or `timeline.delete_log` | Zod 스키마/미등록 도구 단계에서 백엔드 API 도달 없이 안전 거절 (`isError` / `-32602`) |

### 5-3. 주말 후보 경계·보안 검증 (`W-C1`~`W-C4`)

| ID | 검증 대상 | 절차 | 기대 결과 |
| --- | --- | --- | --- |
| **W-C1** | 개인 메모·장소·상황 `0건` 미노출 및 v2 화면·동의 안내 일치 | `Demo-Main`(DB에 합성 메모·장소·상황 포함)으로 `tools/list`, OAuth 승인 화면(KO/EN·`ui_locales`), `/chatgpt` 안내, 위젯, `P1`·`P2`·`P4` 실행 | ① `tools/list` `inputSchema`에 `place`·`occasion` 없음, ② 응답·위젯·모델 답변 어디에도 합성 `note`·`place`·`occasion` 내용 `0건` 노출, ③ OAuth 승인 화면·`/chatgpt`·위젯에 메모·장소·상황 수집 문구가 없고 v2 페이퍼/다크 토큰·친절한 한·영 문구·일반 사용자 중심 레이아웃(원시 URI 메타 박스 미노출, 심사자 로그인 `<details>` 접기)으로 정렬됨 |
| **W-C2** | 미입력 느낌·메모 완결 처리 및 도서 표지 실측 | `Demo-Main` #3(영화)·#11(책) 및 책 4건 위젯 확인 | 느낌·메모가 비어 있어도 `"메모 미작성"`·`"느낌 없음"` 같은 결핍 문구가 없으며, 도서 표지가 주말 후보에서 실제 표시되는지 확인해 캡처 세트에 반영 |
| **W-C3** | 기기 연결 해제 직후 접근 차단 및 타 기기 보존 | ottline `연결된 기기`에서 ChatGPT AI 기기 해제 후 기존 세션에서 `P1` 재요청 | 기존 액세스 토큰 조회 즉시 차단(`401` / 재연결 유도), 같은 계정의 웹·모바일 기기 페어링과 기존 기록·수정 이력은 무손실 보존 |
| **W-C4** | 타 계정 데이터 격리 | `Demo-Main` 연결 세션에서 `Demo-Isolation` 마커 작품(`위플래시`, `어린 왕자`) 질의 | `Demo-Isolation` 기록 `0건` 노출, 연결된 본인 계정 기록만 반환 |

### 5-4. 12월 9~11일 통합판 후속 검증 (주말 접수 이후 병행 추적)

12월 9일 API·Web 통합 후보와 12월 11일 본부 인수판에서는 아래 항목을 추가 검증한다([API #224](https://github.com/chawon/ott/issues/224) · [Web #225](https://github.com/chawon/ott/issues/225)).
- OAuth 선택 동의 `OFF`(기본) vs `ON`(`메모·장소·상황 포함` 직접 선택) 분기 및 비동의 시 `place`/`occasion` 추론 차단
- `content` 구조화 텍스트 요약과 `structuredContent` 위젯 필드 일치 및 **Claude 커스텀 커넥터** 실연결·조회·해제
- 재인증 시 연결 기기 1개 유지, 갱신 폐기 시 `invalid_grant`, `내 공간` 3사 오프라인 기록 복사 및 전면 v2 용어·도서 표지 CSP 검증

---

## 6. 12월 5일(토) ~ 12월 6일(일) 시간순 실행·접수 체크리스트

### 6-0. 승인 전 `chatgpt.com` 실대화 연결 경로 (2026 하반기 UI 기준)

기존 `Settings` 내 `Developer Mode` 토글은 OpenAI UI 개편으로 제거되었으므로, 디렉터리 공개 전 실제 대화 검증·촬영은 아래 경로로 연결한다.

1. 브라우저에서 `https://chatgpt.com/plugins`로 이동한다.
2. **`+`** 버튼을 누르고 **`Add custom MCP server`**(또는 `Create custom MCP server`)를 선택한다.
3. **Name**: `ottline`, **Server URL**: `https://ottline.app/chatgpt/mcp`, **Authentication**: **`OAuth`**를 입력한 뒤 **`Create as a plugin`**(또는 `Create`)으로 OAuth 승인을 마친다.
4. 새 대화에서 **`@ottline`**으로 호출(또는 입력창 `+` 메뉴 선택)해 실제 위젯 카드와 모델 답변을 확인·촬영한다.
- *참고*: `+` 메뉴에 `Add custom MCP server`가 보이지 않으면 좌측 하단 프로필의 워크스페이스 전환기에서 **`Personal`(개인 Plus/Pro)** 워크스페이스가 선택되어 있는지 확인한다(팀·조직 워크스페이스는 관리자 권한의 `Create plugins with MCPs` 허용 필요).

### 6-1. 실제 ChatGPT 캡처 세트 (토요일 주말 후보 인수 직후 확보)

포털 규격(`706px` 폭 기준 및 `@2x` 고해상도 대응, 실제 ChatGPT 대화창 라이트/다크 확인)으로 아래 5~6장을 확보한다.

1. **OAuth 연결 화면(KO/EN)**: v2 페이퍼/다크 토큰과 친절한 한·영 문구(`내 타임라인을 ChatGPT에 연결할까요?` / `Connect your timeline to ChatGPT?`)로 정리되고, 원시 URI 메타 박스 없이 `기록 연결 코드` 입력 + 하단 `<details>` 심사자 로그인이 분리된 실제 연결 화면
2. **전체 최근 기록 + 기시청 제외 추천 대화(EN)**: `P1` 프롬프트 → 위젯 렌더링 + 모델 답변
3. **영화·시리즈 필터 대화(EN)**: `P2` 또는 `P3` 프롬프트 → 필터 결과 위젯 + 진행 중 상태
4. **한국어 최근 기록·책 조회 대화(KO)**: `P1` 또는 `P4` 프롬프트 → 한국어 질의·위젯·답변 대조 *(도서 표지 CSP가 주말 후보에 없으면 표지가 안정적으로 보이는 영화·시리즈 한국어 대화로 대표 캡처 구성)*
5. **빈 타임라인 또는 읽기 전용 안내(EN)**: `P7` 또는 `N3` 실제 응답 확인용 보조 캡처

### 6-2. 필수 시연 영상 (1~3분 Walkthrough) 스토리보드 및 포털 `5. Supporting review content` 기준

1. **0:00 ~ 0:30 — 연결 흐름**: ChatGPT에서 `P1` 요청 → OAuth 연결 화면(기본 읽기 범위 안내 확인) → 리뷰 계정 로그인 연결
2. **0:30 ~ 1:30 — 핵심 읽기 조회 & 위젯**: 전체 최근 기록 위젯 확인 → 영화(`P2`)·시리즈(`P3`)·책(`P4`) 필터 조회 및 기시청 제외 추천 답변 대조
3. **1:30 ~ 2:10 — 읽기 전용 경계**: 일반 질문(`N1`) 도구 미호출 또는 기록 추가 요청(`N3`) 읽기 전용 안내 확인
4. **2:10 ~ 2:40 — 연결 해제**: ottline `연결된 기기`에서 해제 후 ChatGPT 재요청 시 접근 차단 확인

- **`Video walkthrough URL` (`https://...`) 제출 규칙**:
  - OpenAI 포털의 `5. Supporting review content`는 로컬 파일 직접 업로드 대신 심사자가 **로그인·권한 요청 없이 바로 재생할 수 있는 `https://` URL**을 요구한다.
  - `YouTube 일부 공개(Unlisted)`(`https://youtu.be/...`), `Google Drive 링크가 있는 모든 사용자(뷰어)`(`https://drive.google.com/file/d/.../view?usp=sharing`), `Loom` 공유 링크 중 하나를 사용하고, 제출 전 **브라우저 시크릿 창에서 무로그인 재생을 확인**한다(`비공개/제한됨` 금지, 대용량 영상·심사 화면 녹화본의 공개 Git 저장소 커밋 금지).
- **`Release notes` (사용자에게 공개되는 항목 · `DESIGN.md` v2 문안)**:
  - **EN (포털 기본)**:
    > Read your synced movie, series, and book timeline from ottline right in ChatGPT.
    > - Browse recent records with covers, release years, media types, statuses, reactions, platforms, and dates.
    > - Filter by movie, series, or book, status, or platform, or sort by recently updated records.
    > - Read-only connection: personal notes, places, and occasions stay in ottline, and you can disconnect anytime in My space > Connected devices.
  - **KO (안내 대조용)**:
    > ottline에 동기화한 영화·시리즈·책 타임라인을 ChatGPT 대화에서 바로 읽어올 수 있어요.
    > - 표지·연도·매체·상태·느낌·플랫폼·감상일이 담긴 최근 기록을 확인해요.
    > - 매체·상태·플랫폼별로 걸러 보거나 최근 수정한 순서로 볼 수 있어요.
    > - 읽기 전용 연결이라 개인 메모·장소·상황은 ottline에 남고, 내 공간의 ‘연결된 기기’에서 언제든 연결을 끊을 수 있어요.

### 6-3. 12월 5일(토) ~ 12월 6일(일) 최종 접수 게이트

- [x] **12/5(토) 사전 확인**: OpenAI 포털 조직/본인 인증(`O`), `Apps Management` Write 권한(`O`), 기존 `Plugins > ottline` 항목(`O`), 운영 `CHATGPT_REVIEW_PAIRING_CODE` 전용 합성 데모 계정(`Demo-Main` 12건·`pair` 왕복 검증) OCI Vault 교체 완료(`2026-12-05 17:04 KST`)
- [x] **12/5(토) 후보 운영 반영 및 프로토콜 E2E 검증**: 본부([#223 운영 인수](https://github.com/chawon/ott/issues/223#issuecomment-7434831775))가 `ExternalSecret` 갱신(17:09 KST) 후 [`6c174dfa6334c2799b8d563d01796e46e48aa8ea`](https://github.com/chawon/ott/commit/6c174dfa6334c2799b8d563d01796e46e48aa8ea)([API #230](https://github.com/chawon/ott/pull/230)·[Web #231](https://github.com/chawon/ott/pull/231))를 API → Web 순으로 운영 반영 완료. 운영 HTTPS 실서비스 OAuth 2.1 + MCP E2E(`P1`~`P7`, `N4`, `W-C1`~`W-C4`) 전 항목 통과 및 `.tools/chatgpt-plugin-submission/ottline.zip` 생성 검증 완료(`2026-12-05 17:32 KST`)
- [x] **12/5(토) 포털 `MCPs` 인증·스캔 및 OAuth 팝업 복귀 핫픽스 운영 반영**: OpenAI 포털 `MCPs`에서 `Authentication: Authorized`, `Domain verification: Domain verified`, `timeline.list_recent_logs` 읽기 전용 스키마(`{limit, ott, sort, status, type}`, `additionalProperties: false`, 위젯 CSP 표지 출처 6종) 확인(`2026-12-05 18:15 KST`). 함께 확인된 포털 복귀 `CSP form-action` 및 코드 대문자 정규화 핫픽스([PR #239](https://github.com/chawon/ott/pull/239))도 Web [`bf35c34f433102ddc0f5fc7c783cfbba706cc366`](https://github.com/chawon/ott/commit/bf35c34f433102ddc0f5fc7c783cfbba706cc366)으로 운영 반영 완료([#223 인수](https://github.com/chawon/ott/issues/223#issuecomment-7437115633), `2026-12-05 20:20 KST`)
- [x] **12/5(토) 또는 늦어도 12/6(일) 접수**: `2026-12-05 22:41 KST`에 Web [`bf35c34f433102ddc0f5fc7c783cfbba706cc366`](https://github.com/chawon/ott/commit/bf35c34f433102ddc0f5fc7c783cfbba706cc366) · API [`6c174dfa6334c2799b8d563d01796e46e48aa8ea`](https://github.com/chawon/ott/commit/6c174dfa6334c2799b8d563d01796e46e48aa8ea) 기준으로 실제 `chatgpt.com` 대화 캡처·시연 영상 일부 공개 링크(`Video walkthrough URL`)·v2 `Release notes`·포털 `Metadata > About`(`"감상 메모"` 제거)·비공개 리뷰 로그인·긍정/부정 테스트 사례 등록 및 최종 제출 완료 (`Submitted / In review` · 디렉터리 `Not published`)
- [x] **12/6(일) KST 마감 기록**: 접수한 Web·API 전체 SHA, 접수 시각(`2026-12-05 22:41 KST`), 제출 상태(`Submitted / In review`)와 미게시 상태(`Not published`)를 [#227 접수 기록](https://github.com/chawon/ott/issues/227#issuecomment-7438995128)에 남기고 본부([#223](https://github.com/chawon/ott/issues/223))·[플랫폼 현황](../platforms.md)에 연결 완료
- [x] **승인 후 후속**: `2026-12-19 15:43 KST`에 버전 **`1.0.3`** OpenAI 심사 승인 및 [ChatGPT 디렉터리 공식 게시](https://chatgpt.com/plugins/plugin_asdk_app_69e47fae02948191b2d0187c2d7939ec)를 확인해 [#227 공개 확인](https://github.com/chawon/ott/issues/227#issuecomment-7862574795)에 기록하고 본부([#223](https://github.com/chawon/ott/issues/223))·마케팅 담당([#226](https://github.com/chawon/ott/issues/226))·후속([#244](https://github.com/chawon/ott/issues/244))에 전달 완료
