from pathlib import Path
import shutil
import build

def build_observer(node, offline):
    root = build.HERE / "build/qa/runtime-observer" / node
    native = build.ROOT / "platforms" / node
    source = build.HERE / "runtime-probe/src"
    root.mkdir(parents=True, exist_ok=True)
    # The observer is client-only test instrumentation; no production source or runtime dependency.
    for name in ("gradlew","gradlew.bat","gradle"):
        src=native/name;dst=root/name
        if src.is_dir():shutil.copytree(src,dst,dirs_exist_ok=True)
        else:shutil.copy2(src,dst)
    shutil.copytree(source,root/"src",dirs_exist_ok=True)
    props=build.props((native/"gradle.properties").read_text("utf8"))
    plugin=(native/"build.gradle").read_text("utf8").split("}",1)[0]+"}"
    (root/"settings.gradle").write_text((native/"settings.gradle").read_text("utf8").replace("qshop-"+node,"qshop-stonecutter-probe"),"utf8")
    (root/"gradle.properties").write_text("\n".join(f"{k}={v}" for k,v in props.items()),"utf8")
    (root/"build.gradle").write_text(plugin+'''
group = 'qa.qshop'
version = '1.0.0'
base { archivesName = 'qshop-stonecutter-pilot-probe' }
repositories { mavenCentral() }
dependencies {
    minecraft "com.mojang:minecraft:${project.minecraft_version}"
    mappings loom.officialMojangMappings()
    modImplementation "net.fabricmc:fabric-loader:${project.loader_version}"
    modImplementation "net.fabricmc.fabric-api:fabric-api:${project.fabric_api_version}"
}
''' + f"\njava {{ toolchain.languageVersion = JavaLanguageVersion.of({build.NODES[node]}) }}\n", "utf8")
    build.gradle(root,build.NODES[node],["build"],offline,build.HERE/"build/qa"/f"{node}-observer.log")
    jar=root/"build/libs/qshop-stonecutter-pilot-probe-1.0.0.jar"
    assert jar.is_file()
    return jar

if __name__=="__main__":
    import argparse
    p=argparse.ArgumentParser()
    p.add_argument("node",choices=build.NODES)
    p.add_argument("--offline",action="store_true")
    a=p.parse_args()
    print(build_observer(a.node,a.offline))
