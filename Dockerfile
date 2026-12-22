# syntax=docker/dockerfile:1

# ---- build -----------------------------------------------------------------
FROM maven:3.9-eclipse-temurin-21 AS build
WORKDIR /build

# Resolve dependencies first so they are cached until pom.xml changes.
COPY nutri-track-bot/pom.xml .
RUN --mount=type=cache,target=/root/.m2 mvn -B -q dependency:go-offline

COPY nutri-track-bot/src ./src
RUN --mount=type=cache,target=/root/.m2 mvn -B -q package -DskipTests

# ---- runtime ---------------------------------------------------------------
FROM eclipse-temurin:21-jre

# The weekly report chart is drawn with Java AWT in headless mode, which needs fontconfig and a font with
# Latin and Cyrillic glyphs (DejaVu). The Temurin image ships both today; installing them explicitly keeps
# the chart working if the base image ever drops them.
# curl: the container healthcheck (docker-compose.yml); also installed explicitly for the same reason.
RUN apt-get update \
    && apt-get install -y --no-install-recommends curl fontconfig fonts-dejavu-core \
    && rm -rf /var/lib/apt/lists/* \
    && fc-list | grep -qi dejavu

# /data/import: download cache of the importer and the weekly refresh; /data/packs: offline packs for the mobile
# app. Both are volumes in docker compose: a new named volume takes the owner of the directory in the image.
RUN groupadd --system app && useradd --system --gid app --no-create-home app \
    && mkdir -p /data/import /data/packs && chown app:app /data/import /data/packs
WORKDIR /app
COPY --from=build /build/target/nutri-track-bot.jar /app/app.jar

USER app
EXPOSE 8080
# 70 % of the container's memory limit is heap; the rest is for metaspace, threads and buffers (about 250 MB measured,
# so a limit of 1 GB is the smallest that works).
ENV JAVA_TOOL_OPTIONS="-XX:MaxRAMPercentage=70 -XX:+ExitOnOutOfMemoryError -Djava.awt.headless=true"
ENTRYPOINT ["java", "-jar", "/app/app.jar"]
