# Runbook: from an empty VPS to a running service

What this gives you: the server for the NutriTrack app (food search, barcodes, offline databases, coach relay, app
version check, privacy policy) on one small VPS, with HTTPS, daily backups and a check that mails you when something is
wrong. The Telegram bot is off; turning it on later is optional ([cutover.md](../cutover.md)).

Do the sections in order the first time. Later you need only ["Checks"](#9-checks),
["App versions"](#10-app-versions), ["Rollback"](#13-rollback) and ["Restore"](#restore).

Commands that start with `$` run on **your computer**, all others on **the server**. Replace `api.example.com` and
`203.0.113.10` with your domain and the server's address.

## 1. Sizing

Measured on December 22, 2026, with the whole system in Docker and the complete data: 446,509 USDA foods and 537,632
products of Open Food Facts.

| | Measured | Take |
|---|---|---|
| **Memory** | 0.9 GB in normal use (app 0.3, database 0.6). 1.5 GB during a weekly refresh. **2.3 GB** when USDA has a new release (importer 1.5, database 0.7) | **4 GB**, plus 2 GB of swap ([section 3](#3-secure-the-server)) |
| **CPU** | Hardly any in normal use. The refresh uses less than half a core on average and 2 to 5 cores for moments | **2 vCPU** |
| **Disk** | About 6.5 GB: images 2.0, database 2.1, food packs 0.2 (two versions), download cache 0.9 while a USDA file is replaced, database copies 0.7 (12 of 54 MB), images' build cache 0.6. With Ubuntu and the swap file about 12 GB | **40 GB** (20 GB is the least) |
| **Traffic** | First refresh 14.8 GB, then up to 14.3 GB every week (Open Food Facts has no smaller file for our fields). The apps need little: all three offline databases together are 97 MB per phone | A plan with 1 TB a month or more |

2 GB of memory is not enough: a refresh with a new USDA release would live from the swap file or be killed. The smallest
server with 2 vCPU, 4 GB and 40 GB of most providers fits. More users need more disk first: a relay message is stored
until it is picked up. All of them together take 2 GB at most (`RELAY_MAX_TOTAL_BYTES`, [section 5](#5-the-files-and-the-settings)),
and that fits too.

## 2. Buy the server and set the DNS record

1. Order the VPS with **Ubuntu 24.04 LTS** and give it your public SSH key while ordering. No key yet:
   `$ ssh-keygen -t ed25519`; the public part is `~/.ssh/id_ed25519.pub`.
2. At your domain's DNS provider add an `A` record `api` → the server's IPv4 address, and an `AAAA` record → its IPv6
   address if it has one. **A wrong AAAA record breaks the certificate**, so leave it out when in doubt.
3. Check from your computer: `$ nslookup api.example.com` must show the server's address. It can take up to an hour.

The app gets the address `https://api.example.com` when it is built (`APP_API_BASE_URL`), and every installed app keeps
using it. So choose a name you will keep, on a domain you own.

## 3. Secure the server

Log in as root once: `$ ssh root@203.0.113.10`.

```sh
apt-get update && apt-get -y upgrade

# A user of your own for everything from now on, with your SSH key.
adduser --gecos "" nutri                 # choose a password; sudo asks for it
usermod -aG sudo nutri
install -d -m 700 -o nutri -g nutri /home/nutri/.ssh
install -m 600 -o nutri -g nutri /root/.ssh/authorized_keys /home/nutri/.ssh/authorized_keys
```

**Open a second terminal and check that `$ ssh nutri@203.0.113.10` and `sudo -v` work before you go on.** Then, as
`nutri`:

```sh
# SSH: keys only, no root. The number in the name matters: the first value found wins, and the images of many
# providers bring a 50-cloud-init.conf that allows passwords.
sudo tee /etc/ssh/sshd_config.d/10-keys-only.conf >/dev/null <<'CONF'
PasswordAuthentication no
KbdInteractiveAuthentication no
PermitRootLogin no
CONF
sudo sshd -t && sudo systemctl restart ssh
sudo sshd -T | grep -E '^(passwordauthentication|permitrootlogin)'   # both must say "no"

# Firewall: SSH, HTTP (for the certificate) and HTTPS.
sudo apt-get install -y ufw
sudo ufw allow 22/tcp && sudo ufw allow 80/tcp && sudo ufw allow 443/tcp && sudo ufw allow 443/udp
sudo ufw --force enable && sudo ufw status

# Security updates by themselves, with a restart at 04:30 UTC when one needs it (all services start again).
sudo apt-get install -y unattended-upgrades
sudo tee /etc/apt/apt.conf.d/52nutritrack >/dev/null <<'CONF'
APT::Periodic::Update-Package-Lists "1";
APT::Periodic::Unattended-Upgrade "1";
Unattended-Upgrade::Automatic-Reboot "true";
Unattended-Upgrade::Automatic-Reboot-Time "04:30";
CONF

# 2 GB of swap: a safety net for the weekly refresh, not a replacement for memory.
sudo fallocate -l 2G /swapfile && sudo chmod 600 /swapfile && sudo mkswap /swapfile && sudo swapon /swapfile
echo '/swapfile none swap sw 0 0' | sudo tee -a /etc/fstab
```

**Docker goes around ufw:** a port that a container publishes is open to the internet whatever ufw says. That is why
`docker-compose.yml` publishes only Caddy's 80 and 443, and the app's port 8080 on `127.0.0.1` only. If your provider
has a firewall of its own, open 22, 80 and 443 there and nothing else.

## 4. Docker, from the official repository

```sh
sudo apt-get install -y ca-certificates curl openssl
sudo install -m 0755 -d /etc/apt/keyrings
sudo curl -fsSL https://download.docker.com/linux/ubuntu/gpg -o /etc/apt/keyrings/docker.asc
sudo chmod a+r /etc/apt/keyrings/docker.asc
echo "deb [arch=$(dpkg --print-architecture) signed-by=/etc/apt/keyrings/docker.asc] https://download.docker.com/linux/ubuntu $(. /etc/os-release && echo "$VERSION_CODENAME") stable" |
  sudo tee /etc/apt/sources.list.d/docker.list >/dev/null
sudo apt-get update
sudo apt-get install -y docker-ce docker-ce-cli containerd.io docker-buildx-plugin docker-compose-plugin
sudo usermod -aG docker nutri            # then log out and in again
docker compose version                   # must be 2.21 or newer
```

Whoever is in the group `docker` can become root on this server. Keep the private key of `nutri` as safe as a root
password.

## 5. The files and the settings

The server needs three things in one directory: `docker-compose.yml`, `deploy/` and `.env`. The program itself comes as
an image that GitHub builds from `master`. The image is public, so no login is needed.

```sh
sudo install -d -o nutri -g nutri /opt/nutritrack && cd /opt/nutritrack
curl -fsSL https://github.com/balmasov/nutri-track-bot/archive/refs/heads/master.tar.gz |
  tar xz --strip-components=1 --wildcards '*/docker-compose.yml' '*/deploy'
cp deploy/production.env.example .env && chmod 600 .env
sed -i "s/^DB_PASSWORD=.*/DB_PASSWORD=$(openssl rand -hex 24)/" .env
nano .env                                # PUBLIC_DOMAIN, and what the table below says
```

`.env` exists only on the server. **Copy it to your password manager:** without `DB_PASSWORD` you can still restore a
backup on a new server, but not open this database again.

| Variable | Value in production | Meaning |
|---|---|---|
| `APP_IMAGE` | `ghcr.io/balmasov/nutri-track-bot:latest` | The program. The deploy job replaces it with the exact version it deployed |
| `COMPOSE_PROFILES` | `https` | Starts Caddy, which gets and renews the certificate |
| `PUBLIC_DOMAIN` | **your domain** | `api.example.com`, without `https://` |
| `DB_NAME`, `DB_USER` | `nutri_bot`, `nutri` | Leave them |
| `DB_PASSWORD` | **random**, set above | Fixed when the database is first created. The database is not reachable from outside |
| `BOT_MODE` | `none` | No Telegram bot, no token needed |
| `DATA_REFRESH_ENABLED` | `false` | The weekly refresh is started by cron in a container of its own ([section 7](#7-weekly-refresh)) |
| `POSTGRES_MEMORY`, `APP_MEMORY`, `IMPORTER_MEMORY` | `1g`, `1g`, `3g` | The most each service may take ([section 1](#1-sizing)) |
| `APP_MIN_SUPPORTED_VERSION_CODE`, `APP_LATEST_VERSION_CODE`, `APP_NOTICE_KEY` | `1`, `1`, empty | [Section 10](#10-app-versions) |
| `PRIVACY_CONTACT_EMAIL`, `PRIVACY_POLICY_DATE` | **fill in after your review** | [Section 11](#11-privacy-policy) |
| `APP_PACKS_SIGNING_KEY` | **the pack signing key**, one line | The app installs a food database only when its list is signed with this key. How to set it: [pack-signing.md](pack-signing.md). A secret, like the database password |

Useful but not needed:

| Variable | Default | Meaning |
|---|---|---|
| `BACKUP_TIME` | `02:15` | When the daily backup runs (UTC) |
| `BACKUP_KEEP_DAILY`, `BACKUP_KEEP_WEEKLY` | `7`, `4` | How many copies stay. The privacy policy says "up to 5 weeks": change it too if you keep more |
| `RELAY_MAX_TOTAL_BYTES` | `2GB` | The most the coach relay may store for all phones together |
| `APP_API_KEY` | empty | If set, the app must be built with the same key. It is not a secret (anyone can read it out of the app); it only keeps out simple scripts |

Every other setting with its default: [`.env.example`](../../.env.example).

## 6. First start

```sh
cd /opt/nutritrack
docker compose pull
docker compose up -d
docker compose ps                        # "healthy" after about a minute; "backup" says "starting" for 5 minutes
```

Then from your computer:

```sh
$ curl https://api.example.com/api/app/v1/status
{"minSupportedVersionCode":1,"latestVersionCode":1,"noticeKey":null}
```

No certificate? `docker compose logs caddy` says why. Nearly always the DNS record doesn't point here yet or port 80 is
closed. Fix it and wait: Caddy tries again by itself.

The food search finds nothing yet. The next section loads the data.

## 7. Weekly refresh

One command loads everything: USDA FoodData Central, Open Food Facts, and the offline databases ("packs") the app
downloads. The first run and every later run are the same command; a later run loads only what has changed.

```sh
cd /opt/nutritrack
nohup docker compose run --rm -T importer --refresh-data > refresh.log 2>&1 &
tail -f refresh.log                      # Ctrl+C stops only the watching
```

`nohup` lets it go on when your SSH connection ends. The last line says how it went:

```
data-refresh status=success run=1 trigger=manual duration_s=… imported=… downloaded_bytes=… packs=… database_bytes=…
```

How long it takes depends on the two sources, not on your server. Measured: 22 minutes for everything when the Open
Food Facts file was already there (13 minutes of it for USDA, whose site is slow and breaks downloads off; the refresh
tries again by itself), and about 10 minutes for Open Food Facts alone. Downloading that file (14.3 GB) comes on top:
minutes on a server with a fast connection, 7 to 11 hours on the home connection where this was tested.

Search and relay work while it runs. If it fails, nothing is published and the apps keep what they have; run it again.

The refresh signs the list of packs with `APP_PACKS_SIGNING_KEY` ([section 5](#5-the-files-and-the-settings)). Check it
after the first run: `curl -s http://localhost:8080/api/app/v1/packs/manifest | grep -c '"signature"'` prints `1`.
With `0` the key is missing, and the apps download no food database from this server. The same packs are also built
every Sunday on GitHub and kept in the release `packs-latest` of the repository, where the apps get them when this
server is down ([pack-signing.md](pack-signing.md)); that needs nothing on the server.

**Start this server's food database empty.** The packs from GitHub and this server's answers fit together only
when both number the foods the same way, and that holds for a database whose foods were all imported by a server
from 2026-12-24 on (id = 10 000 000 000 + FDC id). Check it after the first import:
`SELECT count(*) FROM nutri_bot.food WHERE source LIKE 'fdc%' AND id <> 10000000000 + source_ref::bigint;` must
print `0`. A database copied from an older installation prints more; do not serve the app from it.

**Every week by itself:** `crontab -e`, and add (server time is UTC on a fresh Ubuntu; check with `date`):

```
0 3 * * 0  cd /opt/nutritrack && flock -n refresh.lock docker compose run --rm -T importer --refresh-data > refresh.log 2>&1
```

It runs in a container of its own and not inside the app, so a refresh that needs too much memory can't take the API
down. `check.sh` tells you when a refresh failed or didn't happen for more than 9 days.

## 8. Backup and restore

The service `backup` writes a dump of the database every day at 02:15 UTC and keeps 7 daily and 4 weekly copies.

- **In the backup:** the coach relay (devices, public keys, encrypted messages that wait, open invites), the refresh
  state, the USDA foods with their numbers, and the bot's users if you ever turn it on.
- **Not in it:** Open Food Facts and the packs. One refresh brings them back.

Measured with the complete data: a copy is 54 MB and takes 8 seconds. After the loss of every volume the restore took one
minute; two phones that were connected before it went on without noticing, and a message that was waiting on the relay
arrived. Search and barcodes of USDA foods work at once; the refresh that brings back Open Food Facts and the packs took
30 minutes (without the download of the Open Food Facts file, see [section 7](#7-weekly-refresh)).

```sh
docker compose exec backup sh /deploy/backup.sh list      # all copies with their size
docker compose exec backup sh /deploy/backup.sh now       # one now, for example before a change
docker compose logs backup                                # one line per run
```

### Copies on another computer

The copies are on the same disk as the database. If the server is lost, so are they. Fetch the newest one regularly, for
example weekly from your computer:

```sh
$ ssh nutri@203.0.113.10 'cd /opt/nutritrack && docker compose exec -T backup sh -c "cat \$(sh /deploy/backup.sh latest)"' > nutri_bot-$(date +%F).dump
```

On Windows run this in Git Bash: PowerShell 5 damages binary output. Most providers also sell snapshots of the whole
server; they are a good second copy.

### Restore

**This replaces the whole database.** The script first saves what is there now to `/backups/before-restore`.

```sh
cd /opt/nutritrack
deploy/restore.sh latest --yes                               # the newest copy on this server
deploy/restore.sh weekly/nutri_bot-<date>.dump --yes         # another one from the list
deploy/restore.sh /home/nutri/nutri_bot-<date>.dump --yes    # a file you brought to the server
```

Then load Open Food Facts and build the packs again with the command of [section 7](#7-weekly-refresh). Until it is done
the app's database list can be empty, and barcodes that only Open Food Facts knows are looked up online there, one at a
time.

**A new server after a total loss:** sections 2 to 6, then
`$ scp nutri_bot-<date>.dump nutri@203.0.113.10:`, then `deploy/restore.sh` with that file, then the refresh. If the
address changed, change the DNS record too. The phones of coaches and students log in again by themselves: their keys
are on the phones, and the server has only the public half. Messages sent after the backup was made are lost; the app
sends diary days and plans again when they change.

## 9. Checks

```sh
deploy/check.sh
```

It prints the health of every service, the days left on the certificate, the disk use of every volume, the last refresh,
the packs, the last backup, and how many devices and bytes the relay holds. Counts only, nothing about people. When
something needs you, the first lines start with `PROBLEM:`.

**By mail, every morning, only when something is wrong.** The mail goes through a mailbox you already have, because most
providers block sending mail directly from a VPS. Create an *app password* for that mailbox first, then:

```sh
sudo apt-get install -y msmtp-mta
install -m 600 /dev/null ~/.msmtprc && nano ~/.msmtprc
```

```
defaults
auth on
tls on
logfile ~/.msmtp.log

account default
host smtp.example.com
port 587
from you@example.com
user you@example.com
password THE-APP-PASSWORD
```

Try it: `printf 'Subject: test from the server\n\nHello\n' | sendmail you@example.com`. Then `crontab -e`, and put this
above the refresh line:

```
MAILTO=you@example.com
30 6 * * *  /opt/nutritrack/deploy/check.sh --quiet
0 7 1 * *   /opt/nutritrack/deploy/check.sh
```

The second line mails the full report on the first of every month, so you know that the mail itself still works.

These checks can't tell you that the whole server is down, because then nothing is left to send the mail. For that, let
something outside open `https://api.example.com/api/app/v1/status` once in a while: your phone, or a free uptime service
if you want one.

| It says | Do this |
|---|---|
| `… is not running`, `unhealthy` | `docker compose logs --tail=100 <service>`, then `docker compose up -d` |
| `the disk is … % full` | `docker system df`; `docker image prune -a`; then a bigger disk |
| `the last data refresh failed` | Read the reason, run it again ([section 7](#7-weekly-refresh)). USDA's site hands out a broken file now and then |
| `… started more than a day ago and never ended` | It was killed, mostly for memory: `sudo dmesg \| grep -i oom`. Raise `IMPORTER_MEMORY` or take a bigger server |
| `backup: …` | `docker compose logs backup`, then `docker compose exec backup sh /deploy/backup.sh now` |
| `the certificate … ends in … days` | `docker compose logs caddy`: DNS changed or port 80 closed |

## 10. App versions

The app asks `/api/app/v1/status` which versions the server supports. The numbers are Android `versionCode`s.

| Setting | What the app does |
|---|---|
| its version is below `APP_MIN_SUPPORTED_VERSION_CODE` | Shows "Please update the app" with the store link; its food search and relay stop. The diary goes on working |
| its version is below `APP_LATEST_VERSION_CODE` | One line in More that can be dismissed |

After a release **is available in the store for everyone** (not before: people could not update):

```sh
cd /opt/nutritrack && nano .env          # APP_LATEST_VERSION_CODE=<the new versionCode>
docker compose up -d                     # about half a minute without the API
curl -s https://api.example.com/api/app/v1/status
```

Raise the minimum only when old apps would break or do harm. The server refuses to start when the latest is below the
minimum. `APP_NOTICE_KEY` names a text that the app has built in; an app that doesn't know the key ignores it.

## 11. Privacy policy

`https://api.example.com/privacy` shows the policy in English and Russian. It is a **draft** and says so until you have
read both texts (`nutri-track-bot/src/main/resources/privacy/`) and set `PRIVACY_CONTACT_EMAIL` and
`PRIVACY_POLICY_DATE` in `.env`, then `docker compose up -d`. Google Play needs this address, and it must work without a
login. If the text has to change, change it in the repository, in both languages, and deploy.

## 12. Automatic deploys

Without this section you update by hand: `docker compose pull && docker compose up -d`.

With it, every push to `master` builds the image, copies `docker-compose.yml` and `deploy/` to the server, and restarts
what changed.

1. A key only for GitHub: `$ ssh-keygen -t ed25519 -f github-deploy -N "" -C github-deploy`. Put the content of
   `github-deploy.pub` as a new line into `/home/nutri/.ssh/authorized_keys` on the server.
2. GitHub → repository → Settings → Secrets and variables → Actions → **Secrets**:

   | Secret | Value |
   |---|---|
   | `VPS_HOST` | `203.0.113.10` or the domain |
   | `VPS_USER` | `nutri` |
   | `VPS_SSH_KEY` | the whole content of the file `github-deploy` (the private key); delete the file afterwards |
   | `VPS_DEPLOY_PATH` | `/opt/nutritrack` |
   | `GHCR_READ_TOKEN` | not needed while the image is public |

3. Same page → **Variables**: `DEPLOY_ENABLED` = `true`. Until then the job is skipped.
4. Recommended: Settings → Environments → `production` → Required reviewers → you. Then every deploy waits for your click.

The job writes the exact image into `.env` (`APP_IMAGE=…:<commit>`) and adds a line to `deploys.log`. This key can do
everything on the server. When you stop using it, remove its line from `authorized_keys`.

## 13. Rollback

```sh
cd /opt/nutritrack
tail deploys.log                                          # which image ran when
docker compose exec backup sh /deploy/backup.sh now       # the state before the rollback
sed -i 's|^APP_IMAGE=.*|APP_IMAGE=ghcr.io/balmasov/nutri-track-bot:<older commit>|' .env
docker compose pull app && docker compose up -d
```

Without automatic deploys, find the commit in GitHub → Actions; every push to `master` has its own image tag, the full
commit id.

**When the newer version changed the database** (a new file in `db/migration`): the old program still starts, because it
ignores migrations it doesn't know (one WARN line in the log), but it may not understand a changed table. New columns and tables are harmless. If
something was removed or changed, restore the backup from before the deploy as well.

The next push to `master` deploys the newest version again. Revert the bad change there first, or set `DEPLOY_ENABLED`
to `false`.

## 14. The first week

- **Day 1:** `deploy/check.sh` says "All is well". `docker compose exec backup sh /deploy/backup.sh list` shows a copy.
  Fetch it to your computer. A real phone finds a food, scans a product and downloads a database.
- **Day 2:** restart the server once (`sudo reboot`) and check that everything comes back by itself.
- **Every day:** `docker compose logs --since 24h app | grep -c ERROR` should print 0. Look at memory with
  `docker stats --no-stream`.
- **After the first Sunday:** the refresh ran (`tail -n 1 refresh.log`), and the disk has the room section 1 promises.
- **Once:** restore a backup on purpose, before anybody depends on the server. Then you know that it works and how long
  it takes.
- **Relay:** the number of devices in `check.sh` should grow about as fast as people connect with their coach. Hundreds
  of new devices in a day are not people. The limits (`RELAY_REGISTRATIONS_PER_DAY`, `RELAY_MAX_TOTAL_BYTES`) keep the
  server alive meanwhile. To stop only the relay while you look at it, add this to `deploy/Caddyfile` above the line
  `@app path …`, then `docker compose exec caddy caddy reload --config /etc/caddy/Caddyfile`:

  ```
  handle /api/app/v1/relay/* {
      respond 503
  }
  ```

  The food search goes on. Phones keep their messages and send them later. The next automatic deploy removes the block.
