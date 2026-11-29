#!/bin/bash
# Installe le serveur de synchro sur le ThinkCentre (ssh thincentre).
set -e
cd "$(dirname "$0")"
H=${1:-thincentre}
ssh $H 'mkdir -p ~/.local/lib/firefree ~/.config/systemd/user'
scp -q sync_reprendre.py $H:.local/lib/firefree/
scp -q firefree-sync.service $H:.config/systemd/user/
ssh $H 'systemctl --user daemon-reload && systemctl --user enable --now firefree-sync.service && systemctl --user restart firefree-sync.service && systemctl --user is-active firefree-sync.service'
