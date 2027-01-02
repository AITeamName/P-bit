output "instance_id" {
  description = "SSM 접속에 쓰는 서버 ID"
  value       = aws_instance.beta.id
}

output "public_ip" {
  description = "고정 IP. 도메인의 api 주소를 여기에 연결한다"
  value       = aws_eip.beta.public_ip
}

output "ecr_repository_urls" {
  description = "이미지를 올릴 ECR 주소"
  value       = { for k, r in aws_ecr_repository.app : k => r.repository_url }
}
