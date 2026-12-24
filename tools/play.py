"""Plays with the toy by touch on a 1080x2400 phone emulator and keeps screenshots.

python tools/play.py <debug apk> <re-signed release apk> <output folder>
What is in the glass is read from what the screen tells a screen reader ("유리: 모래 312, 돌 40, 물 0", or "빈 유리") and from the app's own save.
The script does not know where each grain goes, so it does not expect exact numbers: it checks that pouring adds, sweeping takes away, turning keeps,
and that what the screen says and what is written down agree.
"""
import base64, re, subprocess, sys, time
from pathlib import Path

DEBUG, RELEASE, OUT = sys.argv[1], sys.argv[2], Path(sys.argv[3])
PKG = "com.jeiel85.sareureu.debug"
SANDS = ("산호색 모래", "호박색 모래", "노란 모래", "민트색 모래", "하늘색 모래", "하얀 모래")
OUT.mkdir(parents=True, exist_ok=True)

def adb(*a, raw=False, wait=240):
    # A command the emulator never answers is named at once, instead of holding the whole run until its time is up.
    try: r = subprocess.run(["adb", *a], capture_output=True, check=True, timeout=wait).stdout
    except subprocess.TimeoutExpired: print(f"FAILED adb {' '.join(a)[:90]} gave no answer in {wait} s", flush=True); raise
    return r if raw else r.decode("utf-8", "replace")
def sh(c): return adb("shell", c)
def shot(name): (OUT / f"{name}.png").write_bytes(adb("exec-out", "screencap", "-p", raw=True)); print("shot", name, flush=True)
def save(): return sh(f"run-as {PKG} cat shared_prefs/play.xml 2>/dev/null || true")
def screen(tries=3):
    xml = sh("uiautomator dump /data/local/tmp/u.xml >/dev/null 2>&1; cat /data/local/tmp/u.xml 2>/dev/null; rm -f /data/local/tmp/u.xml")
    # Another app of the emulator that hangs puts its dialog over the toy: it is told to wait, and the screen is read again.
    m = re.search(r'text="Wait"[^>]*bounds="\[(\d+),(\d+)\]\[(\d+),(\d+)\]"', xml)
    if not m or not tries: return xml
    x0, y0, x1, y1 = map(int, m.groups()); sh(f"input tap {(x0 + x1) // 2} {(y0 + y1) // 2}"); time.sleep(1)
    return screen(tries - 1)
def tap(p): sh(f"input tap {int(p[0])} {int(p[1])}"); time.sleep(.6)
def check(ok, what, seconds=8):
    """ok may be a function: it is then asked again for a few seconds. Sand takes a moment to fall and the computer takes its time."""
    if callable(ok):
        end = time.time() + seconds; good = ok()
        while not good and time.time() < end: time.sleep(.5); good = ok()
        ok = good
    print("ok" if ok else "FAILED", what, flush=True)
    if not ok:
        shot("failed"); xml = screen(); (OUT / "failed.xml").write_text(xml, "utf-8")
        print("on the screen:", re.findall(r'(?:text|content-desc)="([^"]+)"', xml)[:40], "| saved:", kept(), flush=True)
        raise SystemExit(what)
def box(words, xml=None):
    """Where the thing on the screen is that says exactly these words, or None."""
    m = re.search(rf'(?:text|content-desc)="{re.escape(words)}"[^>]*bounds="\[(\d+),(\d+)\]\[(\d+),(\d+)\]"', xml or screen())
    return tuple(int(m[k]) for k in (1, 2, 3, 4)) if m else None
def find(words, xml=None):
    b = box(words, xml); return ((b[0] + b[2]) / 2, (b[1] + b[3]) / 2) if b else None
def named(words, xml=None):
    """The middle of the thing that is called exactly this for a screen reader (the buttons under the glass are pictures: they have a name and no written words)."""
    m = re.search(rf'content-desc="{re.escape(words)}"[^>]*bounds="\[(\d+),(\d+)\]\[(\d+),(\d+)\]"', xml or screen())
    return ((int(m[1]) + int(m[3])) / 2, (int(m[2]) + int(m[4])) / 2) if m else None
