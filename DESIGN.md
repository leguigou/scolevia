---
name: Scolévia
description: L’espace scolaire de la famille sur Android.
colors:
  header: "#064B41"
  header-dark: "#06192C"
  on-header: "#F5FFFC"
  on-header-dark: "#F2FBFF"
  header-detail: "#C7E9DE"
  header-detail-dark: "#BBDBE7"
  bird: "#A3F3DF"
  bird-dark: "#42E1D2"
  wave-back: "#0B806D"
  wave-back-dark: "#0A5266"
  wave-front: "#41BFA1"
  wave-front-dark: "#078590"
  primary: "#096653"
  primary-dark: "#42E1D2"
  on-primary: "#FFFFFF"
  on-primary-dark: "#062F32"
  primary-container: "#BFE9DA"
  primary-container-dark: "#0E666D"
  on-primary-container: "#0B3B30"
  on-primary-container-dark: "#F1FFFE"
  secondary-container: "#DCEFEA"
  secondary-container-dark: "#153C4A"
  on-secondary-container: "#20594D"
  on-secondary-container-dark: "#A8EDE6"
  surface: "#F3F8F5"
  surface-dark: "#0B2134"
  surface-container-lowest: "#FFFFFF"
  surface-container-lowest-dark: "#081C2D"
  surface-container-low: "#FCFEFD"
  surface-container-low-dark: "#10293D"
  surface-container: "#EAF4EF"
  surface-container-dark: "#123047"
  surface-container-high: "#D9F0E7"
  surface-container-high-dark: "#1B3B52"
  surface-variant: "#E2EDE8"
  surface-variant-dark: "#19374C"
  on-surface: "#132D27"
  on-surface-dark: "#EBF8FF"
  on-surface-variant: "#48635B"
  on-surface-variant-dark: "#ADC6D5"
  outline: "#6D857B"
  outline-dark: "#6B8C9C"
  outline-variant: "#D0E4DC"
  outline-variant-dark: "#2C4E62"
  error-container: "#FBE4E5"
  error-container-dark: "#482C3D"
  on-error-container: "#822D3D"
  on-error-container-dark: "#FFC7CC"
  launcher: "#137565"
  on-launcher: "#FFFFFF"
typography:
  headline:
    fontFamily: Plus Jakarta Sans
    fontSize: "28sp"
    fontWeight: 800
    lineHeight: "36sp"
  title:
    fontFamily: Plus Jakarta Sans
    fontWeight: 700
  body:
    fontFamily: Plus Jakarta Sans
    fontWeight: 400
rounded:
  small: "10dp"
  medium: "16dp"
  large: "24dp"
spacing:
  dashboard-inset: "14dp"
  setup-inset: "20dp"
components:
  home-header:
    backgroundColor: "{colors.header}"
    textColor: "{colors.on-header}"
  home-header-dark:
    backgroundColor: "{colors.header-dark}"
    textColor: "{colors.on-header-dark}"
  panel:
    backgroundColor: "{colors.surface-container-low}"
    textColor: "{colors.on-surface}"
    rounded: "{rounded.medium}"
  panel-dark:
    backgroundColor: "{colors.surface-container-low-dark}"
    textColor: "{colors.on-surface-dark}"
    rounded: "{rounded.medium}"
---

# Scolévia

## Overview

**Une journée scolaire visible d’un coup d’œil.** L’oiseau au trait, le nom « scolévia » en minuscules et les deux vagues de l’en-tête reprennent les maquettes de référence. L’accueil passe de la date aux enfants, puis à l’emploi du temps, aux notes et aux devoirs. Les couleurs servent aux commandes et aux états, tandis que les matières et les résultats restent faciles à lire.

## Colors

Le thème **Menthe et forêt** pose un en-tête vert profond sur un fond clair. **Bleu nuit et turquoise** conserve la même hiérarchie avec des panneaux bleu ardoise et des accents turquoise. L’application suit Android par défaut. Le réglage **Apparence** du menu latéral permet de choisir une palette.

