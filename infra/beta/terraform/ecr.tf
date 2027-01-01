resource "aws_ecr_repository" "app" {
  for_each = toset(["pbit-backend", "pbit-ai"])

  name = each.key
  # 커밋 번호(SHA)를 태그로 쓰므로, 같은 태그를 다른 이미지로 덮어쓰지 못하게 한다
  image_tag_mutability = "IMMUTABLE"

  image_scanning_configuration {
    scan_on_push = true
  }
}

resource "aws_ecr_lifecycle_policy" "app" {
  for_each = aws_ecr_repository.app

  repository = each.value.name
  policy = jsonencode({
    rules = [{
      rulePriority = 1
      description  = "Keep the last 10 images"
      selection = {
        tagStatus   = "any"
        countType   = "imageCountMoreThan"
        countNumber = 10
      }
      action = { type = "expire" }
    }]
  })
}
