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
- Dictée mains libres, écran éteint ou application en arrière-plan.
- Micro d'un casque Bluetooth, iPhone.
- Nettoyage du texte par une IA : à venir.

## Contraintes

- Android 12 ou plus récent (`minSdk` 31), Kotlin et Jetpack Compose, dossier `android/` du dépôt, identifiant `app.dixit`.
- Interface en français, identité visuelle propre à Dixit.
- La carte et son protocole (`docs/protocole.md`) ne changent pas.
- Transcription par ElevenLabs, en direct ou après la dictée selon le modèle, avec la clé de l'utilisateur, jamais inscrite dans le code.
- Ni la voix ni le texte ne sont enregistrés sur le téléphone ou écrits dans un journal.

## Écran principal

Tout l'écran est le bouton. Un pétrel en 3D occupe le haut et vit l'action en cours. La couleur, l'icône, la phrase et l'attitude du pétrel changent ensemble, pour que la couleur ne porte jamais seule l'information.

| Couleur | État | Phrase | Appui |
|---|---|---|---|
| Gris | Carte non connectée, Bluetooth du téléphone coupé, ou clé absente | « Carte non connectée », « Bluetooth désactivé » ou « Clé ElevenLabs absente » | Ouvre les paramètres s'il manque la clé ou l'association, propose d'activer le Bluetooth s'il est coupé |
| Bleu | Prêt | « Maintenir pour parler » | Commence la dictée |
| Rouge | Doigt posé, micro ouvert | « Je t'écoute » | Relâcher termine |
| Bleu foncé | Doigt relevé, fin du texte en cours | « J'écris… » | Commence une nouvelle dictée |
| Orange | Texte non écrit, ou erreur | Ce qui s'est passé | Affiche le texte et les choix |

- **À l'appui :** vibration, écran rouge, pétrel qui réagit à la force de la voix, texte entendu affiché en bas.
- **Au relâchement :** vibration plus courte, micro coupé aussitôt.
- **Appui de moins de 0,3 seconde :** rien n'est envoyé, et « Maintiens pour parler » s'affiche.
- **Autour du bouton :** ⚙ en haut à droite, `↵` (tape Entrée) en bas. Ils sont masqués pendant la dictée.
- L'écran reste allumé pendant la dictée.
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
- L'icône de l'application montre sa tête et son casque en aplats, sur un fond bleu nuit quadrillé ; le micro est le seul point vert. Une version unie sert aux icônes à thème.
- Si la 3D ne peut pas démarrer, l'écran reste utilisable sans le pétrel.

### Écran orange

Il montre le texte non écrit et deux boutons : **Écrire** et **Effacer**. Rien n'est réécrit sans appui. Si une partie a pu être tapée, la phrase le dit : « Vérifie sur l'ordinateur avant de l'écrire de nouveau ».

| Cause | Phrase |
|---|---|
| Pas d'Internet | « Pas de connexion Internet » |
| Clé refusée | « Clé ElevenLabs refusée », avec un accès au réglage |
| Crédit épuisé | « Crédit ElevenLabs épuisé », avec un bouton **Recharger** qui ouvre le site d'ElevenLabs |
| Service en panne ou trop lent | « ElevenLabs ne répond pas » |
| Micro occupé | « Micro utilisé par une autre application » |
| Ordinateur absent ou port USB en veille | « L'ordinateur ne répond pas » |
| Carte débranchée ou hors de portée | « Carte déconnectée » |

Le téléphone vibre à l'apparition d'un problème. Sans texte à récupérer, l'écran revient à l'état normal après un appui.

## Nouvelle version

- À chaque ouverture, l'application demande à GitHub la dernière version publiée. Si elle est plus récente que celle installée, un bandeau orange la propose en haut de l'écran principal.
- **Télécharger** ouvre le fichier dans le navigateur ; Android l'installe par-dessus et garde les réglages.
- La version est retenue sur le téléphone : le bandeau reste affiché, même sans réseau, jusqu'à l'installation. L'écran orange d'un problème passe avant lui.

## Paramètres

La page d'accueil montre chaque réglage avec sa valeur ; toucher une ligne ouvre sa page.

- **Mise en route :** tant qu'il manque quelque chose, trois étapes à cocher en haut (clé, carte, clavier), la suivante mise en avant. Ensuite, un bandeau dit si tout est prêt ou ce qu'il faut faire.
- **Dictée :** clé, modèle, langue.
- **Ordinateur :** carte, clavier.
- **Aide :** lien vers le guide d'installation, version.

| Réglage | Détail | Départ |
|---|---|---|
| Clé ElevenLabs | Étapes pour l'obtenir, bouton Coller, vérification, accès au crédit | Vide |
| Modèle | Tous les modèles qu'ElevenLabs accepte, en direct ou après la dictée, avec leur prix par heure | Scribe v3 Live |
| Toujours en français | Sinon, la langue est reconnue automatiquement | Oui |
| Carte | État, association, oubli, sens du voyant animé au rythme réel | |
| Clavier | Les cinq claviers de la carte et leur schéma | AZERTY France |
| Système | Windows ou autre | Windows |
| Vitesse de frappe | Rapide 24 ms, normale 30 ms, lente 50 ms, très lente 80 ms par touche | Normale |
| Phrase d'essai | Montre le résultat attendu ; s'il est différent, dit quoi changer | |

