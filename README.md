<p align="center"><img src="docs/logo.png" alt="Umbra" width="650"></p>

# Umbra

Mod Fabric côté client pour Minecraft 1.21.11 : un menu rond pour voir les grottes, le sculk, les coffres et les joueurs à travers les blocs, avec X-Ray et freecam. Rien à installer sur le serveur.

| X-Ray | Grottes, sculk et coffres |
| --- | --- |
| ![X-Ray](docs/xray.png) | ![Grottes](docs/grottes.png) |

## Utilisation

Maintiens **H** : un menu rond s'ouvre. Clique sur une catégorie pour l'ouvrir, puis sur une option pour l'activer ou la désactiver.
Clique au centre (ou clic droit) pour revenir. Relâche H pour fermer ; si tu vises une option sans avoir cliqué, relâcher la choisit.
La touche se change dans Options > Contrôles > Assignation des touches, catégorie « Umbra ».

| Catégorie | Option | Effet |
| --- | --- | --- |
| Grottes | Toutes | toutes les grottes en vert, à 6 chunks autour de toi (pas dans le Nether) |
| Grottes | Grottes sculk | zones de sculk en bleu clair |
| Grottes | Hurleurs | Sculk Shriekers en orange, Sculk Catalysts en rose |
| Butin | X-Ray | seuls les minerais, coffres, tonneaux et spawners restent visibles (avec ou sans Sodium 0.8) |
| Butin | Coffres | coffres en jaune, ender chests en violet |
| Butin | Tonneaux | tonneaux en marron |
| Butin | Minecarts | toutes les sortes, en blanc |
| Tracker | Joueurs | cadre rouge, trait, nom et distance |
| Tracker | Mobs hostiles | pareil, en orange |
| Tracker | Mobs amicaux | pareil, en vert (les neutres comme les loups aussi) |
| Tracker | Pseudos | activé de base ; désactivé, cache les noms du tracker et les pseudos affichés par le jeu |
| Mouvement | Freecam | la caméra se déplace seule (mêmes touches que le vol, sprint = plus vite), ton perso ne bouge pas |
| Mouvement | Inventory Move | marcher, sauter et sprinter avec l'inventaire, un coffre, etc. ouvert (sauf en écrivant dans une case de texte) |

Au lancement, Umbra demande à GitHub s'il existe une version plus récente et te prévient en jeu avec un lien. Rien n'est téléchargé tout seul.

## Installer

1. Fabric Loader pour la 1.21.11 : https://fabricmc.net/use/installer/
2. Dans `%APPDATA%\.minecraft\mods` : [Fabric API](https://modrinth.com/mod/fabric-api) pour la 1.21.11 et le `.jar` de la [dernière release](https://github.com/BT62INC/Umbra/releases/latest). Supprime l'ancien `warden-highlight-….jar` si tu l'avais.
3. Lance le profil Fabric 1.21.11.

## À savoir

- Le mod ne montre que ce que le serveur a envoyé : chunks chargés, joueurs, mobs et minecarts assez proches.
- « Grottes » = l'air situé au moins 5 blocs sous la surface : une grande cave de maison peut donc être surlignée.
- Ces fonctions sont considérées comme de la triche sur la plupart des serveurs multijoueurs.

## Compiler

Il faut un JDK 25 (pour Gradle/Loom) et un JDK 21 (pour le mod), et un dossier au chemin court (par exemple `C:\dev\Umbra`).

    .\gradlew.bat build

Le jar sort dans `build/libs`. Tests dans un vrai client : `runClientGameTest`, `runClientGameTestNatural`, `runProductionClientGameTest` (ajouter `-PavecSodium` pour lancer avec Sodium).
