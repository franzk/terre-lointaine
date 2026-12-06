# Terre Lointaine — mise en place du serveur

Procédure pour préparer le VPS partagé (celui qui héberge déjà le staging de Sgilt) avant le premier déploiement.
Le cloisonnement est maximal : dossier, réseau, base et volumes propres au projet. Seuls `tl-front` et
`tl-media` rejoignent le réseau partagé de ka-proxy.

## 1. Utilisateur et dossier

```bash
sudo adduser --disabled-password tl-deployer
sudo usermod -aG docker tl-deployer
sudo mkdir -p /home/terre-lointaine-server
sudo chown -R tl-deployer:tl-deployer /home/terre-lointaine-server
```

> Le groupe `docker` donne des droits équivalents à root sur l'hôte. Le cloisonnement entre projets
> repose sur les réseaux, volumes et limites Docker, pas sur l'utilisateur Unix.

## 2. Clé SSH de déploiement

Sur ta machine :

```bash
ssh-keygen -t ed25519 -C "terre-lointaine-github-actions" -f ~/.ssh/terre_lointaine_deploy
```

Sur le serveur, ajoute la clé publique à `/home/tl-deployer/.ssh/authorized_keys` (droits `700` sur `.ssh`,
`600` sur le fichier). La clé privée devient le secret GitHub `SSH_PRIVATE_KEY`.

## 3. ka-proxy

Dans `apps.json` de ka-proxy :

```json
{
  "domains": ["tlne.fr", "www.tlne.fr"],
  "service": "tl-front",
  "port": 3000,
  "certsPath": "/etc/ssl/ka-proxy/tlne.fr"
},
{
  "domains": ["media.tlne.fr"],
  "service": "tl-media",
  "port": 80,
  "certsPath": "/etc/ssl/ka-proxy/tlne.fr"
}
```

- Certificat dans `/etc/ssl/ka-proxy/tlne.fr/fullchain.pem` et `privkey.pem`. Il doit couvrir `tlne.fr`,
  `www.tlne.fr` et `media.tlne.fr` (un `*.tlne.fr` seul ne couvre pas `tlne.fr`).
- `client_max_body_size 50m` au moins pour `tlne.fr` : sans cela, Nginx refuse tout envoi de plus de 1 Mo.
- `proxy_set_header X-Forwarded-For $proxy_add_x_forwarded_for;` pour transmettre l'IP du visiteur.

DNS chez IONOS : enregistrements A pour `tlne.fr`, `www` et `media` vers l'IP du VPS.

Tant que les conteneurs `tl-*` n'existent pas, ka-proxy répond simplement 502 sur ces domaines.

## 4. GitHub

Dans le dépôt → Settings → Environments → créer `production`, puis y ajouter :

| Secret | Contenu |
| --- | --- |
| `SSH_HOST` | IP ou nom du VPS |
| `SSH_USER` | `tl-deployer` |
| `SSH_PRIVATE_KEY` | contenu de `~/.ssh/terre_lointaine_deploy` |
| `SSH_HOST_PATH` | `/home/terre-lointaine-server` |
| `SSH_KNOWN_HOSTS` | clé d'hôte du VPS : sortie de `ssh-keyscan -t ed25519 <IP du VPS>`, à comparer avec `ssh-keygen -lf /etc/ssh/ssh_host_ed25519_key.pub` lancé sur le serveur |
| `TL_DB_PASSWORD` | mot de passe PostgreSQL (`openssl rand -base64 32`) |
| `TL_SITE_PASSWORD` | mot de passe global du site tant qu'il est caché (sans apostrophe) |
| `REGISTRY_TOKEN` | facultatif : PAT `read:packages`, inutile si les images GHCR sont publiques |

| Variable | Valeur |
| --- | --- |
| `TL_SITE_LOCKED` | `true` jusqu'au feu vert, puis `false` |

Dans les réglages de l'environnement `production`, sous **Deployment branches and tags**, limiter à `main`.
Le workflow refuse déjà toute autre branche, mais la règle empêche aussi d'en lire les secrets.

Dans Settings → Code security, activer **Dependency graph**, **Dependabot alerts** et **Dependabot security
updates** : les dépendances npm, Gradle, Docker et Actions sont alors surveillées (voir `.github/dependabot.yml`).

## 5. Déployer

Automatique à chaque fusion sur `main`. À la main : GitHub → Actions → **Build & Deploy** → Run workflow. Le workflow construit les images, les pousse sur GHCR,
copie `deploy/` sur le serveur et lance `scripts/deploy.sh`, qui installe aussi la sauvegarde quotidienne.

Vérifier ensuite : `./scripts/status.sh` dans `/home/terre-lointaine-server`.

Chaque image porte deux tags : sa version (`0.1.0`) et `sha-<commit>`. Le déploiement utilise `sha-<commit>`,
donc **revenir en arrière** = `git revert` du commit fautif sur `main`, qui se redéploie aussitôt.

Au premier build, vérifier la visibilité des paquets `tl-api` et `tl-front` dans GHCR (profil GitHub →
Packages) : s'ils sont privés, renseigner `REGISTRY_TOKEN`, sinon `docker compose pull` échouera.

L'API tourne sous l'utilisateur `tl-deployer` (pour écrire dans `media/`). Pour lancer `docker compose`
à la main, passer par `scripts/deploy.sh` ou exporter `TL_UID=$(id -u) TL_GID=$(id -g)` avant.

## Sauvegardes

`scripts/backup.sh` tourne chaque nuit à 03:30 : dump PostgreSQL et archive des médias dans
`/home/terre-lointaine-server/backups/`, conservés 14 jours. Elles restent sur le VPS : télécharger
régulièrement l'export ZIP complet depuis l'administration (disponible dans une prochaine version).

Restaurer la base :

```bash
docker exec -i tl-db pg_restore -U terre_lointaine -d terre_lointaine --clean < backups/<date>/terre_lointaine.dump
```
