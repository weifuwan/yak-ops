#!/usr/bin/env bash
set -Eeuo pipefail

# Push already-built Yak Ops Docker images.
# Usage: ./push-images.sh <version>
# Example: ./push-images.sh 2.1.0
#
# Optional:
#   IMAGE_PREFIX=weifuwan ./push-images.sh 2.1.0

VERSION="${1:-}"
if [[ -z "${VERSION}" ]]; then
  echo "Usage: $0 <version>" >&2
  echo "Example: $0 2.1.0" >&2
  exit 2
fi

IMAGE_PREFIX="${IMAGE_PREFIX:-weifuwan}"
IMAGE_PREFIX="${IMAGE_PREFIX%/}"

if [[ -z "${IMAGE_PREFIX}" ]]; then
  echo "IMAGE_PREFIX must not be empty." >&2
  exit 2
fi

SERVICES=(api master worker alert data-service agent)

echo "Yak Ops Docker image push"
echo "Registry: ${IMAGE_PREFIX}"
echo "Version:  ${VERSION}"
echo

# Check all local images before pushing, avoiding a partially pushed release
# caused by a missing image.
for SERVICE in "${SERVICES[@]}"; do
  IMAGE="${IMAGE_PREFIX}/yak-ops-${SERVICE}:${VERSION}"
  if ! docker image inspect "${IMAGE}" >/dev/null 2>&1; then
    echo "Image not found locally: ${IMAGE}" >&2
    echo "Build all production images before running this script." >&2
    exit 1
  fi
done

for SERVICE in "${SERVICES[@]}"; do
  IMAGE="${IMAGE_PREFIX}/yak-ops-${SERVICE}:${VERSION}"
  echo ">>> Pushing ${IMAGE}"
  docker push "${IMAGE}"
done

echo
echo "All Yak Ops ${VERSION} images pushed successfully."
