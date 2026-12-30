#!/usr/bin/env python3
"""Closed QA host controls only. Never substitutes for actual native."""
import copy,hashlib,importlib.util,json,os,pathlib,struct,subprocess,sys,tempfile,unittest,zlib,binascii
P=pathlib.Path(__file__).resolve().parent
def mod(n):
    s=importlib.util.spec_from_file_location(n,P/(n+".py"));m=importlib.util.module_from_spec(s);s.loader.exec_module(m);return m
S=mod("source-intake");I=mod("image");N=mod("native-smoke");V=mod("verify-result");L=mod("launcher")
PROD=json.loads((P/"producer.json").read_bytes())
def official_fixture():
    s=PROD["source"];r={"id":s["run_id"],"repository":{"id":S.RID},"head_sha":S.HEAD,"run_attempt":1,"event":"pull_request","path":".github/workflows/android-ci.yml","status":"completed","conclusion":"success"}
    j={"id":PROD["producer_job"],"run_id":r["id"],"name":"verify","status":"completed","conclusion":"success","steps":[{"name":n,"conclusion":"success"} for n in ("Run verification and builds","Upload debug APK","Collect exact unsigned release intake","Upload exact unsigned intake")]}
    return {"/actions/runs/52671032895":r,"/actions/jobs/163002135290":j,"/actions/runs/52671032895/artifacts?per_page=100":{"total_count":2,"artifacts":[dict(a,expired=False) for a in PROD["artifacts"]]},"/pulls/15":{"state":"open","draft":True,"head":{"sha":S.HEAD,"repo":{"id":S.RID}},"base":{"sha":S.BASE,"repo":{"id":S.RID}}},"/git/ref/heads/main":{"object":{"sha":S.BASE}},"/git/commits/"+S.CHECKOUT:{"sha":S.CHECKOUT,"tree":{"sha":S.TREE},"parents":[{"sha":S.BASE},{"sha":S.HEAD}]}}
def png():
    def chunk(kind,data):return struct.pack(">I",len(data))+kind+data+struct.pack(">I",binascii.crc32(kind+data))
    return b"\x89PNG\r\n\x1a\n"+chunk(b"IHDR",struct.pack(">IIBBBBB",1,1,8,6,0,0,0))+chunk(b"IDAT",zlib.compress(b"\0\xff\xff\xff\xff"))+chunk(b"IEND",b"")
