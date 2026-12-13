# 네이티브 앱(Android · iPhone/iPad · macOS · Windows) 재설치 및 기기 변경 시 무로그인 기록 자동 복구 안전망 변경안

> 2026-12-05 제품 오너 결정으로 **1안(같은 기기 재설치 = 무조작 자동 복구 / 클라우드 새 기기 = 1회 확인 후 새 기기 ID 발급)**을 확정했다. [기획 #234](https://github.com/chawon/ott/issues/234)
>
> 기획 검토 기준은 `main` [`9b3e12a`](https://github.com/chawon/ott/commit/9b3e12a)이다. [플랫폼 현황](../platforms.md) · [공통 API와 데이터 계약](../product-contracts.md#auth) · [기기 연결 복구 카드](../pairing-recovery-card.md) · [수정·삭제 정책](../../wiki/pages/features/delete-sync.md) · [디자인 기준](../../DESIGN.md)

---

## 1. 사용자 문제와 완료 조건

- **현재 동작과 사용자 문제**:
  - 과거 Web/PWA·TWA 기반에서는 앱을 지웠다 다시 깔아도 브라우저 로컬 저장소(`IndexedDB` · `localStorage`)에 자격 증명이 남아 이전 타임라인이 자동으로 이어졌다.
  - 반면 4대 네이티브 앱(`Android` · `iPhone/iPad` · `macOS` · `Windows`) 전환 이후에는 별도 회원가입 없이 바로 기록을 시작하는 제품 특성상, **`기록 연결 코드`(`복구 카드`)를 미리 보관하지 않은 사용자가 앱 삭제 후 재설치하거나 기기를 바꿨을 때 모든 기록이 사라졌다고 느끼는 유실·이탈 위험**이 생겼다.
  - 세 네이티브 저장소([Android](../../apps/android-native/app/src/main/java/app/ottline/data/OttlineRepository.kt), [Apple](../../apps/apple-core/Sources/OttlineCore/Data/OttlineRepository.swift), [Windows](../../apps/windows-native/src/Ottline.Core/Data/OttlineRepository.cs))는 로컬 기록을 outbox를 통해 서버에 보낸다. 재설치 뒤 서버에서 돌려받을 수 있는 범위는 실제 `sync/push`가 성공한 기록과 수정 이력이다. 계정을 등록하거나 온라인으로 앱을 연 적이 있어도 아직 전송되지 않은 편집은 서버에 없을 수 있다.
  - 현재 소스(`main` `9b3e12a`) 기준 OS별 공백은 다음과 같다:
    1. **Android ([`AndroidManifest.xml:30`](../../apps/android-native/app/src/main/AndroidManifest.xml#L30))**: `SharedPreferences("ottline.native_prefs")`만 사용하며 세부 규칙 없는 `android:allowBackup="true"`에만 의존한다. 백업이 완료되기 전 삭제하면 로컬 연결 정보가 사라질 수 있고, 새 폰으로 이전하면 구형 `deviceId`와 오래된 SQLite `outbox`도 함께 복원될 수 있다.
    2. **macOS ([`AppPreferences.swift:715-762`](../../apps/apple-core/Sources/OttlineCore/Data/Local/AppPreferences.swift#L715-L762))**: 과거 레거시 로그인 키체인 암호 팝업을 피하기 위해 `#if os(macOS)`에서 키체인 읽기를 비활성화해 두어, 샌드박스 컨테이너(`~/Library/Containers/app.ottline` 또는 앱 정리 도구) 삭제 후 재설치 시 자격 증명이 남지 않는다.
    3. **iPhone · iPad ([`AppPreferences.swift:746`](../../apps/apple-core/Sources/OttlineCore/Data/Local/AppPreferences.swift#L746))**: `kSecAttrAccessibleAfterFirstUnlockThisDeviceOnly` 키체인에 저장하므로 **같은 iPhone/iPad 재설치**에서 기존 키가 남아 있으면 읽을 수 있지만, `kSecAttrSynchronizable`을 쓰지 않아 **새 iPhone/iPad 기기 변경이나 Mac 첫 설치**에는 넘어가지 않는다.
    4. **Windows**. SQLite는 사용자별 로컬 앱 데이터에 있고 현재 패키지는 `runFullTrust`로 실행된다. Store 설치본 제거 후 해당 위치와 자격 증명이 남는지는 실제 MSIX에서 확인한다. [DB 경로](../../apps/windows-native/src/Ottline.Core/Local/OttlineDatabase.cs#L22-L26) · [매니페스트](../../apps/windows-native/packaging/AppxManifest.template.xml#L34-L37)

- **변경 후 기대 동작 (확정 1안 · 무로그인 유지)**:
  1. **같은 기기에서 삭제 후 재설치 (`Android · iPhone · iPad · macOS · Windows` 공통)**:
     - 동일 기기·OS 사용자에게 귀속된 복구 정보가 남아 있고 그 귀속을 확인할 수 있으면 `device_local`에서 기존 `(userId, deviceId)`를 읽어, 기존 PWA 경험과 똑같이 **질문이나 코드 입력 없이 무조작으로 이전 타임라인을 자동 복원**하고 서버 전체 기록(`since = null`)을 받아 온다.
  2. **클라우드 금고로 넘어온 새 기기 / 다른 기기 첫 설치 (`iCloud 키체인` · `Android Block Store 클라우드 백업`)**:
     - 클라우드 백업 금고(`account_cloud`)에는 `deviceId`를 절대 넣지 않고 `(userId, pairingCode)`만 보관한다.
     - 새 기기이거나 같은 기기인지 확인할 수 없고 계정용 복구 정보가 감지되면 **1회 확인 안내(*“이전에 남긴 타임라인을 찾았어요”* — `이전 기록 이어보기` / `새로 시작하기`)**를 표시한다.
     - 사용자가 `이전 기록 이어보기`를 눌렀을 때만 `POST /api/auth/pair`(`code = pairingCode`)를 호출해 **새 기기 전용 `deviceId`를 발급**받아 연결한다. `새로 시작하기`를 고르면 클라우드 금고는 보존한 채 현재 기기만 빈 타임라인으로 시작한다.
  3. **OS 생태계 간 전환(`Android ↔ iPhone`, 새 Windows PC) 보완**:
     - Google·Apple·Windows 간에는 OS 기본 금고가 공유되지 않으므로, 연결된 기기가 1대뿐인 사용자에게만 비침습적 1회 `복구 카드` 보관 안내를 유지한다(매 기록 저장마다 반복 노출 금지).

- **확인 시나리오와 기대 결과**:
  - ① **기존 설치판 업데이트 백필**: 이미 기록이 있는 구버전 설치판을 새 버전으로 업데이트한 직후 앱을 1회 실행하면(웹 이어받기 `?native_handoff=1`로 연결되어 로컬 `pairingCode`가 비어 있던 기기 포함), 사용자 조작 없이 OS 금고(`device_local` 및 지원 OS의 `account_cloud`)에 자격 증명이 백필된다.
  - ② **같은 기기 삭제 후 재설치 (온라인 및 오프라인)**: 각 OS에서 기존 설치판의 백필을 완료하고 앱을 제거한 뒤 같은 기기에서 기기 귀속까지 확인되면 질문 없이 기존 `(userId, deviceId)`가 복원되고 `since = null` 전체 동기화로 기존 기록과 수정 이력이 모두 돌아온다. 재설치 직후 오프라인 상태에서 새 기록을 남기더라도 익명 새 계정을 만들지 않고 기존 계정의 `outbox`에 쌓았다가 온라인 복귀 시 `push → 전체 pull`로 병합한다.
  - ③ **클라우드 연동 새 기기 첫 실행 (`이어보기` vs `새로 시작하기`)**: 같은 Apple 계정(새 iPhone·iPad·Mac) 또는 Android 클라우드 백업 복원 새 기기에서 첫 실행 시 1회 확인 시트가 뜨고, `이전 기록 이어보기` 선택 시 `POST /api/auth/pair`로 기존 기기와 다른 새 `deviceId`가 등록된다. `새로 시작하기` 선택 시 기존 기기의 클라우드 키를 지우지 않고 현 기기만 깨끗하게 시작한다.
  - ④ **`이 기기 초기화` vs `서버 데이터 전체 삭제` 경계**: `내 공간`에서 `이 기기 초기화`를 실행하면 현재 기기의 로컬 DB와 `device_local`만 비워지고 재실행 시 자동 복원되지 않으며, 서버 기록과 클라우드 금고(`account_cloud`)는 보존된다. 반대로 `서버 데이터 전체 삭제`는 `DELETE /api/auth/account`가 `2xx`로 성공한 뒤에만 로컬 DB·`device_local`·`account_cloud`를 모두 삭제한다(오프라인/오류 시 모두 보존).
  - ⑤ **해제된 기기(`401`) 안전 폴백**: 앱을 지워 둔 사이 다른 기기에서 해당 기기 연결을 해제해 복원된 `deviceId`가 `401`을 받으면, 무음 초기화나 무한 오류 대신 보관된 `pairingCode`로 1회 재연결 확인 시트를 띄운다. 연결 코드가 거절돼도 서버 삭제로 단정하지 않고 다른 기기의 금고와 로컬 미전송 편집을 보존한다.

- **근거 · 대상 사용자 · 성공 지표 정의 (현재 `미측정`)**:
  - **근거 출처**: [플랫폼 현황](../platforms.md), [Android 전환 및 TWA 복구](../android-native-v2-transition.md), [Windows 전환 및 PWA 복구](../windows-native-v2-transition.md), [기기 연결 복구 카드](../pairing-recovery-card.md)
  - **대상 사용자**: 별도 회원가입 없이 4대 네이티브 앱에서 1건 이상 온라인 동기화된 기록을 남긴 뒤 앱을 재설치하거나 기기를 변경하는 사용자
  - **확인 구간**: 각 플랫폼 스토어 공개 후 완료 28일(KST, 운영자·QA 기기 제외)
  - **성공 및 안전 지표 분자·분모 (현재 `미측정`)**:
    1. **네이티브 재설치·기변 복구 도달**: 기간 내 금고 복구(`same_device_silent` 또는 `cloud_pair_confirmed`)가 실행된 클라이언트 중 첫 전체 `sync/pull` 완료 후 활성 기록 1건 이상을 복원한 비율(목표 비정상 유실·무한 `401` 루프 `0건`)
    2. **수동 코드 분실 문의 추이**: 기간 내 문의함(`feedback`) 접수 건(분모) 중 앱 재설치·기기 변경 후 기록 유실/코드 분실 관련 문의 건수(분자)

- **담당 및 카드 구조**:
  - **기획 담당**: 제품 기획 담당 ([#234](https://github.com/chawon/ott/issues/234))
  - **관리 본부**는 [#234](https://github.com/chawon/ott/issues/234)의 하위 이슈에서 우선순위, 기존 출시 순서와 실기기 검증 결과를 관리한다.
  - **실행 담당**은 Android, Apple 공통(iPhone·iPad·macOS), Windows다. 서버 API는 기존 계약을 사용한다.

---

## 2. 공통 목표와 플랫폼 차이

- **[기능 기준표](../feature-matrix.md) 연계 및 공통 유지 원칙**:
  - **3. 계정·기기 연결 & 4. 동기화·오프라인**: 어떤 OS에서 복구되더라도 기존 `userId`·작품/판본 ID·수정 이력(`watch_log_history`)을 그대로 보존하며, 복구 직후 빈 로컬 DB 상태에서는 반드시 전체 동기화(`since = null`)를 수행해 과거 기록 누락을 막는다. 전체 수정 이력의 페이지 이어받기·상세 우선 조회·완료 지점 분리·세션 전환 차단 계약은 보완 변경안 [재설치·기기 변경 후 기록 수정 이력 복원 (#280)](reinstall-history-recovery-2026-12-13.md)을 따른다.
  - **8. 삭제·초기화**: 사용자용 개별 기록 삭제를 두지 않는 원칙과 함께, **`이 기기 초기화`(현재 기기만 정리·서버 및 타 기기 보존)**와 **`서버 데이터 전체 삭제`(서버 `2xx` 확인 후 로컬·클라우드 금고 일괄 파기)**를 금고 계층에서도 엄격히 구분한다.
  - **단일 기기 사용자 1회 안내 원칙 (`.omd/preferences.md`)**: OS 생태계를 가로지르는 기기 변경(`Android ↔ iPhone`, 새 Windows PC)에 대비한 `복구 카드` 보관 안내는 **연결된 기기가 1대뿐인 사용자에게만 1회** 조용히 제공하고, 기록을 저장할 때마다 반복해서 띄우지 않는다.
  - **복구 범위 안내**. 서버에 전송된 기록은 전체 동기화로 복원할 수 있다. 성공한 `sync/push` 이후에 기기에서만 작성·수정한 내용까지 복구된다고 안내하지 않는다.

- **플랫폼별 금고 수단과 허용된 차이**:

| 대상 | 같은 기기 재설치 (`device_local` · 무조작 자동 복원) | 같은 생태계 새 기기 (`account_cloud` · 1회 확인 후 `pair`) | 타 생태계 / 새 PC 전환 보완 |
| --- | --- | --- | --- |
| **Android** | 재설치 후에도 같은 기기에 귀속됨을 확인할 수 있는 저장 방식에서만 기존 세션을 복원 | Block Store의 기기 간 직접 이전 또는 종단간 암호화를 확인한 클라우드 백업에는 계정 복구 정보만 싣고, 1회 확인 후 새 기기로 연결 | Play 서비스·금고 사용 불가 시 `복구 카드` / `기록 연결 코드` |
| **iPhone · iPad · macOS** | Data Protection Keychain의 `ThisDeviceOnly` 비동기화 항목이 남아 있으면 복원 | 동기화 가능한 접근성 클래스의 iCloud Keychain 항목(`deviceId` 제외). 같은 계정·공통 서명 접근 그룹의 iPhone·iPad·Mac에서 확인 | `복구 카드` / Safari·Chrome 이어받기 |
| **Windows** | 같은 PC·같은 Windows 사용자의 자격 증명 관리자(`CRED_TYPE_GENERIC`, `CRED_PERSIST_LOCAL_MACHINE`)에서 복원 | 새 PC와 다른 Windows 사용자는 복구 카드 또는 브라우저 이어받기로 연결 | 브라우저/PWA `ottline://` 이어받기 · `복구 카드` |
| **Web / PWA** | 기존 브라우저 `IndexedDB`(`Dexie`) · `localStorage` 유지 (브라우저 사이트 데이터 직접 삭제 시 제외) | 브라우저 프로필 동기화 비의존 (`기록 연결 코드` / `복구 카드` 사용) | `복구 카드` / 네이티브 이어받기 |

---

## 3. 공통 계약

### 3-1. 서버 API 변경 없음 (기존 엔드포인트 재사용)

서버 스키마나 API 추가 배포 없이 현재 운영 중인 계약을 그대로 재사용한다.

1. **`GET /api/auth/profile` ([`AuthController.java:57-65`](../../apps/api/src/main/java/com/watchlog/api/web/AuthController.java#L57-L65), [`UserProfileDto.java:8-14`](../../apps/api/src/main/java/com/watchlog/api/dto/UserProfileDto.java#L8-L14))**:
   - 유효한 `X-User-Id` + `X-Device-Id` 헤더로 호출하면 이미 `{ userId, nickname, personaKey, profileUpdatedAt, pairingCode }`를 반환한다.
   - 따라서 과거 웹 이어받기(`?native_handoff=1` 또는 `ottline://`)로 연결되어 로컬 저장소에 `(userId, deviceId)`만 있고 `pairingCode`가 비어 있던 기기도, 앱 업데이트 후 첫 프로필 조회/동기화 때 `pairingCode`를 받아 로컬 및 `account_cloud` 금고에 백필할 수 있다.
2. **`POST /api/auth/pair` ([`AuthController.java:35-42`](../../apps/api/src/main/java/com/watchlog/api/web/AuthController.java#L35-L42))**:
   - 사용자가 이전 계정 연결을 확인하면 `{ code: pairingCode }`만 보내 새 `deviceId`를 발급받고, 응답 `userId`가 선택한 계정과 일치하는지 확인한다. 자동 복구에서는 `oldUserId`를 생략해 기존 계정끼리 병합하지 않는다. 미전송 편집은 소유 계정이 확인된 뒤 그 계정에만 전송한다. [현재 페어링 동작](../../apps/api/src/main/java/com/watchlog/api/service/AuthService.java#L106-L121)
3. **`DELETE /api/auth/account` ([`AuthController.java:99-107`](../../apps/api/src/main/java/com/watchlog/api/web/AuthController.java#L99-L107))**:
   - `2xx` 응답 확인 후에만 로컬 DB와 `device_local`·`account_cloud` 금고를 모두 삭제한다.

### 3-2. 2단 금고 페이로드 분리 (`device_local` vs `account_cloud`)

같은 기기 재설치와 새 기기 클라우드 복원을 혼동하지 않고 **물리적으로 다른 두 기기가 같은 `deviceId`를 공유하는 사고를 원천 차단**하기 위해 두 금고 키를 분리한다.

| 금고 구분 | 저장 키 / 식별자 | JSON 필드 (`schemaVersion: 1`) | 백업·동기화 속성 | 복구 시 동작 |
| --- | --- | --- | --- | --- |
| **`device_local`** (이 기기 전용) | Android: 기기 귀속을 검증할 수 있는 로컬 저장소<br>Apple: service `app.ottline.auth`, account `vault.device_local`<br>Windows: Generic Credential `ottline:vault.device_local` | `{ "schemaVersion": 1, "userId": "<UUID>", "deviceId": "<UUID>", "pairingCode": "<8자\|null>", "updatedAt": "<ISO-8601>" }` | 클라우드 백업과 기기 간 직접 이전에서 모두 제외. Apple `ThisDeviceOnly`, Windows `CRED_PERSIST_LOCAL_MACHINE` | **무조작 자동 복원**: 같은 기기·사용자임을 확인한 뒤 `(userId, deviceId)` 복원 + 빈 DB 전체 `pull` |
| **`account_cloud`** (새 기기 복구용) | Android: `ottline.vault.account_cloud`<br>Apple: service `app.ottline.auth.cloud`, account `vault.account_cloud` | `{ "schemaVersion": 1, "userId": "<UUID>", "pairingCode": "<8자>", "updatedAt": "<ISO-8601>" }` (**`deviceId` 포함 금지**) | Android는 `isEndToEndEncryptionAvailable()` 확인 후 클라우드 백업, Apple은 `kSecAttrSynchronizable = true` | **1회 확인 후 연결**: 사용자 확인 시 `POST /api/auth/pair`로 **새 `deviceId` 발급** 후 `device_local` 생성 |

### 3-3. 상태 전이 및 5대 데이터 안전 불변식

1. **불변식 1 — 기존 설치판 업데이트 즉시 백필 (`backfillVaultIfNeeded`)**:
   - 새 버전 첫 실행 및 계정 등록(`register`)·코드 연결(`pair`)·브라우저 이어받기 직후, 로컬에 유효한 `(userId, deviceId)`가 있으면 즉시 `device_local`을 기록한다.
   - `pairingCode`도 함께 있으면 본인이 선택한 계정의 `account_cloud`를 백필하고, 로컬 `pairingCode`가 비어 있으면 온라인 상태에서 `GET /api/auth/profile`로 읽어와 로컬 설정·`device_local`·`account_cloud`를 채운다.
   - iPhone·iPad는 기존 `AppPreferences` 키체인 항목(`user_id`, `device_id`, `pairing_code`)이 이미 있으면 무손실로 읽어들여 새 2단 키 구조로 승격하되, 동일 배포 주기 동안 하위 호환 읽기를 유지한다.
2. **불변식 2 — 콜드 스타트 판정 우선순위**:
   - **1단계 (기존 활성 설치)**: 같은 기기의 기존 설치가 업데이트된 것으로 확인되면 일반 실행 경로를 따르고 백필 누락만 점검한다.
   - **2단계 (같은 기기 재설치)**: 앱 로컬 설정이 비어 있고 로컬 억제 플래그(`localResetSuppressed`)가 없으며 **`device_local`이 현재 기기·사용자에 귀속됨을 확인**하면, 온보딩이나 확인 팝업 없이 `(userId, deviceId, pairingCode)`를 복원한다.
   - **3단계 (클라우드 새 기기 첫 실행)**: 검증된 기기 전용 세션이 없고 **계정 복구 정보(`pairingCode`)가 존재**하며 로컬 초기화 억제가 없고 현 설치에서 아직 안내를 닫지(`dismissedCloudUserId != account_cloud.userId`) 않았으면, **1회 복구 확인 시트**를 표시한다.
     - **`이전 기록 이어보기` 선택**: `POST /api/auth/pair`(`code = pairingCode`) 성공 시 발급된 새 `(userId, deviceId, pairingCode)`를 로컬 설정과 `device_local`에 저장하고 전체 `sync/pull`(`since = null`)을 실행한다(네트워크 오류 시 시트를 닫지 않고 재시도 안내 노출).
     - **`새로 시작하기` 선택**. `dismissedCloudUserId`를 이 설치에 남겨 같은 계정을 반복 제안하지 않는다. 새 타임라인의 `register`·백필이 이전 계정의 클라우드 키를 덮어쓰거나 삭제하지 않게 계정별로 쓰기 범위를 확인한다. 사용자는 `내 공간`에서 나중에 직접 연결할 수 있다.
3. **불변식 3 — 빈 로컬 DB 복원 시 전체 동기화 강제 및 오프라인 보호**:
   - 재설치 직후 로컬 SQLite `logs` 테이블이 비어 있는 상태에서 `device_local`을 복원할 때는 반드시 동기화 커서를 `lastSyncSince = null`로 초기화하고 `pendingFullPull = true` 플래그를 세운다(유효한 `serverTime`으로 전체 `pull`을 로컬에 커밋하기 전까지 증분 커서로 건너뛰지 않는다).
   - 재설치 직후 **오프라인** 상태에서 앱을 열더라도 기기 귀속이 확인된 `device_local`의 `(userId, deviceId)`를 복원한다. 덕분에 오프라인 상태에서 바로 새 기록을 남겨도 별도 고아 계정이 생기지 않고 기존 계정의 `outbox`에 적재되며, 온라인 복귀 시 `outbox push → 전체 pull(since = null)` 순서로 합쳐진다.
4. **불변식 4 — 연결 해제된 기기(`401`) 및 삭제된 계정 방어**:
   - `device_local` 무조작 복원 후 첫 API 호출(`/api/sync/pull` 등)이 `401 Unauthorized`를 반환하면(앱이 삭제된 동안 다른 기기에서 해당 기기를 연결 해제했거나 계정을 삭제한 경우):
     - 해제된 세션의 전송을 멈추고, 복구 카드 또는 계정 금고로 사용자가 명시적으로 재연결할 수 있게 한다. 기존 `deviceId`는 재사용하지 않는다. 미전송 편집은 보존하고 원래 계정으로 재연결됐을 때만 전송한다.
     - `pair`의 `400`·`404`는 연결 코드로 계정을 확인할 수 없다는 뜻이다. 서버 계정 삭제로 간주해 공유 금고나 outbox를 지우지 않는다. 현재 기기의 자동 재시도를 멈추고 수동 연결을 안내한다.
5. **불변식 5 — `이 기기 초기화`와 `서버 데이터 전체 삭제` 분리**:
   - **`이 기기 초기화`**: 로컬 SQLite·설정과 **`device_local`만 삭제**하고 로컬 설정에 억제 플래그를 남긴다. **`account_cloud`(iCloud 키체인 / Android Block Store 클라우드 키)는 절대 삭제하지 않는다.** 따라서 같은 Apple/Google 계정을 쓰는 다른 기기나 향후 기변 복구 키가 훼손되지 않으며, 현 기기에서도 앱을 다시 켰을 때 방금 초기화한 기록이 멋대로 되살아나지 않는다.
   - **`서버 데이터 전체 삭제`**: `DELETE /api/auth/account`가 **`2xx`를 반환한 뒤에만** 삭제가 확인된 계정의 로컬 SQLite·설정·`device_local`·`account_cloud`를 정리한다. 오프라인이거나 `4xx`/`5xx` 실패 시에는 로컬 데이터와 금고를 그대로 보존하고 오류·재시도를 표시한다.

### 3-4. 클라우드 새 기기 1회 확인 시트 문구 ([DESIGN.md](../../DESIGN.md) 해요체 · sentence case)

같은 기기 재설치는 무조작 자동 복구이므로 별도 문구를 띄우지 않는다. 클라우드 금고(`account_cloud`)만 감지된 새 기기 첫 실행(또는 `401` 재연결 전환)에서만 아래 문구를 사용한다.

| 요소 | 한국어 (`ko`) | 영어 (`en`) | 시각·동작 기준 |
| --- | --- | --- | --- |
| **제목** | `이전에 남긴 타임라인을 찾았어요` | `Found your previous timeline` | Pretendard 굵게, 과장된 경고 아이콘 없이 차분한 카드/시트 배치 |
| **본문** | `이 계정에 보관된 연결 정보로 예전에 기록한 영화·시리즈·책을 이 기기에서 바로 이어서 볼 수 있어요.` | `Continue with the movies, series, and books you recorded earlier on this device.` | `페어링`·`클라우드 키체인` 같은 내부 구현 용어 노출 지양 |
| **주 버튼 (확인)** | `이전 기록 이어보기` | `Continue my timeline` | 브랜드 오렌지 `#FF9933` (`brandOrange` / `AccentOrangeBrush`) + 짙은 글자, 최소 높이 `48dp`/`48pt` |
| **보조 버튼 (거절)** | `새로 시작하기` | `Start fresh on this device` | 중립 테두리/텍스트 버튼, 선택 시 클라우드 금고는 유지하고 현 기기만 빈 상태로 시작 |
| **오프라인/실패 안내** | `지금은 서버에 연결할 수 없어요. 네트워크를 확인한 뒤 다시 눌러 주세요.` | `Can’t reach the server right now. Check your connection and try again.` | 시트를 닫거나 로컬 억제 처리하지 않고 재시도 가능 상태 유지 |

### 3-5. 검토한 대안과 결정 근거

- **대안 A (채택 — 1안: 같은 기기 무조작 자동 복구 + 새 기기 1회 확인) vs 대안 B (같은 기기 재설치에서도 매번 복구 여부 질문)**:
  - 기존 PWA 사용자에게 같은 기기 재설치는 원래 아무 질문 없이 이어지던 경험이므로, 같은 기기에서는 `device_local`로 무조작 복원해 마찰을 없애고, 새 기기 또는 기기 귀속이 불확실한 복구에서는 1회 질문을 띄우는 1안이 안전성과 사용성을 모두 만족한다.
- **OS 기본 금고 활용 vs 필수 이메일·소셜 로그인 도입**:
  - ottline의 핵심 진입 장점은 가입 절차 없이 첫 작품을 바로 기록하는 것이다. OS가 기본 제공하는 암호화 금고(Block Store · Data Protection/iCloud Keychain · Windows Credential Manager)를 쓰면 로그인 벽을 만들지 않고도 재설치·기변 유실의 대다수를 막을 수 있다.
- **Windows 자격 증명 관리자(`CredWriteW`) vs MSIX `unvirtualizedResources` 제한된 기능(Restricted Capability)**:
  - Store에 배포 중인 `runFullTrust` 범위에서 Win32 자격 증명 관리자를 사용한다. `CRED_PERSIST_LOCAL_MACHINE`은 같은 PC의 같은 사용자 세션에 적용된다. 패키지 제거 후 재설치, 다른 사용자와 새 PC에서의 분리는 서명된 MSIX에서 검증한다. [Microsoft 자격 증명 지속 범위](https://learn.microsoft.com/windows/win32/api/wincred/ns-wincred-credentialw)
- **Android 기기 간 이전과 클라우드 백업**
  - Block Store는 `shouldBackupToCloud = false`여도 Google 계정과 함께 기기 간 직접 이전(D2D)될 수 있다. Block Store 항목의 존재만으로 같은 단말이라고 판정하지 않으며, 이전 가능한 항목에는 `deviceId`를 저장하지 않는다. 두 단말의 구분이 입증되기 전에는 확인 후 `pair` 또는 복구 카드를 사용한다. 클라우드의 종단간 암호화가 제공되지 않으면 클라우드 저장을 건너뛴다. [Google BlockstoreClient](https://developers.google.com/android/reference/com/google/android/gms/auth/blockstore/BlockstoreClient)
  - Android의 구·신 백업 규칙은 클라우드와 기기 간 전송 양쪽에서 실제 Room DB `ottline_v2.db`와 보조 파일, `ottline.native_prefs.xml` 등 세션·outbox 데이터를 제외한다. 구버전 백업에서 돌아온 ID·커서·대기열만으로 세션을 활성화하거나 다른 계정으로 전송하지 않는다. [Room DB 이름](../../apps/android-native/app/src/main/java/app/ottline/data/local/OttlineDatabase.kt#L496-L500)

---

## 4. 플랫폼별 반영

| 대상 | 변경과 소스 경로 | 검증 조건 | 상태와 근거 |
| --- | --- | --- | --- |
| **API** | 서버 코드 변경 없음. 기존 [`AuthController.java`](../../apps/api/src/main/java/com/watchlog/api/web/AuthController.java)의 `GET /api/auth/profile`([`UserProfileDto.pairingCode`](../../apps/api/src/main/java/com/watchlog/api/dto/UserProfileDto.java#L13)), `POST /api/auth/pair`, `DELETE /api/auth/account` 계약 그대로 사용 | 활성 기기 `GET /api/auth/profile`의 `pairingCode` 반환 및 해제 기기 `401` 응답 유지 확인 | **변경 불필요 확인** (`main` `9b3e12a`) |
| **Android** | Play 서비스의 Block Store는 계정용 복구 정보에 사용하고, 기존 `deviceId` 재사용은 같은 기기임을 확인한 경우로 한정한다. [저장소](../../apps/android-native/app/src/main/java/app/ottline/data/OttlineRepository.kt)의 업데이트 백필·빈 DB 전체 pull·초기화 분기 및 [매니페스트](../../apps/android-native/app/src/main/AndroidManifest.xml)의 클라우드·D2D 백업 제외 규칙을 반영한다. | 서명 설치판 업데이트·제거·재설치, 두 실기기의 직접 이전과 클라우드 복원, 백업 꺼짐·Play 서비스 미지원, 초기화·삭제를 구분해 확인한다. 새 단말에는 원래 `deviceId`가 없어야 한다. | Android 담당 · [#234 실행 카드](https://github.com/chawon/ott/issues/234) |
| **iPhone** | [`AppPreferences.swift`](../../apps/apple-core/Sources/OttlineCore/Data/Local/AppPreferences.swift)에 Data Protection Keychain(`kSecUseDataProtectionKeychain: true`, 번들 기본 그룹 `$(AppIdentifierPrefix)app.ottline`) 기반 `device_local`(`ThisDeviceOnly`) + `account_cloud`(`kSecAttrSynchronizable: true`) 2단 금고 구현 및 기존 키체인 항목 승격 마이그레이션, [`OttlineRepository.swift`](../../apps/apple-core/Sources/OttlineCore/Data/OttlineRepository.swift) 백필·빈 DB 전체 pull·초기화/삭제 분기, [`OttlineApp.entitlements`](../../apps/ios-native/Sources/OttlineApp/OttlineApp.entitlements) 점검, 새 기기 1회 확인 시트(한·영) 추가 | `OttlineCore` XCTest(서명 없는 테스트 러너 폴백 포함) + 실기기 삭제/재설치 무조작 복구 및 iCloud 키체인 경유 타 Apple 기기 1회 확인 연결 검증 | **기획 확정** ([#234](https://github.com/chawon/ott/issues/234), 플랫폼별 하위 이슈에서 추적) |
| **iPad** | iPhone·`apple-core`와 동일 소스 공유. `compact`·`regular` 크기 등급 및 가로/세로 전환에서도 새 기기 1회 확인 시트 레이아웃·키보드 포커스 유지 | iPad 시뮬레이터/실기기 재설치 자동 복구 및 iPhone↔iPad iCloud 키체인 1회 확인 연결(`deviceId` 분리) 확인 | **기획 확정** ([#234](https://github.com/chawon/ott/issues/234), 플랫폼별 하위 이슈에서 추적) |
| **macOS** | [`AppPreferences.swift`](../../apps/apple-core/Sources/OttlineCore/Data/Local/AppPreferences.swift)에서 `#if os(macOS)` 키체인 비활성화 가드를 제거하고 Data Protection Keychain(`kSecUseDataProtectionKeychain: true`) 활성화, [`OttlineMacApp.entitlements`](../../apps/macos-native/Sources/OttlineMacApp/OttlineMacApp.entitlements) 서명 프로파일 확인, 새 Mac 1회 확인 시트(한·영) 공유 | `verify-macos-project.sh`·XCTest + 서명 빌드에서 ① 일반 실행에서 기존 로그인 키체인 암호 팝업 `0회`, ② 컨테이너 초기화 후 재실행 무조작 복구, ③ iPhone 기록 있는 Apple 계정 Mac 첫 실행 시 1회 확인 연결 검증 | **기획 확정** ([#234](https://github.com/chawon/ott/issues/234), 플랫폼별 하위 이슈에서 추적) |
| **Windows** | `Ottline.Core`에 `Advapi32.dll` P/Invoke(`CredWriteW`·`CredReadW`·`CredDeleteW`, `CRED_TYPE_GENERIC`, `CRED_PERSIST_LOCAL_MACHINE`, 타깃 `ottline:vault.device_local`) 래퍼 추가([`AppxManifest.template.xml`](../../apps/windows-native/packaging/AppxManifest.template.xml) 권한 추가 없음), [`OttlineRepository.cs`](../../apps/windows-native/src/Ottline.Core/Data/OttlineRepository.cs) 업데이트 백필·재설치 무조작 복원·빈 DB `since = null` 전체 pull·`401` 재연결·초기화/계정삭제 정리 반영 | `dotnet test` + MSIX 패키지 설치 → 기록 동기화 → 앱 제거(`Remove-AppxPackage`) → 재설치 실행 시 무조작 전체 기록 복구 및 `이 기기 초기화` 시 Credential 삭제 확인 | **기획 확정** ([#234](https://github.com/chawon/ott/issues/234), 플랫폼별 하위 이슈에서 추적) |
| **Web/PWA** | 코드 변경 없음. 브라우저 `IndexedDB`·`localStorage` 기존 유지 및 단일 기기 `복구 카드` 안내·네이티브 핸드오프(`?native_handoff=1`) 현행 유지 | 영향 없음 | **해당 없음** |
| **확장 프로그램 (Chrome·Edge·Whale)** | 자체 계정·기록 저장소 없음 (웹/데스크톱 빠른 기록 전달 전용) | 영향 없음 | **해당 없음** |
| **토스 인앱** | 토스 앱 웹뷰/별도 번들 환경으로 네이티브 OS 재설치 금고 대상 아님 | 영향 없음 | **해당 없음** |
| **ChatGPT 앱 (미운영·읽기 전용 범위 확인)** | OAuth 읽기 전용 외부 채널로 로컬 재설치 자격 증명 금고 대상 아님 | 영향 없음 | **해당 없음** |

---

## 5. 출시와 복구

- **선행 변경과 적용 순서**:
  - 기존 `profile`·`pair`·`sync/pull` 계약을 사용하므로 서버 선배포가 필요 없다. Android는 연말 결산 [#199](https://github.com/chawon/ott/issues/199), Apple은 연말 결산 후보 [#200](https://github.com/chawon/ott/issues/200), Windows는 Store 동기화 인수 [#161](https://github.com/chawon/ott/issues/161)의 후속 업데이트로 배정한다. 각 담당이 실기기 검증을 통과하면 플랫폼별로 독립 출시한다.
  - 단, 기존 사용자가 앱을 삭제하기 **전에** 최소 한 번은 새 버전으로 업데이트해 실행해야 금고 백필이 완료되므로, 각 플랫폼 다음 정기 스토어 업데이트에 조기 포함할수록 보호 모수가 빠르게 넓어진다.
- **기존 데이터 보존 및 하위 호환**:
  - 업데이트 시 기존 로컬 SQLite 기록·`outbox`·`deviceId`·`pairingCode`는 그대로 유지하며 금고에만 사본을 추가 기록한다.
  - 서명 엔타이틀먼트가 없는 로컬 개발/CI 테스트 러너(`swift test` 등)나 Google Play Services가 비활성화된 Android 기기에서 금고 API가 오류를 반환하더라도 앱 크래시나 기록 차단 없이 기존 로컬 저장소(`SharedPreferences` / `UserDefaults` / SQLite)만으로 정상 동작하도록 예외를 격리한다.
- **되돌리는 조건과 방법**:
  - 특정 OS에서 금고 읽기 직후 비정상 `401` 반복이나 초기화 후 의도치 않은 재복원이 발견되면, 해당 플랫폼 핫픽스에서 콜드 스타트 자동 복원 읽기 게이트만 비활성화(백필 쓰기는 유지 가능)해 즉시 이전 동작으로 되돌릴 수 있으며 서버 기록에는 영향이 없다.

---

## 6. 출시 후 개선 판단

- **확인 구간 및 집계 기준**:
  - 각 스토어 공개일로부터 완료 28일(KST) 동안 운영자·QA 테스트 기기를 제외하고 확인한다. 개인 식별자나 `기록 연결 코드` 원문은 로그·분석 이벤트에 절대 남기지 않는다.
- **유지 · 추가 개선 · 되돌림 판단 기준**:
  - **유지**: 같은 기기 재설치 무조작 복구와 새 기기 1회 확인 연결이 오류 없이 동작하고, `이 기기 초기화`·`서버 데이터 전체 삭제` 경계 회귀가 `0건`일 때 기본 안전망으로 유지한다.
  - **추가 개선 검토**: OS 생태계 간 기기 변경(`Android ↔ iPhone`, 새 Windows PC)에서 여전히 코드 미보관 문의가 반복되면, 단일 기기 첫 N건 기록 시점의 `복구 카드` 이미지 저장 UX 또는 QR 기기 연결([#165](https://github.com/chawon/ott/issues/165)) 연계를 다음 단계로 검토한다.
