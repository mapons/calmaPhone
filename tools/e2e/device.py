"""ADB + UI Automator helpers for black-box tests on an emulator or a phone.

Screens are read with `uiautomator dump` and matched by the app's string resources, never by
coordinates or literal text: a test names `home_tile_phone`, and the text it looks for is resolved
from app/src/main/res/values-<lang>/strings.xml for the device's language. Compose exposes its
semantics to accessibility, so every Text and contentDescription shows up in the dump.

Only the Python standard library is used.
"""
import re
import subprocess
import time
import xml.etree.ElementTree as ET
from dataclasses import dataclass
from pathlib import Path

REPO = Path(__file__).resolve().parents[2]
RES = REPO / "app" / "src" / "main" / "res"
PACKAGE = "org.calmaphone.app"

# Placeholders in Android format strings: %s, %d, %1$s, %2$d ...
_FORMAT_ARG = re.compile(r"%(\d+\$)?[sd]")


class Strings:
    """String resources of one language, with the English base as fallback."""

    def __init__(self, lang: str):
        self.lang = lang
        self._values = {}
        self._load(RES / "values" / "strings.xml")
        if lang and lang != "en":
            self._load(RES / f"values-{lang}" / "strings.xml")

    def _load(self, path: Path):
        if not path.exists():
            return
        for node in ET.parse(path).getroot().iter("string"):
            self._values[node.get("name")] = _unescape("".join(node.itertext()))

    def __getitem__(self, name: str) -> str:
        return self._values[name]

    def pattern(self, name: str, prefix: bool = False) -> re.Pattern:
        """Case-insensitive full-match regex; format placeholders match any text.

        prefix=True also accepts text after the string, for labels the code extends
        ("EN LLAMADA (00:04)").
        """
        parts = _FORMAT_ARG.split(self[name])
        literal = [re.escape(_norm(p)) for i, p in enumerate(parts) if i % 2 == 0 and p is not None]
        return re.compile("(?is)" + ".*?".join(literal) + (".*" if prefix else ""))


def _unescape(raw: str) -> str:
    raw = raw.strip()
    if len(raw) >= 2 and raw[0] == raw[-1] == '"':
        raw = raw[1:-1]
    return raw.replace("\\n", "\n").replace("\\'", "'").replace('\\"', '"').replace("\\@", "@")


def _norm(text: str) -> str:
    return " ".join(text.split())


@dataclass
class Node:
    text: str
    desc: str
    rid: str
    package: str
    clickable: bool
    checked: bool
    bounds: tuple

    @property
    def center(self):
        x1, y1, x2, y2 = self.bounds
        return (x1 + x2) // 2, (y1 + y2) // 2


