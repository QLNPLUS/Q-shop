"""Clean normal-wrapper checks for all declared QShop targets; no publishing or release.
Pass the independent verified 72-artifact receipt; its exact SHA256 is pinned.
"""
import argparse, concurrent.futures, hashlib, json, os, re, shutil, subprocess, threading, time, zipfile
from pathlib import Path
from verify_projection import ROOT, HERE, REL, original, routing
BASELINE_RECEIPT_SHA="d82eb074ea2b48cb867887c9828ca684030f1764b1b3fc04f8a033c01774f436"
def hashfile(p):
    with p.open("rb") as f:return hashlib.file_digest(f,"sha256").hexdigest()
def digest(b):return hashlib.sha256(b).hexdigest()
def unique(root):
    out=[p for p in (root/"build/libs").glob("*.jar") if p.name.endswith("-2.4.3.jar") and not any(x in p.name for x in ("-sources","-dev","-javadoc","-api"))]
    if len(out)!=1:raise ValueError(f"Wrong JAR inventory: {out}")
    return out[0]
def compare(p,q,node):
    def rows(f):
        with zipfile.ZipFile(f) as z:
            assert z.testzip() is None
            names=[x.filename for x in z.infolist() if not x.is_dir()];assert len(names)==len(set(names))
            return {n:z.read(n) for n in names}
    a,b=rows(p),rows(q)
    raw_changed=sorted(n for n in a.keys()&b.keys() if a[n]!=b[n])
    normalized=[]
    if node in {"forge-1.20.1","neoforge-1.21.1","neoforge-26.1.2"} and "META-INF/MANIFEST.MF" in raw_changed:
        key="META-INF/MANIFEST.MF"
        rx=re.compile(br"(?m)^Implementation-Timestamp: [0-9]{4}-[0-9]{2}-[0-9]{2}T[0-9]{2}:[0-9]{2}:[0-9]{2}[+-][0-9]{4}(?=\r?$)")
        an,ac=rx.subn(b"Implementation-Timestamp: <volatile build time>",a[key])
        bn,bc=rx.subn(b"Implementation-Timestamp: <volatile build time>",b[key])
        if ac==bc==1 and an==bn:
            a[key],b[key]=an,bn;normalized.append("META-INF/MANIFEST.MF: Implementation-Timestamp only")
    return {"wholeSHA256":hashfile(p),"baselineSHA256":hashfile(q),"classes":sum(n.endswith(".class") for n in a),"entries":len(a),
        "rawChanged":raw_changed,"normalized":normalized,"added":sorted(a.keys()-b.keys()),"removed":sorted(b.keys()-a.keys()),"changed":sorted(n for n in a.keys()&b.keys() if a[n]!=b[n])}
