#!/usr/bin/env bash
# EC2에서 root로 실행하는 배포 스크립트. 전용 SSM 문서만 호출한다. 절차는 docs/deploy.md
# 출력은 공개 저장소의 Actions 로그에 남으므로 단계와 결과 코드만 쓰고, 명령 출력은 서버 로그로 보낸다.
set -euo pipefail
umask 077
# SSM 실행 환경에는 HOME이 없거나 PATH에 AWS CLI 위치가 빠질 수 있다.
export HOME="${HOME:-/root}" PATH="$PATH:/usr/local/bin:/snap/bin"

# shellcheck source=/dev/null
. "${DEPLOY_CONF:-/etc/dresscode/deploy.conf}"
: "${APP_DIR:?}" "${ECR_REPOSITORY:?}" "${RDS_INSTANCE_ID:?}" "${AWS_REGION:?}"
STATE_DIR=${STATE_DIR:-/var/lib/dresscode}
LOG_DIR=${LOG_DIR:-/var/log/dresscode}
HEALTH_TIMEOUT=${HEALTH_TIMEOUT:-180}
export AWS_REGION

say() { echo "$*"; }
die() { say "RESULT=$1"; exit 1; }

[ $# -eq 3 ] || die BAD_ARGUMENTS
digest=$1 sha=$2 config_hash=$3
[[ $digest =~ ^sha256:[a-f0-9]{64}$ && $sha =~ ^[a-f0-9]{40}$ && $config_hash =~ ^[a-f0-9]{64}$ ]] || die BAD_ARGUMENTS

mkdir -p "$STATE_DIR" "$LOG_DIR"
log="$LOG_DIR/deploy-$(date -u +%Y%m%dT%H%M%SZ)-${sha:0:7}.log"
exec 9>"$STATE_DIR/lock"
flock -n 9 || die ALREADY_RUNNING
# 사람이 확인해야 하는 실패가 남아 있으면 더 배포하지 않는다.
[ ! -e "$STATE_DIR/blocked" ] || die BLOCKED

cd "$APP_DIR"
[ "$(sha256sum compose.yaml Caddyfile | sha256sum | cut -c1-64)" = "$config_hash" ] || die CONFIG_MISMATCH

image="$ECR_REPOSITORY@$digest"
say "STEP=pull"
aws ecr get-login-password 2>>"$log" \
  | docker login --username AWS --password-stdin "${ECR_REPOSITORY%%/*}" >>"$log" 2>&1 || die PULL_FAILED
docker pull "$image" >>"$log" 2>&1 || die PULL_FAILED
# 환경변수가 빠졌으면 API를 멈추기 전에 실패한다.
API_IMAGE="$image" docker compose config -q >>"$log" 2>&1 || die ENV_INVALID

migrations_of() { docker image inspect -f '{{index .Config.Labels "dresscode.migrations"}}' "$1" 2>>"$log"; }
new_migrations=$(migrations_of "$image")
[[ $new_migrations =~ ^[a-f0-9]{64}$ ]] || die IMAGE_WITHOUT_MIGRATION_LABEL
container=$(docker compose ps -aq api 2>>"$log") || die NO_RUNNING_API
[ -n "$container" ] || die NO_RUNNING_API
old_image=$(docker inspect -f '{{.Image}}' "$container" 2>>"$log") || die NO_RUNNING_API
# 이전 이미지에 표시가 없으면(CD 이전 배포) 바뀐 것으로 본다.
migrated=0
[ "$(migrations_of "$old_image" || true)" = "$new_migrations" ] || migrated=1
say "STEP=check migrations_changed=$migrated"

# API를 멈춘 뒤 새 버전으로 바꾸기 전에 끝나면 기존 API를 다시 켠다.
restart_old=0
trap '[ "$restart_old" = 0 ] || docker compose start api >>"$log" 2>&1 || say "STEP=restart_old_failed"' EXIT
trap 'exit 1' INT TERM HUP

snapshot=none
if [ "$migrated" = 1 ]; then
  say "STEP=snapshot"
  restart_old=1
  docker compose stop api >>"$log" 2>&1 || die STOP_FAILED
  snapshot="dresscode-predeploy-${sha:0:7}-$(date -u +%Y%m%d%H%M%S)"
  aws rds create-db-snapshot --db-instance-identifier "$RDS_INSTANCE_ID" \
    --db-snapshot-identifier "$snapshot" >>"$log" 2>&1 || die SNAPSHOT_FAILED
  aws rds wait db-snapshot-available --db-snapshot-identifier "$snapshot" >>"$log" 2>&1 || die SNAPSHOT_FAILED
  say "STEP=snapshot_done id=$snapshot"
fi

healthy() {
  local deadline=$((SECONDS + HEALTH_TIMEOUT)) body
  while [ "$SECONDS" -lt "$deadline" ]; do
    # API 포트는 밖에 열려 있지 않아 caddy 컨테이너에서 확인한다.
    # pipefail에서 grep -q로 바로 이으면 앞 명령이 끊겨 실패로 보일 수 있어 응답을 먼저 받는다.
    if body=$(docker compose exec -T caddy wget -qO- -T 5 http://api:8080/actuator/health 2>>"$log") \
        && [[ $body == *'"status":"UP"'* ]]; then
      return 0
    fi
    sleep 3
  done
  return 1
}

cp -p .env "$STATE_DIR/env.previous"
# 파일의 소유자와 권한을 유지하려고 옮기지 않고 내용을 덮어쓴다.
{ grep -v '^API_IMAGE=' "$STATE_DIR/env.previous" || true; echo "API_IMAGE=$image"; } >"$STATE_DIR/env.next"
cat "$STATE_DIR/env.next" >.env
rm "$STATE_DIR/env.next"

say "STEP=start"
restart_old=0
# compose는 기존 컨테이너를 끝낸 뒤 새 컨테이너를 시작한다. API는 한 번에 하나만 실행한다.
if docker compose up -d --no-build >>"$log" 2>&1 && healthy; then
  printf 'sha=%s\ndigest=%s\nsnapshot=%s\n' "$sha" "$digest" "$snapshot" >"$STATE_DIR/deployed"
  # 디스크를 위해 지금 버전과 직전 버전만 남긴다. 실패해도 배포 결과에는 영향이 없다.
  new_id=$(docker image inspect -f '{{.Id}}' "$image" 2>>"$log" || true)
  for id in $(docker images --no-trunc -q "$ECR_REPOSITORY" 2>>"$log" | sort -u); do
    [ "$id" = "$new_id" ] || [ "$id" = "$old_image" ] || docker rmi -f "$id" >>"$log" 2>&1 || true
  done
  say "RESULT=DEPLOYED"
  exit 0
fi

say "STEP=unhealthy"
docker compose logs --no-color --tail=500 api >>"$log" 2>&1 || true
block() { printf 'sha=%s\nreason=%s\nsnapshot=%s\nlog=%s\n' "$sha" "$1" "$snapshot" "$log" >"$STATE_DIR/blocked"; }

if [ "$migrated" = 1 ]; then
  # DB가 바뀌었을 수 있어 이전 버전으로 되돌리거나 복원하지 않는다. 사람이 판단한다.
  block MIGRATION_DEPLOY_FAILED
  docker compose stop api >>"$log" 2>&1 || say "STEP=stop_failed"
  say "snapshot=$snapshot"
  die MIGRATION_DEPLOY_FAILED
fi

say "STEP=rollback"
cat "$STATE_DIR/env.previous" >.env
if docker compose up -d --no-build >>"$log" 2>&1 && healthy; then
  die ROLLED_BACK
fi
block ROLLBACK_FAILED
die ROLLBACK_FAILED
