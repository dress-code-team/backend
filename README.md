# backend

드레스코드의 웨딩 투어 기록 API입니다. 초기 구성은 MySQL 마이그레이션과 서비스 상태 확인을 제공합니다.

**기술 구성**

| 역할 | 기술과 기준 버전 |
| --- | --- |
| 실행·빌드 | Java 21 LTS (Temurin 21.0.13.1+2 권장), Gradle Wrapper 9.9.3 |
| API·인증 | Spring Boot 4.2.0, Spring Web MVC 7.1.0, Spring Security 7.2.0 |
| 영속성 | Spring Data JPA 4.2.0, Hibernate ORM 7.4.15.Final, MySQL Connector/J 26.10.0 |
| DB·변경 이력 | MySQL 9.7.4.1 LTS, Flyway Core / MySQL 12.11.0 |

**로컬 실행**

Java 21과 Docker Compose를 준비하고 저장소 루트에서 실행합니다. 아래는 PowerShell 기준입니다.

```powershell
Copy-Item .env.example .env
docker compose up -d --wait
$env:SPRING_PROFILES_ACTIVE = 'local'
.\gradlew.bat build
$env:API_DOCS_REVISION = git describe --always --abbrev=12 --dirty
.\gradlew.bat bootRun
```

macOS·Linux에서는 `cp .env.example .env`, `export SPRING_PROFILES_ACTIVE=local`, `./gradlew`를 사용합니다. 로컬 DB 포트가 사용 중이면 `.env`의 `MYSQL_PORT`를 변경하세요. 실행 후 `GET http://localhost:8080/actuator/health`는 DB 연결이 정상일 때 `{"status":"UP"}`을 반환합니다. 종료는 Ctrl+C와 `docker compose stop`을 사용합니다.

로컬 프로필은 `.env`를 읽습니다. 다른 환경에서는 `DB_URL`, `DB_USER`, `DB_PASSWORD`를 주입합니다. DB 변경은 `src/main/resources/db/migration/`에 새 버전 SQL로 추가합니다. 테스트가 연결한 DB에도 마이그레이션이 실행되므로 개발·CI 전용 DB를 사용하세요.

**로컬 API 명세**

위 절차로 `local` 프로필을 실행한 뒤 [Swagger UI](http://localhost:8080/swagger-ui.html)에서 구현된 API를 확인합니다. 같은 서버의 [OpenAPI JSON](http://localhost:8080/v3/api-docs)은 컨트롤러와 DTO에서 자동 생성됩니다. 업무 API를 추가하기 전에는 작업 목록이 비어 있습니다.

기획된 API 목록은 [공유 OpenAPI](context/api/openapi.yaml)에서 확인합니다. 첫 연동 시 프론트와 백엔드는 요청·성공 응답·대표 오류 예시를 합의하고, 해당 백엔드 브랜치에서 생성된 JSON과 대조합니다.

`info.version`에는 서버를 시작할 때 지정한 `API_DOCS_REVISION`이 표시됩니다. macOS·Linux에서는 `export API_DOCS_REVISION="$(git describe --always --abbrev=12 --dirty)"`를 실행한 뒤 서버를 시작합니다. 미설정 시 표시는 `working-tree`입니다. 코드를 바꾸면 버전 값을 다시 구해 서버를 재시작합니다. [프론트 연동과 AI 리뷰 절차](context/api/first-integration.md)

**취향 리포트 생성**

로그인 후 본문 없이 `POST /taste-reports`를 호출합니다. 피팅 기록이 없으면 400(`TASTE4002`), 같은 회원의 분석이 진행 중이면 409(`TASTE409`)입니다. 한 벌부터 접수하고 1~2벌이면 화면에서 기록 수와 함께 “기록이 많을수록 정확해져요”를 안내합니다.

```json
{"success":true,"code":"COMMON202","message":"리포트 생성을 시작했습니다.","data":{"reportId":501,"status":"PENDING"}}
```

- 피팅 작성·수정 후 화면에서 생성을 요청합니다. 삭제하면 기존 리포트는 유지하고 다음 접수부터 삭제한 기록을 제외합니다. 마지막 한 벌을 삭제하면 새로 요청하지 않습니다.
- 접수 당시의 별점·태그·평가 글과 선택한 홀의 분위기·규모만 OpenAI에 보냅니다. 홀 이름, 샵 이름, 회원 ID와 사진은 전송 필드에서 제외합니다. 평가 글 자체는 모델에 전달됩니다.
- `OPENAI_API_KEY`를 이미지 생성과 함께 사용합니다. 기본 모델은 `gpt-4.1-mini`이며 `OPENAI_TASTE_MODEL`로 변경할 수 있습니다. 키 누락, 응답 오류, 대기열 포화 또는 서버 재시작으로 중단된 작업은 `FAILED`로 종료합니다. 평가 글에서 확인할 수 없는 표현은 용어 목록에서만 빼고 나머지 결과를 저장합니다. 이전 성공본을 유지하며 새 요청으로 재시도합니다.
- 상태와 결과 조회는 [#19](https://github.com/dress-code-team/backend/issues/19)에서 연동합니다. 통합 테스트는 설정된 테스트 DB와 로컬 모의 AI 서버를 사용합니다.

**GitHub Flow**

이슈에 담당자·선행 작업·완료 기준을 적고 최신 `main`에서 `유형/이슈번호-영문-요약` 브랜치를 만듭니다. 이슈·커밋·PR 제목은 `유형(영역): 한국어 요약`을 사용합니다. 유형은 `feat`, `fix`, `refactor`, `test`, `docs`, `ci`, `chore` 중에서 고르고 영역은 생략할 수 있습니다.

PR 대상은 `main`입니다. 중간 PR은 `Refs #번호`, 마지막 PR은 `Closes #번호`로 이슈를 연결합니다. 리뷰 준비가 되면 변경 SHA·완료 기준·관련 문서를 기준으로 AI 검토를 요청하고, 작성자가 지적 사항을 재현해 결과를 남깁니다. 최신 커밋의 필수 CI 통과와 동료 1명 승인 후 PR 제목으로 squash merge하고 작업 브랜치를 삭제합니다.

필수 검사 이름은 `backend-ci`입니다. [인프라 구성 및 배포 계획](docs/infrastructure.md)

## 공통 명세

제품 수용 조건, 도메인 규칙과 API 목록은 [팀 명세 저장소](https://github.com/dress-code-team/context)에서 관리합니다. 팀 저장소 읽기 권한이 있는 계정으로 아래 명령을 앱 루트에서 실행하면 이 앱이 참조하는 버전의 문서를 받을 수 있습니다.

```bash
git submodule update --init --recursive
```

받은 문서는 `context/README.md`에서 확인합니다. 처음 복제할 때는 `git clone --recurse-submodules <앱-저장소-URL>`로 한 번에 받을 수 있습니다.
