import json
import os
import re
import sys
import urllib.parse
import urllib.request

PROJECT = "YaBNbBmD"
README = sys.argv[1]
TOKEN_FILE = os.path.expanduser(os.environ.get("MODRINTH_TOKEN_FILE", "~/.modrinth_token"))
DRY = os.environ.get("DRY_RUN") is not None
UA = "Palmine38/Voltum release script"


def call(method, url, auth, data=None, content_type="application/json"):
    request = urllib.request.Request(url, data=data, method=method, headers={
        "Authorization": auth, "Content-Type": content_type, "User-Agent": UA})
    try:
        with urllib.request.urlopen(request) as response:
            raw = response.read()
            return json.loads(raw) if raw else None
    except urllib.error.HTTPError as e:
        print("FAILED", method, url, e.code, e.read().decode(errors="replace")[:500])
        sys.exit(1)


with open(TOKEN_FILE, encoding="utf-8") as f:
    auth = f.read().strip()
with open(README, encoding="utf-8") as f:
    body = f.read()

base = os.path.dirname(os.path.abspath(README))
images = re.findall(r"!\[([^\]]*)\]\((images/[^)]+)\)", body)
project = call("GET", f"https://api.modrinth.com/v2/project/{PROJECT}", auth)
gallery = {g.get("title"): g for g in project["gallery"]}

for index, (alt, path) in enumerate(images):
    title = os.path.splitext(os.path.basename(path))[0]
    if title in gallery:
        url = gallery[title].get("raw_url") or gallery[title]["url"]
    elif DRY:
        url = f"<upload {path}>"
    else:
        query = urllib.parse.urlencode({"ext": "png", "featured": "true" if index == 0 else "false",
                                        "title": title, "description": alt[:255], "ordering": index})
        with open(os.path.join(base, path), "rb") as f:
            call("POST", f"https://api.modrinth.com/v2/project/{PROJECT}/gallery?{query}", auth, f.read(), "image/png")
        fresh = call("GET", f"https://api.modrinth.com/v2/project/{PROJECT}", auth)
        url = next(g.get("raw_url") or g["url"] for g in fresh["gallery"] if g.get("title") == title)
        print("uploaded", path, url)
    body = body.replace(f"]({path})", f"]({url})")

if DRY:
    print(body)
    sys.exit(0)
call("PATCH", f"https://api.modrinth.com/v2/project/{PROJECT}", auth, json.dumps({"body": body}).encode())
print("body updated", len(body))
