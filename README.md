# Ma Santé pour Home Assistant

Tes pas, ton sommeil, ton cœur et tes séances dans Home Assistant, sans cloud tiers.

<p align="center">
  <a href="https://github.com/Dujonkev/Ma-sante/releases"><img src="https://img.shields.io/github/v/release/Dujonkev/Ma-sante?label=version&color=0b5fa5" alt="Dernière version"></a>
  <a href="https://github.com/Dujonkev/Ma-sante/actions/workflows/validation.yml"><img src="https://github.com/Dujonkev/Ma-sante/actions/workflows/validation.yml/badge.svg" alt="Validation"></a>
  <a href="https://forum.hacf.fr/t/87003"><img src="https://img.shields.io/badge/forum-HACF-18BCF2" alt="Sujet sur le forum HACF"></a>
  <a href="https://buymeacoffee.com/mrdjango"><img src="https://img.shields.io/badge/M'offrir%20un%20caf%C3%A9-FF813F?logo=buymeacoffee&logoColor=white" alt="M'offrir un café"></a>
</p>

Une petite appli Android lit **Health Connect**, le point de rencontre des applis santé sur Android, et envoie les données chiffrées à ton Home Assistant.

![Carte Ma Santé](images/carte.png)

> Vérifiée sur Home Assistant 2026.10 et 2026.12, avec un Galaxy S24 et Samsung Health.

## Sources

| Appli | Comment |
|---|---|
| Samsung Health | Réglages de Samsung Health, Health Connect, tout autoriser |
| Mi Fitness, Fitbit, Strava, Garmin… | Si l'appli sait écrire dans Health Connect, active-le dans ses réglages |
| Google Fit | Son API s'arrête fin 2026 |
| Apple Santé | Pas encore pris en charge (il faut une appli iPhone) |

## Installation

1. Marketplace de Home Assistant (anciennement HACS), *Dépôts personnalisés* : ajoute `https://github.com/Dujonkev/ma-sante`, type *Intégration*, puis installe **Ma Santé**. À la main : copie `custom_components/ma_sante` dans `config/custom_components`.
2. Redémarre Home Assistant.
3. Installe `MaSante-X.Y.Z.apk`, joint à la dernière [release](https://github.com/Dujonkev/ma-sante/releases), sur le téléphone.
4. *Paramètres, Appareils et services, Ajouter une intégration, Ma Santé* : donne un prénom, puis scanne le QR code avec l'appli et touche **Valider**.
5. Dans l'appli, choisis les autorisations, y compris l'accès en arrière-plan.

Ajoute l'intégration une fois par personne.

## Mise à jour de l'appli

Depuis la version 0.2.0, l'appli cherche une nouvelle version à chaque ouverture. Touche **Mettre à jour**, puis confirme dans Android. La première fois, Android demande d'autoriser Ma Santé à installer des applis.

## Carte

Elle est chargée automatiquement et se règle dans l'éditeur visuel.

```yaml
type: custom:ma-sante-card
theme: neon        # ou auto
sections: [rings, sleep, heart, week, vitals, workouts]
# entry_id: ...    # une seule personne ; sinon des boutons permettent de choisir
```

## Capteurs

Toujours présents : pas, sommeil, fréquence cardiaque, dernière synchro, objectif de pas atteint.

Créés quand la donnée arrive : distance, calories, étages, exercice, phases de sommeil, endormissement et réveil, fréquence cardiaque min, max, moyenne et au repos, variabilité, oxygène, poids, masse grasse, tension, respiration, température, dernière séance.

## Bon à savoir

- Android autorise un envoi toutes les 15 minutes environ. Ce n'est pas du temps réel.
- Le premier envoi reprend 30 jours, les suivants 7.
- Les pas en double sont retirés par Health Connect, selon la priorité des applis dans ses réglages. L'appli permet aussi d'en imposer une.
- Les échanges sont chiffrés en AES-256-GCM. La clé n'est que dans le QR code, le téléphone et Home Assistant.
- Supprimer une personne efface ses données enregistrées par l'intégration. L'historique des capteurs suit la durée de conservation de Home Assistant.
- Ces données servent au suivi personnel, pas à un diagnostic.

## Développement

`python -m pytest tests` pour l'intégration (avec `pytest-homeassistant-custom-component`), `gradle :app:testDebugUnitTest` dans `android` pour l'appli. Publication et signature : voir [android/README.md](android/README.md).
