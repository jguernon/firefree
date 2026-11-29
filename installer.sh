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
  [ "$($A shell settings get secure tts_default_synth | tr -d '\r')" = ca.jg.accueil ] && $A shell settings delete secure tts_default_synth
  $A uninstall ca.jg.accueil
  echo "Retiré : l'accueil d'Amazon revient."; exit 0
fi
[ -f .cache/accueil.apk ] || app/build.sh
$A install -r .cache/accueil.apk
$A shell settings put secure enabled_accessibility_services ca.jg.accueil/.Garde
$A shell settings put secure accessibility_enabled 1
# Netflix n'annonce son titre qu'à un « lecteur d'écran » : sa voix va au moteur muet de FireFree.
# (La voix doit être réglée explicitement ; Netflix redémarre pour s'y brancher, sauf s'il joue.)
$A shell settings put secure tts_default_synth ca.jg.accueil
$A shell settings put secure tts_default_locale ca.jg.accueil:en-US
$A shell dumpsys media_session | grep -A6 'package=com.netflix.ninja' | grep -q 'state=3' || $A shell am force-stop com.netflix.ninja
# ce qui joue (titres Prime Video, etc.) pour « À reprendre »
# (retiré puis remis : après une mise à jour de l'app, le système ne la reconnecte pas toujours)
$A shell cmd notification disallow_listener ca.jg.accueil/ca.jg.accueil.Ecoute >/dev/null 2>&1
$A shell cmd notification allow_listener ca.jg.accueil/ca.jg.accueil.Ecoute >/dev/null 2>&1
L=$($A shell settings get secure enabled_notification_listeners | tr -d '\r')
case "$L" in *ca.jg.accueil.Ecoute*) ;; null|"") $A shell settings put secure enabled_notification_listeners ca.jg.accueil/ca.jg.accueil.Ecoute ;;
  *) $A shell settings put secure enabled_notification_listeners "$L:ca.jg.accueil/ca.jg.accueil.Ecoute" ;; esac
# Fire OS 6 (refuse l'accessibilité) : journal système + fenêtre superposée
if [ "$($A shell getprop ro.build.version.sdk | tr -d '\r')" -lt 26 ]; then
  $A shell pm grant ca.jg.accueil android.permission.READ_LOGS
  $A shell appops set ca.jg.accueil SYSTEM_ALERT_WINDOW allow
  $A shell am start -n ca.jg.accueil/.Accueil >/dev/null; sleep 2
fi
# jamais en veille ; l'accueil garde l'écran allumé, l'écran de veille d'Amazon reste pour les autres apps
$A shell settings put secure sleep_timeout 0
$A shell settings put system screen_off_timeout 2147483647
$A shell input keyevent KEYCODE_HOME
echo "Installé."
