# HADDAD IPTV

Lecteur IPTV pour Android TV et téléphone (Android 5.0 et plus).
L'application ne contient aucune chaîne : ajoute ta propre liste.

## Obtenir l'APK (sans rien installer)
1. Crée un compte sur github.com, puis un nouveau dépôt privé.
2. Décompresse le zip sur ton PC. Sur la page du dépôt : "uploading an existing file",
   glisse tout le contenu du dossier `vybe-iptv`, puis "Commit changes".
3. Vérifie que `.github/workflows/apk.yml` est bien présent. S'il manque (dossier caché),
   fais "Add file" > "Create new file", tape ce chemin comme nom et colle le contenu du fichier.
4. Onglet "Actions" > "APK" > dernière exécution (quelques minutes).
5. En bas de la page, télécharge `vybe-iptv-apk` et décompresse-le : `app-debug.apk`.

Avec Android Studio : ouvre le dossier, puis Build > Build APK(s).

## Installer sur la TV
Copie l'APK sur une clé USB, ouvre-le avec un gestionnaire de fichiers sur la TV
et autorise les "sources inconnues".

Pour installer une nouvelle version construite par GitHub, désinstalle d'abord l'ancienne
(la clé de signature de test change à chaque construction).

## Utilisation
- OK : lire. Appui long sur OK : ajouter ou retirer des favoris.
- En direct : haut / bas pour changer de chaîne, gauche / droite pour le format d'image.
- Films et épisodes : la lecture reprend où elle s'est arrêtée.
- Reconnexion automatique après une coupure de connexion, avec une mémoire tampon plus large.
- Qualité (Auto, 720p, 1080p, 4K) : appui long sur OK pendant la lecture, touche Menu ou bouton "Qualité".
- Onglet Récents : les 30 derniers éléments regardés.
- Xtream : programme en cours et date de fin d'abonnement, si le serveur les fournit.
- Retour : revenir à la liste.
- Bouton "Source" : changer de liste (changer de type de source efface les favoris et les récents).

## Nouveau dans la 3.0
- Barre d'actions en bas pendant la lecture : Retour, Chaînes, Ajuster, Favori, Audio, Qualité, Pause.
- Changer de chaîne ou de piste audio sans sortir du lecteur.
- Numéros devant les chaînes.
- Affiches, année et note réelles pour les films et séries, si tu renseignes une clé TMDB (gratuite sur themoviedb.org, champ dans l'écran "Source"). Sans clé, les affiches de ta propre liste continuent de s'afficher normalement.

## Nouveau dans la 4.0
- L'application s'appelle maintenant HADDAD IPTV, avec ton logo comme icône et comme bannière TV.
- Écran de lancement : le logo s'affiche en plein écran pendant environ 2 secondes avant d'ouvrir l'accueil.

## Nouveau dans la 5.0
- Nouvel accueil façon tableau de bord : menu à gauche (Accueil, En direct, Films, Séries, Favoris, Récents, Source), bandeau en vedette qui change toutes les 5 secondes, ligne de films/séries à faire défiler, et tuiles de catégories en direct.
- Horloge en haut à droite.

## Nouveau dans la 5.1
- Accueil repensé façon catalogue de streaming : bandeau avec badge, note, résumé, boutons Lecture / Plus d'infos et points de pagination.
- Étagères de films et séries groupées par catégorie, à faire défiler horizontalement.
- Barre du haut simplifiée : logo HADDAD IPTV, loupe pour la recherche, roue crantée pour la source.
