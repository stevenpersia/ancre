# Ancre

Petite app Android (icône orange fluo, en tête de la liste des applis) pour un couple (ou une famille) : on se prévient
automatiquement quand on est bien arrivé à bon port.

- **Arrivées et départs** : « ✅ Arrivée : École », « 🚗 Départ : Travail »,
  pour les lieux que vous définissez (maison, école, travail…). Les lieux sont
  partagés entre vos téléphones, et chacun peut être pour tout le monde ou pour
  une seule personne.
- **Batterie** : alerte quand le téléphone de l'autre passe sous un seuil
  (15 % par défaut), dernière alerte à 5 %, puis un message quand il est remis
  en charge.
- **« Où es-tu ? »** : demande la position de l'autre en un bouton (réponse
  automatique ou à accepter, au choix).
- **👍 Je suis bien arrivé·e** : un signe manuel, avec la position.
- **🚨 SOS** : le téléphone de l'autre sonne fort, même en silencieux, avec la
  position. Bouton « Tout va bien » pour annuler.
- **Journal** de tout ce qui s'est passé.

## Installer

1. Ouvrir sur le téléphone le fichier `Ancre.apk` reçu (par Claude, par
   message ou depuis les [Releases](../../releases/latest)).
2. Android demande d'autoriser l'installation depuis cette source : accepter.
   Si Play Protect affiche « Application inconnue », choisir
   « Installer quand même ».
3. Ouvrir Ancre, entrer son prénom.
   - Premier téléphone : **Créer notre foyer**. Un QR code s'affiche.
   - Second téléphone : **Rejoindre : scanner le QR code**.
4. Sur chaque téléphone : **Réglages > Autoriser** chaque ligne jusqu'à ce que
   tout soit ✅ (notifications, localisation « Toujours autoriser », pas
   d'économie de batterie…). Sans ça, Android finit par endormir l'app.
5. **Lieux > Ajouter un lieu** (une seule fois : ils arrivent tout seuls sur
   l'autre téléphone).
6. **Réglages > Envoyer une notification de test** pour vérifier que tout passe.

Pour mettre à jour : installer le nouvel APK par-dessus, les réglages sont
gardés.

## Comment ça marche

- Les téléphones s'échangent des messages via [ntfy.sh](https://ntfy.sh), un
  relais de notifications gratuit et sans compte. Chaque foyer a son canal
  secret, et **tout est chiffré** (AES-256-GCM) avec une clé qui n'existe que
  sur vos téléphones et dans le QR code d'invitation : le relais ne voit
  passer que du charabia.
- Les arrivées/départs utilisent le « geofencing » d'Android (services Google
  Play), économe en batterie : le GPS n'est pas allumé en permanence.
- Un service en arrière-plan garde la connexion au relais pour recevoir les
  alertes tout de suite (d'où la notification discrète « Ancre veille »,
  masquable dans les réglages de notifications).
- Les envois passent par une file d'attente (WorkManager) : sans réseau, ils
  partent dès que le réseau revient.

## Mises à jour

À chaque modification poussée sur `main`, GitHub lance les tests, construit
l'APK, le signe avec la clé du foyer (secrets `BONPORT_KEYSTORE_B64` et
`BONPORT_KEYSTORE_PASSWORD`) et le publie dans les Releases du dépôt (public).
Ancre vérifie ces Releases au démarrage et deux fois par jour : un bandeau
« Mise à jour disponible » apparaît sur l'accueil, et un appui sur « Mettre à
jour » télécharge puis installe la nouvelle version. Android vérifie que la
nouvelle version est signée avec la même clé. La première fois, il demande
d'autoriser Ancre à installer des applis. Ensuite (Android 12 et plus), les
mises à jour s'installent sans confirmation. Réglages > Version permet aussi de
vérifier à la main.

## Widgets

Six widgets pour l'écran d'accueil (appui long sur le fond d'écran > Widgets >
Ancre, ou Réglages > Widgets > « Ajouter ») : Statut (4×2), Actions rapides
(4×1), Nous deux (4×2), Bouton SOS (1×1), Mini (2×1) et En grand (2×2). Ils se
redessinent dès qu'un message arrive et passent au rouge en cas de SOS ou de
batterie presque vide. Le bouton SOS d'un widget ouvre un compte à rebours de
5 secondes, annulable. Ils sont faits avec Jetpack Glance ; le test
`WidgetShotTest` les dessine (avec `SHOTS=dossier`, il enregistre les images
qui servent d'aperçu dans le sélecteur de widgets).

Il y a aussi une tuile « SOS Ancre » pour les réglages rapides (le volet tiré
du haut de l'écran), utilisable même téléphone verrouillé. Elle ouvre le même
compte à rebours. Réglages > Bouton SOS rapide propose de l'ajouter en un appui
(Android 13 et plus).

## Développement

```bash
./gradlew assembleDebug          # APK de debug
./gradlew testDebugUnitTest      # tests : chiffrement, parcours des écrans (Robolectric) ; LIVE_NTFY=1 pour un aller-retour réel via ntfy.sh
```

Chaque push sur `main` lance les tests (`.github/workflows/build.yml`). Si
les secrets `BONPORT_KEYSTORE_B64` et `BONPORT_KEYSTORE_PASSWORD` sont
définis, l'Action construit aussi l'APK signé et le publie dans une Release.
Sans eux, l'APK est construit et signé à la main avec la clé gardée hors du
dépôt : sans la même clé, Android refuse d'installer une mise à jour
par-dessus l'app existante.

Police des titres : Space Grotesk (SIL Open Font License), dans
`app/src/main/res/font/`.

Code : Kotlin + Jetpack Compose, `app/src/main/java/app/bonport/`
- `data/` état, modèles, chiffrement, code d'invitation
- `net/` relais ntfy, file d'envoi
- `service/` service d'écoute, traitement des messages reçus
- `geo/` lieux (geofencing) et position
- `ui/` écrans
