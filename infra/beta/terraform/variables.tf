variable "region" {
  description = "AWS 리전"
  type        = string
  default     = "ap-northeast-2"
}

variable "aws_profile" {
  description = "팀 AWS 계정에 로그인한 AWS CLI 프로필 이름"
  type        = string
  default     = "pbit"
}

variable "availability_zone" {
  description = "서버를 둘 가용 영역. 기본 VPC의 기본 서브넷을 쓴다"
  type        = string
  default     = "ap-northeast-2a"
}

variable "instance_type" {
  description = "서버 크기. 메모리가 부족하면 t3.medium으로 바꾼다 (바꿀 때 서버가 한 번 꺼졌다 켜진다)"
  type        = string
  default     = "t3.small"
}
