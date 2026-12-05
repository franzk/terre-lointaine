#!/usr/bin/env bash
# Déploie Terre Lointaine sur le VPS. Lancé par le workflow GitHub "Build & Deploy",
# depuis le dossier de déploiement (ex. /home/terre-lointaine-server), après copie de .env.
set -euo pipefail

cd "$(dirname "$0")/.."

if [[ ! -f .env ]]; then
  echo "❌ .env introuvable dans $(pwd)" >&2
  exit 1
fi
set -a; source .env; set +a

if ! docker network inspect ka-proxy-network >/dev/null 2>&1; then
  echo "❌ Le réseau ka-proxy-network n'existe pas : ka-proxy doit tourner sur ce serveur." >&2
  exit 1
fi

mkdir -p "${TL_MEDIA_PATH}/private" "${TL_MEDIA_PATH}/public"

if [[ -n "${REGISTRY_TOKEN:-}" ]]; then
  echo "${REGISTRY_TOKEN}" | docker login ghcr.io -u "${REGISTRY_USER:-franzk}" --password-stdin >/dev/null
fi

echo "▶ Récupération des images (api ${TL_API_VERSION}, front ${TL_FRONT_VERSION})"
docker compose pull

echo "▶ Démarrage"
docker compose up -d --remove-orphans

echo "▶ Attente de la santé de l'API"
for _ in $(seq 1 40); do
  state=$(docker inspect -f '{{.State.Health.Status}}' tl-api 2>/dev/null || echo "absent")
  if [[ "$state" == "healthy" ]]; then
    echo "✅ tl-api en bonne santé"
    break
  fi
  sleep 5
done
if [[ "${state:-}" != "healthy" ]]; then
  echo "❌ tl-api n'est pas devenue saine. Derniers logs :" >&2
  docker logs tl-api --tail 50 >&2
  exit 1
fi

# Sauvegarde quotidienne, entrée cron idempotente (marquée par un commentaire).
marker="# terre-lointaine-backup"
line="30 3 * * * $(pwd)/scripts/backup.sh >> $(pwd)/backups/backup.log 2>&1 ${marker}"
mkdir -p backups
( crontab -l 2>/dev/null | grep -v "${marker}" ; echo "${line}" ) | crontab -
echo "✅ Cron de sauvegarde installé (03:30 chaque jour)"

docker image prune -f >/dev/null
./scripts/status.sh
