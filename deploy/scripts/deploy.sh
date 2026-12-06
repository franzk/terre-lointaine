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

# L'API tourne sous l'utilisateur de déploiement : elle écrit dans le dossier des médias,
# qui lui appartient (montage du disque de l'hôte).
export TL_UID TL_GID
TL_UID="$(id -u)"
TL_GID="$(id -g)"

# Médias non indexables tant que le site est caché.
export TL_MEDIA_ROBOTS
if [[ "${TL_SITE_LOCKED:-true}" == "false" ]]; then TL_MEDIA_ROBOTS="all"; else TL_MEDIA_ROBOTS="noindex, nofollow"; fi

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
# « || true » : sans crontab existante, crontab -l et grep -v échouent, et avec pipefail
# cela installerait une crontab vide puis ferait échouer le déploiement.
{ crontab -l 2>/dev/null | grep -vF "${marker}" || true; echo "${line}"; } | crontab -
echo "✅ Cron de sauvegarde installé (03:30 chaque jour)"

# Images du projet qui ne servent plus (chaque déploiement ajoute un tag sha-<commit>).
# Filtre sur le label OCI posé au build : les images des autres projets du VPS ne sont pas touchées.
# Un retour arrière re-télécharge simplement l'image depuis GHCR.
docker image prune -af --filter "label=org.opencontainers.image.source=https://github.com/franzk/terre-lointaine" >/dev/null
./scripts/status.sh
