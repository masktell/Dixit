# Dixit : souris, clavier et hésitations

## But

La dictée reste la fonction principale de Dixit. Ce document décrit trois ajouts :

- les hésitations (« euh », « hum »…) ne s'écrivent plus ;
- le téléphone sert de souris, en pavé tactile ou en l'air ;
- le téléphone sert de clavier, chaque touche s'écrivant aussitôt sur l'ordinateur.

Rien n'est à installer sur l'ordinateur, qui voit un clavier et une souris USB ordinaires.

**Réussi si :**
- on clique dans un champ puis on y dicte sans changer d'écran ;
- le curseur suit le doigt ou la main sans retard gênant ;
- les lettres arrivent dans l'ordre, sans perte ni doublon.

**Raté si** une touche ou un bouton reste enfoncé sur l'ordinateur, si un texte dicté déclenche un raccourci, ou si l'écran de dictée devient plus compliqué.

## Hors du projet

- Suggestions, correction automatique et saisie par glissement du clavier du téléphone.
- Volume et touches multimédias, zoom à deux doigts, manette de jeu.
- Souris ou clavier avec l'écran éteint ou l'application en arrière-plan.

## Contraintes

- Android 12 ou plus récent, carte XIAO ESP32S3, mêmes claviers qu'aujourd'hui.
- La carte doit recevoir son nouveau programme une fois. Ses réglages et ses associations sont conservés.
- Une ancienne carte continue de dicter avec la nouvelle application, et l'ancienne application avec une nouvelle carte.
- Ni le texte tapé ni les touches ne sont enregistrés ou écrits dans un journal.

## Hésitations

- Réglage **Retirer les hésitations**, dans Dictée, activé au départ, commun aux deux modes.
- **En ligne :** l'application demande `no_verbatim=true` à ElevenLabs, qui retire aussi les faux départs. Un modèle qui refuse cette option est utilisé sans elle.
- **Dans tous les cas**, l'application retire elle-même les mots isolés « euh », « heu », « hum », « hmm », « mmh » et leurs formes allongées (« euuuh »), y compris du texte affiché.
- Les virgules et points de suspension qui entouraient l'hésitation partent avec elle, et la majuscule de début de phrase est rétablie : « Euh, je pense » donne « Je pense » ; « il est, euh, parti » donne « il est parti ».
- « Ben », « bah », « hein » et « bon » restent : ce sont des mots.
- Une dictée faite seulement d'hésitations n'écrit rien et n'est pas une erreur.

## Écran principal

Il ne change pas, sauf en bas : une icône souris à gauche de `↵`, une icône clavier à droite. Elles sont visibles quand la carte est connectée, même sans clé ni modèle local, et masquées pendant la dictée.

```
      ACCUEIL                  SOURIS                  CLAVIER
┌─────────────────┐     ┌─────────────────┐     ┌─────────────────┐
│              ⚙  │     │ ←  Pavé | Air ⌘ │     │ ←             ⌘ │
│                 │     │              ▲  │     │ texte tapé      │
│     pétrel      │     │              ┃  │     │ Éch Tab Suppr … │
│                 │     │    pavé      ▼  │     │ Ctrl Alt Maj ⊞  │
│   Maintenir     │     │                 │     │ ←  ↑  ↓  →   🎤 │
│   pour parler   │     │ gauche | droit  │     ├─────────────────┤
│                 │     │ Ctrl Alt Maj ⊞  │     │   clavier du    │
│  🖱    ↵    ⌨  │     │ ⌨       🎤      │     │   téléphone     │
└─────────────────┘     └─────────────────┘     └─────────────────┘
```

`⌘` ouvre le menu des raccourcis.

## Commun aux écrans Souris et Clavier

- **Bouton micro :** maintenir pour parler, relâcher pour arrêter, comme sur l'écran principal. Le texte entendu s'affiche dans un bandeau. Le bouton est grisé s'il manque la clé ou le modèle local.
- **Problème de dictée :** un bandeau orange le signale avec une vibration ; le toucher mène à l'écran orange habituel.
- **Carte déconnectée :** les commandes sont grisées et l'écran le dit. Elles reviennent seules à la reconnexion.
- **Carte à mettre à jour :** les deux écrans affichent « Mets la carte à jour pour utiliser la souris et le clavier », avec un lien vers le guide. La dictée continue de fonctionner.
- L'écran reste allumé et en portrait.

### Touches Ctrl, Alt, Maj et Windows

| Geste | Effet |
|---|---|
| Appui bref | Vaut pour la prochaine touche, le prochain clic ou le prochain défilement |
| Doigt posé | Enfoncée tant que le doigt reste |
| Deux appuis rapides | Verrouillée jusqu'au prochain appui |

Une touche active est colorée. Changer d'écran ou quitter l'application relâche tout.

### Menu des raccourcis

Ctrl+Alt+Suppr, copier, couper, coller, annuler, rétablir, tout sélectionner, enregistrer, rechercher, fenêtre suivante (Alt+Tab), fermer la fenêtre (Alt+F4), afficher le bureau (Windows+D), menu Démarrer, verrouiller (Windows+L), gestionnaire des tâches (Ctrl+Maj+Échap), capture d'écran (Windows+Maj+S), page précédente et suivante.

Quand la carte est réglée sur un autre système que Windows, ceux propres à Windows sont masqués.

