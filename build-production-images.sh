#!/usr/bin/env bash
set -Eeuo pipefail
ROOT_DIR="$(cd -- "$(dirname -- "${BASH_SOURCE[0]}")" && pwd)"
VERSION="$(sed -n 's/^[[:space:]]*<version>\([^<]*\)<\/version>.*/\1/p' "${ROOT_DIR}/pom.xml" | head -n 1)"
DIST_DIR="${ROOT_DIR}/yak-ops-dist/target/yak-ops-${VERSION}-bin/yak-ops-${VERSION}-bin"
if [[ ! -f "${DIST_DIR}/docker/Dockerfile" ]]; then echo "Production distribution not found. Run ./build-production.sh first." >&2; exit 1; fi
if ! docker buildx version >/dev/null 2>&1; then echo "Docker Buildx is required to build production images." >&2; exit 1; fi
IMAGE_PREFIX="${IMAGE_PREFIX:-weifuwan}"
IMAGE_PREFIX="${IMAGE_PREFIX%/}"
IMAGE_TAG="${IMAGE_TAG:-${VERSION}}"
PLATFORMS="${PLATFORMS:-linux/amd64}"
PUSH="${PUSH:-false}"
if [[ "${PUSH}" == "true" || "${PUSH}" == "1" || "${PUSH}" == "yes" ]]; then OUTPUT_ARGS=(--push)
else
  if [[ "${PLATFORMS}" == *,* ]]; then echo "Multi-platform builds require PUSH=true; --load supports one platform only." >&2; exit 2; fi
  OUTPUT_ARGS=(--load)
fi
docker buildx inspect --bootstrap >/dev/null
for service in api master worker alert; do
  image="${IMAGE_PREFIX}/yak-ops-${service}:${IMAGE_TAG}"
  echo "Building ${image} for ${PLATFORMS}..."
  docker buildx build --platform "${PLATFORMS}" --build-arg "SERVICE=${service}" --tag "${image}" \
    --file "${DIST_DIR}/docker/Dockerfile" "${OUTPUT_ARGS[@]}" "${DIST_DIR}"
done

agent_image="${IMAGE_PREFIX}/yak-ops-agent:${IMAGE_TAG}"
echo "Building ${agent_image} for ${PLATFORMS}..."
docker buildx build --platform "${PLATFORMS}" --tag "${agent_image}" \
  --file "${ROOT_DIR}/deploy/standalone/Dockerfile.agent" "${OUTPUT_ARGS[@]}" "${ROOT_DIR}"
echo "Production images built successfully (including optional Data Agent)."
