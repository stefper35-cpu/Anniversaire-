# Mes anniversaires — projet Android Studio

1. Dans Android Studio : **File → Open…** puis choisis ce dossier (`Anniversaires-AndroidStudio`).
2. Accepte « Trust project ». Android Studio télécharge Gradle 8.13 et les bibliothèques (quelques minutes la première fois).
   S'il demande d'installer le SDK Android 36, accepte.
3. Branche ton téléphone (débogage USB activé) ou lance un émulateur, puis appuie sur ▶ **Run 'app'**.

Où se trouve quoi :
- `app/src/main/assets/index.html` : toute l'application (écrans, calendrier, messages…). La page vient du dépôt GitHub.
- `app/src/main/java/fr/stefper/anniversaires/` : le code Android (MainActivity, rappels quotidiens, widget).
- `app/src/main/res/` : icônes, widget, couleurs.

Fichier pour le Play Store : **Build → Generate Signed App Bundle / APK… → Android App Bundle**,
avec la clé `upload-anniversaires.jks` (alias `upload`). Augmente `versionCode` dans `app/build.gradle` à chaque nouvelle version.
