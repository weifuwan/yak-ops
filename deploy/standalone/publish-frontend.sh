#!/usr/bin/env bash
set -Eeuo pipefail

SOURCE_DIR="${1:?Usage: publish-frontend.sh SOURCE_DIR TARGET_DIR BACKUP_ROOT VERSION publish|rollback}"
TARGET_DIR="${2:?Missing target directory}"
BACKUP_ROOT="${3:?Missing backup directory}"
VERSION="${4:?Missing frontend version}"
ACTION="${5:-publish}"

if [[ ! "${VERSION}" =~ ^[A-Za-z0-9._-]+$ ]]; then
  echo "Invalid frontend version: ${VERSION}" >&2
  exit 1
fi

BACKUP_DIR="${BACKUP_ROOT}/${VERSION}"
INDEX_TMP="${TARGET_DIR}/.index.html.${VERSION}.$$"
ASSET_SOURCE_DIR="${SOURCE_DIR}/assets/${VERSION}"
ASSET_PARENT="${TARGET_DIR}/assets"
ASSET_TARGET_DIR="${ASSET_PARENT}/${VERSION}"
ASSET_STAGE_DIR="${ASSET_PARENT}/.${VERSION}.staging.$"

cleanup_staging() {
  rm -rf -- "${ASSET_STAGE_DIR}"
  rm -f -- "${INDEX_TMP}" "${BACKUP_DIR}/manifest.sha256.tmp.$$"
  return 0
}
trap cleanup_staging EXIT

extract_asset_refs() {
  local html_file="$1"
  grep -oE '(src|href)="[^"]+\.(js|css)(\?[^"]*)?"' "${html_file}" \
    | sed -E 's/^[^"]*"//; s/"$//' || true
}

cleanup_old_releases() {
  local keep="${YAK_OPS_FRONTEND_KEEP_VERSIONS:-3}"
  local entry version remainder asset_ref index_file legacy_referenced=false
  local -a backup_names=()
  local -a asset_versions=()
  local -A keep_assets=()

  if [[ ! "${keep}" =~ ^[1-9][0-9]*$ ]]; then
    echo "Invalid YAK_OPS_FRONTEND_KEEP_VERSIONS='${keep}'; using 3." >&2
    keep=3
  fi

  # Retain only the newest backup indexes. They are also the source of truth
  # for which older versioned asset directories must remain available.
  mapfile -t backup_names < <(
    find "${BACKUP_ROOT}" -mindepth 1 -maxdepth 1 -type d -printf '%T@ %f\n' \
      | sort -nr | awk '{print $2}'
  )
  for ((i = keep; i < ${#backup_names[@]}; i++)); do
    rm -rf -- "${BACKUP_ROOT}/${backup_names[i]}"
  done

  if [[ -f "${TARGET_DIR}/index.html" ]]; then
    while IFS= read -r asset_ref; do
      asset_ref="${asset_ref%%\?*}"
      case "${asset_ref}" in
        /yak-ops/assets/*)
          remainder="${asset_ref#/yak-ops/assets/}"
          if [[ "${remainder}" == */* ]]; then
            version="${remainder%%/*}"
            [[ "${version}" =~ ^[A-Za-z0-9._-]+$ ]] && keep_assets["${version}"]=1
          else
            legacy_referenced=true
          fi
          ;;
      esac
    done < <(extract_asset_refs "${TARGET_DIR}/index.html")
  fi

  while IFS= read -r index_file; do
    [[ -f "${index_file}" ]] || continue
    while IFS= read -r asset_ref; do
      asset_ref="${asset_ref%%\?*}"
      case "${asset_ref}" in
        /yak-ops/assets/*)
          remainder="${asset_ref#/yak-ops/assets/}"
          if [[ "${remainder}" == */* ]]; then
            version="${remainder%%/*}"
            [[ "${version}" =~ ^[A-Za-z0-9._-]+$ ]] && keep_assets["${version}"]=1
          else
            legacy_referenced=true
          fi
          ;;
      esac
    done < <(extract_asset_refs "${index_file}")
  done < <(find "${BACKUP_ROOT}" -mindepth 2 -maxdepth 2 -type f -name index.html -print)

  mapfile -t asset_versions < <(
    find "${ASSET_PARENT}" -mindepth 1 -maxdepth 1 -type d ! -name '.*' -printf '%T@ %f\n' \
      | sort -nr | awk -v keep="${keep}" 'NR <= keep {print $2}'
  )
  for version in "${asset_versions[@]}"; do
    keep_assets["${version}"]=1
  done

  while IFS= read -r entry; do
    [[ -d "${entry}" ]] || continue
    version="$(basename -- "${entry}")"
    [[ "${version}" == .* ]] && continue
    if [[ -z "${keep_assets[${version}]:-}" ]]; then
      rm -rf -- "${entry}"
      echo "Removed unused frontend asset release: ${version}"
    fi
  done < <(find "${ASSET_PARENT}" -mindepth 1 -maxdepth 1 -type d -print)

  # Old non-versioned Vite assets are safe to remove only after no retained
  # index.html can still reference them.
  if [[ "${legacy_referenced}" == false ]]; then
    find "${ASSET_PARENT}" -mindepth 1 -maxdepth 1 -type f -delete
  fi
}

