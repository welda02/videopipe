# VideoPipe

VideoPipe est un fork non officiel de [NewPipe](https://github.com/TeamNewPipe/NewPipe), sous licence
GPL-3.0-or-later. Il n'est ni affilié à l'équipe NewPipe, ni soutenu par elle. Merci de ne pas lui
signaler les bugs de VideoPipe et de ne pas lui proposer ce code : NewPipe refuse les contributions
écrites avec une IA.

## Différences avec NewPipe

- Nom, icône et identifiant (`io.github.welda02.videopipe`) distincts : les deux applications
  peuvent être installées côte à côte.
- Les rapports de plantage ne sont plus adressés à l'équipe NewPipe.
- Tourner l'écran pendant le chargement d'une vidéo ne doit plus relancer la vidéo précédente ni
  fausser le bouton retour.
- Interface repensée : palette crème et terracotta commune à tous les services, onglets en bas avec
  libellés, coins arrondis, grandes vignettes (grille sur tablette), titres en police à empattements.
- Barre de navigation flottante (`FloatingNavBar.kt`) : l'indicateur se glisse d'un onglet à l'autre,
  la barre se cache en défilant, retoucher l'onglet remonte en haut de la liste.
- Silhouettes animées pendant le chargement (`SkeletonLoadingView.kt`), transitions entre les pages,
  panneau d'actions à l'appui long, tirer pour rafraîchir, progression dans le mini-lecteur.
- Shorts (`shorts`) : écran vertical avec son propre lecteur, indépendant du lecteur principal.
- Le menu latéral ne reprend pas ce qui est déjà dans la barre de l'accueil.
- RTS (`rts`) : directs de la RTS dans un écran à part, car la liste des services est figée dans
  NewPipeExtractor. Les flux viennent de `il.srgssr.ch`.
- SponsorBlock (`player/sponsorblock`) : passe les séquences sponsorisées des vidéos YouTube et les
  colore sur la barre de lecture. Réglages dans « Vidéo et audio ». Seul le début du hachage de
  l'identifiant de la vidéo est envoyé à `sponsor.ajay.app`.
- Lecteur en plein écran : `FullscreenLayout.kt` déplace les options sous la barre de lecture,
  `LevelControls.kt` gère les curseurs de volume et de luminosité (boutons et gestes).
- Lecteur et page d'une vidéo : toutes les options sont visibles sans rien déplier, les onglets sous
  la vidéo utilisent la même barre flottante que l'accueil.
- File de lecture : position affichée, « Lire juste après », « Retirer les vidéos à venir »,
  annulation après une suppression, glissement dans les deux sens.
  Elle s'ouvre depuis le menu latéral, le mini-lecteur, la page de la vidéo et après un ajout.
- Nouveautés (`FeedChecker.kt`) : le petit flux public de chaque chaîne YouTube est lu d'abord, ses
  pages ne sont chargées que s'il y a du nouveau, un direct ou une première à venir. Actualisation en
  arrière-plan en option (`FeedRefreshWorker.kt`).
  Les vidéos à venir sont rangées derrière une ligne repliée (`UpcomingHeaderItem.kt`).
- « Signaler un problème » ouvre un ticket GitHub prérempli (`IssueReport.kt`) ; rien ne part seul.
- Nouvelle option « Le bouton retour contrôle la file de lecture » (Vidéo et audio).

## Branches

- `main` : VideoPipe, basé sur les versions stables de NewPipe.
- `dev`, `master` : copies de NewPipe, à ne pas modifier.

## Intégrer une nouvelle version de NewPipe

1. Récupérer le dernier tag stable `vX.Y.Z` de `TeamNewPipe/NewPipe` (pas les branches
   `release/*`, encore en préparation). S'il est déjà dans `main`, il n'y a rien à faire.
2. Créer `sync/vX.Y.Z` depuis `main` et y fusionner le tag avec `git merge` (pas de squash ni de
   rebase), en gardant les différences listées ci-dessus.
3. Lancer `./gradlew assembleDebug testDebugUnitTest -DskipFormatKtlint`.
4. Pousser la branche, puis la fusionner dans `main` seulement si tout passe.

`RebrandStringsTask` remplace « NewPipe » dans les traductions à la compilation : ne pas modifier les
`strings.xml` d'origine. Les textes propres au fork vont dans `videopipe_strings.xml`.

Styles, couleurs et formes propres au fork : `videopipe_styles.xml`, `videopipe_colors.xml`.

## APK signé

Le workflow « VideoPipe APK » publie un APK dans les Releases si ces secrets GitHub Actions existent :
`VIDEOPIPE_KEYSTORE_BASE64` et `VIDEOPIPE_KEYSTORE_PASSWORD`. La clé doit rester la même et ne jamais
être ajoutée au dépôt : sans elle, Android refuse de mettre à jour l'application installée.

Les notes de version vont dans la release, pas dans un fichier du dépôt : le workflow reprend les
sections du dernier commit publié sur `main` (`### Nouveautés`, `### Améliorations`,
`### Corrections`), en points.

L'app vérifie toutes les 12 heures la dernière release avec l'API de GitHub (`NewVersionWorker.kt`,
`VideoPipeRelease.kt`) et compare le numéro à la fin du tag avec le sien. Le tag doit donc garder la
forme `v…-videopipe.N`. L'écran « Mises à jour » n'existe que dans les APK signés avec la clé du
dépôt, dont l'empreinte est dans `ReleaseVersionUtil.kt`.
