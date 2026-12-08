# GEO/SEO 최적화

> AI 검색 엔진(GEO)과 일반 SEO 관점에서 ottline.app의 현황 및 개선 계획

## 관련 페이지
- [[i18n]]
- [ottline-branding](../../archive/ottline-branding.md)
- [[pwa]]

---

## 운영 기준 (2026-11-11)

- 한국어·영어 공개 페이지는 self-canonical, 상호 hreflang, `x-default`, 언어별 OG를 제공한다.
- 검색 유입용 `/guide`와 한국어·영어 가이드 6개를 운영한다.
- `sitemap.xml`은 공개 URL 19개만 포함하고, robots.txt는 `/admin`을 차단하며 sitemap 위치를 알린다.
- v2 콘텐츠의 실제 수정일을 사용하며 가이드 목록은 언어별 문서의 최신 수정일을 따른다. 공통 OG는 v2 CI 이미지를 사용하고 Twitter는 각 페이지의 제목·설명·이미지를 따른다.
- 한국어·영어 가이드 6개에 본문 제목·수정일·실제 이미지 기반 `Article`과 상위 가이드 목록·현재 문서의 `BreadcrumbList`를 제공한다. 개인 화면은 sitemap에서 제외하고 noindex를 유지한다.
- 홈·서비스 소개는 `SoftwareApplication`, 공통 레이아웃은 `Organization`, FAQ는 `FAQPage` JSON-LD를 제공한다. `SoftwareApplication`은 운영체제를 개별 배열로 표기하고 Google Play, App Store, Microsoft Store를 `sameAs`와 `installUrl`로 연결한다.
- `/about`은 한국어 스토어 URL과 설명형 링크 문구를 사용하며, 세 개의 기록 가이드로 직접 연결한다.
- Web production 배포 뒤 sitemap URL을 IndexNow로 전송한다.
- 검색 노출·클릭은 Search Console, landing 이후 세션·첫 기록은 자체 acquisition analytics로 분리해 본다.
- 기반 배포는 PR `#81`, main SHA `8303f4f51ccc12c1eda4a41efe58c79afd28f378`이며, 검색어 후속 최적화는 PR `#83`, main SHA `524b00139e8495024dca67177c58956855ce56ed` 기준 production 배포와 ArgoCD `Synced Healthy`를 확인했다.
- v2 후속 보완은 PR `#127`, Web SHA `aa991545f5fb3a914561f7fcd3e12c817275144c`, production run `43014772986`으로 배포했다. 운영 HTML·XML의 공개 URL 19개·개인 화면 14개·구조화 데이터 6세트·이미지 7개 검사와 IndexNow 19개 접수가 성공했다. [배포·검증 기록](../../../docs/seo-v2-refresh-2026-11-11.md)을 따른다.
- `2026-11-17` Microsoft Partner Center 유입 진단 기반의 iOS Smart App Banner·Windows/iOS 웹→스토어 배너 및 CTA(`?cid=`/`?ct=` 계측), `/public/[id]` SSR·사이트맵 확장 후속 명세는 [웹→스토어 전환 퍼널 및 검색 유입 확장 계획 (2026-11-17)](../../../docs/web-acquisition-funnel-plan-2026-11-17.md)을 따른다.

- `2026-11-18` 계획 중 Windows 전환만 PR #133으로 구현하고 API 기기 표시 PR #135와 공통 SHA `2f262ec`로 배포했다. Windows CTA·`cid`와 한영 소개 페이지를 반영했고 공개 19개·개인 14개 경계, Article 6개·이미지 7개 및 IndexNow 19개 접수를 재확인했다. iOS 배너·`ct`와 공개 글 상세의 색인 확장은 별도다. [운영 배포·검증 기록](../../../docs/desktop-acquisition-rollout-2026-11-18.md)을 따른다.

아래 `29/100` 평가는 2026-03-29 당시의 과거 기준이다. 현재 운영 상태를 다시 점수화한 값은 아니며, 외부 브랜드 엔티티와 독립 출처 확보 과제는 여전히 유효하다.

---

## 과거 감사 결과 (2026-03-29 기준)

**전체 GEO 점수: 29/100 (Critical)**

| 카테고리 | 점수 | 가중 점수 |
|---|---|---|
| AI Citability | 37/100 | 9.3 |
| Brand Authority | 6/100 | 1.2 |
| Content E-E-A-T | 34/100 | 6.8 |
| Technical GEO | 54/100 | 8.1 |
| Schema & Structured Data | 31/100 | 3.1 |
| Platform Optimization | 14/100 | 1.4 |

---

## 핵심 문제

### C1 — 외부 플랫폼 엔티티 부재
- Wikidata 등재 시도했으나 현재 검색 불가 (삭제된 것으로 추정)
  - Wikidata는 독립된 외부 출처 없으면 편집자가 삭제함
