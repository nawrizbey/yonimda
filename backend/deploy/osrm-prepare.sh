#!/usr/bin/env bash
# Builds OSRM routing data (foot + car, MLD) for Uzbekistan into ./osrm-data.
# Idempotent: skips the download / a profile that is already built. FORCE=1 rebuilds
# everything from a fresh map. Afterwards: docker compose restart osrm-foot osrm-car
# Needs ~3-4 GB RAM and ~2 GB disk while running; takes several minutes.
set -euo pipefail

cd "$(dirname "$0")/.."

IMAGE="${OSRM_IMAGE:-ghcr.io/project-osrm/osrm-backend:v5.27.1}"
URL="${OSRM_PBF_URL:-https://download.geofabrik.de/asia/uzbekistan-latest.osm.pbf}"
DATA_DIR="$(pwd)/osrm-data"
PBF="uzbekistan-latest.osm.pbf"
BASE="uzbekistan-latest.osrm"
FORCE="${FORCE:-0}"

mkdir -p "$DATA_DIR"

if [[ "$FORCE" == "1" || ! -s "$DATA_DIR/$PBF" ]]; then
    echo ">> downloading $URL"
    curl -fL --retry 3 -o "$DATA_DIR/$PBF.part" "$URL"
    mv "$DATA_DIR/$PBF.part" "$DATA_DIR/$PBF"
else
    echo ">> $PBF already downloaded"
fi

for profile in foot car; do
    out="$DATA_DIR/$profile"
    if [[ "$FORCE" != "1" && -f "$out/.done" ]]; then
        echo ">> $profile: already built, skipping"
        continue
    fi
    echo ">> $profile: building"
    mkdir -p "$out"
    # Old build files (same names) are simply overwritten by osrm-extract/partition/customize.
    find "$out" -maxdepth 1 -type f -name "$BASE*" -delete
    cp "$DATA_DIR/$PBF" "$out/$PBF"
    docker run --rm -v "$out:/data" "$IMAGE" osrm-extract -p "/opt/$profile.lua" "/data/$PBF"
    docker run --rm -v "$out:/data" "$IMAGE" osrm-partition "/data/$BASE"
    docker run --rm -v "$out:/data" "$IMAGE" osrm-customize "/data/$BASE"
    find "$out" -maxdepth 1 -type f -name "$PBF" -delete
    date -u +%FT%TZ > "$out/.done"
    echo ">> $profile: done"
done

echo ">> OSRM data ready in $DATA_DIR"
