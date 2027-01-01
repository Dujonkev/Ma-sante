# Changelog

## 0.2.3

- **Application Android 0.2.3** : fermeture garantie des connexions dans `Updater`, téléchargement atomique (`.tmp` + vérification SHA-256 + plafond de taille), message explicite sur erreur HTTP 404 et plafond de lecture dans `Sender`.

## 0.2.2

- **Sommeil** : plus de double comptage quand des phases débordent de la nuit ou se chevauchent.

## 0.2.1

- **Carte** : l'abonnement aux données démarre même si Home Assistant est prêt avant la configuration de la carte.
- **2 blueprints** : « Objectif de pas atteint » et « Bilan santé du soir ».

## 0.2.0

- Appli : elle prévient quand une nouvelle version existe et l'installe avec le bouton « Mettre à jour »

## 0.1.1

- Carte : les mesures de plus de 24 h affichent leur date
- Carte : un message prévient quand la nuit n'a pas de phases, car sa durée peut être une simple estimation

## 0.1.0

Première version.

- Intégration Home Assistant : pas, sommeil, cœur, mesures et séances, un appareil par personne
- Carte Ma Santé, en style normal ou néon
- Appli Android qui lit Health Connect et envoie les données chiffrées
