# Moa Backend

모아(Moa) Spring Boot API 서버입니다.

## 기술

- Java 21 / Spring Boot 4.1
- Gradle Groovy DSL
- Spring Security / OAuth2 Client
- Spring Data JPA / PostgreSQL / Flyway
- springdoc-openapi
- Docker Compose (PostgreSQL)

## 로컬 실행

### macOS / Linux

Docker를 실행하고 프로젝트 루트의 `.env`에 로컬 DB 접속 정보를 준비한 뒤 실행합니다. 이미 `.env`가 있다면 `DB_URL`이 사용할 DB를 가리키는지 확인합니다.

```bash
docker compose --env-file .env up -d postgres
./gradlew bootRun
```

`./gradlew` 실행 시 `permission denied`가 발생하면 `chmod +x gradlew`로 실행 권한을 부여합니다. Java 21이 필요하며 `java -version`으로 확인할 수 있습니다.

### Windows (PowerShell)

```powershell
Copy-Item .env.example .env
docker compose --env-file .env up -d
.\gradlew.bat bootRun
```

Spring Boot는 현재 작업 디렉터리의 `.env`를 개발 설정으로 자동으로 읽습니다. 로컬 Docker PostgreSQL을 사용할 때는 `POSTGRES_*`와 `DB_*` 값이 동일한 데이터베이스 정보를 가리켜야 합니다. `.env`에는 실제 비밀번호나 키를 저장할 수 있으므로 Git에 추가하지 않습니다.

로컬 PC에 이미 설치된 PostgreSQL과 충돌하지 않도록 프로젝트 PostgreSQL은 호스트 포트 `5433`을 사용합니다. 컨테이너 내부 포트는 `5432`입니다.

