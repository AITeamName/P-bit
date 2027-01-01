# 배포 절차 — CI/CD 파이프라인과 롤백
 
> 담당: 클라우드(INFRA) · 최종 수정: 2027-01-01
> 인프라 구성은 `docs/dev/specs/architecture.md`, 환경변수는 `docs/ops/env.md` 참고.
 
| 단계 | 상태 |
| --- | --- |
| CI — 빌드·테스트 | ✅ 사용 중 |
| CD — 무료 테스트 환경 | ✅ 사용 중 (KAN-61) |
| CD — 베타 (AWS) | 🔨 구축 중 (KAN-132) |
| CD — 실서비스 (AWS) | ⏸ 보류 |
 
## 1. CI — 빌드·테스트 (사용 중)
 
**파일:** `.github/workflows/ci.yml`
**실행 시점:** `develop`·`main`으로 PR을 열거나 push할 때
 
```mermaid
flowchart LR
  C[changes<br/>바뀐 폴더 확인] --> B[backend<br/>gradlew build]
  C --> W[web<br/>npm ci → lint → build]
  C --> A[ai-server<br/>uv sync → ruff → mypy → pytest]
  B --> R{ci-result}
  W --> R
  A --> R
```
 
| job | 실행 조건 | 하는 일 |
| --- | --- | --- |
| `changes` | 항상 | `dorny/paths-filter`로 바뀐 파트 판단 |
| `backend` | `backend/**` 또는 `ci.yml` 변경 | Java 17 + postgres:16 서비스 컨테이너로 `./gradlew build` (컴파일 + 테스트). 실패 시 테스트 리포트 업로드(7일) |
| `web` | `frontend/web/**` 또는 `ci.yml` 변경 | `.nvmrc`의 Node 버전으로 `npm ci` → `lint` → `build`. npm 캐시 사용 |
| `ai-server` | `ai-server/**` 또는 `ci.yml` 변경 | `astral-sh/setup-uv`로 uv 설치(`.python-version`의 Python, uv 캐시 사용) → `uv sync --locked` → `ruff check` → `ruff format --check` → `mypy src` → `pytest -q`. 로컬 커밋 전 루틴과 같은 명령 (`ai-server/AGENTS.md` 1절) |
| `ci-result` | 항상 | 위 job 중 하나라도 실패·취소면 실패. **브랜치 보호의 필수 체크는 이 job 하나** |
 
**규칙**
- PR은 `ci-result` ✅ + 승인 2명이 있어야 머지된다 (Merge Commit만 허용).
- 내 파트가 안 바뀌어 job이 `Skipped`로 뜨는 것은 정상이다.
- CI에는 더미 값만 쓴다. 실제 비밀값은 넣지 않는다.
- 같은 브랜치에 새 커밋이 오면 이전 실행은 자동 취소된다.
 
**추가 예정**
- `frontend/extension/` 코드가 생기면 job 추가 (`ci.yml` 안 주석 참고)
- 주의: `discord-notification.yml`이 워크플로 이름 `CI`에 의존하므로 `name: CI`를 바꾸지 않는다.
 
## 2. CD — 무료 테스트 환경 (사용 중, KAN-61)
 
두 서비스 모두 GitHub 저장소를 연결하면 **브랜치에 push될 때 자동 배포**된다. 별도 워크플로 파일이 필요 없다.
 
| 대상 | 배포 트리거 | 빌드 위치 |
| --- | --- | --- |
| 웹 (Vercel) | `develop` push | Root Directory `frontend/web`, `npm run build` |
| 백엔드 (Render) | `develop` push | `backend/` Dockerfile |
| DB (Neon) | 배포 없음 | Flyway가 Spring 기동 시 마이그레이션 실행 |
 
> 배포 브랜치는 `develop`이다. Vercel·Render 계정은 클라우드(INFRA)가 관리한다 (KAN-61).

### 백엔드(Render) 서비스 설정

| 항목 | 값 |
| --- | --- |
| Language | Docker |
| Region | Singapore (Neon DB와 같은 지역) |
| Root Directory | `backend` |
| Dockerfile Path | `backend/Dockerfile` |
| Health Check Path | `/actuator/health` (로그인 없이 접근 가능, 서버 준비 여부 확인용) |
| Instance | Free (0.1 CPU, 512MB). 사용이 없으면 잠든다. 잠든 뒤 첫 요청은 기동에 약 2~3분 걸리고, 그동안 `/api` 요청은 JSON 대신 Render 기동 화면(HTML)이나 시간 초과를 받는다 |
| 환경변수 | Render → Environment. 키 목록은 `docs/ops/env.md` 1장. 값을 바꾸면 **Save and deploy**로 재시작해야 적용된다 |
 
### 롤백
 
| 대상 | 방법 |
| --- | --- |
| 웹 | Vercel 대시보드 → Deployments → 이전 배포 선택 → Promote / Instant Rollback |
| 백엔드 | Render 대시보드 → Events/Deploys → 이전 배포에서 Rollback |
| 코드 자체 | 문제 커밋을 `git revert`하는 PR → 머지되면 자동 재배포 |
| DB | 아래 4장 참고 |
 
## 3. CD — AWS

### 3.1 베타 (구축 중, KAN-132)

베타는 **수동으로 배포**한다. `develop`에 머지해도 베타 서버는 바뀌지 않는다. 서버 구성은 `architecture.md` 2.3 베타 구성을 따른다.

