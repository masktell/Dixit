# Mode d'emploi de la carte

## Matériel

Une carte Seeed Studio XIAO ESP32S3, son antenne et un câble USB-C de données. Clipser l'antenne avant de brancher la carte.

## Utiliser

1. Brancher la carte à l'ordinateur : il voit un clavier et une souris nommés « Dixit ».
2. Appuyer brièvement sur le bouton BOOT : le voyant clignote vite pendant 60 secondes.
3. Appairer le téléphone. Le voyant devient fixe.
4. Placer le curseur là où le texte doit s'écrire.

La carte tape là où se trouve le curseur. Pendant la frappe, ne pas utiliser le clavier : les deux textes se mélangeraient.

Arrêter la dictée avant de verrouiller l'ordinateur ou de le mettre en veille. Une session verrouillée reçoit les touches comme avec tout clavier : le texte peut arriver sur l'écran de verrouillage. Beaucoup d'ordinateurs récents gardent aussi leurs ports USB actifs en veille : l'écran se rallume alors dès la première touche.

| Voyant | Sens |
|---|---|
| Clignotement lent | En attente du téléphone |
| Clignotement rapide | Appairage ouvert |
| Fixe | Téléphone connecté |
| Trois éclats | Téléphones autorisés effacés |

Un seul téléphone se connecte à la fois : pour en ajouter un autre, couper d'abord le Bluetooth de celui qui est connecté.

Pour effacer tous les téléphones autorisés, maintenir BOOT 10 secondes, puis oublier « Dixit » dans les réglages Bluetooth du téléphone.

## Souris et touches

La carte sert aussi de souris et tape les raccourcis, comme Ctrl+Alt+Suppr. Si le téléphone s'éloigne ou s'éteint pendant un clic maintenu, elle relâche tout en 2 secondes au plus.

Une carte installée avec une version antérieure du programme ne connaît que la dictée : la mettre à jour, comme ci-dessous. Ses réglages et ses téléphones autorisés sont conservés.

## Si le texte est faux

- **Lettres échangées (a et q)** : le clavier réglé dans la carte n'est pas celui de l'ordinateur. Sous Windows, Windows + Espace change de clavier.
- **É, œ ou « » absents ou faux** : augmenter la durée d'une touche. Si le logiciel refuse les codes Alt, régler le système sur « autre ».
- **Lettres manquantes** : augmenter la durée d'une touche.

## Installer ou mettre à jour le programme

Le plus simple est le [guide d'installation](https://masktell.github.io/Dixit/), depuis un navigateur.

En ligne de commande, avec [PlatformIO](https://platformio.org), depuis le dossier `firmware` :

```
pio run -e xiao -t upload
```

Si la carte n'est pas trouvée : maintenir BOOT, appuyer brièvement sur RESET, relâcher BOOT, puis relancer la commande. Appuyer sur RESET à la fin.

Sous Windows, lancer la commande depuis PowerShell. Si des chemins sont trop longs, choisir un dossier court avant : `$env:PLATFORMIO_CORE_DIR='C:\pio'`.

Tests sur le PC, avec g++ installé : `pio test -e native`.
