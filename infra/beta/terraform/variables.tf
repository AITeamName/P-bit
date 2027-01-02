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

# 이 저장소의 토큰에는 이름 뒤에 숫자 ID가 붙는다. 이름만 쓰면 AWS 로그인이 거절된다
# 확인: gh api repos/AITeamName/P-bit/actions/oidc/customization/sub --jq .sub_claim_prefix
variable "github_oidc_subject" {
  description = "GitHub OIDC 토큰의 sub 앞부분 (조직과 저장소)"
  type        = string
  default     = "repo:AITeamName@298925192/P-bit@1431994607"
}
