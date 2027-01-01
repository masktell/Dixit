<div align="center">

<img src="docs/images/logo.png" alt="Logo : un pétrel qui parle, dont le cou est une prise USB" width="130">

# Dixit

**Parle dans ton téléphone. Le texte s'écrit sur l'ordinateur.**

[🚀 Installer Dixit, étape par étape](https://masktell.github.io/Dixit/)

</div>

## C'est quoi ?

Dixit transforme ton téléphone Android en micro pour **écrire à la voix sur n'importe quel ordinateur**. Tu maintiens l'écran, tu parles, et tes phrases s'écrivent là où se trouve le curseur : un mail, un document, une page web…

**Il n'y a rien à installer sur l'ordinateur.** Une petite carte électronique, grande comme un timbre, se branche en USB. L'ordinateur la prend pour un clavier et une souris ordinaires, et c'est elle qui tape le texte.

## Comment on s'en sert ?

<img src="docs/images/captures.png" alt="Quatre écrans. Bleu, « Maintenir pour parler » : le pétrel attend. Rouge, « Je t'écoute » : il ouvre le bec et le texte entendu s'affiche. Bleu foncé, « J'écris » : il écrit au sol avec son bec. Orange, « Carte déconnectée » : il s'inquiète et propose d'écrire ou d'effacer le texte." width="100%">

1. **Place le curseur** sur l'ordinateur, là où le texte doit s'écrire.
2. **Maintiens l'écran** du téléphone et parle. Tout l'écran est le bouton : pas besoin de viser.
3. **Chaque phrase s'écrit dès qu'elle est finie**, pendant que tu continues à parler.
4. **Relâche** : la fin du texte arrive, et le pétrel déploie ses grandes ailes.

Le pétrel montre toujours ce qui se passe : il dort quand la carte est absente, piaille en silence quand tu parles, écrit avec son bec, déploie ses ailes quand le texte est arrivé et s'inquiète s'il y a un souci.

### Ce qu'il sait faire d'autre

- 🛟 **Ne pas perdre ton texte en silence** : si une phrase déjà transcrite n'a pas pu s'écrire, elle s'affiche en orange avec « Écrire » et « Effacer ».
- 🖱️ **Servir de souris** : l'écran devient un pavé tactile, ou le curseur suit le téléphone que tu bouges dans l'air. Clics, glisser-déposer, défilement, Ctrl+Alt+Suppr et Alt+Tab compris.
- 🔡 **Servir de clavier** : ce que tu tapes sur le téléphone s'écrit aussitôt sur l'ordinateur, avec les flèches, Échap et F1 à F12.
- ✋ **Arrêter à tout moment** : pendant qu'un texte s'écrit, le bouton « Arrêter » est là, quel que soit l'écran.
- 📋 **Envoyer des textes tout prêts** : crée autant de raccourcis que tu veux, un nom et un texte. Tu touches le nom, le texte entier s'écrit. La liste s'importe et s'exporte dans un simple fichier texte.
- 🎤 **Dicter sans changer d'écran** : la souris, le clavier et le bouton pour parler tiennent sur le même écran.
- 🤐 **Oublier les « euh »** : les hésitations ne s'écrivent pas.
- ↵ **Passer à la ligne** sans toucher à l'ordinateur.
- ⌨️ **S'adapter au clavier** : AZERTY français ou belge, QWERTY américain, américain international ou britannique.
- 📴 **Se passer d'Internet** : en mode local, c'est ton téléphone qui transforme ta voix en texte. C'est plus lent, mais ta voix ne le quitte pas.
- 🧠 **Changer de modèle de transcription**, avec le prix affiché à côté. La liste se met à jour toute seule.
- 🔔 **Signaler les nouvelles versions** : un bandeau apparaît en haut de l'écran, touche « Télécharger ».
- 💳 **Prévenir quand le crédit est épuisé**, avec un bouton pour recharger.

<img src="docs/images/souris.png" alt="Deux écrans. Souris : Ctrl, Alt, Maj et Win en haut, la roulette à gauche, le pavé à droite, partagé par des pointillés entre clic gauche et clic droit, et le bouton Parler en bas. Clavier ouvert : la même chose en plus petit, avec Éch, Tab, les flèches et le clavier du téléphone." width="420">

## Comment ça marche ?

Voici le trajet d'une phrase, de ta bouche jusqu'à l'ordinateur :

<img src="docs/images/trajet.png" alt="1. Tu maintiens l'écran du téléphone et tu dictes. 2. Le téléphone envoie ta voix à ElevenLabs. 3. Il reçoit le texte. 4. Il transmet chaque phrase à la carte, en Bluetooth. 5. La carte tape le texte sur l'ordinateur, lettre par lettre." width="640">

**On peut comparer cela à un secrétariat :**

| Dans Dixit | Dans un bureau |
|---|---|
| 📱 Le téléphone | l'oreille, qui écoute ce que tu dis |
| 🧠 ElevenLabs | la personne qui met tes paroles par écrit |
| 📶 Le Bluetooth | le coursier, qui porte la feuille |
| 🔌 La carte | la personne qui tape la feuille au clavier |

## L'installer

**[Ouvre le guide d'installation](https://masktell.github.io/Dixit/)** sur l'ordinateur. Il te conduit en trois étapes, une dizaine de minutes en tout :

1. **Préparer la carte.** Un bouton, dans le navigateur, y installe le programme.
2. **Installer l'application** sur le téléphone : [télécharger Dixit](https://github.com/masktell/Dixit/releases/latest/download/dixit.apk).
3. **Relier le tout.** Dans ⚙, la « Mise en route » guide pour la clé ElevenLabs ou le modèle local, le Bluetooth et le clavier.

### Ce qu'il faut

- Un téléphone **Android 12** ou plus récent. L'application n'existe pas pour iPhone.
- Une carte **Seeed Studio XIAO ESP32S3**, avec son antenne : une dizaine d'euros.
- Un câble **USB-C qui transmet les données**. Certains ne font que recharger.
- Un compte **[ElevenLabs](https://elevenlabs.io)** ou, pour le mode local, le fichier du modèle **Whisper large v3** (874 Mo).

<img src="docs/images/carte.png" alt="La carte vue de dessus, prise USB en haut. À gauche de la prise, le bouton R. À droite, le bouton B et, dessous, le voyant. En bas à gauche, la prise de l'antenne." width="560">

## Et ma voix, où va-t-elle ?

- **En ligne, ta voix est envoyée à ElevenLabs**, qui la transforme en texte et peut la conserver. Ne dicte pas d'information confidentielle, comme l'identité d'une personne.
- **En local, ta voix reste sur le téléphone** : seul le texte part, vers la carte.
- **Dixit ne garde rien** : ni la voix ni le texte dicté ne sont enregistrés sur le téléphone ou dans la carte. Seuls les raccourcis que tu crées restent sur le téléphone ; n'y mets pas l'identité d'une personne.
- **Ta clé ElevenLabs est chiffrée** et reste sur ton téléphone.
- **La carte n'obéit qu'aux téléphones que tu as associés**, en appuyant sur son bouton.

Il n'y a ni compte Dixit à créer, ni publicité.

## Bon à savoir

- **Dixit est gratuit, la transcription ne l'est pas toujours.** ElevenLabs facture environ 0,20 $ par heure de voix (prix relevé le 25/12/2026). Le mode local ne coûte rien.
- **La carte tape là où se trouve le curseur.** Arrête de dicter avant de verrouiller l'ordinateur ou de changer de fenêtre, et ne touche pas au clavier pendant qu'elle écrit.
- **Sous Windows, tous les caractères du français s'écrivent.** Sur les autres systèmes, É devient E et œ devient oe. Les claviers propres au Mac ne sont pas pris en charge.
- **Une carte déjà installée** doit être [mise à jour](https://masktell.github.io/Dixit/#aide) une fois pour la souris et le clavier. La dictée marche sans.
- **Il faut Internet** sur le téléphone, sauf en mode local. L'ordinateur, lui, n'en a pas besoin.
- **Le mode local demande de la patience** : sur un Galaxy A52s, le texte arrive 15 à 40 secondes après la parole, et le téléphone chauffe un peu. Il faut un téléphone assez récent, avec 1 Go de mémoire libre.
- **Ce projet est personnel** : il n'a aucun lien avec ElevenLabs ni avec Seeed Studio.

## Soutenir le projet

Dixit est gratuit et sans publicité. Si le pétrel t'épargne des heures de clavier, tu peux lui offrir un café. Merci ! ☕

<a href="https://buymeacoffee.com/masktell"><img src="docs/images/cafe.png" alt="Offrez-moi un café sur Buy Me a Coffee" width="220"></a>

## Pour les curieux

- [Mode d'emploi de la carte](docs/mode-emploi-carte.md) : voyant, bouton, installation en ligne de commande.
- [Envoyer du texte à la carte](docs/protocole.md) depuis une autre application.
- [Conception de la carte](docs/conception-carte.md) et [de l'application](docs/conception-application.md).

| Dossier | Contenu |
|---|---|
| `android/` | L'application, en Kotlin |
| `firmware/` | Le programme de la carte, en C++ |
| `docs/` | Le guide d'installation et les documents |

## Crédits

Le pétrel et la carte en 3D sont fabriqués par les scripts du projet. L'affichage 3D utilise [Filament](https://github.com/google/filament), le mode local [whisper.cpp](https://github.com/ggml-org/whisper.cpp), le Bluetooth de la carte [NimBLE-Arduino](https://github.com/h2zero/NimBLE-Arduino), et l'installation depuis le navigateur [ESP Web Tools](https://github.com/esphome/esp-web-tools).