Supabase를 사용하는 경우 `DB_URL`, `DB_USERNAME`, `DB_PASSWORD`는 Supabase 접속 정보로 설정하며, 로컬 Docker의 `POSTGRES_*` 값과 일치시킬 필요가 없습니다. `tenant/user ... not found` 오류가 발생하면 Supabase 대시보드의 **Connect → Session pooler**에서 호스트와 사용자명을 다시 확인합니다. 자세한 내용은 [Supabase 연결 오류 안내](https://supabase.com/docs/guides/troubleshooting/tenant-or-user-not-found)를 참고합니다.

- 상태 확인: `GET http://localhost:8080/api/v1/system/health`
- Actuator: `GET http://localhost:8080/actuator/health`
- Swagger UI: `http://localhost:8080/swagger-ui.html`

### 사진 저장소

사진은 게시물당 한 장이며 JPEG·PNG·WebP, 10MB 이하만 허용합니다. 저장 위치는 `PHOTO_STORAGE_TYPE`으로 고릅니다.

- `disk`(기본값): 서버의 로컬 폴더(`moa.photo-storage.directory`, 기본 `java.io.tmpdir/moa-post-photos`)에 저장합니다. 개발용입니다.
- `supabase`: Supabase Storage에 저장합니다. 대시보드의 **Storage**에서 **Private** 버킷을 만들고, `.env`에 `SUPABASE_URL`(프로젝트 URL), `SUPABASE_SERVICE_KEY`(Project Settings → API Keys의 service_role/secret 키), `SUPABASE_BUCKET`을 설정합니다. 이 키는 RLS를 우회하므로 서버 `.env`에서만 사용하고 프론트엔드나 Git에 넣지 않습니다.

사진 조회는 항상 백엔드를 거치며 그룹 멤버(친구 기록) 또는 작성자(개인 기록)만 볼 수 있습니다.

- 친구 기록: `POST|DELETE /api/v1/groups/{groupId}/posts/{postId}/photo`, `GET .../photo/{fileName}`
- 개인 기록: `POST|DELETE /api/v1/personal-feed/posts/{postId}/photo`, `GET .../photo/{fileName}`

### 카카오 로그인 API

앱은 카카오 SDK로 로그인한 뒤 받은 **카카오 액세스 토큰**을 `POST /api/v1/auth/kakao`의 JSON 본문에 `{"accessToken":"..."}` 형태로 보냅니다. 서버는 카카오의 [토큰 정보 조회와 사용자 정보 조회 API](https://developers.kakao.com/docs/ko/kakaologin/rest-api)를 호출해 토큰, 발급 앱 ID, 사용자 ID를 검증합니다. 카카오 개발자 콘솔의 숫자 **앱 ID**를 `KAKAO_APP_ID`로 설정해야 합니다. 이 값은 REST API 키와 다릅니다.

로그인 응답의 `data`에는 `accessToken`(Moa JWT), `tokenType`(`Bearer`), `expiresAt`(UTC ISO 8601), `newUser`, `user`(`id`, `nickname`, `profileImageUrl`, 이미지가 없으면 `null`)가 포함됩니다. 다른 보호 API에는 `Authorization: Bearer <Moa JWT>`를 보냅니다. `GET /api/v1/auth/me`로 현재 사용자를 조회할 수 있습니다. 첫 로그인에는 사용자 계정을 만들고, 이후 로그인에는 카카오 닉네임과 프로필 이미지를 갱신합니다.

Moa JWT는 발급 후 1시간 동안 유효합니다. 만료되면 앱에서 카카오 로그인 절차를 다시 수행해야 합니다. 운영 환경에는 `MOA_JWT_SECRET`을 **Base64로 인코딩한 32바이트 이상의 임의 키**로 설정해야 합니다. 예를 들어 `openssl rand -base64 32`로 새 키를 생성할 수 있습니다. `local`/`test` 프로필에서 이 값이 비어 있으면 실행마다 임시 키를 생성하므로 재시작 전 JWT는 무효화됩니다. 토큰과 키를 저장소나 로그에 남기지 마세요.

입력 오류는 400, 유효하지 않거나 다른 카카오 앱에서 발급된 토큰은 401, 카카오 서비스 오류는 502를 반환합니다. 인증이 필요한 API에 Moa JWT가 없거나 유효하지 않으면 401을 반환합니다. 오류 본문은 `code`, `message`, `fields`, `timestamp` 형식입니다.

`local` 프로필의 개인 피드·그룹 API도 Moa JWT 인증이 필요합니다. 요청의 JWT에 담긴 사용자 ID로 기록과 그룹 멤버십을 확인하며, 다른 사용자의 개인 기록과 가입하지 않은 그룹에는 접근할 수 없습니다.

### 로컬 개인 피드 API

`bootRun`은 별도 프로필을 지정하지 않은 로컬 실행에서만 `local` 프로필을 활성화합니다. 로컬 실행에서도 데이터를 자동으로 생성하지 않으며, 로그인 후 직접 작성한 데이터만 사용합니다.

- 조회 API: `GET http://localhost:8080/api/v1/personal-feed?startDate=YYYY-MM-DD&endDate=YYYY-MM-DD`
- 추천 태그 API: `GET http://localhost:8080/api/v1/personal-feed/tags/recommendations` (현재 사용자가 개인 기록에 가장 많이 사용한 태그 상위 8개)
- 대표 감정 지정 API: `PUT http://localhost:8080/api/v1/personal-feed/posts/{postId}/representative-emotion`
- 대표 감정을 지정하면 해당 게시글의 기록 날짜에 대한 기존 대표 감정이 교체되며, 피드 응답의 각 게시글에는 `representative` 여부가 포함됩니다.
- 조회 기간에 개인 기록이 없으면 응답의 `data.emptyMessage`에 `해당 날짜에 작성된 감정 조각이 없어요`를 제공합니다.
- 이 API는 `local` 프로필에서만 노출되며 Moa JWT가 필요합니다. 운영 프로필에서는 아직 노출되지 않습니다.

## 테스트

macOS / Linux:

```bash
./gradlew test
./gradlew check
```

Windows (PowerShell):

```powershell
.\gradlew.bat test
.\gradlew.bat check
```

API·서비스 테스트는 PostgreSQL 호환 모드의 인메모리 H2를 사용하고, 마이그레이션은 별도 Flyway 테스트로 검증합니다. 로그인용 운영 마이그레이션은 `src/main/resources/db/migration`에서 관리합니다.

격리된 테스트 DB 검증에는 `./gradlew test`를 사용하세요. `bootRun`은 실행 인자로 `test` 프로필을 지정해도 `src/test/resources`의 설정을 읽지 않고 `.env`의 DB 연결 값을 주입합니다.

## 현재 구현 범위

### 친구 글 공감 API (local 프로필)

인증된 현재 그룹 멤버는 `POST /api/v1/groups/{groupId}/posts/{postId}/reaction`에 `{"reactionType":"LIKE"}`를 보내 공감을 선택합니다. 종류는 `LIKE`(좋아요), `CHEER`(응원), `HUG`(안아주기)이며 한 글에 여러 종류를 함께 남길 수 있습니다. 같은 종류를 다시 보내면 해당 공감만 취소됩니다. 응답의 `data`에는 `postId`, 내가 선택한 `myReactionTypes` 배열, `reactionCount`, 종류별 `reactionCounts`가 포함됩니다. 그룹 피드의 각 글에도 `myReactionTypes`, `reactionCount`, `reactionCounts`가 포함됩니다. 미인증은 401, 그룹 멤버가 아니면 403, 그룹의 친구 글이 아니면 404, 잘못된 종류는 400입니다. 응답 `timestamp`와 피드 `createdAt`은 UTC 기준 ISO 8601 형식입니다.

기존 반응 데이터에는 종류 정보가 없어 마이그레이션 후 `REACTION_TYPE`이 `null`로 남습니다. 기존 행은 전체 반응 수에는 포함되지만 종류별 수에는 포함되지 않습니다.

### 친구 글 댓글 API (local 프로필)

현재 그룹 멤버는 `/api/v1/groups/{groupId}/posts/{postId}/comments`에서 댓글을 등록(`POST`)하고 작성 시간순으로 조회(`GET`)할 수 있습니다. 댓글 작성자는 `/{commentId}`에서 내용만 수정(`PATCH`)하거나 삭제(`DELETE`)할 수 있습니다. 등록·수정 요청 본문은 `{"content":"응원해!"}`이며 빈 내용은 400을 반환합니다.

댓글 응답에는 작성자 닉네임·프로필 이미지, 본인 작성 여부, 내용, 생성·수정 시간이 포함됩니다. 그룹 피드의 각 글에는 `commentCount`가 포함됩니다. 미인증은 401, 현재 그룹 멤버가 아니면 403, 그룹의 친구 글이나 댓글을 찾을 수 없으면 404입니다. 생성·수정 시간은 UTC ISO 8601 형식입니다.

### 친구 질문 API (local 프로필)

현재 그룹 멤버는 `POST /api/v1/groups/{groupId}/questions`에 `{"content":"오늘 어땠어?","recipientIds":[2,3]}`을 보내 질문을 등록할 수 있습니다. 대상은 본인을 제외한 현재 그룹 멤버 1~4명이며, 중복 ID·그룹 밖 사용자·빈 질문·300자 초과 질문은 400을 반환합니다. 등록 응답은 201이고 `data`에 질문 ID, 그룹 ID, 작성자, 내용, 수신자 ID·이름, `answerCount`, 생성 시간을 포함합니다.

`GET /api/v1/groups/{groupId}/questions`는 최신 질문부터 `data.questions`로 반환합니다. 질문은 그룹의 현재 멤버 모두에게 보이며, 그룹 탈퇴 뒤에는 등록과 조회 모두 403입니다. 두 API 모두 Moa JWT가 필요하고 미인증 요청은 401입니다. `createdAt`은 UTC ISO 8601 형식입니다.

- API 공통 성공/오류 응답
- 기본 보안 정책과 공개 상태 확인 API
- 카카오 액세스 토큰 검증, 사용자 가입·로그인, Moa JWT 발급·검증
- OpenAPI/Swagger
- MVP 도메인의 초기 데이터베이스 스키마
- 그룹 최대 5명 정책
- 로컬 프로필의 개인 피드 조회 API

카카오 인가 코드 교환과 Moa JWT 갱신, 운영용 피드·그룹 API 연결, 나머지 도메인 CRUD는 이후 구현합니다.
