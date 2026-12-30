"""Snapshot exact declared compatibility from the now-integrated source trees.
No dependency is inferred or injected by overlap; source/build coverage only.
"""
from pathlib import Path
import subprocess
import json
import re
import build

HERE=Path(__file__).resolve().parent

def git(repo,*args):
    return subprocess.check_output(["git","-C",str(repo),*args],text=True,encoding="utf8",errors="strict").strip()

def qshop_addon(repo,rev):
    props=[x for x in git(repo,"ls-tree","-r","--name-only",rev,"platforms").splitlines()
        if re.fullmatch(r"platforms/[^/]+/gradle.properties",x)]
    nodes={}
    for path in props:
        id=path.split("/")[1];loader,expected=id.split("-",1)
        if loader not in ("forge","fabric","neoforge"):continue
        p=build.props(git(repo,"show",rev+":"+path))
        if loader=="forge":
            script=git(repo,"show",rev+":"+f"platforms/{id}/build.gradle")
            mc,lv=re.search(r"net\.minecraftforge:forge:([0-9.]+)-([0-9.]+)",script).groups()
            version=re.search(r"(?m)^version\s*=\s*'([^']+)'",script).group(1)
        elif loader=="neoforge" and "minecraft_version" not in p:
            script=git(repo,"show",rev+":"+f"platforms/{id}/build.gradle")
            mc=re.search(r"archivesName\s*=.*?-neoforge-([0-9.]+)",script).group(1)
            lv=re.search(r"neoForge\s*\{\s*version\s*=\s*'([^']+)'",script).group(1)
            version=p["mod_version"]
        else:
            mc=p["minecraft_version"];version=p["mod_version"];lv=p["loader_version" if loader=="fabric" else "neo_version"]
        assert mc==expected
        nodes[id]={"minecraft":mc,"loader":loader,"modVersion":version,"buildLoaderVersion":lv}
    assert len(nodes)==24
    return nodes

def from_json(repo,rev,source,mc_name):
    data=json.loads(git(repo,"show",rev+":"+source))
    return {key:{"minecraft":v[mc_name],"loader":v["loader"],"modVersion":v["modVersion"],
            "buildLoaderVersion":v.get("buildLoaderVersion",v.get("loaderVersion"))} for key,v in data["nodes"].items()}

def pair(row):
    return row["minecraft"],row["loader"]

def make():
    base=build.ROOT.parents[2]
    # Recorded authoritative merge/verified source refs (never derive version from the name alone).
    inputs={
      "QShop": ("QLNPLUS/Q-shop","18f0ddef77251cd15655f37e46ff0b095d7cfd0c",build.read_matrix(build.ROOT)),
    }
    for key,repo,rev in [
       ("Requester","QShop-Requester","092b04adfeca8cb662dcaaccb893748faa2419fd"),
       ("SellBox","QShop-SellBox","fc58a9988feda104b9c4385673374fe18df8c885")]:
      native=base/repo/"branches/bubble-notices"
      assert git(native,"rev-parse","refs/dot-qa/verified-default-20261230")==rev
      inputs[key]=("QLNPLUS/Q-shop-"+key.lower(),rev,qshop_addon(native,rev))
    for key,repo,rev,file,field in [
       ("BubbleAnyway",base/"bubble-stonecutter-pilot","7c154cd0d1f4e81e865139e263be3764b19c30a4","multiversion/targets.json","minecraft"),
       ("SmartClean",base/"smart_clean/stonecutter-workspace","bed8d961ef0d38f6ff151192199178a996d95e23","targets.json","mc")]:
      assert git(repo,"rev-parse","origin/main")==rev
      inputs[key]=("QLNPLUS/Bubble-anyway" if key=="BubbleAnyway" else "QLNPLUS/smart_clean",rev,from_json(repo,rev,file,field))
    pairs={key:set(map(pair,rows.values())) for key,(_,_,rows) in inputs.items()}
    actual=pairs["QShop"];assert actual==pairs["Requester"]==pairs["SellBox"]
    rows=[]
    for node,v in sorted(inputs["QShop"][2].items()):
      key=pair(v)
      matching={}
      for name,(_,_,targets) in inputs.items():
        if name=="QShop":continue
        matching[name]=[{"node":other,**target} for other,target in targets.items() if pair(target)==key]
      rows.append({"qshopNode":node,"minecraft":key[0],"loader":key[1],
                   "pilot":node in build.NODES,"matchingDeclaredTargets":matching})
    return {"schema":1,"scope":"Declared MC+loader build targets at exact verified source revisions; not proof of runtime or CurseForge distribution. The two Fabric pilot nodes alone are exercised here.",
        "sourceRevisions":{k:{"repo":repo,"commit":rev,"declaredTargets":len(rows)} for k,(repo,rev,rows) in inputs.items()},
        "overlapWithQShop":{k:len(actual&v) for k,v in pairs.items() if k!="QShop"},
        "allFive":len(set.intersection(*pairs.values())),
        "policy":"No dependency changes. Optional Bubble UI notifications must remain optional; match exact Minecraft+loader, then validate real loader/API lower bounds and runtime separately.",
        "qshopTargets":rows}

if __name__=="__main__":
    result=make()
    p=HERE/"compatibility-snapshot.json"
    p.write_text(json.dumps(result,indent=2)+"\n","utf8")
    print(json.dumps({k:v for k,v in result.items() if k not in ("qshopTargets",)},indent=2))
