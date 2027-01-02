# 베타 DB 백업 (`infra/beta/backup`)

> 담당: 클라우드(INFRA) · KAN-136

| 파일 | 하는 일 |
| --- | --- |
| `backup.sh` | `pg_dump`로 백업하고, 파일을 확인한 뒤 S3에 올림 |
| `pbit-backup.service` · `pbit-backup.timer` | 매일 04:00(한국 시간)에 `backup.sh daily` 실행 |
| `../terraform/backup.tf` | 비공개 S3 버킷, 14일 뒤 자동 삭제, 서버의 업로드 권한(덮어쓰기 불가) |

| S3 위치 | 내용 | 보관 |
| --- | --- | --- |
| `daily/` | 매일 1회 | 14일 |
| `pre-deploy/` | DB 마이그레이션이 있는 배포 직전 | 14일 |
| `keep/` | 베타 종료 시점 백업 1개 | 결과 분석이 끝나면 직접 삭제 |

백업에는 회원 정보와 사용자가 입력한 프롬프트 원문이 들어 있다. 내려받은 파일은 공유하지 않고, 쓴 뒤 바로 지운다.

## 1. 서버에 설치

버킷을 만들고(`terraform apply`) `/opt/pbit`에 저장소 파일을 받은 뒤, Session Manager로 접속해 실행한다.

```bash
sudo cp /opt/pbit/infra/beta/backup/pbit-backup.{service,timer} /etc/systemd/system/
sudo systemctl daemon-reload
sudo systemctl enable --now pbit-backup.timer
sudo systemctl start pbit-backup.service      # 바로 한 번 실행해 확인
journalctl -u pbit-backup.service -n 20 --no-pager
systemctl list-timers pbit-backup.timer       # 다음 실행 시각
```

## 2. 배포 직전 백업

새 DB 마이그레이션이 있는 배포는 `deploy.sh`보다 먼저 실행한다. 실패하면 배포하지 않는다.
첫 배포는 DB가 비어 있어 백업할 것이 없다.

```bash
sudo /opt/pbit/infra/beta/backup/backup.sh pre-deploy
```

## 3. 복구 확인

서버는 백업을 읽을 수 없다. 담당자 컴퓨터에서 임시 DB에 복구해 확인한다.

```bash
export AWS_PROFILE=pbit AWS_REGION=ap-northeast-2
BUCKET="pbit-beta-backup-$(aws sts get-caller-identity --query Account --output text)"
aws s3 ls "s3://$BUCKET/daily/"
DIR=$(mktemp -d)
aws s3 cp "s3://$BUCKET/daily/<파일 이름>" "$DIR/beta.dump"

docker run -d --name pbit-restore -e POSTGRES_HOST_AUTH_METHOD=trust --network none postgres:16-alpine
until docker exec pbit-restore pg_isready -h 127.0.0.1 -U postgres; do sleep 1; done
docker exec -i pbit-restore pg_restore -U postgres -d postgres --no-owner --exit-on-error < "$DIR/beta.dump"
# 테이블별 행 수
docker exec pbit-restore psql -U postgres -Atc "select table_name, (xpath('/row/c/text()', query_to_xml(format('select count(*) as c from %I.%I', table_schema, table_name), false, true, '')))[1] from information_schema.tables where table_schema = 'public' and table_type = 'BASE TABLE' order by 1"

docker rm -fv pbit-restore && rm -r "$DIR"
```

실제 장애 때는 새 Neon 브랜치나 프로젝트에 같은 `pg_restore` 명령으로 복구한 뒤, `SPRING_DATASOURCE_*` 값을 바꾸고 다시 배포한다. 운영 중인 DB에 바로 덮어쓰지 않는다.

마이그레이션 문제로 `pre-deploy/` 백업을 복구했다면, 그 배포 직전 커밋의 SHA로 배포한다. 최신 커밋을 배포하면 문제가 된 마이그레이션이 다시 실행된다.

## 4. 베타 종료 시점 백업 보관

```bash
aws s3 cp "s3://$BUCKET/daily/<파일 이름>" "s3://$BUCKET/keep/<파일 이름>"
```
