# FocusMakers Backend

한국어 · [English](./README.en.md)

<img src="docs/assets/readme-header.png" alt="FocusMakers" width="720">

## 소개

포커스 메이커스는 AI Vision 기술을 활용하여 카메라 화면을 인식하고 분석해 순공 시간을 포함한 공부 시간을 측정하고 기록하는 공부 타이머 서비스다. 수험생들이 공부에 몰입할 수 있는 환경을 제공하는 것을 목표로 한다.

> **순공 시간**
> 순수 공부 시간의 줄임말로, 쉬거나 딴짓한 시간을 빼고 공부에만 집중한 시간을 말한다. 출처: [나무위키 '순공'](https://namu.wiki/w/%EC%88%9C%EA%B3%B5)

이 저장소는 포커스 메이커스의 API 서버다. 앱과 웹이 보낸 공부 기록을 저장하고 통계, 랭킹, 플래너를 제공하며, 함께 공부하는 방의 상태 동기화와 WebRTC 연결 수립을 중계한다. 공부 상태를 판정하는 비전 추론은 기기에서 실행하고, 서버는 영상을 받지 않고 측정이 끝난 시간 값만 받는다.

## 구조

단일 Gradle 모듈로 된 Spring Boot 애플리케이션이다. 패키지는 계층이 아니라 도메인 기준으로 나눈다. 도메인 패키지 `project.study.<도메인>`은 대개 `controller`, `service`, `repository`, `entity`, `dto`로 구성하고, `room`의 `websocket`이나 `metrics`의 `amplitude`처럼 기능별 하위 패키지를 더 두기도 한다.

| 패키지                                                                 | 역할                                                                          |
| ---------------------------------------------------------------------- | ----------------------------------------------------------------------------- |
| `user`                                                                 | 기기 토큰과 소셜 로그인 인증, 프로필, 닉네임, 탈퇴                            |
| `studysession`                                                         | 공부 세션 기록, 진행 중 세션 스냅샷, 수동 기록, 통계와 스트릭                 |
| `subject`                                                              | 과목과 할 일                                                                  |
| `planner`                                                              | 날짜별 플래너, 목표, 기록 편집                                                |
| `room`                                                                 | 실시간 공부방의 STOMP 상태 동기화와 WebRTC 시그널링                           |
| `group`                                                                | 그룹 공부방의 가입 신청, 멤버, 신고, 이름·소개 번역                           |
| `block`                                                                | 사용자 차단                                                                   |
| `ranking`                                                              | 랭킹판, 명예의 전당, 기간 마감 기록                                           |
| `point`, `shop`, `mascot`                                              | 포인트 적립과 충전, 상점과 꾸미기, 마스코트                                   |
| `mission`, `dday`, `notice`                                            | 홈 미션, 디데이, 운영 공지                                                    |
| `push`                                                                 | FCM 토큰 등록과 알림 발송                                                     |
| `metrics`                                                              | 일일 지표 리포트, Amplitude 이벤트 적재                                       |
| `acquisition`, `rtcstats`, `interview`, `premiumwaitlist`, `appconfig` | 첫 유입 경로, WebRTC 연결 통계, 인터뷰 모집, 프리미엄 사전 신청, 운영 설정 값 |
| `common`                                                               | 예외 처리, 로그 컨텍스트, 공용 유틸                                           |
| `config`                                                               | 보안, API 버전, WebSocket, CORS 설정                                          |

```mermaid
flowchart LR
  Client["App / Web"] -->|REST / STOMP| API["FocusMakers API<br/>Spring Boot"]
  Client <-->|WebRTC P2P| Peer["Other participants"]
  API --> DB[("PostgreSQL")]
  API --> FCM["FCM"]
  API --> S3["S3"]
  API --> Ext["Slack / Amplitude / Translation APIs / Sentry"]
```

- 컨트롤러는 서비스를 거쳐서만 저장소에 접근하고, 이 규칙은 ArchUnit 테스트 `ArchitectureTest`가 검사한다.
- DB 스키마는 Flyway 마이그레이션으로만 바꾸고 `ddl-auto`는 `validate`로 고정한다.
- API 버전은 `API-Version` 요청 헤더로 받고, 헤더가 없으면 1로 해석한다.
- 프로필은 환경별 설정 파일을 고르는 데만 쓰고, 기능은 `app.<기능>.enabled` 프로퍼티로 켜고 끈다.

> 아키텍처 규칙과 기술 스택 주의사항은 [AGENTS.md](./AGENTS.md)에, 설계 결정의 배경은 [docs/adr/](./docs/adr)에 있다.

## 기술 스택

| 영역      | 사용 기술                                             |
| --------- | ----------------------------------------------------- |
| 기반      | Java 25, Spring Boot 4.1, Gradle 9.5                  |
| API       | Spring MVC, Spring Security, springdoc-openapi 3      |
| 인증      | JWT, 구글·카카오·애플 ID 토큰 검증                    |
| 실시간    | WebSocket STOMP, WebRTC 시그널링, TURN 임시 자격 발급 |
| 데이터    | PostgreSQL 17, Spring Data JPA, QueryDSL 7, Flyway    |
| 외부 연동 | Firebase Admin, AWS S3, Sentry, Amplitude, Slack      |
| 테스트    | JUnit, Testcontainers 2, MockMvcTester, ArchUnit      |
| 코드 품질 | Spotless, Checkstyle                                  |

## 시작하기

JDK 25와 Docker가 필요하다. Docker는 로컬 PostgreSQL과 통합 테스트의 Testcontainers가 쓴다.

```bash
cp src/main/resources/application-local.yaml{.example,}
docker compose up -d
./gradlew bootRun --args='--spring.profiles.active=local'
curl -s localhost:8080/actuator/health
```

- `application-local.yaml`은 git이 추적하지 않으므로 실제 키는 이 파일에만 넣는다.
- 예시 파일을 복사한 그대로도 서버가 뜨고, 기동할 때 Flyway가 스키마를 만든다.
- 소셜 로그인, 푸시, 번역처럼 외부 키가 필요한 기능은 값을 채워야 동작한다.

서버가 뜨면 아래 주소에서 문서를 볼 수 있다.

| 주소                                          | 내용                     |
| --------------------------------------------- | ------------------------ |
| `http://localhost:8080/swagger-ui/index.html` | REST API 문서            |
| `http://localhost:8080/docs/websocket.html`   | 공부방 STOMP 메시지 명세 |

## 명령어

| 명령                                                        | 하는 일                                                     |
| ----------------------------------------------------------- | ----------------------------------------------------------- |
| `./gradlew check`                                           | 테스트, 포맷 검사, Checkstyle, 아키텍처 규칙을 한 번에 실행 |
| `./gradlew test --tests "project.study.<도메인>.*"`         | 한 도메인의 테스트만 실행                                   |
| `./gradlew spotlessApply`                                   | 포맷 자동 수정                                              |
| `./gradlew bootRun --args='--spring.profiles.active=local'` | 로컬 실행                                                   |
| `./gradlew bootJar`                                         | 실행 가능한 jar 빌드                                        |
| `docker compose up -d`                                      | 로컬 PostgreSQL 기동                                        |

통합 테스트는 Testcontainers로 실제 PostgreSQL을 띄우므로 Docker가 켜져 있어야 한다. PR을 올리면 CI가 `./gradlew check`를 실행한다.

## 환경 변수

실제 값은 팀에서 받고 원격 저장소에 절대 반영하지 않는다. 프로필마다 설정 파일과 값을 두는 곳이 다르다.

| 프로필  | 설정 파일                | 값을 두는 곳                                        |
| ------- | ------------------------ | --------------------------------------------------- |
| `local` | `application-local.yaml` | 파일에 직접 적는다                                  |
| `dev`   | `application-dev.yaml`   | dev 서버의 `.env`                                   |
| `prod`  | `application-prod.yaml`  | AWS SSM Parameter Store, ECS 태스크 정의가 주입한다 |

아래는 `prod` 프로필이 읽는 주요 환경 변수다.

| 이름                                                                                | 필수 | 용도                                            |
| ----------------------------------------------------------------------------------- | ---- | ----------------------------------------------- |
| `SPRING_DATASOURCE_URL`, `SPRING_DATASOURCE_USERNAME`, `SPRING_DATASOURCE_PASSWORD` | 필수 | PostgreSQL 접속 정보                            |
| `JWT_SECRET`                                                                        | 필수 | 액세스 토큰 서명 키, 32자 이상                  |
| `APP_ROOM_TURN_SECRET`                                                              | 필수 | TURN 임시 자격 발급 시크릿, TURN 서버와 같은 값 |
| `APP_PROFILE_IMAGE_BUCKET`                                                          | 필수 | 프로필 사진 S3 버킷                             |
| `APP_ROOM_TURN_URLS`                                                                | 선택 | 클라이언트에 내려 줄 ICE 서버 주소 목록         |
| `OAUTH_GOOGLE_CLIENT_IDS`, `OAUTH_KAKAO_APP_KEYS`, `OAUTH_APPLE_BUNDLE_IDS`         | 선택 | 소셜 로그인 ID 토큰의 허용 대상                 |
| `FCM_SERVICE_ACCOUNT_JSON`                                                          | 선택 | 푸시 발송용 Firebase 서비스 계정 키             |
| `SENTRY_DSN`                                                                        | 선택 | 오류 수집                                       |
| `SLACK_BOT_TOKEN`, `SLACK_CHANNEL_ID`                                               | 선택 | 일일 지표 리포트 발송                           |
| `AMPLITUDE_API_KEY`, `AMPLITUDE_SECRET_KEY`                                         | 선택 | Amplitude 이벤트 적재                           |
| `REVENUECAT_WEBHOOK_AUTH`                                                           | 선택 | 포인트 충전 웹훅 인증 값                        |
| `META_INSTALL_REFERRER_KEY`                                                         | 선택 | 메타 광고 설치 정보 복호화 키                   |

- 필수 값이 없으면 서버가 기동에 실패한다.
- 선택 값이 없으면 해당 기능만 꺼진 채 기동한다.
- `dev` 프로필은 같은 이름을 쓰되 일부에 기본값이 있다.
- 전체 목록과 각 값의 설명은 `application-dev.yaml`과 `application-prod.yaml`의 주석에 있다.

운영에서 켜지면 위험한 편의 기능은 값이 없을 때 꺼지는 것이 기본이다.

| 프로퍼티                     | 켜는 프로필    | 내용                           |
| ---------------------------- | -------------- | ------------------------------ |
| `app.seed.enabled`           | `dev`          | 데모 데이터 시딩               |
| `app.docs.enabled`           | `local`, `dev` | 공부방 STOMP 명세 페이지 제공  |
| `app.push.test-send.enabled` | `dev`          | 푸시 테스트 발송 API           |
| `app.report.enabled`         | `prod`         | 일일 지표 적재와 리포트 스케줄 |

## 배포

| 대상 | 기준        | 방식                                                               | 배포처                          |
| ---- | ----------- | ------------------------------------------------------------------ | ------------------------------- |
| 운영 | `main` push | GitHub Actions가 ARM64 이미지를 ECR에 올리고 ECS 서비스를 갱신한다 | AWS ECS Fargate, RDS PostgreSQL |
| 개발 | `dev` push  | GitHub Actions가 이미지를 GHCR에 올리고 SSH로 컨테이너를 교체한다  | Oracle Cloud VM, docker compose |

- 기능 브랜치는 `dev`에서 분기해 `dev`로 머지하고, 릴리즈 PR이 `dev`를 `main`에 머지한다.
- 버전은 SemVer `vX.Y.Z`를 따르고, 릴리즈 PR이 `build.gradle`의 `version`을 올린다.
- 릴리즈 PR을 머지한 뒤 그 머지 커밋에 annotated 태그 `vX.Y.Z`를 푸시하면 GitHub Release가 자동으로 만들어진다.
- 릴리즈 절차는 [docs/runbooks/release.md](./docs/runbooks/release.md)에, dev 서버 배포는 [docs/runbooks/dev-deploy.md](./docs/runbooks/dev-deploy.md)에 있다.

## 문서

| 문서                                                                                 | 내용                                                 |
| ------------------------------------------------------------------------------------ | ---------------------------------------------------- |
| [`AGENTS.md`](./AGENTS.md)                                                           | 아키텍처 규칙, 기술 스택 주의사항, 작업·커밋·PR 규칙 |
| [`docs/adr/`](./docs/adr)                                                            | 설계 결정 기록                                       |
| [`docs/erd.dbml`](./docs/erd.dbml)                                                   | 테이블 구조                                          |
| [`docs/api/planner.md`](./docs/api/planner.md)                                       | 날짜별 플래너 API 요약                               |
| [`src/main/resources/docs/websocket.html`](./src/main/resources/docs/websocket.html) | 공부방 STOMP 메시지 명세                             |
| [`docs/runbooks/release.md`](./docs/runbooks/release.md)                             | 릴리즈 태그와 GitHub Release                         |
| [`docs/runbooks/dev-deploy.md`](./docs/runbooks/dev-deploy.md)                       | dev 서버 배포와 장애 대응                            |
| [`docs/runbooks/`](./docs/runbooks)                                                  | 번역, 포인트 환불, 심사용 로그인 등 운영 절차        |
| [`docs/qa/`](./docs/qa)                                                              | 릴리즈 QA와 부하 테스트 기록                         |
| [`docs/analytics/`](./docs/analytics)                                                | 운영 데이터 탐색 SQL                                 |

## 라이선스

Copyright (c) 2026 breathless-youth. All rights reserved. 저작권자의 서면 허락 없이 이 저장소의 어떤 부분도 사용, 복제, 수정, 병합, 게시, 배포, 재라이선스, 판매할 수 없다. 전문은 [LICENSE](./LICENSE)에 있다.
