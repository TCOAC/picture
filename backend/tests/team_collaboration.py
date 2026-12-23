"""Local two-user WebSocket smoke test. Requires requests, Pillow and websocket-client."""

import os
import requests, websocket, io, json, secrets
from PIL import Image

base = os.environ.get("PICTURE_TEST_URL", "http://127.0.0.1:5173").rstrip("/")


def post(s, path, **args):
    r = s.post(base + "/api/" + path, timeout=20, **args).json()
    assert r["code"] == 0, (path, r.get("message"))
    return r["data"]


def user():
    s = requests.Session()
    s.trust_env = False
    u = dict(
        userAccount="collab" + secrets.token_hex(4), userPassword=secrets.token_hex(9)
    )
    post(s, "user/register", json=dict(**u, checkPassword=u["userPassword"]))
    return s, post(s, "user/login", json=u)["id"]


a, owner = user()
b, editor = user()
space = post(a, "space/add", json=dict(spaceType=1, spaceName="Team"))["id"]
post(a, "space/member", json=dict(spaceId=space, userId=editor, spaceRole="editor"))
assert any(str(x["id"]) == str(space) for x in post(b, "spaceUser/list/my", json={}))
buf = io.BytesIO()
Image.new("RGB", (60, 45), "green").save(buf, "PNG")
pic = post(
    a,
    "picture/upload",
    files={"file": ("tiny.png", buf.getvalue(), "image/png")},
    data={"spaceId": space},
)["id"]


def connect(s):
    return websocket.create_connection(
        base.replace("http", "ws", 1) + "/api/ws/picture?pictureId=" + str(pic),
        origin=base,
        timeout=10,
        cookie="; ".join(k + "=" + v for k, v in s.cookies.items()),
    )


def send(w, t, **kw):
    w.send(json.dumps(dict(type=t, **kw)))


def expect(w, t):
    r = json.loads(w.recv())
    assert r["type"] == t, (r, t)
    return r


x = connect(a)
y = connect(b)
try:
    send(x, "lock")
    expect(x, "lock")
    expect(y, "lock")
    send(y, "lock")
    expect(y, "busy")
    send(x, "transform", rotation=270, zoom=1.5, flip=True)
    expect(x, "transform")
    assert expect(y, "transform")["zoom"] == 1.5
    send(x, "release")
    import time

    time.sleep(0.5)
    send(y, "lock")
    expect(x, "lock")
    expect(y, "lock")
    result = post(b, "picture/transform", json={"id": pic, "rotation": 270, "zoom": 2})
    assert int(result["picWidth"]) == 90 and int(result["picHeight"]) == 120
    print(
        "PASS two accounts, membership, lock/busy, transform, release, handover, save 90x120"
    )
finally:
    x.close()
    y.close()
