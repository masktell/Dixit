"""La bibliothèque USB inclut FS.h sans que PlatformIO détecte cette dépendance : ajoute son dossier."""
import os

Import("env")  # noqa: F821

framework = env.PioPlatform().get_package_dir("framework-arduinoespressif32")  # noqa: F821
if framework:
    env.Append(CPPPATH=[os.path.join(framework, "libraries", "FS", "src")])  # noqa: F821