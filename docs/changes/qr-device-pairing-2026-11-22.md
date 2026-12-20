# QR 코드 기기 연결 기획 변경안 (`#165`)

> 상태: **2026-12-20 기획 현행화 (데이터 안전성 관문 해소 완료 · `#169` 계측 및 API·플랫폼 기술 검토 인계본)** · 최초 작성: `2026-11-22` · 현행화 기준 `main` [`1726a0a`](https://github.com/chawon/ott/commit/1726a0a) · 연결: [#165](https://github.com/chawon/ott/issues/165) · [#158](https://github.com/chawon/ott/issues/158) · [#169](https://github.com/chawon/ott/issues/169) · [#234 재설치 복구](native-reinstall-and-device-recovery-2026-12-05.md) · [#280 수정 이력 복원](reinstall-history-recovery-2026-12-13.md) · [복구 카드](../pairing-recovery-card.md) · [문구 정합성 기준](ux-copy-and-content-alignment-2026-12-06.md)

> **역할·승인 구분**: 이 문서는 제품 기획 관점의 **사용자 문제·4갈래 연결 경로 역할 구분·기대 경험·안전 정책·한/영 확정 문구표·`#169` 연결 계측 요구사항 및 선행 기술 검토 항목**을 정의한다. 단기 만료 토큰 스키마·엔드포인트·카메라 스캐너 구현 방식은 API·플랫폼 담당의 기술 설계 범위다. 11월 초안에서 선행 관문이던 데이터 안전성 4건(`#161`·`#162`·`#163`·`#171`/`#182`)이 모두 해소됨에 따라, **월간 기록 달력(`#176`) 직후 이어질 다중 기기 주력 과제**로 현행화한다.

---

## 사용자 문제와 12월 출시 이후 연결 경로 구분

### 현재 동작과 남아 있는 마찰 (`main` `1726a0a` 기준)
- 12월에 4대 네이티브 무로그인 자격 증명 금고 복구([#234](native-reinstall-and-device-recovery-2026-12-05.md) → Android `2.0.10` `#236`, Apple `2.0.4` `#237`, Windows `2.0.5.0`/`2.0.6.0` `#238`)와 외부 AI 타임라인 읽기 연결([#223](https://github.com/chawon/ott/issues/223) · ChatGPT `1.1.0` [#244](chatgpt-next-version-244-2026-12-19.md))이 출시되어 **같은 기기 재설치**와 **같은 Apple·Google 생태계 기기 변경**은 코드 입력 없이 복구된다.
- 그러나 **서로 다른 OS 사이에서 두 번째 기기를 추가하는 실시간 연결**(`Web/Windows PC ↔ iPhone·iPad`, `Android 폰 ↔ iPad·Mac`, `Web 브라우저 ↔ Android 폰` 등)은 여전히 기존 기기의 `내 공간`(`My space`)에서 8자리 **`기록 연결 코드`**(`record connection code`)를 눈으로 읽고 새 기기에 수동 입력해야 한다.
- 큰 화면에서 기록을 쓰던 사용자가 휴대폰 앱을 설치해 연결하려는 순간, 8자리 영숫자 수동 입력 마찰 때문에 연결을 미루거나 두 기기에 서로 다른 로컬 타임라인이 따로 쌓이는 문제가 남는다.

### ottline 기기·채널 연결 4갈래 역할 경계

| 경로 | 해결하는 상황 | 권한·수명 특성 | 본 과제(`#165`)와의 관계 |
| --- | --- | --- | --- |
| **1. OS 자격 증명 금고 복구 (`#234`)** | 같은 기기 앱 삭제 후 재설치, 같은 iCloud/Google 계정 새 기기 이전 | 기기 금고 무조작 복구 / 클라우드 금고 1회 확인(`POST /api/auth/pair`) | 동일 생태계 복구 담당 (타 OS 연결은 미해결) |
| **2. 개인 보관용 `복구 카드` (`recovery card`)** | 모든 기기 분실·초기화 후 타임라인 복구 | 로컬 생성 PNG 이미지, 영구 `기록 연결 코드` 포함(타인 공유 금지) | 영구 오프라인 백업 수단으로 그대로 유지(실시간 QR과 혼합 금지) |
| **3. 단기·1회성 `QR 코드 기기 연결` (`#165`) + `기록 연결 코드` 입력** | **지금 눈앞에 있는 내 다른 기기(타 OS 포함)에 같은 타임라인 즉시 추가** | **요청 시에만 발급 · 짧은 만료 시간 · 1회 연결 즉시 소멸**(카메라 미지원 시 8자리 `기록 연결 코드` 폴백) | **본 변경안의 핵심 범위** |
| **4. 외부 AI 승인 연결 (`#223` · `#244`)** | ChatGPT·Claude 등에서 내 타임라인을 바탕으로 추천 질문 | OAuth 승인 화면 기반 **읽기 전용**(메모·TPO 선택 동의) | 전체 읽기·쓰기 동기화 기기를 등록하는 본 QR 연결과 권한 경계 분리 |

### 기대하는 사용자 경험 (핵심 시나리오)
1. **주 시나리오 (큰 화면 → 모바일·태블릿 즉시 연결)**:
   - 기존 기기(Web/PWA·Windows·macOS·iPad·모바일)의 `내 공간 > 기기 연결`에서 **`QR 코드로 다른 기기 연결`**을 누른다.
   - 짧은 남은 유효 시간이 표시된 일회용 연결 QR이 시트에 열린다(언제든 닫아 취소하거나 새로 발급 가능).
   - 새 기기(iPhone·iPad·Android)의 `내 공간 > 기기 연결`에서 **`QR 코드 스캔으로 연결`**로 스캔하면 연결 확인 시트가 열리고, 확인 즉시 같은 타임라인과 과거 수정 이력([`#280`](reinstall-history-recovery-2026-12-13.md))이 이어진다.
2. **기존 `기록 연결 코드`·`복구 카드`와의 보완 유지**:
   - 휴대폰 → 데스크톱(카메라 없는 PC) 방향 연결, 카메라 권한 거부, 기기 분실 복구 시에는 기존 8자리 `기록 연결 코드` 입력과 `복구 카드`를 그대로 사용한다.

### 완료 조건 (기획 인수 기준)
1. **빈 기기 무손실 연결 (`0건` 로컬 기록)**: 로컬 기록이 `0건`인 새 기기(최초 자동 발급된 빈 익명 세션 포함)에서 QR을 스캔해 확인하면 불필요한 빈 계정 병합 없이([`#234` 비병합 전환 규칙](native-reinstall-and-device-recovery-2026-12-05.md) 동일) 기존 계정의 타임라인과 백그라운드 수정 이력([`#280`](reinstall-history-recovery-2026-12-13.md))이 누락 없이 이어진다.
2. **로컬 기록 보유 기기의 명시적 병합 동의 (`1건 이상`)**: 새 기기에 이미 남긴 로컬 기록(미동기화 `outbox` 포함)이 `1건 이상` 있을 때는 스캔만으로 자동 병합하지 않고, **`"이 기기에 남긴 기록 {count}건을 연결할 타임라인과 합칠까요?"`** 확인/취소 단계를 거친다. 취소 시 양쪽 계정·로컬 DB·`outbox` 변화는 `0건`이다.
3. **단기 만료 · 1회성 · 즉시 무효화**: 연결용 QR은 화면 진입 시 자동 노출되지 않고 사용자가 버튼을 눌렀을 때만 발급되며, 영구 `기록 연결 코드` 원문을 QR 페이로드에 절대 담지 않는다. 짧은 유효 시간 경과·1회 연결 완료·표시 시트 닫기(취소)·재발급 시 이전 토큰은 즉시 무효화된다.
4. **오류·권한 거부 폴백**: 만료된 QR, 이미 사용된 QR, 오프라인 상태, 카메라 권한 거부 시 아래 확정 문구표의 한·영 안내와 함께 기존 8자리 `기록 연결 코드` 직접 입력으로 즉시 전환할 수 있다.
5. **구형 설치판 호환**: 기존 배포된 Web 및 네이티브 설치판의 8자리 `기록 연결 코드` 입력·`복구 카드` 저장·기기 목록·연결 해제 흐름이 깨지지 않는다.

---

## 공통 목표와 플랫폼 차이

- **관련 기능 기준표 항목**([feature-matrix.md](../feature-matrix.md)): `3. 계정·기기 연결`, `4. 동기화·오프라인`, `9. 기기 표기·계측`, `10. 언어·접근성·상태 안내`.
- **공통 유지 결과**: QR로 합류한 기기도 기존 코드 연결과 동일한 `user_devices` 등록(기기 유형 라벨 정상 표시), 로컬 우선 동기화(`outbox` → `push`/`pull`), 백그라운드 수정 이력 복원(`#280`), 개인 프로필 규칙을 따른다.

| 대상 | 목표 지원 범위 | 기대 경험 |
| --- | --- | --- |
| **Web/PWA · Windows · macOS** | **공통 필수(QR 표시)** / 명시적 비범위(1단계 웹캠 스캔 제외) | `내 공간 > 기기 연결`에서 일회용 연결 QR 표시·남은 시간 안내·닫기(무효화)·재발급. 다른 기기에서 코드를 받아올 때는 기존 8자리 `기록 연결 코드` 입력 유지. |
| **iPhone · iPad · Android** | **공통 필수(QR 표시 + 앱 내 카메라 스캔)** | `내 공간 > 기기 연결`에서 일회용 연결 QR 표시 및 앱 내 카메라 스캔으로 연결. 카메라 미지원·권한 거부 시 `기록 연결 코드` 입력 칸으로 즉시 전환. |
| **Chrome·Edge·Whale 확장 · 토스 인앱 · ChatGPT용 ottline** | **명시적 미지원** | 보조 진입·별도 인앱·외부 AI 읽기 전용 채널로 각 채널의 기존 연결 계약 유지. |

---

## 제품 정책과 안전 기준

1. **기본 비노출 & 요청 시 발급**: `내 공간` 진입 즉시 QR이 떠 있어 어깨너머 촬영되는 일을 막기 위해 사용자가 `QR 코드로 다른 기기 연결`을 눌렀을 때만 단기 토큰을 발급·표시한다.
2. **영구 `기록 연결 코드` 비노출 & `복구 카드` 분리**:
   - QR 이미지 데이터에는 영구 `기록 연결 코드`를 넣지 않고 서버가 검증하는 단기·1회성 불투명 교환 토큰만 담는다.
   - 개인 보관용 `복구 카드` PNG에는 실시간 QR을 넣지 않아 사진첩·클라우드 공유로 인한 우발적 기기 추가 위험을 차단한다.
3. **로컬 미전송 편집(`outbox`) 보존 병합**: 로컬 기록이 `1건 이상`인 기기에서 사용자가 병합 연결을 승인하면, 연결 전환 과정에서 기존 로컬 미전송 기록·편집이 유실되지 않고 연결 계정에 안전하게 합류해야 한다.
4. **한·영 확정 문구표 ([`DESIGN.md`](../../DESIGN.md#10-voice--tone) · [`#259` 상시 문구 규약](ux-copy-and-content-alignment-2026-12-06.md) 준수)**:

| 화면 위치 / 상태 | 한국어 확정 문구 (해요체) | 영어 확정 문구 (`sentence case`) |
| --- | --- | --- |
| `내 공간` QR 표시 진입 버튼 | `QR 코드로 다른 기기 연결` | `Connect another device with QR` |
| `내 공간` QR 스캔 진입 버튼 (모바일·태블릿) | `QR 코드 스캔으로 연결` | `Scan QR code to connect` |
| QR 표시 시트 제목 | `다른 기기에서 이 QR 코드를 스캔해 주세요` | `Scan this QR code on your other device` |
| QR 표시 시트 프라이버시 고지 | `내 다른 기기를 연결할 때만 사용해 주세요. 캡처하거나 다른 사람에게 공유하지 마세요.` | `Use this only to connect your own device. Don’t screenshot or share this code.` |
| QR 표시 중 불러오기 / 유효 시간 만료 | `연결용 QR 코드를 준비하고 있어요…` / `QR 코드 유효 시간이 지났어요. 새로 만들어 다시 스캔해 주세요.` (`새 QR 코드 만들기`) | `Preparing your connection QR code…` / `This QR code expired. Generate a new one and scan again.` (`Generate new QR code`) |
| 스캔 확인 — 빈 기기 (`로컬 기록 0건`) | `기존 타임라인을 이 기기에 연결할까요?` (`타임라인 연결하기` / `취소`) | `Connect your existing timeline to this device?` (`Connect timeline` / `Cancel`) |
| 스캔 확인 — 기록 보유 기기 (`로컬 기록 {count}건`) | `이 기기에 남긴 기록 {count}건을 연결할 타임라인과 합칠까요? 합친 뒤에는 되돌릴 수 없어요.` (`기록 합치고 연결하기` / `취소`) | `Merge {count} records on this device with the connected timeline? This can’t be undone.` (`Merge and connect` / `Cancel`) |
| 오류 — 만료되었거나 이미 사용된 QR | `이미 사용했거나 만료된 QR 코드예요. 기존 기기에서 새 QR 코드를 열어 주세요.` | `This QR code was already used or expired. Open a fresh QR code on your other device.` |
| 오류 — 유효하지 않은 QR | `ottline 기기 연결용 QR 코드가 아니에요. 기존 기기의 내 공간에서 연 QR 코드인지 확인해 주세요.` | `This isn’t an ottline device connection QR code. Check that you opened it from My space on your other device.` |
| 오류 — 카메라 권한 거부 (폴백 행동 포함) | `카메라 권한이 꺼져 있어 스캔할 수 없어요. 기기 설정에서 허용하거나 기록 연결 코드를 직접 입력해 주세요.` (`기록 연결 코드 입력하기`) | `Camera access is turned off. Allow it in device settings or enter your record connection code instead.` (`Enter record connection code`) |
| 오류 — 오프라인 / 네트워크 실패 | `인터넷 연결을 확인한 뒤 다시 시도해 주세요. 연결이 어려우면 기록 연결 코드로도 이어갈 수 있어요.` | `Check your internet connection and try again. You can also connect with your record connection code.` |
| 연결 완료 토스트 | `기기를 연결했어요. 타임라인을 불러오고 있어요.` | `Device connected. Loading your timeline.` |

---

## `#169` 연계 기기 연결 계측 정합성 요구사항 (API·클라이언트 조율 입력안)

`2026-12-20` 현행 소스(`1726a0a`) 점검 결과, 현재 `login_success` 이벤트만으로는 다중 기기 연결 시도·성공률과 경로별 비중을 산출할 수 없다:
- **현행 비대칭 실태**: Web(`apps/web/lib/auth.ts`)은 최초 자동 계정 생성(`method: "register"`)과 코드 연결(`method: "pair"`) 모두 `login_success`를 전송하고, Android(`OttlineRepository.kt`)는 `method: "pairing_code" | "device_recovery" | "twa_handoff"`를 전송하며, Apple(`OttlineRepository.swift`)은 `source: "native_handoff"`만 전송하고 코드 연결·금고 복구 시 미전송, Windows는 미전송 상태다. 또한 **전 플랫폼에 연결 시도(분모)와 실패 사유 이벤트가 없다.**
- **`#169` · `#165` 공통 계측 설계 원칙**:
  1. **기존 `qualifiedActors` 하위 호환 보존**: `AnalyticsMetricsQuery`의 기존 `login_success` 해석은 한 릴리스 이상 하위 호환으로 유지하되, **최초 자동 등록(`register`)은 기기 연결 성공 지표에서 엄격히 분리**한다.
  2. **동일 시도 ID(`attemptId`) 기반 시도·성공·실패 분리**: 사용자가 연결 흐름을 시작할 때 클라이언트 불투명 UUID `attemptId`를 부여해 재시도·취소·성공을 1회 시도로 중복 제거하고, 아래 `method`와 `failureReason`만 수집한다(**영구 `기록 연결 코드`·단기 QR 토큰·개인 기록 제목은 절대 계측 속성에 포함하지 않음**):
     - `method` 구분: `code`(8자리 `기록 연결 코드` 수동 입력) · `qr`(`#165` QR 스캔) · `browser_handoff`(웹/TWA→네이티브 자동 이어받기) · `vault_same_device`(`#234` 같은 기기 재설치 무조작 복구) · `vault_cloud_confirm`(`#234` 클라우드 금고 새 기기 1회 확인) *(외부 AI 읽기 전용 `ai_oauth`는 별도 채널 지표 `#226`으로 분리)*
     - `mergeMode` 구분: `empty_device`(`0건`) · `merged_local_records`(`1건 이상` 병합 동의)
     - `failureReason` 구분: `invalid_code` · `qr_expired` · `qr_already_used` · `invalid_qr` · `camera_denied` · `offline_or_network` · `merge_cancelled` · `rate_limited`

---

## API·플랫폼 담당 선행 기술 검토 요청 항목

구현 카드 분리 전 아래 4가지를 API·모바일·데스크톱 담당과 확정한다:

1. **단기 만료 · 1회성 토큰 교환 및 동시 스캔 원자성**: 영구 `기록 연결 코드` 대신 짧은 TTL(예: 120~180초 검토)의 1회용 토큰 발급·취소·교환 API 설계, 동시 스캔 시 단일 요청만 선점(`AccountWriteLock` 등 기존 잠금 정합) 및 과도한 발급/교환 시도에 대한 rate limit.
2. **앱 내 스캐너 전용 페이로드 vs OS 기본 카메라 스캔 경계**: URL 쿼리·브라우저 히스토리·리퍼러·서버 액세스 로그에 토큰이 남지 않도록 **앱 내 스캐너 전용 불투명 페이로드**(또는 토큰 미포함 안내 경로) 중 가장 안전한 형식 확정.
3. **빈 기기 비병합(`pairWithoutMerge`) vs 기록 보유 기기 병합(`oldUserId`) 및 `#280` 이력 복원 자동 시작**: 스캔 기기의 로컬 기록 유무(`0건` vs `1건 이상` + `outbox`)에 따른 기존 `AuthService.pair` 호출 규격 일치와, 연결 직후 `#280` 백그라운드 수정 이력 복원(`GET /api/logs/history/page`) 자동 진입 확인.
4. **`#169` 공통 계측 스키마 확정**: 위 `attemptId`·`method`·`mergeMode`·`failureReason` 수집과 `user_devices` 등록 기기 기준 실제 다중 기기 활동 집계 가능 범위 확정.

---

## 출시와 복구 · 출시 후 개선 판단

- **착수 순서**: 월간 기록 달력(`#176`) Web 1단계 착수 이후 → `#169` 연결 계측 정의 및 위 4대 기술 검토 확정 → **API 선배포·실계약 확인 → Web/PWA(QR 표시) + Android·iPhone/iPad(QR 표시·스캔) → macOS·Windows(QR 표시)** 순차 반영.
- **되돌림 조건**: 토큰 만료·병합 경계 이상이 발견되면 기존 `기록 연결 코드`·`복구 카드` 데이터에 영향 없이 QR 발급/스캔 진입점만 즉시 비활성화해 복구할 수 있다.
- **성공 지표 (출시 후 완료된 28일 KST, `#169` 확정 정의 기준, 운영자·QA 제외)**:
  - **QR 연결 완료율**: `method="qr"` 고유 시도(`attemptId`) 대비 연결 성공 비율 및 `failureReason`(만료·권한 거부·취소·오프라인) 분포.
  - **연결 수단 비중 및 다중 기기 전환**: 신규 추가 기기 연결(`vault_same_device` 같은 기기 재설치 제외) 중 `qr` vs `code` vs `browser_handoff` vs `vault_cloud_confirm` 비중과 첫 기록 달성 계정의 14일 내 2번째 기기 연결 추이 관찰.
