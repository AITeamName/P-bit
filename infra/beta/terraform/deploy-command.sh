# 베타 서버에서 root로 실행된다 (deploy.tf의 SSM 문서). Ubuntu의 sh로 실행되므로 bash 문법을 쓰지 않는다
# 두 겹 중괄호 자리에는 SSM이 커밋 번호를 넣는다 (16진수 40자만 허용)
set -eu
sha='{{ Sha }}'
tmp=$(mktemp -d)
trap 'rm -rf "$tmp"' EXIT
curl -fsSL --retry 3 --max-time 120 -o "$tmp/src.tar.gz" "https://github.com/AITeamName/P-bit/archive/$sha.tar.gz"
mkdir -p /opt/pbit
tar -xzf "$tmp/src.tar.gz" -C /opt/pbit --strip-components=1 --wildcards '*/infra/beta'
/opt/pbit/infra/beta/scripts/deploy.sh "$sha"
