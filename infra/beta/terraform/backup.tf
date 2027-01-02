# 베타 DB 백업 저장소 (KAN-136)
# daily/ · pre-deploy/ 는 14일 뒤 지워진다. 베타 종료 시점 백업은 keep/ 에 옮겨 따로 보관한다

resource "aws_s3_bucket" "backup" {
  # 버킷 이름은 전 세계에서 겹치면 안 돼 계정 번호를 붙인다. backup.sh도 같은 규칙으로 이름을 만든다
  bucket = "pbit-beta-backup-${data.aws_caller_identity.current.account_id}"

  lifecycle {
    prevent_destroy = true
  }
}

resource "aws_s3_bucket_public_access_block" "backup" {
  bucket                  = aws_s3_bucket.backup.id
  block_public_acls       = true
  block_public_policy     = true
  ignore_public_acls      = true
  restrict_public_buckets = true
}

resource "aws_s3_bucket_server_side_encryption_configuration" "backup" {
  bucket = aws_s3_bucket.backup.id

  rule {
    apply_server_side_encryption_by_default {
      sse_algorithm = "AES256"
    }
  }
}

resource "aws_s3_bucket_lifecycle_configuration" "backup" {
  bucket = aws_s3_bucket.backup.id

  dynamic "rule" {
    for_each = toset(["daily", "pre-deploy"])

    content {
      id     = "expire-${rule.value}"
      status = "Enabled"

      filter {
        prefix = "${rule.value}/"
      }

      expiration {
        days = 14
      }
    }
  }
}

# HTTPS가 아닌 요청은 거부한다
data "aws_iam_policy_document" "backup_bucket" {
  statement {
    sid       = "DenyInsecureTransport"
    effect    = "Deny"
    actions   = ["s3:*"]
    resources = [aws_s3_bucket.backup.arn, "${aws_s3_bucket.backup.arn}/*"]

    principals {
      type        = "*"
      identifiers = ["*"]
    }

    condition {
      test     = "Bool"
      variable = "aws:SecureTransport"
      values   = ["false"]
    }
  }
}

resource "aws_s3_bucket_policy" "backup" {
  bucket     = aws_s3_bucket.backup.id
  policy     = data.aws_iam_policy_document.backup_bucket.json
  depends_on = [aws_s3_bucket_public_access_block.backup]
}

# 서버는 새 백업을 올리기만 한다. 읽기·삭제는 담당자 IAM 사용자로 한다
data "aws_iam_policy_document" "backup_upload" {
  statement {
    sid       = "PutBackups"
    actions   = ["s3:PutObject"]
    resources = [for p in ["daily", "pre-deploy"] : "${aws_s3_bucket.backup.arn}/${p}/*"]

    # 같은 이름의 백업을 덮어쓰지 못하게, If-None-Match를 붙인 업로드만 허용한다
    condition {
      test     = "Null"
      variable = "s3:if-none-match"
      values   = ["false"]
    }
  }
}

resource "aws_iam_role_policy" "backup_upload" {
  name   = "pbit-beta-backup-upload"
  role   = aws_iam_role.beta.id
  policy = data.aws_iam_policy_document.backup_upload.json
}

output "backup_bucket" {
  description = "DB 백업 버킷 이름"
  value       = aws_s3_bucket.backup.bucket
}
