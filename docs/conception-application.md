# Application Dixit : conception

## But

Parler dans son téléphone et voir le texte s'écrire sur n'importe quel ordinateur, là où se trouve le curseur, sans rien y installer. L'application doit se comprendre sans mode d'emploi : on ouvre, on voit si la carte est connectée, on maintient l'écran pour parler, on relâche pour arrêter.

**Réussi si :**
- un appui suffit, sans regarder le téléphone pendant la dictée ;
- aucun mot n'est perdu au début ni à la fin de la dictée ;
- un texte qui n'a pas été écrit est toujours signalé.

**Raté si** l'application écoute sans qu'on le sache, perd du texte en silence ou écrit deux fois la même chose.

## Hors du projet

- Historique, corrections et modification du texte sur le téléphone.
- Dictée mains libres, écran éteint ou application en arrière-plan. De même pour la souris et le clavier.
- Suggestions, correction automatique et saisie par glissement du clavier du téléphone.
- Volume et touches multimédias, zoom à deux doigts, manette de jeu.
- Micro d'un casque Bluetooth, iPhone.
- Nettoyage du texte par une IA : à venir.
- En local : texte affiché pendant la parole, modèle fourni ou téléchargé par l'application, passage automatique d'un mode à l'autre.

## Contraintes

- Android 12 ou plus récent (`minSdk` 31), Kotlin et Jetpack Compose, dossier `android/` du dépôt, identifiant `app.dixit`.
- Interface en français, identité visuelle propre à Dixit.
- Le protocole de la carte est décrit dans `docs/protocole.md`. Une carte qui ne connaît pas la souris continue de dicter.
- Transcription **en ligne**, par ElevenLabs, en direct ou après la dictée selon le modèle, avec la clé de l'utilisateur, jamais inscrite dans le code.
- Transcription **locale**, par Whisper large v3, sur les téléphones 64 bits (arm64) qui ont les instructions nécessaires. Aucun son ni texte ne quitte alors le téléphone, sauf vers la carte.
- Ni la voix ni le texte dicté ne sont enregistrés sur le téléphone ou écrits dans un journal. Les raccourcis sont gardés dans l'espace privé de l'application.

## Écran principal

Tout l'écran est le bouton. Un pétrel en 3D occupe le haut et vit l'action en cours. La couleur, l'icône, la phrase et l'attitude du pétrel changent ensemble, pour que la couleur ne porte jamais seule l'information.

| Couleur | État | Phrase | Appui |
|---|---|---|---|
| Gris | Carte non connectée, Bluetooth du téléphone coupé, clé ou modèle local absent | « Carte non connectée », « Bluetooth désactivé », « Clé ElevenLabs absente » ou « Modèle local absent » | Ouvre les paramètres s'il manque la clé, le modèle ou l'association, propose d'activer le Bluetooth s'il est coupé |
| Bleu | Prêt | « Maintenir pour parler » | Commence la dictée |
| Rouge | Doigt posé, micro ouvert | « Je t'écoute » | Relâcher termine |
| Bleu foncé | Doigt relevé, fin du texte en cours | « J'écris… » | Commence une nouvelle dictée ; « Arrêter » arrête le texte |
| Orange | Texte non écrit, ou erreur | Ce qui s'est passé | Affiche le texte et les choix |

- **À l'appui :** vibration, écran rouge, pétrel qui réagit à la force de la voix, texte entendu affiché en bas.
- **Au relâchement :** vibration plus courte, micro coupé aussitôt.
- **Appui de moins de 0,3 seconde :** rien n'est envoyé, et « Maintiens pour parler » s'affiche.
- **Autour du bouton :** ⚙ en haut à droite ; en bas, la souris (et le clavier), les raccourcis et `↵` (tape Entrée). Ils sont masqués pendant la dictée. Un appui entre ces boutons est sans effet, et `↵` ne change pas l'écran.
- L'écran reste allumé pendant la dictée et jusqu'à la fin de l'écriture.
- Quitter l'application, un appel ou un geste interrompu par le système valent un relâchement.

