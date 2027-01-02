# 베타 서버에서 root로 실행된다 (deploy.tf의 SSM 문서). Ubuntu의 sh로 실행되므로 bash 문법을 쓰지 않는다
# 두 겹 중괄호 자리에는 SSM이 커밋 번호(16진수 40자)와 루브릭 버전(v1.0 형식)을 넣는다. 다른 값은 SSM이 거절한다
set -eu
sha='{{ Sha }}'
rubric='{{ RubricVersion }}'
tmp=$(mktemp -d)
trap 'rm -rf "$tmp"' EXIT
curl -fsSL --retry 3 --max-time 120 -o "$tmp/src.tar.gz" "https://github.com/AITeamName/P-bit/archive/$sha.tar.gz"
mkdir -p /opt/pbit
tar -xzf "$tmp/src.tar.gz" -C /opt/pbit --strip-components=1 --wildcards '*/infra/beta'
/opt/pbit/infra/beta/scripts/deploy.sh "$sha" "$rubric"
