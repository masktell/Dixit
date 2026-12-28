# Dixit : conception de la carte

## But

Dicter sur son téléphone et voir le texte s'écrire sur n'importe quel ordinateur, sans rien y installer.

Dixit comprend une application Android, qui transcrit la voix, et une carte XIAO ESP32S3 branchée en USB, qui tape le texte. Ce document décrit la carte ; l'application a [sa propre conception](conception-application.md).

## Objectifs

- Taper dans tout champ de texte qui accepte un clavier : logiciel, navigateur, bloc-notes.
- Fonctionner complètement sous Windows, accents et majuscules accentuées compris.
- Ne pas perdre de texte et ne pas en taper deux fois lors d'une coupure Bluetooth.
- N'accepter que les téléphones autorisés.
- Servir aussi de souris, et taper touches et raccourcis.
- Ne jamais laisser une touche ou un bouton enfoncé sur l'ordinateur.
- Pouvoir servir à d'autres applications, grâce à un format de messages documenté.

## Hors périmètre

- La transcription : la carte ne reçoit que du texte définitif.
- Volume, touches multimédias et manette de jeu.
- Le choix de la fenêtre : le texte arrive là où se trouve le curseur.
- Le Wi-Fi, qui reste éteint.
- Les dispositions propres au Mac : à venir.

## Contraintes

- Matériel : Seeed Studio XIAO ESP32S3, antenne fournie branchée, câble USB-C de données.
- C++ avec Arduino, compilé et installé par PlatformIO.
- L'ordinateur voit un seul appareil USB, clavier et souris, nommé « Dixit » : ni clé USB, ni port série. Une variante de développement ajoute un port série pour le diagnostic.
- Le texte dicté n'est jamais enregistré dans la mémoire permanente ni écrit dans un journal.

## Fonctionnement

```
Bluetooth → vérification → file d'attente → conversion en touches → clavier USB
                                                     ↑
                                 réglages : clavier, système, vitesse
```

### Modules

| Module | Rôle | Dépend du matériel |
|---|---|---|
| `protocol` | Lire les messages, écarter les doublons | Non |
| `layouts` | Tables caractère → touches, une par clavier | Non |
| `converter` | Transformer le texte en suite de touches | Non |
| `keys` | Lire les touches et raccourcis codés dans le texte | Non |
| `pointer` | Souris et maintiens : mouvements, ordre, relâchement de sécurité | Non |
| `keyboard` | Envoyer les touches et la souris en USB, lire Verr. Maj. et Verr. Num. | Oui |
| `bluetooth` | Connexion, appairage, réception, accusés | Oui |
| `settings` | Lire et vérifier les réglages | Non |
| `panel` | Interpréter le bouton, animer le voyant | Non |
| `locks` | Décider quand basculer les verrous | Non |
| `unicode` | Lire l'UTF-8, réunir lettres et accents | Non |
| `main` | Relier les modules, garder les réglages en mémoire permanente | Oui |

Les modules sans matériel se testent sur le PC.

### Conversion du texte

Pour chaque caractère, la carte prend la première solution possible :

1. une touche, avec Maj ou AltGr si besoin ;
2. une touche morte suivie d'une lettre (`^` puis `e` pour ê) ;
3. si le système réglé est Windows et que le caractère existe dans la page de codes 1252, le code Alt : Alt maintenu, puis `0` et le code décimal au pavé numérique (É = Alt+0201) ;
4. un remplacement proche : É → E, œ → oe, « → ", ’ → ', … → ...

Un caractère sans aucune solution est ignoré et compté dans l'état.

- Le texte est d'abord normalisé pour que « e + accent » devienne « é ».
- Un caractère produit par une touche morte seule (`^`, `~`) est suivi d'une espace, pour ne pas se combiner avec la lettre suivante.
- Un saut de ligne tape Entrée, une tabulation tape Tab. `\r\n` ne compte que pour un saut. Les autres caractères de commande sont ignorés.
- Si Verr. Maj. est actif, la carte le désactive avant de taper, puis le rétablit quand la file est vide. Même principe pour activer Verr. Num. pendant un code Alt.