- L'application s'ouvre toujours sur l'écran principal ; les réglages se font uniquement ici.
- Effacer la clé et oublier la carte demandent une confirmation.
- La clé est vérifiée à la saisie, en ouvrant une session de transcription sans envoyer de son.
- L'association montre le bouton BOOT sur un dessin, cherche la carte par son service, s'y connecte et lance l'association. Si le Bluetooth du téléphone est coupé, elle propose d'abord de l'activer. Un échec dit si la carte est introuvable ou si l'association a été refusée.
- Clavier, système et vitesse sont gardés par la carte. L'application les lit à la connexion et relit après chaque écriture.
- Les autorisations du micro et des appareils à proximité sont demandées au moment où elles servent. Un refus définitif mène aux réglages d'Android.
- Le schéma du clavier montre les caractères de chaque touche, sans Maj, avec Maj et avec AltGr. Il est produit à partir des mêmes tables que la carte, par `firmware/tools/make_layouts.py`.
- Un rappel : « Ta voix est envoyée à ElevenLabs, qui peut la conserver. Ne dicte pas d'information confidentielle, comme l'identité d'une personne. »
- La clé est chiffrée par le coffre d'Android (Keystore) et exclue des sauvegardes.

## Dictée

```
micro → mémoire → ElevenLabs → texte définitif → messages numérotés → carte
```

1. **Appui :** le micro démarre et le son s'accumule en mémoire. Passé 0,3 seconde, l'application se connecte à ElevenLabs et envoie tout depuis le début.
2. **Pendant la parole :** le texte provisoire s'affiche seulement sur le téléphone. Une phrase finie part vers la carte dès qu'elle est stable : la suivante a commencé et deux réponses de suite la donnent identique, ou elle est restée inchangée 1,5 seconde. Une phrase écrite n'est plus modifiée ; le texte définitif sert à écrire la suite. Au-delà de 20 secondes, le texte définitif est demandé après une phrase finie suivie d'une seconde de silence.
3. **Relâchement :** l'application envoie la fin du son et demande le texte définitif du reste.
4. **Fin :** la connexion à ElevenLabs se ferme à la réception de ce texte, ou après 5 secondes. Dans ce dernier cas, le texte provisoire restant passe à l'écran orange.

Une dictée commencée pendant que la précédente se termine est enregistrée tout de suite et transcrite ensuite, pour garder l'ordre.

### ElevenLabs

- Liste des modèles et prix relevés à l'ouverture de l'application, une fois par jour au plus. La liste vient de la réponse d'ElevenLabs à un modèle inconnu, les prix de la page `https://elevenlabs.io/pricing/api`. Sans réponse lisible, les dernières valeurs connues restent affichées, avec la date des prix. Un modèle choisi qui n'existe plus est remplacé par le premier modèle en direct.
- Modèles qui transcrivent après la dictée : le son reste en mémoire, puis part en une fois vers `https://api.elevenlabs.io/v1/speech-to-text`. Aucun texte provisoire ; réponse attendue 60 secondes au plus. Si l'envoi échoue, la dictée est à refaire.
- Modèles en direct : WebSocket `wss://api.elevenlabs.io/v1/speech-to-text/realtime`, clé dans l'en-tête `xi-api-key`.
- Son : PCM 16 bits, mono, 16 kHz, par morceaux de 0,1 seconde.
- Textes définitifs à la demande (`commit_strategy=manual`) : une hésitation ne coupe pas la phrase. ElevenLabs fige de lui-même le texte vers 36 secondes ; les mots alors répétés au début du texte suivant sont retirés.
- Au relâchement, dernier morceau envoyé avec `commit: true`. Une réponse indiquant qu'il ne reste rien à transcrire est une fin normale.
- Si la connexion n'est pas établie en 10 secondes, la dictée s'arrête avec l'écran orange.
- Coupure en pleine dictée : le micro s'arrête, le texte définitif déjà reçu est écrit, le texte provisoire passe à l'écran orange.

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
- Une association refusée alors que le téléphone connaît déjà la carte affiche comment l'oublier dans les réglages Bluetooth et la refaire.

## Organisation du code

| Module | Rôle | Dépend d'Android |
|---|---|---|
| `core` | Protocole de la carte, découpage du texte, suivi des messages, messages d'ElevenLabs, états de l'écran, tables des claviers | Non |
| `app` | Écrans, micro, Bluetooth, connexion à ElevenLabs, réglages | Oui |

L'état de l'écran se calcule à un seul endroit, à partir de la carte, de la dictée et des réglages. Le micro, la carte et ElevenLabs sont derrière des interfaces, pour les remplacer dans les tests.

## Vérification

**Sur le PC :**
- découpage : accents, caractères de 1 à 4 octets, limite exacte ;
- suivi des messages : doublon, file pleine, coupure courte, coupure longue, session à zéro, texte abandonné ;
- dictée : appui trop court, relâchement avant la connexion, deux dictées rapprochées, absence de réponse, chaque erreur d'ElevenLabs ;
- états de l'écran ;
- schémas des claviers identiques aux tables de la carte.

**Dès le début de la construction, avec la vraie clé :** réponse d'ElevenLabs à `commit: true`, pour les deux modèles, y compris quand il ne reste rien à transcrire.

**Sur le téléphone, avec la carte et le Bloc-notes :**
- application neuve : clé, association et essai du clavier depuis les paramètres ;
- phrase courte, dictée de deux minutes, dictées rapprochées ;
- premier et dernier mot présents ;
- mode avion, clé fausse, carte débranchée en pleine dictée ;
- application quittée doigt posé : le micro se coupe.