### Pétrel

Pétrel géant aux yeux bleus légèrement froncés, casque rouge et blanc à micro, posé avec une ombre douce sur la couleur de l'état.

| Moment | Attitude |
|---|---|
| Rien n'est prêt | Dort, tête rentrée, yeux clos, respiration lente |
| Prêt | Respire, regarde autour de lui, s'ébroue, s'étire le cou, remue la queue, piétine ; ailes repliées |
| Écoute | Se penche, tête inclinée, et piaille du bec en silence, plus vite et plus grand quand la voix est forte |
| Écriture | Trace au sol avec son bec, relève la tête de temps en temps ; au moins 1,3 seconde |
| Fin de l'écriture | Se tourne de face, déploie ses grandes ailes et les bat en sautillant, 1,8 seconde |
| Problème | Cou tendu, regards rapides, tape du pied |

- **Ailes :** elles ne se déploient que pour la fin de l'écriture. L'image recule pour les montrer en entier.
- **Regard :** les deux yeux visent toujours le même endroit.
- **Toujours en mouvement :** respiration, balancement et légère dérive ne cessent jamais, dans aucune attitude ni entre deux.
- **Transitions :** chaque articulation suit un ressort et garde son élan. Une attitude interrompue repart de la position du moment.
- **Découpage :** `:core` calcule la pose (`PetrelMotion`) et la place des 24 os (`PetrelRig`), sans Android. `:app` affiche `petrel.glb` avec Filament, sur fond transparent. Le modèle est fabriqué par les scripts de `android/tools/petrel`.
- **Fluidité :** 60 images par seconde au plus, mesurées sur un Galaxy A52s. L'image est calculée sur 860 pixels de large au plus ; les petites plumes, les paupières et les yeux ne projettent pas d'ombre. Aucun calcul quand l'application n'est pas visible.
- L'icône de l'application montre un pétrel bec ouvert, dont le cou se termine en prise USB, en aplats sur un fond bleu nuit quadrillé ; les ondes de sa voix et le voyant de la prise sont verts. Une version unie sert aux icônes à thème.
- Si la 3D ne peut pas démarrer, l'écran reste utilisable sans le pétrel.

### Arrêter le texte

Tant qu'un texte s'écrit, le bouton **Arrêter** est présent sur chaque écran : principal, souris, raccourcis et paramètres. Il vaut pour une dictée, un raccourci, la phrase d'essai ou un long texte collé au clavier.

- La carte s'arrête au caractère suivant. Ce qui est déjà tapé reste sur l'ordinateur ; la suite est oubliée, y compris une dictée encore à transcrire.
- Si la carte est déconnectée, elle reçoit l'ordre à son retour.
- Un texte resté dans la carte après une coupure s'arrête de la même façon.
- Pendant l'écoute, le doigt tient l'écran principal : le bouton apparaît au relâchement.
- Le pétrel ne se réjouit pas d'un texte arrêté.

### Écran orange

Il montre le texte non écrit et deux boutons : **Écrire** et **Effacer**. Rien n'est réécrit sans appui. Si une partie a pu être tapée, la phrase le dit : « Vérifie sur l'ordinateur avant de l'écrire de nouveau ».

| Cause | Phrase |
|---|---|
| Pas d'Internet | « Pas de connexion Internet » |
| Clé refusée | « Clé ElevenLabs refusée », avec un accès au réglage |
| Crédit épuisé | « Crédit ElevenLabs épuisé », avec un bouton **Recharger** qui ouvre le site d'ElevenLabs |
| Service en panne ou trop lent | « ElevenLabs ne répond pas » |
| Modèle local qui ne démarre pas ou calcul interrompu | « Le modèle local ne fonctionne pas », avec un accès au réglage ; la dictée est à refaire |
| Micro occupé | « Micro utilisé par une autre application » |
| Ordinateur absent ou port USB en veille | « L'ordinateur ne répond pas » |
| Carte débranchée ou hors de portée | « Carte déconnectée » |

