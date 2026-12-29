# 공통 API와 데이터 계약

기능 변경을 설계할 때 참조할 API·데이터 계약의 요약이다. 세부 요청·응답과 현재 동작은 [API 컨트롤러](../apps/api/src/main/java/com/watchlog/api/web), DTO, 테스트로 확인한다. 설치된 이전 앱의 계약을 확인할 때는 [플랫폼 현황](platforms.md)의 출시 소스를 기준으로 삼는다.

`Accept-Language`는 언어별 검색과 표시용 메타데이터에 사용된다. 인증 및 기능별 헤더는 아래 각 계약을 따른다.

### Titles
1. `GET /api/titles/search?q=...&type=`
   1. TMDB 기반 검색 (헤더에 따른 다국어 검색 결과 반환)
   2. 도서 검색: 영어 선호(`Accept-Language`의 `en` 및 지역 변형)는 Google Books, 한국어·누락·잘못된 헤더는 Kakao를 사용한다. 같은 ISBN 판본의 기존 NAVER/KAKAO/GOOGLE_BOOKS 식별자를 유지한다. 기존 iOS 바이너리는 Kakao를 유지하고 출처 표시를 지원하는 새 바이너리(`X-Book-Search-Capability: google_books_v1`)부터 영어 검색을 전환한다.
   3. 응답: `provider(TMDB|NAVER|KAKAO|GOOGLE_BOOKS)`, `providerId`, `type(movie|series|book)`, `name`, `year`, `posterUrl`, `overview`, `author`, `publisher`, `isbn10`, `isbn13`, `pubdate`, `titleId`(기존 책이면 UUID, 없으면 null), `sourceUrl`(Google 검색의 원문 링크, 그 외 null). Google의 providerId는 ISBN이 아닌 volume ID다. 설정·배포 상태는 [google-books-en-search.md](google-books-en-search.md)를 따른다.
