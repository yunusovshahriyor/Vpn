"""install-backend.sh copies an explicit file list: every module of the app must be in it."""
import pathlib
import re

ROOT = pathlib.Path(__file__).resolve().parents[2]


def test_update_ships_every_module():
    script = (ROOT / "server" / "install-backend.sh").read_text()
    files = set(re.search(r'^FILES="([^"]+)"', script, re.M).group(1).split())
    modules = {f"app/{p.name}" for p in (ROOT / "backend" / "app").glob("*.py")}
    assert modules - files == set(), "add these to FILES in server/install-backend.sh"
