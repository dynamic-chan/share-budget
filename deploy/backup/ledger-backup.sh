#!/usr/bin/env bash
# Shared Ledger 운영 DB 매일 백업 (Supabase 무료 플랜은 자동 백업이 없다 — DEPLOYMENT §7.2)
# 위치: /usr/local/sbin/ledger-backup.sh (root 755), 실행: shared-ledger-backup.timer → .service
# 하는 일: ledger 스키마 덤프 → 표 개수 검증 → 일·주·월 보관 → 오래된 것 정리 → 마지막 성공 시각 기록
# 비밀번호는 backend.env 에서 읽어 환경변수로만 넘긴다 (명령줄 인자·로그에 남기지 않음)
set -euo pipefail

ENV_FILE=${ENV_FILE:-/etc/shared-ledger/backend.env}
ROOT=${BACKUP_ROOT:-/var/backups/shared-ledger}
PGBIN=${PGBIN:-/usr/lib/postgresql/17/bin}
KEEP_DAILY_DAYS=${KEEP_DAILY_DAYS:-14}
KEEP_WEEKLY_DAYS=${KEEP_WEEKLY_DAYS:-60}
KEEP_MONTHLY_DAYS=${KEEP_MONTHLY_DAYS:-400}

umask 077
mkdir -p "$ROOT/daily" "$ROOT/weekly" "$ROOT/monthly"
chmod 700 "$ROOT" "$ROOT/daily" "$ROOT/weekly" "$ROOT/monthly"

val() { grep -m1 "^$1=" "$ENV_FILE" | cut -d= -f2- | sed -e 's/^"\(.*\)"$/\1/' -e "s/^'\(.*\)'$/\1/"; }
DB_URL=$(val DB_URL)
[ -n "$DB_URL" ] || { echo "DB_URL 없음 ($ENV_FILE)" >&2; exit 1; }
u=${DB_URL#jdbc:postgresql://}; hp=${u%%/*}; rest=${u#*/}
PGHOST=${hp%%:*}
PGDATABASE=${rest%%\?*}
PGUSER=$(val DB_USERNAME)
PGPASSWORD=$(val DB_PASSWORD)
case "$hp" in *:*) PGPORT=${hp##*:} ;; *) PGPORT=5432 ;; esac
export PGHOST PGPORT PGDATABASE PGUSER PGPASSWORD PGSSLMODE=require PGCONNECT_TIMEOUT=20

STAMP=$(date -u +%Y%m%d-%H%M)
FILE="$ROOT/daily/ledger-$STAMP.dump"
TMP="$FILE.part"
trap 'rm -f "$TMP"' EXIT

"$PGBIN/pg_dump" --schema=ledger --no-owner --format=custom --file="$TMP"

# 검증: 덤프 속 표 개수 = 지금 DB 의 표 개수, flyway 이력 데이터 포함
LIVE=$("$PGBIN/psql" -X -A -t -c "select count(*) from information_schema.tables where table_schema='ledger' and table_type='BASE TABLE'")
LISTING=$("$PGBIN/pg_restore" --list "$TMP")
IN_DUMP=$(grep -c ' TABLE ledger ' <<<"$LISTING" || true)
FLYWAY=$(grep -c 'TABLE DATA ledger flyway_schema_history' <<<"$LISTING" || true)
if [ "$IN_DUMP" -lt 1 ] || [ "$IN_DUMP" -ne "$LIVE" ] || [ "$FLYWAY" -lt 1 ]; then
  echo "백업 검증 실패: 덤프 표 $IN_DUMP / DB 표 $LIVE / flyway $FLYWAY" >&2
  exit 1
fi
mv "$TMP" "$FILE"

# 일요일(UTC)은 주간, 매달 1일(UTC)은 월간으로 함께 보관 (하드 링크 — 공간을 더 쓰지 않음)
[ "$(date -u +%u)" = 7 ] && ln -f "$FILE" "$ROOT/weekly/"
[ "$(date -u +%d)" = 01 ] && ln -f "$FILE" "$ROOT/monthly/"

# 오늘 백업이 성공했을 때만 오래된 것을 지운다 (이 스크립트가 만든 이름만)
find "$ROOT/daily"   -maxdepth 1 -name 'ledger-*.dump' -mtime +"$KEEP_DAILY_DAYS"   -delete
find "$ROOT/weekly"  -maxdepth 1 -name 'ledger-*.dump' -mtime +"$KEEP_WEEKLY_DAYS"  -delete
find "$ROOT/monthly" -maxdepth 1 -name 'ledger-*.dump' -mtime +"$KEEP_MONTHLY_DAYS" -delete

date -u +%Y-%m-%dT%H:%M:%SZ > "$ROOT/last-success"
echo "백업 완료: $FILE ($(stat -c %s "$FILE") bytes, 표 $IN_DUMP개)"
