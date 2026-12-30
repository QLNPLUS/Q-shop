"""Non-publishing QShop Fabric Stonecutter pilot. Original native wrappers remain authoritative."""
import argparse
import hashlib
import json
import os
from pathlib import Path
import re
import subprocess
import zipfile

HERE = Path(__file__).resolve().parent
ROOT = HERE.parent
NODES = {"fabric-1.20.1": 17, "fabric-1.21.1": 21}
FILES = {
    "com/qshop/api/CurrencyService.java",
    "com/qshop/trade/DynamicPricingService.java",
}
BASELINE = {
    "fabric-1.20.1": "0673c6e2c6ac79f013fdb45367712e32b044bf0fbad80bfb50d267fa597cc9ca",
    "fabric-1.21.1": "ae8cf22840c72afcc5c659fbc3916a48965347c4c3f29c23be0b17d3b42bc4ee",
}
# Lift ONLY the reviewed two-arm Stonecutter wrapper, leaving the selected
# Java lines unchanged. The real plugin determines which arm is commented.
CONDITION = re.compile(r"(?ms)^([ \t]*)//\? if [^\n]+ \{\n(.*?)^\1(\*/)?//\?\} else \{\n(.*?)^\1(\*/)?//\?\}\n")

def digest(b):
    return hashlib.sha256(b).hexdigest()

def props(text):
    return dict(line.strip().split("=",1) for line in text.splitlines() if "=" in line and not line.strip().startswith(("#","!")))

def read_matrix(root):
    nodes = {}
    for folder in sorted((root/"platforms").iterdir()):
        p = folder/"gradle.properties"
        w = folder/"gradle/wrapper/gradle-wrapper.properties"
        if not p.is_file() or not w.is_file():
            continue
        loader, _, expected_mc = folder.name.partition("-")
        if loader not in ("forge","neoforge","fabric"):
            continue
        data = props(p.read_text("utf8"))
        if loader == "forge":
            script = (folder/"build.gradle").read_text("utf8")
            mc, lv = re.search(r'net\.minecraftforge:forge:([0-9.]+)-([0-9.]+)',script).groups()
            version = re.search(r"(?m)^version\s*=\s*'([^']+)'",script).group(1)
        else:
            mc=data["minecraft_version"]; version=data["mod_version"]
            lv=data["loader_version" if loader=="fabric" else "neo_version"]
        assert mc == expected_mc
        level=17 if mc=="1.20.1" else 21 if mc.startswith("1.") else 25
        gw=re.search(r'gradle-([0-9.]+)-',props(w.read_text("utf8"))["distributionUrl"]).group(1)
        nodes[folder.name]={"minecraft":mc,"loader":loader,"modVersion":version,
            "buildLoaderVersion":lv,"java":level,"nativeGradle":gw,
            "stonecutterPilot":folder.name in NODES}
        if loader=="fabric": nodes[folder.name]["fabricApi"]=data["fabric_api_version"]
    assert len(nodes)==24 and set(NODES)<=nodes.keys()
    return nodes

def normalize_generated(text):
    text=text.replace("\r\n","\n")
    count=0
    def pick(m):
        nonlocal count
        indent,modern,me,legacy,le=m.groups()
        ma=modern.lstrip().startswith("/*")
        la=legacy.lstrip().startswith("/*")
        if ma and me=="*/" and not la and le is None:
            chosen=legacy
        elif la and le=="*/" and not ma and me is None:
            chosen=modern
        else:
            raise ValueError("Ambiguous Stonecutter arms")
        assert chosen.startswith(indent) and chosen.endswith("\n") and "//?" not in chosen
        count+=1
        return chosen
    output=CONDITION.sub(pick,text)
    if count!=1 or "//?" in output:
        raise ValueError("Only one reviewed two-arm condition is permitted")
    return output

def listed(root):
    return {p.relative_to(root).as_posix():p for p in root.rglob("*.java")}

def verify_export(node):
    exported=HERE/"versions"/node/"build/qshop-pilot-export"
    template=HERE/"src/main/java"
    native=ROOT/"platforms"/node/"src/main/java"
    target=HERE/"build/generated"/node
    assert target.resolve().parent==(HERE/"build/generated").resolve()
    if set(listed(exported))!=FILES or set(listed(template))!=FILES:
        raise ValueError("Unexpected generated/template source inventory")
    if target.exists() and set(listed(target))-FILES:
        raise ValueError("Unexpected existing generated Java files")
    result={}
    for rel in sorted(FILES):
        norm=normalize_generated((exported/rel).read_text("utf8"))
        if norm!=(native/rel).read_text("utf8"):
            raise ValueError(f"{node}: {rel}: generated normalized source differs from frozen native source")
        dst=target/rel
        dst.parent.mkdir(parents=True,exist_ok=True)
        dst.write_bytes(norm.encode("utf8"))
        result[rel]={"sha256":digest(dst.read_bytes()),"lines":len(norm.splitlines())}
    return target,result

