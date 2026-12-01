#!/usr/bin/env python3
"""Build deterministic Spanish prompts, using eSpeak NG only at build time."""
from pathlib import Path
import subprocess
import wave
root = Path("app/src/main/assets/rush_voice")
root.mkdir(parents=True, exist_ok=True)
actions = {
    "left": "gira a la izquierda",
    "right": "gira a la derecha",
    "keep_left": "mantente a la izquierda",
    "keep_right": "mantente a la derecha",
    "straight": "continúa recto",
    "roundabout": "entra en la rotonda",
    "uturn": "realiza un cambio de sentido donde esté permitido",
    "approach": "llegarás a tu destino",
    "follow": "sigue la ruta indicada en el mapa",
}
timings = {"soon":"Pronto", "d100":"En aproximadamente cien metros",
           "d200":"En aproximadamente doscientos metros",
           "d300":"En aproximadamente trescientos metros",
           "d400":"En aproximadamente cuatrocientos metros",
           "d500":"En aproximadamente quinientos metros"}
phrases = {"test":"Prueba de voz de Rush Launcher. En doscientos metros, gira a la derecha.",
           "start":"Ruta calculada. Comienza la navegación.",
           "arrived":"Llegaste a tu destino."}
for timing, prefix in timings.items():
    for action, words in actions.items():
        phrases[timing+"_"+action] = prefix+", "+words+"."
for key, text in phrases.items():
    target=root/("rushvoice_"+key+".wav")
    subprocess.run(["espeak-ng","-v","es-419","-s","155","-p","47","-a","150","-w",str(target),text],check=True)
    with wave.open(str(target)) as wav:
        assert wav.getnframes()>1000
print("Generated",len(phrases),"Spanish voice prompts")
