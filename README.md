# prix du gawz ⛽

Le gaz est pas donné. Cette petite app Android te montre sur une carte les
stations d'essence autour de toi au Québec, avec leurs prix, pour que tu
saches où faire le plein sans faire le tour de la ville.

*A small Android app that maps nearby Quebec gas stations and their prices.*

## Ce que ça fait

- Te localise et affiche les stations proches sur Google Maps, avec des
  prix colorés du vert (moins cher) au rouge
- **Ma position** : un cercle autour de toi avec les N stations les plus
  proches — plus tu en demandes, plus le cercle s'élargit
- **Épingle** : un appui long sur la carte déplace le centre du cercle
  ailleurs (le chalet, le chemin du retour…)
- Le bouton ⌖ enlève l'épingle, te recentre et recharge les prix
- Ou cherche par **région** administrative, au choix dans les préférences
- Carburant (ordinaire, super, diesel) dans les préférences

Les données viennent du fichier public de la Régie de l'énergie du Québec :
`https://regieessencequebec.ca/stations.geojson.gz`.

## Compiler

1. Ouvre le projet dans Android Studio (Kotlin + Jetpack Compose).
2. Ajoute ta propre clé Google Maps dans `local.properties` (jamais commité) :

   ```
   MAPS_API_KEY=ta_clé_ici
   ```

3. `./gradlew assembleDebug`
