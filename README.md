# GlassTV

## Installer sur la TV

### [⬇ Télécharger la dernière préversion GlassTV](https://github.com/pacormn/GlassTv/releases)

Lien direct à ouvrir avec le navigateur de la TV ou Downloader. [Voir la préversion 0.5.15](https://github.com/pacormn/GlassTv/releases/tag/v0.5.15). Installer par-dessus la version précédente sans désinstaller.

## Correctif accueil et HTTPS 0.5.19

L’état « Accueil » utilise désormais le composant réellement choisi par Android. Après installation, ouvrir **Centre de contrôle → Accueil**, choisir GlassTV dans les réglages système, puis tester Maison depuis une autre application. La procédure ADB réversible est décrite plus bas ; le lanceur Android d’origine reste disponible. Si le firmware force encore son lanceur, **Accueil → Options → Retour Maison facultatif** propose un retour automatique vers GlassTV. L’utilisateur doit accepter la description puis activer le service dans Accessibilité. Il ne consulte ni contenu d’écran ni touches et ne transmet aucune donnée ; il peut être désactivé ou mis en pause cinq minutes. Fonction dépendante du firmware.

Pour les vidéos hébergées par Apple, la [racine Apple Inc. Root officielle](https://www.apple.com/certificateauthority/) est intégrée à GlassTV uniquement pour `sylvan.apple.com` (SHA-256 B0B1730ECBC7FF4505142C49F1295E6EDA6BCAED7E2C68C5BE91B5A11001F024, valable jusqu’au 9 février 2035). La validation TLS et du nom d’hôte reste obligatoire, aucun certificat non fiable n’est accepté et aucune requête ne bascule vers HTTP. La lecture réelle des villes reste à vérifier sur la Xiaomi ; si l’erreur persiste vérifier la date et l’heure automatiques de la box.

## Correctif vidéo 0.5.18

Les six collections de villes (29 vidéos) et Océan Apple (21 vidéos) privilégient les variantes SDR 1080p HEVC du [catalogue tvOS utilisé par Aerial Views](https://github.com/theothernt/AerialViews/blob/master/app/src/main/res/raw/tvos27.json), avec repli sur la version H.264 correspondante. Le décodeur précédent est libéré pour les transitions concernées et la télécommande reste utilisable pendant un chargement lent. Les autres sources restent inchangées. Les vérifications du CDN et du catalogue ne remplacent pas un test de lecture sur la box physique.

## AirPlay audio — version 0.5.15

Ouvrir **Centre de contrôle → AirPlay · Activer**. Connecter l’iPhone au même réseau Wi-Fi, puis sélectionner **GlassTV** dans les sorties audio d’Apple Music. Le code d’association apparaît sur la TV. Le titre et la pochette reçus alimentent le bouton supérieur et la carte de lecture du centre de contrôle. Les commandes depuis la TV dépendent du service DACP fourni par l’iPhone.

[Validation Android 11](https://github.com/pacormn/GlassTv/actions/runs/44166483202) : compilation ARM32/ARM64/x86_64, lint, signature, navigation, configuration téléphone avec persistance, lecture vidéo locale et distante, transitions, démarrage du récepteur et réponse RTSP OPTIONS validés. Ces tests ne valident pas une diffusion Apple Music depuis un iPhone réel : cette vérification reste à effectuer sur la box. Cette préversion ne revendique pas une certification AirPlay 2.

Les mises à jour inutiles du texte d’état AirPlay et des informations de lecture ont été supprimées pour éviter les événements d’accessibilité continus.

## Historique

## Version 0.5.9 publiée

Le diaporama TMDB affiche les films en salle et prochaines sorties. Les bannières et les logos du titre sont préchargés avant affichage ; un fondu lent évite le délai de chargement. Le titre apparaît après 3 secondes, en grand avec le logo du film si disponible, puis les genres et la durée sur une même ligne. Le salut est agrandi, les cinq favoris sont centrés et une ombre légère améliore la lisibilité du titre. La clé TMDB n’est plus incluse dans l’APK. Elle est enregistrée dans les données privées de la box, sans sauvegarde Android.

Ouvrir **Centre de contrôle → Configurer TMDB · Téléphone**, scanner le QR code avec l’iPhone connecté au même réseau, puis coller la clé API TMDB v3. Le formulaire local HTTP reste accessible cinq minutes ou jusqu’à fermeture de l’écran. Utiliser son réseau de confiance. Après validation, attendre « Clé enregistrée » sur le téléphone, puis fermer le QR code sur la TV. Le formulaire reste sur la même page et affiche les erreurs de connexion ; la confirmation reste consultable jusqu’à la fermeture ou l’expiration du lien. Une seule saisie suffit : les mises à jour conservent la clé. Le QR code est généré sur la box, sans service externe. La clé n’est jamais affichée par la page, renvoyée au téléphone ou ajoutée aux journaux. La validation vérifie son format ; une clé révoquée ne fournira pas de films.

Les anciennes versions publiques contenaient la clé TMDB : la remplacer côté TMDB avant de saisir la nouvelle clé sur la box.

Pour compiler, conserver uniquement **GLASSTV_SIGNING_JSON** dans les secrets GitHub Actions. Le secret TMDB_API_KEY n’est plus lu. Lancer **Actions → Build GlassTV APK → Run workflow**. Conserver la même clé de signature et installer par-dessus la version existante sans désinstaller pour garder les réglages.

## Accueil et navigation

- « Bonjour Paco » entre 6 h et 18 h, puis « Bonsoir Paco », selon l'heure de la box. Le texte est placé plus haut.
- Cinq emplacements fixes de favoris. La barre défile avec les applications, sans position fixe. La bannière disparaît dans la grille.
- Défilement animé avec déplacements de focus regroupés, sans animation concurrente du ScrollView. Marges autour de la sélection et découpage des lignes hors écran.
- Bouton supérieur arrondi avec animation de focus et survol. Centre de contrôle inspiré du verre translucide, défilant indépendamment des applications.
- Appui long OK sur une application : choisir l'un des cinq favoris à remplacer. Une application déjà favorite échange sa place avec celle choisie.
- Diaporama TMDB des films en salle et prochaines sorties en France, avec possibilité de choisir une bannière locale. L’historique des vidéos regardées n’est pas connecté.

## Économiseur vidéo

Lecteur Media3 avec les 18 vidéos aériennes H.264 1080p de [RobinFrcd / AerialShots](https://github.com/RobinFrcd/AerialShots), réparties entre Océan, Montagnes et Forêts et vallées. Gauche/droite change de vidéo, haut/bas change de catégorie. Un fondu de 2,4 secondes accompagne la transition. Le nom de la catégorie et le titre apparaissent en bas à droite pendant 4,8 secondes. Le cache disque est plafonné à 256 Mo.

Le centre de contrôle permet de choisir une vidéo locale ; privilégier un MP4 H.264. Le mode développeur affiche la version en bas à droite et donne accès au bouton de test de l'économiseur. Une touche quitte la vidéo sans ouvrir une application derrière.

Attribution TMDB dans le centre de contrôle : « This product uses the TMDB API but is not endorsed or certified by TMDB. » Les erreurs de certificat HTTPS sont distinguées des autres échecs. La validation TLS reste active. La lecture d’une nouvelle source distante HTTPS a été vérifiée jusqu’à la première image réellement rendue sur émulateur Android 11, en plus du fichier local H.264. Le résultat sur la Xiaomi physique reste à confirmer. Aucun certificat n’est ignoré ; HTTPS reste obligatoire.

## Télécommande Xiaomi

| Touche | Action dans GlassTV |
| --- | --- |
| Flèches | Naviguer |
| OK | Ouvrir |
| Maintenir OK | Choisir un emplacement favori |
| Retour | Fermer le panneau ou revenir à l'accueil |
| Maintenir Retour | Ouvrir le centre de contrôle |
| Bouton en haut à droite | Ouvrir le centre de contrôle |

Le centre de contrôle conserve le focus jusqu'au dernier bouton. Les gestes Menu restent disponibles pour les télécommandes qui transmettent cette touche.

« Accueil » affiche l’application effectivement résolue par Android pour HOME, et permet de demander le rôle ou d’ouvrir les paramètres d’accueil. Sur certains boîtiers Xiaomi, le rôle seul ne suffit pas. Si GlassTV n’est pas résolu, un ordinateur connecté au boîtier par ADB peut utiliser :

```sh
adb shell cmd package resolve-activity --brief --user current -a android.intent.action.MAIN -c android.intent.category.HOME
adb shell cmd package set-home-activity --user current com.glasstv.launcher/.MainActivity
adb shell cmd package resolve-activity --brief --user current -a android.intent.action.MAIN -c android.intent.category.HOME
```

Notez le composant d’origine indiqué par la première commande pour pouvoir le restaurer avec `set-home-activity`. Testez ensuite la touche Maison depuis une autre application, puis après un redémarrage. Si Android résout GlassTV mais que Maison ouvre encore Android TV, le raccourci du firmware peut imposer le lanceur du constructeur. GlassTV ne désactive pas le launcher système et ne peut pas garantir l’interception globale de Maison.

## Mises à jour

Recherche au retour dans GlassTV, au maximum toutes les six heures, téléchargement automatique et vérification SHA-256, du paquet, de la version et de la compatibilité de signature avant l'installateur Android. L'installation demande la confirmation Android et, si nécessaire, l'autorisation d'installer depuis GlassTV. Une installation silencieuse n'est pas implémentée.

La migration depuis une ancienne signature debug exige une réinstallation. La mise à jour sur la Xiaomi physique reste à valider de bout en bout.

## Compilation et validation

Android 9 minimum / API 28, cible API 35, compatible Android TV 11 / API 30. Java 17, Android Gradle Plugin 8.6.1 et Gradle 8.10.2.

[Validation 0.5.9](https://github.com/pacormn/GlassTv/actions/runs/42500359304) : compilation, lint, signature permanente, démarrage Android 11, navigation et configuration locale, avec test du formulaire dans WebKit (clé invalide, enregistrement sans navigation, confirmation après rechargement et conservation après redémarrage). Le test WebKit utilise un relais local vers l’émulateur ; Safari sur l’iPhone physique reste à confirmer. Le test utilise une clé factice, jamais une clé réelle. La lecture distante de l’économiseur passe désormais dans ce workflow : première image HTTPS requise avant publication. La fluidité et le fonctionnement sur la box physique restent à confirmer.

La Release n'est publiée que si les tests réussissent et que la signature permanente est configurée. Le dépôt est public par choix du propriétaire. Aucune télémétrie ni publicité. Interface inspirée de tvOS, sans affiliation à Apple.