def written(words, xml=None):
    """The middle of the thing on which exactly these words are written (the answers to a question)."""
    m = re.search(rf'text="{re.escape(words)}"[^>]*bounds="\[(\d+),(\d+)\]\[(\d+),(\d+)\]"', xml or screen())
    return ((int(m[1]) + int(m[3])) / 2, (int(m[2]) + int(m[4])) / 2) if m else None
def said(xml=None): return re.findall(r'(?:text|content-desc)="([^"]+)"', xml or screen())
def chosen(xml=None):
    """The tool in hand, as the screen marks it."""
    # A thing chosen out of several is told to a screen reader as checked, not as selected (that is kept for tabs).
    xml = xml or screen(); return [m[1] for m in re.finditer(r'<node[^>]*content-desc="([^"]+)"[^>]*checked="true"', xml)]
def glass(xml=None):
    """The glass as the screen tells it: how many cells of sand, of stone and of water, and where it is on the screen."""
    xml = xml or screen()
    m = re.search(r'content-desc="(빈 유리|유리: 모래 (\d+), 돌 (\d+), 물 (\d+))"[^>]*bounds="\[(\d+),(\d+)\]\[(\d+),(\d+)\]"', xml)
    if not m: return None
    return {"sand": int(m[2] or 0), "stone": int(m[3] or 0), "water": int(m[4] or 0), "box": tuple(int(m[k]) for k in (5, 6, 7, 8))}
def written_down():
    """The glass as the toy last wrote it down, letter for letter; nothing for a toy never played with (or the release build, whose files cannot be read)."""
    m = re.search(r'name="glass">([^<]*)<', save()); return m[1].replace("&#10;", "") if m and m[1].startswith("1;") else None
def kept():
    """What the toy last wrote down, counted the way the screen counts: cells of sand, stone and water."""
    w = written_down()
    if not w: return None
    runs = base64.b64decode(w[2:]); t = [0] * 16
    for i in range(0, len(runs), 2): t[runs[i + 1] & 15] += runs[i]
    return {"sand": sum(t[1:7]), "stone": t[7], "water": t[8], "cells": sum(t)}
def sound(): return (re.search(r'name="sound" value="(\w+)"', save()) or [0, "true"])[1]
def start(fresh=False):
    """Starts the toy: as it was left, or `fresh` with nothing written down at all. Gives the screen as it came up."""
    sh(f"am force-stop {PKG}")
    if fresh: subprocess.run(["adb", "shell", f"run-as {PKG} sh -c 'rm -f shared_prefs/play.xml'"], check=True)
    sh(f"am start -W -n {PKG}/com.jeiel85.sareureu.ui.MainActivity"); began = time.time(); xml = screen()
    while not glass(xml):
        if time.time() - began > 40: check(False, "the toy came up")
        xml = screen()
    return xml
def at(fx, fy):
    """A point in the glass, by how far across and how far down it is (0..1)."""
    x0, y0, x1, y1 = BOX; return int(x0 + (x1 - x0) * fx), int(y0 + (y1 - y0) * fy)
def rub(a, b, ms=900): sh(f"input swipe {a[0]} {a[1]} {b[0]} {b[1]} {ms}")
def hold(p, ms=900): rub(p, p, ms)
def rests(seconds=25):
    """Waits until everything in the glass has come to rest, and gives what the screen says then.
    Counting cells cannot tell falling from lying still. The toy writes the glass down when it has come to rest: so it is at rest once what is written down
    has stayed the same for a moment and counts the same as the screen. The release build's files cannot be read: there, a few seconds are waited."""
    def same(a, b): return a and b and (a["sand"], a["stone"], a["water"]) == (b["sand"], b["stone"], b["water"])
    if not PKG.endswith(".debug"): time.sleep(8); return glass()
    end = time.time() + seconds; last = written_down()
    while time.time() < end:
        time.sleep(1.5); now = written_down(); g = glass()
        if now and now == last and same(g, kept()): return g
        last = now
    return glass()

