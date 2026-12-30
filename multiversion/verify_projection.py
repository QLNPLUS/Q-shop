"""Verify official Stonecutter exports against exact historical native source flavors."""
import argparse, hashlib, json, re, subprocess
from pathlib import Path

HERE=Path(__file__).resolve().parent
ROOT=HERE.parent
BASE="18f0ddef77251cd15655f37e46ff0b095d7cfd0c"
REL="com/qshop/trade/DynamicPricingService.java"
OPEN=re.compile(r"^([ \t]*)//\? if ([a-z]+) \{$")
END=re.compile(r"^([ \t]*)(\*/)?//\?\}(?: else(?: if ([a-z]+))? (\{))?$")
def routing():
    props=dict(line.split("=",1) for line in (HERE/"dynamic-pricing-routing.properties").read_text("utf8").splitlines() if line and not line.startswith("#"))
    flags=set(props["flags"].split(","))
    targets={k[7:]:v for k,v in props.items() if k.startswith("target.")}
    profiles={k[8:]:set(filter(None,v.split(","))) for k,v in props.items() if k.startswith("profile.")}
    assert len(targets)==24 and len(profiles)==6 and set(targets.values())==profiles.keys()
    assert all(p<=flags for p in profiles.values())
    return flags,targets,profiles
def normalize_export(text,flags,enabled):
    """Only unwrap the selected arm actually activated by official Stonecutter.
    Independently compare its observed comment state against the pinned routing.
    """
    text=text.replace("\r\n","\n")
    assert text.endswith("\n")
    out=[];indent=None;body=[];count=0;picked=False;else_seen=False
    for line in text[:-1].split("\n"):
        if indent is None:
            m=OPEN.fullmatch(line)
            if m:
                indent,flag=m.groups();assert flag in flags
                selected=flag in enabled;count+=1;picked=selected;else_seen=False;body=[]
            else:
                assert "//?" not in line,line
                out.append(line)
            continue
        m=END.fullmatch(line)
        if not m:
            assert "//?" not in line and "*/" not in line,line
            body.append(line);continue
        space,comment,flag,next_arm=m.groups()
        assert space==indent and body
        inactive=body[0].startswith(indent+"/*")
        assert inactive==bool(comment) and inactive!=selected,(line,body[0])
        if not inactive:out.extend(body)
        body=[]
        if next_arm:
            assert not else_seen and (flag is None or flag in flags)
            selected=not picked and (flag is None or flag in enabled)
            picked|=selected;else_seen=flag is None
        else:indent=None
    assert indent is None and count==10
    return "\n".join(out)+"\n"
def original(profile):
    file=f"platforms/{profile}/src/main/java/{REL}"
    return subprocess.check_output(["git","-C",str(ROOT),"show",BASE+":"+file]).decode("utf8").replace("\r\n","\n")
def verify(nodes):
    flags,targets,profiles=routing();result={}
    for node in nodes:
        profile=targets[node]
        export=HERE/"versions"/node/"build/qshop-pricing-export"/REL
        files=[x.relative_to(export.parents[3]).as_posix() for x in export.parents[3].rglob("*.java")]
        assert files==[REL],files
        projected=normalize_export(export.read_text("utf8"),flags,profiles[profile])
        expected=original(profile)
        if projected!=expected:
            import difflib
            raise AssertionError("\n".join(difflib.unified_diff(expected.splitlines(),projected.splitlines(),fromfile=profile,tofile=node,n=2)))
        result[node]={"profile":profile,"lines":len(projected.splitlines()),"sourceSHA256":hashlib.sha256(projected.encode("utf8")).hexdigest()}
    return result
if __name__=="__main__":
    parser=argparse.ArgumentParser(description=__doc__);parser.add_argument("--six",action="store_true")
    args=parser.parse_args()
    _,targets,profiles=routing()
    result=verify(list(profiles if args.six else targets))
    out=ROOT/"build/qa/dynamic-shared";out.mkdir(parents=True,exist_ok=True)
    (out/("official-export-six.json" if args.six else "official-export-24.json")).write_text(json.dumps(result,indent=2)+"\n","utf8")
    print(json.dumps(result,indent=2))
