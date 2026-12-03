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

Achat Premium (Google Play Billing) :
- Le produit doit exister dans la Play Console : **Monétiser avec Play → Produits → Produits ponctuels**,
  identifiant **`premium`** (voir `PlayBilling.java`), prix 4,99 €, état Actif.
- Il faut un profil de paiement (marchand) Google Play pour pouvoir le créer.
- Pour tester sans payer : ajoute ton adresse Gmail dans **Paramètres → Test de licence** de la Play Console.
- Dans Android Studio, `versionCode` vaut 100 par défaut : augmente-le à chaque nouvel envoi sur Google Play.
