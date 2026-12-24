"""Prova no emulador: a 1.28.0 instalada encontra a 1.28.1 no GitHub, descarrega-a e troca-se sozinha, sem perder dados."""
import os, pathlib, re, subprocess, sys, time
import xml.etree.ElementTree as ET

API = os.environ["API"]
FOTOS = pathlib.Path("fotos"); FOTOS.mkdir(exist_ok=True)
PKG = "app.carteira"
registo = []

def adb(*a, binario=False):
    r = subprocess.run(["adb", *a], capture_output=True, timeout=180)
    return r.stdout if binario else r.stdout.decode("utf-8", "replace") + r.stderr.decode("utf-8", "replace")

def sh(c): return adb("shell", c)
def diz(*x):
    s = time.strftime("%H:%M:%S ") + " ".join(str(k) for k in x); print(s, flush=True); registo.append(s)

n_foto = [0]
def foto(nome):
    n_foto[0] += 1
    (FOTOS / f"api{API}-{n_foto[0]:02d}-{nome}.png").write_bytes(adb("exec-out", "screencap", "-p", binario=True))

def nos():
    for _ in range(6):
        sh("rm -f /sdcard/d.xml; uiautomator dump /sdcard/d.xml")
        x = adb("exec-out", "cat", "/sdcard/d.xml")
        if "<hierarchy" in x:
            try: return list(ET.fromstring(x[x.index("<hierarchy"):x.rindex("</hierarchy>") + 12]).iter("node"))
            except ET.ParseError: pass
        time.sleep(1)
    return []

def acha(texto, pacote=None, exato=False):
    for n in nos():
        t = (n.get("text") or "") + "|" + (n.get("content-desc") or "")
        ok = texto.lower() in [p.lower() for p in t.split("|")] if exato else texto.lower() in t.lower()
        if ok and (pacote is None or pacote in (n.get("package") or "")):
            x1, y1, x2, y2 = map(int, re.findall(r"\d+", n.get("bounds")))
            if x2 > x1 and y2 > y1: return (x1 + x2) // 2, (y1 + y2) // 2
    return None

def espera(texto, limite=60, **k):
    fim = time.time() + limite
    while time.time() < fim:
        p = acha(texto, **k)
        if p: return p
        time.sleep(1)
    return None

def toca(p): sh(f"input tap {p[0]} {p[1]}")
def versao():
    m = re.search(r"versionCode=(\d+)", sh(f"dumpsys package {PKG}")); return int(m.group(1)) if m else 0
def procura_a_descer(texto):
    for _ in range(8):
        p = acha(texto)
        if p: return p
        sh("input swipe 500 1500 500 700 300"); time.sleep(1)
    return None
def falha(porque):
    diz("FALHOU:", porque); foto("falhou")
    (FOTOS / f"api{API}-registo.txt").write_text("\n".join(registo) + "\n\n" + adb("logcat", "-d", "-t", "1500"), encoding="utf-8")
    sys.exit(1)

diz("API", API, sh("getprop ro.build.version.release").strip())
sh("input keyevent 82; wm dismiss-keyguard")
diz(adb("install", "-r", "a.apk").strip())
if int(API) >= 33: diz("notificações", sh(f"pm grant {PKG} android.permission.POST_NOTIFICATIONS").strip() or "ok")
# Dados que têm de sobreviver à troca.
prefs = "<?xml version='1.0' encoding='utf-8' standalone='yes' ?><map><string name=\"chave\">marca-de-teste</string><set name=\"favoritos_watchlist\"><string>ALFA</string></set></map>"
subprocess.run(["adb", "shell", f"run-as {PKG} sh -c 'mkdir -p shared_prefs && cat > shared_prefs/carteira.xml'"], input=prefs.encode(), timeout=60)
diz("instalada", versao())
sh(f"am start -W -n {PKG}/.MainActivity"); time.sleep(4); foto("inicio")
p = procura_a_descer("Atualizar agora")
if not p: falha("não encontrou a versão nova")
foto("versao-nova"); toca(p); time.sleep(4); foto("autorizar")
pid = sh(f"pidof {PKG}").strip()
p = espera("Allow from this source", 20)
if not p: falha("não abriu o ecrã para autorizar")
toca(p); time.sleep(3); foto("autorizado")
diz("autorizar fechou a app?", "sim" if sh(f"pidof {PKG}").strip() != pid else "não")
sh("input keyevent 4"); time.sleep(3); foto("de-volta")
fim = time.time() + 150; confirmou = tocou = False
while time.time() < fim and versao() < 38:
    p = None
    for t in ("Update", "Install", "Update anyway", "Install anyway"):
        p = p or acha(t, pacote="packageinstaller", exato=True)
    if p:
        foto("confirmar"); diz("o Android pediu para confirmar"); confirmou = True; toca(p); time.sleep(3); continue
    if not tocou and acha("Atualizar agora"):
        # Só se a app foi fechada ao autorizar e não seguiu sozinha.
        diz("não seguiu sozinha: toca outra vez em Atualizar"); tocou = True; foto("outra-vez"); toca(acha("Atualizar agora")); time.sleep(2)
    time.sleep(1)
if versao() < 38: falha(f"ficou na versão {versao()}")
time.sleep(4); foto("trocada")
diz("trocada para", versao(), "| confirmação:", "sim" if confirmou else "não", "| segundo toque:", "sim" if tocou else "não")
aviso = "Carteira atualizada" in sh("dumpsys notification --noredact")
diz("aviso no telemóvel:", "sim" if aviso else "não")
sh(f"am start -W -n {PKG}/.MainActivity"); time.sleep(3); foto("reaberta")
diz("mensagem ao abrir:", "sim" if acha("App atualizada para a versão 1.28.1") else "não")
if not procura_a_descer("É a mais recente"): falha("não diz que está em dia")
foto("em-dia")
p = sh(f"run-as {PKG} cat shared_prefs/carteira.xml")
diz("dados mantidos:", "sim" if "marca-de-teste" in p and "ALFA" in p else "NÃO")
diz("cache limpa:", "sim" if "carteira-" not in sh(f"run-as {PKG} ls cache/atualizacao 2>/dev/null") else "não")
if "marca-de-teste" not in p: falha("perdeu os dados")
diz("PASSOU")
(FOTOS / f"api{API}-registo.txt").write_text("\n".join(registo), encoding="utf-8")
