"""Dependency-free HTTP integration checks for the demo JAR (Python 3 required)."""
import http.cookiejar
import json
import os
from pathlib import Path
import subprocess
import tempfile
import time
import urllib.error
import urllib.parse
import urllib.request

ROOT = Path(__file__).resolve().parents[1]
PASSWORD = "SecureDemo#2026"

def client():
    return urllib.request.build_opener(urllib.request.HTTPCookieProcessor(http.cookiejar.CookieJar()))

def request(opener, base, path, fields=None, expected=200, headers=None):
    data = urllib.parse.urlencode(fields).encode() if fields is not None else None
    req = urllib.request.Request(base + path, data=data, headers=headers or
        ({"X-SecureBank-Request": "1", "Content-Type": "application/x-www-form-urlencoded"} if data is not None else {}))
    try:
        r = opener.open(req, timeout=12)
    except urllib.error.HTTPError as ex:
        r = ex
    with r:
        body = r.read()
        assert r.status == expected, (path, r.status, expected, body)
        return json.loads(body) if "application/json" in r.headers.get("Content-Type", "") else body

def check(label, condition=True):
    assert condition, label
    print("PASS:", label, flush=True)

def run(base):
    a,b,admin,anon = client(),client(),client(),client()
    config=request(anon,base,"/api/config")
    check("server serves HTML, CSS, JS", b"SecureBank" in request(anon,base,"/") and b"#35577d" in request(anon,base,"/style.css") and b"/api/" in request(anon,base,"/app.js"))
    request(anon,base,"/api/customer",expected=401)
    request(anon,base,"/api/login",{"username":"arjun","password":PASSWORD,"role":"CUSTOMER"},expected=403,headers={"Content-Type":"application/x-www-form-urlencoded"})
    request(anon,base,"/api/login",{"username":"arjun","password":PASSWORD,"role":"CUSTOMER"},expected=403,headers={"Content-Type":"application/x-www-form-urlencoded","X-SecureBank-Request":"1","Origin":"https://external.invalid"})
    check("anonymous access and cross-origin/missing-header POST rejected")
    request(a,base,"/api/login",{"username":"arjun","password":PASSWORD,"role":"CUSTOMER"})
    request(b,base,"/api/login",{"username":"meera","password":PASSWORD,"role":"CUSTOMER"})
    check("customer session cookie and account dashboard",request(a,base,"/api/session")["authenticated"] and request(a,base,"/api/customer")["name"]=="Arjun Mehta")
    request(a,base,"/api/admin",expected=403)
    request(a,base,"/api/admin/unlock",{"username":"meera"},expected=403)
    check("customer cannot access admin endpoints")
    initial=request(a,base,"/api/customer")["account"]["balance"]
    assert initial=="43500.50",initial
    receipt=request(a,base,"/api/deposit",{"amount":"100.25"})
    check("deposit", receipt["balance"]=="43600.75")
    request(a,base,"/api/deposit",{"amount":"-1"},expected=400)
    request(a,base,"/api/withdraw",{"amount":"999999"},expected=400)
    check("invalid and insufficient amounts rejected",request(a,base,"/api/customer")["account"]["balance"]=="43600.75")
    receipt=request(a,base,"/api/withdraw",{"amount":"100.25"})
    check("withdrawal",receipt["balance"]=="43500.50")
    recipient=config["demoAccounts"]["meera"]
    receipt=request(a,base,"/api/transfer",{"recipient":recipient,"amount":"250.50"})
    ad,bd=request(a,base,"/api/customer"),request(b,base,"/api/customer")
    check("atomic transfer updates both accounts",ad["account"]["balance"]=="43250.00" and bd["account"]["balance"]=="14750.50")
    check("transfer ledger references match",ad["transactions"][0]["reference"]==bd["transactions"][0]["reference"]==receipt["reference"])
    request(a,base,"/api/transfer",{"recipient":config["demoAccounts"]["arjun"],"amount":"5"},expected=400)
    request(a,base,"/api/transfer",{"recipient":"SB"+"0"*32,"amount":"5"},expected=400)
    check("self and unknown recipient rejected",request(a,base,"/api/customer")["account"]["balance"]=="43250.00")
    csv=request(a,base,"/api/statement")
    check("authorized statement download",b"transaction_id" in csv and recipient.encode() not in csv)
    request(anon,base,"/api/statement",expected=401)
    request(a,base,"/api/logout",{})
    check("logout invalidates session",not request(a,base,"/api/session")["authenticated"])
    for _ in range(5):
        request(anon,base,"/api/login",{"username":"meera","password":"incorrect","role":"CUSTOMER"},expected=401)
    request(anon,base,"/api/login",{"username":"meera","password":PASSWORD,"role":"CUSTOMER"},expected=401)
    check("five-failure lockout")
    request(admin,base,"/api/login",{"username":"admin","password":PASSWORD,"role":"ADMIN"})
    d=request(admin,base,"/api/admin")
    check("admin sees masked accounts and lockout",all(c["account"]["number"].startswith("SB...") for c in d["customers"]) and any(c["username"]=="meera" and c["locked"] for c in d["customers"]))
    check("audit includes rejection and lockout",any(e["result"]=="LOCKED" for e in d["audit"]) and any(e["result"]=="REJECTED" for e in d["audit"]))
    request(admin,base,"/api/deposit",{"amount":"1"},expected=403)
    request(admin,base,"/api/admin/unlock",{"username":"meera"})
    request(anon,base,"/api/login",{"username":"meera","password":PASSWORD,"role":"CUSTOMER"})
    check("admin unlock restores customer login")
    check("serialized summary download",request(admin,base,"/api/admin/summary").startswith(b"\xac\xed"))
    n=client()
    request(n,base,"/api/register",{"username":"newuser","name":"Test <&> Name","password":"LongTest#Password","confirm":"LongTest#Password","type":"CURRENT"},expected=201)
    request(n,base,"/api/login",{"username":"newuser","password":"LongTest#Password","role":"CUSTOMER"})
    check("registration, zero opening balance and JSON escaping",request(n,base,"/api/customer")["account"]["balance"]=="0.00" and request(n,base,"/api/customer")["name"]=="Test <&> Name")
    print("All HTTP integration checks passed.")

if __name__=="__main__":
    with tempfile.TemporaryDirectory() as data:
        env=dict(os.environ,SB_DATA_DIR=data)
        proc=subprocess.Popen(["java","-jar",str(ROOT/"dist"/"securebank-web.jar"),"--demo","--port=0"],cwd=ROOT,env=env,stdout=subprocess.PIPE,stderr=subprocess.STDOUT,text=True)
        try:
            while True:
                line=proc.stdout.readline()
                if not line: raise RuntimeError("SecureBank failed to start.")
                print(line,end="",flush=True)
                if "Open http://" in line:
                    base=line.split("Open ",1)[1].split(" in your browser",1)[0]
                    break
            run(base)
        finally:
            proc.terminate()
            try: proc.wait(timeout=5)
            except subprocess.TimeoutExpired: proc.kill();proc.wait()