adb("install", "-r", DEBUG)
sh("settings put global hide_error_dialogs 1")  # dialogs about other apps of the emulator would cover the toy
sh("cmd overlay enable com.android.internal.systemui.navbar.gestural || true"); time.sleep(3)
def settle(limit=90):
    """For a minute or so after the emulator says it is up it is still busy starting its own apps. The toy is started once the processors are mostly idle."""
    def idle():
        try: a = [int(v) for v in sh("head -1 /proc/stat").split()[1:9]]; time.sleep(2); b = [int(v) for v in sh("head -1 /proc/stat").split()[1:9]]
        except (ValueError, subprocess.CalledProcessError): return None
        d = [y - x for x, y in zip(a, b)]; return d[3] / max(1, sum(d))
    began = time.time(); share = idle()
    while share is not None and share < .6 and time.time() - began < limit: time.sleep(3); share = idle()
    print("how busy the emulator is could not be read" if share is None else f"the emulator was {share:.0%} idle after {time.time() - began:.0f} s", flush=True)


# A new toy: an empty glass, the first jar in hand, and a line that says what to do.
settle(); xml = start(fresh=True); shot("1-empty"); g = glass(xml); words = said(xml); BOX = g["box"]
check(g["sand"] == g["stone"] == g["water"] == 0 and "빈 유리" in words, f"the glass is empty: {g}")
check(BOX[2] - BOX[0] >= 900 and BOX[3] - BOX[1] >= 1200, f"the glass takes most of the screen: {BOX}")
check(all(find(w, xml) for w in SANDS + ("돌", "물", "빗자루", "뒤집기", "비우기", "소리 끄기")), f"every tool and button is there: {words}")
check(chosen(xml) == [SANDS[0]], f"the first jar is in hand: {chosen(xml)}")
check(any("문질러" in w for w in words), "it says what a finger does")

# Sand: a finger held in the glass pours, and the hint goes away. More colours add more.
hold(at(.5, .2), 1200); a = rests(); shot("2-sand")
check(a["sand"] > 60 and a["stone"] == a["water"] == 0, f"a finger held down pours sand: {a}")
check(not any("문질러" in w for w in said()), "the hint is gone once the glass has been touched")
check(lambda: (kept() or {}).get("sand") == a["sand"], f"and it is written down when it has come to rest: {kept()}")
tap(find(SANDS[3])); check(lambda: chosen() == [SANDS[3]], "another jar can be taken in hand")
rub(at(.2, .2), at(.8, .2), 1200); b = rests(); check(b["sand"] > a["sand"] + 60, f"rubbing with it pours more: {a['sand']} -> {b['sand']}")
k = kept(); check(k and k["cells"] == 96 * 144 and k["sand"] == b["sand"], f"the save holds the whole glass and the same sand: {k}")

# Stone stays where it is drawn; water is poured; the broom takes things away.
tap(find("돌")); rub(at(.15, .6), at(.6, .6), 800); c = rests(); shot("3-stone")
check(c["stone"] > 40 and c["sand"] == b["sand"], f"a line of stone is drawn, and the sand is as it was: {c}")
tap(find("물")); hold(at(.4, .4), 1200); d = rests(20); shot("4-water")
check(d["water"] > 40 and d["stone"] == c["stone"] and d["sand"] == c["sand"], f"water is poured: {d}")
tap(find("빗자루")); rub(at(.15, .6), at(.6, .6), 800); e = rests(20); shot("5-swept")
check(e["stone"] < d["stone"] and e["sand"] <= d["sand"] and e["water"] <= d["water"], f"the broom takes away what it is rubbed over: {d} -> {e}")
check(lambda: (lambda k: k and (k["sand"], k["stone"], k["water"]) == (e["sand"], e["stone"], e["water"]))(kept()), f"and the save agrees: {kept()}")

# Turned over: nothing is lost, and nothing is added.
upright = written_down(); tap(find("뒤집기")); time.sleep(1.2); shot("6-turned"); f = rests(30)
check((f["sand"], f["stone"], f["water"]) == (e["sand"], e["stone"], e["water"]), f"turned over, the same things are in it: {e} -> {f}")
check(lambda: written_down() not in (None, upright), "and the glass as it lies now is written down, not the one from before the turn")

