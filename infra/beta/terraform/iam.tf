# 서버에 붙이는 IAM 역할. 액세스 키를 서버에 저장하지 않는다

data "aws_iam_policy_document" "assume" {
  statement {
    actions = ["sts:AssumeRole"]
    principals {
      type        = "Service"
      identifiers = ["ec2.amazonaws.com"]
    }
  }
}

resource "aws_iam_role" "beta" {
  name               = "pbit-beta-ec2"
  assume_role_policy = data.aws_iam_policy_document.assume.json
}

resource "aws_iam_instance_profile" "beta" {
  name = "pbit-beta-ec2"
  role = aws_iam_role.beta.name
}

data "aws_iam_policy_document" "beta" {
  # SSM 접속(Session Manager)과 원격 명령(Run Command)
  # AWS 관리형 정책 AmazonSSMManagedInstanceCore는 계정의 모든 Parameter Store 값을 읽을 수 있어 쓰지 않는다
  statement {
    sid = "SsmAgent"
    actions = [
      "ssm:DescribeAssociation",
      "ssm:DescribeDocument",
      "ssm:GetDeployablePatchSnapshotForInstance",
      "ssm:GetDocument",
      "ssm:GetManifest",
      "ssm:ListAssociations",
      "ssm:ListInstanceAssociations",
      "ssm:PutComplianceItems",
      "ssm:PutConfigurePackageResult",
      "ssm:PutInventory",
      "ssm:UpdateAssociationStatus",
      "ssm:UpdateInstanceAssociationStatus",
      "ssm:UpdateInstanceInformation",
      "ssmmessages:CreateControlChannel",
      "ssmmessages:CreateDataChannel",
      "ssmmessages:OpenControlChannel",
      "ssmmessages:OpenDataChannel",
      "ec2messages:AcknowledgeMessage",
      "ec2messages:DeleteMessage",
      "ec2messages:FailMessage",
      "ec2messages:GetEndpoint",
      "ec2messages:GetMessages",
      "ec2messages:SendReply",
    ]
    resources = ["*"]
  }

  # 비밀값은 /pbit/beta/ 아래만 읽는다 (등록은 KAN-132)
  statement {
    sid     = "ReadBetaParameters"
    actions = ["ssm:GetParameter", "ssm:GetParameters", "ssm:GetParametersByPath"]
    resources = [
      "arn:aws:ssm:${var.region}:${data.aws_caller_identity.current.account_id}:parameter/pbit/beta",
      "arn:aws:ssm:${var.region}:${data.aws_caller_identity.current.account_id}:parameter/pbit/beta/*",
    ]
  }

  # ECR 로그인 토큰은 저장소를 지정할 수 없다
  statement {
    sid       = "EcrLogin"
    actions   = ["ecr:GetAuthorizationToken"]
    resources = ["*"]
  }

  statement {
    sid       = "EcrPull"
    actions   = ["ecr:BatchCheckLayerAvailability", "ecr:BatchGetImage", "ecr:GetDownloadUrlForLayer"]
    resources = [for r in aws_ecr_repository.app : r.arn]
  }

  # 로그 그룹은 여기서 만들지 않는다. 보관 기간(30일 또는 90일)이 정해지면 따로 추가한다
  statement {
    sid     = "WriteLogs"
    actions = ["logs:CreateLogStream", "logs:DescribeLogStreams", "logs:PutLogEvents"]
    resources = [
      "arn:aws:logs:${var.region}:${data.aws_caller_identity.current.account_id}:log-group:/pbit/beta*",
    ]
  }
}

resource "aws_iam_role_policy" "beta" {
  name   = "pbit-beta-ec2"
  role   = aws_iam_role.beta.id
  policy = data.aws_iam_policy_document.beta.json
}
