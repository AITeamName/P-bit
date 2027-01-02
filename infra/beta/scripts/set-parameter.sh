#!/bin/bash
# 베타 환경변수를 Parameter Store(/pbit/beta/키이름)에 등록한다. 담당자 컴퓨터에서 실행한다 (KAN-132)
# 값은 화면, 명령 기록, 파일에 남기지 않는다. 키 설명: docs/ops/env.md
#
#   ./set-parameter.sh KEY              값을 입력받아 등록한다 (비밀값은 입력해도 화면에 보이지 않는다)
#   ./set-parameter.sh --generate KEY   임의의 값을 만들어 등록한다 (JWT_SECRET, AI_INTERNAL_TOKEN)
#   ./set-parameter.sh --check          등록한 키 이름과 빠진 필수 키를 보여 준다
set -euo pipefail

export AWS_PROFILE="${AWS_PROFILE:-pbit}"
export AWS_REGION="${AWS_REGION:-ap-northeast-2}"
PREFIX=/pbit/beta

# 필수 키는 infra/beta/docker-compose.yml에서 ${KEY:?}로 받는 값이다 (이미지 주소 제외)
REQUIRED="SPRING_PROFILES_ACTIVE SPRING_DATASOURCE_URL SPRING_DATASOURCE_USERNAME SPRING_DATASOURCE_PASSWORD
JWT_SECRET GOOGLE_CLIENT_ID GOOGLE_CLIENT_SECRET WEB_ORIGIN AI_INTERNAL_TOKEN RUBRIC_VERSION
LLM_API_KEY LLM_MODEL_JUDGE LLM_MODEL_ANSWER"
OPTIONAL="GOOGLE_REDIRECT_URI EXTENSION_ORIGIN LLM_TIMEOUT_JUDGE_SEC LLM_TIMEOUT_ANSWER_SEC LLM_MAX_RETRY LOG_LEVEL"
SECRET="SPRING_DATASOURCE_PASSWORD JWT_SECRET GOOGLE_CLIENT_SECRET AI_INTERNAL_TOKEN LLM_API_KEY"
GENERATED="JWT_SECRET AI_INTERNAL_TOKEN"

die() { echo "오류: $*" >&2; exit 1; }
# contains "목록" 키
contains() { local k; for k in $1; do [ "$k" = "$2" ] && return 0; done; return 1; }

# 표준 입력으로 값을 받는다. 명령 인자로 넘기면 실행 중인 프로세스 목록에 값이 보인다
put() {
  aws ssm put-parameter --name "$PREFIX/$1" --type SecureString --tier Standard \
    --value file:///dev/stdin "${@:2}" --query Version --output text
}

check() {
  local names key missing=0
  names=$(aws ssm get-parameters-by-path --path "$PREFIX/" --query 'Parameters[].Name' --output text)
  names=$(echo "$names" | tr '\t' '\n' | sed "s|^$PREFIX/||")
  for key in $REQUIRED; do
    if contains "$names" "$key"; then echo "등록됨  $key"; else echo "없음    $key (필수)"; missing=1; fi
  done
  for key in $OPTIONAL; do
    if contains "$names" "$key"; then echo "등록됨  $key (선택)"; fi
  done
  return "$missing"
}

[ $# -ge 1 ] || die "키 이름이 없습니다. 사용법은 파일 위쪽 설명을 보세요"

case "$1" in
  --check)
    check
    ;;
  --generate)
    key="${2:-}"
    contains "$GENERATED" "$key" || die "임의 값을 만들 수 있는 키: $GENERATED"
    # 이미 있으면 실패한다. 실수로 바꾸면 로그인이 풀리거나 두 서버의 토큰이 어긋난다
    # Windows Git Bash의 openssl은 줄 끝에 \r도 붙인다
    version=$(openssl rand -hex 32 | tr -d '\r\n' | put "$key")
    echo "$key 등록 (버전 $version)"
    ;;
  *)
    key="$1"
    contains "$REQUIRED $OPTIONAL" "$key" || die "모르는 키입니다: $key"
    if contains "$SECRET" "$key"; then
      read -rsp "$key 값 (화면에 보이지 않음): " value; echo
    else
      read -rp "$key 값: " value
    fi
    [ -n "$value" ] || die "값이 비어 있습니다"
    case "$value" in *[[:space:]]*) die "값에 공백이나 줄바꿈이 있습니다. 다시 복사해 주세요" ;; esac
    version=$(printf '%s' "$value" | put "$key" --overwrite)
    echo "$key 등록 (버전 $version, 길이 ${#value}자)"
    ;;
esac
