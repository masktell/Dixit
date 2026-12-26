# Fabrication du pétrel

Le pétrel de l'écran principal, `app/src/main/assets/petrel.glb`, est fabriqué en deux étapes. Depuis `android/tools/petrel` :

```
uv run --no-project --with numpy --with scipy --with scikit-image shapes.py
blender -b --factory-startup --python-exit-code 1 -P model.py
```

- `forms.py` : surfaces, boules, tubes et courbes.
- `shapes.py` : corps, bec, yeux, paupières, pattes, casque et emplacement de chaque plume.
- `model.py` : allège les formes, attache chaque point aux os, calcule les ombres douces et écrit le fichier. S'arrête si un point est mal attaché ou si le modèle est trop lourd.

Blender 5.3 convient. Les fichiers intermédiaires vont dans `build`, ignoré par git. `PetrelRig.kt` fait bouger les os d'après leur nom.
