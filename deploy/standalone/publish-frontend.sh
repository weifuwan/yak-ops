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

case "${ACTION}" in
  publish)
    if [[ ! -f "${SOURCE_DIR}/index.html" ]]; then
      echo "Frontend build is missing index.html: ${SOURCE_DIR}" >&2
      exit 1
    fi
    if [[ ! -d "${SOURCE_DIR}/assets" ]] || ! find "${SOURCE_DIR}/assets" -type f -print -quit | grep -q .; then
      echo "Frontend build is missing compiled assets: ${SOURCE_DIR}/assets" >&2
      exit 1
    fi

    mkdir -p "${TARGET_DIR}" "${BACKUP_DIR}"
    if [[ -f "${TARGET_DIR}/index.html" ]]; then
      cp -p "${TARGET_DIR}/index.html" "${BACKUP_DIR}/index.html"
      rm -f "${BACKUP_DIR}/no-previous-index"
    else
      rm -f "${BACKUP_DIR}/index.html"
      touch "${BACKUP_DIR}/no-previous-index"
    fi

    shopt -s dotglob nullglob
    for item in "${SOURCE_DIR}"/*; do
      [[ -e "${item}" ]] || continue
      item_name="$(basename -- "${item}")"
      [[ "${item_name}" == "index.html" ]] && continue

      if [[ -d "${item}" && ! -L "${item}" ]]; then
        mkdir -p "${TARGET_DIR}/${item_name}"
        cp -a "${item}/." "${TARGET_DIR}/${item_name}/"
      else
        cp -a "${item}" "${TARGET_DIR}/${item_name}"
      fi
    done

    cp "${SOURCE_DIR}/index.html" "${INDEX_TMP}"
    chmod 0644 "${INDEX_TMP}"
    mv -f "${INDEX_TMP}" "${TARGET_DIR}/index.html"
    echo "Published frontend version ${VERSION}."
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
