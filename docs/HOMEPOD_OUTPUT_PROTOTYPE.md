# Prototype HomePod : émission depuis GlassTV

## Phase 1 (cette branche)
Centre de contrôle → HomePod · Tester / arrêter la capture. Android 10+.
Autoriser l'accès audio puis la projection Android, ouvrir une application et jouer un extrait autorisé pendant quelques secondes. Revenir au centre de contrôle pour consulter le niveau PCM et les sorties RAOP détectées. Arrêter entre chaque application pour remettre le maximum à zéro. Le test s'arrête automatiquement après 3 minutes.
Aucun audio n'est envoyé, stocké ou enregistré en fichier ; seul un niveau sonore est calculé. Le microphone physique n'est pas utilisé. La découverte DNS-SD ne prouve pas qu'une enceinte accepte une session.

Tester séparément : YouTube, IPTV, lecteur local, applications protégées. Un silence peut signifier une restriction Android ou une source silencieuse. Un signal ne prouve pas la compatibilité avec tous les contenus. Sur Android 11, consentement et capture doivent être vérifiés sur la Xiaomi TV Box S gen 2.

## Phase 2 (non implémentée)
Porter le **sender** AirPlay de HomePod Cast (MIT, https://github.com/GeoAtom/HomePodCast) et ses mécanismes de session RAOP (pyatv), négociation/authentification, chiffrement, RTP, horloge NTP, tampon réglable, retransmission, sélection et volume ; ne pas réutiliser le récepteur GlassTV comme émetteur. HomePod Cast utilise WASAPI et des appels Windows non portables. Une implémentation Android doit prendre le PCM 48 kHz du test, le convertir au format négocié et alimenter un flux temps réel borné. Préserver les notices de licence de toute dépendance importée.
Le test de lecture sur HomePod réel est impératif avant publication. Aucun root, contournement DRM ni serveur externe prévu.
L'audio d'autres apps ne peut être capturé que si leur politique l'autorise : https://developer.android.com/media/platform/av-capture
La capture n'est pas un changement de sortie système : couper les haut-parleurs TV sans couper les échantillons capturés et compenser le retard vidéo de façon globale doivent aussi être vérifiés. Les 150 ms annoncées sur Windows ne constituent pas une mesure Android.
