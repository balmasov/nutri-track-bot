#!/bin/sh
# Backups of the database (service "backup" of docker-compose.yml, image postgres:16-alpine, BusyBox sh).
#
#   sh /deploy/backup.sh loop      what the service runs: a dump every day at BACKUP_TIME (UTC)
#   sh /deploy/backup.sh now       one dump at once
#   sh /deploy/backup.sh status    one line about the last one; exit code 1 when there is none from the last 26 hours
#   sh /deploy/backup.sh latest    path of the newest dump
#   sh /deploy/backup.sh list      all dumps
#
# /backups/daily keeps the newest 7 dumps, /backups/weekly the newest 4 (one a week; a hard link, so no extra space
# while the daily one exists). Every run ends with one line in the log of this service (docker compose logs backup).
#
# In the dump: everything except the rows of off_product (Open Food Facts, the largest table, downloaded again by the
# next data refresh) and the importer's staging tables. The USDA foods are in it although they can be imported again:
# their ids are the ones the apps and the offline packs already use, and a new import would number them differently.
# Restore: deploy/restore.sh.
set -eu

DIR=${BACKUP_DIR:-/backups}
KEEP_DAILY=${BACKUP_KEEP_DAILY:-7}
KEEP_WEEKLY=${BACKUP_KEEP_WEEKLY:-4}
MAX_AGE_HOURS=26

line() { # level, text
    level=$1
    shift
    echo "$(date -u +%Y-%m-%dT%H:%M:%SZ) $level  backup $*"
}

newest() { # directory: path of the newest dump, or nothing. The names carry the date, so they sort by age.
    find "$1" -maxdepth 1 -name '*.dump' 2>/dev/null | sort | tail -n 1
}

keep() { # directory, how many of the newest dumps stay
    find "$1" -maxdepth 1 -name '*.dump' | sort -r | tail -n "+$(($2 + 1))" | while read -r old; do rm -f "$old"; done
}

age_hours() {
    echo $((($(date +%s) - $(stat -c %Y "$1")) / 3600))
}

has_tables() { # false on a new server until the app has created them
    [ "$(psql -At -c "select to_regclass('nutri_bot.flyway_schema_history') is not null" 2>/dev/null)" = t ]
}

backup() {
    if ! has_tables; then
        line ERROR "failed: the database does not answer or has no tables"
        return 1
    fi
    mkdir -p "$DIR/daily" "$DIR/weekly"
    started=$(date +%s)
    file="$DIR/daily/nutri_bot-$(date -u +%Y-%m-%d-%H%M%S).dump"
    if ! error=$(pg_dump --format=custom --no-owner --no-privileges --file="$file.part" \
            --exclude-table-data='nutri_bot.off_product' --exclude-table-data='nutri_bot.stg_*' 2>&1) \
            || ! error=$(pg_restore --list "$file.part" 2>&1 >/dev/null); then
        rm -f "$file.part"
        line ERROR "failed after $(($(date +%s) - started)) s: $(echo "$error" | tr '\n' ' ' | cut -c1-300)"
        return 1
    fi
    mv "$file.part" "$file"
    # One a week: when the newest weekly copy is about a week old (6.5 days, so a few minutes do not matter).
    weekly=$(newest "$DIR/weekly")
    if [ -z "$weekly" ] || [ "$(age_hours "$weekly")" -ge 156 ]; then
        ln "$file" "$DIR/weekly/" 2>/dev/null || cp "$file" "$DIR/weekly/"
    fi
    keep "$DIR/daily" "$KEEP_DAILY"
    keep "$DIR/weekly" "$KEEP_WEEKLY"
    line INFO "success: $(basename "$file"), $(stat -c %s "$file") bytes in $(($(date +%s) - started)) s;" \
        "kept: $(find "$DIR/daily" -name '*.dump' | wc -l) daily, $(find "$DIR/weekly" -name '*.dump' | wc -l) weekly"
}

seconds_until() { # HH:MM (UTC)
    now=$(date -u +%s)
    due=$((now - now % 86400 + $(echo "$1" | awk -F: '{ print $1 * 3600 + $2 * 60 }')))
    [ "$due" -gt "$now" ] || due=$((due + 86400))
    echo $((due - now))
}

case "${1:-}" in
loop)
    trap 'exit 0' TERM INT
    pause() { sleep "$1" & wait $!; } # so that "docker compose stop" does not have to wait for the sleep
    # On a new server the app creates the tables first; an empty dump would only take the place of a real one.
    until has_tables; do pause 15; done
    # A new server, or one that was off at the usual time, does not wait until tomorrow.
    last=$(newest "$DIR/daily")
    if [ -z "$last" ] || [ "$(age_hours "$last")" -ge 24 ]; then
        until backup; do pause 600; done
    fi
    while :; do
        pause "$(seconds_until "${BACKUP_TIME:-02:15}")"
        until backup; do pause 1800; done # a failed one is tried again every half hour
    done
    ;;
now)
    backup
    ;;
latest)
    newest "$DIR/daily"
    ;;
list)
    ls -l "$DIR/daily" "$DIR/weekly"
    ;;
status)
    last=$(newest "$DIR/daily")
    if [ -z "$last" ]; then
        echo "no backup yet"
        exit 1
    fi
    hours=$(age_hours "$last")
    echo "$(basename "$last"), $(stat -c %s "$last") bytes, $hours hours ago"
    [ "$hours" -lt "$MAX_AGE_HOURS" ]
    ;;
*)
    echo "usage: backup.sh loop | now | status | latest | list" >&2
    exit 2
    ;;
esac
