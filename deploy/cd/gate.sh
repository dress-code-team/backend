#!/usr/bin/env bash
# 문서만 바뀌었는지로 배포 여부를 정한다. 배포 워크플로가 저장소 루트에서 호출한다.
#   gate.sh docs-only <이전 커밋> <새 커밋>   문서만 다르면 true, 그 밖이거나 확실하지 않으면 false
set -euo pipefail

docs_only() {
  local base=$1 head=$2 path
  # 이전 커밋을 모르거나 이어진 이력이 아니면 코드가 바뀐 것으로 본다.
  git merge-base --is-ancestor "$base" "$head" 2>/dev/null || return 1
  # 이름을 바꾼 파일은 삭제와 추가로 본다. 그래야 코드를 문서 경로로 옮긴 변경을 놓치지 않는다.
  git diff --no-renames --name-only -z "$base" "$head" >"$changed" || return 1
  while IFS= read -r -d '' path; do
    case $path in
      src/*) return 1 ;;
      docs/* | *.md | context) ;;
      *) return 1 ;;
    esac
  done <"$changed"
}

[ $# -eq 3 ] && [ "$1" = docs-only ] || { echo "사용법: gate.sh docs-only <이전 커밋> <새 커밋>" >&2; exit 2; }
changed=$(mktemp)
trap 'rm -f "$changed"' EXIT
if docs_only "$2" "$3"; then echo true; else echo false; fi
