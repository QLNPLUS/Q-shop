import json
from pathlib import Path
import tempfile
import unittest
import zipfile
import build

class PilotTests(unittest.TestCase):
    def test_two_stonecutter_arms(self):
        legacy = """head
  //? if >=1.21 {
  /*modern();
  *///?} else {
  legacy();
  //?}
end
"""
        modern = """head
  //? if >=1.21 {
  modern();
  //?} else {
  /*legacy();
  *///?}
end
"""
        self.assertEqual(build.normalize_generated(legacy),"head\n  legacy();\nend\n")
        self.assertEqual(build.normalize_generated(modern),"head\n  modern();\nend\n")
        self.assertEqual(build.normalize_generated(legacy.replace("\n","\r\n")),"head\n  legacy();\nend\n")
        with self.assertRaises(ValueError):
            build.normalize_generated(legacy.replace("/*modern()","modern()").replace("  *///?} else","  //?} else"))
        with self.assertRaises(ValueError):
            build.normalize_generated(legacy+legacy)
        with self.assertRaises(ValueError):
            build.normalize_generated("head\nend\n")

    def test_real_exports(self):
        for node in build.NODES:
            path=build.HERE/"versions"/node/"build/qshop-pilot-export"
            if not path.is_dir():
                self.skipTest("Run real Stonecutter export first")
            self.assertEqual(set(build.listed(path)),build.FILES)
            for relative in build.FILES:
                normal=build.normalize_generated((path/relative).read_text("utf8"))
                native=build.ROOT/"platforms"/node/"src/main/java"/relative
                self.assertEqual(normal,native.read_text("utf8"))

    def test_native_matrix(self):
        nodes=build.read_matrix(build.ROOT)
        self.assertEqual(len(nodes),24)
        self.assertEqual({name for name,row in nodes.items() if row["stonecutterPilot"]},set(build.NODES))
        self.assertEqual(nodes["fabric-1.20.1"]["java"],17)
        self.assertEqual(nodes["fabric-1.21.1"]["java"],21)
        snap=json.loads((build.HERE/"compatibility-snapshot.json").read_text("utf8"))
        self.assertEqual(snap["overlapWithQShop"],{"Requester":24,"SellBox":24,"BubbleAnyway":5,"SmartClean":8})
        self.assertEqual(snap["allFive"],5)
        self.assertEqual({(row["minecraft"],row["loader"]) for row in snap["qshopTargets"]},
            {(row["minecraft"],row["loader"]) for row in nodes.values()})
        for row in snap["qshopTargets"]:
            for mx in row["matchingDeclaredTargets"].values():
                self.assertTrue(all(x["minecraft"]==row["minecraft"] and x["loader"]==row["loader"] for x in mx))

    def test_zip_comparison_is_content_not_container(self):
        with tempfile.TemporaryDirectory() as tmp:
            a=Path(tmp)/"a.jar";b=Path(tmp)/"b.jar"
            def archive(path,rows):
                with zipfile.ZipFile(path,"w") as z:
                    for k,v in rows:z.writestr(k,v)
            archive(a,[("A.class",b"bytecode"),("path/",b""),("foo.json",b"123")])
            archive(b,[("foo.json",b"123"),("A.class",b"bytecode")])
            self.assertTrue(build.compare(a,b)["contentParity"])
            archive(b,[("foo.json",b"123"),("A.class",b"changed")])
            self.assertEqual(build.compare(a,b)["changed"],["A.class"])
            self.assertFalse(build.compare(a,b)["contentParity"])
            with self.assertRaises(ValueError):build.compare(a,a)

if __name__=="__main__":
    unittest.main()