class Integrated(unittest.TestCase):
    def test_actual_pinned_source_constants(self):
        self.assertEqual((PROD["source"]["head"],PROD["source"]["tree"]),(S.HEAD,S.TREE))
        self.assertEqual(PROD["debug_apk"]["sha256"],N.APK_SHA)
        self.assertEqual(PROD["debug_apk"]["bytes"],N.APK_LEN)
        self.assertEqual(len(S.ADDED),23)
        self.assertEqual(PROD["source"]["checkout_parents"],[S.BASE,S.HEAD])
    def test_closed_official_receipt_join(self):
        r=S.producer(PROD,official_fixture().__getitem__);self.assertEqual(r["actual_artifacts"],[18208630258,18208356003])
        for path,fn in (
          ("/actions/runs/52671032895",lambda r:r.update(conclusion="failure")),
          ("/actions/runs/52671032895",lambda r:r.update(run_attempt=2)),
          ("/actions/jobs/163002135290",lambda r:r["steps"][2].update(conclusion="skipped")),
          ("/actions/runs/52671032895/artifacts?per_page=100",lambda r:r["artifacts"][1].update(digest="sha256:"+"0"*64)),
          ("/actions/runs/52671032895/artifacts?per_page=100",lambda r:r["artifacts"][1].update(expired=True)),
          ("/pulls/15",lambda r:r["head"].update(sha="0"*40)),
          ("/git/ref/heads/main",lambda r:r["object"].update(sha="0"*40)),
          ("/git/commits/"+S.CHECKOUT,lambda r:r["parents"].reverse())):
            with self.subTest(path=path):
                f=official_fixture();fn(f[path])
                with self.assertRaises(ValueError):S.producer(PROD,f.__getitem__)
    def test_tree_recursion(self):
        rows={"a":["100644","a"*40],"q/x":["100755","b"*40],"q/y":["100644","c"*40]}
        leaf=b"100755 x\0"+bytes.fromhex("b"*40)+b"100644 y\0"+bytes.fromhex("c"*40)
        expected=S.oid(b"tree",b"100644 a\0"+bytes.fromhex("a"*40)+b"40000 q\0"+bytes.fromhex(S.oid(b"tree",leaf)))
        self.assertEqual(S.tree_of(rows),expected)
        self.assertNotEqual(S.tree_of({**rows,"other":["100644","d"*40]}),expected)
        with self.assertRaises(ValueError):S.strict_json(b'{"a":1,"a":2}')
    def test_image_pins(self):
        p=I.pin
        xml=f'<root><remotePackage path="{p["package"]}"><type-details><api-level>36</api-level><abi>x86_64</abi><tag><id>default</id></tag></type-details><revision><major>2</major></revision><channelRef ref="channel-0"/><archives><archive><complete><size>{p["bytes"]}</size><checksum>{p["official_sha1"]}</checksum><url>{p["archive"].split("/")[-1]}</url></complete></archive></archives></remotePackage></root>'.encode()
        self.assertEqual(I.remote(xml)["revision"],2)
        for altered in (xml.replace(b"channel-0",b"channel-1"),xml.replace(b"api-level>36",b"api-level>37"),xml.replace(b"major>2",b"major>3"),xml.replace(p["official_sha1"].encode(),b"0"*40),xml.replace(b"</root>",xml[6:-7]+b"</root>")):
            with self.assertRaises(ValueError):I.remote(altered)
        e=p["emulator"];em=f'<root><remotePackage path="emulator"><revision><major>37</major><minor>3</minor><micro>10</micro></revision><channelRef ref="channel-0"/><archives><archive><host-os>macosx</host-os><host-bits>64</host-bits><complete><size>{e["bytes"]}</size><checksum>{e["sha1"]}</checksum><url>{e["darwin_archive"]}</url></complete></archive></archives></remotePackage></root>'.encode()
        self.assertEqual(I.emulator_remote(em)["revision"],"37.3.10")
        for bad in (em.replace(b"micro>10",b"micro>11"),em.replace(b"host-os>macosx",b"host-os>windows"),em.replace(e["sha1"].encode(),b"0"*40)):
            with self.assertRaises(ValueError):I.emulator_remote(bad)
    def test_accessibility_disabled_normalization_only(self):
        for a in ("","null"):
            for b in ("","null","0"):self.assertTrue(N.inactive_accessibility((a,b)))
        for a,b in ((N.SERVICE,"0"),("null","1"),("foreign/service","1"),("null","false")):self.assertFalse(N.inactive_accessibility((a,b)))
    def test_qa_png_guard(self):
        raw=png();self.assertEqual(V.png(raw),[1,1])
        for b in (raw[:-1],b"x"+raw[1:],raw+b"x",raw[:20]+b"\xff"+raw[21:]):
            with self.assertRaises(ValueError):V.png(b)
    def test_closed_darwin_ownership_parser(self):
        # Proven Darwin ps format through an isolated closed control, not a Mac run.
        raw="501 1 501 501 Tue Dec 29 10:11:12 2026\n";rows=V.D.parse_ps(raw)
        self.assertEqual(V.D.owned_leader(rows,501,501,1)["birth"],"Tue Dec 29 10:11:12 2026")
        with self.assertRaises(RuntimeError):V.D.owned_leader(rows,501,502,1)
    def test_closed_joint_receipt_and_adverse(self):
        with tempfile.TemporaryDirectory() as td:
            root=pathlib.Path(td);(root/"lifecycle").mkdir();(root/"picker").mkdir()
            o={"pid":10,"leader":{"pid":10,"ppid":1,"pgid":10,"uid":501,"birth":"Tue Dec 29 10:11:12 2026"},"adb_leader":{"pid":11,"ppid":1,"pgid":11,"uid":501,"birth":"Tue Dec 29 10:11:13 2026"},"avd":"closed-fixture-only"};t={"status":"PIXELGESTURE_V9_NATIVE_ACTUAL_PASS","native":True,"picker":True,"cleanup":True,"signed_upgrade":False,"debug_artifact":18208356003,"debug_sha256":N.APK_SHA,"producer":PROD["source"],"boot":"synthetic","system_server":"123"}
            rows={"terminal.json":t,"lifecycle/terminal.json":{"status":"NATIVE_FOCUSED_SMOKE_ACTUAL_PASS","events":V.PHASES,"official_debug_artifact":18208356003,"apk":N.APK_SHA,"ui_automation_flag":1,"ui_helper_sha256":"b"*64,"last_ui_dump":13},"owner-record.json":o,"neutral-pass.json":{"stock_settings_and_launcher":True,"owner":o,"boot":"synthetic","system_server":"123"},"lifecycle/owner-preflight.json":{"record":o,"boot":"synthetic"},"owned-emulator-cleanup.json":{"schema":"pixelgesture-darwin-owned-stop-v1","group":10,"emulator":o["leader"],"adb":o["adb_leader"],"closed":True,"permission_mutation":False,"remaining":[],"marker_pids_after":[],"failures":[],"ports_after":{"5047":[],"5554":[],"5555":[]}}}
            for f,x in rows.items():(root/f).write_text(json.dumps(x))
            (root/"picker-console.log").write_text("".join("PASS "+x+"\n" for x in V.PICKER))
            for n in V.PHASES:(root/"lifecycle"/(n+".png")).write_bytes(png())
            (root/"picker-final.png").write_bytes(png())
            for f in ("lifecycle/exported.pgpreset","lifecycle/secure-before.json","lifecycle/secure-final.json","picker/home.xml","picker/empty-search.xml","official-source-intake.json","installed-image-receipt.json","neutral-settings.txt","guest-readiness.txt","actual-debug-apk-inspection.json","actual-debug-apk-cert.log"):(root/f).write_text("closed control only")
            # Closed host control only; never an actual native receipt or a deployable APK.
            U=V.UI;meta=I.pin;g=rows["neutral-pass.json"]
            extras={"installed-image-receipt.json":{"data_seed":meta["data_seed"],"legacy_userdata_absent":True,"actual_emulator_revision":meta["emulator"]["revision"],"emulator_properties_sha256":"e"*64,"actual_members":{n:{"sha256":"c"*64,**m} for n,m in meta["modern_members"].items()}},"fresh-modern-avd-prelaunch.json":{"schema":"pixelgesture-fresh-modern-avd-prelaunch-v1","name":o["avd"],"legacy_userdata_absent":True,"snapshots_absent":True,"launch_flags":["-wipe-data","-no-snapshot"],"seed":meta["data_seed"],"config_files":{"config.ini":{"sha256":"d"*64}}},"qa-ui-tree-helper.json":{"schema":"pixelgesture-public-sdk-ui-tree-helper-v1","package":U.PKG,"runner":U.RUNNER,"flag":1,"sdk_jar_route":"installed_exact_official_jar","synthetic_key_removed":True,"product_apk_changed":False,"source_sha256":V.pin(P/"ui-tree/UiTreeInstrumentation.java")["sha256"],"manifest_sha256":V.pin(P/"ui-tree/AndroidManifest.xml")["sha256"],"apk_sha256":"b"*64},"qa-ui-tree-installed.json":{"package":U.PKG,"apk_sha256":"b"*64,"instrumentation":"instrumentation:"+U.RUNNER+" (target="+U.PKG+")","boot":g["boot"]},"qa-ui-tree-cleanup.json":{"package":U.PKG,"apk_sha256":"b"*64,"removed":True,"before_historical_picker":True,"boot":g["boot"]},"lifecycle/installed-target.json":{"package":N.PKG,"apk_sha256":N.APK_SHA,"boot":g["boot"],"uid":10001}}
            # Closed synthetic Darwin shape, not native or actual host evidence.
            accel={"exit":0,"stdout":"accel:\n0\nHypervisor.Framework OS X Version 15.8\naccel\n","stderr":""};ports={"5047":[11],"5554":[10],"5555":[10]};host={"adb":o["adb_leader"],"emulator":o["leader"],"listeners":ports,"permission_mutation":False,"linux_KVM_route_reused":False,"guest_memory_mib":3072,"adb_members":[11],"emulator_members":[10]}
            extras.update({"hvf-preflight.json":{"acceleration":accel,"permission_mutation":False,"linux_KVM_route_reused":False,"machine":"x86_64","memory_bytes":12*1024**3,"free_bytes":8*1024**3,"logical_cpus":4,"uid":501,"emulator_revision":meta["emulator"]["revision"],"emulator_properties_sha256":"e"*64},"hvf-immediately-before-launch.json":accel,"owned-host-start.json":host,"hvf-launch-capacity.json":{"free_bytes":8*1024**3,"guest_memory_mib":3072,"guest_cores":2},"listener-probe.json":{"port":43001,"pid":1,"uid":501,"query":"-nP -a -iTCP:<port> -sTCP:LISTEN -Fpf","raw":{"exit":0,"stdout":"p1\nf3\n","stderr":""}}})
            for n in ("native-driver-console-owned-observations.jsonl","picker-console-owned-observations.jsonl"):
                sess={"pid":12,"ppid":1,"pgid":12,"uid":501,"birth":"Tue Dec 29 10:11:14 2026"}
                base={"adb":host["adb"],"emulator":host["emulator"],"suite":sess,"listeners":ports,"adb_members":[11],"emulator_members":[10]}
                (root/n).write_text("\n".join(json.dumps(base|r) for r in ({"monotonic_ns":1,"suite_members":[12],"suite_exit":None},{"monotonic_ns":2,"suite_members":[],"suite_exit":0}))+"\n")
            for f,x in extras.items():(root/f).write_text(json.dumps(x))
            q=mod("test-ui-tree");raw,transcript=q.fixture()
            for i in range(1,14):
                (root/"lifecycle"/f"ui-{i:03}.xml").write_bytes(raw);(root/"lifecycle"/f"ui-{i:03}.instrumentation.txt").write_bytes(transcript)
            for phase,count in zip(V.PHASES[7:],(2,0,2,0,2,0)):
                sample="Window #0 Window{root}\n mOwnerUid=1000 ty=APPLICATION mHasSurface=true mViewVisibility=0x0\n"+"".join(f"Window #{i+1} Window{{owned-{i}}}\n mOwnerUid=10001 ty=ACCESSIBILITY_OVERLAY mHasSurface=true mViewVisibility=0x0\n" for i in range(count))
                for label in ("before","after"):(root/"lifecycle"/f"{phase}-windows-{label}.txt").write_text(sample)
            self.assertEqual(V.verify(root)["phase_count"],13)
            for f,k,bad in (("qa-ui-tree-cleanup.json","removed",False),("fresh-modern-avd-prelaunch.json","snapshots_absent",False),("lifecycle/installed-target.json","uid",0),("installed-image-receipt.json","legacy_userdata_absent",False),("hvf-preflight.json","permission_mutation",True),("hvf-preflight.json","linux_KVM_route_reused",True),("hvf-preflight.json","memory_bytes",1),("hvf-launch-capacity.json","free_bytes",1),("owned-host-start.json","emulator_members",[98])):
                x=copy.deepcopy(extras[f]);x[k]=bad;(root/f).write_text(json.dumps(x))
                with self.assertRaises(ValueError):V.verify(root)
                (root/f).write_text(json.dumps(extras[f]))
            obs=root/"native-driver-console-owned-observations.jsonl";original=obs.read_bytes()
            for k,v in (("monotonic_ns",2),("suite_members",[]),("emulator_members",[98]),("suite_exit",0)):
                a,b=map(json.loads,original.splitlines());a[k]=v
                obs.write_text(json.dumps(a)+"\n"+json.dumps(b)+"\n")
                with self.assertRaises(ValueError):V.verify(root)
                obs.write_bytes(original)
            bad=root/"lifecycle/ui-001.xml";bad.write_bytes(raw+b"x")
            with self.assertRaises(ValueError):V.verify(root)
            bad.write_bytes(raw)
            for f,fn in (("terminal.json",lambda x:x.update(picker=False)),("lifecycle/terminal.json",lambda x:x.update(events=x["events"][:-1])),("owned-emulator-cleanup.json",lambda x:x.update(remaining=[{"state":"S"}])),("neutral-pass.json",lambda x:x.update(boot="foreign"))):
                x=copy.deepcopy(rows[f]);fn(x);(root/f).write_text(json.dumps(x))
                with self.assertRaises(ValueError):V.verify(root)
                (root/f).write_text(json.dumps(rows[f]))
            (root/"picker-final.png").write_bytes(b"invalid")
            with self.assertRaises(ValueError):V.verify(root)
if __name__=="__main__":unittest.main(verbosity=2)
