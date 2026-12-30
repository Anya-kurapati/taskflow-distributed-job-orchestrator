output "frontend_url" {
  value       = "https://${local.app_domain}"
  description = "CloudFront-backed application URL."
}

output "api_origin_url" {
  value       = "https://${local.api_domain}"
  description = "TLS API origin proxied by CloudFront."
}

output "frontend_bucket_name" {
  value = aws_s3_bucket.frontend.bucket
}

output "cloudfront_distribution_id" {
  value = aws_cloudfront_distribution.frontend.id
}

output "backend_ecr_repository_url" {
  value = aws_ecr_repository.backend.repository_url
}

output "ec2_instance_id" {
  value = aws_instance.app.id
}

output "github_deploy_role_arn" {
  value       = aws_iam_role.github_deploy.arn
  description = "Configure as TASKFLOW_AWS_ROLE_ARN in the protected GitHub production environment."
}

output "monthly_budget_usd" {
  value       = var.monthly_budget_usd
  description = "Alert threshold only, not an AWS spend cap."
}