Le téléphone vibre à l'apparition d'un problème. Sans texte à récupérer, l'écran revient à l'état normal après un appui.

## Souris et clavier

Un seul écran, ouvert par l'icône souris en bas de l'écran principal. Elle est visible quand la carte est connectée, même sans clé ni modèle local, et masquée pendant la dictée.

```
      ACCUEIL                  SOURIS             CLAVIER OUVERT
┌─────────────────┐     ┌─────────────────┐     ┌─────────────────┐
│              ⚙  │     │ ←  Pavé | Air ⚡ │     │ ←  Pavé | Air ⚡ │
│                 │     │ Ctrl Alt Maj Win│     │ Ctrl Alt Maj Win│
│     pétrel      │     │ ┌─┐ ┌──────────┐│     │ Éch Tab ← ↑ ↓ … │
│                 │     │ │ │ │     ┊    ││     │ ┌─┐ ┌──────────┐│
│   Maintenir     │     │ │↕│ │gauche┊dr.││     │ │↕│ │gauche┊dr.││
│   pour parler   │     │ │ │ │     ┊    ││     │ └─┘ └──────────┘│
│                 │     │ └─┘ └──────────┘│     │ ⌨    🎤 Parler  │
│    🖱      ↵    │     │ ⌨    🎤 Parler  │     │   clavier du    │
└─────────────────┘     └─────────────────┘     │   téléphone     │
                                                └─────────────────┘
```

Le téléphone se tient souvent de la main droite : la zone, la roulette et « Parler » sont en bas, à portée du pouce ; ce qui sert moins est en haut. `⚡` ouvre le menu des raccourcis.

### Dictée et connexion

- **Bouton micro :** maintenir pour parler, relâcher pour arrêter, comme sur l'écran principal. Le texte entendu s'affiche dans un bandeau. Le bouton est grisé s'il manque la clé ou le modèle local.
- **Problème de dictée :** un bandeau orange le signale avec une vibration ; le toucher mène à l'écran orange habituel.
- **Carte déconnectée :** l'écran l'annonce à la place des commandes, qui reviennent seules à la reconnexion. Une dictée en cours continue.
- **Carte à mettre à jour :** l'écran affiche « Mets la carte à jour pour utiliser la souris et le clavier », avec un lien vers le guide. La dictée continue de fonctionner.
- L'écran reste allumé et en portrait.

#### Touches Ctrl, Alt, Maj et Windows

| Geste | Effet |
|---|---|
| Appui bref | Vaut pour la prochaine touche, le prochain clic ou le prochain défilement |
| Doigt posé | Enfoncée tant que le doigt reste |
| Deux appuis rapides | Verrouillée jusqu'au prochain appui |

Une touche active est colorée. Elle n'est vraiment enfoncée sur l'ordinateur que si elle sert ou si elle est verrouillée : toucher Alt ou Windows n'y ouvre aucun menu. Changer d'écran ou quitter l'application relâche tout.

#### Menu des raccourcis

Trois touches difficiles à faire autrement : Ctrl+Alt+Suppr, Alt+Tab et la touche Windows (menu Démarrer).

Quand la carte est réglée sur un autre système que Windows, ceux propres à Windows sont masqués.

### Souris

L'application retient le dernier mode choisi. **Air** est masqué si le téléphone n'a pas de gyroscope.

| Action | Pavé | Air |
|---|---|---|
| Déplacer | Glisser un doigt | Pouce posé sur la zone, bouger le téléphone |
| Clic gauche | Toucher à gauche des pointillés | Pareil |
| Clic droit | Toucher à droite des pointillés | Pareil |
| Double clic | Toucher deux fois | Pareil |
| Glisser-déposer | À gauche, toucher puis glisser aussitôt | À gauche, toucher puis tenir |
| Défiler | Roulette, à gauche du pavé | Pareil |
| Défiler horizontalement | Maj avec la roulette | Pareil |
| Clic du milieu | Toucher la roulette | Pareil |

