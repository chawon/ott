# QR 코드 기기 연결 기획 변경안 (`#165`)

> 상태: **2026-12-24 본부 재검토 보완본 (판정 우선순위 · 실제 병합 영향 고지 · `#280` 분리 · `#169` 집계 예시 반영)** · 최초 작성: `2026-11-22` · 현행화 기준 `main` [`89d2209`](https://github.com/chawon/ott/commit/89d220940628889f2832f5bda482faf7f69665dc) · 연결: [#165](https://github.com/chawon/ott/issues/165) · [#158](https://github.com/chawon/ott/issues/158) · [#169](https://github.com/chawon/ott/issues/169) · [동일 작품 병합 이력 검증 #358](https://github.com/chawon/ott/issues/358) · [#234 재설치 복구](native-reinstall-and-device-recovery-2026-12-05.md) · [#280 수정 이력 복원](reinstall-history-recovery-2026-12-13.md) · [복구 카드](../pairing-recovery-card.md) · [문구 정합성 기준](ux-copy-and-content-alignment-2026-12-06.md)

> **역할·승인 구분**: 이 문서는 제품 기획 관점의 **사용자 문제·4갈래 연결 경로 역할 구분·계정 상태 판정 우선순위와 실제 병합 영향 고지·연결 성공과 이력 복원 시점 분리·한/영 확정 문구표·`#169` 연결 계측 집계 예시 및 선행 기술 검토 항목**을 정의한다. 단기 만료 토큰 스키마·엔드포인트·카메라 스캐너 구현 방식과 서버 병합 시 동일 작품 이력 보존 검증([#358](https://github.com/chawon/ott/issues/358))은 API·플랫폼 담당의 범위다. 현재 단계에서 QR 구현이나 운영 반영은 시작하지 않는다.

---

## 사용자 문제와 12월 출시 이후 연결 경로 구분

### 현재 동작과 남아 있는 마찰 (`main` `89d2209` 기준)
- 12월에 4대 네이티브 무로그인 자격 증명 금고 복구([#234](native-reinstall-and-device-recovery-2026-12-05.md) → Android `#236`, Apple `#237`, Windows `#238`)와 외부 AI 타임라인 읽기 연결([#223](https://github.com/chawon/ott/issues/223) · ChatGPT `1.1.0` [#244](chatgpt-next-version-244-2026-12-19.md))이 출시되어 **같은 기기 재설치**와 **같은 Apple·Google 생태계 기기 변경**은 코드 입력 없이 복구된다.
- 그러나 **서로 다른 OS 사이에서 두 번째 기기를 추가하는 실시간 연결**(`Web/Windows PC ↔ iPhone·iPad`, `Android 폰 ↔ iPad·Mac`, `Web 브라우저 ↔ Android 폰` 등)은 여전히 기존 기기의 `내 공간`(`My space`)에서 8자리 **`기록 연결 코드`**(`record connection code`)를 눈으로 읽고 새 기기에 수동 입력해야 한다.
- 큰 화면에서 기록을 쓰던 사용자가 휴대폰 앱을 설치해 연결하려는 순간, 8자리 영숫자 수동 입력 마찰 때문에 연결을 미루거나 두 기기에 서로 다른 타임라인이 따로 쌓이는 문제가 남는다. *(단, QR 스캔과 8자리 `기록 연결 코드` 수동 입력 모두 서버 검증과 `user_devices` 기기 등록을 거치므로 **온라인 연결이 필수**다.)*

### ottline 기기·채널 연결 4갈래 역할 경계

| 경로 | 해결하는 상황 | 권한·수명 특성 | 본 과제(`#165`)와의 관계 |
| --- | --- | --- | --- |
| **1. OS 자격 증명 금고 복구 (`#234`)** | 같은 기기 앱 삭제 후 재설치, 같은 iCloud/Google 계정 새 기기 이전 | 기기 금고 무조작 복구 / 클라우드 금고 1회 확인(`POST /api/auth/pair`) | 동일 생태계 복구 담당 (타 OS 연결은 미해결) |
| **2. 개인 보관용 `복구 카드` (`recovery card`)** | 모든 기기 분실·초기화 후 타임라인 복구 | 로컬 생성 PNG 이미지, 영구 `기록 연결 코드` 포함(타인 공유 금지) | 영구 오프라인 보관용 백업 수단으로 그대로 유지(실시간 연결 시에는 온라인에서 코드 입력, 실시간 QR과 혼합 금지) |
| **3. 단기·1회성 `QR 코드 기기 연결` (`#165`) + `기록 연결 코드` 입력** | **지금 눈앞에 있는 내 다른 기기(타 OS 포함)에 같은 타임라인 즉시 추가** | **온라인 필수 · 요청 시에만 발급 · 짧은 만료 시간 · 1회 연결 즉시 소멸**(카메라 미지원·거부 시 온라인 8자리 `기록 연결 코드` 폴백) | **본 변경안의 핵심 범위** |
| **4. 외부 AI 승인 연결 (`#223` · `#244`)** | ChatGPT·Claude 등에서 내 타임라인을 바탕으로 추천 질문 | OAuth 승인 화면 기반 **읽기 전용**(메모·TPO 선택 동의) | 전체 읽기·쓰기 동기화 기기를 등록하는 본 QR 연결과 권한 경계 분리 |

### 기대하는 사용자 경험 (핵심 시나리오)
1. **주 시나리오 (큰 화면 → 모바일·태블릿 즉시 연결)**:
   - 기존 기기(Web/PWA·Windows·macOS·iPad·모바일)의 `내 공간 > 기기 연결`에서 **`QR 코드로 다른 기기 연결`**을 누른다.
   - 짧은 남은 유효 시간이 표시된 일회용 연결 QR이 시트에 열린다(언제든 닫아 취소하거나 새로 발급 가능).
   - 새 기기(iPhone·iPad·Android)의 `내 공간 > 기기 연결`에서 **`QR 코드 스캔으로 연결`**로 스캔하면, 서버와 로컬 상태를 함께 확인해 기기 상태(아래 4분류)에 맞는 확인 시트를 열고 동의 후에만 연결·전환한다.
2. **기존 `기록 연결 코드`·`복구 카드`와의 보완 유지**:
   - 휴대폰 → 데스크톱(카메라 없는 PC) 방향 연결, 카메라 권한 거부, 기기 분실 복구 시에는 온라인 상태에서 기존 8자리 `기록 연결 코드` 입력과 `복구 카드`를 그대로 사용한다.

### 완료 조건 (기획 인수 기준)
1. **계정·기기 4분류별 무손실 전환 및 무확인 자동 병합 금지**: 현행 [`AuthService.pair` → `mergeUsers`](../../apps/api/src/main/java/com/watchlog/api/service/AuthService.java)는 다른 `oldUserId` 전달 시 서버 기록·댓글·반응을 이전하고 **이전 계정의 모든 연결 기기(`user_devices`)와 계정을 삭제**하므로, 로컬 `0건`만으로 빈 계정이라 단정하지 않는다. 아래 **계정·기기 4분류 표**에 따라 소유와 데이터 범위가 확인되고 사용자가 동의하기 전에는 자동 병합이나 세션 덮어쓰기를 절대 수행하지 않는다.
2. **연결 성공과 `#280` 수정 이력 복원 시점 분리**: 서버 기기 등록(`user_devices`)과 최신 현재 기록(`sync/pull`) 동기화가 끝나면 즉시 연결 성공으로 처리해 타임라인 이용을 막지 않으며, 향후 [`#280`](reinstall-history-recovery-2026-12-13.md) 전체 이력 복원은 연결 이후 백그라운드 비동기 단계(중단 시 재개 가능)로 분리한다.
3. **단기 만료 · 1회성 · 즉시 무효화**: 연결용 QR은 화면 진입 시 자동 노출되지 않고 사용자가 버튼을 눌렀을 때만 발급되며, 영구 `기록 연결 코드` 원문을 QR 페이로드에 절대 담지 않는다. 짧은 유효 시간 경과·1회 연결 완료·표시 시트 닫기(취소)·재발급 시 이전 토큰은 즉시 무효화된다.
4. **오류·권한 거부·오프라인 안내 정합**: 만료·기사용 QR이나 카메라 권한 거부 시에는 8자리 `기록 연결 코드` 직접 입력으로 즉시 전환할 수 있게 하고, **오프라인 상태에서는 QR과 코드 입력 모두 인터넷 연결이 필요함을 정직하게 안내**한다.
5. **구형 설치판 호환**: 기존 배포된 Web 및 네이티브 설치판의 8자리 `기록 연결 코드` 입력·`복구 카드` 저장·기기 목록·연결 해제 흐름이 깨지지 않는다.

---

## 공통 목표와 플랫폼 차이

- **관련 기능 기준표 항목**([feature-matrix.md](../feature-matrix.md)): `3. 계정·기기 연결`, `4. 동기화·오프라인`, `9. 기기 표기·계측`, `10. 언어·접근성·상태 안내`.
- **공통 유지 결과**: QR로 합류한 기기도 기존 코드 연결과 동일한 `user_devices` 등록(기기 유형 라벨 정상 표시), 로컬 우선 동기화(`outbox` → `push`/`pull`), 개인 프로필 규칙을 따른다.

| 대상 | 목표 지원 범위 | 기대 경험 |
| --- | --- | --- |
| **Web/PWA · Windows · macOS** | **공통 필수(QR 표시)** / 명시적 비범위(1단계 웹캠 스캔 제외) | `내 공간 > 기기 연결`에서 일회용 연결 QR 표시·남은 시간 안내·닫기(무효화)·재발급. 다른 기기에서 코드를 받아올 때는 온라인 상태에서 기존 8자리 `기록 연결 코드` 입력 유지. |
| **iPhone · iPad · Android** | **공통 필수(QR 표시 + 앱 내 카메라 스캔)** | `내 공간 > 기기 연결`에서 일회용 연결 QR 표시 및 앱 내 카메라 스캔으로 연결. 카메라 미지원·권한 거부 시 `기록 연결 코드` 입력 칸으로 즉시 전환. |
| **Chrome·Edge·Whale 확장 · 토스 인앱 · ChatGPT용 ottline** | **명시적 미지원** | 보조 진입·별도 인앱·외부 AI 읽기 전용 채널로 각 채널의 기존 연결 계약 유지. |

---

## 제품 정책과 안전 기준

### 1. QR 노출·토큰 보안 원칙
- **기본 비노출 & 요청 시 발급**: `내 공간` 진입 즉시 QR이 떠 있어 어깨너머 촬영되는 일을 막기 위해 사용자가 `QR 코드로 다른 기기 연결`을 눌렀을 때만 단기 토큰을 발급·표시한다.
- **영구 `기록 연결 코드` 비노출 & `복구 카드` 분리**: QR 데이터에는 영구 `기록 연결 코드`를 넣지 않고 서버가 검증하는 단기·1회성 불투명 교환 토큰만 담는다. 개인 보관용 `복구 카드` PNG에는 실시간 QR을 넣지 않는다.

### 2. 스캔 기기의 판정 우선순위 · 계정 상태 분류 및 실제 병합 영향 고지

미등록(`userId` 미발급) 상태에서도 오프라인으로 먼저 남긴 로컬 기록이나 미전송 `outbox` 변경이 있을 수 있고([`OttlineRepository.swift:285-297`](../../apps/apple-core/Sources/OttlineCore/Data/OttlineRepository.swift)), 반대로 로컬 DB가 `0건`이어도 현재 세션(`currentUserId`)의 서버 계정에 기록·공개 댓글·반응이나 다른 연결 기기가 있을 수 있다. 따라서 **“미등록”이나 “로컬 `0건`” 단일 조건만으로 빈 기기(①)로 보내지 않고**, 스캔 시 사전 확인(`prepare`)과 최종 확정(`exchange`) 직전에 **반드시 아래 위→아래 우선순위(0순위~4순위)로 판정**한다.

- **확정 직전 재판정(`State Drift` 방어)**: 확인 화면이 열려 있는 동안 새 로컬 기록·`outbox` 저장, 백그라운드 동기화, 계정 전환·해제 등으로 사전 확인 시점의 스냅샷과 로컬 또는 서버 상태가 달라지면 기존 동의를 그대로 실행하지 않고 즉시 중단·재판정해 갱신된 확인 화면을 다시 표시한다.
- **최종 병합 동의 전 필수 고지 3요소**: 계정 병합(`mergeUsers`)을 수반하는 선택지(②의 병합 선택 및 ③)에서는 한국어·영어 화면 모두 최종 동의 전에 **① 합쳐지는 범위(이 기기의 기록·미전송 변경뿐 아니라 현재 계정의 서버 기록·공개 댓글·반응 전체), ② 이전 계정에 연결된 다른 기기들의 연결 해제, ③ 합친 뒤 되돌릴 수 없는 점**을 명시한다. 비병합 전환(`이 기기만 전환하기`)이나 `취소`를 선택하면 이전 계정 데이터와 다른 기기 연결은 100% 보존한다.

| 판정 우선순위 · 상태 분류 | 판정 조건 (위에서 아래 순서로 첫 일치 항목 적용) | 병합(`mergeUsers`) 여부 및 동작 | 동의 전 · `취소`(또는 `이 기기만 전환`) 시 보존 데이터 |
| --- | --- | --- | --- |
| **0순위 — 소유·범위 미확인 보류**<br>(`hold_unverified`) | 금고 판독 지연(`vaultReadDeferred`), 해제·복구 후보 미확정 등으로 **소유자가 확인되지 않은 대기열(`outbox`)**이 있거나, 현재 등록 계정이 있으나 서버 보유 범위 조회가 실패(`unknown`)한 상태 | **전환·병합 모두 보류 (실행 차단)** · 소유와 서버 범위가 확인될 때까지 자동 전환이나 자동 병합을 진행하지 않고 재확인 안내 표시 | 로컬 DB, 미전송 `outbox`, 현재 세션 및 양쪽 서버 계정·기기 연결 변경 `0건` |
| **1순위 — ④ 같은 계정 재연결**<br>(`same_account_reconnect`) | 스캔 기기의 확인된 `userId`가 QR 발급 대상 계정의 `userId`와 이미 동일한 경우 *(동일 계정 소유의 미전송 `outbox`가 남아 있는 활성 기기도 ③이 아닌 여기에 해당)* | **계정 병합 없음 (`mergeUsers` 호출 금지)** · 활성 기기면 중복 `user_devices` 행을 만들지 않고 `"이미 같은 타임라인에 연결된 기기예요."` 안내와 함께 남은 동일 계정 `outbox`를 `push`하고 최신 상태를 `pull`함. 과거 해제된(`401`) 기기에서 같은 계정을 다시 연결할 때만 병합 없이 활성 기기로 재등록 후 동일 계정 `outbox` 동기화 | 기존 기록·이력·동일 계정 `outbox`·연결된 타 기기 목록 모두 보존(중복 기기 행 생성 `0건`) |
| **2순위 — ③ 로컬 기록 또는 미전송 변경 보유 기기**<br>(`local_or_outbox_dirty`) | 위 0·1순위가 아니면서(**미등록 상태에서 남긴 로컬 기록·미전송 변경 `>= 1건` 포함**), 로컬 활성 기록 `1건 이상` **또는** 소유가 확인된 미전송 `outbox`가 `1건 이상` 있는 기기 | **자동 전환·자동 병합 금지 → 전체 영향 고지 후 명시적 병합 동의 필수** · 로컬 기록·미전송 변경뿐 아니라(등록 계정인 경우) 현재 계정의 서버 기록·댓글·반응 합산 영향, 이전 계정의 타 기기 연결 해제, 되돌릴 수 없음을 모두 고지함. `계정 합치고 연결하기` 동의 시에만(미등록 기기는 임시 계정/스냅샷 반영을 포함해) 미전송 `outbox`의 작품·기록·이력 ID를 유실 없이 반영한 뒤 병합 연결 수행 | `취소` 시 로컬 DB(`IndexedDB`/`Room`/`SQLite`), 미전송 `outbox`, 현재 세션 및 양쪽 서버 계정·타 기기 연결 변경 `0건` |
| **3순위 — ② 로컬·대기열은 `0건`이나 서버에 데이터·타 기기가 있는 계정**<br>(`server_only_account`) | 로컬 활성 기록 `0건` · `outbox 0건`이지만, 현재 연결된 다른 `userId`의 서버 계정에 **기록, 공개 댓글, 반응, 또는 다른 연결 기기 중 하나라도 `1개 이상` 존재**하는 상태 | **무확인 자동 병합·덮어쓰기 금지** · 서버에 기록이 없더라도 댓글·반응·타 기기 존재를 단정 없이 정확히 알리고 **㉠ `이 기기만 전환하기`(비병합 — 이전 서버 계정의 기록·댓글·반응과 다른 기기 연결을 그대로 보존)**, **㉡ `계정 합치고 연결하기`(병합 — 이전 계정의 기록·댓글·반응 이전 + 이전 계정 타 기기 연결 해제 + 되돌릴 수 없음 고지)**, **㉢ `취소`** 중 선택하게 함 | `취소` 시 변경 `0건` · `이 기기만 전환하기` 선택 시에도 **이전 서버 계정의 기록·댓글·반응과 다른 기기 연결은 삭제·해제 없이 그대로 보존** |
| **4순위 — ① 빈 새 기기**<br>(`empty_device`) | **로컬 활성 기록 `0건` AND 미전송 `outbox 0건`**이면서, 미등록 기기이거나 현재 등록된 계정의 서버 기록·공개 댓글·반응·타 활성 기기가 **모두 `0`임이 확인된 경우에만** 해당 | **비병합 전환 (`oldUserId` 미전달)** · 확인 시트에서 `타임라인 연결하기` 승인 시 계정 병합 없이 대상 계정에 새 `deviceId`만 등록하고 최신 타임라인을 `pull` | 동의 전·`취소` 시 새 `deviceId` 발급·세션 교체 없음(양쪽 변경 `0건`) |

### 3. 기기 연결 성공과 `#280` 수정 이력 복원 완료 시점의 분리

[`#280`](reinstall-history-recovery-2026-12-13.md)의 계정 전체 수정 이력 페이지 조회(`GET /api/logs/history/page`)는 **현재 기획 인수 완료 · 구현 전** 단계다. QR 연결과 기존 8자리 `기록 연결 코드` 연결 모두 **‘기기 연결 성립’과 ‘과거 수정 이력 전체 복원’을 하나의 트랜잭션으로 묶지 않고** 아래 3단계로 분리한다.

1. **연결 성공 직후 (`Paired · Current Timeline Ready`)**:
   - 온라인 상태에서 토큰/코드 검증, `user_devices` 등록(및 동의한 경우의 계정 병합), 최신 현재 기록(`sync/pull`) 수신이 끝나면 **즉시 연결 성공으로 확정**한다. 사용자는 기다림 없이 타임라인·달력 탐색과 새 기록 저장을 시작할 수 있다.
   - `#280` 구현 전 현행 단계에서는 최신 기록이 로컬에 동기화되고, 개별 작품의 과거 수정 이력은 작품 상세 진입 시 기존 단건 API(`GET /api/logs/{id}/history`)로 조회된다.
2. **백그라운드 수정 이력 복원 중 (`History Backfill In-Progress` — `#280` 구현 이후)**:
   - `#280` 구현 후에는 연결 성공 직후 백그라운드에서 커서 기반으로 과거 수정 이력을 로컬 DB에 채운다.
   - 이력 복원이 진행 중일 때 작품 상세를 열면 원격 단건 이력 또는 이미 받은 스냅샷을 우선 표시하고, 아직 로컬 전체 복원이 끝나지 않았음을 조용히 구분하되 **이력 복원 지연을 이유로 기기 연결을 실패로 돌리거나 재연결을 요구하지 않는다.**
3. **중단 후 재개 (`Interrupted & Resumed`)**:
   - 백그라운드 이력 복원 도중 오프라인 전환이나 앱 종료가 발생해도 **이미 성립된 기기 연결(`userId`/`deviceId`)과 로컬 현재 기록·`outbox`는 100% 유지**되며, 다음 온라인 복귀·앱 재실행 시 마지막 체크포인트 커서부터 중복 없이 이어받는다.

### 4. 한·영 확정 문구표 ([`DESIGN.md`](../../DESIGN.md#10-voice--tone) · [`#259` 상시 문구 규약](ux-copy-and-content-alignment-2026-12-06.md) 준수)

| 화면 위치 / 상태 | 한국어 확정 문구 (해요체) | 영어 확정 문구 (`sentence case`) |
| --- | --- | --- |
| `내 공간` QR 표시 진입 버튼 | `QR 코드로 다른 기기 연결` | `Connect another device with QR` |
| `내 공간` QR 스캔 진입 버튼 (모바일·태블릿) | `QR 코드 스캔으로 연결` | `Scan QR code to connect` |
| QR 표시 시트 제목 | `다른 기기에서 이 QR 코드를 스캔해 주세요` | `Scan this QR code on your other device` |
| QR 표시 시트 프라이버시 고지 | `내 다른 기기를 연결할 때만 사용해 주세요. 캡처하거나 다른 사람에게 공유하지 마세요.` | `Use this only to connect your own device. Don’t screenshot or share this code.` |
| QR 표시 중 불러오기 / 유효 시간 만료 | `연결용 QR 코드를 준비하고 있어요…` / `QR 코드 유효 시간이 지났어요. 새로 만들어 다시 스캔해 주세요.` (`새 QR 코드 만들기`) | `Preparing your connection QR code…` / `This QR code expired. Generate a new one and scan again.` (`Generate new QR code`) |
| 스캔 확인 — ① 빈 새 기기 (`로컬·대기열·서버 모두 0`) | `기존 타임라인을 이 기기에 연결할까요?` (`타임라인 연결하기` / `취소`) | `Connect your existing timeline to this device?` (`Connect timeline` / `Cancel`) |
| 스캔 확인 — ② 로컬·대기열은 `0`이나 이전 계정에 서버 데이터(기록·댓글·반응) 또는 다른 기기가 있는 경우 | `이 기기의 이전 계정에 남겨둔 데이터(기록·댓글·반응)나 연결된 다른 기기가 있어요. ‘이 기기만 전환하기’나 ‘취소’를 고르면 이전 계정과 다른 기기는 그대로 유지돼요. ‘계정 합치고 연결하기’를 고르면 이전 계정의 기록·댓글·반응이 연결할 타임라인으로 옮겨지고 이전 계정의 다른 기기 연결이 해제돼요. 합친 뒤에는 되돌릴 수 없어요.` (`이 기기만 전환하기` / `계정 합치고 연결하기` / `취소`) | `The previous account on this device has saved data (records, comments, or reactions) or other connected devices. Choose ‘Switch this device only’ or ‘Cancel’ to keep the previous account and its other devices untouched. Choose ‘Merge accounts and connect’ to move its records, comments, and reactions into the connected timeline and disconnect other devices on the previous account. This can’t be undone.` (`Switch this device only` / `Merge accounts and connect` / `Cancel`) |
| 스캔 확인 — ③ 이 기기에 로컬 기록·미전송 변경이 남은 경우 (현재 계정 서버 데이터 포함) | `이 기기에 보관된 기록·미전송 변경과 현재 계정의 기록·댓글·반응을 연결할 타임라인으로 모두 합칠까요? 이전 계정에 연결된 다른 기기는 연결이 해제되며, 합친 뒤에는 되돌릴 수 없어요. 취소하면 현재 데이터와 기기 연결은 그대로 유지돼요.` (`계정 합치고 연결하기` / `취소`) | `Merge the records and unsent changes on this device—along with any server records, comments, and reactions on the current account—into the connected timeline? Other devices on the previous account will be disconnected, and this can’t be undone. Choose ‘Cancel’ to keep your current data and device connections as is.` (`Merge accounts and connect` / `Cancel`) |
| 안내 — ④ 이미 같은 계정인 기기 | `이미 같은 타임라인에 연결된 기기예요. 변경 사항을 동기화할게요.` | `This device is already connected to this timeline. Syncing your changes.` |
| 보류 — 0순위 소유·범위 미확인 대기열 / 확인 중 상태 변경 | `이 기기의 변경 사항이나 이전 계정 상태를 아직 확인하지 못했어요. 현재 연결 상태를 먼저 확인한 뒤 다시 시도해 주세요.` / `확인하는 동안 기기의 기록이나 계정 상태가 바뀌었어요. 최신 내용을 다시 확인해 주세요.` | `Couldn’t verify local changes or the previous account on this device yet. Check your current connection status first, then try again.` / `Records or account status on this device changed while confirming. Please review the updated details.` |
| 오류 — 만료되었거나 이미 사용된 QR (코드 폴백 포함) | `이미 사용했거나 만료된 QR 코드예요. 기존 기기에서 새 QR 코드를 열거나 기록 연결 코드를 입력해 주세요.` | `This QR code was already used or expired. Open a fresh QR code on your other device or enter your record connection code.` |
| 오류 — 유효하지 않은 QR | `ottline 기기 연결용 QR 코드가 아니에요. 기존 기기의 내 공간에서 연 QR 코드인지 확인해 주세요.` | `This isn’t an ottline device connection QR code. Check that you opened it from My space on your other device.` |
| 오류 — 카메라 권한 거부 (폴백 행동 포함) | `카메라 권한이 꺼져 있어 스캔할 수 없어요. 기기 설정에서 허용하거나 기록 연결 코드를 직접 입력해 주세요.` (`기록 연결 코드 입력하기`) | `Camera access is turned off. Allow it in device settings or enter your record connection code instead.` (`Enter record connection code`) |
| 오류 — 오프라인 / 네트워크 실패 *(QR·코드 모두 온라인 필수)* | `기기를 연결하려면 인터넷 연결이 필요해요. 네트워크를 확인한 뒤 QR 스캔이나 기록 연결 코드로 다시 시도해 주세요.` | `An internet connection is required to connect devices. Check your connection, then try again with QR scan or your record connection code.` |
| 연결 완료 토스트 / `#280` 백그라운드 이력 복원 보조 안내 | `기기를 연결했어요. 타임라인을 불러오고 있어요.` *(상세 이력 복원 중일 때: `이전 수정 이력을 차례로 불러오고 있어요.`)* | `Device connected. Loading your timeline.` *(While history backfills: `Bringing back earlier edit history in the background.`)* |

---

## `#169` 연계 기기 연결 계측 정합성 요구사항 및 집계 예시

### 1. 현행 `main` (`89d2209`) 플랫폼별 수집 비대칭 실태
- **Web/PWA** (`apps/web/lib/auth.ts`): 최초 익명 계정 자동 생성(`method: "register"`)과 코드 연결(`method: "pair"`) 모두 `login_success`를 전송한다.
- **Android** (`OttlineRepository.kt`): `method: "pairing_code" | "device_recovery" | "twa_handoff"`로 `login_success`를 전송한다.
- **Apple 공통** ([`OttlineRepository.swift:430, 487`](../../apps/apple-core/Sources/OttlineCore/Data/OttlineRepository.swift)): 웹→앱 이어받기 두 경로 — 코드 기반 병합 가능 이어받기(`source: "native_handoff"`)와 로컬 기록·`outbox`가 모두 `0건`일 때만 허용되는 무코드 직접 세션 이전(`source: "native_handoff_direct"`) — 에서만 `login_success`를 전송하며, 8자리 코드 수동 연결(`pairWithCode`)과 Keychain 복구 시에는 미전송 상태다.
- **Windows** (`apps/windows-native`): 연결 관련 이벤트 전송이 없다. 또한 **전 플랫폼에 연결 시도(분모)·취소·실패 사유 이벤트가 없다.**

### 2. `#169` · `#165` 공통 계측 원칙
1. **하위 호환 및 자동 가입(`register`) 분리**: 기존 관리자 지표(`qualifiedActors`) 호환을 위해 `login_success`는 한 릴리스 이상 유지하되, **최초 자동 등록(`register`)은 기기 연결 시도·성공 집계에서 전량 제외**한다.
2. **시도 단위(`attemptId`)와 연결 흐름 단위(`flowId`) 이중 식별**:
   - 개별 수단 시도마다 불투명 UUID `attemptId`를 부여해 네트워크 재시도 중복을 제거하고, 사용자가 `내 공간 > 기기 연결` 한 번의 진입 안에서 수단을 전환(예: QR 실패 → 8자리 코드 입력)할 때는 같은 불투명 `flowId`로 묶어 **수단별 시도/실패율**과 **전체 기기 연결 성공 건수(1회)**를 동시에 정확히 산출한다.
   - **영구 `기록 연결 코드`·단기 QR 토큰·개인 기록 제목·계정/기기 원문 식별자는 계측 속성에 절대 담지 않는다.**
3. **표준 분류값**:
   - `method`: `code` · `qr` · `browser_handoff`(Apple `native_handoff` / `native_handoff_direct` 및 Android `twa_handoff` 구분용 `handoffMode: "code_pair" | "direct_empty"` 보조 속성 허용) · `vault_same_device`(같은 기기 재설치 복구 — 다중 기기 확장 분자에서 분리) · `vault_cloud_confirm`(클라우드 금고 새 기기 확인) *(외부 AI 읽기 승인은 `#226`으로 분리)*
   - `mergeMode`: `empty_device` · `switch_only_preserve_previous` · `merged_records` · `same_account_noop`
   - `outcome` / `failureReason`: `succeeded` · `cancelled`(`merge_cancelled` · `user_closed`) · `failed`(`invalid_code` · `qr_expired` · `qr_already_used` · `invalid_qr` · `camera_denied` · `offline_or_network` · `unverified_account_scope` · `rate_limited`)

### 3. 시나리오별 이벤트 귀속 및 `#169` 집계 판정 예시

| 실제 사용자 시나리오 | 발생하는 계측 이벤트 (불투명 ID 기준) | 수단별 퍼널 집계 (`qr` / `code` / `browser_handoff`) | 전체 기기 연결 성공 집계 (고유 연결 전환) |
| --- | --- | --- | --- |
| **1. 카메라 권한 거부 후 8자리 코드로 전환해 연결 성공** | 같은 `flowId=F1` 안에서<br>① `attemptId=A1`, `method="qr"`, `failed`(`camera_denied`)<br>② `attemptId=A2`, `method="code"`, `fallbackFrom="qr"`, `succeeded` | • **`qr`**: 시도 `1` · 실패 `1`(`camera_denied`) · 성공 `0`<br>• **`code`**: 시도 `1` · 성공 `1`(코드 폴백 구제 확인 가능) | **전체 기기 연결 시도 `1` · 최종 성공 `1`** (`flowId=F1` 및 등록된 `deviceId` 기준 중복 합산 없이 `1회`로 집계) |
| **2. 첫 수락 응답이 유실되어 같은 요청을 자동/수동 재전송해 성공** | 같은 `attemptId=A3`(`eventId`·`Idempotency-Key` 재사용)로 재전송 → 서버 멱등 응답 수신 | 해당 `method` **시도 `1` · 성공 `1` · 실패 `0`** (중복 요청은 `accepted:false` / 동일 `attemptId`로 중복 제거) | **시도 `1` · 성공 `1`** |
| **3. 기록 보유 기기에서 스캔 후 병합 확인 시트에서 `취소` 선택** | `attemptId=A4`, `method="qr"`, `cancelled`(`merge_cancelled`) — 로컬·서버 변경 `0건` | **`qr`**: 시도 `1` · **사용자 취소 `1`(`merge_cancelled`)** · 기술 오류 `0` · 성공 `0` | **시도 `1` · 취소 `1` · 성공 `0`** (기술 장애 실패율과 사용자 병합 거부를 분리 판독) |
| **4. Apple 웹→앱 이어받기 (`native_handoff` vs `native_handoff_direct`)** | • 코드 교환 경로: `method="browser_handoff"`, `handoffMode="code_pair"` (기존 `login_success` `source:"native_handoff"` 호환 유지)<br>• 빈 로컬 DB 직접 이전 경로: `method="browser_handoff"`, `handoffMode="direct_empty"` (기존 `source:"native_handoff_direct"` 호환 유지) | **`browser_handoff`**: 시도 `1` · 성공 `1` (`handoffMode`로 코드 경유 병합형과 무코드 빈 기기 직행형을 세부 구분하며 수동 `code`·`qr`와 섞지 않음) | **시도 `1` · 성공 `1`** |
| **5. 이미 같은 타임라인에 연결된 기기에서 QR 스캔** | `attemptId=A5`, `method="qr"`, `mergeMode="same_account_noop"` | **`qr`**: 동일 계정 재확인으로 분류(신규 기기 추가 분자 제외) | **신규 다중 기기 추가 `0`** |
| **6. 앱/웹 첫 실행 시 익명 계정 자동 발급 (`register`)** | 기존 `login_success`(`method:"register"`)만 하위 호환 유지 | 기기 연결 퍼널 **제외 (`0`)** | 기기 연결 시도·성공 **제외 (`0`)** |

---

## API·플랫폼 담당 선행 기술 검토 요청 항목

구현 카드 분리 전 아래 4가지를 API·모바일·데스크톱 담당과 확정한다:

1. **단기 만료 · 1회성 토큰 및 사전 상태 확인(`prepare`) + 확정 직전 재검증(`exchange`)**: 영구 `기록 연결 코드` 대신 짧은 TTL(예: 120~180초 검토)의 1회용 토큰 발급·취소·사전 확인·교환 API 설계. 스캔 직후 교환(병합)을 바로 실행하지 않고, 현재 기기 상태와 서버 보유 범위(기록·댓글·반응·연결 기기 수)를 위 **0~4순위**로 판별하며, 확인 시트 오픈 후 로컬/서버 상태가 달라진 경우 재판정하도록 설계(`AccountWriteLock` 및 rate limit 포함).
2. **앱 내 스캐너 전용 페이로드 vs OS 기본 카메라 스캔 경계**: URL 쿼리·브라우저 히스토리·리퍼러·서버 액세스 로그에 토큰이 남지 않도록 **앱 내 스캐너 전용 불투명 페이로드**(또는 토큰 미포함 안내 경로) 중 가장 안전한 형식 확정.
3. **동일 작품 병합 시 양쪽 수정 이력 보존([#358](https://github.com/chawon/ott/issues/358)) · 미전송 `outbox` 무손실 병합 · `#280` 비동기 복원 연동**: 먼저 [#358](https://github.com/chawon/ott/issues/358)에서 기존 코드 병합 포함 동일 작품 병합 시 양쪽 `watch_log_history` 누락 방지 계약을 검증·확정하고, 미등록 기기를 포함한 ③ 로컬·미전송 `outbox` 보유 기기의 ID 보존 병합 순서와 `#280` 백그라운드 이력 복원(`GET /api/logs/history/page`, 중단 후 커서 재개 포함) 연결 구조를 확인.
4. **`#169` 공통 계측 스키마 확정**: 위 `flowId`·`attemptId`·`method`(Apple `native_handoff` 2경로 포함)·`mergeMode`·`outcome`/`failureReason` 수집 및 관리자 집계에서 수단별 퍼널과 고유 기기 연결 성공 `1회`를 분리 조회하는 스키마 확정.

---

## 출시와 복구 · 출시 후 개선 판단

- **착수 순서**: 1단계 월간 달력(`#323`·`#324`·`#345`~`#347`) 정식판 검증 및 수정 이력 복원(`#280`) 진행과 맞춰 `#169` 계측·위 4대 기술 검토 확정 → **API 선배포·실계약 확인 → Web/PWA(QR 표시) + Android·iPhone/iPad(QR 표시·스캔) → macOS·Windows(QR 표시)** 순차 반영.
- **되돌림 조건**: 토큰 만료·병합 경계 이상이 발견되면 기존 `기록 연결 코드`·`복구 카드` 데이터에 영향 없이 QR 발급/스캔 진입점만 즉시 비활성화해 복구할 수 있다.
- **성공 지표 (출시 후 완료된 28일 KST, `#169` 확정 정의 기준, 운영자·QA 제외)**:
  - **수단별 연결 완료율과 폴백 구제율**: `method="qr"` 고유 시도(`attemptId`) 대비 성공·사용자 취소(`merge_cancelled`)·기술/권한 실패(`camera_denied`, `qr_expired` 등) 비율 및 QR 실패 후 같은 `flowId` 내 `code` 전환 성공 비율.
  - **고유 다중 기기 연결 전환**: 신규 기기 연결(`flowId` 기준 고유 성공, `vault_same_device` 및 `same_account_noop`·`register` 제외) 중 `qr` · `code` · `browser_handoff` · `vault_cloud_confirm` 비중과 첫 기록 달성 계정의 14일 내 2번째 기기 연결 추이 관찰.
