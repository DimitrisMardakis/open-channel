import json, math, os, shutil, struct, subprocess, sys, time, wave
from pathlib import Path

HERE = Path(__file__).resolve().parent
PROJECT = HERE.parent.parent
PARTS = ["voice", "chain", "casts", "am", "sound", "radio", "load"]
ALONE = ["load"]
TONES = [700, 900, 1100, 1300, 1700]
MINUTES = 5
SKIP = {".git", ".gradle", "build", "run", "run-gametest", "bin", ".eclipse", ".vscode", ".idea", "OBD Vault", "Private notes",
        "itm models", "tools"}


def write_tone(path, hertz, seconds=2, rate=48000):
    with wave.open(str(path), "wb") as out:
        out.setnchannels(1); out.setsampwidth(2); out.setframerate(rate)
        out.writeframes(b"".join(struct.pack("<h", round(7000 * math.sin(2 * math.pi * hertz * i / rate)))
                                 for i in range(seconds * rate)))


def write_speech(path):
    words = "This is Anna, calling on ninety eight point three. One, two, three, four, five. Can you hear me?"
    script = ("Add-Type -AssemblyName System.Speech; $s = New-Object System.Speech.Synthesis.SpeechSynthesizer; "
              "$f = New-Object System.Speech.AudioFormat.SpeechAudioFormatInfo(48000, 'Sixteen', 'Mono'); "
              f"$s.SetOutputToWaveFile('{path}', $f); $s.Speak('{words}'); $s.Dispose()")
    subprocess.run(["powershell", "-NoProfile", "-Command", script], capture_output=True)
    if not path.exists() or path.stat().st_size < 10000:
        write_tone(path, 1000, 4)


def prepare(copy, same):
    target = copy / "src/main/java/dev/openchannel/livetest"
    if same and target.exists():
        shutil.rmtree(target)
        shutil.copytree(HERE / "java", target)
        return
    if (copy / "src").exists():
        shutil.rmtree(copy / "src")
    shutil.copytree(PROJECT, copy, dirs_exist_ok=True, ignore=lambda folder, names: [
        n for n in names if n == "gametest" or Path(folder) == PROJECT and (n in SKIP or n.endswith((".txt", ".md", ".png", ".bat")) and n != "gradlew.bat")])
    shutil.copytree(HERE / "java", target, dirs_exist_ok=True)
    runs = ""
    for part in PARTS:
        sound = "wave" if part == "sound" else "null"
        runs += f"""
        live_{part} {{
            client()
            gameDirectory = project.file('live/{part}')
            programArguments.addAll '--username', 'Ear', '--width', '960', '--height', '540'
            systemProperty 'live.part', '{part}'
            jvmArgument '-Xmx2500M'
            environment 'ALSOFT_DRIVERS', '{sound}'
            environment 'ALSOFT_CONF', project.file('live/{part}/alsoft.ini').absolutePath
        }}"""
    with open(copy / "build.gradle", "a", encoding="utf-8") as out:
        out.write("\nneoForge {\n    runs {" + runs + "\n    }\n}\n")


def furnish(copy, part, speech, tones):
    home = copy / "live" / part
    if home.exists():
        shutil.rmtree(home)
    (home / "config/voicechat").mkdir(parents=True)
    (home / "config/openchannel/stations").mkdir(parents=True)
    for tone in tones:
        shutil.copy(tone, home / "config/openchannel/stations")
    shutil.copy(speech, home / "voice.wav")
    (home / "alsoft.ini").write_text(f"[general]\nfrequency = 48000\nchannels = stereo\nsample-type = int16\n[wave]\nfile = {(home / 'game_sound.wav').as_posix()}\n")
    (home / "config/voicechat/voicechat-client.properties").write_text(
        f"config_version=1\nonboarding_finished=true\nmuted=true\ndisabled=false\nmicrophone_activation_type=PTT\nrun_local_server={'false' if part == 'sound' else 'true'}\nuse_natives=true\n")
    (home / "config/voicechat/voicechat-server.properties").write_text("port=0\n")
    (home / "options.txt").write_text(
        "version:3955\nonboardAccessibility:false\ntutorialStep:none\npauseOnLostFocus:false\nsoundCategory_music:0.0\nsoundCategory_ambient:0.0\n"
        "soundCategory_weather:0.0\nsoundCategory_neutral:0.0\nsoundCategory_player:0.0\nrenderDistance:6\nsimulationDistance:6\nguiScale:2\nmaxFps:30\n"
        "enableVsync:false\nskipMultiplayerWarning:true\njoinedFirstServer:true\nnarrator:0\n")
    (home / "config/fml.toml").write_text("maxThreads = 1\nearlyWindowControl = false\nversionCheck = false\n")
    return home


def play(copy, homes, parts):
    running = {}
    for part in parts:
        log = open(homes[part] / "game.log", "w", encoding="utf-8")
        script = copy / f"build/moddev/runLive_{part}.cmd"
        env = dict(os.environ, ALSOFT_DRIVERS="wave" if part == "sound" else "null", ALSOFT_CONF=str(homes[part] / "alsoft.ini"))
        running[part] = subprocess.Popen(["cmd", "/c", str(script)], cwd=homes[part], stdout=log, stderr=subprocess.STDOUT,
                                         stdin=subprocess.DEVNULL, env=env)
        print("started", part, flush=True)
    stop = time.time() + 60 * MINUTES
    for part, game in running.items():
        try:
            game.wait(max(1, stop - time.time()))
        except subprocess.TimeoutExpired:
            subprocess.run(["taskkill", "/T", "/F", "/PID", str(game.pid)], capture_output=True)
            print("stopped", part, "after", MINUTES, "minutes", flush=True)


