# 환경변수 목록 — 서비스별 `.env` 키와 GitHub Secrets
 
> 담당: 클라우드(INFRA) · 최종 수정: 2027-01-02
> 출처: 백엔드 기술기획서 v1.1 3.2, LLM 모델 설계서 v1.0, 저장소의 `.env.example` 파일들
 
## 0. 비밀값 규칙 (꼭 지킬 것)
 
1. **실제 값은 이 문서·저장소·Notion에 쓰지 않는다.** 저장소는 Public이고, AI 도구가 Notion을 읽을 수 있다. 이 문서에는 **키 이름과 설명만** 둔다.
2. 실제 값을 팀원에게 전달할 때는 **DM으로 한 번만 보내고, 전달이 끝나면 그 DM을 삭제**한다.
3. 팀이 같이 쓰는 키는 **개발 전용 + 사용 한도 설정**된 것만 쓴다.
4. 운영(AWS) 값은 **SSM Parameter Store**에만 둔다.
5. CI에는 **더미 값**만 쓴다 (`ci.yml`에 직접 적혀 있음).
6. 키가 유출되면 **즉시 폐기하고 재발급**한 뒤 팀 채널에 알린다.
7. `.env`는 `.gitignore` 대상이다. 커밋 전에 `git status`로 확인한다.
 
**표기:** 🔑 비밀값 · 📝 일반 설정값 · 필수 = 값이 없으면 기동/빌드 실패
 
## 1. 백엔드 — `backend/` (Spring Boot)
 
| 키 | 구분 | 필수 | 설명 | local 예시 |
| --- | --- | --- | --- | --- |
| `SPRING_PROFILES_ACTIVE` | 📝 | ✅ | `local` · `dev` · `prod` (테스트 환경 Render는 `dev`, 베타는 `prod`) | `local` |
| `DB_NAME` | 📝 | ✅ (local만) | DB 이름. docker-compose의 PostgreSQL 컨테이너와 기본 `DB_URL`에 쓰인다 | `pbit` |
| `DB_URL` | 📝 | | JDBC 주소. **`application-local.yml`에서만 읽음.** 없으면 `jdbc:postgresql://localhost:5432/${DB_NAME}` | `jdbc:postgresql://localhost:5432/pbit` |
| `DB_USERNAME` | 📝 | ✅ (local만) | DB 사용자. local 전용 | `pbit` |
| `DB_PASSWORD` | 🔑 | ✅ (local만) | DB 비밀번호. local 전용 | (로컬 전용 값) |
| `SPRING_DATASOURCE_URL` | 📝 | ✅ (local 외) | JDBC 주소. 테스트 환경과 베타는 Neon **direct 연결**(pooling off), `jdbc:postgresql://<host>/neondb?sslmode=require` | — |
| `SPRING_DATASOURCE_USERNAME` | 📝 | ✅ (local 외) | DB 사용자 | — |
| `SPRING_DATASOURCE_PASSWORD` | 🔑 | ✅ (local 외) | DB 비밀번호 | — |
| `PORT` | 📝 | ✅ (Render) | Render가 트래픽을 보낼 포트. 앱 기본 포트와 맞춘다 | `8080` |
| `JWT_SECRET` | 🔑 | ✅ | JWT 서명 키, 32자 이상 | — |
| `JWT_ACCESS_TTL` | 📝 | | Access 토큰 유효기간 | `PT30M` |
| `JWT_REFRESH_TTL` | 📝 | | Refresh 토큰 유효기간 | `P14D` |
| `GOOGLE_CLIENT_ID` | 📝 | ✅ (Google 로그인) | Google OAuth 클라이언트 ID. `숫자-영문숫자.apps.googleusercontent.com` 형태의 전체 값 | — |
| `GOOGLE_CLIENT_SECRET` | 🔑 | ✅ (Google 로그인) | Google OAuth 시크릿. `GOCSPX-`로 시작하는 전체 값. ID와 같은 클라이언트에서 발급한 값 | — |
| `GOOGLE_REDIRECT_URI` | 📝 | | Google 로그인 후 돌아올 주소. 프록시(Vercel rewrite) 뒤에서는 브라우저가 보는 주소를 넣는다. 없으면 요청 주소로 만든 기본값(local은 그대로 동작). Google 콘솔의 승인된 리디렉션 URI와 같아야 한다 | — (테스트 환경: `https://pbit-test.vercel.app/login/oauth2/code/google`) |
| `AI_BASE_URL` | 📝 | ✅ (AI 연동) | FastAPI 주소 | `http://localhost:8001` |
| `AI_INTERNAL_TOKEN` | 🔑 | ✅ (AI 연동) | Spring→FastAPI 내부 인증 토큰. **ai-server와 같은 값.** 생성·보관: 클라우드 (INFRA) | — |
| `AI_TIMEOUT` | 📝 | | FastAPI 호출 타임아웃 | `PT35S` |
| `WEB_ORIGIN` | 📝 | ✅ | CORS 허용 웹 주소 | `http://localhost:5173` |
| `EXTENSION_ORIGIN` | 📝 | ✅ (익스텐션 연동) | CORS 허용 익스텐션 주소 | `chrome-extension://{고정 ID}` |