- Les pointillés sont au milieu de la zone. Le côté est celui où le doigt se pose. Un seul doigt compte.
- **Pavé :** un mouvement lent est précis, un mouvement rapide va plus loin.
- **Air :** le gyroscope mesure la rotation ; l'accéléromètre donne la verticale, pour que gauche et droite restent justes quelle que soit l'inclinaison du téléphone. Le curseur s'arrête dès que le pouce se lève. Le tremblement de la main est filtré, et le curseur se fige un court instant au début d'un appui pour que le clic tombe au bon endroit.
- Une légère vibration confirme chaque clic.

### Clavier

- `⌨` ouvre et ferme le clavier du téléphone sans changer d'écran ; la souris et la dictée restent utilisables. Le texte tapé ne s'affiche que sur l'ordinateur.
- Chaque caractère part aussitôt, lettre par lettre ; suggestions et correction sont coupées, car elles réécriraient un texte déjà tapé sur l'ordinateur.
- Une rangée s'ajoute, à faire défiler de côté : Échap, Tab, flèches, Suppr, Origine, Fin, page haut, page bas, Inser, Impr. écran, F1 à F12. Tenir une flèche, Suppr ou Effacer répète la touche.
- Avec Ctrl, Alt ou Windows actif, une lettre fait un raccourci selon le clavier choisi : Ctrl+A reste Ctrl+A en AZERTY.
- Un caractère que l'ordinateur ne peut pas recevoir, comme un emoji, est signalé et ignoré.
- **Coupure :** ce qui n'a pas été tapé est abandonné et signalé. Des touches ne sont jamais renvoyées plus tard, car le curseur a pu changer de place. Seul le texte dicté est proposé à l'écran orange.

## Raccourcis

Un raccourci est un texte prêt à envoyer : un nom et un contenu, en nombre illimité. L'icône en bas de l'écran principal ouvre la liste, même sans carte, clé ni modèle local.

- **Liste :** par ordre alphabétique, avec une recherche dans les noms et les textes, sans tenir compte des accents ni des majuscules. Toucher un raccourci l'envoie ; ✎ le modifie ou le supprime ; + en crée un ; ⋮ importe ou exporte.
- **Envoi :** possible quand la carte est connectée. Tant qu'un texte s'écrit, un autre appui est sans effet, pour ne pas l'écrire deux fois. L'écran reste allumé pendant l'écriture.
- **Contenu :** tapé tel quel, sans espace ajoutée. Un retour à la ligne tape Entrée, une tabulation tape Tab. Seules les lignes vides du début et de la fin sont retirées.
- **Coupure :** le texte non écrit suit les mêmes règles qu'une dictée, avec « Écrire » et « Effacer » dans la liste.
- **Modification :** quitter sans enregistrer et supprimer demandent une confirmation.
- **Import :** les raccourcis du fichier s'ajoutent à la liste, rien n'est effacé. Un raccourci identique est ignoré ; un même nom avec un autre texte donne deux raccourcis.
- **Fichier :** texte UTF-8, à préparer aussi sur l'ordinateur. L'UTF-16 et l'ancien codage de Windows sont lus. Une ligne du texte qui ressemble à un nom y est précédée de `\`.

```
=== ECG normal ===
Rythme sinusal régulier.
Axe normal.

=== Examen cardio normal ===
B1 B2 réguliers, pas de souffle.
```

## Nouvelle version

- À chaque ouverture, l'application demande à GitHub la dernière version publiée. Si elle est plus récente que celle installée, un bandeau orange la propose en haut de l'écran principal.
- **Télécharger** ouvre le fichier dans le navigateur ; Android l'installe par-dessus et garde les réglages.
- La version est retenue sur le téléphone : le bandeau reste affiché, même sans réseau, jusqu'à l'installation. L'écran orange d'un problème passe avant lui.

## Paramètres

La page d'accueil montre chaque réglage avec sa valeur ; toucher une ligne ouvre sa page.