def gradle(folder,jdk,tasks,offline,log):
    jhome=os.environ.get(f"JAVA{jdk}_HOME")
    if not jhome or not (Path(jhome)/"bin"/("java.exe" if os.name=="nt" else "java")).is_file():
        raise ValueError(f"Set JAVA{jdk}_HOME")
    env={**os.environ,"JAVA_HOME":jhome,"PATH":str(Path(jhome)/"bin")+os.pathsep+os.environ.get("PATH","")}
    wrapper=folder/("gradlew.bat" if os.name=="nt" else "gradlew")
    command=[*([] if os.name=="nt" else ["sh"]),str(wrapper),"--no-daemon","--console=plain","--max-workers=2",*(["--offline"] if offline else []),*tasks]
    print(">",*command,flush=True)
    log.parent.mkdir(parents=True,exist_ok=True)
    with log.open("wb") as f:result=subprocess.run(command,cwd=folder,env=env,stdout=f,stderr=subprocess.STDOUT)
    if result.returncode:
        raise RuntimeError(f"Gradle failed ({result.returncode}); {log}")
    text=log.read_text("utf8",errors="replace")
    assert "BUILD SUCCESSFUL" in text,log
    return text

def compare(candidate,baseline):
    if candidate.resolve()==baseline.resolve():raise ValueError("Independent baseline required")
    def read(path):
        with zipfile.ZipFile(path) as z:
            assert z.testzip() is None
            names=[x.filename for x in z.infolist() if not x.is_dir()]
            assert len(names)==len(set(names))
            return {n:z.read(n) for n in names}
    c,b=read(candidate),read(baseline)
    result={"candidateSHA256":digest(candidate.read_bytes()),"baselineSHA256":digest(baseline.read_bytes()),
            "candidateFile":str(candidate),"baselineName":baseline.name,
            "classes":sum(x.endswith(".class") for x in c),"entries":len(c),
            "added":sorted(c.keys()-b),"removed":sorted(b.keys()-c),"changed":sorted(k for k in c.keys()&b.keys() if c[k]!=b[k])}
    result["contentParity"]=not any(result[x] for x in ("added","removed","changed"))
    return result

def unique_jar(folder):
    artifacts=[p for p in (folder/"build/libs").glob("*-2.4.3.jar") if "-sources" not in p.name]
    if len(artifacts)!=1:raise ValueError(f"Expected exact one production jar: {artifacts}")
    return artifacts[0]

def main():
    parser=argparse.ArgumentParser(description=__doc__)
    parser.add_argument("nodes",nargs="*",choices=NODES,default=None)
    parser.add_argument("--offline",action="store_true")
    parser.add_argument("--matrix",action="store_true")
    parser.add_argument("--generate-only",action="store_true")
    parser.add_argument("--baseline-root",type=Path,help="Separate independently verified business-notices candidate checkout")
    args=parser.parse_args()
    matrix=read_matrix(ROOT)
    if args.matrix:
        print(json.dumps(matrix,indent=2));return
    nodes=args.nodes or list(NODES)
    if not args.generate_only and args.baseline_root is None:
        raise ValueError("Build comparison requires an independent --baseline-root")
    qa=HERE/"build/qa"
    result={"scope":"Opt-in two-node pilot, no changes to native source trees or publication","nodes":{}}
    for node in nodes:
        gradle(HERE,25,[f":{node}:exportQShopPilot"],args.offline,qa/f"{node}-export.log")
        generated,evidence=verify_export(node)
        result["nodes"][node]={"sources":evidence}
        if not args.generate_only:
            native=ROOT/"platforms"/node
            baseline=unique_jar(args.baseline_root.resolve()/"platforms"/node)
            assert digest(baseline.read_bytes())==BASELINE[node],f"Frozen baseline SHA mismatch: {node}"
            log=qa/f"{node}-native-pilot.log"
            text=gradle(native,NODES[node],["--rerun-tasks","-I",str(HERE/"native-pilot.init.gradle"),
                f"-PqshopStonecutterPilotNode={node}",f"-PqshopStonecutterGeneratedDir={generated}","check","build"],args.offline,log)
            for row in evidence.values():
                assert f"QSHOP_STONECUTTER_NATIVE_INPUT node={node} sha256={row['sha256']}" in text,log
            verdict=compare(unique_jar(native),baseline)
            result["nodes"][node].update({"nativeLogSHA256":digest(log.read_bytes()),"jarComparison":verdict})
            (qa/"pilot-results.json").write_text(json.dumps(result,indent=2),"utf8")
            if not verdict["contentParity"]:raise ValueError(f"Native JAR changed: {node}, {verdict}")
        print(node,result["nodes"][node],flush=True)
    qa.mkdir(parents=True,exist_ok=True)
    (qa/"pilot-results.json").write_text(json.dumps(result,indent=2),"utf8")

if __name__=="__main__":
    main()