> local 프로필만 `DB_*` 키를 읽는다. 그 외 프로필(테스트 환경·AWS)은 Spring 기본 키 `SPRING_DATASOURCE_*`로 DB에 연결한다.
>
> `SPRING_DATASOURCE_*`, `PORT`, `GOOGLE_REDIRECT_URI`는 배포 환경(Render·AWS) 전용 키라 `.env.example`에 넣지 않는다. local은 `DB_*`를 쓰고, 포트는 기본값 8080으로 뜬다. 배포 서비스의 환경변수 설정에만 등록한다.
 
## 2. AI 서버 — `ai-server/` (FastAPI)
 
| 키 | 구분 | 필수 | 설명 | 예시 / 기본값 |
| --- | --- | --- | --- | --- |
| `LLM_API_KEY` | 🔑 | ✅ | 외부 LLM API 키. 개발용은 사용 한도를 건 키만 공유 | — |
| `LLM_MODEL_JUDGE` | 📝 | ✅ | 판정·조립·재판정용 모델 식별자 | — |
| `LLM_MODEL_ANSWER` | 📝 | ✅ | Before/After 답변 생성·이유 요약용 모델 식별자 | — |
| `RUBRIC_VERSION` | 📝 | ✅ | 루브릭 버전. 루브릭(요소·판정 기준)이나 판정 모델을 바꾸면 올린다. 이미지에 포함된 루브릭 YAML과 일치해야 한다 | `v1.0` |
| `AI_INTERNAL_TOKEN` | 🔑 | ✅ | Spring ↔ FastAPI 공유 시크릿. 백엔드와 **같은 이름·같은 값**, 요청 헤더 `X-Internal-Token` 검증. 생성·보관: 클라우드 (INFRA) | — |
| `LLM_TIMEOUT_JUDGE_SEC` | 📝 | | FastAPI → LLM 타임아웃(초): 판정·조립·재판정 | `12` |
| `LLM_TIMEOUT_ANSWER_SEC` | 📝 | | FastAPI → LLM 타임아웃(초): Before/After 답변 생성·이유 요약 | `20` |
| `LLM_MAX_RETRY` | 📝 | | FastAPI 내부 LLM 재시도 횟수 | `2` |
| `LOG_LEVEL` | 📝 | | 로그 레벨 | `INFO` |
| `API_DOCS_ENABLED` | 📝 | | API 문서 경로(`/docs`·`/redoc`·`/openapi.json`)를 토큰 없이 연다. 로컬에서만 `true`, 배포 환경에는 넣지 않는다 | `false` |
 
> 서버 포트는 **8001**이고, 루브릭 YAML은 이미지에 포함되므로 환경변수가 아니다.
> 
> ⚠️ 타임아웃 값을 조정할 때는 **답변 타임아웃(`LLM_TIMEOUT_ANSWER_SEC`) < AI 앞 Nginx(30s) < Spring(35s)** 순서를 지킨다. 어기면 중간 구간에서 먼저 끊겨 504가 난다 (인터페이스 명세 4.1).
>
> 이 순서는 LLM 호출 1회 기준이다. `LLM_MAX_RETRY` 재시도까지 포함한 요청 전체 시간 예산은 **27초**로, AI 앞 Nginx(30s)보다 먼저 응답한다 (인터페이스 명세 1.4, 4.1).
 
