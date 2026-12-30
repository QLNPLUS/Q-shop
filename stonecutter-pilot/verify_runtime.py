"""Actual disposable dedicated-server + genuine private-desktop Fabric client trade probe.

Only local verified artifacts and the stable Minecraft toolchains are loaded.
No CI, publishing, public server, production config edits or QA dependencies.
"""
import argparse,hashlib,json,os,socket,sys,time,uuid,zipfile
from pathlib import Path as P
import build
from build_observer import build_observer
BUBBLE_HASHES={"fabric-1.20.1":"d7b518c17b58294cd56c2f66c5c4bb2921a2dd5ba921d2feeee1066b07bac75f","fabric-1.21.1":"ce152537e80795a846914ff9d9d30d92146a85683636b11c8d3557c245cb3ca1"}
parser=argparse.ArgumentParser(description=__doc__)
parser.add_argument("node",choices=build.NODES)
parser.add_argument("mode",choices=("bubble","native"))
parser.add_argument("--toolchains",required=True,type=P,help="Canonical stable _toolchains/minecraft")
parser.add_argument("--bubble-root",type=P,help="Verified Bubble 1.8.0 source build checkout")
parser.add_argument("--observer",required=True,type=P,help="Local probe built by build_observer.py")
args=parser.parse_args()
t=args.node;n=args.toolchains.resolve(strict=True);assert "_qa" not in str(n).lower()
sys.path[:0]=[str(n),str(n/"forge-1.20.1-47.4.20")]
import fabric_runtime as rt,private_display as pd
g=P.home()/".gradle/caches/modules-2/files-2.1"
target=build.read_matrix(build.ROOT)[t];mc=target["minecraft"];loader=target["buildLoaderVersion"];api=target["fabricApi"]
def coord(v):
    group,name,version=v.split(":")
    files=list((g/group/name/version).glob("*/"+name+"-"+version+".jar"))
    assert len(files)==1,(v,files)
    p=files[0];assert int(p.parent.name,16)==int(hashlib.sha1(p.read_bytes()).hexdigest(),16),p
    return p
original=rt.profile
def profile(node):
    d,jdk,pr=original(node);pr["fabricApi"]=str(coord("net.fabricmc.fabric-api:fabric-api:"+api))
    ld=coord("net.fabricmc:fabric-loader:"+loader)
    with zipfile.ZipFile(ld) as z:installer=json.loads(z.read("fabric-installer.json"))
    for side in ("server","client"):
        deps=installer["libraries"]["common"]+installer["libraries"].get(side,[])
        required=[]
        for dep in deps:
            x=coord(dep["name"])
            assert not dep.get("sha256") or rt.sha(x)==dep["sha256"],x
            required.append(str(x))
        old=pr[side]["cp"];meta=[k for k in old if "/libraries/net/fabricmc/intermediary/" in P(k).as_posix()]
        assert len(meta)==1
        index=next(i for i,v in enumerate(old) if P(v).name.startswith("fabric-loader-"))
        pr[side]["cp"]=[*required,*meta,str(ld)]+old[index+1:]
    return d,jdk,pr
rt.profile=profile
core=build.unique_jar(build.ROOT/"platforms"/t)
assert rt.sha(core)==build.BASELINE[t]
mods=[core]
if args.mode=="bubble":
    assert args.bubble_root
    product=args.bubble_root/t/"build/libs/bubble_anyway-1.8.0.jar"
    assert rt.sha(product)==BUBBLE_HASHES[t],product
    mods.append(product)
root=build.HERE/"build/qa/runtime-runs"/(t+"-"+args.mode+"-"+uuid.uuid4().hex[:8])
root.mkdir(parents=True,exist_ok=False);p=root/"client"
print(root,flush=True)
entry={"uuid":"b83699cd-3b2e-4dc2-b91c-2eb9683ae30e","type":"BUY","item":{"item":"minecraft:iron_ingot","count":1},"currency":"coins","price":10,"dynamicPricing":{"enabled":True,"mode":"STEP","scope":"GLOBAL","direction":"INCREASE","countBy":"UNITS","stepVolume":1,"stepPercent":10,"minMultiplier":0.1,"maxMultiplier":5.0,"reset":"NEVER"}}
shop={"id":"qaui","uuid":"46736bec-7521-49fa-8348-b9ed48d09c51","displayName":"QA Trading Post","currency":"coins","requesterVisibility":"SHOWN","tabs":[{"id":"retail","name":"Counter","uuid":"ab58df78-5af8-4acd-bd73-93ad35dca79f","entries":[entry]}]}
orig=rt.setup
def setup(node,d,side):
    orig(node,d,side)
    for m in mods:rt.clone(m,d/"mods")
    if side=="server":
        for f in ("config/qshop/shops/qaui.json","local/serverconfig/qshop/shops/qaui.json"):rt.write(d/f,json.dumps(shop))
    else:
        rt.clone(args.observer,d/"mods")
        if args.mode=="bubble":rt.write(d/"config/bubble_anyway/client.toml","notices.enabled = true\ntoast.enabled = false\n")
        rt.write(d/"options.txt","lang:en_us\npauseOnLostFocus:false\nskipMultiplayerWarning:true\nonboardAccessibility:false\nrenderDistance:3\nsimulationDistance:5\nmaxFps:40\nenableVsync:false\nfullscreen:false\nguiScale:3\nsoundCategory_master:0.0\ntutorialStep:none\nnarrator:0\n")
