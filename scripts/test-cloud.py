"""Test the public-demo Java server behind a simulated TLS-terminating proxy.
No real hosting account, HTTPS certificate, or external network is required.
"""
import http.client
import http.cookies
import json
import os
from pathlib import Path
import subprocess
import urllib.parse

ROOT=Path(__file__).resolve().parents[1]
ORIGIN="https://securebank-test.onrender.com"
HOST="securebank-test.onrender.com"
PASSWORD="SecureDemo#2026"

class Browser:
    """Cookie handling for a trusted local HTTP test of an HTTPS origin behind a proxy."""
    def __init__(self,port):
        self.port=port
        self.cookies={}
    def call(self,path,fields=None,expected=200,extra=None):
        headers={"Host":HOST,"X-SecureBank-Request":"1","Sec-Fetch-Site":"same-origin"}
        if self.cookies: headers["Cookie"]="; ".join(f"{k}={v}" for k,v in self.cookies.items())
        body=None
        if fields is not None:
            body=urllib.parse.urlencode(fields)
            headers.update({"Origin":ORIGIN,"Content-Type":"application/x-www-form-urlencoded"})
        if extra: headers.update(extra)
        conn=http.client.HTTPConnection("127.0.0.1",self.port,timeout=15)
        try:
            conn.request("POST" if fields is not None else "GET",path,body,headers)
            response=conn.getresponse();data=response.read()
            assert response.status==expected,(path,response.status,expected,data)
            received=response.getheaders()
            for k,v in received:
                if k.lower()=="set-cookie":
                    cookie=http.cookies.SimpleCookie();cookie.load(v)
                    for key,morsel in cookie.items():
                        assert key.startswith("__Host-") and morsel["secure"] and morsel["httponly"] and morsel["path"]=="/" and not morsel["domain"] and morsel["samesite"]=="Strict",v
                        if morsel["max-age"]=="0":self.cookies.pop(key,None)
                        else:self.cookies[key]=morsel.value
            if "application/json" in response.getheader("Content-Type",""):data=json.loads(data)
            return data,{k.lower():v for k,v in received}
        finally:conn.close()

    def request(self,*args,**kwargs):return self.call(*args,**kwargs)[0]

def check(label,condition=True):
    assert condition,label
    print("PASS:",label,flush=True)

def login(b,user,role="CUSTOMER",password=PASSWORD,expected=200):
    return b.request("/api/login",{"username":user,"password":password,"role":role},expected)

