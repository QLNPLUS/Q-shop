"""Build isolated, client-only QA observers with each native wrapper."""
import argparse, os, re, shutil, subprocess
from pathlib import Path
from verify_projection import ROOT,HERE

NODES={"fabric-1.20.1":17,"fabric-1.21.1":21,"forge-1.20.1":17,"neoforge-1.21.1":21}
def props(path):
 return dict(l.strip().split("=",1) for l in path.read_text("utf8").splitlines() if "=" in l and not l.strip().startswith("#"))
def build_observer(node):
 native=ROOT/"platforms"/node
 root=ROOT/"build/qa/dynamic-shared/runtime-observer"/node
 root.mkdir(parents=True,exist_ok=True)
 loader=node.split("-",1)[0]
 for n in ("gradlew","gradlew.bat","gradle","settings.gradle"):
    a=native/n;b=root/n
    if a.is_dir():shutil.copytree(a,b,dirs_exist_ok=True)
    else:shutil.copy2(a,b)
 for path in (HERE/"runtime-probe/common",HERE/"runtime-probe"/loader/"java"):
    shutil.copytree(path,root/"src/main/java",dirs_exist_ok=True)
 shutil.copytree(HERE/"runtime-probe"/loader/"resources",root/"src/main/resources",dirs_exist_ok=True)
 config=props(native/"gradle.properties")
 base="group='qa.qshop'\nversion='1.0.0'\nbase { archivesName='qshop-pricing-probe' }\n"
 if loader=="fabric":
    plugin=(native/"build.gradle").read_text("utf8").split("}",1)[0]+"}\n"
    build=plugin+base+f"""
repositories {{ mavenCentral() }}
dependencies {{
    minecraft "com.mojang:minecraft:{config['minecraft_version']}"
    mappings loom.officialMojangMappings()
    modImplementation "net.fabricmc:fabric-loader:{config['loader_version']}"
    modImplementation "net.fabricmc.fabric-api:fabric-api:{config['fabric_api_version']}"
}}
"""
 elif loader=="forge":
    native_gradle=(native/"build.gradle").read_text("utf8")
    plugin=re.search(r"id 'net\.minecraftforge\.gradle' version '([^']+)'",native_gradle).group(1)
    mc,forge=re.search(r"net\.minecraftforge:forge:([0-9.]+)-([0-9.]+)",native_gradle).groups()
    build=f"plugins {{ id 'net.minecraftforge.gradle' version '{plugin}' }}\n"+base+f"""
minecraft {{ mappings channel: 'official', version: '{mc}' }}
repositories {{ maven {{ url = 'https://maven.minecraftforge.net' }}; mavenCentral() }}
dependencies {{ minecraft 'net.minecraftforge:forge:{mc}-{forge}' }}
tasks.named('jar') {{ finalizedBy 'reobfJar' }}
"""
 else:
    plugin=re.search(r"id 'net\.neoforged\.moddev' version '([^']+)'",(native/"build.gradle").read_text("utf8")).group(1)
    build=f"plugins {{ id 'net.neoforged.moddev' version '{plugin}' }}\n"+base+f"neoForge {{ version='{config['neo_version']}' }}\n"
 build+=f"java {{ toolchain.languageVersion = JavaLanguageVersion.of({NODES[node]}) }}\n"
 (root/"build.gradle").write_text(build,"utf8")
 (root/"gradle.properties").write_text("org.gradle.jvmargs=-Xmx2G -Dfile.encoding=UTF-8\norg.gradle.parallel=false\n","utf8")
 jhome=os.environ[f"JAVA{NODES[node]}_HOME"]
 env={**os.environ,"JAVA_HOME":jhome,"PATH":str(Path(jhome)/"bin")+os.pathsep+os.environ["PATH"]}
 log=ROOT/"build/qa/dynamic-shared"/f"{node}-observer.log"
 cmd=[str(root/"gradlew.bat"),"--offline","--no-daemon","--max-workers=2","--console=plain","build"]
 with log.open("wb") as f:rc=subprocess.run(cmd,cwd=root,env=env,stdout=f,stderr=subprocess.STDOUT,creationflags=getattr(subprocess,"CREATE_NO_WINDOW",0),timeout=1200).returncode
 if rc:raise RuntimeError(f"Probe failed: {log}")
 jar=root/"build/libs/qshop-pricing-probe-1.0.0.jar"
 assert jar.is_file()
 print(node,jar,flush=True)
 return jar
if __name__=="__main__":
 p=argparse.ArgumentParser(description=__doc__);p.add_argument("node",choices=NODES,nargs="+");a=p.parse_args()
 for n in a.node:build_observer(n)
