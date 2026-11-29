#!/usr/bin/env python3
"""Synchro « À reprendre » entre les Fire TV de la maison (même compte Amazon).

Une télé qui lit la rangée d'Amazon envoie sa liste (POST /reprendre) ; les autres la récupèrent (GET /reprendre).
La liste la plus récente l'emporte. Réseau local seulement. Bibliothèque standard.
"""
import json
import os
import threading
import time
from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer
from pathlib import Path

PORT = int(os.environ.get("PORT", "8791"))
FICHIER = Path.home() / ".local/share/firefree/reprendre.json"
verrou = threading.Lock()


def lire():
    try:
        return json.loads(FICHIER.read_text())
    except Exception:
        return {"t": 0, "titres": []}


class Gestion(BaseHTTPRequestHandler):
    def log_message(self, *a):
        pass

    def repondre(self, code, obj):
        b = json.dumps(obj, ensure_ascii=False).encode()
        self.send_response(code)
        self.send_header("Content-Type", "application/json; charset=utf-8")
        self.send_header("Content-Length", str(len(b)))
        self.end_headers()
        self.wfile.write(b)

    def do_GET(self):
        if self.path != "/reprendre":
            return self.repondre(404, {})
        with verrou:
            self.repondre(200, lire())

    def do_POST(self):
        if self.path != "/reprendre":
            return self.repondre(404, {})
        try:
            n = min(int(self.headers.get("Content-Length", "0")), 65536)
            d = json.loads(self.rfile.read(n))
            titres = [str(x)[:200] for x in d.get("titres", [])][:30]
            t = int(d.get("t", 0))
        except Exception:
            return self.repondre(400, {})
        if not titres or t > time.time() * 1000 + 600_000:
            return self.repondre(400, {})
        with verrou:
            cur = lire()
            if t > cur.get("t", 0):
                cur = {"t": t, "titres": titres, "de": self.client_address[0]}
                FICHIER.parent.mkdir(parents=True, exist_ok=True)
                tmp = FICHIER.with_suffix(".tmp")
                tmp.write_text(json.dumps(cur, ensure_ascii=False))
                tmp.replace(FICHIER)
            self.repondre(200, cur)


if __name__ == "__main__":
    ThreadingHTTPServer(("0.0.0.0", PORT), Gestion).serve_forever()
