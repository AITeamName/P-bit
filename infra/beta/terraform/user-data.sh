#!/bin/bash
# 첫 부팅 때 한 번 실행된다. 비밀값을 적지 않는다
# 결과 확인: sudo cloud-init status --long, /var/log/cloud-init-output.log
set -euo pipefail
export DEBIAN_FRONTEND=noninteractive

# 부팅 중에 고정 IP가 붙으면서 연결이 끊길 수 있어 실패하면 다시 시도한다
retry() {
  local i
  for i in {1..10}; do
    "$@" && return 0
    echo "retry $i: $*"
    sleep 15
  done
  return 1
}

retry apt-get update
retry apt-get install -y docker.io docker-compose-v2
systemctl enable --now docker

# ECR 로그인과 Parameter Store 읽기에 쓴다. 권한은 서버의 IAM 역할에서 받는다
retry snap install aws-cli --classic

docker --version
docker compose version
