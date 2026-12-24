#!/bin/sh
# Puts a dump of deploy/backup.sh back into the database of this server. REPLACES the whole database.
#
#   deploy/restore.sh latest --yes                      the newest dump in the backups volume
#   deploy/restore.sh weekly/nutri_bot-<...>.dump --yes   another one (docker compose exec backup sh /deploy/backup.sh list)
#   deploy/restore.sh /home/me/nutri_bot.dump --yes     a file on the server (a copy you brought back to it)
#
# It stops the app, saves what the database holds now (if anything) to /backups/before-restore, creates the database
# again, restores the dump and starts the app. RUNBOOK "Backup and restore".
set -eu
cd "$(dirname "$0")/.."

if [ $# -ne 2 ] || [ "$2" != "--yes" ]; then
    sed -n '2,9s/^# \{0,1\}//p' deploy/restore.sh
    exit 2
fi

say() { echo "== $*"; }
backup() { docker compose exec -T backup sh -c "$1"; }
# SQL from stdin, in the given database or the app's own.
sql() {
    docker compose exec -T postgres sh -c \
        'psql -v ON_ERROR_STOP=1 -qAt -F " " -U "$POSTGRES_USER" -d "${1:-$POSTGRES_DB}" -v db="$POSTGRES_DB"' psql "${1:-}"
}

docker compose up -d --wait postgres
docker compose up -d backup

case "$1" in
latest)
    dump=$(backup 'sh /deploy/backup.sh latest')
    [ -n "$dump" ] || { echo "There is no dump in the backups volume" >&2; exit 1; }
    ;;
daily/* | weekly/* | before-restore/*)
    dump=/backups/$1
    ;;
*)
    [ -f "$1" ] || { echo "No such file: $1" >&2; exit 1; }
    dump=/tmp/restore.dump
    docker compose cp "$1" "backup:$dump"
    ;;
esac
say "Checking $dump"
backup "pg_restore --list '$dump' > /dev/null"

say "Stopping the app"
docker compose stop app
if [ "$(echo "select to_regclass('nutri_bot.relay_device') is not null" | sql)" = t ]; then
    say "Saving the current database to /backups/before-restore"
    # The copy of the restore before this one goes; the dump that is being restored stays.
    backup "mkdir -p /backups/before-restore &&
        find /backups/before-restore -name '*.dump' ! -path '$dump' -exec rm -f {} + &&
        pg_dump --format=custom --no-owner --no-privileges --exclude-table-data='nutri_bot.off_product' \
            --exclude-table-data='nutri_bot.stg_*' --file=\"/backups/before-restore/\$(date -u +%Y-%m-%d-%H%M%S).dump\""
fi

say "Creating the database again"
sql postgres <<'SQL'
drop database if exists :"db" with (force);
create database :"db";
SQL

say "Restoring"
backup "pg_restore --exit-on-error --no-owner --no-privileges -d \"\$PGDATABASE\" '$dump' && rm -f /tmp/restore.dump"
# The dump has no Open Food Facts rows. Forget that they were loaded, or the next refresh would skip the unchanged file.
sql <<'SQL'
delete from nutri_bot.data_refresh_dataset where dataset = 'off' and not exists (select 1 from nutri_bot.off_product);
analyze;
SQL

say "Starting the app"
docker compose up -d --wait app
docker compose up -d
say "Restored"
sql <<'SQL'
select 'relay devices:', count(*) from nutri_bot.relay_device;
select 'relay messages waiting:', count(*) from nutri_bot.relay_message;
select 'bot users:', count(*) from nutri_bot.users;
select 'foods:', count(*) from nutri_bot.food;
SQL
echo
echo "Open Food Facts and the offline packs are not in the backup. Load and build them now (about as long as a weekly"
echo "refresh; the food search and the relay already work):"
echo "  docker compose run --rm -T importer --refresh-data"
