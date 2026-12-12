# 개발 시작과 소스 구조

로컬 개발과 플랫폼별 소스의 출발점이다. 공통 작업 지침은 [AGENTS.md](../AGENTS.md), 현재 출시·전환 상태는 [플랫폼 현황](platforms.md), 설계·운영 문서는 [문서 지도](README.md)를 따른다.

아래 경로와 명령은 저장소 루트를 기준으로 읽는다.

## 소스 구조

| 경로 | 역할 |
| --- | --- |
| [apps/api](../apps/api) | 공통 API, PostgreSQL·Flyway, 인증·동기화·카탈로그 |
| [apps/web](../apps/web) | Next.js Web/PWA 및 관리자 화면 |
| [apps/android-native](../apps/android-native) | Kotlin·Jetpack Compose Android 앱 |
| [apps/ios-native](../apps/ios-native) | App Store에 출시된 SwiftUI iPhone·iPad 앱 |
| [apps/macos-native](../apps/macos-native) | Mac App Store에 출시된 SwiftUI macOS 앱 |
| [apps/apple-core](../apps/apple-core) | iOS·iPadOS·macOS 공용 저장·동기화·API 패키지 |
| [apps/windows-native](../apps/windows-native) | .NET WPF Windows 앱 |
| [apps/browser-extension](../apps/browser-extension) | Chrome·Edge·Whale에서 빠른 기록으로 연결하는 확장 |
| [shared](../shared) | Web과 보관된 Expo iOS 앱이 참조하는 도서 플랫폼 데이터 |
| [deploy/oke](../deploy/oke) | 운영 Web/API의 GitOps 설정 |
| [archive](../archive) | [이전 Expo iOS 소스와 데이터 이전 검증](../archive/ios-expo/DEVELOPMENT.md), 구형 Android TWA 소스, 종료된 Actions와 초기 v2 디자인 시안 |

## 개발 시작

루트에서 `npm ci`를 실행하면 Web 워크스페이스와 개발 도구가 설치된다. Next.js 빌드는 Web의 TypeScript 7을, VS Code의 Next.js 플러그인은 루트의 TypeScript 5.9를 사용한다.

| 대상 | 시작점 |
| --- | --- |
| Web | 루트에서 `npm ci` 후 `npm run dev`. Web v2 로직 검사는 `npm run test:timeline-v2 --workspace ott`. |
| API | `apps/api`에서 `./gradlew test`. 개발 DB 구성은 [Docker Compose 설정](../apps/api/docker-compose.yml)을 참고합니다. |
| Android | [빌드와 테스트 가이드](../apps/android-native/README.md) |
| iOS·iPadOS | [SwiftUI 개발 및 배포 가이드](../apps/ios-native/DEVELOPMENT.md) |
| macOS | [SwiftUI 개발 가이드](../apps/macos-native/DEVELOPMENT.md) |
| Windows | [빌드와 패키징 가이드](../apps/windows-native/README.md) |
| 브라우저 확장 | [배포 Wiki](../wiki/pages/platforms/browser-extension.md)와 [패키지 워크플로우](../.github/workflows/browser-extension-package.yml) |

자동 검증과 수동 배포의 전체 경로는 [GitHub Actions 운영](github-actions.md)을 따른다. 이전 Expo iOS CI·TestFlight와 Flutter Android 디버그 빌드는 종료해 [보관함](../archive/github-actions/README.md)으로 옮겼다.

## 라이브러리 버전 관리

[Dependabot 설정](../.github/dependabot.yml)은 매주 한국 시간 오전 9시에 아래 순서로 업데이트 PR을 제안한다. 검증 결과와 변경 내역을 확인한 뒤 병합한다. 운영 배포와 스토어 출시는 별도로 진행한다.

| 요일 | 대상 | 확인할 사항 |
| --- | --- | --- |
| 월 | 루트 npm과 Web의 마이너·패치 | 루트에서 `npm ci`, `npm ls --all`, `npm audit`, `npm outdated --workspaces --include-workspace-root`를 실행한다. MCP와 Zod는 한 묶음으로 검토한다. Node 타입은 운영 Node 버전에 맞추고 편집기와 빌드의 TypeScript 버전을 구분한다. |
| 화 | API Gradle의 마이너·패치 | `apps/api`에서 `./gradlew dependencies --configuration runtimeClasspath`로 실제 버전을 확인한다. Hibernate 플러그인은 Spring Boot BOM이 관리하는 ORM 버전과 맞춘다. PostgreSQL 테스트, JAR, 기존 DB 업그레이드와 재시작을 확인한다. |
| 수 | Android Gradle 패치 | [버전 카탈로그](../apps/android-native/gradle/libs.versions.toml)에서 Kotlin과 KSP 조합, Compose BOM, 최소 SDK를 확인한다. 단위 테스트, Lint와 Debug APK 빌드를 실행한다. |
| 목 | Windows NuGet 패치 | `apps/windows-native`에서 `dotnet list OttlineWindows.sln package --outdated`로 확인한다. 앱·테스트의 SDK 버전을 맞추고 위젯 DLL 패키징 경로와 x64·arm64 번들을 검증한다. |

메이저 변경과 Android·Windows의 마이너 변경은 별도 검토한다. 보안 경고는 정기 일정과 별도로 확인한다. Apple 앱은 로컬 [OttlineCore](../apps/apple-core/Package.swift)를 공유한다. 외부 패키지를 추가하면 업데이트 대상과 CI를 함께 검토한다. 보관한 프로젝트는 정기 업데이트 대상에서 제외한다.