### Claviers

| Identifiant | Clavier |
|---|---|
| 1 | AZERTY France |
| 2 | AZERTY Belgique |
| 3 | QWERTY États-Unis |
| 4 | QWERTY États-Unis international |
| 5 | QWERTY Royaume-Uni |

Les tables sont produites à partir des dispositions de Windows et intégrées à la carte ; toute application choisit un clavier par son identifiant. Le schéma des touches est affiché par l'application.

### Réglages

| Réglage | Valeurs | Départ |
|---|---|---|
| Clavier | identifiant ci-dessus | 1 |
| Système | 1 = Windows, 2 = autre (sans codes Alt) | 1 |
| Délai entre deux touches | 5 à 100 ms | 30 ms |

Ils sont conservés carte débranchée. Le Bloc-notes de Windows 11 perd des touches à 16 ms et suit sans erreur à partir de 24 ms. Une valeur invalide est refusée et le réglage précédent reste en place.

### Messages Bluetooth

Un service BLE propre à Dixit, à identifiants UUID fixes, inscrits dans `docs/protocole.md`. Entiers en petit-boutiste.

| Caractéristique | Sens | Contenu |
|---|---|---|
| Texte numéroté | vers la carte | session (4 octets), numéro (4 octets), texte UTF-8 |
| Texte simple | vers la carte | texte UTF-8 seul, sans protection contre les doublons |
| Réglages | lecture et écriture | version (1), clavier (1), système (1), délai en ms (1) |
| Commande | vers la carte | 1 = tester, 2 = vider la file |
| Pointeur | vers la carte | mouvement ou maintien (ci-dessous) |
| État | lecture et notification | version (1), état (1), session (4), dernier numéro reçu (4), dernier numéro tapé (4), place libre en octets (2), caractères ignorés (2) |

- L'application tire une session au hasard à chaque dictée. Les numéros commencent à 1 et se suivent.
- Un message ne coupe jamais un caractère UTF-8 et tient dans une seule écriture BLE. La carte demande une taille d'échange de 247 octets.
- Numéro déjà reçu : le message est ignoré, l'état est renvoyé. Numéro en avance : il est refusé, l'état indique le dernier reçu et l'application reprend au suivant.
- Une nouvelle session repart de zéro ; le texte déjà en file est tapé avant.
- À la reconnexion, l'application lit l'état et renvoie ce qui suit le dernier numéro reçu.
- La file contient 8 Ko ; chaque message numéroté y occupe un octet de plus que son texte. Pleine, elle refuse le message, que l'application renvoie quand la place libre remonte.

États : 1 = prête, 2 = en train de taper, 3 = file pleine, 4 = ordinateur indisponible, 5 = message invalide.

**Carte débranchée pendant la frappe :** la file et la session sont perdues. L'application le reconnaît à la session remise à zéro et ne renvoie rien d'elle-même ; elle signale le texte qui n'a pas été confirmé comme tapé.

**Ordinateur en veille :** quand le port USB est suspendu, la carte vide sa file et refuse le texte, pour ne rien taper sur l'écran de verrouillage au réveil. Le verrouillage de la session et la veille moderne de Windows, qui peut laisser le port actif, sont invisibles pour un clavier : la carte y tape normalement.

**File vidée** (veille ou commande) : le dernier numéro tapé reste en dessous du dernier reçu jusqu'à la frappe du message suivant. L'application vérifie donc cet écart avant d'envoyer la suite. La session continue au numéro suivant.

### Touches dans le texte numéroté

Les touches passent par la même file que le texte : elles gardent leur ordre et sont protégées contre les pertes et les doublons. Elles sont codées par des caractères Unicode à usage privé.

| Caractère | Effet |
|---|---|
| U+100000 + modificateurs × 256 + touche | Tape cette touche (codes USB HID) avec ces modificateurs |
| U+F0000 + modificateurs | Ajoute ces modificateurs au caractère suivant, cherché dans le clavier réglé |