- **Mise en route :** tant qu'il manque quelque chose, trois étapes à cocher en haut (clé ou modèle local, carte, clavier), la suivante mise en avant. Ensuite, un bandeau dit si tout est prêt ou ce qu'il faut faire.
- **Dictée :** mode, clé et modèle d'ElevenLabs ou modèle local, langue.
- **Ordinateur :** carte, clavier, souris.
- **Affichage :** sombre ou clair.
- **Aide :** lien vers le guide d'installation, crédits, version.

| Réglage | Détail | Départ |
|---|---|---|
| Mode | En ligne ou Local | En ligne |
| Clé ElevenLabs | Étapes pour l'obtenir, bouton Coller, vérification, accès au crédit | Vide |
| Modèle | Tous les modèles qu'ElevenLabs accepte, en direct ou après la dictée, avec leur prix par heure | Scribe v3 Live |
| Modèle local | Fichier de Whisper large v3 choisi sur le téléphone ou sa carte SD | Vide |
| Toujours en français | Sinon, la langue est reconnue automatiquement | Oui |
| Retirer les hésitations | Les « euh » et « hum » ne s'écrivent pas | Oui |
| Carte | État, association, oubli, sens du voyant animé au rythme réel | |
| Clavier | Les cinq claviers de la carte et leur schéma | AZERTY France |
| Système | Windows ou autre | Windows |
| Vitesse de frappe | Rapide 24 ms, normale 30 ms, lente 50 ms, très lente 80 ms par touche | Normale |
| Souris | Vitesses du curseur en pavé, du curseur en l'air et de la roulette, de 1 à 10. Sens de la roulette | 5 ; le contenu suit le doigt |
| Affichage | Sombre ou clair, pour les paramètres et la souris. L'écran principal garde ses couleurs, qui indiquent l'état | Sombre |
| Phrase d'essai | Montre le résultat attendu ; s'il est différent, dit quoi changer | |

- L'application s'ouvre toujours sur l'écran principal ; les réglages se font uniquement ici.
- Effacer la clé, oublier la carte et oublier le modèle local demandent une confirmation.
- La clé est vérifiée à la saisie, en ouvrant une session de transcription sans envoyer de son.
- L'association montre le bouton BOOT sur un dessin, cherche la carte par son service, s'y connecte et lance l'association. Si le Bluetooth du téléphone est coupé, elle propose d'abord de l'activer. Un échec dit si la carte est introuvable ou si l'association a été refusée.
- Clavier, système et vitesse sont gardés par la carte. L'application les lit à la connexion et relit après chaque écriture.
- Les autorisations du micro et des appareils à proximité sont demandées au moment où elles servent. Un refus définitif mène aux réglages d'Android.
- Le schéma du clavier montre les caractères de chaque touche, sans Maj, avec Maj et avec AltGr. Il est produit à partir des mêmes tables que la carte, par `firmware/tools/make_layouts.py`.
- Un rappel : « Ta voix est envoyée à ElevenLabs, qui peut la conserver. Ne dicte pas d'information confidentielle, comme l'identité d'une personne. »
- La clé est chiffrée par le coffre d'Android (Keystore) et exclue des sauvegardes.

### Mode en ligne ou local

- Seuls les réglages du mode choisi sont affichés. Ceux de l'autre mode restent enregistrés, clé comprise ; la langue est commune.
- Le mode rappelle où va la voix : « Ta voix est envoyée à ElevenLabs » ou « Ta voix reste sur le téléphone ».
- En local, l'application ne contacte plus ElevenLabs, ni pour les modèles ni pour les prix. La recherche d'une nouvelle version sur GitHub continue.
- Une dictée se termine dans le mode où elle a commencé.
- Un téléphone qui ne peut pas exécuter le modèle voit pourquoi Local est indisponible.

À **chaque** passage de En ligne à Local :

> **Passer en mode local ?**
> La transcription se fera sur ton téléphone. Selon sa puissance, le texte peut mettre jusqu'à 40 secondes à s'écrire.
>
> Annuler · Passer en local

