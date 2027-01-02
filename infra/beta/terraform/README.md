# 베타 서버 인프라 (`infra/beta/terraform`)

> 담당: 클라우드(INFRA) · KAN-131
> 서버 구성의 기준은 `docs/dev/specs/architecture.md` > `베타 구성`이다.

| 파일 | 만드는 것 |
| --- | --- |
| `main.tf` | 보안 그룹(80 · 443), EC2(t3.small · 20GB 암호화), 고정 IP |
| `iam.tf` | 서버용 IAM 역할 |
| `ecr.tf` | 이미지 저장소 `pbit-backend` · `pbit-ai` (최근 10개만 보관) |
| `backup.tf` | DB 백업 버킷 (KAN-136) |
| `state.tf` · `backend.tf` | Terraform 상태 파일 버킷과 저장 위치 (KAN-136) |
| `user-data.sh` | 첫 부팅 때 Docker · Compose · AWS CLI 설치 |

## 실행

```bash
aws login --profile pbit --region ap-northeast-2
cd infra/beta/terraform
ACCOUNT=$(aws sts get-caller-identity --profile pbit --query Account --output text)
terraform init -backend-config="bucket=pbit-beta-tfstate-$ACCOUNT"
terraform plan -out=beta.tfplan   # 만들 자원을 먼저 확인한다
terraform apply beta.tfplan       # 여기서부터 요금이 생긴다
```

## 서버 접속

SSH는 열지 않는다. AWS 콘솔의 Session Manager나 아래 명령을 쓴다 (Session Manager 플러그인 필요).

```bash
aws ssm start-session --profile pbit --region ap-northeast-2 --target "$(terraform output -raw instance_id)"
```

## 주의

- 상태 파일은 비공개 S3 버킷에 두고 저장소에는 올리지 않는다. 잘못 바뀌면 버킷의 이전 버전(90일 보관)으로 되돌린다.
- 한 사람이 `apply`하는 동안 다른 사람의 실행은 잠금 오류로 멈춘다. 그래도 `apply`는 담당자가 `plan` 결과를 확인한 뒤에만 한다.
- 비밀값은 Terraform 파일이나 변수에 넣지 않는다. 상태 파일에 그대로 남기 때문이다 (등록 방법은 KAN-132).
- 서버는 삭제 방지가 켜져 있다. 지우려면 `disable_api_termination`을 먼저 `false`로 바꿔 적용한다.
