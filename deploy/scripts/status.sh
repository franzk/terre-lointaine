#!/usr/bin/env bash
# État des conteneurs de Terre Lointaine et de leur mémoire.
set -euo pipefail
docker ps --filter "name=tl-" --format "table {{.Names}}\t{{.Status}}\t{{.Image}}"
echo
docker stats --no-stream --format "table {{.Name}}\t{{.MemUsage}}\t{{.CPUPerc}}" tl-db tl-api tl-front tl-media 2>/dev/null || true