def beeps(home):
    marks = home / "results/marks.txt"
    if not marks.exists():
        return []
    import numpy as np
    raw = (home / "results/head.raw").read_bytes()
    at = raw.index(b"fmt ") + 8
    kind, channels, rate, _, align, bits = struct.unpack("<HHIIHH", raw[at:at + 16])
    data = raw.index(b"data") + 8
    out = []
    for number, line in enumerate(marks.read_text(encoding="utf-8").splitlines()):
        name, pitch, start = line.rsplit(";", 2)
        heard = (home / f"results/heard_{number}.raw").read_bytes()[-(int(start) - data) % align:]
        part = np.frombuffer(heard[:len(heard) // align * align], dtype="<f4" if bits == 32 else "<i2").astype(float)
        part = part.reshape(-1, channels).mean(axis=1) / (1 if bits == 32 else 32768)
        size = rate // 100
        level = np.sqrt((part[:len(part) // size * size].reshape(-1, size) ** 2).mean(axis=1))
        loud = level > max(0.002, 0.15 * level.max(initial=0))
        found, quiet = [], 99
        for i, one in enumerate(loud):
            if one and quiet > 20:
                piece = part[i * size:i * size + rate // 5]
                shape = np.abs(np.fft.rfft(piece * np.hanning(len(piece)), 1 << 18))
                found.append(float(shape.argmax() * rate / (1 << 18)))
            quiet = 0 if one else quiet + 1
        shown = f"{len(found)} beep(s) in the game's own sound" + (": " + ", ".join(f"{f:.0f} Hz" for f in found) if found else "")
        want = float(pitch) * 370
        good = not found if want == 0 else bool(found) and all(any(abs(f / (want * k) - 1) < 0.04 for k in (0.5, 1, 2, 3)) for f in found)
        out.append(dict(part="sound", name=name, result="pass" if good else "FAIL",
                        detail=shown + (f", expected about {want:.0f} Hz" if want else ", expected none")))
        with wave.open(str(home / "results" / ("".join(c if c.isalnum() else "_" for c in name) + ".wav")), "wb") as one:
            one.setnchannels(1); one.setsampwidth(2); one.setframerate(rate)
            one.writeframes((np.clip(part, -1, 1) * 32767).astype("<i2").tobytes())
    return out


def main():
    wanted = [a for a in sys.argv[1:] if not a.startswith("--")] or PARTS
    options = dict(a[2:].split("=", 1) for a in sys.argv[1:] if a.startswith("--") and "=" in a)
    copy = Path(options.get("copy", PROJECT.parent / "oc-live-test"))
    out = Path(options.get("out", HERE / "results"))
    began = time.time()
    prepare(copy, "--same" in sys.argv)
    build = subprocess.run(["cmd", "/c", str(copy / "gradlew.bat"), "classes", "createLaunchScripts", "--console=plain"], cwd=copy,
                           stdin=subprocess.DEVNULL, capture_output=True, text=True)
    (copy / "build.log").write_text(build.stdout + build.stderr, encoding="utf-8")
    if build.returncode:
        print("\n".join(l for l in (build.stdout + build.stderr).splitlines() if "error" in l.lower() or "wrong" in l.lower())[:6000])
        print("build failed, see", copy / "build.log")
        return 2
    print(f"built after {time.time() - began:.0f} s", flush=True)
    speech = copy / "voice.wav"
    write_speech(speech)
    tones = [copy / f"tone_{t}.wav" for t in TONES]
    for tone, hertz in zip(tones, TONES):
        write_tone(tone, hertz)
    homes = {part: furnish(copy, part, speech, tones) for part in wanted}
    together = [p for p in wanted if p not in ALONE]
    if together:
        play(copy, homes, together)
    for part in wanted:
        if part in ALONE:
            play(copy, homes, [part])
    results = []
    for part in wanted:
        file = homes[part] / "results/results.json"
        if file.exists():
            results += json.loads(file.read_text(encoding="utf-8"))
        else:
            results.append(dict(part=part, name="the game finished", result="FAIL", detail=f"no results, see {homes[part] / 'game.log'}"))
        if part == "sound":
            results += beeps(homes[part])
    out.mkdir(parents=True, exist_ok=True)
    for part in wanted:
        for file in [*(homes[part] / "results").glob("*.wav"), *(homes[part] / "screenshots").glob("*.png")]:
            shutil.copy(file, out / file.name)
    (out / f"results{'' if wanted == PARTS else '_' + '_'.join(wanted)}.json").write_text(json.dumps(results, indent=1, ensure_ascii=False), encoding="utf-8")
    for one in results:
        print(f"{one['result']:8} {one['part']:6} {one['name']}: {one['detail']}")
    bad = sum(one["result"] == "FAIL" for one in results)
    print(f"{sum(one['result'] == 'pass' for one in results)} passed, {bad} failed, "
          f"{sum(one['result'] == 'measured' for one in results)} measured, {time.time() - began:.0f} s")
    if "--keep" not in sys.argv and "copy" not in options:
        shutil.rmtree(copy, ignore_errors=True)
    return 1 if bad else 0


if __name__ == "__main__":
    sys.stdout.reconfigure(encoding="utf-8")
    sys.exit(main())