## Souris

L'application retient le dernier mode choisi. **Air** est masqué si le téléphone n'a pas de gyroscope.

| Action | Pavé | Air |
|---|---|---|
| Déplacer | Glisser un doigt | Pouce posé sur la zone, bouger le téléphone |
| Clic gauche | Toucher, ou bouton gauche | Toucher, ou bouton gauche |
| Double clic | Toucher deux fois | Toucher deux fois |
| Clic droit | Toucher à deux doigts, ou bouton droit | Bouton droit |
| Clic du milieu | Toucher la bande de défilement | Toucher la bande de défilement |
| Glisser-déposer | Toucher puis glisser, ou tenir le bouton gauche | Toucher puis tenir, ou tenir le bouton gauche |
| Défiler verticalement | Bande à droite, ou deux doigts | Bande à droite |
| Défiler horizontalement | Deux doigts | Maj avec la bande |

- **Pavé :** un mouvement lent est précis, un mouvement rapide va plus loin.
- **Air :** le gyroscope mesure la rotation ; l'accéléromètre donne la verticale, pour que gauche et droite restent justes quelle que soit l'inclinaison du téléphone. Le curseur s'arrête dès que le pouce se lève. Le tremblement de la main est filtré, et le curseur se fige un court instant au début d'un appui pour que le clic tombe au bon endroit.
- Une légère vibration confirme chaque clic.

## Clavier

- Le clavier du téléphone s'ouvre avec l'écran. Chaque caractère part aussitôt, lettre par lettre ; suggestions et correction sont coupées, car elles réécriraient un texte déjà tapé sur l'ordinateur.
- Effacer et Entrée agissent sur l'ordinateur, même quand rien n'est affiché sur le téléphone.
- La ligne en cours s'affiche comme repère. Elle s'efface à Entrée ou en quittant l'écran.
- Rangées ajoutées, à faire défiler de côté : Échap, Tab, Suppr, Inser, Origine, Fin, page haut, page bas, F1 à F12, Impr. écran, flèches. Tenir une flèche, Suppr ou Effacer répète la touche.
- Avec Ctrl, Alt ou Windows actif, une lettre fait un raccourci selon le clavier choisi : Ctrl+A reste Ctrl+A en AZERTY.
- Un caractère que l'ordinateur ne peut pas recevoir, comme un emoji, est signalé et ignoré.
- **Coupure :** ce qui n'a pas été tapé est abandonné et signalé. Des touches ne sont jamais renvoyées plus tard, car le curseur a pu changer de place. Seul le texte dicté est proposé à l'écran orange.

## Réglages

Une page **Souris**, dans Ordinateur :

| Réglage | Départ |
|---|---|
| Vitesse du pointeur en pavé | Moyenne |
| Vitesse du pointeur en l'air | Moyenne |
| Vitesse de défilement | Moyenne |
| Sens de défilement | Le contenu suit le doigt |

## Carte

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

### Compatibilité

- La version de l'état et celle des réglages restent à 1.
- La carte garde son nom, et l'ordinateur voit un seul appareil USB, à la fois clavier et souris.
- Après la mise à jour de la carte, un téléphone déjà associé doit trouver la nouvelle caractéristique sans être associé de nouveau, alors qu'Android garde en mémoire l'ancienne liste.

## Application

- La liaison Bluetooth passe en priorité haute sur les écrans Souris et Clavier, et revient ensuite à la normale.
- Les gestes du pavé, le calcul du mouvement en l'air, le filtre des hésitations, l'état des touches maintenues et le codage des messages vont dans `core`, sans Android.
- Les capteurs ne sont lus que lorsque l'écran Souris est en mode Air.

## Laissé à la construction

Courbes de vitesse, réglage du filtre de tremblement, durée du gel au clic, seuils des gestes, dessin exact des boutons. Ces valeurs se règlent à l'essai sur le téléphone.

## Vérification

**Sur le PC :**
- hésitations : début, milieu et fin de phrase, formes allongées, mots proches conservés (« heure », « humain »), phrases déjà écrites ;
- carte : touches et modificateurs sur les cinq claviers, texte dicté pendant un maintien, relâchement après 2 secondes et à la déconnexion, messages invalides ;
- application : chaque geste du pavé, mouvement en l'air à plusieurs inclinaisons, états des modificateurs, touches abandonnées après une coupure, texte dicté conservé.

**Avec la vraie clé ElevenLabs :** `no_verbatim` avec chaque modèle proposé, en direct et après la dictée.

**Sur le téléphone, avec la carte :**
- mise à jour de la carte depuis le navigateur, sans nouvelle association ;
- chaque ligne du tableau de la souris, dans les deux modes ;
- Ctrl+Alt+Suppr, Alt+Tab, sélection multiple avec Ctrl, Ctrl+A en AZERTY ;
- phrase longue tapée vite, avec effacements ;
- clic dans un champ puis dictée sans changer d'écran ;
- souris pendant une longue frappe ;
- carte débranchée puis application quittée, un bouton tenu : rien ne reste enfoncé ;
- écran de dictée inchangé.

## Livrables

- La nouvelle version de l'application et du programme de la carte, y compris les fichiers de `docs/carte/`.
- `docs/protocole.md`, les conceptions de la carte et de l'application, le README et le guide d'installation à jour.