« Annuler » ou un appui à côté laisse le mode En ligne. La durée est celle du cas le plus lent sur un Galaxy A52s, arrondie au-dessus : modèle de 0,9 Go à charger depuis une carte SD, puis 30 secondes de parole. Elle passe à 60 secondes si la langue est reconnue automatiquement, ce qui demande un calcul de plus.

### Modèle local

- Whisper large v3, format ggml ; la page conseille la version rapide `ggml-large-v3-turbo-q8_0.bin` et mène à sa page de téléchargement.
- Le fichier se choisit avec le sélecteur d'Android. **Aucune copie :** il est lu là où il se trouve, et l'application garde le droit de le relire. Oublier le modèle rend ce droit sans effacer le fichier.
- Il est contrôlé d'après son en-tête. Refus : « Ce fichier n'est pas Whisper large v3 ».
- S'il a été déplacé ou effacé, ou la carte SD retirée, l'écran redevient gris : « Modèle local absent ».

### Crédits

L'auteur et son GitHub, un court mot sur le projet, un bouton **M'offrir un café avec Buy Me a Coffee** (`https://buymeacoffee.com/masktell`) et les outils libres utilisés, avec leur licence.

## Dictée

```
micro → mémoire → ElevenLabs ou modèle local → texte définitif → messages numérotés → carte
```

En ligne :

1. **Appui :** le micro démarre et le son s'accumule en mémoire. Passé 0,3 seconde, l'application se connecte à ElevenLabs et envoie tout depuis le début.
2. **Pendant la parole :** le texte provisoire s'affiche seulement sur le téléphone. Une phrase finie part vers la carte dès qu'elle est stable : la suivante a commencé et deux réponses de suite la donnent identique, ou elle est restée inchangée 1,5 seconde. Une phrase écrite n'est plus modifiée ; le texte définitif sert à écrire la suite. Au-delà de 20 secondes, le texte définitif est demandé après une phrase finie suivie d'une seconde de silence.
3. **Relâchement :** l'application envoie la fin du son et demande le texte définitif du reste.
4. **Fin :** la connexion à ElevenLabs se ferme à la réception de ce texte, ou après 5 secondes. Dans ce dernier cas, le texte provisoire restant passe à l'écran orange.

Une dictée commencée pendant que la précédente se termine est enregistrée tout de suite et transcrite ensuite, pour garder l'ordre.

### Modèle local

1. **Chargement :** à l'ouverture de l'application, environ 15 secondes depuis une carte SD. Une dictée peut commencer avant la fin : le son reste en mémoire.
2. **Pendant la parole :** le son est découpé dans un silence, en morceaux de 20 à 29 secondes. Chacun demande 15 à 22 secondes de calcul sur un Galaxy A52s, quelle que soit sa longueur : plus courts, ils prendraient du retard sur la parole. Les premiers s'écrivent pendant que l'on parle encore.
3. **Relâchement :** le dernier morceau se calcule ; l'écran reste bleu foncé, « J'écris… ».

- Sans voix dans le son, rien n'est calculé ni écrit : Whisper invente du texte dans le silence. Un passage qu'il juge lui-même muet est ignoré.
- Whisper calcule toujours sur sa fenêtre complète de 30 secondes.
- Sans réponse en 3 minutes, la dictée s'arrête avec l'écran orange.
- Quitter l'application coupe le micro. Un texte terminé après la fermeture de la liaison passe à l'écran orange au retour : le curseur a pu changer de place.
- Le modèle occupe environ 1 Go de mémoire. Il en est retiré quand l'application est quittée ou repasse En ligne, une fois la dictée finie. S'il n'y a pas assez de mémoire libre, il n'est pas chargé.
- Le calcul est fait par whisper.cpp, compilé dans l'application (sous-module `third_party/whisper.cpp`), sur quatre fils.

### ElevenLabs

