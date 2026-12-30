#!/usr/bin/env bash
set -euo pipefail

image_tag="${1:?Pass the immutable sha-<commit>-<run-attempt> image tag}"
if [[ ! "$image_tag" =~ ^sha-[a-f0-9]{7,64}-[0-9]+$ ]]; then
  echo "Invalid immutable image tag" >&2
  exit 2
fi

cd /opt/taskflow
source .env
ecr_registry="${ECR_REPOSITORY_URI%%/*}"
aws ecr get-login-password --region "$AWS_REGION" | docker login --username AWS --password-stdin "$ecr_registry"
sed -i "s/^IMAGE_TAG=.*/IMAGE_TAG=${image_tag}/" .env
docker compose pull backend
docker compose up -d backend caddy
for attempt in $(seq 1 120); do
  if curl --resolve "$API_DOMAIN:443:127.0.0.1" -fsS "https://$API_DOMAIN/actuator/health" | grep -q '"status":"UP"'; then
    exit 0
  fi
  sleep 5
done
echo "Backend health check failed after deployment" >&2
docker compose logs --tail=100 backend caddy >&2
exit 1
