# Ultimate Economy (Fabric 1.21.11)

## Obtenir le .jar (gratuit, sans rien installer)
1. Créez un dépôt sur github.com et envoyez-y le contenu de ce dossier (build.gradle doit être à la racine).
2. Le dossier caché `.github` peut être oublié à l'envoi : dans ce cas « Add file > Create new file »,
   nom `.github/workflows/build.yml`, puis collez le contenu du fichier.
3. Onglet Actions > build : attendez la coche verte, puis téléchargez `ultimate-economy-jar`.
4. Décompressez et mettez `ultimate-economy-1.0.0.jar` + Fabric API 1.21.11 dans `mods`.

En cas de croix rouge, copiez les lignes `error:` du journal pour les faire corriger.
En local (JDK 21 + Gradle 9.8.2) : `gradle build`, résultat dans `build/libs`.

## Commandes
/sell /shop /balance /bal /pay /baltop /sellall /worth ; opérateurs : /eco give|take|set|reload.
/pay et /eco ne visent que les joueurs déjà venus sur le serveur.

## Configuration (créée au premier démarrage, dans config/ultimate_economy/)
- prices.json : buy (0 = pas en boutique), sell (0 = invendable), category. Ajoutez/modifiez librement.
- categories.json, enchantments.json, messages.json, config.json (monnaie, limites, priceMultiplier).
Puis `/eco reload`. Un objet retiré de prices.json est recréé : mettez plutôt buy et sell à 0.
buyMultiplier ne sert qu'à la génération (supprimez prices.json pour régénérer).
Les soldes sont dans le dossier du monde : ultimate_economy_balances.json.

## Anti-abus : portée et limites
La vente est plafonnée sous le coût d'achat, y compris via craft, cuisson, taille et forge.
Un prix trop haut saisi à la main est donc réduit en jeu. Minerais, os et poudre d'os ne sont pas en boutique.
Non couvert : échanges avec les villageois, butins, et transformations dans le monde non listées.

## Test rapide après installation
/shop, acheter puis revendre (perte attendue) ; fermer /sell avec des objets (ils reviennent) ;
/pay entre deux joueurs ; redémarrer et vérifier /bal.
