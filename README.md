<p align="center"><img src="docs/logo.png" alt="Umbra" width="650"></p>

# Umbra

Mod Fabric côté client pour Minecraft 1.21.11 : un menu rond pour voir les grottes, le sculk, les coffres et les joueurs à travers les blocs, le contenu des coffres et les échanges des villageois, avec X-Ray, freecam et fullbright. Rien à installer sur le serveur.

| X-Ray | Grottes, sculk et coffres |
| --- | --- |
| ![X-Ray](docs/xray.png) | ![Grottes](docs/grottes.png) |

## Utilisation

| Touche de base | Ouvre |
| --- | --- |
| **H** (maintenir) | le menu rond, avec toutes les options par catégorie |
| **J** | le Panneau complet |
| **K** (maintenir) | un menu rond avec seulement tes favoris |
| **N** | allume ou éteint « Auto endermen » |
| **U** | allume ou éteint « Auto alchimie » |
| **I** | allume ou éteint « Auto émeraudes » |

Pour choisir tes favoris (10 au maximum) : dans le Panneau complet, onglet Options, clic droit sur une option. Une étoile apparaît dessus.

Maintiens **H** : un menu rond s'ouvre. Clique sur une catégorie pour l'ouvrir, puis sur une option pour l'activer ou la désactiver.
Clique au centre (ou clic droit) pour revenir. Relâche H pour fermer ; si tu vises une option sans avoir cliqué, relâcher la choisit.

Sous le menu rond, deux boutons :

- **Panneau complet** : ouvre la deuxième interface, qui reste ouverte sans tenir la touche (Échap pour fermer). Onze onglets, décrits plus bas : options, recherche, blocs, bases, blocs X-Ray, mobs suivis, items au sol, amis, couleurs, distances et langue.
- **Tout réinitialiser** : remet tout comme à l'installation : options, blocs cherchés, blocs X-Ray, filtres, amis, favoris, couleurs, distances et langue (pas la liste des bases). Il faut cliquer deux fois.

Tes choix sont gardés d'une partie à l'autre, dans `config/umbra.json` (sauf Freecam, Auto endermen, Auto alchimie, Auto émeraudes et la recherche en cours).

## Toutes les options, et où elles sont