class Device:
    def __init__(self, serial: str | None = None, lang: str | None = None):
        self.serial = serial
        self.lang = lang or self.locale().split("-")[0]
        self.s = Strings(self.lang)

    # --- adb ---------------------------------------------------------------------------------

    def adb(self, *args, check=False, binary=False, timeout=60):
        cmd = ["adb"] + (["-s", self.serial] if self.serial else []) + [str(a) for a in args]
        r = subprocess.run(cmd, capture_output=True, timeout=timeout)
        if check and r.returncode != 0:
            raise RuntimeError(f"{' '.join(cmd)} failed: {r.stderr.decode(errors='replace').strip()}")
        return r.stdout if binary else r.stdout.decode(errors="replace")

    def shell(self, *args, **kw):
        return self.adb("shell", *args, **kw)

    @property
    def is_emulator(self) -> bool:
        """An Android emulator, not a real phone with someone's data on it."""
        props = {name: self.shell("getprop", name).strip()
                 for name in ("ro.boot.qemu", "ro.kernel.qemu", "ro.hardware")}
        return "1" in (props["ro.boot.qemu"], props["ro.kernel.qemu"]) or \
            props["ro.hardware"] in ("ranchu", "goldfish")

    def locale(self) -> str:
        # A language picked in Settings lands in system_locales; the props hold the image default.
        value = self.shell("settings", "get", "system", "system_locales").strip().split(",")[0]
        if value and value != "null":
            return value
        for prop in ("persist.sys.locale", "ro.product.locale"):
            value = self.shell("getprop", prop).strip()
            if value:
                return value
        return "en"

    def key(self, code: str):
        self.shell("input", "keyevent", code)

    def focus(self) -> str:
        """Component of the focused window, e.g. org.calmaphone.app/org.calmaphone.app.MainActivity."""
        out = self.shell("dumpsys", "window")
        m = re.search(r"mCurrentFocus=Window\{\S+ \S+ ([^}]+)\}", out)
        return m.group(1) if m else ""

    def role_holders(self, role: str) -> str:
        return self.shell("cmd", "role", "get-role-holders", role).strip()

    def screenshot(self, path: Path):
        path.parent.mkdir(parents=True, exist_ok=True)
        data = self.adb("exec-out", "screencap", "-p", binary=True)
        if not data.startswith(b"\x89PNG"):
            # Several displays (foldable/resizable AVDs): screencap prints a warning instead of an
            # image and needs a display id; the first one listed is the built-in screen.
            ids = re.findall(r"Display (\d+)", self.shell("dumpsys", "SurfaceFlinger", "--display-id"))
            if ids:
                data = self.adb("exec-out", "screencap", "-d", ids[0], "-p", binary=True)
        path.write_bytes(data)

    # --- screen ------------------------------------------------------------------------------

    def dump(self) -> list[Node]:
        for _ in range(4):
            xml = self.adb("exec-out", "uiautomator", "dump", "/dev/tty")
            start, end = xml.find("<?xml"), xml.rfind(">")
            if start >= 0 and end > start:
                try:
                    root = ET.fromstring(xml[start:end + 1])
                    break
                except ET.ParseError:
                    pass
            time.sleep(0.5)  # "could not get idle state" while an animation runs
        else:
            raise RuntimeError("uiautomator dump failed")
        nodes = []
        for n in root.iter("node"):
            b = tuple(int(v) for v in re.findall(r"\d+", n.get("bounds", "[0,0][0,0]")))
            nodes.append(Node(
                text=_norm(n.get("text", "")),
                desc=_norm(n.get("content-desc", "")),
                rid=n.get("resource-id", ""),
                package=n.get("package", ""),
                clickable=n.get("clickable") == "true",
                checked=n.get("checked") == "true",
                bounds=b,
            ))
        return nodes

    def find(self, res=None, *, text=None, rid=None, prefix=False, nodes=None) -> Node | None:
        """First node matching a string resource name, a literal text, or a resource-id suffix.

        prefix=True matches the start of the node text instead of all of it.
        """
        pattern = self.s.pattern(res, prefix) if res else None
        for n in nodes if nodes is not None else self.dump():
            if rid and n.rid.endswith(rid):
                return n
            for value in (n.text, n.desc):
                if not value:
                    continue
                if pattern and pattern.fullmatch(value):
                    return n
                if text is not None and (value.lower().startswith(text.lower()) if prefix
                                         else value.lower() == text.lower()):
                    return n
        return None

    def visible(self, res=None, **kw) -> bool:
        return self.find(res, **kw) is not None

    def wait(self, res=None, timeout=8.0, **kw) -> Node | None:
        deadline = time.time() + timeout
        while True:
            node = self.find(res, **kw)
            if node or time.time() > deadline:
                return node
            time.sleep(0.4)

    def wait_gone(self, res=None, timeout=8.0, **kw) -> bool:
        deadline = time.time() + timeout
        while time.time() < deadline:
            if not self.find(res, **kw):
                return True
            time.sleep(0.4)
        return False

    def tap(self, target=None, *, timeout=8.0, settle=0.8, **kw) -> Node:
        node = target if isinstance(target, Node) else self.wait(target, timeout=timeout, **kw)
        if node is None:
            raise AssertionError(f"not on screen: {target or kw}")
        self.shell("input", "tap", *node.center)
        time.sleep(settle)
        return node

    def hold(self, x: int, y: int, millis: int):
        """Press and hold without movement; `input swipe` adds MOVE events that cancel holds."""
        self.shell(f"input motionevent DOWN {x} {y}; sleep {millis / 1000:.1f}; input motionevent UP {x} {y}")

    def swipe_up(self, fraction=0.5):
        w, h = self.size()
        self.shell("input", "swipe", w // 2, int(h * 0.75), w // 2, int(h * (0.75 - fraction)), 400)
        time.sleep(0.6)

    def swipe_down(self, fraction=0.5):
        w, h = self.size()
        self.shell("input", "swipe", w // 2, int(h * 0.25), w // 2, int(h * (0.25 + fraction)), 400)
        time.sleep(0.6)

    def scroll_to(self, res=None, max_swipes=8, **kw) -> Node:
        """Scrolls down until the target is on screen (also checks before the first swipe)."""
        for _ in range(max_swipes + 1):
            node = self.find(res, **kw)
            if node:
                return node
            self.swipe_up()
        raise AssertionError(f"not found after scrolling: {res or kw}")

    def size(self):
        if not hasattr(self, "_size"):
            m = re.search(r"(\d+)x(\d+)", self.shell("wm", "size").splitlines()[-1])
            self._size = (int(m.group(1)), int(m.group(2)))
        return self._size

    # --- system dialogs ------------------------------------------------------------------------

    def allow_permission_dialogs(self, limit=12) -> list[str]:
        """Accepts consecutive runtime-permission dialogs ("allow all" for photos)."""
        accepted = []
        for _ in range(limit):
            nodes = self.dump()
            button = (self.find(rid="permission_allow_button", nodes=nodes)
                      or self.find(rid="permission_allow_all_button", nodes=nodes)
                      or self.find(rid="permission_allow_foreground_only_button", nodes=nodes))
            if not button:
                return accepted
            message = self.find(rid="permission_message", nodes=nodes)
            accepted.append(message.text if message else "?")
            self.tap(button, settle=1.2)
        return accepted

    def accept_role_dialog(self, app_label: str) -> bool:
        """RoleManager chooser: pick the app row, then the positive button."""
        row = self.wait(text=app_label, timeout=6)
        if not row or "permissioncontroller" not in row.package:
            return False
        self.tap(row)
        self.tap(rid="android:id/button1")
        return True

    # --- app state ---------------------------------------------------------------------------

    def granted_permissions(self, package=PACKAGE) -> set[str]:
        out = self.shell("dumpsys", "package", package)
        return set(re.findall(r"(android\.permission\.\w+): granted=true", out))

    def crash_log(self, package=PACKAGE) -> str:
        """Crash buffer entries for the package (empty when it never crashed)."""
        out = self.adb("logcat", "-d", "-b", "crash")
        blocks = re.split(r"\n(?=\S+ \S+ +\d+ +\d+ E AndroidRuntime: FATAL EXCEPTION)", out)
        return "\n".join(b for b in blocks if f"Process: {package}" in b)

    def media_count(self) -> int:
        out = self.shell("content", "query", "--uri", "content://media/external/images/media",
                         "--projection", "_id")
        return len(re.findall(r"^Row:", out, re.M))
