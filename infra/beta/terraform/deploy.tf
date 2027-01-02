# GitHub Actions에서 베타를 배포하는 권한 (KAN-138)
# 액세스 키를 만들지 않는다. GitHub이 실행마다 발급하는 토큰(OIDC)으로 잠깐 로그인한다

resource "aws_iam_openid_connect_provider" "github" {
  url            = "https://token.actions.githubusercontent.com"
  client_id_list = ["sts.amazonaws.com"]
}

data "aws_iam_policy_document" "deploy_assume" {
  statement {
    actions = ["sts:AssumeRoleWithWebIdentity"]
    principals {
      type        = "Federated"
      identifiers = [aws_iam_openid_connect_provider.github.arn]
    }
    condition {
      test     = "StringEquals"
      variable = "token.actions.githubusercontent.com:aud"
      values   = ["sts.amazonaws.com"]
    }
    # 이 저장소의 develop에서 실행한 워크플로만 허용한다. 리뷰를 거치지 않은 브랜치에서는 로그인할 수 없다
    condition {
      test     = "StringEquals"
      variable = "token.actions.githubusercontent.com:sub"
      values   = ["${var.github_oidc_subject}:ref:refs/heads/develop"]
    }
  }
}

resource "aws_iam_role" "deploy" {
  name                 = "pbit-beta-deploy"
  assume_role_policy   = data.aws_iam_policy_document.deploy_assume.json
  max_session_duration = 3600
}

# 서버에서 실행할 수 있는 명령을 이 문서 하나로 제한한다
# 공용 문서 AWS-RunShellScript를 허용하면 서버에서 아무 명령이나 실행해 비밀값까지 읽을 수 있다
resource "aws_ssm_document" "deploy" {
  name            = "pbit-beta-deploy"
  document_type   = "Command"
  document_format = "JSON"

  content = jsonencode({
    schemaVersion = "2.2"
    description   = "Deploy the P-bit beta server at one commit"
    parameters = {
      Sha = {
        type           = "String"
        description    = "Full commit SHA"
        allowedPattern = "^[0-9a-f]{40}$"
      }
      RubricVersion = {
        type           = "String"
        description    = "Rubric version to deploy, such as v1.0"
        allowedPattern = "^v[0-9]+[.][0-9]+$"
      }
    }
    mainSteps = [{
      action = "aws:runShellScript"
      name   = "deploy"
      inputs = {
        timeoutSeconds = "900"
        # 설명 주석은 빼고 명령만 넣는다
        runCommand = [
          for line in split("\n", trimspace(file("${path.module}/deploy-command.sh"))) : line
          if !startswith(line, "#")
        ]
      }
    }]
  })
}

data "aws_iam_policy_document" "deploy" {
  statement {
    sid       = "EcrLogin"
    actions   = ["ecr:GetAuthorizationToken"]
    resources = ["*"]
  }

  statement {
    sid = "EcrPush"
    actions = [
      "ecr:BatchCheckLayerAvailability",
      "ecr:BatchGetImage",
      "ecr:CompleteLayerUpload",
      "ecr:DescribeImages",
      "ecr:GetDownloadUrlForLayer",
      "ecr:InitiateLayerUpload",
      "ecr:PutImage",
      "ecr:UploadLayerPart",
    ]
    resources = [for r in aws_ecr_repository.app : r.arn]
  }

  statement {
    sid       = "RunDeploy"
    actions   = ["ssm:SendCommand"]
    resources = [aws_ssm_document.deploy.arn, aws_instance.beta.arn]
  }

  # 실행 결과 조회는 자원을 지정할 수 없다
  statement {
    sid       = "ReadDeployResult"
    actions   = ["ssm:GetCommandInvocation"]
    resources = ["*"]
  }
}

resource "aws_iam_role_policy" "deploy" {
  name   = "pbit-beta-deploy"
  role   = aws_iam_role.deploy.id
  policy = data.aws_iam_policy_document.deploy.json
}
