# 베타 배포 스크립트 (`infra/beta/scripts`)

> 담당: 클라우드(INFRA) · KAN-132
> 환경변수 설명은 `docs/ops/env.md`, 컨테이너 구성은 `infra/beta/docker-compose.yml`이 기준이다.

| 파일 | 실행하는 곳 | 하는 일 |
| --- | --- | --- |
| `set-parameter.sh` | 담당자 컴퓨터 | 환경변수를 Parameter Store `/pbit/beta/`에 등록 (SecureString) |
| `deploy.sh` | 베타 서버 | 값을 읽어 컨테이너 실행. 비밀값 파일을 만들지 않음 |

## 1. 값 등록

```bash
aws login --profile pbit --region ap-northeast-2
cd infra/beta/scripts
./set-parameter.sh --generate JWT_SECRET
./set-parameter.sh --generate AI_INTERNAL_TOKEN
./set-parameter.sh LLM_API_KEY    # 값을 물어본다. 명령 뒤에 값을 적지 않는다
./set-parameter.sh --check        # 빠진 필수 키 확인
```

- DB는 베타 전용 Neon 프로젝트의 direct 연결(pooling off) 주소를 쓴다.
- 값을 바꾼 뒤에는 `deploy.sh`를 다시 실행해야 컨테이너에 반영된다.

## 2. 이미지 올리기

서버는 `linux/amd64`다. Apple Silicon Mac에서는 `--platform`을 빼면 서버에서 실행되지 않는다.
`--provenance=false`를 빼면 이미지 하나가 ECR에서 여러 개로 세어져, 최근 10개 보관 규칙이 예상보다 빨리 지운다.

```bash
# 저장소 루트에서 실행한다. 커밋하지 않은 변경이 없어야 한다
export AWS_PROFILE=pbit AWS_REGION=ap-northeast-2
SHA=$(git rev-parse HEAD)
REGISTRY="$(aws sts get-caller-identity --query Account --output text).dkr.ecr.$AWS_REGION.amazonaws.com"
aws ecr get-login-password | docker login --username AWS --password-stdin "$REGISTRY"
docker build --platform linux/amd64 --provenance=false -t "$REGISTRY/pbit-backend:$SHA" --push backend
docker build --platform linux/amd64 --provenance=false -t "$REGISTRY/pbit-ai:$SHA" --push ai-server
```

## 3. 서버에서 실행

Session Manager로 접속해 실행한다. `<SHA>`는 2번에서 올린 커밋이다.

```bash
sudo mkdir -p /opt/pbit
curl -fsSL https://github.com/AITeamName/P-bit/archive/<SHA>.tar.gz \
  | sudo tar -xz -C /opt/pbit --strip-components=1 --wildcards '*/infra/beta'
sudo /opt/pbit/infra/beta/scripts/deploy.sh <SHA> <루브릭 버전>   # 예: v1.0
```

- 루브릭 버전은 꼭 넣는다. Parameter Store의 `RUBRIC_VERSION`과 다르거나 새 이미지에서 읽을 수 없으면 컨테이너를 바꾸기 전에 멈춘다.
- Nginx는 `nginx/default.conf`가 바뀐 배포에서만 다시 만든다. 이때 처리 중인 요청이 끊길 수 있다.
- 마지막 상태 확인에서 오류로 끝나면 컨테이너는 이미 바뀐 상태다. 원인을 고쳐 다시 배포하거나 롤백한다.
- 롤백은 직전 정상 커밋의 SHA로 같은 명령을 실행한다. DB 마이그레이션은 되돌아가지 않는다.
- `docker inspect`와 `docker compose config`는 비밀값을 화면에 보여 준다. 결과를 공유하지 않는다.
