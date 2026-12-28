#!/usr/bin/env bash
set -euo pipefail

if [ "$#" -lt 2 ]; then
  echo "Usage: $0 <slug> <file1> [file2 ...]" >&2
  exit 1
fi

SLUG="$1"
shift

REPO_ROOT="$(git rev-parse --show-toplevel)"
REMOTE_URL="$(git -C "$REPO_ROOT" remote get-url origin)"

# Extract owner/repo from HTTPS or SSH GitHub remote URL
OWNER_REPO="$(echo "$REMOTE_URL" | sed -E 's#^(https?://[^/]+/|git@[^:]+:)##; s#\.git$##')"
if [ -z "$OWNER_REPO" ]; then
  echo "Failed to determine owner/repo from remote URL: $REMOTE_URL" >&2
  exit 1
fi

TMP_DIR="/tmp/pr-media-publish-$$"
cleanup() {
  rm -rf "$TMP_DIR"
}
trap cleanup EXIT

mkdir -p "$TMP_DIR"
git -C "$TMP_DIR" init -q
git -C "$TMP_DIR" remote add origin "$REMOTE_URL"

# Copy git author config if present locally
AUTHOR_NAME="$(git -C "$REPO_ROOT" config user.name || true)"
AUTHOR_EMAIL="$(git -C "$REPO_ROOT" config user.email || true)"
if [ -n "$AUTHOR_NAME" ]; then
  git -C "$TMP_DIR" config user.name "$AUTHOR_NAME"
fi
if [ -n "$AUTHOR_EMAIL" ]; then
  git -C "$TMP_DIR" config user.email "$AUTHOR_EMAIL"
fi

if git -C "$TMP_DIR" ls-remote --exit-code --heads origin pr-media >/dev/null 2>&1; then
  git -C "$TMP_DIR" fetch --depth=1 origin pr-media
  git -C "$TMP_DIR" checkout -q -b pr-media FETCH_HEAD
else
  git -C "$TMP_DIR" checkout -q --orphan pr-media
fi

TARGET_DIR="$TMP_DIR/$SLUG"
mkdir -p "$TARGET_DIR"

PUBLISHED_FILES=()
for src in "$@"; do
  if [ ! -f "$src" ]; then
    echo "File not found: $src" >&2
    exit 1
  fi
  base="$(basename "$src")"
  cp "$src" "$TARGET_DIR/$base"
  PUBLISHED_FILES+=("$base")
done

git -C "$TMP_DIR" add "$SLUG"
if git -C "$TMP_DIR" diff --cached --quiet; then
  echo "No media changes to commit on pr-media/$SLUG."
else
  git -C "$TMP_DIR" commit -q -m "chore(pr-media): publish visual diff assets for $SLUG"
  git -C "$TMP_DIR" push -u origin HEAD:refs/heads/pr-media
fi

echo ""
echo "Published media URLs:"
BEFORE_URL=""
AFTER_URL=""
for fname in "${PUBLISHED_FILES[@]}"; do
  url="https://github.com/${OWNER_REPO}/blob/pr-media/${SLUG}/${fname}?raw=true"
  echo "  - ${fname}: ${url}"
  if [ "$fname" = "before.gif" ]; then
    BEFORE_URL="$url"
  elif [ "$fname" = "after.gif" ]; then
    AFTER_URL="$url"
  fi
done

if [ -n "$BEFORE_URL" ] && [ -n "$AFTER_URL" ]; then
  cat <<EOF

Markdown comparison table for PR description:

| Before | After |
| :---: | :---: |
| <img src="${BEFORE_URL}" width="300" alt="Before"> | <img src="${AFTER_URL}" width="300" alt="After"> |
EOF
fi
