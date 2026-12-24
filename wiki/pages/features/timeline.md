# 타임라인

> 사용자의 영상/책 기록을 최신 수정 순 또는 감상일 기준으로 탐색하는 개인 기록 화면

## 관련 페이지
- [[book-log]]
- [[personal-profile]]
- [[timeline-export]]
- [[delete-sync]]

---

## 구현 상태

- `apps/web/app/[locale]/timeline/page.tsx`에서 목록과 달력 전환, 필터, CSV 내보내기, 미래의 타임라인 추천 전환을 제공한다.
- Web/PWA와 [Android 2.0.12 이상](../../../docs/changes/monthly-calendar-and-recall-2026-11-24.md#12월-22일-android-공개와-설치판-검증)의 달력은 기기 현지 날짜별로 완료·진행 중인 기록을 모은다. 위시리스트는 선택해서 포함한다. 월별 조회가 끝나기 전에는 빈 달로 확정하지 않는다.
- 회상 카드는 1년 전, 6개월 전, 1개월 전 순으로 완료 기록 한 건을 찾는다. 닫은 기록은 같은 주에 다시 보여주지 않는다. [Web/PWA 공개와 검증](../../../docs/changes/monthly-calendar-and-recall-2026-11-24.md#12월-21일-운영-확인)
- `apps/web/components/FiltersBar.tsx`에서 콘텐츠 타입, 상태, 출처, 플랫폼, 검색어 필터를 관리한다.
- 검색어 필터는 제목, 메모, 플랫폼, 도서 저자/출판사를 대상으로 한다.
- 개인 프로필이 완성된 경우 제목과 CTA 일부에 닉네임을 반영한다. 예: `{nickname}의 타임라인`, `{nickname}의 미래는?`.
- 서버 동기화 계정은 `GET /api/logs/page`로 처음 50개를 받고, 하단에 도달할 때 `nextCursor`로 이전 기록을 50개씩 이어서 조회한다.
- 일반 목록과 OTT 필터는 활성 기록만 반환한다. Web은 동기화로 받은 삭제 표시를 보관해 예전 목록 응답이 뒤늦게 도착해도 해당 기록을 숨긴다. [기록 목록과 캐시 정정](../../../docs/changes/api-active-log-lists-182-2026-11-26.md)
- 서버 페이지를 IndexedDB에 반영한 뒤 로컬 필터를 다시 적용한다. 오프라인 또는 서버 실패 시에는 이미 저장된 `listLogsLocal()` 결과를 유지한다.
- iOS 네이티브 앱은 별도 `GET /api/sync/pull?since=` 계약과 SQLite 전체 조회를 사용하므로 웹 타임라인 페이지 계약의 영향을 받지 않는다.

---

## API 계약

- `GET /api/logs/calendar/month`는 현지 월, 시간대와 필터별 기록을 반환한다. 이전 페이지 이후 기록이 바뀌어 409가 오면 첫 페이지부터 다시 읽는다.
- `GET /api/logs/calendar/recall`은 같은 계정의 회상 자격과 후보를 반환한다.
- `GET /api/logs?limit=&status=&origin=&ott=&q=&place=&occasion=&titleId=&sort=`
- `GET /api/logs/page?limit=&status=&origin=&ott=&q=&place=&occasion=&titleId=&sort=&contentType=&cursor=`
- 페이지 응답: `{ items, nextCursor }`. `nextCursor`는 정렬 시각과 UUID를 묶은 불투명 키셋 커서다.
- `contentType`: `book|video`, `limit`: 1~100
- `q`: 제목/메모/플랫폼/도서 저자·출판사 검색
- `sort=history`: `updatedAt` 기준 최신 수정 순

---

## 운영 메모

- 타임라인 검색은 추천보다 기록 재방문 가치를 직접 높이는 기본 탐색 기능이다.
- 검색 조건은 CSV 내보내기에도 동일하게 적용된다.
- `2026-09-15` PR `#107`, API/Web SHA `c0e09c4`로 API 선배포 후 웹을 배포했다. ArgoCD `Synced Healthy`, 운영 새/기존 로그 계약 200과 실행 번들 반영을 확인했으며, 사용자가 운영 앱에서 50개 이후 기록의 정상 노출을 직접 확인했다.
