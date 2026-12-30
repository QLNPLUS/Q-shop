"""Actual disposable dedicated-server + genuine private-desktop Fabric client trade probe.

Only local verified artifacts and the stable Minecraft toolchains are loaded.
No CI, publishing, public server, production config edits or QA dependencies.
"""
import argparse,hashlib,json,os,socket,sys,time,uuid,zipfile
from pathlib import Path as P
from verify_projection import ROOT, HERE
from verify_native_matrix import unique
from build_runtime_probe import NODES,props
BUBBLE_HASHES={"forge-1.20.1":"fe301bbce499d0be3754bd6ac48f058f382b6f5d9cca43e123dbf3e6a5dcee8e","neoforge-1.21.1":"5845fad799f67fefbfa5712574b448f0a9dbb521ffbfd4c4b9b2ebe87441515c","fabric-1.20.1":"d7b518c17b58294cd56c2f66c5c4bb2921a2dd5ba921d2feeee1066b07bac75f","fabric-1.21.1":"ce152537e80795a846914ff9d9d30d92146a85683636b11c8d3557c245cb3ca1"}
parser=argparse.ArgumentParser(description=__doc__)
parser.add_argument("node",choices=NODES)
parser.add_argument("mode",choices=("bubble","native"))
parser.add_argument("--toolchains",required=True,type=P,help="Canonical stable _toolchains/minecraft")
parser.add_argument("--bubble-root",type=P,help="Verified Bubble 1.8.0 source build checkout")
parser.add_argument("--observer",required=True,type=P,help="Local probe built by build_observer.py")
args=parser.parse_args()
t=args.node;n=args.toolchains.resolve(strict=True);assert "_qa" not in str(n).lower()
sys.path[:0]=[str(n),str(n/"forge-1.20.1-47.4.20")]
import private_display as pd
g=P.home()/".gradle/caches/modules-2/files-2.1"
mc=t.split("-",1)[1];kind=t.split("-",1)[0]
native=ROOT/"platforms"/t
config=props(native/"gradle.properties")
if kind=="fabric":
    import fabric_runtime as rt
    loader=config["loader_version"];api=config["fabric_api_version"]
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
elif kind=="forge":
    os.environ["MC_FORGE_1201_TOOLCHAIN"]=str(n/"forge-1.20.1-47.4.20")
    import forge_runtime as rt
    loader="47.4.20";api=None
else:
    import forge_runtime as rt
    loader=config["neo_version"];api=None
    assert loader=="21.1.248"
    tool=n/"neoforge-1.21.1-21.1.248"
    rt.BASE=tool
    def verify_target(target):
        assert target=="neoforge-1.21.1"
    rt.verify_target=verify_target
    def neo_args(target,side,d,port):
        verify_target(target);assert d.resolve().is_relative_to(ROOT.resolve())
        profile=json.loads((tool/("run"+side.title()+".json")).read_text("utf8"))
        cp=[P(x) for x in profile["raw"].split(";") if x.endswith(".jar")]
        assert cp and all(x.is_file() and "_qa" not in str(x).lower() for x in cp)
        rt.write(d/"cp.txt",'-cp\n"'+";".join(x.as_posix() for x in cp)+'"\n')
        vm=tool/(side+"RunVmArgs.txt");prog=tool/(side+"RunProgramArgs.txt")
        assert vm.is_file() and prog.is_file() and "_qa" not in (vm.read_text("utf8")+prog.read_text("utf8")).lower()
        java=P(os.environ.get("MC_JAVA21_HOME",r"C:\Program Files\Java\jdk-21"))/"bin/java.exe"
        out=[str(java),"-Xmx"+("2500m" if side=="client" else "1600m"),"-Xms256m","-XX:ActiveProcessorCount=2","-Djdk.net.unixdomain.tmpdir="+str(n.parent.parent/"temp").replace("\\","/"),"-Dfile.encoding=UTF-8","-Duser.language=en","-Duser.country=US","-Djava.net.preferIPv4Stack=true","-Dterminal.jline=false","-Dterminal.ansi=false","@"+str(vm),"@cp.txt","net.neoforged.devlaunch.Main","@"+str(prog)]
        if side=="server":return out+["nogui"]
        return out+["--username","Cedar","--uuid","bc80b3559666387c923abdc8a63c0cef","--accessToken","0","--userType","legacy","--width","2560","--height","1440","--quickPlayMultiplayer","127.0.0.1:"+str(port)]
    rt.args=neo_args
state=json.loads((ROOT/"build/qa/dynamic-shared/native-24-matrix.json").read_text("utf8"))["targets"][t]
core=unique(native)
assert state["stage"]=="passed" and state["jar"]["contentParity"] and rt.sha(core)==state["jar"]["wholeSHA256"]
mods=[core]
if args.mode=="bubble":
    assert args.bubble_root
    product=args.bubble_root/t/"build/libs/bubble_anyway-1.8.0.jar"
    assert rt.sha(product)==BUBBLE_HASHES[t],product
    mods.append(product)
root=ROOT/"build/qa/dynamic-shared/runtime-runs"/(t+"-"+args.mode+"-"+uuid.uuid4().hex[:8])
root.mkdir(parents=True,exist_ok=False);p=root/"client"
if kind=="forge":
    # The isolated loopback Forge QA profile uses the known stable handshake with compression disabled.
    # Never change a user server or production config.
    old_write=rt.write
    def forge_test_write(path,data):
        if P(path).name=="server.properties" and P(path).resolve().is_relative_to(root.resolve()):
            data += "\nnetwork-compression-threshold=-1\nbroadcast-console-to-ops=false\n"
        return old_write(path,data)
    rt.write=forge_test_write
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
        if args.mode=="bubble":
            rt.write(d/"config/bubble_anyway/client.toml","notices.enabled = true\ntoast.enabled = false\n" if kind=="fabric" else "[notices]\nenabled=true\n[toast]\nenabled=false\n[toast.advancement]\nenabled=false\n[toast.recipe]\nenabled=false\n")
        if kind!="fabric":rt.write(d/"config/forge-client.toml","[client]\nshowLoadWarnings = false\n")
        rt.write(d/"options.txt","lang:en_us\npauseOnLostFocus:false\nskipMultiplayerWarning:true\njoinedFirstServer:true\nonboardAccessibility:false\nrenderDistance:3\nsimulationDistance:5\nmaxFps:40\nenableVsync:false\nfullscreen:false\nguiScale:3\nsoundCategory_master:0.0\ntutorialStep:none\nnarrator:0\n")
rt.setup=setup
with socket.socket() as so:so.bind(("127.0.0.1",0));port=so.getsockname()[1]
receipt={"minecraft":mc,"loader":kind+" "+loader,"fabricApi":api,"mode":args.mode,"hashes":{m.name:rt.sha(m) for m in mods},"observerSHA256":rt.sha(args.observer),"productionParity":state["jar"],"fixture":shop,"toastConversion":False if args.mode=="bubble" else None,"trades":[]}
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
