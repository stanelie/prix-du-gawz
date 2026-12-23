# prix du gawz ⛽

Le gaz est pas donné. Cette petite app Android te montre sur une carte les
stations d'essence autour de toi au Québec, avec leurs prix, pour que tu
saches où faire le plein sans faire le tour de la ville.

*A small Android app that maps nearby Quebec gas stations and their prices.*

## Ce que ça fait

- Te localise et affiche les stations proches sur Google Maps
- Choix du type de carburant
- Limite par nombre de stations ou par rayon (km)
- Bouton pour rafraîchir ta position et les prix

Les données viennent du fichier public de la Régie de l'énergie du Québec :
`https://regieessencequebec.ca/stations.geojson.gz`.

## Compiler

1. Ouvre le projet dans Android Studio (Kotlin + Jetpack Compose).
2. Ajoute ta propre clé Google Maps dans `local.properties` (jamais commité) :

   ```
   MAPS_API_KEY=ta_clé_ici
   ```

3. `./gradlew assembleDebug`