rt.setup=setup
with socket.socket() as so:so.bind(("127.0.0.1",0));port=so.getsockname()[1]
receipt={"minecraft":mc,"loader":"Fabric "+loader,"fabricApi":api,"mode":args.mode,"hashes":{m.name:rt.sha(m) for m in mods},"observerSHA256":rt.sha(args.observer),"fixture":shop,"toastConversion":False if args.mode=="bubble" else None,"trades":[]}
def save():rt.write(root/"receipt.json",json.dumps(receipt,indent=2))
save()
with rt.server(t,root/"server",port) as (cmd,log):
    print("server ready",flush=True);setup(t,p,"client");a=rt.args(t,"client",p,port);a[a.index("--width")+1]="2560";a[a.index("--height")+1]="1440"
    with pd.Private() as ds:
        ds.proof(p);ds.spawn(a,p);rt.wait(lambda:"Cedar joined" in log(),150);print("client joined",flush=True)
        def request(op,**kw):
            nonce=uuid.uuid4().hex;temp=p/"pilot-request.new";reply=p/"pilot-reply.json"
            temp.write_text(json.dumps({"id":nonce,"op":op,**kw}),"utf8")
            def publish():
                try:os.replace(temp,p/"pilot-request.json");return True
                except PermissionError:return False
            rt.wait(publish,5)
            def done():
                try:
                    z=json.loads(reply.read_text("utf8"))
                    if z.get("id")==nonce:return z
                except (OSError,ValueError):return False
            z=rt.wait(done,20)
            if "error" in z:raise AssertionError(z)
            return z["state"]
        def inspect():return request("inspect")
        def click(x,y,s):
            cx=s["width"]/2;cy=s["height"]/2;scale=s["scale"]
            return request("click",x=cx+(x-cx)*scale,y=cy+(y-cy)*scale)
        def shopstate():
            s=inspect()
            return s if s["screen"]=="com.qshop.client.ShopScreen" else False
        for c in ["gamerule doMobSpawning false","fill -3 100 -3 4 100 4 minecraft:stone","tp Cedar 0.5 101 0.5","qshop currency set Cedar coins 100"]:cmd(c)
        initial=inspect();assert initial["bubblePresent"]==(args.mode=="bubble")
        for price,balance in [(10,90),(11,79)]:
            cmd("qshop open qaui Cedar")
            s=rt.wait(shopstate,20)
            if not s.get("confirm",{}).get("active"):
                click(s["gridX"]+8,s["gridY"]+s["cellH"]/2,s)
                s=rt.wait(lambda:(v if v.get("confirm",{}).get("active") else False) if (v:=inspect()) else False,20)
            w=s["confirm"];click(w["x"]+w["w"]/2,w["y"]+w["h"]/2,s)
            def notice():
                v=inspect()
                message=f"Bought: Iron Ingot x1 for {price} Coins"
                native=[x for x in v["chat"] if message in x]
                marked=[r for r in v["bubbles"] if "/qshop/" in r["id"] and "iron" in r["text"].lower() and message in r["text"]]
                if args.mode=="bubble":return (v,marked) if marked and not native else False
                return (v,native) if native and not v["bubbles"] else False
            state,captured=rt.wait(notice,25)
            assert len(captured)==1,captured
            request("close")
            request("playercmd",command="qshop balance")
            def wallet():
                v=inspect()
                matches=[x for x in v["chat"] if str(balance) in x and "coin" in x.lower()]
                return matches if matches else False
            lines=rt.wait(wallet,15)
            inventory=cmd("data get entity Cedar Inventory")
            assert "minecraft:iron_ingot" in inventory,inventory
            count=1 if len(receipt["trades"])==0 else 2
            assert f"Count: {count}b" in inventory or f"count: {count}" in inventory,inventory
            receipt["trades"].append({"price":price,"balance":balance,"walletReadback":lines,"inventoryReadback":inventory,"observedNotice":captured,"window":[state["frameWidth"],state["frameHeight"]]})
            save();print("trade verified",price,balance,flush=True)
        receipt["passed"]=True;save()
print("PASS",t,args.mode,flush=True)
