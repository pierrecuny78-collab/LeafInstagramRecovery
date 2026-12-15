# LeafInstagramRecovery

Bibliothèque Android hors ligne pour importer, préserver et organiser les médias et métadonnées que l'utilisateur possède ou peut légalement consulter.

## Fonctionnalités de la version 0.6.0
- Import d'une archive ZIP d'export Instagram.
- Archivage local des catalogues `saved_posts.json`, `saved_collections.json` et `saved_music.json`.
- Import des 448 noms de collections Instagram comme catégories modifiables (les publications ne sont pas automatiquement reliées à une collection si l'export ne fournit pas cette relation).
- Correction des textes mal encodés les plus courants.
- Import direct de vidéos choisies dans le sélecteur Android.
- Copie des médias sur un dossier choisi par l'utilisateur, y compris une carte microSD.
- Galerie défilante, filtre vidéos/tous médias, recherche et catégories personnalisables.
- Catégories initiales : À classer, Humour, Musique, Sport, Voyage, Cuisine, Animaux, Tutoriels, Inspiration, Mode, Technologie et Autres.
- Classement d'une vidéo dans une catégorie sans déplacer ni renommer le fichier.
- Ouverture des vidéos avec le lecteur installé sur Android.
- Détection des doublons SHA-256 et conservation des originaux.
- Index locaux persistants et reprise possible en réimportant une archive.

## Organisation du stockage
Les médias sont copiés dans `LeafInstagramRecovery/` sur le support choisi. Les catégories sont conservées dans l'index de l'application pour éviter de casser les chemins lorsque l'utilisateur reclasse un fichier. Les fichiers restent sur la carte SD après désinstallation si le dossier choisi est un dossier partagé, non privé de l'application.

## Sécurité et sauvegarde
- Aucune permission réseau demandée ; l'application fonctionne hors ligne.
- Sauvegarde Android automatique désactivée pour éviter une copie cloud involontaire des index.
- Import JSON plafonné à 64 Mo par fichier ; les archives ne sont jamais extraites selon leurs chemins internes.
- Export ZIP complet du dossier de données partagé `LeafInstagramRecovery` vers un emplacement choisi.

## Limites importantes
L'export Instagram des éléments enregistrés fournit principalement des liens et des métadonnées. Un lien vers un Reel ou une publication n'est pas le fichier vidéo. L'application ne peut classer ni sauvegarder une vidéo absente de l'archive ou des fichiers accessibles à l'utilisateur. Elle ne contourne pas les connexions, contenus privés, DRM ou protections d'accès.

## Compilation
GitHub Actions construit l'APK de débogage à chaque push sur `main`. Ouvrir l'exécution terminée, puis télécharger l'artefact `LeafInstagramRecovery-0.5.0-debug` dans la section Artifacts.


## Bibliothèque de savoir en vidéo (branche de développement)

La branche `feature/instagram-json-library` ajoute un écran « Bibliothèque Reels » pensé comme une grande bibliothèque personnelle, inspirée de Wikipédia pour la recherche et d'Instagram pour le défilement — sans retourner dans Instagram :

- **Barre de recherche avancée tout en haut** : lettre, mot, catégorie, auteur, tag ou titre, avec suggestions immédiates. La recherche porte uniquement sur la bibliothèque locale, jamais sur tout Instagram en direct.
- **Playlists / catégories modifiables librement** : créer, renommer, supprimer, classer une vidéo dans plusieurs playlists, favoris, déjà vu, notes, tags.
- **Description sous chaque vidéo**, modifiable, pour enrichir le savoir ; à défaut, la légende du JSON est affichée.
- **Mode défilement vertical plein écran** comme Instagram, à partir d'une recherche ou d'une catégorie, avec un seul lecteur actif ; lecture **aléatoire** dans toute la bibliothèque ou le filtre courant.
- **Vidéos locales** ajoutées manuellement dans la même bibliothèque, copiées dans le stockage privé de l'APK, lecture intégrée, distinction discrète Instagram/local.
- Analyse récursive des JSON (liens `/reel/`, `/reels/`, `/p/`, `/tv/`, shortcodes, structures imbriquées), aperçu d'import multi-fichiers, correspondances de catégories, fusion sans perte ou remplacement, export JSON réimportable sans perte du classement personnel.
- Lecteur WebView à la demande utilisant l'URL officielle `/embed/`; aucun téléchargement, scraping ni réhébergement des vidéos Instagram.

### JSON originaux intacts (page Paramètres)

Le but est de pouvoir déposer par exemple **un an complet d'Instagram en JSON** :

1. Le fichier externe choisi n'est **jamais modifié**.
2. Une **copie exacte et immuable** est conservée dans le stockage privé de l'APK, nommée par son empreinte SHA-256.
3. La page **Paramètres** liste les JSON enregistrés : nom, taille, date de dépôt, nombre de vidéos détectées, empreinte, état d'intégrité.
4. Modifier, renommer ou supprimer une playlist ne touche **jamais** les JSON originaux : la bibliothèque modifiable et les originaux sont deux couches séparées.
5. Actions distinctes et explicites : vérifier l'original (empreinte), réanalyser/réimporter depuis la copie, retirer ses vidéos de la bibliothèque (original conservé), ou supprimer la copie enregistrée dans l'APK (fichier externe intact).

Un fichier d'essai est disponible dans `docs/exemples/import-instagram-demo.json`. Les tests unitaires couvrent les variantes de clés, les doublons, les liens invalides (Instagram et non-Instagram), l'export/réimport sans perte, la fusion sans écrasement, la recherche avancée, le registre JSON immuable et 10 000 entrées.

**Limites :** l'embed dépend de la disponibilité du contenu et des règles Instagram. Les publications privées, supprimées, restreintes ou exigeant une authentification peuvent ne pas être lisibles, et la lecture Instagram demande une connexion. L'embed ne constitue pas une sauvegarde vidéo hors ligne. La signature Release stable reste à mettre en place avant installation par-dessus une APK existante ; ne pas désinstaller l'application pour tester, les données locales seraient perdues.

### Version 0.8.0 — retour de test réel

- **Titre, auteur et description automatiques** depuis les JSON déposés, y compris les formats réels d'export Instagram (`saved_posts.json` : le titre du parent est l'auteur, lien dans `string_map_data` ; `saved_collections.json` : le titre est la playlist, liens dans `string_list_data`), légendes imbriquées, miniatures `image_versions2`, dates epoch. Seules les notes sont personnelles. Si un JSON ne contient vraiment ni titre ni auteur ni description, l'affichage utilise un repli distinct (auteur, playlist, date, hashtags, code discret) au lieu d'un même nom générique répété ; aucune métadonnée n'est inventée et aucun scraping n'est utilisé.
- **Grille visuelle dense** : miniature portrait dans chaque tuile (miniature du JSON, image extraite des vidéos locales, ou repli visuel distinct par auteur/playlist), titre et auteur lisibles, toucher = regarder en défilement, appui long = classer. Aucune WebView dans les tuiles, chargement paginé pour les grandes bibliothèques.
- **Portrait et paysage** selon la rotation de l'écran : recherche toujours en haut, publications collées de gauche à droite puis de haut en bas, colonnes adaptatives selon la largeur.
- **Ouverture directe sur la Bibliothèque Reels** : l'ancien écran de démarrage n'est plus la porte d'entrée ; ses outils (import ZIP, fichiers, sauvegarde) restent accessibles depuis Paramètres > Outils, sans perte de données.

### Version 0.9.0 — trois pages

Navigation basse en trois pages, inspirée des grandes plateformes vidéo sans copier leur marque :

1. **Bibliothèque** : grille dense portrait/paysage, recherche avancée en haut, miniatures, titre/auteur automatiques, playlists, filtres, tris et aléatoire.
2. **Accueil** : défilement vertical plein écran ; toutes les catégories sont en haut, un toucher sur une catégorie filtre immédiatement le flux à scroller (« Tout » par défaut).
3. **Ajouts** : dépôt et gestion des JSON originaux intacts, vidéos locales, playlists, classement en masse, export, anciens outils et paramètres d'interface persistés (thème, page d'ouverture, densité de grille, titre/auteur sur les tuiles, description en défilement, ordre du flux Accueil, rotation, lecture automatique locale).

### Version 0.9.1 — icône Leaf

Icône adaptive Leaf dédiée : feuille verte et bouton lecture dans un cadre de reel rose, sur fond sombre violet. Déclarée via `android:icon` et `android:roundIcon` (`@mipmap/ic_launcher`, `@mipmap/ic_launcher_round`), avec variante monochrome pour les icônes thématiques Android.
