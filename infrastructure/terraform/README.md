# AWS infrastructure (review required; not applied)

This Terraform stack implements the handoff's initial deployment shape:

- One public subnet and one EC2 instance for the Spring API/worker and PostgreSQL 17.
- A separate encrypted gp3 EBS volume for PostgreSQL and Caddy state; the database volume has `prevent_destroy` enabled.
- Private S3 static hosting behind CloudFront. `/api/*` is routed over HTTPS to Caddy on the EC2 origin, so the browser sees one origin and cookies/SSE use the CloudFront hostname.
- ECR for immutable backend image tags, SSM for instance management and manually supplied secrets, and CloudWatch Logs for container output.
- A GitHub Actions OIDC role scoped to this repository's protected `production` environment.
- Monthly AWS Budget email alerts at 80% and 100%. These alerts do **not** cap spending or stop resources.

The deployment has a single point of failure and no automated database snapshot policy. PostgreSQL is not highly available. HTTPS from the browser terminates at CloudFront; the API origin uses Caddy/Let's Encrypt with a separate `api.<domain>` hostname. Port 80 is open for ACME HTTP validation; PostgreSQL and SSH ports are not exposed. EC2 administration uses SSM. Bootstrap explicitly installs AWS CLI v2 from AL2023's `awscli-2` package and the pinned, SHA-256-verified Docker Compose v2.32.4 x86_64 plugin from the official Docker Compose release assets.

## Inputs and secret handling

`terraform.tfvars.example` lists the non-secret inputs. Copy it to `terraform.tfvars`, choose the AWS region, registered domain and existing public Route 53 zone, instance type, reviewed monthly threshold, and alert email. This stack intentionally has no region or instance default. A price estimate must include EC2, public IPv4, EBS, CloudFront, S3, ECR, logs, Route 53, data transfer, taxes, and any snapshots. The current ₹1,000–₹2,000 monthly target may not fit the required compute/memory profile. Terraform cannot enforce a hard spend ceiling.

Before first instance boot, create three **standard SecureString** SSM parameters under the configured prefix:

- `postgres-password`: a generated single-line password without `.env`-special characters.
- `jwt-private-key`: RSA private PEM for the production profile.
- `jwt-public-key`: the matching public PEM.

These values are read directly by the instance role and are not supplied to Terraform, GitHub Actions, or Terraform state. Do not put secret values in `.tfvars`. Enable encrypted remote Terraform state with locking before sharing administration across operators; the current scaffold expects local state and ignores state files in Git.

GitHub must have a protected `production` environment and these environment variables: `TASKFLOW_AWS_ROLE_ARN`, `TASKFLOW_AWS_REGION`, `TASKFLOW_ECR_REPOSITORY_URI`, `TASKFLOW_FRONTEND_BUCKET`, `TASKFLOW_CLOUDFRONT_DISTRIBUTION_ID`, and `TASKFLOW_INSTANCE_ID`. Configure required reviewers on that environment before enabling deployment. If this AWS account already has the GitHub Actions OIDC provider, leave `manage_github_oidc_provider=false` and provide its ARN; otherwise set it true after checking the account's existing providers.

## Validation and apply sequence

Run `terraform fmt -recursive`, `terraform init`, and `terraform validate` from this directory. Review `terraform plan` for the exact region, resource counts, replacement/deletion actions, and current AWS Pricing Calculator estimate. Create/apply resources only after the user has explicitly approved that reviewed plan and budget. Nothing in this repository runs `terraform apply` automatically.

The GitHub deployment workflow is manual. It builds an immutable `sha-<commit>-<run-attempt>` backend image, deploys through SSM, publishes the frontend to S3, and invalidates CloudFront. Including the run attempt makes a retried workflow dispatch use a new ECR tag. The first deploy depends on successful EC2 bootstrap, populated SSM secrets, DNS propagation, and Caddy certificate issuance.

Terraform CLI is not installed in the current development environment. The repository CI workflow will run `fmt` and `validate`; no AWS plan or apply has been run.
