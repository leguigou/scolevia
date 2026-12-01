# Scolévia

Application Android de consultation de PRONOTE pour les parents et les élèves.

Ce dépôt contient aussi le service web qui sert **la page publique** et **le
dépôt d'APK** sur <https://scolevia.deloffre.fr> :

| URL | Contenu |
|---|---|
| `/` | la landing page (fichiers de `site/`) |
| `/apk/` | le dépôt d'APK (protégé par un code d'accès) |
| `/apk/latest.json` | la dernière version, en JSON (public, pour l'auto-update) |
| `/apk/latest.apk` | le dernier APK (public) |
| `/health` | sonde de santé |

## Structure

```
server/app.py        le service (Python, bibliothèque standard uniquement)
site/                les fichiers statiques servis à la racine
Dockerfile           l'image (python:3.12-alpine, utilisateur non privilégié)
docker-compose.yml   le déploiement (Traefik + volume des APK)
docs/DEPOT-APK.md    le fonctionnement du dépôt et l'envoi depuis la CI
```

## Déploiement

Le conteneur tourne sur le VPS, derrière Traefik, en tant que projet Dokploy
`Scolévia` relié à ce dépôt : **un push sur `main` redéploie**. Les deux
variables à définir dans l'environnement du projet :

| Variable | Rôle |
|---|---|
| `ADMIN_TOKEN` | jeton exigé par `POST /apk/upload` (sans lui, aucun envoi) |
| `APK_CODE` | code d'accès du dépôt (sans lui, le dépôt est fermé) |

Le reste a des valeurs par défaut dans `docker-compose.yml`. Les APK sont
conservés dans le volume Docker `scolevia_data`, donc un redéploiement ne les
efface pas.

## Envoi d'un APK

```bash
curl -X POST --data-binary @app-release.apk \
  -H "X-Admin-Token: $ADMIN_TOKEN" \
  -H "X-Filename: scolevia-0.1.0.apk" \
  -H "X-Version: 0.1.0 (1)" \
  -H "X-Note: premier build" \
  https://scolevia.deloffre.fr/apk/upload
```

Détails, garde-fous et intégration GitHub Actions : `docs/DEPOT-APK.md`.

## Développement

```bash
DATA_DIR=/tmp/scolevia-data SITE_DIR=./site PORT=8099 \
ADMIN_TOKEN=test APK_CODE=test python3 server/app.py
```

Puis <http://127.0.0.1:8099/> pour la page, `/apk/?code=test` pour le dépôt.