| Usage | Rôle | Menthe et forêt | Bleu nuit et turquoise |
| --- | --- | --- | --- |
| En-tête et accueil de connexion | `header` | `#064B41` | `#06192C` |
| Titre sur l’en-tête | `onHeader` | `#F5FFFC` | `#F2FBFF` |
| Date sur l’en-tête | `headerDetail` | `#C7E9DE` | `#BBDBE7` |
| Oiseau dans l’en-tête | `bird` | `#A3F3DF` | `#42E1D2` |
| Vague arrière | `waveBack` | `#0B806D` | `#0A5266` |
| Vague avant | `waveFront` | `#41BFA1` | `#078590` |
| Action principale, valeurs des notes et icônes | `primary` | `#096653` | `#42E1D2` |
| Texte sur le bouton principal | `onPrimary` | `#FFFFFF` | `#062F32` |
| Filtre ou entrée du menu sélectionnés | `primaryContainer` | `#BFE9DA` | `#0E666D` |
| Texte du filtre ou de l’entrée sélectionnés | `onPrimaryContainer` | `#0B3B30` | `#F1FFFE` |
| En-tête des panneaux de l’accueil | `secondaryContainer` | `#DCEFEA` | `#153C4A` |
| Texte des en-têtes de panneau | `onSecondaryContainer` | `#20594D` | `#A8EDE6` |
| Fond d’écran | `surface` | `#F3F8F5` | `#0B2134` |
| Filtre au repos | `surfaceContainerLowest` | `#FFFFFF` | `#081C2D` |
| Panneaux et menu | `surfaceContainerLow` | `#FCFEFD` | `#10293D` |
| Pastille de note et état vide | `surfaceContainer` | `#EAF4EF` | `#123047` |
| Surface de forte élévation tonale | `surfaceContainerHigh` | `#D9F0E7` | `#1B3B52` |
| Surface secondaire | `surfaceVariant` | `#E2EDE8` | `#19374C` |
| Texte courant | `onSurface` | `#132D27` | `#EBF8FF` |
| Date, classe et légende | `onSurfaceVariant` | `#48635B` | `#ADC6D5` |
| Bordures des contrôles | `outline` | `#6D857B` | `#6B8C9C` |
| Bordures des panneaux et séparateurs | `outlineVariant` | `#D0E4DC` | `#2C4E62` |
| Cours annulé et message d’erreur | `errorContainer` | `#FBE4E5` | `#482C3D` |
| Texte et icône sur l’alerte | `onErrorContainer` | `#822D3D` | `#FFC7CC` |

L’icône du lanceur garde son fond vert `#137565` et son oiseau blanc `#FFFFFF`. Les couleurs du thème sont définies dans [ScoleviaTheme.kt](app/src/main/java/com/scolevia/app/ScoleviaTheme.kt). Associer les fonds à leur rôle de texte et garder au moins 4,5:1 pour les textes courants.

## Typography

Plus Jakarta Sans sert aux titres, aux textes et aux boutons. L’en-tête utilise le titre de 28 sp en graisse 800. Les titres de panneau et les matières se lisent en graisse 700, le texte courant en graisse 400. La taille du texte suit les réglages Android.

## Layout

L’accueil réserve 14 dp sur les côtés, avec un en-tête qui couvre la barre d’état. Les filtres d’enfants reviennent à la ligne quand la largeur manque. Les contrôles principaux ont une cible de 48 dp. Les écrans de connexion sont limités à 500 dp de large et la consultation à 680 dp. Dans le détail des notes, la matière, le commentaire et la date se lisent à gauche, avec le résultat à droite.

## Elevation & Depth

Les panneaux se détachent du fond par leur teinte et une bordure fine. Les en-têtes teintés regroupent les lignes d’une même section. Les aperçus de notes utilisent deux cases côte à côte quand deux résultats sont disponibles.

## Shapes

