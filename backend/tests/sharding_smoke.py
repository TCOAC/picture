"""End-to-end check for a disposable MySQL deployment with APP_SHARD_MIN_LEVEL=0."""
import io
import os
import secrets

import requests
from PIL import Image

base = os.getenv("PICTURE_TEST_URL", "http://127.0.0.1:18080").rstrip("/") + "/api/"


def api(session, path, data=None, files=None, reject=False):
    params = dict(data=data, files=files) if files else dict(json=data)
    r = session.request("GET" if data is None else "POST", base + path, timeout=45, **params)
    r.raise_for_status()
    result = r.json()
    assert (result["code"] != 0) == reject, (path, result["code"], result.get("message", "")[:80])
    return result.get("data")


def account():
    session = requests.Session()
    session.trust_env = False
    user = dict(userAccount="shard" + secrets.token_hex(5), userPassword=secrets.token_hex(12))
    api(session, "user/register", dict(**user, checkPassword=user["userPassword"]))
    api(session, "user/login", user)
    return session


def upload(session, space, color):
    data = io.BytesIO()
    Image.new("RGB", (48, 32), color).save(data, "PNG")
    return api(session, "picture/upload", {"spaceId": space}, {"file": ("sample.png", data.getvalue(), "image/png")})["id"]


def ids(session, space):
    return {str(row["id"]) for row in api(session, "picture/space/list/page/vo",
                                          dict(spaceId=space, current=1, pageSize=10))["records"]}


if __name__ == "__main__":
    a, b = account(), account()
    team = api(a, "space/add", dict(spaceName="Test A", spaceType=1))["id"]
    other = api(b, "space/add", dict(spaceName="Test B", spaceType=1))["id"]
    private = api(a, "space/add", dict(spaceName="Private", spaceType=0))["id"]
    print("spaces", team, other, private)
    first = upload(a, team, "red")
    second = upload(a, team, "blue")
    third = upload(b, other, "green")
    fourth = upload(a, private, "yellow")
    print("pictures", first, second, third, fourth)
    assert ids(a, team) == {str(first), str(second)}
    assert ids(b, other) == {str(third)}
    assert ids(a, private) == {str(fourth)}
    api(b, "picture/get/vo?id=" + str(first), reject=True)
    detail = "picture/get/vo?id=" + str(first)
    before = api(a, detail)["name"]
    api(a, "picture/batch/edit", dict(ids=[first, fourth], spaceId=team, nameRule="rollback"), reject=True)
    assert api(a, detail)["name"] == before
    api(a, "picture/batch/edit", dict(ids=[first, second], spaceId=team, nameRule="img{序号}", tags=["test"]))
    assert api(a, detail)["name"] == "img1"
    code = api(a, "picture/share", dict(id=first))
    assert str(api(b, "picture/share/get?code=" + code)["id"]) == str(first)
    api(a, "picture/share/revoke", dict(id=first))
    api(b, "picture/share/get?code=" + code, reject=True)
    for kind in ["usage", "category", "size", "tag", "user"]:
        api(a, "space/analyze/" + kind, dict(spaceId=team, timeDimension="day"))
    page = api(a, "picture/space/list/page/vo", dict(spaceId=team, current=2, pageSize=1))
    assert int(page["total"]) == 2 and len(page["records"]) == 1
    api(a, "picture/delete", dict(id=second))
    assert ids(a, team) == {str(first)}
    print("PASS isolation, rollback, editing, sharing, analytics, pagination, deletion")
