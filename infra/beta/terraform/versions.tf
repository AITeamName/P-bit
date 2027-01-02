terraform {
  required_version = ">= 1.11" # S3 상태 파일 잠금(use_lockfile)에 필요

  required_providers {
    aws = {
      source  = "hashicorp/aws"
      version = "~> 6.0"
    }
  }
}

provider "aws" {
  region  = var.region
  profile = var.aws_profile

  default_tags {
    tags = {
      Project     = "pbit"
      Environment = "beta"
      ManagedBy   = "terraform"
    }
  }
}