- Les modificateurs sont ceux du rapport clavier USB, un bit par touche. Une touche à 0 enfonce puis relâche les seuls modificateurs (menu Démarrer).
- Un caractère qui demande une touche morte ou un code Alt n'accepte pas de modificateur : il est ignoré et compté.
- L'application retire ces caractères de tout texte dicté.

### Pointeur

Nouvelle caractéristique `14b90007`, écriture avec ou sans réponse, liaison chiffrée exigée. Sa présence indique que la carte connaît la souris et les touches. Entiers signés, en petit-boutiste.

| Octets | Contenu |
|---|---|
| 0 | 1 = mouvement |
| 1 à 2, 3 à 4 | déplacement horizontal, vertical |
| 5, 6 | défilement vertical, horizontal |

| Octets | Contenu |
|---|---|
| 0 | 2 = maintien |
| 1 | boutons enfoncés : gauche 1, droit 2, milieu 4, précédent 8, suivant 16 |
| 2 | modificateurs enfoncés |

- Un mouvement est envoyé sans réponse, toutes les 15 ms au plus ; les déplacements intermédiaires sont additionnés.
- Un maintien décrit l'état complet et est envoyé avec réponse. L'ordre des mouvements et des maintiens est conservé.
- **Sécurité :** tant que quelque chose est enfoncé, l'application répète le maintien toutes les 500 ms. La carte relâche tout après 2 secondes sans maintien, à la déconnexion et à la mise en veille du port USB.
- **Texte et modificateurs :** la carte lève les modificateurs maintenus avant de taper du texte, puis les remet s'ils le sont toujours. Une touche codée s'ajoute au contraire à ceux qui sont maintenus : Alt verrouillé puis Tab plusieurs fois fait défiler les fenêtres.
- La souris reste fluide pendant que la carte tape.
- Un message invalide est ignoré.

### Bouton « Tester »

La carte tape, sans saut de ligne :

`Dixit : aàâ eéèêë iîï oô uùû ç, 0123456789, @ # € ( ) ? ! É È Ç œ « »`

### Appairage

- Un appui bref sur le bouton BOOT ouvre l'appairage pendant 60 secondes. En dehors, tout nouvel appareil est refusé.
- La liaison est chiffrée (LE Secure Connections) et toutes les caractéristiques exigent un appareil autorisé.
- Cinq appareils au plus, un seul connecté à la fois. Quand la liste est pleine, l'appairage est refusé.
- Un appui de 10 secondes efface tous les appareils autorisés.
- La carte n'a pas d'écran pour afficher un code : l'appairage se fait donc dans un lieu de confiance.

### Voyant

| Voyant | Sens |
|---|---|
| Clignotement rapide | Appairage ouvert |
| Clignotement lent | En attente du téléphone |
| Fixe | Téléphone connecté |
| Trois éclats | Appareils autorisés effacés |

## Vérification

**Sur le PC, automatiquement :**
- conversion : chaque caractère de chaque clavier, touches mortes, codes Alt, remplacements ;
- messages : doublons, numéros en avance, file pleine, UTF-8 invalide ;
- touches : modificateurs sur les claviers, texte tapé pendant un maintien ;
- souris : longs mouvements, ordre des boutons, relâchement après 2 secondes et à la déconnexion, messages invalides ;
- tables : conformes aux dispositions de Windows, avec des touches connues vérifiées pour chaque clavier.

**Sur la carte, avec une application Bluetooth gratuite :**
- phrase de test correcte dans le Bloc-notes, Word et un navigateur ;
- 2 000 caractères tapés sans erreur ;
- appareil non autorisé refusé ;
- réglages conservés après débranchement ;
- Verr. Maj. rétabli après la frappe ;
- texte refusé quand le port USB est suspendu ;
- mise à jour du programme : réglages et associations conservés.

La reprise après une coupure est vérifiée sur le PC par les tests, puis en conditions réelles avec l'application.

## Livrables

- Le programme de la carte, dans `firmware/`.
- Le format des messages, dans `docs/protocole.md`.
- Un mode d'emploi court : brancher, appairer, tester, mettre à jour.
