# 베타 서버(EC2 1대)와 네트워크 (KAN-131)
# 구성 기준: docs/dev/specs/architecture.md > 베타 구성

data "aws_caller_identity" "current" {}

# ---------- 네트워크 ----------

data "aws_vpc" "default" {
  default = true
}

data "aws_subnet" "default" {
  vpc_id            = data.aws_vpc.default.id
  availability_zone = var.availability_zone
  default_for_az    = true
}

# 80·443만 연다. 22(SSH)·8080·8001은 추가하지 않는다. 서버 접속은 SSM Session Manager로 한다
resource "aws_security_group" "beta" {
  name        = "pbit-beta"
  description = "P-bit beta server: HTTP and HTTPS only"
  vpc_id      = data.aws_vpc.default.id
}

resource "aws_vpc_security_group_ingress_rule" "web" {
  for_each = { http = 80, https = 443 }

  security_group_id = aws_security_group.beta.id
  description       = each.key
  cidr_ipv4         = "0.0.0.0/0"
  ip_protocol       = "tcp"
  from_port         = each.value
  to_port           = each.value
}

# 나가는 요청: Neon(5432), LLM API, ECR, SSM, 패키지 설치
resource "aws_vpc_security_group_egress_rule" "all" {
  security_group_id = aws_security_group.beta.id
  cidr_ipv4         = "0.0.0.0/0"
  ip_protocol       = "-1"
}

# ---------- 서버 ----------

data "aws_ssm_parameter" "ubuntu" {
  name = "/aws/service/canonical/ubuntu/server/24.04/stable/current/amd64/hvm/ebs-gp3/ami-id"
}

resource "aws_instance" "beta" {
  ami                     = data.aws_ssm_parameter.ubuntu.insecure_value
  instance_type           = var.instance_type
  subnet_id               = data.aws_subnet.default.id
  vpc_security_group_ids  = [aws_security_group.beta.id]
  iam_instance_profile    = aws_iam_instance_profile.beta.name
  user_data               = file("${path.module}/user-data.sh")
  disable_api_termination = true # 실수로 서버를 삭제하지 못하게 한다

  metadata_options {
    http_endpoint = "enabled"
    http_tokens   = "required" # IMDSv2 필수
    # 1이면 컨테이너 안에서는 서버의 IAM 권한을 가져올 수 없다
    http_put_response_hop_limit = 1
  }

  # T3 기본값과 같다. CPU를 오래 많이 쓰면 추가 요금이 생길 수 있다 (비용 알림으로 확인)
  credit_specification {
    cpu_credits = "unlimited"
  }

  root_block_device {
    volume_type = "gp3"
    volume_size = 20
    encrypted   = true
  }

  tags        = { Name = "pbit-beta" }
  volume_tags = { Name = "pbit-beta" }

  lifecycle {
    # 새 Ubuntu 이미지가 나오거나 설치 스크립트를 고쳐도 운영 중인 서버를 다시 만들거나 끄지 않는다
    ignore_changes = [ami, user_data]
  }

  # 첫 부팅 때 SSM 접속이 바로 되도록 권한을 먼저 붙인다
  depends_on = [aws_iam_role_policy.beta]
}

# 고정 IP. 서버를 껐다 켜도 주소가 바뀌지 않는다
resource "aws_eip" "beta" {
  domain   = "vpc"
  instance = aws_instance.beta.id
  tags     = { Name = "pbit-beta" }
}