2. `GET /api/titles/popular?limit=6&type=`
   1. `limit`은 기본 6개, 1~20개다. `type=book` 외의 요청은 기존 순서로 TMDB movie/tv 인기 작품을 혼합해 반환한다.
   2. `Accept-Language`에서 language/watch region을 추정하고 공개일·첫 방영일·시청 가능 region을 기준으로 후보를 제한한다.
   3. 한국어(`ko-KR`) fallback은 TMDB 주간 트렌드에서 `original_language=ko` 또는 `origin_country=KR`인 항목만 노출한다.
   4. 한국어 fallback은 필터링 후 부족해지지 않도록 주간 트렌드를 최대 5페이지까지 overfetch한다.
   5. 영상은 서버 내부에서 언어/지역별 1일 캐시한다. 홈 첫 기록과 검색창의 인기 작품은 `includeLatestSeason=true`를 붙여 최신 공개 시즌을 요청할 수 있다.
      - `latestSeason`은 시즌 2 이상인 시리즈에만 추가하며 기존 시즌 목록과 같은 `seasonNumber`, `name`, `episodeCount`, `posterUrl`, `year`를 담는다. 포스터가 없으면 `posterUrl`은 null이다. 원래 작품 ID·제목·연도·대표 포스터와 순서를 유지한다.
      - 한국 날짜로 오늘까지 첫 방영일이 확인되고 회차 수가 양수인 정규 시즌 중 가장 최근 공개된 시즌을 고른다. 첫 방영일이 같으면 번호가 큰 시즌을 우선한다. 마지막 공개 회차 정보와 모순되는 후보, 스페셜, 공개 전·날짜 미상 시즌은 제외한다.
      - TMDB 시리즈 ID와 언어별로 한국 날짜가 바뀔 때까지 결과를 재사용한다. 동시에 들어온 같은 조회는 한 번만 수행한다. 시즌 보강 전체를 최대 1.2초 기다리고, 실패하거나 늦은 시리즈에서는 필드를 생략한다. 실패한 외부 조회는 5분간 재시도를 억제한다.
      - 옵션 생략·비활성, 영화·도서, 단일 시즌, 일반 검색에서는 `latestSeason`을 보내지 않는다. 시즌을 선택해도 원작 정보는 그대로 두고 기록의 시즌 필드만 채운다.
   6. [첫 기록 도서](changes/first-log-book-popular-rail-2026-12-06.md)는 `type=book`에서 도서 검색과 동일한 언어·구형 iOS 호환 조건과 응답 형식을 쓴다. 한국어는 [정보나루](https://www.data4library.kr/apiUtilization)의 최근 완료 30일(KST) 전국 20~99세 대출 순위 ISBN-13과 Kakao 판본을 대조한다. 영어는 [Open Library](https://openlibrary.org/developers/api) 주간 순위의 ISBN 또는 제목·저자에 맞는 Google Books 영문 판본이 하나로 좁혀질 때만 표시한다. 두 경로 모두 표지가 필요하다.
   7. 서버는 각 언어의 첫 요청에서 상위 20건까지 조회한다. 한 인스턴스 안에서 동시에 들어온 요청의 갱신을 한 번으로 모으고 외부 결과를 24시간 재사용한다. `limit`은 응답에만 적용한다. 갱신이 5초를 넘기면 백그라운드에서 계속한다. 응답 대기 초과·외부 오류·일치 0건에는 직전 정상 목록 또는 `200 []`를 보낸다. 외부 오류 후에는 15분이 지나 다음 요청에서 재시도한다.
   8. 서버 판본 ID는 응답마다 다시 확인한다. 같은 판본의 기존 `titleId`·`provider`·`providerId`를 반환해도 영문 원문 `sourceUrl`과 Google 표시는 유지한다. 신규 판본의 `titleId`는 null이다.
3. `GET /api/titles/{id}`
   1. 내부 UUID title 스냅샷 반환
4. `POST /api/titles/book-classifications/resolve`
   1. 요청: `isbn13s`(유효한 ISBN-13, 배열 최대 50개, 서버에서 중복 제거)
   2. 도서나루 상세 조회의 `class_no`를 KDC 코드로 사용하고 첫 숫자를 0~9 대분류로 정규화한다.
   3. 응답: `isbn13`, `kdcCode`, `kdcMajor`, `status(RESOLVED|NOT_FOUND)`, `fetchedAt`
   4. `RESOLVED`는 서버에 영구 캐시하고 `NOT_FOUND`는 30일 뒤 다시 확인한다.
   5. 도서나루 키 누락 또는 외부 장애는 `503`으로 반환하며, 프론트의 기록 저장과 로컬 서가는 계속 동작한다.

### Logs
1. `GET /api/logs?limit=&status=&origin=&ott=&q=&place=&occasion=&titleId=&sort=`
   1. `sort=history`면 `updatedAt`(히스토리 반영 순) 기준 정렬, 기본은 `watchedAt`
   2. `q`는 제목/메모/플랫폼/도서 저자·출판사 검색에 사용
2. `GET /api/logs/page?limit=&status=&origin=&ott=&q=&place=&occasion=&titleId=&sort=&contentType=&cursor=`
   1. 응답은 `items`와 불투명 `nextCursor`이며, 다음 요청은 같은 필터·정렬과 `cursor`를 사용한다.
   2. `contentType=book|video`를 지원하고 `limit`은 1~100으로 제한한다.
   3. `updatedAt|watchedAt`과 UUID를 함께 쓰는 키셋 페이징으로 같은 시각의 기록도 중복 없이 이어진다.
3. `POST /api/logs` (헤더에 따른 다국어 타이틀 정보 자동 생성)
4. `PATCH /api/logs/{id}`
5. `GET /api/logs/{id}/history?limit=`
   1. `X-User-Id`와 `X-Device-Id`로 활성 기기를 확인한다. 기기 연결이 없거나 해제됐으면 401을 반환한다.
   2. 해당 타임라인에 남아 있는 기록만 조회한다. 조회 대상에 해당하지 않거나 수정 이력이 없으면 빈 목록을 반환한다.
   3. `recordedAt` 내림차순으로 정렬하고 시각이 같으면 이력 ID 내림차순으로 정렬한다. 기본값은 50건이다. `limit`이 1보다 작으면 1건, 200보다 크면 200건으로 제한한다. 기존 설치판 호환을 위해 현 배열 응답을 유지한다.
   4. **2026년 12월 20일 기획 확정 · 운영 미반영** — 재설치·기기 변경·새 브라우저 연결의 전체 이력 복원과 단건 전체 조회에 `GET /api/logs/history/page?logId=&limit=&cursor=`를 추가할 예정이다(동일 활성 기기·소유권·`Cache-Control: private, no-store`, `limit` 기본 50·범위 1~200, 계정·범위를 묶은 `(recordedAt DESC, id DESC)` 불투명 키셋 커서, 잘못된/계정·범위 불일치 커서 `400`, 응답 `{items, nextCursor}`). 기존 `GET /api/sync/pull` 계약은 유지하며, 클라이언트는 기록 본문과 이력의 진행 상태를 분리한다. 이력 복원 자체는 `sync/push`를 시작하지 않고 기기별 본문 커서와 조율되는 읽기 전용 변경분 확인(`reconciling`)을 거치며(`outbox` 대기 중 단독 실행 시 `push` 0회·편집 보존), 원본 `id` 기준 멱등 `UPSERT`·계정 전환 시 새 계정 첫 페이지 시작과 지연 응답 차단·설치형 PWA의 열린 화면 및 완전 종료 후 콜드 오프라인 이력 열람을 함께 적용한다. [이력 복원 계약 #280](changes/reinstall-history-recovery-2026-12-13.md)
6. 로그 주요 필드
   1. `status`, `rating`, `note`, `ott`, `watchedAt`, `place`, `occasion`, `updatedAt`
   2. `seasonNumber`, `episodeNumber`, `seasonPosterUrl`, `seasonYear`
   3. `rating`(`numeric(2,1)`, wire `Double`)의 v2 신규·명시적 선택 저장값은 전 플랫폼 공통으로 상단 `5.0`·중간 `3.0`·하단 `1.0`을 쓴다. 기존 기록 수정(`PATCH /api/logs/{id}`, `POST /api/sync/push`)에서는 선택 필드 `Boolean clearRating`으로 명시적 느낌 지우기(`rating: null, clearRating: true` → 서버 `rating = null` 갱신, 동일 시각 재시도 멱등 처리)와 구버전·부분 수정의 느낌 미변경(`clearRating` 생략/`false`, `rating: null` 포함 → 기존 원점수 보존)을 구분한다. 새 클라이언트의 느낌 미변경 편집은 로컬 원점수를 보존하고 이미 대기 중인 느낌 변경이 없으면 요청에서 숫자와 지우기 신호를 생략한다. 다음 명시적 선택이나 지우기까지 오프라인 후속 편집은 앞서 대기 중인 느낌 변경을 유지한다. 이미 저장된 비프리셋 값(기존 Windows `4.5`·`1.5`, 구버전 별점 `0.5`~`5.0`)은 일괄 치환하지 않는다. 원시값을 읽는 모든 화면·공유 카드·CSV·MCP(`ChatGptTimelineLogDto`)의 읽기 경계는 유한 실수 `0.0 < rating <= 5.0` 범위에서 정확히 `4.5 <= rating <= 5.0` → 상단(`5`), `3.0 <= rating < 4.5` → 중간(`3`), `0.0 < rating < 3.0` → 하단(`1`), 범위 밖/`null` → 미선택(`null`)으로 통일한다. CSV 내보내기는 기존 열 위치(예: Web `A`~`I`열 및 `E열` 숫자 `평점`/`Rating`)를 보존한 채 끝 열에 부족한 `느낌`(`Feeling`) 또는 원시 숫자 `평점`(`Rating`)을 병기하고 문자열 셀의 선두 수식 문자(`=`, `+`, `-`, `@`, `\t`, `\r`)를 `'`로 방어한다. [느낌 점수·CSV 계약 #263](changes/feeling-score-and-csv-contract-2026-12-08.md)
7. 사용자용 개별 삭제 API는 제공하지 않는다.
   1. 실수한 기록은 `PATCH`로 수정한다.
   2. 설정의 로컬 초기화는 해당 클라이언트의 로컬 저장소를 비우는 기능이다. 실제 제공 여부와 정리 경로는 각 앱에서 확인한다.
   3. 계정 단위 서버 데이터 전체 삭제는 설정의 별도 액션으로 제공한다.
8. 일반·단일 OTT·복수 OTT 목록은 삭제된 행을 제외한 뒤 페이지 크기와 다음 커서를 계산한다. 배열·페이지 응답과 커서 형식을 유지하고, 기기는 `sync/pull`로 삭제 사실을 받는다. 2026년 11월 26일 운영 API `33942ae`에 적용했다. [#182 운영 계약](changes/api-active-log-lists-182-2026-11-26.md)
9. 활성 목록의 부재만으로 로컬 기록을 삭제하지 않는다. Web/PWA는 업데이트 후 기존 계정의 기록을 한 번 전체 동기화한 뒤 새 계정별 체크포인트에서 증분 동기화를 재개한다. 응답을 현재 계정의 Dexie에 커밋하기 전에는 완료로 인정하지 않고, 실패 시 재시도하며 tombstone·이력·미전송 편집·outbox를 보존한다. 늦은 목록 응답으로 tombstone을 부활시키지 않으며 더 최신의 실제 sync 복구는 받는다.

### 월간 달력과 회상

1. `GET /api/logs/calendar/month?month=YYYY-MM&timeZone=&contentType=&includeWishlist=&limit=&cursor=`는 활성 일반 기기의 현재 기록을 현지 월초 이상·다음 달 월초 미만으로 읽는다. 기본 `DONE`·`IN_PROGRESS`에 `includeWishlist=true`로 위시리스트를 추가한다. `contentType=all|video|book`, 기본 50건과 최대 100건을 지원한다.
2. `items`는 기존 `WatchLogDto`이며, 월 경계 `from`·`to`, 처음 페이지부터 이어지는 `asOf`, `nextCursor`·`complete`를 함께 반환한다. `(watchedAt DESC, id DESC)`로 정렬한다. 계정·월·시간대·필터 불일치는 `400 cursor_scope_mismatch`, 읽는 도중 기록이나 작품 유형이 변경됐으면 `409 cursor_stale`다. 커서 없이 처음부터 재조회해 완주한 `complete=true` 범위를 정정하며 미전송 편집과 대기열을 보존한다.
3. `GET /api/logs/calendar/recall?timeZone=`은 1년 전 ±3일, 6개월 전 ±3일, 1개월 전 ±2일의 현재 완료 기록에서 처음 일치한 구간을 고른다. 실제 메모·장소·상황이 있는 기록, 최신 감상 시각, ID 내림차순으로 한 건을 선택한다. 서버가 확인한 `eligible` 또는 `ineligible`과 `evaluationId`, `policyVersion`, 현지 `weekStart`를 반환한다. 실패·부분 캐시·오프라인의 `unknown`은 클라이언트가 판단한다.
4. 기존 `POST /api/nalytic/events`에서 `calendar_entry_impression`·`calendar_open`·`calendar_month_change`·`calendar_day_select`와 `recall_eligibility`·`recall_impression`·`recall_detail_open`을 받는다. 같은 동작의 `eventId`와 `occurredAt`을 재사용하며 중복 요청에는 `accepted:false`가 반환된다. 회상 자격은 별도로 전송하고 실제 노출·상세는 같은 불투명 `evaluationId`와 `policyVersion`으로 연결한다. 제목·메모·장소·상황·원문 URL·선택 월/날짜·기록/계정/기기 ID는 이벤트 속성에 넣지 않는다.
5. 이 일곱 이벤트에는 Android `android_native`, iPhone·iPad `ios_native`, Mac `macos_native`, Windows `windows_native`를 본문 `platform`에 사용한다. 알려진 네이티브 `X-Client-Platform` 헤더를 함께 보낸 경우 값이 다르면 `400`이다. 일반 이벤트에는 기존 Android `twa`, Apple 공통 `ios_native`, Windows `pwa`를 사용한다. 운영 전송은 본부의 수신 확인 후 활성화한다. [네이티브 요청·응답 예시](https://github.com/chawon/ott/issues/344#issuecomment-7902687830)
6. `GET /internal/admin/analytics/calendar?end=YYYY-MM-DD`는 `X-Admin-Token`으로 호출하며, KST 종료일 직전의 완료된 28일을 집계한다. 종료일 생략 시 오늘이 종료 경계다. 기본 범위는 `web`·`pwa`·`twa`이고, `platform`에 네이티브 값 하나를 지정하면 해당 플랫폼만 집계한다. 관리자 및 관리자와 연결된 익명 활동, `test:true` 이벤트를 제외한다. 자격·미확인·확정 무자격은 같은 범위의 고유 actor를 세며, 노출과 상세는 그 범위의 같은 자격 평가에 연결한다. [기획 변경안](changes/monthly-calendar-and-recall-2026-11-24.md)

### 이야기 티켓

- 활성 기기는 `POST /api/story-tickets`에 동기화한 본인의 완료·진행 기록 ID와 원본 수정 시각, 공개 옵션을 보내고 `Idempotency-Key`로 UUID를 지정한다. 같은 요청의 재시도는 기존 티켓을 반환한다. 발행자의 열린 티켓 목록은 `GET /api/story-tickets`로 조회한다.
- 링크를 가진 사람은 `GET /api/story-tickets/{code}`로 발행 당시 공개한 한 건을 읽는다. `?view=preview`에는 작품과 공개 감상 상태·감상처만 담는다. 본문과 미리보기는 `no-store`로 응답한다.
- 발행자가 `DELETE /api/story-tickets/{code}`로 닫으면 공개 내용이 지워져 조회 시 410을 반환한다. 계정 전체 삭제 후에는 404를 반환한다. 수신 화면은 두 경우 모두 같은 안내를 표시한다. [공개 항목과 검증](changes/story-ticket-sharing-2026-12-06.md#12월-14일-운영-확인)

### TMDB 보조 API
1. `GET /api/tmdb/tv/{providerId}/seasons`
2. `GET /api/tmdb/tv/{providerId}/seasons/{seasonNumber}`
   * (`Accept-Language` 헤더 대응)

### Discussions / Comments
1. `GET /api/discussions?titleId=...`
2. `POST /api/discussions`
3. `GET /api/discussions/latest?limit=&minComments=&days=`
4. `GET /api/discussions/all?limit=`
5. `GET /api/discussions/{id}`
6. `GET /api/discussions/{id}/comments?limit=`
7. `POST /api/discussions/{id}/comments`
   1. 헤더: `X-User-Id`, `X-Device-Id` 필요
   2. 서버는 헤더의 활성 기기를 검증하고, 댓글 작성자는 헤더의 사용자로 확정한다
   3. 멘션된 타이틀 자동 생성 시 다국어 대응
8. `GET /api/discussions/{id}/reactions/me`
   1. 헤더: `X-User-Id`, `X-Device-Id` 필요
   2. 현재 사용자의 해당 공개 글 리액션 선택 상태와 집계를 반환한다
9. `PUT /api/discussions/{id}/reactions`
   1. 헤더: `X-User-Id`, `X-Device-Id` 필요
   2. 요청: `type(DONE|CURIOUS|SAVE)`
   3. 사용자별 공개 글당 1개 리액션만 유지하며, 같은 type 재클릭은 취소한다
   4. `DONE`은 프론트에서 영상 `나도 봤어요`/책 `나도 읽었어요`로 표시한다
   5. 리액션 클릭으로 내 기록을 남기는 동작은 프론트 local-first outbox 경로로 처리한다
10. `DiscussionListItem` 응답에는 트렌드 중복 제거용 `titleProvider`, `titleProviderId`가 포함된다
11. `DiscussionListItem`/`DiscussionDto` 응답에는 `reactionSummary(done, curious, save)`가 포함된다
12. `GET /api/discussions/connection?titleId=`: 기존 활성 기기 헤더로 실제 다른 사용자의 내용 있는 공개 댓글 존재를 확인하고 `{discussionId, titleId}` 또는 `null`을 반환한다. 기존 익명 댓글도 포함하며 누적 `commentSeq`나 200개 목록 제한에 의존하지 않는다. `Cache-Control: private, no-store`인 읽기 전용 조회로 신규 계정·이야기·댓글을 만들지 않는다. 저장 완료 뒤 같은 작품 연결에만 사용하며 실패는 기록 저장에 영향을 주지 않는다. 상세는 [saved-discussion-connection.md](saved-discussion-connection.md)를 따른다.

### Curated contents · 종료 호환 계약

`2026-11-22` main `c693fd8`에 병합한 종료 계약이다. 운영 반영·실제 검증 상태는 [통합 운영 반영 기록](web-api-rollout-2026-11-22.md), 세부 변경 결정은 [큐레이터 종료 변경안](changes/api-curator-retirement-2026-11-22.md)을 따른다.

1. `GET /api/curated-contents?limit=`는 한국어·영어 및 기존 설치 앱에 **HTTP 200 빈 배열 `[]`**을 반환하며 `Cache-Control: no-store`를 사용한다. 기존 게시 자료가 DB에 남아 있어도 공개하지 않는다.
2. 인증된 관리자의 `POST /internal/admin/curated-contents/drafts`, `POST /internal/admin/curated-contents/{id}/publish`, `POST /internal/admin/curated-contents/{id}/disable`는 **410 Gone**을 반환하며 데이터를 변경하지 않는다. 기존 관리자 토큰 검증은 유지한다.
3. 관리자 목록·작품 검색과 내부 이력 조회는 읽기 전용으로 보존한다. 자동 초안 생성·Telegram 승인 수신·게시·재전송 작업은 제공하지 않는다. 문의 알림·데일리 리포트의 일반 Telegram 전송과 스케줄러는 유지한다.
4. 기존 큐레이터·승인·감사 자료, 개인 기록·공개 대화·댓글·반응은 삭제하거나 상태를 일괄 변경하지 않는다.

### Recommendations
1. 모든 경로는 `X-User-Id`·`X-Device-Id` 활성 기기를 검사하고 캐시하지 않는다.
2. `GET /api/recommendations/state`: 읽기 전용. 후보·계정 제외·서버 횟수·생성 상태·완료 기록 5개 자격 여부를 반환한다.
3. `POST /api/recommendations/generate`: `{requestId: UUID}`. **첫 생성 포함 계정당 한국 날짜 하루 3회** 성공 생성, 모든 기기·언어가 공유한다. 실패는 차감하지 않으며 조회는 무료다. 같은 요청과 동시 기기의 요청은 중복 생성·차감하지 않는다. 진행 `202`, 소진 `429`도 상태 본문을 반환한다.
4. `GET|PUT /api/recommendations/exclusions`, `DELETE /api/recommendations/exclusions/{key}`: 감상 기록과 분리한 서버 계정 선택. 종류·카탈로그 ID와 책의 ISBN·알려진 원제/저자로 판별하며 연결 기기에 반영한다. 계정 합치기·삭제에 포함한다.
5. `GET /api/recommendations/catalog?name=&type=&year=&author=`: 실제 작품/책 판본 확인. 조회 자체로 기록이나 추천 횟수를 만들지 않는다. 선택 후 기존 local-first 기록 창에서 사용자가 저장한다.
6. 새 기록은 추천에서 즉시 제외하며, 그날의 후보는 직접 저장·outbox 저장 모두 유지한다. 취향 변경은 다음 생성에 반영한다. 언어별 성공 후보를 따로 보관한다.
7. 기존 배열 `GET /api/recommendations?refresh=&excluded=`는 호환 유지하며 같은 서버 한도를 적용한다. V32 계정 상태·후보·시도·제외 테이블이 필요하다.
8. 새 추천은 6개 목표로 최대 12개 후보를 먼저 받고, 제외·중복 후 부족하면 한 번만 보충한다. 두 모델 호출도 계정 횟수는 1회다. 단계별 수량만 진단 로그에 남기며 기존 배치 조회·제외에는 자동 생성이 없다.
9. 운영 OpenAI 키는 OCI Vault의 `OPENAI_API_KEY` → 별도 `ott-openai-secrets` ExternalSecret → API 환경변수로 전달한다. 모델·추론은 Deployment의 일반 환경변수다. 배포 전 `SecretSynced`·키 존재·새 Pod 주입을 값 출력 없이 확인하고 V32 API → 동일 SHA 웹 순서로 배포한다.

### Auth
1. `POST /api/auth/register`
2. `POST /api/auth/pair`
   1. 코드 연결로 두 계정의 같은 작품에 대한 활성 기록을 병합하면 코드 대상의 기록 ID를 유지한다. 더 최근에 수정된 기록의 상태·시청 맥락·시즌/회차·출처 등 현재 값을 옮기며, 같은 시각이면 대상 값을 유지한다. 양쪽 수정 이력은 기존 ID·시각·값을 유지한다. 동일한 값의 스냅샷이 없는 현재 버전은 원래 수정 시각으로 보존한다. [병합 검증 #358](https://github.com/chawon/ott/issues/358)
   2. 병합에서 유지한 삭제 기록은 원래 ID·삭제 시각·이력을 가진 채 대상 계정으로 이동한다. 삭제 이력은 일반 상세 조회에서 숨기며, 해당 작품의 활성 기록이 있는 동안 삭제 ID를 되살리는 upsert는 `stale`이다.
   3. 병합에서 흡수한 활성 기록 ID의 미전송 upsert는 새로 연결된 활성 기기에서 같은 작품을 지정하면 기존 동기화 규칙으로 대표 기록에 반영되고, 요청 ID로 수락된다. 흡수된 ID의 delete는 `not_found`이며 대표 기록 삭제에는 현재 ID를 사용한다.
   4. 응답 유실로 같은 연결을 다시 요청해도 대표 기록과 수정 이력은 한 번만 병합된다. 코드를 통한 성공 응답마다 일반 기기를 발급하는 현행 계약을 적용한다.
3. `GET /api/auth/devices`
   1. 연결 기기 메타데이터는 `X-Client-Platform`의 `ios_native`·`android_native`·`windows_native`·`macos_native`(및 헤더 없는 Android 네이티브 `ottline-android/` User-Agent)를 각각 `iOS App`·`Android App`·`Windows App`·`macOS App`으로 분류한다. 등록·코드 연결과 해당 기기의 목록 조회 시 갱신하며, 기존 기기 ID·계정 연결을 보존한다. analytics 플랫폼 허용값과는 별도 계약이다. 상세는 [native-desktop-device-info.md](native-desktop-device-info.md)를 따른다.
   2. `2026-11-22` main `c693fd8`의 태블릿 표시는 같은 네이티브 플랫폼 값을 유지하면서 iPad를 `browser=iPad App`·`os=iPadOS`, Android 태블릿을 `browser=Android Tablet App`·`os=Android`로 구분한다. 명시적 기기 신호를 사용하고 빈/불명 UA로 기존 태블릿 표기를 지우지 않는다. 판별 규칙·호환성은 [태블릿 표시 변경안](changes/api-tablet-device-info-2026-11-22.md), 운영 근거는 [통합 운영 반영 기록](web-api-rollout-2026-11-22.md)을 따른다.
4. `DELETE /api/auth/devices/{id}`
5. `DELETE /api/auth/devices/all`
6. `DELETE /api/auth/account`
   1. 현재 계정의 서버 기록, 댓글, 문의, analytics 이벤트, 추천 캐시, 기기 연결을 삭제
   2. 개별 로그 삭제가 아니라 계정 단위 전체 삭제용 엔드포인트
7. `GET /api/auth/profile`
   1. 활성 기기 검증 후 현재 계정의 프로필 반환
   2. 응답: `userId`, `nickname`, `personaKey`, `profileUpdatedAt`
8. `PATCH /api/auth/profile`
   1. 활성 기기 검증 후 `nickname`, `personaKey` 저장
   2. `nickname`: trim 후 1~32자
   3. `personaKey`: `cinema_keeper`, `book_drifter`, `deep_watcher`, `midnight_logger`, `weekend_curator`, `archive_collector`
   4. 표시 이름은 서버에 저장하지 않고 프론트 번역 사전에서 관리한다
9. 활성 기기 검증
   1. `X-User-Id` + `X-Device-Id` 조합이 유효하지 않으면 `401`
   2. `logs`, `sync`, `feedback`, `analytics`, `auth/devices`, `auth/profile`, `auth/account`에 적용

### Feedback
1. `GET /api/feedback/threads`
   1. 헤더: `X-User-Id` 필요
   2. 현재 사용자 본인 문의 목록만 반환
2. `POST /api/feedback/threads`
   1. 헤더: `X-User-Id` 필요
   2. 새 문의 스레드 + 첫 메시지 생성
3. `GET /api/feedback/threads/{id}`
   1. 헤더: `X-User-Id` 필요
   2. 본인 문의 상세만 반환
4. `GET /internal/admin/feedback/threads?limit=`
   1. web 서버만 `X-Admin-Token`을 붙여 호출하는 cluster 내부 관리자 API다.
   2. 전체 문의 목록 반환
5. `GET /internal/admin/feedback/threads/{id}`
   1. web 서버만 `X-Admin-Token`을 붙여 호출한다.
   2. 관리자용 문의 상세 반환
6. `POST /internal/admin/feedback/threads/{id}/reply`
   1. 브라우저는 same-origin `/admin/api/feedback/**` BFF를 호출하고, BFF가 Cloudflare Access JWT와 Origin을 확인한 뒤 내부 API에 `X-Admin-Token`을 전달한다.
   2. 관리자 답변 메시지 생성 + 상태를 `ANSWERED`로 변경
7. Telegram 운영 알림
   1. 신규 문의 등록 시만 전송
   2. 설정: `TELEGRAM_NOTIFY_ENABLED`, `TELEGRAM_BOT_TOKEN`, `TELEGRAM_CHAT_ID`, `TELEGRAM_SERVICE_NAME`

### Analytics
1. `POST /api/nalytic/events`
   1. 브라우저/확장 프로그램이 일반 analytics 수집 API로 인식해 차단하는 것을 줄이기 위해 실제 수집 경로는 `/api/analytics/events`가 아니라 `/api/nalytic/events`를 사용한다.
   2. 익명 방문도 수집 가능
   3. 헤더: `X-Client-Id`(optional), `X-User-Id`(optional)
   4. 주요 이벤트 종류: `app_open`, `title_search`, `title_select`, `login_success`, `first_log_create`, `log_create`, `guide_cta_click`, `recommendation_open`, `recommendation_refresh`, `recommendation_dismiss`, `bookshelf_open`, `bookshelf_category_open`, `android_play_cta_impression`, `android_play_cta_click`, `android_play_cta_dismiss`, `android_reminder_card_impression`, `android_reminder_card_open`, `android_reminder_card_dismiss`
   5. 공통 properties: `hostname`, `landingPath`, `referrer`, `entrySource`, `locale`, `browserLocale`, `deviceType`, `osFamily`, `browserFamily`, `installState`, `utmSource`, `utmMedium`, `utmCampaign`, `utmTerm`, `utmContent`. `entrySource`는 `android-watch-reminder`, `android-revisit-reminder`만 허용한다.
   6. 웹에서 감지한 기존 Android TWA 앱 접근은 `platform=twa`, `installState=twa`, `osFamily=android`로 집계한다. 판정 근거는 정확한 `android-app://app.ottline` referrer, 현재 URL의 `android_app_version`/`android_app_version_code`·`android_install_token`, 그 신호로 기록한 현재 session flag뿐이다. 일반 WebView·standalone PWA·과거 저장 컨텍스트 자체는 제외하고, `properties`에 `androidAppVersion`, `androidAppVersionCode`, `androidTwaSignal`을 저장한다.
   7. 일반 이벤트에서 네이티브 Android는 `platform=twa`와 `androidRuntime=native`, Windows 앱은 `platform=pwa`와 `windowsRuntime=native`, Apple 공통은 `platform=ios_native`를 전송한다. 달력·회상에는 위의 개별 플랫폼 값을 사용한다.
   8. `analytics_events.created_at` 기준 180일이 지난 자체 분석 이벤트는 매일 자동 파기한다. 계정 전체 삭제 시 `user_id` 등 계정 식별자가 저장된 자체 이벤트만 즉시 삭제하며, 계정과 연결되지 않은 익명 이벤트는 특정 이용자를 식별해 선택 삭제할 수 없고 180일 만료로 파기한다.
2. `GET /api/nalytic/me/report`
   1. 헤더: `X-User-Id` 필요
3. `GET /internal/admin/analytics/overview?days=`
   1. top-level `/admin/analytics` 서버 화면이 `X-Admin-Token`을 붙여 server-to-server로만 호출한다.
   2. `activity.period`/`today`/`last7Days`/`last30Days`는 `rawAppOpenEvents`, `appOpenSessions`, `activeClients`, `qualifiedActors`를 포함한다.
   3. `reach`는 순차 전환율이 아닌 독립 행동 도달로 `titleSearchActors`, `titleSelectActors`, `loginActors`, `firstLogCreateActors`, `logCreateActors`를 포함한다.
   4. `daily`와 플랫폼 행도 같은 활동·도달 정의를 사용한다. 기존 `dau`/`wau`/`mau`, `activeUsers`, `funnel*` 필드는 하위 호환을 위해 한 릴리스 동안 유지하지만 새 관리자 화면과 운영 리포트에서는 사용하지 않는다.
   5. Android 앱 세그먼트 응답은 `androidAppVersions`, `androidAppVersionCodes`, `androidTwaSignals`를 포함한다.
4. `GET /internal/admin/analytics/acquisition?days=7|30|90|180`
   1. `platform`이 `web`·`pwa`·`twa`인 `app_open`의 distinct session을 유입 분모로 사용한다. 네이티브 구분에는 payload의 런타임 속성을 확인한다.
   2. 같은 session에 `title_search`, `title_select`, `login_success`, `first_log_create`, `log_create` 중 하나가 있으면 engaged session으로 집계한다.
   3. `summary`, `byChannel`, `bySource`, `byLandingPath`, `byLocale`, `byCampaign`, `daily`, `orphanConversionSessions`를 반환한다. 각 집계 행은 `sessions`, `engagedSessions`, `firstLogSessions`, `logCreateSessions`를 포함한다.
   4. attribution 우선순위는 유효한 UTM → 허용된 `entrySource` → 외부 referrer → direct/unknown이다.
5. `GET /internal/admin/analytics/events?days=&limit=&eventName=&platform=`
   1. web 서버만 `X-Admin-Token`을 붙여 호출한다.
6. `GET /internal/admin/analytics/migration-status`
   1. web 서버만 `X-Admin-Token`을 붙여 호출한다.
   2. 응답: `totalActiveUsers`, `migratedUsers`, `notMigratedUsers`, `migrationRate`, `recentMigrations`
7. `GET /internal/admin/report/daily`
   1. top-level `/admin/report` 서버 화면이 `X-Admin-Token`을 붙여 server-to-server로 호출한다.
   2. 매일 KST 기준 전일 리포트를 반환한다.
   3. 내부 지표는 admin analytics와 같은 resolved actor 기준의 `activity`·`reach`와 `dbLogCreateCount`를 사용하고, 관리자 UUID를 제외한다.
   4. Cloudflare HTTP·RUM은 KST 전일 `[00:00, 다음 날 00:00)`을 UTC `datetime_geq`/`datetime_lt`로 변환해 같은 범위를 집계한다.
   5. Cloudflare RUM은 `visits`·`방문`으로 표시하며 고유 방문자 수로 해석하지 않는다. API의 기존 `uniqueVisitors`는 순차 배포 호환을 위해 같은 값으로 유지한다.
   6. GA4 전일 값은 조회 시점 기준 잠정치다. Kubernetes는 `generatedAt` 시점의 스냅샷이며, iOS `app_store_testflight`는 실제 설치 출처를 구분하지 않는 호환 값이다.
8. `POST /internal/admin/report/daily/send`
   1. 브라우저에 토큰을 노출하지 않고 web 서버/BFF만 `X-Admin-Token`을 붙여 호출한다.
   2. 현재 데일리 리포트를 Telegram으로 수동 발송한다.

### Admin access boundary
1. 관리자 UI는 locale segment가 없는 `/admin`, `/admin/analytics`, `/admin/report`, `/admin/feedback`, `/admin/logout`만 사용한다. 기존 `/ko|en/admin/**`는 query를 버리고 top-level 경로로 리다이렉트한다.
2. Cloudflare Access self-hosted application의 기준 path를 `/admin`으로 두어 bare path와 모든 하위 경로를 보호하고, 정책은 Cloudflare 계정의 `Account Member`만 허용한다.
3. origin의 Next.js `proxy`도 `Cf-Access-Jwt-Assertion`을 team JWKS로 검증한다. RS256 서명과 issuer, audience, `exp`, `nbf`, `type=app`이 모두 유효해야 하므로 origin 직접 접근이나 위조 헤더는 거부한다.
4. 관리자 root layout에는 GA4, Clarity, PWA/service worker, 일반 사용자 동기화 런타임을 넣지 않으며 `noindex`, `no-store`를 유지한다.
5. `ADMIN_ANALYTICS_TOKEN`, `ADMIN_FEEDBACK_TOKEN`은 web/API server-to-server 경계에만 존재한다. URL, HTML, RSC payload, 브라우저 요청에는 관리자 토큰을 포함하지 않는다.

### Sync
1. `POST /api/sync/push`는 변경을 반영하고 거절된 변경을 응답으로 돌려준다.
   - 시리즈 시즌을 직접 바꾸거나 해제하면 `changes.logs[].payload.replaceSeason=true`와 `seasonNumber`, `episodeNumber`, `seasonPosterUrl`, `seasonYear`를 함께 전송한다. 이때 null·누락된 필드는 지운다. 예를 들어 1기 7화에서 2기로 바꾸고 회차를 고르지 않았다면 `episodeNumber`는 null이 된다. 모두 해제하려면 네 값을 null로 보낸다. 이 표시를 생략하거나 false로 보내는 기존 클라이언트는 null·누락된 필드를 유지한다. 같은 기록이나 같은 작품에 대한 동일 시각 재시도는 네 필드가 일치하면 이력을 추가하지 않고, 명시적으로 교체한 값이 다르면 `stale`로 거절한다.
   - 기존 서버 판본에서 연 첫 기록은 `changes.titles=[]`와 `changes.logs[].payload.titleId`만으로 해당 판본을 참조한다. `title_missing`이면 기록을 대기열에 유지하고 같은 판본을 확인한 뒤 재시도한다. 제목만으로 다른 판본을 선택하지 않는다.
   - 신규 판본은 로컬 작품과 기록을 함께 보낸다. 저장 전에 다른 기기가 같은 판본을 등록했다면 기존 판본 ID로 기록을 연결하고 원래 서지·수정 시각을 유지한다. 재시도 시 기록 ID와 수정 시각을 유지한다.
2. `GET /api/sync/pull?since=...`는 체크포인트 이후 변경을 반환한다.
3. 로컬 우선 앱은 로컬 저장 → outbox → push/pull 순으로 반영한다. `stale` 거절 시 서버 값을 pull한 뒤 앱의 충돌 복구 흐름을 확인한다. 계약을 바꿀 때는 이전 앱의 응답 파싱, 기존 ID/판본, 중복 재시도와 기존 데이터 마이그레이션을 함께 검토한다.
4. 구현 기준은 [SyncController](../apps/api/src/main/java/com/watchlog/api/web/SyncController.java), [SyncService](../apps/api/src/main/java/com/watchlog/api/service/SyncService.java), [DB 마이그레이션](../apps/api/src/main/resources/db/migration)이다.
5. `2026-11-25` 운영 API `1dc6825`에서 [과거 기록 복구 #171](changes/api-sync-delivery-171-2026-11-25.md)을 적용했다. V33의 트랜잭션 변경 목록을 pull에서 발행해 사용자 논리 시각과 전달 cursor를 분리하고 기존 since/응답 DTO를 유지한다.
6. 기기가 마지막 신 API의 serverTime을 echo하면 해당 전달 경계 `>`의 증분을 받는다. 최초·미인정·응답 유실·구 API cursor는 전체 재대조하며, 정상 cursor의 다음 조회는 변경이 없으면 빈 목록이다.
7. 원래 과거 편집/삭제 시각·canonical ID와 관련 제목을 보존한다. sync·REST 기록 쓰기·댓글 기록 갱신·계정 병합은 같은 계정 잠금을 기록 조회 전에 얻어 최신 원격 편집을 보존한다. 동률의 동일 로그 재시도는 이력을 추가하지 않고 수락하며 다른 payload는 stale, 제목의 같은 버전 재시도는 보강된 canonical 메타데이터를 유지한다.
8. 적용 순서·전역 pull fence의 보유 범위·비용·기존 바이너리 확인 및 구 Expo 실패/재시도 인수 조건은 변경안을 따른다.

### ChatGPT App

12월 19일 ChatGPT 앱 `1.0.3` 공식 게시(15:43 KST)에 이어, 같은 날 [API와 Web에 커밋 `41e8129`를 운영 배포](changes/chatgpt-next-version-244-2026-12-19.md#12월-19일-운영-인수)하고 `1.1.0`의 OpenAI 심사 승인과 공식 게시(22:27 KST)를 확인했다.

1. Public MCP endpoint
   1. `GET|POST|DELETE /chatgpt/mcp`
2. Public docs and verification
   1. `GET /chatgpt`
   2. `GET /.well-known/openai-apps-challenge`
3. Protected resource / authorization metadata
   1. `GET /.well-known/oauth-protected-resource/chatgpt/mcp`
   2. `GET /.well-known/oauth-authorization-server/chatgpt/oauth`
4. OAuth endpoints (public path, web rewrite -> backend)
   1. `POST /chatgpt/oauth/register`
   2. `GET|POST /chatgpt/oauth/authorize`
   3. `POST /chatgpt/oauth/token`
5. 타임라인 조회
   1. `GET /api/chatgpt/timeline/logs`는 1.0.3의 배열이다. 작품, 상태, 느낌, 감상처, KST 감상일만 반환한다.
   2. 새 Web은 `GET /api/chatgpt/timeline/v2/logs`를 호출한다. 성공의 `emptyReason`은 결과가 있으면 `null`, 제약 조건 없이 비어 있으면 `empty_timeline`, 필터로 0건이면 `no_matches`다. `sort`와 `limit`은 빈 상태 판단의 제약 조건에 포함하지 않는다.
   3. `timeline.read` 토큰 중 해당 승인에서 선택 동의한 경우에만 메모·장소·상황을 포함한다. 선택 동의 없이 `place` 또는 `occasion`을 요청하면 `403 context_consent_required`다. 만료·해제된 토큰과 다른 커넥터의 토큰은 `401 invalid_token`이다.
6. 승인과 세션
   1. API `GET /oauth/chatgpt/authorize/prepare`는 OAuth 입력을 검증한다. 활성 일반 기기의 `X-User-Id`와 `X-Device-Id`를 함께 전달하면 계정의 기록 건수를 반환한다.
   2. API `POST /oauth/chatgpt/authorize/onboarding`은 43자 base64url `Idempotency-Key`와 `authorization`, `mode=empty|local_sync`, 로컬 복사의 `snapshot`을 받는다. 브라우저는 응답 세션을 설치하고 승인 결정을 이어간다. 동일한 ChatGPT 클라이언트·키·요청의 재시도는 같은 세션을 반환한다. 새 빈 계정은 소유자가 없는 기존 기록과 격리된다. 스냅샷의 기록·이력 ID는 보존하며 충돌은 `409 onboarding_conflict`다.
   3. API `POST /oauth/chatgpt/authorize/decision`은 `browser`, `code`, `review` 방식과 선택 `include_context=true`를 받는다. 승인·거부는 등록된 반환 경로에 `state`를 돌려준다. 코드 교환과 회전 갱신에서 같은 승인 범위를 유지한다.
   4. ChatGPT는 기존 발행자·대상·서명 키를 사용한다. 공용 AI와 연결을 구분한다. 같은 계정·클라이언트로 재연결하면 기기를 재사용하며, 사용자가 기기를 해제하면 해당 접근·갱신이 즉시 중단된다.
7. 개인 도구는 읽기 전용 `timeline.list_recent_logs`다. 첫 기록은 사용자가 ottline에서 저장한다.

12월 19일 격리 PostgreSQL에서 구 Web·API `b1b71a9`로 발급한 접근 토큰 두 개와 미교환 승인 코드, 기존 공용 AI 갱신 토큰을 새 API에 그대로 옮겨 확인했다. 구 Web은 기존 배열로 한·영 MCP 조회를 계속 처리했다. 새 Web은 v2로 기존 토큰, 선택 동의와 필터, 빈 타임라인 첫 저장·재조회, 로컬 스냅샷 재시도, 심사자 로그인, 갱신·해제를 확인했다. [API #316](https://github.com/chawon/ott/issues/316) · [Web #317](https://github.com/chawon/ott/issues/317)

---

## 데이터 모델 핵심 합의
1. `titles`
   1. `provider`, `provider_id` 기반 upsert
   2. `unique(provider, provider_id)`
2. `users`
   1. 페어링 계정의 진실 원천
   2. `nickname`, `persona_key`, `profile_updated_at`로 무로그인 개인 프로필을 관리
   3. 성향 표시 이름과 아바타 파일 매핑은 프론트에서 관리
3. `watch_logs`
   1. 사용자의 최신 상태 레코드
   2. TPO + 시즌/에피소드 관련 필드 포함
4. `watch_log_history`
   1. create/update 시점 스냅샷 누적
   2. 상세 화면 타임라인의 진실 원천
5. `feedback_threads`
   1. 사용자별 문의 스레드
   2. `category`, `status`, `subject`, `updated_at` 관리
6. `feedback_messages`
   1. 문의 스레드 하위 메시지
   2. `author_role(USER|ADMIN)` 기준으로 작성자 구분
7. `discussion_reactions`
   1. 공개 글의 가벼운 리액션 집계
   2. `discussion_id`, `user_id`, `type(DONE|CURIOUS|SAVE)`를 관리
   3. `unique(discussion_id, user_id)`로 사용자별 공개 글당 1개 리액션만 유지
8. 미래의 타임라인 계정 상태(V32)
   1. `recommendation_account_state`: 계정별 한국 날짜 성공 횟수·2분 생성 임대
   2. `recommendation_batches`: 계정·언어별 마지막 성공 후보
   3. `recommendation_generation_attempts`: 소유/동시 참여 요청 ID의 멱등 처리, 완료·실패, 7일 보존
   4. `recommendation_exclusions`: 감상 기록과 분리한 계정별 제외 스냅샷
   5. 네 테이블 모두 계정 삭제 FK cascade. 계정 합치기는 제외를 합치고 당일 사용 횟수를 보존한다.

---