- Liste des modèles et prix relevés à l'ouverture de l'application, une fois par jour au plus. La liste vient de la réponse d'ElevenLabs à un modèle inconnu, les prix de la page `https://elevenlabs.io/pricing/api`. Sans réponse lisible, les dernières valeurs connues restent affichées, avec la date des prix. Un modèle choisi qui n'existe plus est remplacé par le premier modèle en direct.
- Modèles qui transcrivent après la dictée : le son reste en mémoire, puis part en une fois vers `https://api.elevenlabs.io/v1/speech-to-text`. Aucun texte provisoire ; réponse attendue 60 secondes au plus. Si l'envoi échoue, la dictée est à refaire.
- Modèles en direct : WebSocket `wss://api.elevenlabs.io/v1/speech-to-text/realtime`, clé dans l'en-tête `xi-api-key`.
- Son : PCM 16 bits, mono, 16 kHz, par morceaux de 0,1 seconde.
- Textes définitifs à la demande (`commit_strategy=manual`) : une hésitation ne coupe pas la phrase. ElevenLabs fige de lui-même le texte vers 36 secondes ; les mots alors répétés au début du texte suivant sont retirés.
- Au relâchement, dernier morceau envoyé avec `commit: true`. Une réponse indiquant qu'il ne reste rien à transcrire est une fin normale.
- Si la connexion n'est pas établie en 10 secondes, la dictée s'arrête avec l'écran orange.
- Coupure en pleine dictée : le micro s'arrête, le texte définitif déjà reçu est écrit, le texte provisoire passe à l'écran orange.

### Hésitations

- Réglage **Retirer les hésitations**, dans Dictée, activé au départ, commun aux deux modes.
- **En ligne :** l'application demande `no_verbatim=true` à ElevenLabs. Tous les modèles Scribe retirent alors les hésitations, en direct comme après la dictée. Un modèle qui refuse l'option est utilisé sans elle.
- **Dans tous les cas**, l'application retire elle-même les mots isolés « euh », « heu », « hum », « hmm », « mmh » et leurs formes allongées (« euuuh »), y compris du texte affiché. Un espace ou une virgule restés devant un point partent aussi.
- Les virgules et points de suspension qui entouraient l'hésitation partent avec elle, et la majuscule de début de phrase est rétablie : « Euh, je pense » donne « Je pense » ; « il est, euh, parti » donne « il est parti ».
- « Ben », « bah », « hein » et « bon » restent : ce sont des mots.
- Une dictée faite seulement d'hésitations n'écrit rien et n'est pas une erreur.

### Texte envoyé à la carte

- Espaces de bord retirées, sauts de ligne remplacés par une espace, normalisation NFC, puis **une espace à la fin**. La dictée suivante s'enchaîne ainsi correctement, et un curseur déplacé ailleurs ne reçoit pas d'espace en tête.
- Découpage en messages de la taille permise par la liaison, 236 octets de texte au plus, sans couper un caractère.
- `↵` envoie un saut de ligne par le même chemin, après le texte déjà en attente.

### Carte

- Connexion à l'ouverture de l'application, nouvelle tentative tant qu'elle est affichée, déconnexion quand elle est quittée et que la dernière dictée est écrite.
- Nouvelle session tirée au hasard quand tout le texte précédent est confirmé comme tapé, sinon la session en cours continue : chaque message reste ainsi vérifiable. Messages numérotés, écriture avec réponse, un à la fois.
- File pleine : attendre que la place libre suffise, puis renvoyer.
- Coupure de moins de 10 secondes, même session : reprendre après le dernier numéro reçu.
- Coupure plus longue, session remise à zéro ou ordinateur indisponible : ne rien renvoyer ; les messages non confirmés comme tapés passent à l'écran orange.
- Carte prête avec un dernier numéro tapé inférieur au dernier reçu : texte abandonné, à signaler avant d'envoyer la suite.
- Mouvements de la souris envoyés sans réponse, toutes les 15 ms au plus ; les déplacements intermédiaires sont additionnés. Ce qui est maintenu est envoyé en entier, avec réponse, et répété toutes les 500 ms.
- Touches et texte dicté dans la même file, donc dans l'ordre. À la coupure, les touches sont abandonnées ; si un texte dicté attend avec elles, elles suivent sa reprise de moins de 10 secondes.
- Liaison en priorité haute sur l'écran Souris seulement.
- Après une mise à jour de la carte, la liste des caractéristiques gardée par Android est relue une fois : pas de nouvelle association.
- Une association refusée alors que le téléphone connaît déjà la carte affiche comment l'oublier dans les réglages Bluetooth et la refaire.

