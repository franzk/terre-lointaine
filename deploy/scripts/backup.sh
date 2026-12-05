#!/usr/bin/env bash
# Sauvegarde locale de Terre Lointaine : dump PostgreSQL + archive des médias.
# Les sauvegardes restent sur le VPS (choix du propriétaire). Filet de sécurité :
# l'export ZIP complet depuis l'administration, à télécharger régulièrement.
set -euo pipefail
# Le VPS est partagé : les sauvegardes ne sont lisibles que par l'utilisateur de déploiement.
umask 077

cd "$(dirname "$0")/.."
set -a; source .env; set +a

RETENTION_DAYS="${RETENTION_DAYS:-14}"
dest="$(pwd)/backups/$(date +%Y-%m-%d_%H%M)"
mkdir -p "$dest"

docker exec tl-db pg_dump -U terre_lointaine -d terre_lointaine --format=custom > "$dest/terre_lointaine.dump"
tar -czf "$dest/media.tar.gz" -C "${TL_MEDIA_PATH}" .

find "$(pwd)/backups" -mindepth 1 -maxdepth 1 -type d -mtime +"${RETENTION_DAYS}" -exec rm -rf {} +
echo "$(date -Is) sauvegarde OK : $dest"
