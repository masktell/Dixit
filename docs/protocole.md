# Envoyer du texte à la carte Dixit

La carte reçoit du texte en Bluetooth LE et le tape sur l'ordinateur comme un clavier USB. Toute application peut s'en servir.

## Connexion

- Nom annoncé : `Dixit`. Service annoncé : `14b90001-571d-4194-90c6-4b40536dadf3`.
- L'appareil doit être appairé : un appui bref sur le bouton BOOT ouvre l'appairage pendant 60 secondes. Ensuite, il se reconnecte seul.
- Un seul appareil connecté à la fois, cinq autorisés au plus.
- Demander un MTU de 247 pour envoyer jusqu'à 244 octets par écriture.

## Caractéristiques

Entiers en petit-boutiste. Toutes exigent une liaison chiffrée.

| UUID (début) | Nom | Accès |
|---|---|---|
| `14b90002` | Texte numéroté | écriture |
| `14b90003` | Texte simple | écriture |
| `14b90004` | Réglages | lecture, écriture |
| `14b90005` | Commande | écriture |
| `14b90006` | État | lecture, notification |
| `14b90007` | Pointeur | écriture, avec ou sans réponse |

La fin de chaque UUID est `-571d-4194-90c6-4b40536dadf3`.

### Texte simple

Du texte UTF-8, sans rien d'autre. Pratique pour un essai ; un message renvoyé est tapé deux fois.

### Texte numéroté

| Octets | Contenu |
|---|---|
| 0 à 3 | session, différente de 0, tirée au hasard à chaque dictée |
| 4 à 7 | numéro du message, à partir de 1 |
| 8 et suivants | texte UTF-8, jamais vide, sans caractère coupé |

Exemple, « é » en premier message de la session 7 : `07 00 00 00 01 00 00 00 C3 A9`.

- Numéro déjà reçu : ignoré.
- Numéro en avance : refusé ; reprendre après le dernier reçu.
- Nouvelle session : commence au numéro 1. Le texte en attente est tapé avant.

### État

| Octets | Contenu |
|---|---|
| 0 | version : 1 |
| 1 | état |
| 2 à 5 | session en cours, 0 si aucune |
| 6 à 9 | dernier numéro reçu |
| 10 à 13 | dernier numéro entièrement tapé |
| 14 à 15 | place libre, en octets (8192 au plus) |
| 16 à 17 | caractères ignorés depuis le début de la session |

| État | Sens | Que faire |
|---|---|---|
| 1 | Prête | |
| 2 | En train de taper | |
| 3 | File pleine, dernier message refusé | Le renvoyer quand la place libre suffit |
| 4 | Port USB en veille ou ordinateur absent, texte refusé | Attendre |
| 5 | Message invalide | Corriger le message |

L'état est notifié après chaque message reçu et à chaque changement, sauf celui de la seule place libre : lire la caractéristique pour la suivre. Un message occupe un octet de plus que son texte.

La carte ne voit pas le verrouillage de la session, ni une veille qui laisse le port USB actif (veille moderne de Windows) : elle reste à l'état 1 et tape. L'application doit donc cesser d'envoyer du texte à la fin de la dictée.

### Réglages

| Octet | Contenu |
|---|---|
| 0 | version : 1 |
| 1 | clavier : 1 AZERTY France, 2 AZERTY Belgique, 3 QWERTY États-Unis, 4 QWERTY États-Unis international, 5 QWERTY Royaume-Uni |
| 2 | système : 1 Windows, 2 autre |
| 3 | durée d'une touche, de 5 à 100 ms |

Départ : `01 01 01 1E`. Une valeur invalide est ignorée : relire la caractéristique pour vérifier.

### Commande

Un octet : `01` tape la phrase de test, `02` abandonne le texte en attente.

### Pointeur

Souris et touches maintenues. Une carte sans cette caractéristique ne connaît ni la souris ni les touches décrites plus bas.

| Octets | Mouvement |
|---|---|
| 0 | `01` |
| 1 à 2, 3 à 4 | déplacement vers la droite, vers le bas (signés) |
| 5, 6 | défilement vers le haut, vers la droite (signés) |

| Octets | Maintien |
|---|---|
| 0 | `02` |
| 1 | boutons enfoncés : gauche 1, droit 2, milieu 4, précédent 8, suivant 16 |
| 2 | modificateurs enfoncés |

- Un maintien décrit l'état complet : `02 00 00` relâche tout.
- Sans nouveau maintien pendant 2 secondes, la carte relâche tout : le répéter toutes les 500 ms tant que quelque chose est enfoncé. Elle relâche aussi tout à la déconnexion et quand le port USB se met en veille.
- Les modificateurs maintenus sont levés pendant la frappe d'un texte, puis remis.
- Pour un clic avec un modificateur, envoyer d'abord un maintien avec le modificateur seul, puis un autre avec le bouton.
- Un message invalide est ignoré.

## Reprendre après une coupure

1. Se reconnecter et lire l'état.
2. Même session : renvoyer à partir du dernier numéro reçu plus un.
3. Session à 0 : la carte a été débranchée. Les messages après le dernier confirmé comme tapé n'ont peut-être pas été écrits : le signaler, sans les renvoyer d'office.

Un message reçu mais jamais confirmé comme tapé, alors que la carte est prête, a été abandonné (veille ou commande `02`). L'écart entre les deux numéros disparaît dès que le message suivant est tapé : le vérifier avant d'envoyer la suite.

## Texte

- Une lettre et son accent combinant doivent être dans le même message. Le plus simple est d'envoyer du texte normalisé en NFC.
- `\n`, `\r` et `\r\n` tapent Entrée ; `\t` tape Tabulation. Les autres caractères de commande sont ignorés.
- Un caractère absent du clavier est tapé par un code Alt sous Windows, sinon remplacé par le plus proche (É → E, œ → oe). Sans équivalent, il est ignoré et compté.

### Touches et raccourcis

Des caractères Unicode à usage privé, placés dans le texte, tapent des touches :

| Caractère | Effet |
|---|---|
| U+100000 + modificateurs × 256 + touche | Tape cette touche (code USB HID) avec ces modificateurs. Touche 0 : les modificateurs seuls |
| U+F0000 + modificateurs | Ajoute ces modificateurs au caractère suivant, dans le même message |

Modificateurs : Ctrl 1, Maj 2, Alt 4, Windows 8, et les mêmes à droite × 16.

- Ctrl+Alt+Suppr : U+10054C. Ctrl+C : U+F0001 puis `c`, quel que soit le clavier.
- Ces touches s'ajoutent aux modificateurs maintenus par le pointeur.
- Un caractère qui demande plusieurs touches n'accepte pas de modificateur : il est ignoré et compté.
