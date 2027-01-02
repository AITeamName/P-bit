#!/bin/bash
# 베타 서버에서 실행하는 배포 스크립트 (KAN-132)
# Parameter Store의 값을 읽어 이 프로세스의 환경변수로만 넘긴다. 서버에 비밀값 파일을 만들지 않는다
#
#   sudo ./deploy.sh <이미지 태그(커밋 SHA)> <배포하려는 루브릭 버전>
#
# 루브릭 버전(예: v1.0)이 Parameter Store의 RUBRIC_VERSION과 다르면 배포하지 않는다
# 롤백: 직전 정상 커밋의 SHA로 다시 실행한다
set -euo pipefail

export AWS_REGION="${AWS_REGION:-ap-northeast-2}"
PREFIX=/pbit/beta
TAG="${1:-}"
EXPECTED_RUBRIC="${2:-}"

die() { echo "오류: $*" >&2; exit 1; }

[[ "$TAG" =~ ^[0-9a-f]{7,40}$ ]] || die "이미지 태그(커밋 SHA)를 넣어 주세요"
[ -n "$EXPECTED_RUBRIC" ] || die "배포하려는 루브릭 버전을 넣어 주세요 (예: v1.0)"
cd "$(dirname "${BASH_SOURCE[0]}")/.."
[ -f docker-compose.yml ] || die "docker-compose.yml이 없습니다: $PWD"
# .env가 있으면 로컬용 설정이 섞일 수 있고, 서버에는 비밀값 파일을 두지 않는다
[ ! -e .env ] || die ".env를 지운 뒤 다시 실행해 주세요: $PWD/.env"

params=$(aws ssm get-parameters-by-path --path "$PREFIX/" --with-decryption \
  --query 'Parameters[].[Name,Value]' --output text)
[ -n "$params" ] || die "$PREFIX 아래에 등록된 값이 없습니다"
count=0
while IFS=$'\t' read -r name value; do
  key="${name#"$PREFIX"/}"
  [[ "$key" =~ ^[A-Z][A-Z0-9_]*$ ]] || die "키 이름 형식이 다릅니다: $name"
  export "$key=$value"
  count=$((count + 1))
done <<< "$params"
unset params value
echo "Parameter Store에서 값 ${count}개를 읽었습니다"
if [ "$EXPECTED_RUBRIC" != "${RUBRIC_VERSION:-}" ]; then
  die "RUBRIC_VERSION이 다릅니다. 배포하려는 버전: $EXPECTED_RUBRIC, Parameter Store: ${RUBRIC_VERSION:-없음}"
fi

# ECR 로그인 정보는 임시 폴더에만 두고 끝나면 지운다
DOCKER_CONFIG=$(mktemp -d)
export DOCKER_CONFIG
trap 'rm -rf "$DOCKER_CONFIG"' EXIT

account=$(aws sts get-caller-identity --query Account --output text)
registry="$account.dkr.ecr.$AWS_REGION.amazonaws.com"
export BACKEND_IMAGE="$registry/pbit-backend:$TAG"
export AI_IMAGE="$registry/pbit-ai:$TAG"
aws ecr get-login-password | docker login --username AWS --password-stdin "$registry" > /dev/null

# docker-compose.yml의 nginx 라벨에 들어간다. 설정 파일이 바뀐 배포에서만 Nginx가 다시 만들어진다
NGINX_CONF_SHA256=$(sha256sum nginx/default.conf | cut -d' ' -f1)
export NGINX_CONF_SHA256

compose() { docker compose -f docker-compose.yml "$@"; }
compose pull --quiet

# Nginx 설정에 오류가 있으면 실행 중인 컨테이너를 건드리기 전에 멈춘다
compose run --rm --no-deps -T nginx nginx -t -q || die "nginx/default.conf에 오류가 있습니다"

# AI 서버는 루브릭을 읽지 못해도 기동하므로, 실행 중인 컨테이너를 바꾸기 전에 새 이미지로 읽어 본다
compose run --rm --no-deps -T ai-server python -c '
import os
from src.services.rubric import load_rubric
load_rubric(os.environ["RUBRIC_VERSION"])
' < /dev/null || die "새 이미지에서 루브릭을 읽지 못했습니다 (RUBRIC_VERSION=$RUBRIC_VERSION)"

if ! compose up -d --wait --wait-timeout 240 --remove-orphans; then
  compose ps
  die "컨테이너가 정상 상태가 되지 않았습니다. docker logs <컨테이너 이름>으로 확인해 주세요"
fi
compose ps

# DB 연결까지 포함한 상태. 배포할 때 한 번만 부른다 (계속 부르면 Neon 무료 사용 시간을 쓴다)
# Nginx를 거치면 HTTPS로 넘기는 301도 성공으로 보이므로 백엔드를 직접 부른다
compose exec -T backend curl -fsS --retry 5 --retry-delay 2 --retry-all-errors --max-time 30 \
  http://127.0.0.1:8080/actuator/health < /dev/null > /dev/null || die "/actuator/health가 정상이 아닙니다"

# AI 서버는 루브릭을 읽지 못해도 /health가 200이라 따로 확인한다.
# 백엔드와 같은 경로(AI 앞 Nginx)로 부르고, 토큰은 컨테이너 안의 환경변수를 쓴다.
# Nginx는 바뀐 컨테이너 주소를 10초마다 다시 찾으므로 그동안은 다시 시도한다
rubric=$(compose exec -T ai-server python -c '
import json, os, time, urllib.request
request = urllib.request.Request(
    "http://nginx:8081/v1/rubric/version",
    headers={"X-Internal-Token": os.environ["AI_INTERNAL_TOKEN"]},
)
for attempt in range(10):
    try:
        print(json.load(urllib.request.urlopen(request, timeout=10))["rubric_version"])
        break
    except OSError:
        if attempt == 9:
            raise
        time.sleep(3)
' < /dev/null 2> /dev/null) || die "AI 서버가 루브릭을 읽지 못했습니다 (RUBRIC_VERSION=${RUBRIC_VERSION:-없음}). AI 서버 컨테이너 로그를 확인해 주세요"
[ "$rubric" = "${RUBRIC_VERSION:-}" ] || die "AI 서버의 루브릭 버전이 다릅니다: $rubric"
echo "배포 완료: $TAG (루브릭 $rubric)"
