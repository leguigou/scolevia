# Scolévia

Application Android de consultation de PRONOTE pour les parents et les élèves.

## Application Android

Prototype Android de consultation de PRONOTE. Kotlin et Jetpack Compose affichent les données. Chaquopy exécute [PronotePy 2.15.7](https://github.com/bain3/pronotepy/releases/tag/v2.15.7) sur le téléphone. Scolévia communique directement avec PRONOTE. Les identifiants, les jetons et les données scolaires restent en mémoire pendant la session.

### Essayer l’APK

1. Installer l’APK de test sur un appareil Android 8 ou plus récent.
2. Choisir **Parent**, puis **Essayer la démo PRONOTE**. Les données proviennent de la [démonstration officielle](https://www.index-education.com/fr/pronote-info191-demo-des-espaces-web-et-mobile.php).
3. Alterner entre **Tous** et un enfant avec les filtres de l’accueil. Les aperçus ouvrent le détail dans **Notes**, **Devoirs** et **Emploi du temps**.
4. Ouvrir le menu latéral, puis **Paramètres** pour essayer les thèmes Menthe et forêt ou Bleu nuit et turquoise.
5. Se déconnecter depuis le menu latéral et recommencer en choisissant **Élève**.

### Essayer avec un compte du collège

Si l’établissement fournit des identifiants PRONOTE directs, choisir le profil correspondant et saisir l’adresse HTTPS de l’Espace Parents ou Élèves, l’identifiant et le mot de passe dans Scolévia.

Si la connexion passe par un ENT ou ÉduConnect, ouvrir d’abord l’espace PRONOTE sur ordinateur. Générer le QR code de configuration de l’application mobile dans PRONOTE, choisir le code à quatre chiffres, puis utiliser **Scanner un QR code PRONOTE** dans Scolévia. Selon le compte, PRONOTE peut aussi demander un PIN de sécurité distinct. [Aide officielle à la configuration mobile](https://docs.index-education.com/docs_fr/fr-pronote-support-fiche-874-3374-configurer-l-application-mobile.php)

Le prototype conserve une seule session à la fois. Un compte Parent permet de passer entre les enfants rattachés au même espace. La prise en charge complète de plusieurs établissements, la reconnexion après fermeture, les notifications et le stockage hors connexion font partie des étapes suivantes. Voir [l’état des vérifications](CONNECTOR_CAPABILITIES.md).

### Compiler

Installer Java 17, Android SDK Platform 35, Android SDK Build-Tools 35.0.0 et Python 3.11. Ouvrir le dossier dans Android Studio ou lancer le wrapper depuis le dossier du projet. Si Gradle ne trouve pas Python 3.11, définir `SCOLEVIA_BUILD_PYTHON` sur le chemin de son exécutable.

```powershell
.\gradlew.bat :app:assembleDebug :app:lintDebug
```

Le fichier installable est généré dans `app/build/outputs/apk/debug/app-debug.apk`.

### Tester le connecteur seul

Le test appelle uniquement la démonstration publique. Les quantités évoluent avec les données publiées.

```powershell
python -m venv .venv
.\.venv\Scripts\python.exe -m pip install pronotepy==2.15.7 pycryptodome==3.21.0
.\.venv\Scripts\python.exe scripts/smoke_pronote.py
```

Les deux palettes et les règles visuelles sont détaillées dans [DESIGN.md](DESIGN.md). Plus Jakarta Sans est distribuée sous [SIL Open Font License](app/FONT-LICENSE-OFL.txt).

La publication des APK et le format du manifeste sont documentés dans [UPDATES.md](UPDATES.md).

## Service web et dépôt APK

Ce dépôt contient aussi le service web qui sert **la page publique** et **le
dépôt d'APK** sur <https://scolevia.deloffre.fr> :

| URL | Contenu |
|---|---|
| `/` | la landing page (fichiers de `site/`) |
| `/apk/` | le dépôt d'APK (public) |
| `/apk/latest.json` | la dernière version, en JSON (pour l'auto-update) |
| `/apk/latest.apk` | le dernier APK |
| `/health` | sonde de santé |

### Structure

```
server/app.py        le service (Python, bibliothèque standard uniquement)
site/                les fichiers statiques servis à la racine
Dockerfile           l'image (python:3.12-alpine, utilisateur non privilégié)
docker-compose.yml   le déploiement (Traefik + volume des APK)
docs/DEPOT-APK.md    le fonctionnement du dépôt et l'envoi depuis la CI
```

### Déploiement

Le conteneur tourne sur le VPS, derrière Traefik, en tant que projet Dokploy
`Scolévia` relié à ce dépôt : **un push sur `main` redéploie**. Variables à
définir dans l'environnement du projet :

| Variable | Rôle |
|---|---|
| `ADMIN_TOKEN` | jeton exigé par `POST /apk/upload` (sans lui, aucun envoi) |
| `APK_PUBLIC` | `1` = dépôt ouvert à tous, sans code d'accès |
| `APK_KEEP` | nombre d'APK conservés (les plus récents), `0` = tout garder |

Sans `APK_PUBLIC=1` **et** sans `APK_CODE`, le dépôt reste fermé (503) : c'est
volontaire, l'ouverture doit être explicite. Les APK sont conservés dans le
volume Docker `scolevia_data`, donc un redéploiement ne les efface pas.

### Envoi d'un APK

```bash
curl -X POST --data-binary @app-release.apk \
  -H "X-Admin-Token: $ADMIN_TOKEN" \
  -H "X-Filename: scolevia-0.1.0.apk" \
  -H "X-Version: 0.1.0 (1)" \
  -H "X-Note: premier build" \
  https://scolevia.deloffre.fr/apk/upload
```

Détails, garde-fous et intégration GitHub Actions : `docs/DEPOT-APK.md`.

### Développement

```bash
DATA_DIR=/tmp/scolevia-data SITE_DIR=./site PORT=8099 \
ADMIN_TOKEN=test APK_CODE=test python3 server/app.py
```

Puis <http://127.0.0.1:8099/> pour la page, `/apk/?code=test` pour le dépôt.