def main():
    parser=argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--baseline-receipt",required=True,type=Path)
    parser.add_argument("--maven-mirror",required=True,type=Path)
    parser.add_argument("--workers",type=int,default=2)
    parser.add_argument("--resume",action="store_true")
    parser.add_argument("--only-six",action="store_true")
    args=parser.parse_args()
    receipt=args.baseline_receipt.resolve(strict=True)
    assert hashfile(receipt)==BASELINE_RECEIPT_SHA
    baseline=json.loads(receipt.read_text("utf8"))["targets"]
    mirror=args.maven_mirror.resolve(strict=True)
    assert "_qa" not in str(mirror).lower()
    _,targets,profiles=routing()
    assert set(baseline)==set(targets)
    qa=ROOT/"build/qa/dynamic-shared"
    qa.mkdir(parents=True,exist_ok=True)
    source_check=json.loads((qa/"official-export-24.json").read_text("utf8"))
    assert set(source_check)==set(targets)
    state_path=qa/"native-24-matrix.json"
    state=json.loads(state_path.read_text("utf8")) if args.resume and state_path.is_file() else {"schema":1,"baselineReceipt":BASELINE_RECEIPT_SHA,"sourceScope":"Single authoritative Stonecutter pricing source; ordinary clean/check/build native wrappers","targets":{}}
    lock=threading.Lock()
    def persist(node,**v):
        with lock:
            state["targets"].setdefault(node,{}).update(v)
            state["updated"]=time.strftime("%Y-%m-%d %H:%M:%S")
            temp=state_path.with_suffix(".new")
            temp.write_text(json.dumps(state,indent=2)+"\n","utf8");temp.replace(state_path)
            print(node,v.get("stage","update"),flush=True)
    def job(node):
        root=ROOT/"platforms"/node
        old=Path(baseline[node]["QShop"]["file"]).resolve(strict=True)
        expected=baseline[node]["QShop"]["sha256"]
        if hashfile(old)!=expected:raise ValueError("Independent baseline changed: "+node)
        state_old=state["targets"].get(node,{})
        if args.resume and state_old.get("stage")=="passed":
            artifact=unique(root)
            if hashfile(artifact)==state_old["jar"]["wholeSHA256"]:
                print(node,"previous verified pass",flush=True);return
        if args.resume and state_old.get("stage")=="parity failure":
            artifact=unique(root); log=Path(state_old["log"])
            if hashfile(artifact)==state_old["jar"]["wholeSHA256"] and hashfile(log)==state_old["logSHA256"]:
                verdict=compare(artifact,old,node)
                verdict["contentParity"]=not any(verdict[k] for k in ("added","removed","changed"))
                verdict["wholeParity"]=verdict["wholeSHA256"]==expected
                if verdict["contentParity"]:
                    persist(node,stage="passed",jar=verdict,note="Previously completed clean/check/build; verified same artifact/log against exact volatile manifest policy")
                    return
        try:
            if shutil.disk_usage(ROOT).free < 40*(1<<30):raise RuntimeError("Disk safety pause")
            mc=node.split("-",1)[1];jdk=17 if mc=="1.20.1" else 21 if mc.startswith("1.") else 25
            jhome=os.environ.get(f"JAVA{jdk}_HOME")
            assert jhome and (Path(jhome)/"bin/java.exe").is_file()
            env={**os.environ,"JAVA_HOME":jhome,"PATH":str(Path(jhome)/"bin")+os.pathsep+os.environ["PATH"]}
            log=qa/f"{node}-native-build.log"
            persist(node,stage="running",java=jdk,profile=targets[node],log=str(log))
            cmd=[str(root/"gradlew.bat"),"--offline","--no-daemon","--max-workers=2","--console=plain",f"-PqshopJeiLocalRepo={mirror.as_posix()}",f"-PqshopJeiMaven={mirror.as_posix()}","clean","check","build"]
            with log.open("wb") as f:
                rc=subprocess.run(cmd,cwd=root,env=env,stdout=f,stderr=subprocess.STDOUT,creationflags=getattr(subprocess,"CREATE_NO_WINDOW",0),timeout=1800).returncode
            text=log.read_text("utf8",errors="replace")
            if rc or "BUILD SUCCESSFUL" not in text:raise RuntimeError(f"Gradle {rc}: {log}")
            projected=root/"build/generated/sources/qshopPricing"/REL
            h=hashfile(projected)
            assert h==source_check[node]["sourceSHA256"],node
            assert f"QSHOP_STONECUTTER_PRICING target={node} profile={targets[node]} sha256={h}" in text
            selected=root/"build/generated/sources/mc121"/REL if node not in profiles and mc.startswith("1.21.") else projected
            final=hashfile(selected)
            assert f"QSHOP_STONECUTTER_PRICING_NATIVE target={node} sha256={final}" in text
            jar=unique(root)
            verdict=compare(jar,old,node)
            verdict["contentParity"]=not any(verdict[k] for k in ("added","removed","changed"))
            verdict["wholeParity"]=verdict["wholeSHA256"]==expected
            persist(node,stage="passed" if verdict["contentParity"] else "parity failure",sourceSHA256=h,nativeSourceSHA256=final,jar=verdict,candidate=str(jar),logSHA256=hashfile(log))
        except Exception as exc:
            persist(node,stage="blocked",error=repr(exc))
    nodes=list(profiles) if args.only_six else list(profiles)+[x for x in targets if x not in profiles]
    # Prioritize actual six source roots; the remaining 18 reuse them.
    with concurrent.futures.ThreadPoolExecutor(max_workers=args.workers) as pool:list(pool.map(job,nodes))
    passed=sum(v.get("stage")=="passed" for v in state["targets"].values())
    print(f"Passed {passed}/24 (requested {len(nodes)} targets)",flush=True)
    if not all(state["targets"].get(n,{}).get("stage")=="passed" for n in nodes):raise SystemExit(1)

if __name__=="__main__":main()
