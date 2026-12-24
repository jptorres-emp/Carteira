"""Escreve o versao.json ao lado do APK: o que a app lê em Definições > Atualizações.

Uso: python3 .github/versao.py apk-pub/carteira-1.28.0.apk
"""
import hashlib
import json
import pathlib
import re
import sys

apk = pathlib.Path(sys.argv[1])
raiz = pathlib.Path(__file__).resolve().parent.parent
gradle = (raiz / "app/build.gradle.kts").read_text(encoding="utf-8")
codigo = int(re.search(r"versionCode = (\d+)", gradle).group(1))
nome = re.search(r'versionName = "([^"]+)"', gradle).group(1)

# novidades.txt: a versão numa linha e, por baixo, uma linha "- ..." por novidade; a mais recente em cima.
novidades = []
for linha in (raiz / "novidades.txt").read_text(encoding="utf-8").splitlines():
    linha = linha.strip()
    if re.fullmatch(r"\d+(\.\d+)*", linha):
        novidades.append({"versao": linha, "notas": []})
    elif linha.startswith("- "):
        novidades[-1]["notas"].append(linha[2:])
if not novidades or novidades[0]["versao"] != nome:
    sys.exit(f"O novidades.txt tem de começar pela versão {nome}")
if apk.name != f"carteira-{nome}.apk":
    sys.exit(f"O APK chama-se {apk.name}, mas a versão é {nome}")

dados = {
    "codigo": codigo,
    "versao": nome,
    "ficheiro": apk.name,
    "tamanho": apk.stat().st_size,
    "sha256": hashlib.sha256(apk.read_bytes()).hexdigest(),
    "novidades": novidades[:20],
}
destino = apk.with_name("versao.json")
destino.write_text(json.dumps(dados, ensure_ascii=False, indent=1) + "\n", encoding="utf-8")
print(destino.read_text(encoding="utf-8"))
