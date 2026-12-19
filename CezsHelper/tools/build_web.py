import json, pathlib
root = pathlib.Path(__file__).resolve().parent.parent
src = (root/"web/app.src.html").read_text()
core = (root/"web/core.js").read_text()
prog = json.dumps(json.loads((root/"data/progression.json").read_text()), separators=(",",":"))
out = src.replace("/*CORE*/", core).replace("/*PROGRESSION*/", prog)
(root/"web/index.html").write_text(out)
# copy progression into mod resources
dst = root/"mod/src/main/resources/assets/cezshelper/progression.json"
dst.parent.mkdir(parents=True, exist_ok=True)
dst.write_text((root/"data/progression.json").read_text())
print("built", len(out))
