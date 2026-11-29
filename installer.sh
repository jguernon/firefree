#!/bin/bash
# Installe l'accueil épuré sur une Fire TV.   Usage : ./installer.sh 192.168.4.27
# Retirer : ./installer.sh 192.168.4.27 --retirer
set -e
cd "$(dirname "$0")"
[ -n "$1" ] || { echo "Usage : ./installer.sh <IP de la Fire TV> [--retirer]"; exit 1; }
A="adb -s $1:5555"
adb connect "$1:5555" >/dev/null || true
if [ "$2" = --retirer ]; then
  $A shell settings delete secure enabled_accessibility_services
  $A uninstall ca.jg.accueil
  echo "Retiré : l'accueil d'Amazon revient."; exit 0
fi
[ -f .cache/accueil.apk ] || app/build.sh
$A install -r .cache/accueil.apk
$A shell settings put secure enabled_accessibility_services ca.jg.accueil/.Garde
$A shell settings put secure accessibility_enabled 1
# jamais en veille ; l'accueil garde l'écran allumé, l'écran de veille d'Amazon reste pour les autres apps
$A shell settings put secure sleep_timeout 0
$A shell settings put system screen_off_timeout 2147483647
$A shell input keyevent KEYCODE_HOME
echo "Installé."