# Closed and opened again, the glass is as it was left; the tool in hand is the first again or the one left, but there is one.
xml = start(); g = glass(xml); check((g["sand"], g["stone"], g["water"]) == (f["sand"], f["stone"], f["water"]), f"closed and opened again, it is the same glass: {g}")
check(len(chosen(xml)) == 1 and not any("문질러" in w for w in said(xml)), f"a tool is in hand and there is no hint over a glass with things in it: {chosen(xml)}")

# Emptying asks first.
tap(named("비우기")); check(lambda: "유리를 비울까요?" in said(), "emptying asks first"); shot("7-asking")
tap(find("그만두기")); check(lambda: "유리를 비울까요?" not in said() and glass()["sand"] == f["sand"], "saying no leaves the glass as it is")
tap(named("비우기")); check(lambda: "유리를 비울까요?" in said(), "it asks again"); sh("input keyevent 4"); check(lambda: "유리를 비울까요?" not in said() and glass() is not None and glass()["sand"] == f["sand"], "back says no too, and the toy stays")
tap(named("비우기")); check(lambda: written("비우기") is not None, "the question is up again"); tap(written("비우기"))
check(lambda: (lambda g: g and g["sand"] == g["stone"] == g["water"] == 0)(glass()), "saying yes empties the glass")
check(lambda: (lambda k: k and k["sand"] == k["stone"] == k["water"] == 0)(kept()), f"and that is written down: {kept()}")

# The sound.
tap(find("소리 끄기")); check(lambda: find("소리 켜기") and sound() == "false", "the sound can be turned off, and that is kept")
tap(find("소리 켜기")); check(lambda: find("소리 끄기") and sound() == "true", "and on again")

# Other shapes of screen: on its side, a short window, a narrow one, and large letters. The glass and every tool stay on the screen, and a finger still pours.
def fits(what, width, height):
    global BOX
    xml = start(); g = glass(xml); BOX = g["box"]; x0, y0, x1, y1 = BOX
    check(0 <= x0 < x1 <= width and 0 <= y0 < y1 <= height and x1 - x0 >= 250 and y1 - y0 >= 300, f"{what}: the glass is on the screen: {BOX}")
    for w in SANDS + ("돌", "물", "빗자루", "뒤집기", "비우기", "소리 끄기"):
        b = box(w, xml); check(b and 0 <= b[0] < b[2] <= width and 0 <= b[1] < b[3] <= height and b[2] - b[0] >= 60 and b[3] - b[1] >= 60, f"{what}: {w} is on the screen and large enough to touch: {b}")
    tap(find(SANDS[1], xml)); before = glass()["sand"]; hold(at(.5, .3), 900); after = rests(); check(after["sand"] > before, f"{what}: a finger still pours: {before} -> {after['sand']}")
    shot(what.replace(" ", "-"))
sh("settings put system accelerometer_rotation 0; settings put system user_rotation 1"); time.sleep(2); fits("on its side", 2400, 1080)
sh("settings put system user_rotation 0"); time.sleep(2)
sh("wm size 1080x1300"); time.sleep(2); fits("short window", 1080, 1300)
sh("wm size 720x1600"); time.sleep(2); fits("narrow window", 720, 1600)
sh("wm size reset; settings put system font_scale 1.3"); time.sleep(2); fits("large letters", 1080, 2400)
sh("settings put system font_scale 1.0")

# The release build: the shrunk app starts, pours, and keeps its glass.
adb("uninstall", PKG); adb("install", "-r", RELEASE); PKG = "com.jeiel85.sareureu"
xml = start(); BOX = glass(xml)["box"]; hold(at(.5, .2), 1200); r = rests(); shot("9-release")  # newly installed, it has nothing written down (and its files cannot be reached to make sure)
check(r["sand"] > 60, f"the release build pours: {r}"); sh("input keyevent 3"); time.sleep(2)  # left by the home button, it writes its glass down
xml = start(); check(glass(xml)["sand"] == r["sand"], "and keeps its glass")
log = adb("logcat", "-d", "-t", "3000"); bad = [l for l in log.splitlines() if "FATAL EXCEPTION" in l or ("AndroidRuntime" in l and "sareureu" in l)]
check(not bad, f"nothing crashed: {bad[:3]}")
print("all good", flush=True)
