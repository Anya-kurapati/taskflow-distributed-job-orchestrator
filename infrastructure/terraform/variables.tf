variable "project_name" {
  type    = string
  default = "taskflow"
}

variable "environment" {
  type    = string
  default = "production"
}

variable "aws_region" {
  description = "AWS region selected after a regional cost review."
  type        = string
}

variable "domain_name" {
  description = "A registered DNS domain with a Route 53 hosted zone."
  type        = string
}

variable "route53_zone_id" {
  description = "Existing Route 53 public hosted zone that can create app/api records."
  type        = string
}

variable "github_repository" {
  description = "GitHub owner/repository trusted by the deployment role."
  type        = string
}

variable "github_oidc_provider_arn" {
  description = "Existing GitHub OIDC provider ARN, unless this stack is configured to create it."
  type        = string
  default     = ""
}

variable "manage_github_oidc_provider" {
  description = "Create the account-wide GitHub OIDC provider. Set false when the AWS account already has it."
  type        = bool
  default     = false
}

variable "instance_type" {
  description = "Choose only after checking regional price and memory needs for Java plus PostgreSQL."
  type        = string
}

variable "database_volume_size_gib" {
  type    = number
  default = 30

  validation {
    condition     = var.database_volume_size_gib >= 20 && var.database_volume_size_gib <= 500
    error_message = "The persistent database volume must be between 20 and 500 GiB."
  }
}

variable "monthly_budget_usd" {
  description = "Alert threshold only; AWS Budgets does not stop resources or cap charges."
  type        = number

  validation {
    condition     = var.monthly_budget_usd > 0
    error_message = "Set a positive monthly budget after checking the regional estimate."
  }
}

variable "budget_alert_email" {
  description = "Email for 80% and 100% actual-cost budget notifications."
  type        = string
}

variable "ssm_parameter_prefix" {
  description = "Prefix for manually provisioned SecureString parameters (database password and JWT PEM keys)."
  type        = string
  default     = "/taskflow/prod"
}

locals {
  name                = "${var.project_name}-${var.environment}"
  app_domain          = "app.${var.domain_name}"
  api_domain          = "api.${var.domain_name}"
  s3_bucket_name      = "${var.project_name}-${var.environment}-${data.aws_caller_identity.current.account_id}-${var.aws_region}"
  ecr_repository      = "${local.name}-backend"
  parameter_arn       = "arn:aws:ssm:${var.aws_region}:${data.aws_caller_identity.current.account_id}:parameter${var.ssm_parameter_prefix}/*"
  common_tags         = { Project = "TaskFlow", Environment = var.environment, ManagedBy = "Terraform" }
  github_provider_arn = var.manage_github_oidc_provider ? aws_iam_openid_connect_provider.github[0].arn : (var.github_oidc_provider_arn != "" ? var.github_oidc_provider_arn : data.aws_iam_openid_connect_provider.github[0].arn)
  github_provider_url = replace(local.github_provider_arn, "arn:aws:iam::${data.aws_caller_identity.current.account_id}:oidc-provider/", "")
}
