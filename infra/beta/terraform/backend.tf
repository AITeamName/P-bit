# 상태 파일을 S3에 둔다. 버킷 이름에는 계정 번호가 들어가 저장소에 적지 않고 init 때 넣는다 (README.md)
terraform {
  backend "s3" {
    key          = "beta/terraform.tfstate"
    region       = "ap-northeast-2"
    profile      = "pbit"
    encrypt      = true
    use_lockfile = true # 두 사람이 동시에 apply하지 못하게 막는다
  }
}
