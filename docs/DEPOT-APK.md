# Dépôt d'APK

Chaque APK produit s'archive sur `https://scolevia.deloffre.fr/apk/`, du plus
récent au plus ancien, avec sa version, sa taille et son empreinte SHA-256.

## Accès et rétention

Le dépôt est **public** (`APK_PUBLIC=1`) : aucun code à saisir, la liste et les
fichiers sont accessibles directement.

Seuls les **4 derniers APK** sont conservés (`APK_KEEP=4`) : à chaque envoi, et
au démarrage du serveur, les plus anciens sont supprimés du volume et de
l'index. Le fichier servi par `latest.apk` n'est jamais supprimé, même s'il
sort de la fenêtre des 4.

```bash
curl "https://scolevia.deloffre.fr/apk/index.json"
```

Si tu veux refermer le dépôt : retirer `APK_PUBLIC`, définir `APK_CODE` et
redéployer. Sans ni l'un ni l'autre, le dépôt répond `503` « non configuré »
(fail-closed), tandis que `latest.json` / `latest.apk` restent servis pour ne pas
casser les mises à jour de l'appli.

## Mise à jour depuis l'appli (routes publiques)

| Route | Contenu |
|---|---|
| `GET /apk/latest.json` | `{"versionCode": 1, "versionName": "0.1.0", "sha256": "…", "apkUrl": "…/apk/latest.apk", …}` |
| `GET /apk/latest.apk` | le dernier APK |

L'appli consulte `latest.json` au lancement, télécharge l'APK, **vérifie son
SHA-256**, puis lance l'installeur Android. La liste complète et les anciennes
versions restent derrière le code.

**Le serveur retient toujours le plus grand numéro de version** (« 0.1.0 (1) » →
code 1). Incrémenter le `versionCode` à chaque livraison, quelle que soit la
branche qui compile.

## Dépôt manuel

```bash
curl -X POST --data-binary @app-release.apk \
  -H "X-Admin-Token: $ADMIN_TOKEN" \
  -H "X-Filename: scolevia-0.1.0.apk" \
  -H "X-Version: 0.1.0 (1)" \
  -H "X-Note: 4b1c0de · premier build" \
  https://scolevia.deloffre.fr/apk/upload
```

Un fichier déposé directement dans le volume (`/data/apk/`) apparaît aussi dans
l'index : le disque fait foi, l'index JSON n'est qu'un complément.

## Dépôt automatique depuis GitHub

Deux chemins, sans doublon :

- `.github/workflows/android.yml` (le build) compile l'APK, **l'envoie au
  dépôt** puis crée la release GitHub. C'est le chemin normal.
- `.github/workflows/apk-depot.yml` (manuel) republie l'APK d'une release
  existante : Actions → *Dépôt APK* → *Run workflow* → saisir le tag. Utile si
  un envoi a échoué ou si la release a été faite à la main.

Configuration, une seule fois, sur le dépôt :

| Type | Nom | Valeur |
|---|---|---|
| secret | `APK_HUB_TOKEN` | la valeur d'`ADMIN_TOKEN` du serveur |
| variable | `APK_HUB_URL` | l'adresse du serveur (ex. `https://exemple.fr`) |

L'adresse est dans une **variable** et non dans le workflow : le dépôt peut être
public sans y exposer l'infrastructure. Si l'un des deux manque, le workflow
échoue avec un message explicite plutôt que de publier dans le vide.

## Limites

- 200 Mo maximum par fichier, extension `.apk` obligatoire
- rétention automatique : au-delà de `APK_KEEP` (4 par défaut ici), les APK les
  plus anciens sont supprimés du volume et de `/data/apk.json`
