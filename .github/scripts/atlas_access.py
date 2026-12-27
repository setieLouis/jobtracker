"""Grant the current GitHub runner temporary access to MongoDB Atlas."""
import base64
import datetime as dt
import ipaddress
import json
import os
import re
import sys
import time
from urllib.request import Request, urlopen
from urllib.error import HTTPError

HOST = "https://cloud.mongodb.com"


def request(url, method="GET", headers=None, data=None):
    req = Request(url, method=method, headers=headers or {}, data=data)
    with urlopen(req, timeout=15) as response:
        raw = response.read()
        return json.loads(raw) if raw else {}


def required(key):
    value = os.getenv(key)
    if not value:
        raise SystemExit(f"Configura {key} nell'environment mongo")
    return value


def atlas_client():
    project = required("ATLAS_PROJECT_ID")
    if not re.fullmatch(r"[a-fA-F0-9]{24}", project):
        raise SystemExit("ATLAS_PROJECT_ID non valido")
    credentials = required("ATLAS_CLIENT_ID") + ":" + required("ATLAS_CLIENT_SECRET")
    auth = "Basic " + base64.b64encode(credentials.encode()).decode()
    token = request(HOST + "/api/oauth/token", "POST", {
        "Authorization": auth, "Content-Type": "application/x-www-form-urlencoded"
    }, b"grant_type=client_credentials")["access_token"]
    print(f"::add-mask::{token}", flush=True)

    def call(path="", method="GET", body=None):
        headers = {"Authorization": "Bearer " + token,
                   "Accept": "application/vnd.atlas.2023-01-01+json",
                   "Content-Type": "application/json"}
        return request(f"{HOST}/api/atlas/v2/groups/{project}/accessList" + path,
                       method, headers, json.dumps(body).encode() if body else None)
    return call


def existing_entry(api, ip):
    page = 1
    while True:
        response = api(f"?itemsPerPage=100&pageNum={page}")
        for item in response["results"]:
            block = item.get("cidrBlock") or item.get("ipAddress")
            if block and ip in ipaddress.ip_network(block, strict=False):
                return block
        if page * 100 >= response["totalCount"]:
            return None
        page += 1


def allow(api, ip, owner):
    from urllib.parse import quote
    block = existing_entry(api, ip)
    if block:
        print("Accesso già presente, nessuna modifica.")
    else:
        expiry = dt.datetime.now(dt.timezone.utc) + dt.timedelta(minutes=30)
        api("", "POST", [{"ipAddress": str(ip), "comment": owner,
                          "deleteAfterDate": expiry.strftime("%Y-%m-%dT%H:%M:%SZ")}])
        with open(required("GITHUB_OUTPUT"), "a") as out:
            print(f"created_ip={ip}", file=out)
    path = "/" + quote(block or str(ip), safe="") + "/status"
    for _ in range(24):
        try:
            result = api(path)
        except HTTPError as error:
            if error.code != 404:
                raise
            result = {}
        status = result.get("STATUS", result.get("status"))
        if status == "ACTIVE":
            print("Accesso Atlas attivo.")
            return
        if status == "FAILED":
            break
        time.sleep(5)
    raise SystemExit("Atlas non ha confermato l'attivazione dell'accesso")


def cleanup(api, ip, owner):
    path = "/" + str(ip)
    try:
        entry = api(path)
        if entry.get("comment") != owner or not entry.get("deleteAfterDate"):
            print("Regola diversa da quella del run, nessuna rimozione.")
            return
        api(path, "DELETE")
        print("Regola temporanea rimossa.")
    except HTTPError as error:
        if error.code != 404:
            raise


if __name__ == "__main__":
    owner = "JobTracker-" + required("GITHUB_RUN_ID") + "-" + required("GITHUB_RUN_ATTEMPT")
    try:
        if sys.argv[1] == "allow":
            ip = ipaddress.IPv4Address(request("https://api.ipify.org?format=json")["ip"])
            if not ip.is_global:
                raise SystemExit("IPv4 pubblico non valido")
            print(f"IPv4 del runner: {ip}", flush=True)
            allow(atlas_client(), ip, owner)
        elif sys.argv[1] == "cleanup":
            cleanup(atlas_client(), ipaddress.IPv4Address(required("CREATED_IP")), owner)
        else:
            raise SystemExit("Comando non valido")
    except HTTPError as error:
        raise SystemExit(f"HTTP {error.code} su {error.url.split('?')[0]}") from None
