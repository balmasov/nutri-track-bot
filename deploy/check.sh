#!/bin/sh
# Is the server well? Prints health, disk, the last refresh, the last backup and the relay's size; needs no other
# service. Exit code 0 = fine; 1 = something needs attention, and the first lines say what.
#
#   deploy/check.sh           the report
#   deploy/check.sh --quiet   prints only when something is wrong (for cron: no mail when all is well)
#
# How to run it from cron and have the output mailed: docs/deploy/RUNBOOK.md, "Checks".
# Counts and sizes only: nothing it prints says who uses the app.
set -u
cd "$(dirname "$0")/.." || exit 1

DISK_PERCENT=${CHECK_DISK_PERCENT:-80}   # a fuller disk is a problem
REFRESH_DAYS=${CHECK_REFRESH_DAYS:-9}    # an older last good refresh is a problem (it runs every 7 days)
CERT_DAYS=${CHECK_CERT_DAYS:-14}         # Caddy renews 30 days before the end
NL='
'
problems=
report=

say() { report="$report$*$NL"; }
problem() { problems="${problems}PROBLEM: $*$NL"; }
sql() {
    echo "$1" | docker compose exec -T postgres sh -c \
        'psql -v ON_ERROR_STOP=1 -qAt -F "|" -U "$POSTGRES_USER" -d "$POSTGRES_DB"' 2>&1
}
size() { # bytes, readable
    awk -v b="${1:-0}" 'BEGIN { split("B KB MB GB TB", u, " "); i = 1; while (b >= 1000 && i < 5) { b /= 1000; i++ }
        printf(i == 1 ? "%d %s" : "%.1f %s", b, u[i]) }'
}
setting() { # a value from .env
    sed -n "s/^$1=//p" .env 2>/dev/null | tail -n 1
}

say "Server check $(date -u '+%Y-%m-%d %H:%M UTC')"

# --- services -------------------------------------------------------------------------------
say "" && say "Services"
for service in $(docker compose config --services); do
    id=$(docker compose ps -aq "$service" | head -n 1)
    [ "$service" != importer ] || continue
    if [ -z "$id" ]; then
        problem "$service is not running"
        say "  $service: no container"
        continue
    fi
    state=$(docker inspect -f '{{.State.Status}}, {{if .State.Health}}{{.State.Health.Status}}{{else}}no health check{{end}}, restarts: {{.RestartCount}}, since {{printf "%.16s" .State.StartedAt}}' "$id")
    say "  $service: $state"
    case "$state" in
    "running, healthy"* | "running, starting"*) ;;
    *) problem "$service is $state" ;;
    esac
done
health=$(curl -fsS -m 10 "http://127.0.0.1:$(setting SERVER_PORT | grep . || echo 8080)/actuator/health/readiness" 2>&1) ||
    problem "the app does not answer: $health"

domain=$(setting PUBLIC_DOMAIN)
[ -n "$domain" ] || domain=$(setting MINIAPP_DOMAIN)
if [ -n "$domain" ] && docker compose ps --services --status running | grep -qx caddy; then
    # From this computer, with the certificate checked (not for the rehearsal's own CA).
    insecure=
    [ "$(setting CADDY_TLS)" != "tls internal" ] || insecure=-k
    if answer=$(curl $insecure -fsS -m 10 --resolve "$domain:443:127.0.0.1" "https://$domain/api/app/v1/status" 2>&1); then
        say "  https://$domain: $answer"
    else
        problem "https://$domain does not answer: $answer"
    fi
    end=$(echo | openssl s_client -connect 127.0.0.1:443 -servername "$domain" 2>/dev/null | openssl x509 -noout -enddate 2>/dev/null | cut -d= -f2)
    if [ -n "$end" ]; then
        days=$((($(date -d "$end" +%s) - $(date +%s)) / 86400))
        say "  certificate: $days days left"
        [ -n "$insecure" ] || [ "$days" -ge "$CERT_DAYS" ] || problem "the certificate of $domain ends in $days days"
    fi
fi

