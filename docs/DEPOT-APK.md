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

## Dépôt automatique depuis GitHub Actions

À ajouter dans le dépôt quand le projet Android y sera (`.github/workflows/android.yml`) :

```yaml
- name: Déposer l'APK dans le dépôt
  if: env.APK_HUB_TOKEN != ''
  env:
    APK_HUB_TOKEN: ${{ secrets.APK_HUB_TOKEN }}
  run: |
    curl -fsS -X POST --data-binary @app/build/outputs/apk/release/app-release.apk \
      -H "X-Admin-Token: $APK_HUB_TOKEN" \
      -H "X-Filename: scolevia-${{ env.VERSION_NAME }}.apk" \
      -H "X-Version: ${{ env.VERSION_NAME }} (${{ env.VERSION_CODE }})" \
      -H "X-Note: ${{ github.sha }} · ${{ github.ref_name }}" \
      https://scolevia.deloffre.fr/apk/upload
```

Le secret `APK_HUB_TOKEN` doit contenir la valeur d'`ADMIN_TOKEN` du serveur.
Sans ce secret, l'étape s'ignore et le build reste vert.

## Limites

- 200 Mo maximum par fichier, extension `.apk` obligatoire
- rétention automatique : au-delà de `APK_KEEP` (4 par défaut ici), les APK les
  plus anciens sont supprimés du volume et de `/data/apk.json`
