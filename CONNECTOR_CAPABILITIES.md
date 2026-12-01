# Capacités du connecteur PRONOTE

Connecteur Android Kotlin, adapté du protocole utilisé par PronotePy 2.15.7.

| Fonction | Méthode | Parent | Élève | Accès | Vérification |
| --- | --- | --- | --- | --- | --- |
| Démonstration | Connexion HTTPS sur l’instance d’Index Éducation | Oui | Oui | Connexion | Vérifiée sur émulateur Android 11 |
| Connexion directe | Adresse de l’espace, identifiant et mot de passe | Oui | Oui | Connexion | Identifiants publics de la démo |
| Association par QR | Scanner ou importer une capture, puis saisir le code de génération | Implémentée | Implémentée | Connexion | Jeton réel à valider avec un compte |
| ENT ou ÉduConnect | Connexion dans le portail de l’établissement, puis QR généré dans PRONOTE | Via QR | Via QR | Connexion | À valider avec un compte |
| Double authentification par PIN | PIN de sécurité du compte si demandé par PRONOTE | Implémentée | Implémentée | Connexion | À valider avec un compte |
| Élèves rattachés | Liste du compte Parent et changement d’enfant avant lecture | Oui | Profil connecté | Lecture | Deux enfants distincts dans la démo Parent |
| Notes | Périodes et relevé par élève | Oui | Oui | Lecture | Démo publique |
| Devoirs et emploi du temps | Aujourd’hui et les six prochains jours | Oui | Oui | Lecture | Démo publique, selon les données publiées |

Une session reste ouverte en mémoire. La démo publique ne fournit pas de jeton personnel dans le QR. Les fonctions disponibles dépendent des droits et des réglages de l’établissement.
