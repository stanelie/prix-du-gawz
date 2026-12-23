# prix du gawz ⛽

Le gaz est pas donné. Cette petite app Android te montre sur une carte les
stations d'essence autour de toi au Québec, avec leurs prix, pour que tu
saches où faire le plein sans faire le tour de la ville.

*A small Android app that maps nearby Quebec gas stations and their prices.*

## Ce que ça fait

- Te localise et affiche les stations proches sur Google Maps, avec des
  prix colorés du vert (moins cher) au rouge
- **Ma position** : un cercle autour de toi, de 2 à 100 km au choix avec
  le bouton en haut, avec les stations qui s'y trouvent
- **Épingle** : un appui long sur la carte déplace le centre du cercle
  ailleurs (le chalet, le chemin du retour…)
- Le bouton ⌖ enlève l'épingle, te recentre et recharge les prix
- Ou cherche par **région** administrative, au choix dans les préférences
- Carburant (ordinaire, super, diesel) dans les préférences
- Pas de carte Costco? Cache-les d'un coup dans les préférences

Les données viennent du fichier public de la Régie de l'énergie du Québec :
`https://regieessencequebec.ca/stations.geojson.gz`.

## Compiler

1. Ouvre le projet dans Android Studio (Kotlin + Jetpack Compose).
2. Ajoute ta propre clé Google Maps dans `local.properties` (jamais commité) :

   ```
   MAPS_API_KEY=ta_clé_ici
   ```

3. `./gradlew assembleDebug`

## Installer sur ton téléphone

Chaque changement fusionné dans `main` devient une
[release GitHub](https://github.com/stanelie/prix-du-gawz/releases) avec un APK
signé, compilé dans le nuage. Avec [Obtainium](https://obtainium.imranr.dev/),
ajoute `https://github.com/stanelie/prix-du-gawz` et les mises à jour arrivent
toutes seules. Les détails sont dans [docs/ci.md](docs/ci.md).
