resource "aws_ebs_volume" "database" {
  availability_zone = aws_subnet.public.availability_zone
  size              = var.database_volume_size_gib
  type              = "gp3"
  encrypted         = true
  tags              = merge(local.common_tags, { Name = "${local.name}-database-data" })
  lifecycle { prevent_destroy = true }
}

resource "aws_instance" "app" {
  ami                         = data.aws_ami.amazon_linux.id
  instance_type               = var.instance_type
  subnet_id                   = aws_subnet.public.id
  vpc_security_group_ids      = [aws_security_group.app.id]
  iam_instance_profile        = aws_iam_instance_profile.ec2.name
  associate_public_ip_address = false
  user_data_replace_on_change = false
  user_data = templatefile("${path.module}/templates/bootstrap.sh.tftpl", {
    aws_region            = var.aws_region
    api_domain            = local.api_domain
    app_domain            = local.app_domain
    database_volume_id    = replace(aws_ebs_volume.database.id, "-", "")
    ecr_repository_uri    = aws_ecr_repository.backend.repository_url
    log_group_name        = aws_cloudwatch_log_group.app.name
    postgres_parameter    = "${var.ssm_parameter_prefix}/postgres-password"
    jwt_private_parameter = "${var.ssm_parameter_prefix}/jwt-private-key"
    jwt_public_parameter  = "${var.ssm_parameter_prefix}/jwt-public-key"
    compose_yaml_base64   = filebase64("${path.module}/../deploy/docker-compose.production.yml")
    deploy_script_base64  = filebase64("${path.module}/../deploy/deploy-backend.sh")
  })

  metadata_options {
    http_endpoint               = "enabled"
    http_tokens                 = "required"
    http_put_response_hop_limit = 1
  }

  root_block_device {
    volume_type           = "gp3"
    volume_size           = 20
    encrypted             = true
    delete_on_termination = true
  }

  lifecycle { ignore_changes = [ami, user_data] }
  tags = merge(local.common_tags, { Name = "${local.name}-app", TaskFlowDeployment = "true" })
}

resource "aws_volume_attachment" "database" {
  device_name = "/dev/sdf"
  volume_id   = aws_ebs_volume.database.id
  instance_id = aws_instance.app.id
}

resource "aws_eip" "app" {
  domain = "vpc"
  tags   = merge(local.common_tags, { Name = "${local.name}-api" })
}

resource "aws_eip_association" "app" {
  allocation_id = aws_eip.app.id
  instance_id   = aws_instance.app.id
}

resource "aws_budgets_budget" "monthly" {
  name         = "${local.name}-monthly-alert"
  budget_type  = "COST"
  limit_amount = tostring(var.monthly_budget_usd)
  limit_unit   = "USD"
  time_unit    = "MONTHLY"
  cost_types { include_credit = false }

  notification {
    comparison_operator        = "GREATER_THAN"
    threshold                  = 80
    threshold_type             = "PERCENTAGE"
    notification_type          = "ACTUAL"
    subscriber_email_addresses = [var.budget_alert_email]
  }
  notification {
    comparison_operator        = "GREATER_THAN"
    threshold                  = 100
    threshold_type             = "PERCENTAGE"
    notification_type          = "ACTUAL"
    subscriber_email_addresses = [var.budget_alert_email]
  }

  tags = local.common_tags
}
