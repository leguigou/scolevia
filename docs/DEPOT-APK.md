# Dépôt d'APK

Chaque APK produit s'archive sur `https://scolevia.deloffre.fr/apk/`, du plus
récent au plus ancien, avec sa version, sa taille et son empreinte SHA-256.

## Accès

L'accès se fait par un **code** saisi dans un champ unique, à définir dans
`APK_CODE`. Une fois validé, le serveur dépose un cookie signé (HMAC, 30 jours,
`HttpOnly`, `Secure`) : plus rien à retaper ensuite. `/apk/logout` l'efface.

```bash
# le code peut aussi passer en query, pratique pour un script
curl "https://scolevia.deloffre.fr/apk/index.json?code=<code>"
```

Garde-fous :

- **10 essais par 15 minutes et par adresse IP**. L'IP réelle est lue en **fin**
  de chaîne `X-Forwarded-For` (celle que Traefik ajoute) : envoyer soi-même un
  en-tête falsifié ne contourne donc pas le verrou.
- **Fail-closed** : sans `APK_CODE`, le dépôt répond `503` « non configuré » au
  lieu de retomber sur une valeur par défaut connue. Les routes publiques
  `latest.json` / `latest.apk` restent servies pour ne pas casser les mises à
  jour de l'appli.
- Au démarrage, le serveur journalise l'état des variables critiques
  (`OK` / `MANQUE` avec la conséquence), jamais leur valeur.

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
- pas de suppression depuis l'interface : retirer le fichier du volume et son
  entrée de `/data/apk.json`