- **배포 기준 브랜치 (제안, 팀 확인 필요):** `develop`에 머지된 커밋 중 하나를 골라 배포한다.
- **이미지 태그:** 배포하는 커밋의 SHA를 쓴다.

| 순서 | 하는 일 |
| --- | --- |
| 1 | 배포할 커밋의 `ci-result`가 ✅인지 확인한다 |
| 2 | 새 Flyway 마이그레이션이 있으면 베타 DB를 `pg_dump`로 백업한다. 첫 배포는 DB가 비어 있어 제외한다 |
| 3 | 백엔드·AI 서버 이미지를 `linux/amd64`로 빌드해 **ECR**에 올린다 |
| 4 | SSM Session Manager로 서버에 접속해 이미지를 받고 컨테이너를 다시 띄운다. 환경변수는 이때 Parameter Store에서 읽는다 |
| 5 | `/actuator/health`가 정상인지 확인한다. AI 서버는 `GET /v1/rubric/version`이 200이고 `rubric_version`이 이번에 배포하려는 루브릭 버전과 같은지 확인한다 (루브릭을 읽지 못하면 `/health`가 200이어도 이 요청은 503) |

- **환경변수 변경:** Parameter Store 값을 바꾼 뒤 4번을 다시 해야 적용된다.
- **롤백:** 직전 정상 커밋의 SHA로 4·5번을 다시 한다. DB 마이그레이션은 되돌아가지 않는다 (4장).
  - 배포할 때 Parameter Store 값도 바꿨다면 먼저 이전 값으로 되돌린다. 특히 `RUBRIC_VERSION`은 이미지에 포함된 루브릭과 같아야 한다 (`docs/ops/env.md` 2장).
- **예정:** 2~5번을 GitHub Actions 수동 실행(`deploy.yml`)으로 바꾼다. DB 자동 백업도 추가한다 (4장).

### 3.2 실서비스 (보류)
 
실서비스 구성(`architecture.md` 2.3)을 다시 검토한 뒤 `.github/workflows/deploy.yml`에 추가한다. LLM 공급자는 Anthropic으로 확정했다 (`architecture.md` 2.3). 설계는 클라우드 기술기획서 V0.3 3.2 기준.
 
1. `main` 머지 시 Spring·FastAPI Docker 이미지를 빌드해 **ECR**에 올린다. AWS 로그인은 **GitHub OIDC 역할**로 하고 액세스 키를 저장하지 않는다.
2. 이미지 태그는 **커밋 SHA**로 고정한다. FastAPI 이미지에 포함된 루브릭 YAML은 태그(커밋)로 추적하고, 실제 사용 버전은 `RUBRIC_VERSION`과 응답 `meta.rubric_version`으로 확인한다. 두 값이 다르면 배포하지 않는다.
3. prod 배포 전 **RDS 수동 스냅샷**을 먼저 만든다.
4. **SSM Run Command**로 EC2에서 `docker compose pull && docker compose up -d` 실행.
5. 웹은 빌드 결과를 S3에 올리고 CloudFront 캐시를 무효화한다.
6. 익스텐션은 Chrome Web Store 심사 기간을 배포 일정에 포함한다.
 
#### 롤백
 
- **앱:** 직전 정상 이미지 태그(커밋 SHA)를 지정해 같은 SSM 명령으로 다시 `up -d`.
- **웹:** 직전 빌드를 S3에 다시 올리고 캐시 무효화.
- 롤백 명령은 배포 워크플로와 함께 미리 만들어 두고, 파일럿 전 1회 리허설한다.
 
## 4. DB 마이그레이션과 롤백 원칙
 
- Flyway는 **앞으로만** 간다. 이미 적용된 `V*.sql` 파일은 수정하지 않는다. 되돌릴 때는 되돌리는 내용의 새 마이그레이션(`V{n+1}__...sql`)을 만든다.
- 앱을 이전 버전으로 롤백할 때, 새 마이그레이션이 이미 적용됐다면 이전 앱이 새 스키마에서 동작하는지 먼저 확인한다.
- 데이터가 손상된 경우:
  - 테스트 환경·베타(Neon): 시점 복원 기능 사용. 무료 플랜은 최근 6시간까지만 복원 가능 (2026-11 공식 문서 기준). 베타에서 6시간이 지난 사고는 아래 백업 파일로 복원한다.
  - AWS(RDS): PITR로 **새 인스턴스**를 복원한 뒤 접속 정보를 교체한다. 기존 인스턴스는 확인 후 삭제.
- **베타 DB 백업 (구축 예정):** 매일 1회, 그리고 새 마이그레이션이 있는 배포 직전에 `pg_dump`로 백업해 비공개 S3에 14일 보관한다.
  - 베타 종료 시점의 백업 1개는 결과 분석이 끝날 때까지 보관했다가 삭제한다.
 
## 5. 배포 체크리스트
 
- [ ] `ci-result` ✅ 확인 후 머지
- [ ] 새 환경변수가 생겼다면 `docs/ops/env.md`와 배포 환경 설정에 같이 추가
- [ ] 새 Flyway 마이그레이션이 있다면 백엔드 담당에게 확인
- [ ] 배포 후 웹 접속 + `/actuator/health` 확인
- [ ] 문제 시 2·3장 롤백 절차 → 팀 채널에 공유
 
