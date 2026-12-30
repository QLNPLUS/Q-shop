"""Source routing and parity regression checks for the canonical pricing migration."""
import json
import tempfile
import unittest
import zipfile
from pathlib import Path
from verify_projection import HERE, ROOT, REL, routing, original, normalize_export, verify
from verify_native_matrix import compare

class PricingSourceTests(unittest.TestCase):
    def test_routing_and_authority(self):
        flags,targets,profiles=routing()
        self.assertEqual(len(targets),24)
        self.assertEqual(len(profiles),6)
        self.assertEqual(targets["fabric-1.21.8"],"fabric-1.21.1")
        self.assertEqual(targets["neoforge-1.21.5"],"neoforge-1.21.1")
        self.assertEqual(targets["fabric-1.21.10"],"fabric-26.1.2")
        self.assertEqual(targets["neoforge-26.4.1"],"neoforge-26.1.2")
        self.assertEqual(profiles["forge-1.20.1"],{"legacy","capability"})
        self.assertTrue(all(not (ROOT/"platforms"/n/"src/main/java"/REL).exists() for n in profiles))
        template=HERE/"src/main/java"/REL
        self.assertLess(len(template.read_text("utf8").splitlines()),sum(len(original(n).splitlines()) for n in profiles))

    def test_real_official_all_targets(self):
        _,targets,_=routing()
        if not (HERE/"versions/fabric-1.20.1/build/qshop-pricing-export"/REL).is_file():
            self.skipTest("Run official Stonecutter exports first")
        result=verify(list(targets))
        self.assertEqual(len(result),24)

    def test_projection_rejects_wrong_profile_and_unknown_marker(self):
        flags,_,profiles=routing()
        template=(HERE/"src/main/java"/REL).read_text("utf8")
        expected=normalize_export(template,flags,profiles["fabric-1.20.1"])
        self.assertEqual(expected,original("fabric-1.20.1"))
        with self.assertRaises(AssertionError):
            normalize_export(template,flags,profiles["neoforge-26.1.2"])
        with self.assertRaises(AssertionError):
            normalize_export(template.replace("//? if capability {","//? if typo {",1),flags,profiles["fabric-1.20.1"])
        with self.assertRaises(AssertionError):
            normalize_export(template.replace("/*import com.qshop.wallet.WalletCapability;","import com.qshop.wallet.WalletCapability;",1),flags,profiles["fabric-1.20.1"])

    def test_only_implementation_timestamp_may_be_normalized(self):
        with tempfile.TemporaryDirectory() as tmp:
            a,b=Path(tmp)/"a.jar",Path(tmp)/"b.jar"
            def make(path,stamp,version="2.4.3",code=b"class bytes"):
                with zipfile.ZipFile(path,"w") as z:
                    z.writestr("A.class",code)
                    z.writestr("fabric.mod.json",b'{"version":"2.4.3"}')
                    z.writestr("META-INF/MANIFEST.MF",f"Manifest-Version: 1.0\r\nImplementation-Version: {version}\r\nImplementation-Timestamp: {stamp}\r\n\r\n")
            make(a,"2026-12-30T12:00:00+0800")
            make(b,"2026-12-31T00:00:00+0800")
            self.assertEqual(compare(a,b,"forge-1.20.1")["changed"],[])
            self.assertEqual(compare(a,b,"neoforge-1.21.1")["changed"],[])
            self.assertEqual(compare(a,b,"neoforge-26.1.2")["changed"],[])
            self.assertEqual(compare(a,b,"neoforge-26.4.1")["changed"],["META-INF/MANIFEST.MF"])
            self.assertEqual(compare(a,b,"fabric-1.20.1")["changed"],["META-INF/MANIFEST.MF"])
            make(b,"2026-12-31T00:00:00+0800",version="2.4.4")
            self.assertEqual(compare(a,b,"forge-1.20.1")["changed"],["META-INF/MANIFEST.MF"])
            make(b,"2026-12-31T00:00:00+0800",code=b"different")
            self.assertEqual(compare(a,b,"forge-1.20.1")["changed"],["A.class"])

if __name__=="__main__":
    unittest.main()
