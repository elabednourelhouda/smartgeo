#!/usr/bin/env bash
# =====================================================================
#  SmartGeo — script de déploiement (serveur Linux avec Docker)
#
#  ./deploy.sh install   1re installation : Docker, secrets, MySQL + serveur (+ HTTPS)
#  ./deploy.sh update    mise à jour : récupère le code et redémarre sans perte de données
#  ./deploy.sh backup    sauvegarde de la base MySQL dans backups/ (garde les 14 dernières)
#  ./deploy.sh status    état des conteneurs        ./deploy.sh logs   journaux du serveur
#  ./deploy.sh stop      arrête SmartGeo (les données restent)
# =====================================================================
set -euo pipefail

# Installation en une ligne sur un serveur neuf (le projet est téléchargé automatiquement) :
#   curl -fsSL https://raw.githubusercontent.com/elabednourelhouda/smartgeo/main/deploy.sh | sudo bash
REPO_URL="${REPO_URL:-https://github.com/elabednourelhouda/smartgeo.git}"
INSTALL_DIR="${INSTALL_DIR:-/opt/smartgeo}"
SCRIPT_DIR="$(dirname "${BASH_SOURCE[0]:-$0}")"
if [[ ! -f "$SCRIPT_DIR/docker-compose.yml" ]]; then
  echo "Téléchargement de SmartGeo dans $INSTALL_DIR…"
  command -v git >/dev/null 2>&1 || { apt-get update -qq && apt-get install -y -qq git; }
  if [[ -d "$INSTALL_DIR/.git" ]]; then git -C "$INSTALL_DIR" pull --ff-only; else git clone "$REPO_URL" "$INSTALL_DIR"; fi
  # stdin = the keyboard again (piped from curl, stdin is the script text and the questions would read it)
  if [[ -r /dev/tty ]]; then exec bash "$INSTALL_DIR/deploy.sh" "$@" </dev/tty; else exec bash "$INSTALL_DIR/deploy.sh" "$@"; fi
fi
cd "$SCRIPT_DIR"

ACTION="${1:-install}"
APP_URL="http://localhost:8080"

step() { printf '\n\033[1;34m[%s]\033[0m %s\n' "$1" "$2"; }
ok()   { printf '    \033[32mOK\033[0m  %s\n' "$1"; }
fail() { printf '    \033[31mERREUR\033[0m  %s\n' "$1"; exit 1; }

# Reads one value from .env
env_value() { grep -E "^$1=" .env | tail -n 1 | cut -d= -f2-; }

# docker compose, with the HTTPS profile when a real domain is set in .env
compose() {
  local domain
  domain="$(env_value DOMAIN || true)"
  if [[ -n "$domain" && "$domain" != "localhost" && "$domain" != "smartgeo.example.ma" ]]; then
    docker compose --profile https "$@"
  else
    docker compose "$@"
  fi
}

check_docker() {
  step 1 "Docker"
  if ! command -v docker >/dev/null 2>&1; then
    [[ "$(id -u)" -eq 0 ]] || fail "Docker n'est pas installé : relancez avec sudo pour l'installer automatiquement."
    echo "    Docker absent : installation (script officiel get.docker.com)…"
    curl -fsSL https://get.docker.com | sh
  fi
  docker compose version >/dev/null 2>&1 || fail "Docker Compose introuvable."
  ok "$(docker --version)"
}

create_env() {
  step 2 "Secrets (.env)"
  if [[ -f .env ]]; then
    ok ".env existe déjà : il est conservé."
    return
  fi
  command -v openssl >/dev/null 2>&1 || fail "openssl est nécessaire pour générer les secrets."
  local admin_password
  admin_password="$(openssl rand -hex 8)"
  # </dev/tty : les questions marchent aussi avec "curl ... | bash"
  read -r -p "    Nom de domaine (vide = pas de HTTPS, accès par http://IP:8080) : " domain </dev/tty || domain=""
  read -r -p "    Données de démonstration ? (o/N) : " demo </dev/tty || demo=""
  cat > .env <<ENV
DB_PASSWORD=$(openssl rand -hex 16)
DB_ROOT_PASSWORD=$(openssl rand -hex 16)
JWT_SECRET=$(openssl rand -base64 48 | tr -d '\n')
ADMIN_PASSWORD=${admin_password}
DEMO_DATA=$([[ "${demo,,}" == "o" ]] && echo true || echo false)
DOMAIN=${domain:-localhost}
ENV
  chmod 600 .env
  ok "Secrets générés au hasard (fichier .env, lisible par vous seul)."
  printf '    \033[1mCompte administrateur : admin / %s\033[0m  (notez-le)\n' "$admin_password"
}

start_stack() {
  step 3 "Construction et démarrage (MySQL + SmartGeo)"
  compose up -d --build
  ok "Conteneurs démarrés."
}

wait_ready() {
  step 4 "Vérification"
  for _ in $(seq 1 60); do
    if curl -fs -o /dev/null "$APP_URL/login"; then
      ok "SmartGeo répond sur $APP_URL"
      local domain
      domain="$(env_value DOMAIN || true)"
      if [[ -n "$domain" && "$domain" != "localhost" ]]; then
        ok "Adresse publique : https://$domain (à saisir dans l'appli : « Adresse du serveur »)"
      fi
      return
    fi
    sleep 5
  done
  fail "SmartGeo ne répond pas après 5 min. Voir : ./deploy.sh logs"
}

backup() {
  step 1 "Sauvegarde de la base"
  mkdir -p backups
  local file
  file="backups/smartgeo-$(date +%Y%m%d-%H%M%S).sql.gz"
  docker compose exec -T db sh -c 'mysqldump -u root -p"$MYSQL_ROOT_PASSWORD" --single-transaction smartgeo' | gzip > "$file"
  ok "Sauvegarde : $file"
  ls -1t backups/smartgeo-*.sql.gz | tail -n +15 | xargs -r rm --
  ok "Les 14 dernières sauvegardes sont gardées."
}

case "$ACTION" in
  install) check_docker; create_env; start_stack; wait_ready ;;
  update)
    step 0 "Mise à jour du code"
    git pull --ff-only
    backup
    start_stack
    wait_ready ;;
  backup)  backup ;;
  status)  compose ps ;;
  logs)    docker compose logs -f --tail=200 app ;;
  stop)    compose down; ok "SmartGeo arrêté (données conservées)." ;;
  *)       echo "Usage : ./deploy.sh [install|update|backup|status|logs|stop]"; exit 1 ;;
esac