def run(port):
    a,b,anonymous=Browser(port),Browser(port),Browser(port)
    health,h=anonymous.call("/healthz")
    check("health check does not allocate visitor workspace",health==b"ok" and not anonymous.cookies)
    anonymous.request("/",expected=200)
    check("static assets and health do not allocate workspaces",not anonymous.cookies and b"#35577d" in anonymous.request("/style.css"))
    anonymous.request("/api/config",expected=403,extra={"X-SecureBank-Request":"0"})
    anonymous.request("/api/config",expected=403,extra={"Host":"malicious.invalid"})
    anonymous.request("/api/config",expected=403,extra={"Sec-Fetch-Site":"cross-site"})
    anonymous.request("/api/customer",expected=410)
    check("canonical host, same-origin initialization and workspace required")
    ca,ha=a.call("/api/config")
    cb,hb=b.call("/api/config")
    check("separate workspace cookies and public security headers",
          ca["cloud"] and cb["cloud"] and a.cookies["__Host-SB_WORKSPACE"]!=b.cookies["__Host-SB_WORKSPACE"]
          and "max-age=31536000"==ha.get("strict-transport-security") and ha.get("cache-control")=="no-store")
    login(a,"arjun");login(b,"arjun")
    check("separate authenticated sessions",a.cookies["__Host-SB_SESSION"]!=b.cookies["__Host-SB_SESSION"])
    a.request("/api/deposit",{"amount":"100.25"})
    check("balances isolated between browsers",a.request("/api/customer")["account"]["balance"]=="43600.75" and b.request("/api/customer")["account"]["balance"]=="43500.50")
    a.request("/api/transfer",{"recipient":ca["demoAccounts"]["meera"],"amount":"500"})
    check("real Java transfer works within one workspace",a.request("/api/customer")["account"]["balance"]=="43100.75")
    a.request("/api/deposit",{"amount":"5"},expected=403,extra={"Origin":"https://another.example"})
    a.request("/api/deposit",{"amount":"5"},expected=403,extra={"X-SecureBank-Request":"0"})
    a.request("/api/deposit",{"amount":"5"},expected=403,extra={"Origin":""})
    check("cloud CSRF controls reject invalid origins and missing header")
    a.request("/api/admin",expected=403)
    # A session from workspace A is useless in workspace B.
    own=b.cookies["__Host-SB_SESSION"]
    b.cookies["__Host-SB_SESSION"]=a.cookies["__Host-SB_SESSION"]
    b.request("/api/customer",expected=401)
    b.cookies["__Host-SB_SESSION"]=own
    check("cross-workspace session rejected")
    csv=a.request("/api/statement")
    check("authorized CSV exports without disk",b"transaction_id" in csv)
    a.request("/api/logout",{})
    check("logout invalidates session",not a.request("/api/session")["authenticated"])
    # Failed login/lockout in one workspace doesn't affect another.
    for _ in range(5):login(a,"arjun",password="wrong",expected=401)
    login(a,"arjun",expected=401)
    b.request("/api/logout",{});login(b,"arjun")
    check("account lockout isolated to the active workspace",b.request("/api/customer")["account"]["balance"]=="43500.50")
    login(a,"admin","ADMIN")
    d=a.request("/api/admin")
    check("admin sees only own workspace and masked numbers",all(x["account"]["number"].startswith("SB...") for x in d["customers"]) and any(x["username"]=="arjun" and x["locked"] for x in d["customers"]))
    a.request("/api/admin/unlock",{"username":"arjun"})
    check("admin serialization is an in-memory download",a.request("/api/admin/summary").startswith(b"\xac\xed"))
    a.request("/api/logout",{});login(a,"arjun")
    a.request("/api/register",{"username":"new-demo","name":"Fictional User","password":"ExampleOnly!2026","confirm":"ExampleOnly!2026","type":"CURRENT"},201)
    a.request("/api/logout",{});login(a,"new-demo",password="ExampleOnly!2026")
    check("registration works within one workspace",a.request("/api/customer")["account"]["balance"]=="0.00")
    a.request("/api/logout",{});login(b,"new-demo",password="ExampleOnly!2026",expected=401)
    check("new account not visible to a different workspace")
    prior=a.cookies["__Host-SB_WORKSPACE"]
    a.request("/api/reset-demo",{})
    check("reset clears both cookies and invalidates old workspace",not a.cookies)
    a.cookies["__Host-SB_WORKSPACE"]=prior
    a.request("/api/session",expected=410)
    a.request("/api/config")
    login(a,"arjun")
    check("reset restores original simulated balance",a.request("/api/customer")["account"]["balance"]=="43500.50")
    # A bounded per-visitor request window protects finite in-memory resources.
    status=None
    for _ in range(100):
        try:a.request("/api/session")
        except AssertionError as exc:
            status=exc.args[0][1];break
    check("per-workspace rate limit returns 429",status==429)
    check("other visitor remains available",b.request("/api/session") is not None)
    print("All cloud-demo proxy integration checks passed.")

if __name__=="__main__":
    env=dict(os.environ,SB_PUBLIC_ORIGIN=ORIGIN,PORT="0")
    p=subprocess.Popen(["java","-jar",str(ROOT/"dist"/"securebank-web.jar"),"--cloud"],cwd=ROOT,env=env,stdout=subprocess.PIPE,stderr=subprocess.STDOUT,text=True)
    try:
        for line in p.stdout:
            print(line,end="",flush=True)
            if " | listening on " in line:
                run(int(line.rsplit(" ",1)[-1]));break
        else:raise RuntimeError("Cloud demo server failed to start")
    finally:
        p.terminate()
        try:p.wait(timeout=8)
        except subprocess.TimeoutExpired:p.kill();p.wait()
