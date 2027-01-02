#!/bin/bash
# 베타 DB를 백업해 비공개 S3에 올린다. 베타 서버에서 실행한다 (KAN-136)
#
#   sudo ./backup.sh daily        매일 1회. pbit-backup.timer가 실행한다
#   sudo ./backup.sh pre-deploy   DB 마이그레이션이 있는 배포 직전에 직접 실행한다
#
# 비밀값은 이 프로세스의 환경변수로만 넘긴다. 백업 파일은 올린 뒤 서버에서 지운다
set -euo pipefail
umask 077

export AWS_REGION="${AWS_REGION:-ap-northeast-2}"
export PATH="$PATH:/snap/bin" # systemd로 실행하면 snap으로 설치한 aws를 찾지 못할 수 있다
PREFIX=/pbit/beta
PG_IMAGE=postgres:16-alpine # pg_dump는 DB(PostgreSQL 16)와 같거나 높은 버전이어야 한다

die() { echo "오류: $*" >&2; exit 1; }

KIND="${1:-}"
case "$KIND" in daily | pre-deploy) ;; *) die "daily 또는 pre-deploy를 넣어 주세요" ;; esac

exec 9> "${TMPDIR:-/var/tmp}/pbit-backup.lock"
flock -n 9 || die "다른 백업이 실행 중입니다"

param() {
  aws ssm get-parameter --name "$PREFIX/$1" --with-decryption --query Parameter.Value --output text
}
url=$(param SPRING_DATASOURCE_URL)
PGUSER=$(param SPRING_DATASOURCE_USERNAME)
PGPASSWORD=$(param SPRING_DATASOURCE_PASSWORD)
export PGUSER PGPASSWORD
case "$url" in jdbc:postgresql://*) ;; *) die "SPRING_DATASOURCE_URL 형식이 다릅니다" ;; esac

work=$(mktemp -d "${TMPDIR:-/var/tmp}/pbit-backup.XXXXXX")
trap 'rm -rf "$work"' EXIT
dump="$work/beta.dump"

# -e에 이름만 적으면 값이 명령 인자에 남지 않는다. 메모리는 백엔드가 쓸 몫을 남기도록 제한한다
pg() { docker run --rm -i --memory 256m -e PGUSER -e PGPASSWORD "$PG_IMAGE" "$@"; }

pg pg_dump --format=custom --no-owner --no-privileges --dbname "${url#jdbc:}" > "$dump" \
  || die "pg_dump가 실패했습니다"

# 올리기 전에 파일을 끝까지 읽어 보고, 스키마 이력 테이블이 들어 있는지 확인한다
pg pg_restore --file=/dev/null < "$dump" || die "백업 파일을 읽을 수 없습니다"
toc=$(pg pg_restore --list < "$dump")
grep -q 'TABLE DATA .*flyway_schema_history' <<< "$toc" \
  || die "백업에 flyway_schema_history가 없습니다. 연결한 DB가 맞는지 확인해 주세요"

# 같은 이름의 파일이 있으면 올리지 않는다. 서버 권한도 이 조건이 있는 업로드만 허용한다 (backup.tf)
account=$(aws sts get-caller-identity --query Account --output text)
key="$KIND/$(date -u +%Y-%m-%dT%H%M%SZ).dump"
aws s3api put-object --bucket "pbit-beta-backup-$account" --key "$key" --body "$dump" \
  --if-none-match '*' --checksum-algorithm SHA256 --expected-bucket-owner "$account" > /dev/null \
  || die "S3에 올리지 못했습니다"

echo "백업 완료: $key ($(wc -c < "$dump" | tr -d ' ') bytes)"
