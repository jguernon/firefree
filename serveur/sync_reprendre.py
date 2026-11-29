#!/usr/bin/env python3
"""Synchro « À reprendre » entre les Fire TV de la maison (même compte Amazon).

Une télé qui lit la rangée d'Amazon envoie sa liste (POST /reprendre) ; les autres la récupèrent (GET /reprendre).
La liste la plus récente l'emporte. Réseau local seulement. Bibliothèque standard.
"""
import html
import json
import os
import re
import threading
import urllib.request
import time
from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer
from pathlib import Path

PORT = int(os.environ.get("PORT", "8791"))
FICHIER = Path.home() / ".local/share/firefree/reprendre.json"
verrou = threading.Lock()


def lire():
    try:
        d = json.loads(FICHIER.read_text())
    except Exception:
        d = {"t": 0, "titres": []}
    d.setdefault("vus", [])
    return d


def ecrire(d):
    FICHIER.parent.mkdir(parents=True, exist_ok=True)
    tmp = FICHIER.with_suffix(".tmp")
    tmp.write_text(json.dumps(d, ensure_ascii=False))
    tmp.replace(FICHIER)


NOMS = {}   # gti -> titre (cache)

# app Fire TV -> la même app sur Google Play (pour sa vraie icône Android)
MOBILE = {
    "com.netflix.ninja": "com.netflix.mediaclient",
    "com.amazon.firebat": "com.amazon.avod.thirdpartyclient",
    "com.disney.disneyplus": "com.disney.disneyplus",
    "com.amazon.firetv.youtube": "com.google.android.youtube",
    "com.tubitv.ott": "com.tubitv",
    "org.jellyfin.androidtv": "org.jellyfin.mobile",
    "com.redbull.rbtv": "com.nousguide.android.rbtv",
}
ICONES = FICHIER.parent / "icones"
UA = "Mozilla/5.0 (X11; Linux x86_64) AppleWebKit/537.36 Chrome/130 Safari/537.36"


def icone(pkg):
    """La vraie icône Google Play de l'app (PNG carré 192 px), gardée sur le disque. None si introuvable."""
    if not re.fullmatch(r"[A-Za-z0-9_.]{3,120}", pkg):
        return None
    f = ICONES / (pkg + ".png")
    if f.exists():
        return f.read_bytes() or None
    data = b""
    try:
        page = urllib.request.urlopen(urllib.request.Request(
            "https://play.google.com/store/apps/details?hl=en&id=" + MOBILE.get(pkg, pkg),
            headers={"User-Agent": UA}), timeout=20).read(3_000_000).decode("utf-8", "replace")
        m = re.search(r'<meta property="og:image" content="(https://play-lh\.googleusercontent\.com/[^"=]+)', page)
        if m:
            data = urllib.request.urlopen(urllib.request.Request(m.group(1) + "=s192",
                                                                 headers={"User-Agent": UA}), timeout=20).read(2_000_000)
    except Exception:
        return None   # réseau : on réessaiera
    ICONES.mkdir(parents=True, exist_ok=True)
    f.write_bytes(data)   # vide = pas sur Google Play (on ne redemande pas)
    return data or None


def titre_prime(gti):
    """Le titre d'un identifiant Prime Video (amzn1.dv.gti...), lu sur sa page publique."""
    if gti in NOMS:
        return NOMS[gti]
    try:
        r = urllib.request.Request("https://www.primevideo.com/detail/" + gti, headers={
            "User-Agent": "Mozilla/5.0 (X11; Linux x86_64) AppleWebKit/537.36 Chrome/130 Safari/537.36",
            "Accept-Language": "fr-CA,fr;q=0.9,en;q=0.8"})
        page = urllib.request.urlopen(r, timeout=15).read(400_000).decode("utf-8", "replace")
        m = re.search(r"<title>([^<]*)</title>", page)
        t = html.unescape(m.group(1)).strip() if m else ""
        t = re.sub(r"^Prime Video\s*:\s*", "", t)
        t = re.sub(r"\s*[-–]\s*(Saison|Season|Staffel|Temporada)\s*\d+\s*$", "", t)
        if t and t.lower() != "prime video":
            NOMS[gti] = t
            return t
    except Exception:
        pass
    return ""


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
        m = re.fullmatch(r"/icone/([A-Za-z0-9_.]+)\.png", self.path)
        if m:
            data = icone(m.group(1))
            if not data:
                return self.repondre(404, {})
            self.send_response(200)
            self.send_header("Content-Type", "image/png")
            self.send_header("Content-Length", str(len(data)))
            self.end_headers()
            self.wfile.write(data)
            return
        if self.path != "/reprendre":
            return self.repondre(404, {})
        with verrou:
            self.repondre(200, lire())

    def do_POST(self):
        if self.path == "/vu":
            return self.vu()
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
                cur.update({"t": t, "titres": titres, "de": self.client_address[0]})
                ecrire(cur)
            self.repondre(200, cur)

    def vu(self):
        """Une télé dit ce qui joue : {gti?, titre?, app}. Le plus récent passe en tête de « vus »."""
        try:
            n = min(int(self.headers.get("Content-Length", "0")), 8192)
            d = json.loads(self.rfile.read(n))
            gti = str(d.get("gti", ""))[:80]
            titre = str(d.get("titre", ""))[:200].strip()
            app = str(d.get("app", ""))[:80]
        except Exception:
            return self.repondre(400, {})
        if gti and not re.fullmatch(r"amzn1\.dv\.gti\.[0-9a-f-]{36}", gti):
            return self.repondre(400, {})
        if gti and not titre:
            titre = titre_prime(gti)
        if not titre:
            return self.repondre(200, lire())
        with verrou:
            cur = lire()
            cle = gti or titre.lower()
            vus = [v for v in cur["vus"] if (v.get("gti") or v.get("titre", "").lower()) != cle]
            vus.insert(0, {"titre": titre, "gti": gti, "app": app, "t": int(time.time() * 1000)})
            cur["vus"] = vus[:20]
            ecrire(cur)
            self.repondre(200, cur)


if __name__ == "__main__":
    ThreadingHTTPServer(("0.0.0.0", PORT), Gestion).serve_forever()