Les couleurs et les distances indiquées sont celles de base, tout se règle dans le Panneau complet. Au départ, tout est éteint sauf « Pseudos », « Shulkers », « Ender chest », « Blocs cherchés » (qui ne montre rien tant que tu n'as pas choisi de blocs) et « Ouverture auto » (qui ne sert que si « Coffres & co » est activé).

### H > Grottes

| Option | Effet |
| --- | --- |
| **Toutes** | toutes les grottes en vert, à 6 chunks autour de toi (pas dans le Nether) |
| **Grottes sculk** | zones de sculk en bleu clair |
| **Hurleurs** | Sculk Shriekers en orange, Sculk Catalysts en rose |
| **Bulle Warden** | alerte avec un son quand un Warden apparaît, distance, direction et colère du plus proche en haut de l'écran, et une bulle de 16 blocs autour de lui : la distance à laquelle il entend |

### H > Monde

| Option | Effet |
| --- | --- |
| **Zones de spawn** | le sol où les mobs hostiles peuvent apparaître, à 16 blocs autour de toi : rouge = à toute heure, jaune = la nuit seulement. Certains mobs et biomes ont leurs propres règles (slimes, champignons…) |
| **Spawners** | spawners et trial spawners en rouge, à travers les blocs |
| **Portails** | portails du Nether en violet, portails de l'End en turquoise, à travers les blocs |
| **Cultures mûres** | ce qui est prêt à récolter, en vert : blé, carottes, patates, betteraves, verrues du Nether, cacao, baies sucrées, plantes carnivores, melons et citrouilles |
| **Blocs cherchés** | allume ou éteint les blocs choisis dans Panneau complet > Blocs |
| **Base finder** | cherche les bases souterraines pendant que tu voyages (voir plus bas) |
| **Portée balises** | la zone où chaque balise donne ses effets, selon la taille de sa pyramide, avec la limite tracée à la hauteur de tes pieds. Affichée même si aucun effet n'est choisi |

### H > Butin

| Option | Effet |
| --- | --- |
| **X-Ray** | seuls les minerais, coffres, tonneaux et spawners restent visibles (avec ou sans Sodium 0.8). Pour choisir lesquels : Panneau complet > Blocs X-Ray |
| **Coffres** | coffres en jaune, ender chests en violet |
| **Tonneaux** | tonneaux en marron |
| **Minecarts** | toutes les sortes, en blanc |
| **Items au sol** | cadre turquoise à travers les blocs ; nom et quantité à moins de 32 blocs |
| **Vault auto (en test)** | avec une ominous trial key en main, vise un vault : le clic part tout seul quand le Heavy Core s'affiche. D'après le code du jeu, le butin est tiré à part de l'item affiché : rien ne garantit que ça aide |

### H > Tracker

| Option | Effet |
| --- | --- |
| **Joueurs** | cadre rouge, trait, nom et distance |
| **Joueurs lointains** | ceux qui sont trop loin pour être chargés, d'après la barre de localisation du jeu : leur chunk jusqu'à 332 blocs, puis seulement leur direction. Rien si le serveur l'a désactivée |
| **Mobs hostiles** | pareil, en orange |
| **Mobs amicaux** | pareil, en vert (les neutres comme les loups aussi) |
| **Pseudos** | activé de base ; désactivé, cache les noms du tracker et les pseudos affichés par le jeu |
| **Invisibles** | les joueurs et mobs invisibles apparaissent en transparence (pas les porte-armures) |

### H > Alertes

| Option | Effet |
| --- | --- |
| **Mobs qui te visent** | les mobs qui t'attaquent passent en rose vif, à moins de 64 blocs, même si le Tracker est éteint. Exact en solo. En multi c'est une estimation : le serveur ne dit pas qui est visé, et ne dit rien du tout pour certains mobs (slimes, phantoms, blazes…) |
| **Alerte creeper** | deux notes quand un creeper en vue arrive à moins de 12 blocs (réglable), même dans ton dos, puis une alarme de plus en plus rapide s'il va exploser |
| **Explosions** | TNT allumée et creepers qui gonflent : compte à rebours, zone de dégâts, et alerte sous le viseur si tu es dedans |
| **Alerte joueur** | un son et un message avec le pseudo quand un joueur arrive à moins de 64 blocs (réglable). Il est signalé à nouveau s'il revient après 30 secondes. Tes amis sont ignorés |

### H > Stockage

| Option | Effet |
| --- | --- |
| **Coffres & co** | vise un coffre, une shulker box, un tonneau, un entonnoir, un four, un ender chest, un minecart de stockage… (jusqu'à 24 blocs) : son contenu s'affiche à côté du viseur |
| **Ouverture auto** | pour « Coffres & co » en multi, activé de base : le mod ouvre et referme tout seul ce que tu vises à portée de main, sans afficher l'écran |
| **Shulkers** | activé de base : dans l'inventaire, un coffre, etc., passe la souris sur une shulker box et ses items s'affichent en grille. Indépendant de « Coffres & co » |
| **Ender chest** | activé de base : passe la souris sur un ender chest dans un inventaire pour voir ce qu'il contient. En multi, il faut l'avoir ouvert une fois depuis ta connexion |

### H > Infos

| Option | Effet |
| --- | --- |
| **Villageois** | vise un villageois : métier, niveau, échanges avec les prix, enchantement des livres et stock restant. Marche aussi avec le marchand ambulant |
| **Vie** | vie des mobs et joueurs au-dessus de leur tête, du vert au rouge, à moins de 24 blocs et en vue (ou suivis par le Tracker) |
| **Chevaux** | vise un cheval, un âne, une mule… : vitesse, hauteur de saut et vie, du rouge (mauvais) au vert (excellent) |
| **Équipement** | vise un joueur : armure, objets en main et leurs enchantements |

En solo, « Coffres & co » et « Villageois » marchent de loin et sont toujours à jour. **En multi, le serveur n'envoie le contenu d'un coffre que si on l'ouvre** :

- « Ouverture auto » le fait à ta place, à portée de main (environ 4 blocs), puis Umbra s'en souvient jusqu'à ta déconnexion, même de plus loin.
- Le serveur et les autres joueurs peuvent le remarquer : le coffre s'ouvre et se referme vraiment. Désactive l'option si tu ne veux pas.
- Elle ne touche pas aux coffres piégés (signal de redstone), aux bateaux avec coffre, ni à rien quand un piglin est à moins de 16 blocs. Là, ouvre toi-même.
- Pour les échanges d'un villageois, ouvre-le une fois.

### H > Divers

| Option | Effet |
| --- | --- |
| **Freecam** | la caméra se déplace seule (mêmes touches que le vol, sprint = plus vite), ton perso ne bouge pas |
| **Inventory Move** | marcher, sauter et sprinter avec l'inventaire, un coffre, etc. ouvert (sauf en écrivant dans une case de texte) |
| **Fullbright** | tout est éclairé au maximum, même dans le noir |
| **No Darkness** | enlève l'obscurité donnée par le Warden et les Sculk Shriekers (brouillard et écran qui s'assombrit). L'effet reste affiché dans l'inventaire |
| **Vue claire** | enlève le brouillard (air, eau, lave, neige poudreuse), la cécité, et les flammes, l'eau, la citrouille et le givre sur l'écran. Ne touche pas à l'obscurité du Warden (« No Darkness ») ni à la lumière (« Fullbright ») |
| **Fil d'Ariane** | une ligne montre le chemin parcouru depuis que l'option est allumée. Effacée si tu l'éteins ou changes de dimension |
| **Auto endermen** | pour une farm à endermen : tape ceux que tu vises, mange, vend les perles avec `/sell` quand l'inventaire est plein et jette les têtes d'enderman derrière toi. Il lui faut un serveur où `/sell` ouvre un menu de vente. [Tout est expliqué dans le wiki](https://github.com/BT62INC/Umbra/wiki/Divers#auto-endermen) |
| **Auto alchimie** | pour monter une compétence d'alchimie : achète des Splash Potion of Fire Resistance avec `/shop` et les lance là où tu regardes, jusqu'à dépenser le budget. Il lui faut un serveur avec le bon menu `/shop`. [Tout est expliqué dans le wiki](https://github.com/BT62INC/Umbra/wiki/Divers#auto-alchimie) |
| **Auto émeraudes** | commerce en boucle avec un bibliothécaire et un cartographe (verre, vitres, émeraudes), met les blocs d'émeraude dans les shulkers posées, et échange les pleines contre des vides dans deux doubles coffres. [Tout est expliqué dans le wiki](https://github.com/BT62INC/Umbra/wiki/Divers#auto-émeraudes) |

### Base finder

Allume-le et voyage, par exemple en élytres : quand il trouve une base souterraine, tu as un son, un message, un cadre jaune avec une ligne jusqu'au ciel (visibles à moins de 512 blocs), et elle s'ajoute dans Panneau complet > Bases :

- **À trier** : ce qu'il vient de trouver. « Sauver » pour garder (tu peux taper un nom), « ✕ » pour supprimer.
- **Sauvées** : tes bases, affichées en vert avec leur nom et la distance, à travers tout et de n'importe où dans la dimension, même quand le Base finder est éteint. Le bouton « Visible / Masquée » les cache une par une, « Nommer » change le nom, « ✕ » (deux clics) supprime.
- **Supprimées** : elles n'apparaissent plus et ne sont plus signalées. « Remettre » en cas d'erreur.

Tout est gardé après la déconnexion, séparément pour chaque monde et chaque serveur, dans `config/umbra-bases.json` sur ton PC. « Tout réinitialiser » n'y touche pas.

- **Sensibilité** : faible = seulement les grosses bases, haute = la moindre petite cachette, avec plus d'erreurs.
- **Structures** : signale aussi les cités antiques, chambres des épreuves, forts (portail de l'End), forteresses du Nether, bastions, cités de l'End et donjons. Éteins le bouton pour n'avoir que les bases.
- Il regarde les coffres, tonneaux, shulkers, ender chests, tables d'enchantement, balises, fours, entonnoirs, lits, alambics, distributeurs, panneaux, villageois… à au moins 4 blocs sous la surface, et compte les points par zone. Quelques coffres seuls ne suffisent pas.
- Il ne voit que les chunks envoyés par le serveur : si tu voles trop vite, ou si le serveur cache les blocs souterrains (anti-xray), il peut rater des bases. Les villageois ne sont connus que de près.
- Il peut se tromper sur des structures naturelles (igloo avec cave, grandes maisons de village…). Une base sans coffres ni machines est invisible pour lui.

### H > Panneau complet

| Onglet | Effet |
| --- | --- |
| **Options** | toutes les options ci-dessus sur une seule page, avec une barre pour en chercher une. Passe la souris sur une option pour savoir ce qu'elle fait (dans le menu rond aussi, l'explication est en haut) |
| **Recherche** | tape un nom d'item ou un enchantement (« diamant », « raccommodage ») : les coffres qui en contiennent s'allument avec la quantité, même s'il est dans une shulker rangée dedans, et les villageois qui le vendent s'allument avec leur prix. « Effacer » pour arrêter |
| **Recherche**, bouton « Joueurs » | tape « netherite », « totem », « mending »… (plusieurs avec des virgules) : les joueurs chargés autour de toi qui portent ou tiennent ça s'allument, avec la liste. Leur inventaire n'est jamais visible |
| **Blocs** | tape un nom (« améthyste », « ruche », « TNT ») et clique sur les blocs voulus : ils s'allument à travers les murs. Un bloc trop courant (pierre…) n'est pas montré là où il remplit plus d'un quart de la zone |
| **Bases** | les bases trouvées par le Base finder : à trier, sauvées, supprimées (voir plus haut) |
| **Blocs X-Ray** | choisis chaque minerai, coffres, tonneaux, spawners… Boutons « Tout » et « Rien » |
| **Mobs suivis** | choisis les mobs suivis par le Tracker, par exemple seulement les creepers. Rien de choisi = tous |
| **Joueurs suivis** | choisis les joueurs montrés par le Tracker, ou ceux à cacher. Rien de choisi = tous |
| **Items au sol** | choisis les items montrés par « Items au sol ». « Précieux » ajoute d'un coup diamant, netherite, élytres, totems… Rien de choisi = tous |
| **Amis** | les joueurs ignorés par « Alerte joueur » : clique sur un joueur connecté, ou tape un pseudo puis « Ajouter » |
| **Couleurs** | la couleur de chaque surlignage : 16 couleurs toutes prêtes ou un code comme `#FF8800` |
| **Distances** | portée des grottes (2 à 10 chunks), des zones de spawn (8 à 32 blocs), du Tracker, des alertes joueur et creeper, des noms d'items au sol, de « Coffres & co » / « Villageois » et de la vie, plus le budget de « Auto alchimie ». Plus de chunks de grottes = plus de calcul |
| **Langue** | la langue des textes d'Umbra : celle du jeu (de base), anglais, français, espagnol, allemand, italien, portugais, polonais ou russe. Les noms d'items, de blocs et de mobs restent dans la langue du jeu |

En solo, la recherche lit tous les stockages et villageois chargés autour de toi. En multi, seulement les stockages que tu as déjà ouverts ou vus avec « Coffres & co », et les villageois que tu as ouverts, jusqu'à ta déconnexion. Les coffres dont le butin n'est pas encore généré, les ender chests et les minecarts ne sont pas cherchés.

### Ailleurs

| Quoi | Où |
| --- | --- |
| **Changer les touches H, J, K, N, U et I** | Options > Contrôles > Assignation des touches > Umbra |
| **Mise à jour** | automatique : au lancement, Umbra demande à GitHub s'il existe une version plus récente et te prévient en jeu avec un lien. Rien n'est téléchargé tout seul |

## Installer

1. Fabric Loader pour la 1.21.11 : https://fabricmc.net/use/installer/
2. Dans `%APPDATA%\.minecraft\mods` : [Fabric API](https://modrinth.com/mod/fabric-api) pour la 1.21.11 et le `.jar` de la [dernière release](https://github.com/BT62INC/Umbra/releases/latest). Supprime l'ancien `warden-highlight-….jar` si tu l'avais.
3. Lance le profil Fabric 1.21.11.

## À savoir

- Le mod ne montre que ce que le serveur a envoyé : chunks chargés, joueurs, mobs, items et minecarts assez proches.
- La vie des joueurs peut être fausse : certains serveurs la cachent.
- « Toutes » (les grottes) = l'air situé au moins 5 blocs sous la surface : une grande cave de maison peut donc être surlignée.
- Ces fonctions sont considérées comme de la triche sur la plupart des serveurs multijoueurs.

## Compiler

Il faut un JDK 25 (pour Gradle/Loom) et un JDK 21 (pour le mod), et un dossier au chemin court (par exemple `C:\dev\Umbra`).

    .\gradlew.bat build

Le jar sort dans `build/libs`. Tests dans un vrai client : `runClientGameTest`, `runClientGameTestNatural`, `runProductionClientGameTest` (ajouter `-PavecSodium` pour lancer avec Sodium).

## Licence

Copyright (C) 2026 BT62INC. Umbra est sous licence [GNU GPL 3.0](LICENSE) : tu peux l'utiliser, le modifier et le republier, à condition de garder la mention de l'auteur, de fournir le code source et de rester sous la même licence. Fourni sans aucune garantie.
