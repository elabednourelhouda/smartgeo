# SmartGeo

Application de géolocalisation pour suivre des agents sur le terrain.
L'administrateur voit ses agents sur une carte, leur donne des missions et communique avec eux. Les agents utilisent une application Android.

Projet réalisé par **ZERHOUNI Malak** et **EL ABED Nour El Houda** (UIC, GINFO, S7, 2026).

## Fonctionnalités

**Site web de l'administrateur**

- Tableau de bord avec les agents qui ont un problème en premier (retard, arrêt non prévu, batterie faible)
- Carte en temps réel des agents
- Création et suivi des missions de la journée
- Historique des trajets avec les arrêts et un replay du trajet
- Demande de position à un agent
- Messagerie (pièces jointes, messages vocaux) et appels vidéo
- Gestion des comptes et des horaires de suivi

**Application Android de l'agent**

- Écran « Ma journée » avec les missions dans l'ordre
- Navigation guidée avec instructions vocales en français
- Partage de la position en arrière-plan, avec pause possible
- Pointage automatique à l'arrivée sur le lieu de la mission
- Photo de preuve et compte rendu en fin de mission
- Mode hors ligne : les positions sont envoyées quand le réseau revient

## Télécharger l'application Android

L'APK est disponible dans la page **[Releases](https://github.com/elabednourelhouda/smartgeo/releases/latest)**.
À la première connexion, appuyer sur « Modifier » sous le mot de passe et saisir l'adresse du serveur.

## Installation du serveur

### Windows (sans Docker)

Prérequis : MySQL Server 8 (Java 21 est installé automatiquement s'il manque).

1. Télécharger le projet (bouton **Code → Download ZIP**) et le décompresser.
2. Double-cliquer sur **`INSTALLER-SmartGeo.bat`**.
3. Donner le mot de passe root de MySQL quand le script le demande.

Le script crée la base de données, construit le serveur, le démarre, crée un raccourci sur le Bureau et ouvre le site. Il affiche aussi le mot de passe du compte `admin` : il faut le noter.

Pour avoir les données de démonstration : `.\deploy.ps1 -Demo` dans PowerShell.

### Serveur Linux (avec Docker)

Une seule commande sur un serveur Ubuntu neuf :

```bash
curl -fsSL https://raw.githubusercontent.com/elabednourelhouda/smartgeo/main/deploy.sh | sudo bash
```

Le script installe Docker si besoin, génère les mots de passe, puis démarre MySQL et SmartGeo (avec HTTPS si on donne un nom de domaine).

Autres commandes : `./deploy.sh update`, `./deploy.sh backup`, `./deploy.sh status`, `./deploy.sh logs`, `./deploy.sh stop`.

Toutes les explications sont dans **[DEPLOIEMENT.md](DEPLOIEMENT.md)**.

## Technologies

| Partie | Technologies |
| --- | --- |
| Serveur | Java 21, Spring Boot 4.2, Spring Data JPA, Spring Security (BCrypt, JWT) |
| Base de données | MySQL 8.4 (H2 pour les tests) |
| Site web | Thymeleaf, Bootstrap 5, JavaScript, Leaflet |
| Application mobile | Kotlin, Jetpack Compose, osmdroid |
| Cartes | OpenStreetMap, OSRM, Nominatim |
| Appels vidéo | WebRTC |
| Déploiement | Docker Compose, Caddy, scripts `deploy.sh` et `deploy.ps1` |

## Organisation du projet

```
smartgeo/
├── src/                     serveur Spring Boot et site web (Thymeleaf)
├── android/                 application Android (Kotlin)
├── deploy/                  fichiers de déploiement (Caddy, script SQL)
├── deploy.sh                installation sur Linux (Docker)
├── deploy.ps1               installation sur Windows
├── INSTALLER-SmartGeo.bat   installation Windows en double-clic
├── docker-compose.yml       MySQL + SmartGeo + Caddy
└── DEPLOIEMENT.md           guide de déploiement
```

## Pour les développeurs

- Lancer le serveur dans IntelliJ : MySQL doit tourner avec la base créée par `deploy/mysql-setup.sql`.
- Sans MySQL : lancer avec le profil `h2` (Run configuration → Active profiles : `h2`).
- Comptes de démonstration : `admin` / `admin1234` (site web), `ali` / `demo1234` (application).
- Chaque pull request est analysée par SonarQube Cloud.
