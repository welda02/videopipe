<p align="center"><img src="app/src/main/res/mipmap-xxxhdpi/ic_launcher.png" width="120" alt="Icône de VideoPipe"></p>
<h1 align="center">VideoPipe</h1>
<p align="center">Regarder et écouter des vidéos sur Android, sans publicité, sans compte et sans les services Google.</p>
<p align="center">
<a href="https://github.com/welda02/videopipe/releases">Télécharger</a> &bull;
<a href="#les-ajouts-de-videopipe">Les ajouts</a> &bull;
<a href="#toutes-les-fonctions">Toutes les fonctions</a> &bull;
<a href="#installation">Installation</a> &bull;
<a href="#vie-privée">Vie privée</a> &bull;
<a href="VIDEOPIPE.md">Notes techniques</a>
</p>

> [!NOTE]
> VideoPipe est un fork non officiel de [NewPipe](https://github.com/TeamNewPipe/NewPipe). Il n'est ni
> affilié à l'équipe NewPipe, ni soutenu par elle. Merci de signaler les bugs de VideoPipe
> [ici](https://github.com/welda02/videopipe/issues), pas chez NewPipe.

VideoPipe reprend toutes les fonctions de NewPipe, avec une interface repensée, une file de lecture
plus pratique et le saut automatique des séquences sponsorisées.

## Les ajouts de VideoPipe

### Shorts

- Un écran à part, en pleine hauteur : on glisse vers le haut pour passer au Short suivant, puis aux
  autres Shorts de la chaîne.
- Commentaires, ajout à une playlist, téléchargement et partage à portée de pouce.
- Peut être désactivé dans les paramètres « Vidéo et audio ».

### RTS en direct

- RTS 1, RTS 2, RTS Info et Couleur 3, depuis la liste des services du menu.
- RTS 1, RTS 2 et RTS Info ne sont proposées par la RTS qu'en Suisse et sans VPN.
- VideoPipe n'est pas lié à la RTS.

### SponsorBlock

- Passe automatiquement les séquences sponsorisées des vidéos YouTube, signalées par d'autres
  spectateurs grâce à [SponsorBlock](https://sponsor.ajay.app).
- Les séquences sont colorées en jaune sur la barre de lecture. Revenir en arrière permet de les
  regarder quand même.
- Seuls les sponsors sont passés par défaut. L'autopromotion, les rappels d'abonnement, les intros, les
  outros, les récapitulatifs, les passages sans musique des clips et les digressions s'activent dans
  **Paramètres › Vidéo et audio**, où tout peut aussi être désactivé.

### Interface

- Palette crème et terracotta, thèmes clair et sombre, formes arrondies et grandes vignettes, en grille
  sur tablette.
- Barre de navigation flottante, qui se cache quand on défile. Retoucher un onglet remonte en haut de la
  liste.
- Page d'une vidéo : toutes les actions sont visibles d'un coup, et les commentaires, vidéos similaires
  et informations ont leur propre barre flottante.
- Plein écran avec les commandes en bas, reculer/avancer au centre, et des curseurs de volume et de
  luminosité sur les côtés ; glisser le doigt n'importe où sur l'écran les règle aussi
- Chapitres de la vidéo, y compris ceux qui sont seulement écrits dans la description
- Lecteur aux options regroupées dans de petites pastilles, mini-lecteur en carte arrondie avec la
  progression.
- Panneau d'actions à l'appui long, tirer pour rafraîchir et animations de chargement.

### File de lecture

- Accessible depuis le menu, le mini-lecteur et la page de la vidéo, avec le nombre de vidéos.
- Position dans la file et durée totale affichées.
- « Lire juste après » et « Retirer les vidéos à venir ».
- Glisser une vidéo sur le côté pour la retirer, avec la possibilité d'annuler.
- En option, le bouton retour relance la vidéo précédente de la file.

## Toutes les fonctions

**Regarder et écouter**

- Vidéos jusqu'en 4K, selon ce que propose la vidéo, et directs
- Lecture en arrière-plan, en ne chargeant que le son
- Fenêtre flottante par-dessus les autres applications
- Sous-titres, choix de la piste audio, vitesse de lecture et chapitres
- Reprise de la lecture là où elle s'était arrêtée
- Lecture sur Kodi

**Chercher et découvrir**

- Recherche de vidéos, de musiques, de chaînes, de playlists et d'albums
- Pages des chaînes, tendances et directs
- Commentaires, description et vidéos similaires, que l'on peut aussi masquer

**S'organiser**

- Nouveautés vite actualisées : seules les chaînes qui ont publié quelque chose sont chargées en
  entier. Actualisation en arrière-plan en option
- Vidéos à venir regroupées sur une ligne discrète, à déplier d'un appui
- Abonnements aux chaînes sans compte, réunis en groupes
- Fil des nouvelles vidéos et notifications
- Playlists locales et favoris
- Historique de lecture et de recherche, que l'on peut désactiver ou effacer
- Téléchargement des vidéos, du son et des sous-titres
- Export et import des données et des abonnements

**Services pris en charge** : YouTube et YouTube Music, PeerTube, SoundCloud, Bandcamp et media.ccc.de.
SponsorBlock ne concerne que YouTube.

## Installation

Il faut Android 6.0 ou une version plus récente.

1. Télécharger le dernier APK depuis les [Releases](https://github.com/welda02/videopipe/releases).
2. L'ouvrir sur le téléphone ou la tablette, et autoriser l'installation si Android le demande.

VideoPipe s'installe à côté de NewPipe, sans le remplacer. Pour le mettre à jour, il suffit d'installer
le nouvel APK par-dessus l'ancien. L'app peut prévenir par une notification quand une nouvelle version
sort (Paramètres → Mises à jour).

VideoPipe n'est pas sur le Google Play Store, dont les conditions interdisent ce type d'application.

## Vie privée

- Aucun compte n'est nécessaire. Les abonnements, les playlists et l'historique restent sur l'appareil.
- L'application se connecte directement aux services consultés, qui voient donc l'adresse IP comme lors
  d'une visite sur leur site.
- Quand SponsorBlock est activé, seul le début du hachage de l'identifiant de la vidéo est envoyé à
  `sponsor.ajay.app`, qui ne sait donc pas exactement quelle vidéo est regardée.

## Compiler l'application

```bash
./gradlew assembleDebug -DskipFormatKtlint
```

Les différences avec NewPipe, les branches et la signature des APK sont décrites dans
[VIDEOPIPE.md](VIDEOPIPE.md).

## Remerciements et licence

VideoPipe existe grâce au travail de l'[équipe NewPipe](https://github.com/TeamNewPipe) et de ses
contributeurs, que l'on peut [soutenir ici](https://newpipe.net/donate). Les séquences sponsorisées
viennent de la base de données de [SponsorBlock](https://sponsor.ajay.app), sous licence
[CC BY-NC-SA 4.0](https://creativecommons.org/licenses/by-nc-sa/4.0/).

VideoPipe est un logiciel libre, distribué sous licence [GNU GPL](LICENSE), version 3 ou ultérieure.
