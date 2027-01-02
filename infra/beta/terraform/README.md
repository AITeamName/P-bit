# 베타 서버 인프라 (`infra/beta/terraform`)

> 담당: 클라우드(INFRA) · KAN-131
> 서버 구성의 기준은 `docs/dev/specs/architecture.md` > `베타 구성`이다.

| 파일 | 만드는 것 |
| --- | --- |
| `main.tf` | 보안 그룹(80 · 443), EC2(t3.small · 20GB 암호화), 고정 IP |
| `iam.tf` | 서버용 IAM 역할 |
| `ecr.tf` | 이미지 저장소 `pbit-backend` · `pbit-ai` (최근 10개만 보관) |
| `deploy.tf` · `deploy-command.sh` | GitHub Actions 배포 권한(OIDC 역할)과 서버에서 실행할 배포 명령 (KAN-138) |
| `user-data.sh` | 첫 부팅 때 Docker · Compose · AWS CLI 설치 |

## 실행

```bash
aws login --profile pbit --region ap-northeast-2
cd infra/beta/terraform
terraform init
terraform plan -out=beta.tfplan   # 만들 자원을 먼저 확인한다
terraform apply beta.tfplan       # 여기서부터 요금이 생긴다
```

## 서버 접속

SSH는 열지 않는다. AWS 콘솔의 Session Manager나 아래 명령을 쓴다 (Session Manager 플러그인 필요).

```bash
aws ssm start-session --profile pbit --region ap-northeast-2 --target "$(terraform output -raw instance_id)"
```

## GitHub Actions 배포 연결

`deploy.tf`를 적용한 뒤 한 번만 한다. 저장소가 Public이라 계정 번호와 서버 ID는 시크릿에 넣는다.

```bash
terraform output -raw deploy_role_arn | gh secret set AWS_DEPLOY_ROLE_ARN -R AITeamName/P-bit
terraform output -raw instance_id | gh secret set BETA_INSTANCE_ID -R AITeamName/P-bit
```

## 주의

- 상태 파일(`terraform.tfstate`)은 실행한 사람의 컴퓨터에만 있고 저장소에 올리지 않는다. 다른 컴퓨터에서 실행하면 자원을 새로 만들려고 하므로 `apply`는 담당자 한 명만 한다.
- 비밀값은 Terraform 파일이나 변수에 넣지 않는다. 상태 파일에 그대로 남기 때문이다 (등록 방법은 KAN-132).
- 서버는 삭제 방지가 켜져 있다. 지우려면 `disable_api_termination`을 먼저 `false`로 바꿔 적용한다.