case "${ACTION}" in
  publish)
    if [[ ! -s "${SOURCE_DIR}/index.html" ]]; then
      echo "Frontend build is missing index.html: ${SOURCE_DIR}" >&2
      exit 1
    fi
    if [[ ! -d "${ASSET_SOURCE_DIR}" ]] || ! find "${ASSET_SOURCE_DIR}" -type f -print -quit | grep -q .; then
      echo "Frontend build is missing versioned assets: ${ASSET_SOURCE_DIR}" >&2
      exit 1
    fi

    mkdir -p "${TARGET_DIR}" "${BACKUP_DIR}" "${ASSET_PARENT}"
    # Keep the first rollback snapshot for this commit. A retry of the same
    # commit must not replace the previous release with its own index.html.
    if [[ ! -f "${BACKUP_DIR}/index.html" && ! -f "${BACKUP_DIR}/no-previous-index" ]]; then
      if [[ -f "${TARGET_DIR}/index.html" ]]; then
        cp -p "${TARGET_DIR}/index.html" "${BACKUP_DIR}/index.html"
      else
        touch "${BACKUP_DIR}/no-previous-index"
      fi
    fi

    # Copy into a staging directory on the same filesystem, then publish the
    # complete versioned asset directory with one atomic rename.
    rm -rf -- "${ASSET_STAGE_DIR}"
    mkdir -p "${ASSET_STAGE_DIR}"
    cp -a "${ASSET_SOURCE_DIR}/." "${ASSET_STAGE_DIR}/"
    if [[ -d "${ASSET_TARGET_DIR}" ]]; then
      if diff -qr "${ASSET_SOURCE_DIR}" "${ASSET_TARGET_DIR}" >/dev/null; then
        rm -rf -- "${ASSET_STAGE_DIR}"
      else
        echo "Asset release ${VERSION} already exists with different content; refusing to overwrite assets referenced by existing pages." >&2
        exit 1
      fi
    else
      mv "${ASSET_STAGE_DIR}" "${ASSET_TARGET_DIR}"
    fi

    shopt -s dotglob nullglob
    for item in "${SOURCE_DIR}"/*; do
      [[ -e "${item}" ]] || continue
      item_name="$(basename -- "${item}")"
      [[ "${item_name}" == "index.html" || "${item_name}" == "assets" ]] && continue

      if [[ -d "${item}" && ! -L "${item}" ]]; then
        mkdir -p "${TARGET_DIR}/${item_name}"
        cp -a "${item}/." "${TARGET_DIR}/${item_name}/"
      else
        cp -a "${item}" "${TARGET_DIR}/${item_name}"
      fi
    done

    # Record an auditable checksum manifest for the exact build being published.
    MANIFEST_TMP="${BACKUP_DIR}/manifest.sha256.tmp.$$"
    (
      cd "${SOURCE_DIR}"
      find . -type f -print0 | sort -z | xargs -0 sha256sum
    ) > "${MANIFEST_TMP}"
    mv -f "${MANIFEST_TMP}" "${BACKUP_DIR}/manifest.sha256"
    MANIFEST_SHA256="$(sha256sum "${BACKUP_DIR}/manifest.sha256" | awk '{print $1}')"

    cp "${SOURCE_DIR}/index.html" "${INDEX_TMP}"
    chmod 0644 "${INDEX_TMP}"
    mv -f "${INDEX_TMP}" "${TARGET_DIR}/index.html"

    cleanup_old_releases || echo "WARNING: frontend release cleanup failed; published assets were left in place." >&2
    echo "Published frontend version ${VERSION} (versioned assets: assets/${VERSION}/)."
    echo "Frontend manifest SHA-256: ${MANIFEST_SHA256}"
    ;;

  rollback)
    if [[ -f "${BACKUP_DIR}/index.html" ]]; then
      cp -p "${BACKUP_DIR}/index.html" "${INDEX_TMP}"
      mv -f "${INDEX_TMP}" "${TARGET_DIR}/index.html"
      echo "Restored the previous frontend index for ${VERSION}."
    elif [[ -f "${BACKUP_DIR}/no-previous-index" ]]; then
      rm -f "${TARGET_DIR}/index.html"
      echo "Removed the newly published frontend index for ${VERSION}; no previous index existed."
    else
      echo "No frontend rollback snapshot exists for ${VERSION}." >&2
      exit 1
    fi
    ;;

  *)
    echo "Unsupported action: ${ACTION}. Expected publish or rollback." >&2
    exit 1
    ;;
esac