## Organisation du code

| Module | Rôle | Dépend d'Android |
|---|---|---|
| `core` | Protocole de la carte, découpage du texte et du son, suivi des messages, messages d'ElevenLabs, mouvements du pétrel, gestes de la souris et mouvement en l'air, touches maintenues, raccourcis et leur fichier, hésitations, états de l'écran, tables des claviers | Non |
| `whisper` | Transcription sur le téléphone, par whisper.cpp | Oui |
| `app` | Écrans, micro, Bluetooth, connexion à ElevenLabs, réglages | Oui |

L'état de l'écran se calcule à un seul endroit, à partir de la carte, de la dictée et des réglages. Le micro, la carte, ElevenLabs et le modèle local sont derrière des interfaces, pour les remplacer dans les tests.

## Vérification

**Sur le PC :**
- découpage : accents, caractères de 1 à 4 octets, limite exacte ;
- suivi des messages : doublon, file pleine, coupure courte, coupure longue, session à zéro, texte abandonné, arrêt ;
- dictée : appui trop court, relâchement avant la connexion, deux dictées rapprochées, absence de réponse, chaque erreur d'ElevenLabs ;
- dictée locale : découpage dans un silence, parole sans pause, silence complet, dictées rapprochées, chargement long, échec du modèle, mode changé en cours de route ;
- hésitations : début, milieu et fin de phrase, mots proches conservés, phrases déjà écrites ;
- souris et clavier : chaque geste, plusieurs inclinaisons du téléphone, modificateurs, touches abandonnées après une coupure, texte dicté conservé ;
- raccourcis : aller-retour par le fichier, fichier préparé sur l'ordinateur, import sans doublon, recherche ;
- pétrel : mouvement continu entre toutes les attitudes, ailes repliées hors fin de l'écriture, yeux parallèles, bec au sol pendant l'écriture ;
- états de l'écran, dans les deux modes ;
- schémas des claviers identiques aux tables de la carte.

**Dès le début de la construction, avec la vraie clé :** réponse d'ElevenLabs à `commit: true`, pour les deux modèles, y compris quand il ne reste rien à transcrire.

**Sur le téléphone, avec la carte et le Bloc-notes :**
- application neuve : clé, association et essai du clavier depuis les paramètres ;
- phrase courte, dictée de deux minutes, dictées rapprochées ;
- premier et dernier mot présents ;
- mode avion, clé fausse, carte débranchée en pleine dictée ;
- application quittée doigt posé : le micro se coupe ;
- souris : chaque ligne du tableau, en pavé et en l'air ; clic dans un champ puis dictée sans changer d'écran ; souris pendant une longue frappe ;
- clavier : phrase longue tapée vite, avec effacements ; Ctrl+Alt+Suppr, Alt+Tab, sélection multiple avec Ctrl, Ctrl+A en AZERTY ;
- raccourcis : texte de plusieurs lignes, carte débranchée pendant l'envoi, export puis import ;
- application quittée ou carte débranchée, un bouton tenu : rien ne reste enfoncé ;
- fluidité de chaque attitude du pétrel, pendant un calcul local compris.

**Sur le téléphone, avec le vrai modèle :** `WhisperEngineTest`, qui reçoit en arguments le chemin du modèle et un dossier de voix : temps de chargement et de calcul, dictée de deux minutes, deux dictées rapprochées, silence.