## 3. 웹 — `frontend/web/` (Vite)
 
| 키 | 구분 | 필수 | 설명 | local 예시 |
| --- | --- | --- | --- | --- |
| `VITE_API_BASE_URL` | 📝 | ✅ (기본값 없음, KAN-48) | API 기본 주소 | `http://localhost:8080/api/v1` |
 
> ⚠️ `VITE_`로 시작하는 값은 **빌드 결과물에 그대로 들어가 누구나 볼 수 있다.** 비밀값을 절대 `VITE_` 변수로 만들지 않는다.
 
## 4. 익스텐션 — `frontend/extension/`
 
코드가 생기면 추가한다. 익스텐션 ID 고정용 manifest `key`는 비밀값이 아니지만, 대응하는 **비공개 키(.pem)는 저장소에 올리지 않는다.**
 
## 5. 로컬 docker-compose — 루트 `.env`
 
루트 `.env.example`을 복사해 `.env`를 만든다. `docker-compose.yml`의 PostgreSQL 컨테이너 설정(DB 이름·사용자·비밀번호)과 로컬 백엔드 실행(`application-local.yml`이 루트 `.env`를 읽음)에 쓰인다. 키 이름은 루트 `.env.example`을 기준으로 한다.
 
## 6. 환경별로 값을 넣는 위치
 
| 환경 | 백엔드 | 웹 |
| --- | --- | --- |
| local | 루트 `.env` (5장) 또는 IDE 실행 설정 | `frontend/web/.env.local` |
| CI | `ci.yml`의 `env:` (더미 값) | `ci.yml`의 `env:` (더미 값) |
| 테스트 환경 (KAN-61) | Render → Environment | Vercel → Settings → Environment Variables |
| 베타 (AWS, KAN-132) | SSM Parameter Store `/pbit/beta/{키 이름}` (SecureString). AI 서버 값도 같은 위치에 둔다 | Vercel 베타용 프로젝트 → Settings → Environment Variables (프로젝트 생성 예정) |
| dev / prod (AWS, 보류) | SSM Parameter Store `/pbit/{env}/{키 이름}` (SecureString) | 빌드 시 주입 |
 
> 테스트 환경 값은 **로컬·운영과 다른 값**을 쓴다 (특히 `JWT_SECRET`, `DB_PASSWORD`). 베타도 테스트 환경과 다른 값을 쓴다.
>
> Parameter Store 값을 바꾸면 다시 배포해야 컨테이너에 적용된다 (`docs/ops/deploy.md` 3.1).
>
> Render·Vercel에서 값을 바꿀 때는 **칸을 완전히 비운 뒤** 붙여넣고, 저장 전에 전체 값이 들어갔는지 확인한다. 기존 값 옆에 붙어 들어가면 값이 망가져도 앱은 정상 기동해서 원인을 찾기 어렵다.
 
## 7. GitHub Secrets / Variables
 
| 이름 | 종류 | 쓰는 곳 | 상태 |
| --- | --- | --- | --- |
| Discord 알림 웹훅 | Secret | `.github/workflows/discord-notification.yml` | 사용 중 (정확한 이름은 해당 워크플로 파일 기준) |
| `AWS_DEPLOY_ROLE_ARN` | Variable | AWS 배포 (OIDC) | 예정 — 비밀값은 아님 |
 
- CI(`ci.yml`)는 Secrets를 쓰지 않는다. 더미 값만 사용.
- AWS 배포는 OIDC를 쓰므로 **AWS 액세스 키를 Secrets에 저장하지 않는다.**
- Secrets 추가·변경은 저장소 관리자만 가능하다. 추가하면 이 표도 같이 갱신한다.
 
## 8. 새 환경변수를 추가할 때
 
1. 해당 폴더의 `.env.example`에 **키 이름 + 더미 값** 추가 (배포 환경 전용 키는 제외하고, 1장처럼 표 아래에 전용 키라고 적는다)
2. 이 문서의 해당 표에 한 줄 추가
3. 필수 값이면 `ci.yml`에 더미 값 추가 (안 하면 CI가 실패한다)
4. 테스트 환경에 실제 값 등록 → 팀원에게 전달해야 하면 0장 2번을 따른다
5. PR 설명에 "환경변수 추가: `KEY_NAME`"이라고 적는다
 