Les panneaux et le bas de l’en-tête utilisent des coins de 16 dp. Les filtres, les alertes et les pastilles reposent sur des coins de 10 dp. Le volet latéral arrondit ses angles droits à 24 dp.

## Components

- **Accueil**. L’en-tête affiche l’oiseau, la date et l’action d’actualisation. Les panneaux ouvrent le détail du planning, des notes et des devoirs.
- **Filtres d’enfants**. Les avatars s’alignent à droite au même endroit sur tous les écrans. Un avatar sélectionné porte un anneau clair. Une famille avec plusieurs enfants voit leurs résultats ensemble tant qu’aucun avatar n’est sélectionné. Quand PRONOTE ne fournit pas de photo, la première lettre du prénom se place sur un fond réglable depuis le menu.
- **Couleurs d’avatar**. Menthe `#BFE9DA` / `#0B3B30`, bleu `#CBE6FF` / `#133950`, abricot `#FFDEC2` / `#59301B`, lilas `#E7D9FC` / `#453060`, rose `#F9D1DC` / `#612E43` et turquoise `#B8ECE8` / `#123F40`. Chaque paire indique le fond puis le texte.
- **Notifications**. La cloche se place à côté de l’actualisation. Elle ouvre les annulations du jour pour les enfants affichés et la mise à jour de Scolévia lorsqu’elle est disponible.
- **Chargement**. L’oiseau reste fixe au centre d’un anneau animé pendant la lecture des données. Le téléchargement utilise une piste arrondie de 10 dp sans repère de fin. Le pourcentage s’aligne à droite et le libellé indique la vérification du fichier avant l’installation.
- **Scanner QR**. Le scanner s’ouvre en portrait. Quatre coins turquoise `#42E1D2` délimitent la zone carrée de lecture et le voile bleu nuit `#06192C` atténue le reste de l’image.
- **Devoirs**. Les filtres « Tous », « À faire » et « Terminés » contrôlent la liste. Une date et son compteur précèdent les cartes de matières repliables. Un cercle coché et une consigne barrée indiquent un devoir terminé. Les coches sont enregistrées sur l’appareil, par élève.
- **Fiche de devoir**. Toucher la consigne ouvre son détail et ses ressources. La case de suivi est une action distincte. Un devoir coché reste visible dans « À faire » jusqu’au changement de filtre. Les documents s’ouvrent depuis la fiche et s’enregistrent via le sélecteur Android.
- **Connexion**. Un bandeau sous la barre d’état indique la connexion à PRONOTE ou la lecture d’un QR code, avec le profil choisi. Il reste visible au-dessus du contenu pendant le défilement. Les erreurs s’affichent en haut de la page ou du formulaire.
- **Disciplines et moyennes**. Le tableau comporte trois colonnes « Discipline », « Coeff. » et « Moyenne ». La moyenne de l’élève est en gras et celle de sa classe apparaît en plus petit juste dessous, y compris au pied du tableau. Le barème s’affiche pour les moyennes qui ne sont pas sur 20. Toucher une discipline ouvre ses évaluations. Un tiret indique un coefficient ou une moyenne de l’élève indisponible dans PRONOTE.
- **Alerte**. Un cours annulé s’affiche en rose lorsque le planning PRONOTE indique une annulation pour le jour même.
- **Emploi du temps**. Les vues Jour et Semaine placent chaque cours à son heure sur une grille verticale. L’axe horaire reste visible lors du défilement horizontal. Le zoom s’effectue par pincement ou avec les deux actions de zoom. Les teintes de matière `#299777`, `#3E92BF`, `#A275C5`, `#B78838`, `#CB6D84` et `#449EA4` se mélangent à `surfaceContainerHigh` à 22 %. Un cours annulé utilise `errorContainer` et porte le libellé « Annulé ».
- **Menu**. Accueil, emploi du temps, cahier de textes, notes, enfants et paramètres regroupent les destinations disponibles. La ligne sélectionnée reprend le fond menthe ou turquoise de la palette.