# --- disk -----------------------------------------------------------------------------------
say "" && say "Disk"
root=$(docker info -f '{{.DockerRootDir}}' 2>/dev/null)
[ -d "$root" ] || root=/
used=$(df -P "$root" | awk 'NR == 2 { print $5 + 0 }')
say "  $(df -Ph "$root" | awk 'NR == 2 { print $3 " of " $2 " used (" $5 "), " $4 " free" }')"
[ "$used" -lt "$DISK_PERCENT" ] || problem "the disk is $used % full"
project=$(docker compose config --format json | sed -n 's/^  "name": "\(.*\)",*$/\1/p' | head -n 1)
volumes=$(docker system df -v --format '{{range .Volumes}}{{println .Name .Size}}{{end}}' | grep "^${project}_" | sort)
say "$(echo "$volumes" | sed "s/^${project}_\([^ ]*\) /  volume \1: /")"

# --- weekly refresh -------------------------------------------------------------------------
say "" && say "Weekly data refresh"
if last=$(sql "select status, to_char(started_at at time zone 'utc', 'YYYY-MM-DD HH24:MI'),
            coalesce(round(extract(epoch from finished_at - started_at) / 60)::text, '-'), coalesce(error, ''),
            coalesce((extract(epoch from now() - started_at) > 86400)::int, 0)
        from nutri_bot.data_refresh_run order by id desc limit 1"); then
    if [ -z "$last" ]; then
        problem "the food data was never loaded (docker compose run --rm -T importer --refresh-data)"
        say "  never ran"
    else
        status=$(echo "$last" | cut -d'|' -f1)
        say "  last run: $status, started $(echo "$last" | cut -d'|' -f2) UTC, $(echo "$last" | cut -d'|' -f3) minutes"
        [ "$status" != failed ] || problem "the last data refresh failed: $(echo "$last" | cut -d'|' -f4 | cut -c1-300)"
        # Killed (for example out of memory): it never got to write how it ended.
        [ "$status|$(echo "$last" | cut -d'|' -f5)" != "running|1" ] ||
            problem "the last data refresh started more than a day ago and never ended"
    fi
    good=$(sql "select coalesce(floor(extract(epoch from now() - max(finished_at)) / 86400)::int::text, '')
        from nutri_bot.data_refresh_run where status in ('success', 'unchanged')")
    [ -z "$good" ] || say "  last good run: $good days ago"
    [ -z "$good" ] || [ "$good" -le "$REFRESH_DAYS" ] || problem "no good data refresh for $good days"
    say "  database: $(size "$(sql 'select pg_database_size(current_database())')")"
else
    problem "the database does not answer: $last"
fi
manifest=$(curl -fsS -m 10 "http://127.0.0.1:$(setting SERVER_PORT | grep . || echo 8080)/api/app/v1/packs/manifest" 2>/dev/null |
    tr '{' '\n' | sed -n 's/.*"name":"\([a-z_]*\)","version":"\([0-9.-]*\)".*"size":\([0-9]*\),.*/\1 \2 \3/p')
if [ -n "$manifest" ]; then
    say "$(echo "$manifest" | while read -r name version bytes; do echo "  pack $name $version: $(size "$bytes")"; done)"
else
    problem "no offline packs are published"
fi

# --- backup ---------------------------------------------------------------------------------
say "" && say "Backup"
if backup=$(docker compose exec -T backup sh /deploy/backup.sh status 2>&1); then
    say "  last: $backup"
else
    problem "backup: $backup"
    say "  $backup"
fi

# --- relay ----------------------------------------------------------------------------------
say "" && say "Coach relay"
relay=$(sql "select (select count(*) from nutri_bot.relay_device), (select count(*) from nutri_bot.relay_message),
    (select total_bytes from nutri_bot.relay_usage), (select count(*) from nutri_bot.relay_invite where used_at is null)")
say "  devices: $(echo "$relay" | cut -d'|' -f1), messages waiting: $(echo "$relay" | cut -d'|' -f2)" \
    "($(size "$(echo "$relay" | cut -d'|' -f3)")), open invites: $(echo "$relay" | cut -d'|' -f4)"

if [ -n "$problems" ]; then
    printf '%s\n%s' "$problems" "$report"
    exit 1
fi
[ "${1:-}" = --quiet ] || printf 'All is well.\n%s' "$report"
