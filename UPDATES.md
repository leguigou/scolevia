# Mises à jour Android de Scolévia

L’application consulte le dépôt au démarrage. Android planifie aussi une vérification environ toutes les quatre heures avec Internet. Scolévia affiche la version disponible et peut la signaler dans une notification. Le menu **Mises à jour** est accessible avant la connexion et dans le menu latéral.

## Canal principal

Servir les fichiers suivants sur le même site HTTPS.

| Adresse | Contenu |
| --- | --- |
| `https://scolevia.deloffre.fr/apk/` | Page de téléchargement |
| `https://scolevia.deloffre.fr/apk/latest.json` | Manifeste de la dernière version |
| `https://scolevia.deloffre.fr/apk/Scolevia-<version>.apk` | APK signé et versionné |

Le manifeste suit le format de KinWaypoint. `versionCode` est le numéro de build entier, `versionName` la version affichée, `apkUrl` le fichier HTTPS et `sha256` son empreinte en hexadécimal. `sizeBytes` est informatif. Servir le manifeste avec un cache court ou `Cache-Control: no-cache` et les APK avec le type `application/vnd.android.package-archive`. Publier l’APK en premier et `latest.json` en dernier.

## Publication GitHub Actions

Le workflow Android Scolévia compile et vérifie le projet dans les PR. Sur main, il signe l’APK de test avec SCOLEVIA_DEBUG_KEYSTORE_BASE64, lit les numéros dans l’APK, puis le dépose avec APK_HUB_TOKEN. Avant la publication GitHub, il contrôle le manifeste public et l’empreinte du fichier téléchargé depuis le serveur.

## Préparer une publication

Depuis la racine du projet, compiler un APK dont le `versionCode` est supérieur au dernier publié. Garder la clé de signature des versions déjà distribuées. Cela permet à Android de les remplacer en conservant les réglages.

```powershell
python scripts/prepare_update.py app/build/outputs/apk/debug/app-debug.apk `
  --build-tools "$env:ANDROID_HOME/build-tools/35.0.0" `
  --out build/update-channel/apk
```

Le script lit la version dans l’APK, vérifie la signature et génère le manifeste et le fichier versionné. Ajouter `--reference chemin/vers/APK-precedent.apk` pour contrôler la continuité du certificat. Copier les fichiers générés dans le répertoire web `/apk/`.

## Secours GitHub

Lorsque le dépôt principal est inaccessible ou envoie un manifeste invalide, Scolévia consulte l’actif `version.json` de la version marquée *Latest* sur [leguigou/scolevia](https://github.com/leguigou/scolevia/releases/latest). Générer ce même manifeste avec `--base-url https://github.com/leguigou/scolevia/releases/download/<tag>/`, puis joindre l’APK et le manifeste sous le nom `version.json` à la version GitHub.

Le téléchargement utilise HTTPS. Avant de proposer l’installation, Scolévia vérifie l’empreinte, la version, l’identifiant Android et le certificat de signature. Android demande confirmation et peut demander d’autoriser Scolévia comme source d’installation lors de la première mise à jour.
