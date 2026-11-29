# FocusMakers Backend

[한국어](./README.md) · English

<img src="docs/assets/readme-header.png" alt="FocusMakers" width="720">

## About

FocusMakers is a study timer service that uses AI Vision to recognize and analyze what the camera sees, then measures and records study time, including net study time. It aims to give exam takers an environment where they can stay immersed in studying.

> **Net study time (순공 시간)**
> Short for "pure study time" in Korean, it is the time spent focused on studying, excluding breaks and distractions. Source: [Namuwiki '순공'](https://namu.wiki/w/%EC%88%9C%EA%B3%B5)

This repository is the FocusMakers API server. It stores the study records sent by the app and the web client, serves statistics, rankings, and the planner, and relays state sync and WebRTC connection setup for shared study rooms. The vision inference that decides whether someone is studying runs on the device. The server never receives video, only the measured time values.

## Structure

A Spring Boot application in a single Gradle module. Packages are split by domain, not by layer. A domain package `project.study.<domain>` usually holds `controller`, `service`, `repository`, `entity`, and `dto`, and some add feature subpackages such as `websocket` in `room` or `amplitude` in `metrics`.

| Package                                                                | Role                                                                                                     |
| ---------------------------------------------------------------------- | -------------------------------------------------------------------------------------------------------- |
| `user`                                                                 | Device token and social login auth, profiles, nicknames, account deletion                                |
| `studysession`                                                         | Study session records, snapshots of sessions in progress, manual records, statistics and streaks         |
| `subject`                                                              | Subjects and tasks                                                                                       |
| `planner`                                                              | Daily planner, goals, record editing                                                                     |
| `room`                                                                 | STOMP state sync and WebRTC signaling for realtime study rooms                                           |
| `group`                                                                | Join requests, members, reports, and name and description translation for group study rooms              |
| `block`                                                                | User blocking                                                                                            |
| `ranking`                                                              | Leaderboards, hall of fame, records of closed periods                                                    |
| `point`, `shop`, `mascot`                                              | Earning and charging points, the shop and decorations, mascots                                           |
| `mission`, `dday`, `notice`                                            | Home mission, D-day, service notices                                                                     |
| `push`                                                                 | FCM token registration and notification delivery                                                         |
| `metrics`                                                              | Daily metrics report, Amplitude event ingestion                                                          |
| `acquisition`, `rtcstats`, `interview`, `premiumwaitlist`, `appconfig` | First acquisition channel, WebRTC connection stats, interview recruiting, premium waitlist, ops settings |
| `common`                                                               | Exception handling, log context, shared utilities                                                        |
| `config`                                                               | Security, API versioning, WebSocket, and CORS configuration                                              |

```mermaid
flowchart LR
  Client["App / Web"] -->|REST / STOMP| API["FocusMakers API<br/>Spring Boot"]
  Client <-->|WebRTC P2P| Peer["Other participants"]
  API --> DB[("PostgreSQL")]
  API --> FCM["FCM"]
  API --> S3["S3"]
  API --> Ext["Slack / Amplitude / Translation APIs / Sentry"]
```

- Controllers reach repositories only through services, and the ArchUnit test `ArchitectureTest` enforces this.
- The database schema changes only through Flyway migrations, and `ddl-auto` stays at `validate`.
- The API version comes from the `API-Version` request header and defaults to 1 when the header is missing.
- Profiles only select the per-environment config file, and features are switched with `app.<feature>.enabled` properties.

> Architecture rules and tech stack caveats are in [AGENTS.md](./AGENTS.md), and the background of design decisions is in [docs/adr/](./docs/adr).

## Tech stack

| Area         | Technology                                                    |
| ------------ | ------------------------------------------------------------- |
| Core         | Java 25, Spring Boot 4.1, Gradle 9.5                          |
| API          | Spring MVC, Spring Security, springdoc-openapi 3              |
| Auth         | JWT, Google, Kakao, and Apple ID token verification           |
| Realtime     | WebSocket STOMP, WebRTC signaling, temporary TURN credentials |
| Data         | PostgreSQL 17, Spring Data JPA, QueryDSL 7, Flyway            |
| Integrations | Firebase Admin, AWS S3, Sentry, Amplitude, Slack              |
| Testing      | JUnit, Testcontainers 2, MockMvcTester, ArchUnit              |
| Code quality | Spotless, Checkstyle                                          |

## Getting started

You need JDK 25 and Docker. Docker runs the local PostgreSQL and the Testcontainers used by integration tests.

```bash
cp src/main/resources/application-local.yaml{.example,}
docker compose up -d
./gradlew bootRun --args='--spring.profiles.active=local'
curl -s localhost:8080/actuator/health
```

- `application-local.yaml` is not tracked by git, so real keys go only in this file.
- The server starts with the example file copied as is, and Flyway creates the schema on startup.
- Features that need external keys, such as social login, push, and translation, work only after you fill in the values.

Once the server is up, the docs are available at these addresses.

| Address                                       | Contents                      |
| --------------------------------------------- | ----------------------------- |
| `http://localhost:8080/swagger-ui/index.html` | REST API docs                 |
| `http://localhost:8080/docs/websocket.html`   | Study room STOMP message spec |

## Commands

| Command                                                     | What it does                                                           |
| ----------------------------------------------------------- | ---------------------------------------------------------------------- |
| `./gradlew check`                                           | Runs tests, format check, Checkstyle, and architecture rules in one go |
| `./gradlew test --tests "project.study.<domain>.*"`         | Runs the tests of a single domain                                      |
| `./gradlew spotlessApply`                                   | Fixes formatting                                                       |
| `./gradlew bootRun --args='--spring.profiles.active=local'` | Runs the server locally                                                |
| `./gradlew bootJar`                                         | Builds an executable jar                                               |
| `docker compose up -d`                                      | Starts the local PostgreSQL                                            |

Integration tests start a real PostgreSQL through Testcontainers, so Docker must be running. CI runs `./gradlew check` on every pull request.

## Environment variables

Real values come from the team and must never be pushed to the remote repository. Each profile has its own config file and its own place for values.

| Profile | Config file              | Where values live                                            |
| ------- | ------------------------ | ------------------------------------------------------------ |
| `local` | `application-local.yaml` | Written directly in the file                                 |
| `dev`   | `application-dev.yaml`   | `.env` on the dev server                                     |
| `prod`  | `application-prod.yaml`  | AWS SSM Parameter Store, injected by the ECS task definition |

These are the main environment variables the `prod` profile reads.

| Name                                                                                | Required | Purpose                                                              |
| ----------------------------------------------------------------------------------- | -------- | -------------------------------------------------------------------- |
| `SPRING_DATASOURCE_URL`, `SPRING_DATASOURCE_USERNAME`, `SPRING_DATASOURCE_PASSWORD` | Yes      | PostgreSQL connection                                                |
| `JWT_SECRET`                                                                        | Yes      | Access token signing key, at least 32 characters                     |
| `APP_ROOM_TURN_SECRET`                                                              | Yes      | Secret for temporary TURN credentials, same value as the TURN server |
| `APP_PROFILE_IMAGE_BUCKET`                                                          | Yes      | S3 bucket for profile images                                         |
| `APP_ROOM_TURN_URLS`                                                                | No       | ICE server addresses sent to clients                                 |
| `OAUTH_GOOGLE_CLIENT_IDS`, `OAUTH_KAKAO_APP_KEYS`, `OAUTH_APPLE_BUNDLE_IDS`         | No       | Allowed audiences for social login ID tokens                         |
| `FCM_SERVICE_ACCOUNT_JSON`                                                          | No       | Firebase service account key for push delivery                       |
| `SENTRY_DSN`                                                                        | No       | Error tracking                                                       |
| `SLACK_BOT_TOKEN`, `SLACK_CHANNEL_ID`                                               | No       | Daily metrics report delivery                                        |
| `AMPLITUDE_API_KEY`, `AMPLITUDE_SECRET_KEY`                                         | No       | Amplitude event ingestion                                            |
| `REVENUECAT_WEBHOOK_AUTH`                                                           | No       | Auth value for the point charge webhook                              |
| `META_INSTALL_REFERRER_KEY`                                                         | No       | Decryption key for Meta ad install data                              |

- The server fails to start when a required value is missing.
- When an optional value is missing, the server starts with only that feature turned off.
- The `dev` profile uses the same names, and some of them have defaults.
- The full list and the description of each value are in the comments of `application-dev.yaml` and `application-prod.yaml`.

Convenience features that would be risky in production stay off unless a value turns them on.

| Property                     | Enabled in     | What it does                                |
| ---------------------------- | -------------- | ------------------------------------------- |
| `app.seed.enabled`           | `dev`          | Seeds demo data                             |
| `app.docs.enabled`           | `local`, `dev` | Serves the study room STOMP spec page       |
| `app.push.test-send.enabled` | `dev`          | Test push delivery API                      |
| `app.report.enabled`         | `prod`         | Daily metrics ingestion and report schedule |

## Deployment

| Target      | Trigger        | Method                                                                     | Destination                     |
| ----------- | -------------- | -------------------------------------------------------------------------- | ------------------------------- |
| Production  | Push to `main` | GitHub Actions pushes an ARM64 image to ECR and updates the ECS service    | AWS ECS Fargate, RDS PostgreSQL |
| Development | Push to `dev`  | GitHub Actions pushes an image to GHCR and replaces the container over SSH | Oracle Cloud VM, docker compose |

- Feature branches start from `dev` and merge back into `dev`, and a release PR merges `dev` into `main`.
- Versions follow SemVer `vX.Y.Z`, and the release PR bumps `version` in `build.gradle`.
- After the release PR is merged, pushing an annotated tag `vX.Y.Z` on that merge commit creates a GitHub Release automatically.
- The release procedure is in [docs/runbooks/release.md](./docs/runbooks/release.md), and dev server deployment is in [docs/runbooks/dev-deploy.md](./docs/runbooks/dev-deploy.md).

## Docs

Most documents are written in Korean.

| Document                                                                             | Contents                                                              |
| ------------------------------------------------------------------------------------ | --------------------------------------------------------------------- |
| [`AGENTS.md`](./AGENTS.md)                                                           | Architecture rules, tech stack caveats, workflow, commit and PR rules |
| [`docs/adr/`](./docs/adr)                                                            | Architecture decision records                                         |
| [`docs/erd.dbml`](./docs/erd.dbml)                                                   | Table structure                                                       |
| [`docs/api/planner.md`](./docs/api/planner.md)                                       | Daily planner API summary                                             |
| [`src/main/resources/docs/websocket.html`](./src/main/resources/docs/websocket.html) | Study room STOMP message spec                                         |
| [`docs/runbooks/release.md`](./docs/runbooks/release.md)                             | Release tags and GitHub Releases                                      |
| [`docs/runbooks/dev-deploy.md`](./docs/runbooks/dev-deploy.md)                       | Dev server deployment and troubleshooting                             |
| [`docs/runbooks/`](./docs/runbooks)                                                  | Operations such as translation, point refunds, and store review login |
| [`docs/qa/`](./docs/qa)                                                              | Release QA and load test records                                      |
| [`docs/analytics/`](./docs/analytics)                                                | SQL for exploring production data                                     |

## License

Copyright (c) 2026 breathless-youth. All rights reserved. No part of this repository may be used, copied, modified, merged, published, distributed, sublicensed, or sold without prior written permission from the copyright holder. See [LICENSE](./LICENSE) for the full text.