- **확보된 외부 출처**:
  - GeekNews(뉴스하다) — https://news.hada.io/topic?id=25921
  - AlternativeTo — https://alternativeto.net/software/ottline/about/ (`2026-12-09` 등재, [#190](https://github.com/chawon/ott/issues/190))
- Wikidata 재등재 시 위 두 링크를 독립 참조 URL로 사용 가능
- **해결 순서**: 확보된 외부 출처(GeekNews · AlternativeTo)를 바탕으로 Wikidata 재등재 검토

### C2 — `llms.txt` 부재 (해결 완료, 2026-03-17)
- `/llms.txt` 파일 생성으로 AI 크롤러에 사이트 구조 안내

### C3 — 홈페이지 JS 셸 렌더링
- Next.js RSC 스트리밍 방식으로 AI 크롤러(GPTBot, ClaudeBot 등)가 본문 텍스트를 읽지 못함
- JSON-LD는 `<head>`에 있어 크롤러 가독 가능
- **해결책**: 핵심 본문 텍스트를 Server Component에서 직접 렌더링

---

## 완료된 기술 개선 (2026-04-13)

### Naver 미노출 수정

- **원인**: `localePrefix: "always"` (next-intl 기본값)으로 인해 사이트맵의 모든 URL이 307 Temporary Redirect 반환
  - `https://ottline.app` → 307 → `https://ottline.app/ko`
  - Naver Yeti는 307 리다이렉트 페이지를 색인하지 않음 → `색인 허용 여부: 아니오`
- **수정**: `i18n/routing.ts`에 `localePrefix: "as-needed"` 추가
  - 기본 언어(ko) URL이 prefix 없이 루트에서 200 직접 서빙
  - 사이트맵 URL(`/`, `/about`, `/faq` 등)과 실제 서빙 URL 일치
  - 기존 `/ko/...` 링크는 `/...`로 308 리다이렉트 (SEO 영향 없음)
- 배포 후 네이버 서치어드바이저에서 수집 재요청 필요

---

## 완료된 기술 개선 (2026-03-17)

### Week 1
- `faq/page.tsx`, `privacy/page.tsx` → RSC 전환 (`"use client"` 제거)
- FAQPage JSON-LD 스키마 추가 (`/faq`)
- Organization + SoftwareApplication JSON-LD 추가 (`layout.tsx <head>`)
- 보안 헤더 추가 (X-Frame-Options, X-Content-Type-Options 등)
- `public/llms.txt` 생성

### Week 2
- 주요 페이지에 `alternates.canonical` 추가
- `sitemap.xml` lastmod 실제 날짜로 수정
- `/account`, `/timeline` X-Robots-Tag noindex 적용
- Bing Webmaster Tools 인증 완료 (Google Search Console 연동)
- IndexNow 구현 (`scripts/ping-indexnow.mjs`, `npm run indexnow`)

---

## 남은 코드 외 작업

1. 나무위키 ottline 문서 등록 (한국 AI 모델 브랜드 인식에 가장 큰 영향)
2. ~~alternativeto.net 등록 (Media Tracker / Book Tracker 카테고리)~~ (완료 — `2026-12-09`, https://alternativeto.net/software/ottline/about/)
3. Product Hunt 런칭 (영문 엔티티 앵커 생성)
4. ~~About/FAQ 페이지에 연락처 노출~~ (완료 — Footer에 contact@ottline.app 추가, CF 이메일 라우팅 설정 완료)
5. ~~hreflang 태그 추가~~ (완료)
6. ~~About 페이지에 영문 설명 단락 추가~~ (완료)

---

## Schema.org 현황

| 스키마 | 상태 | 운영 기준·남은 확인 |
|---|---|---|
| Organization | 있음 | `foundingDate` 없음 |
| SoftwareApplication | 있음 | 확인된 앱 정보만 표시하며 평점을 만들지 않음 |
| FAQPage | 있음 (6개 Q&A) | 일반 서비스의 Google FAQ 리치 결과 노출을 전제로 하지 않음 |
| Article | 있음 (한·영 가이드 6개) | 실제 본문 제목·이미지·수정일 사용 |
| Person | 없음 | 창업자/팀 정보 없음 |
| BreadcrumbList | 있음 (한·영 가이드 6개) | 가이드 목록과 현재 문서의 실제 경로 사용 |

---

## robots.txt·llms.txt

별도 AI 크롤러 이름을 열거하지 않고 `User-agent: *`에 `Allow: /`을 적용한다. `/api/`, `/internal/`, `/og/`, `/admin`은 차단한다.
`llms.txt`도 함께 제공 중 (`https://ottline.app/llms.txt`).
