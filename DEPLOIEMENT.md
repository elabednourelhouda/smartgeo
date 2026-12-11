# SmartGeo — Guide de déploiement

SmartGeo est prêt à être mis en service : **une commande** démarre le serveur et sa base de données **MySQL**, sur n'importe quel serveur (PC de la commune, serveur interne ou VPS dans le cloud).

## 1. Architecture en production

```
 Agents (appli Android, 4G)          Administrateurs (navigateur)
              │  HTTPS                          │  HTTPS
              ▼                                 ▼
        ┌──────────────────────────────────────────────┐
        │  Caddy : HTTPS automatique (Let's Encrypt)   │  ← nom de domaine, ex. smartgeo.commune.ma
        ├──────────────────────────────────────────────┤
        │  SmartGeo : Spring Boot 4 / Java 21          │  ← API REST + JWT, site web admin
        ├──────────────────────────────────────────────┤
        │  MySQL 8.4 : données (volume persistant)     │  ← sauvegardes quotidiennes
        └──────────────────────────────────────────────┘
              3 conteneurs Docker (docker-compose.yml)
```

- **Base de données réelle : MySQL 8.4** (utf8mb4). Les tables sont créées automatiquement à partir des entités JPA.
- **Secrets hors du code** : mots de passe, clé JWT et compte admin passent par des variables d'environnement (fichier `.env`, jamais envoyé sur GitHub).
- **Fichiers** (photos de mission, vocaux, pièces jointes) et **base** sur des volumes persistants : une mise à jour ne perd aucune donnée.
- **Sécurité** : HTTPS partout, mots de passe BCrypt, JWT pour l'appli, CSRF pour le site, conteneur lancé sans les droits root.

## Installation automatique pour les clients

| Machine | Comment installer | Ce que fait l'installation |
|---|---|---|
| **PC / serveur Windows** | **double-clic sur `INSTALLER-SmartGeo.bat`** | installe Java 21 si besoin (winget), vérifie MySQL, crée la base et son utilisateur, génère les secrets, construit et lance le serveur, vérifie qu'il répond, **le fait démarrer tout seul à chaque ouverture de session**, crée un raccourci « SmartGeo » sur le Bureau et ouvre le site |
| | `.\deploy.ps1 -Demo` · `start` · `stop` · `backup` | avec les données de démonstration, démarrage, arrêt, sauvegarde MySQL |
| **Serveur Linux / VPS** | **une seule ligne :** `curl -fsSL https://raw.githubusercontent.com/elabednourelhouda/smartgeo/main/deploy.sh \| sudo bash` | télécharge le projet dans `/opt/smartgeo`, installe Docker si besoin, **génère les secrets au hasard** (`.env`), construit et démarre MySQL + SmartGeo (+ HTTPS si un domaine est donné), vérifie que le site répond, affiche le mot de passe admin ; redémarre tout seul avec le serveur (Docker `restart: unless-stopped`) |
| | `./deploy.sh update` | `git pull` + **sauvegarde automatique** de la base + redémarrage, sans perte de données |
| | `./deploy.sh backup` · `status` · `logs` · `stop` | sauvegarde (14 dernières gardées), état, journaux, arrêt |

La ligne `curl … | sudo bash` suppose que le dépôt GitHub est public ; sinon : `git clone` puis `./deploy.sh install`.


## 2. Déploiement recommandé : Docker Compose (serveur ou VPS)

Prérequis : un serveur Linux (ex. VPS 2 Go de RAM, ~5 €/mois) avec Docker, et un nom de domaine.

```bash
git clone https://github.com/elabednourelhouda/smartgeo.git
cd smartgeo
./deploy.sh install
```
(ou à la main : `cp .env.example .env`, remplir les mots de passe, puis `docker compose --profile https up -d --build`)

C'est tout : MySQL démarre, puis SmartGeo (il attend que la base soit prête), puis Caddy obtient le certificat HTTPS.
Site admin : `https://<DOMAIN>` · compte `admin` / valeur de `ADMIN_PASSWORD`.

| Action | Commande |
|---|---|
| Voir les journaux | `docker compose logs -f app` |
| Mettre à jour | `git pull && docker compose up -d --build` |
| Arrêter | `docker compose down` (les données restent) |
| Sauvegarder la base | `docker compose exec db mysqldump -u root -p smartgeo > sauvegarde.sql` |

Sans nom de domaine (réseau interne) : `docker compose up -d --build` → `http://<IP du serveur>:8080`.

## 3. Déploiement simple sans Docker (PC ou serveur Windows)

1. Installer **Java 21** et **MySQL 8**.
2. Dans MySQL Workbench, exécuter `deploy/mysql-setup.sql` (crée la base `smartgeo` et son utilisateur).
3. Construire : `.\mvnw.cmd package -DskipTests` → `target/smartgeo-0.0.1-SNAPSHOT.jar`
4. Lancer (les variables remplacent les valeurs par défaut) :
   ```powershell
   $env:DB_PASSWORD="..."; $env:JWT_SECRET="..."; $env:ADMIN_PASSWORD="..."; $env:DEMO_DATA="false"
   java -jar target\smartgeo-0.0.1-SNAPSHOT.jar
   ```

## 4. Variables d'environnement

| Variable | Rôle | Défaut (développement) |
|---|---|---|
| `DB_HOST`, `DB_PORT`, `DB_NAME` | Adresse de MySQL | `localhost`, `3306`, `smartgeo` |
| `DB_USER`, `DB_PASSWORD` | Compte MySQL | `smartgeo` / `smartgeo` |
| `JWT_SECRET` | Clé de signature des jetons de l'appli | clé de développement |
| `ADMIN_PASSWORD` | Mot de passe du compte `admin` (1er démarrage) | `admin1234` |
| `DEMO_DATA` | Agents et missions de démonstration | `true` (Docker : `false`) |
| `UPLOAD_DIR` | Dossier des photos / vocaux / pièces jointes | `uploads` |
| `PORT` | Port du serveur | `8080` |

## 5. L'application Android

- APK signée, installée par l'administrateur sur les téléphones des agents (ou publiée sur le Play Store / un MDM d'entreprise).
- À la connexion, **« Adresse du serveur »** = l'adresse HTTPS de la commune (ex. `https://smartgeo.commune.ma`), mémorisée sur le téléphone.
- En production on fixerait cette adresse dans l'APK.

## 6. Pour la démonstration

- Le serveur tourne sur notre PC avec MySQL ; un **tunnel Cloudflare** (`cloudflared tunnel --url http://localhost:8080`) lui donne une adresse publique HTTPS temporaire, ce qui permet de tester l'appli en 4G comme avec un vrai serveur.
- Tests rapides sans MySQL : profil `h2` (IntelliJ → Run configuration → Active profiles : `h2`).

## 7. Évolutions prévues

- Migrations de schéma versionnées (Flyway) à la place de `ddl-auto=update`.
- Serveur TURN pour les appels vidéo entre réseaux différents (4G ↔ bureau).
- Notifications push FCM, supervision (Spring Boot Actuator), sauvegardes automatiques hors site.
