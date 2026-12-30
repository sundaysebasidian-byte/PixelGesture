"""Read-only strict actual native receipt joins and all selected PNGs; no success on partial."""
import binascii,hashlib,importlib.util,json,pathlib,re,struct,sys
P=pathlib.Path(__file__).resolve().parent
PHASES=["01-fresh-off","02-profile","03-export","04-import-preview","05-import-cancel","06-import-apply","07-malformed-rejects-and-recovery","08-connected-two-overlays","09-paused-no-overlay","10-resumed-two-overlays","11-disconnected-no-overlay","12-reconnected-two-overlays","13-restored-off"]
PICKER=["start keeps existing binding","cancel does not modify action","first Open app choice does not replace Back before choosing a target","unmatched query shows recoverable empty state","cancelled first app choice preserves the previously working Back gesture","filtered row commits both action and exact target","re-selecting Back restores saved action","other gesture bindings preserved"]
def need(v,m):
    if not v:raise ValueError(m)
def pin(p,nonempty=True):
    need(p.is_file() and not p.is_symlink() and (1 if nonempty else 0)<=p.stat().st_size<=32*1024**2,"bounded regular evidence")
    return {"bytes":p.stat().st_size,"sha256":hashlib.sha256(p.read_bytes()).hexdigest()}
def png(b):
    need(33<=len(b)<=8*1024**2 and b[:8]==b"\x89PNG\r\n\x1a\n","actual PNG signature/size")
    i=8;seen=False;dim=None
    while i+12<=len(b):
        n=struct.unpack(">I",b[i:i+4])[0];kind=b[i+4:i+8];end=i+12+n
        need(end<=len(b),"complete PNG chunk")
        chunk=b[i+8:i+8+n];need(binascii.crc32(kind+chunk)==struct.unpack(">I",b[end-4:end])[0],"PNG CRC")
        if i==8:
            need(kind==b"IHDR" and n==13,"PNG first header");dim=struct.unpack(">II",chunk[:8]);need(all(0<x<=4096 for x in dim),"bounded actual dimensions")
        if kind==b"IDAT" and n:seen=True
        if kind==b"IEND":
            need(seen and n==0 and end==len(b),"complete PNG pixel data");return list(dim)
        i=end
    raise ValueError("PNG lacks IEND")
def module(name,path):
    s=importlib.util.spec_from_file_location(name,path);m=importlib.util.module_from_spec(s);s.loader.exec_module(m);return m
UI=module("ui_parse",P/"ui-tree/parse.py");N=module("verify_native",P/"native-smoke.py");D=module("darwin_verify",P/"darwin-owner.py")
def verify_additional(root,l,o,g):
    read=lambda n:json.loads((root/n).read_bytes())
    image=read("installed-image-receipt.json");ip=json.loads((P/"image-pin.json").read_bytes())
    need(image["data_seed"]==ip["data_seed"] and image["legacy_userdata_absent"] is True and image["actual_emulator_revision"]==ip["emulator"]["revision"] and set(image["actual_members"])==set(ip["modern_members"]),"exact modern official installed image and data seed")
    for name,expected in ip["modern_members"].items():
        m=image["actual_members"][name];need(set(m)=={"bytes","crc32","sha256"} and all(m[k]==v for k,v in expected.items()) and re.fullmatch("[0-9a-f]{64}",m["sha256"]),"exact installed modern image member")
    avd=read("fresh-modern-avd-prelaunch.json");need(avd["schema"]=="pixelgesture-fresh-modern-avd-prelaunch-v1" and avd["name"]==o["avd"] and avd["legacy_userdata_absent"] is avd["snapshots_absent"] is True and avd["launch_flags"]==["-wipe-data","-no-snapshot"] and avd["seed"]==ip["data_seed"] and "config.ini" in avd["config_files"],"actual fresh AVD before launch")
    h=read("qa-ui-tree-helper.json");i=read("qa-ui-tree-installed.json");c=read("qa-ui-tree-cleanup.json");target=read("lifecycle/installed-target.json")
    need(h["schema"]=="pixelgesture-public-sdk-ui-tree-helper-v1" and h["package"]==UI.PKG and h["runner"]==UI.RUNNER and h["flag"]==1 and h["sdk_jar_route"] in ("installed_exact_official_jar","downloaded_exact_pinned_official_jar") and h["synthetic_key_removed"] is True and h["product_apk_changed"] is False and h["source_sha256"]==pin(P/"ui-tree/UiTreeInstrumentation.java")["sha256"] and h["manifest_sha256"]==pin(P/"ui-tree/AndroidManifest.xml")["sha256"],"exact reviewed self-target helper source")
    need(re.fullmatch("[0-9a-f]{64}",h["apk_sha256"]) and i=={"package":UI.PKG,"apk_sha256":h["apk_sha256"],"instrumentation":"instrumentation:"+UI.RUNNER+" (target="+UI.PKG+")","boot":g["boot"]} and c=={"package":UI.PKG,"apk_sha256":h["apk_sha256"],"removed":True,"before_historical_picker":True,"boot":g["boot"]},"actual installed then removed exact helper across same guest")
    need(target["package"]==N.PKG and target["apk_sha256"]==N.APK_SHA and target["boot"]==g["boot"] and type(target["uid"]) is int and target["uid"]>=10000,"actual exact app UID and boot")
    need(l["ui_automation_flag"]==1 and l["ui_helper_sha256"]==h["apk_sha256"] and type(l["last_ui_dump"]) is int and 13<=l["last_ui_dump"]<=400,"actual bounded full non-suppressing UI transcript roster")
    life=root/"lifecycle";n=l["last_ui_dump"]
    want={f"ui-{i:03}.instrumentation.txt" for i in range(1,n+1)};wantxml={f"ui-{i:03}.xml" for i in range(1,n+1)}
    need({x.name for x in life.glob("ui-*.instrumentation.txt")}==want and {x.name for x in life.glob("ui-*.xml")}==wantxml,"all exact UI raw transcripts and XML")
    for i in range(1,n+1):
        raw,_,_=UI.result((life/f"ui-{i:03}.instrumentation.txt").read_bytes());need(raw==(life/f"ui-{i:03}.xml").read_bytes(),"actual XML exactly extracted from instrumentation transcript")
    for phase,count in zip(PHASES[7:],(2,0,2,0,2,0)):
        states=[N.overlay_windows((life/f"{phase}-windows-{label}.txt").read_text(),target["uid"]) for label in ("before","after")]
        need(all(len(rows)==count and all(visible for _,visible in rows) for rows in states) and set(states[0])==set(states[1]),"actual same overlay identity across capture")
    return {"ui_dump_count":n,"ui_automation_flag":1,"helper_removed_before_picker":True,"modern_data_seed":ip["data_seed"]}
def verify(root):
    read=lambda n:json.loads((root/n).read_bytes())
    t=read("terminal.json");l=read("lifecycle/terminal.json");o=read("owner-record.json");g=read("neutral-pass.json");c=read("owned-emulator-cleanup.json");s=read("lifecycle/owner-preflight.json")
    need(t["status"]=="PIXELGESTURE_V9_NATIVE_ACTUAL_PASS" and t["native"] is t["picker"] is t["cleanup"] is True and t["signed_upgrade"] is False,"all genuine terminal gates")
    need(l["status"]=="NATIVE_FOCUSED_SMOKE_ACTUAL_PASS" and l["events"]==PHASES and l["official_debug_artifact"]==18208356003 and l["apk"]==t["debug_sha256"],"exact ordered 13 phases")
    need(g["stock_settings_and_launcher"] and g["owner"]==o==s["record"] and t["boot"]==g["boot"]==s["boot"] and t["system_server"]==g["system_server"],"one owned boot/neutral/actual app guest")
    extra=verify_additional(root,l,o,g)
    hvf=read("hvf-preflight.json");immediate=read("hvf-immediately-before-launch.json");host=read("owned-host-start.json")
    D.check_accel(hvf["acceleration"]);D.check_accel(immediate)
    need(hvf["permission_mutation"] is hvf["linux_KVM_route_reused"] is host["permission_mutation"] is host["linux_KVM_route_reused"] is False and hvf["machine"]=="x86_64" and hvf["memory_bytes"]>=12*1024**3 and hvf["free_bytes"]>=8*1024**3 and hvf["logical_cpus"]>=2,"actual separate standard hosted Intel HVF, no privilege mutation")
    image=read("installed-image-receipt.json");need(hvf["emulator_revision"]==image["actual_emulator_revision"] and hvf["emulator_properties_sha256"]==image["emulator_properties_sha256"] and re.fullmatch("[0-9a-f]{64}",hvf["emulator_properties_sha256"]),"same pinned host emulator metadata before and after image intake")
    capacity=read("hvf-launch-capacity.json");need(capacity["free_bytes"]>=8*1024**3 and capacity["guest_memory_mib"]==3072 and capacity["guest_cores"]==2,"actual launch resource budget")
    probe=read("listener-probe.json");need(type(probe["port"]) is int and 1<=probe["port"]<=65535 and probe["uid"]==hvf["uid"] and probe["query"]=="-nP -a -iTCP:<port> -sTCP:LISTEN -Fpf" and D.parse_lsof(probe["raw"]["exit"],probe["raw"]["stdout"],probe["raw"]["stderr"])==[probe["pid"]],"actual owned loopback listener probe")
    def group_binding(v):
        a,e=v["adb"],v["emulator"];am,em=v["adb_members"],v["emulator_members"];lp=v["listeners"]
        return all(type(x) is int and x>0 for x in am+em) and am==sorted(set(am)) and em==sorted(set(em)) and a["pid"] in am and e["pid"] in em and a["pid"]==a["pgid"] and e["pid"]==e["pgid"] and a["uid"]==e["uid"]==hvf["uid"] and a["ppid"]==e["ppid"] and not set(am)&set(em) and set(lp)=={"5047","5554","5555"} and lp["5047"]==[a["pid"]] and all(lp[k] and lp[k]==sorted(set(lp[k])) and set(lp[k])<=set(em) for k in ("5554","5555"))
    need(host["adb"]==o["adb_leader"] and host["emulator"]==o["leader"] and host["guest_memory_mib"]==3072 and group_binding(host),"actual exact isolated foreground ADB and HVF guest")
    need(c["schema"]=="pixelgesture-darwin-owned-stop-v1" and c["group"]==o["pid"] and c["emulator"]==o["leader"] and c["adb"]==o["adb_leader"] and c["closed"] is True and c["permission_mutation"] is False and not c["remaining"] and not c["marker_pids_after"] and not c["failures"] and c["ports_after"]=={"5047":[],"5554":[],"5555":[]},"actual exact owned sessions and ports stopped")
    for n in ("native-driver-console-owned-observations.jsonl","picker-console-owned-observations.jsonl"):
        rr=[json.loads(x) for x in (root/n).read_text().splitlines()]
        need(2<=len(rr)<=1000 and rr[-1]["suite_exit"]==0 and all(v["suite_exit"] is None for v in rr[:-1]) and not rr[-1]["suite_members"] and all(type(v["monotonic_ns"]) is int for v in rr) and all(x["monotonic_ns"]<y["monotonic_ns"] for x,y in zip(rr,rr[1:])),"actual bounded ongoing-to-terminal child observations")
        suite=rr[0]["suite"];need(suite["pid"]==suite["pgid"] and suite["uid"]==hvf["uid"] and suite["ppid"]==host["adb"]["ppid"] and suite["pid"] not in (host["adb"]["pid"],host["emulator"]["pid"]),"one direct owned suite session")
        need(all(v["adb"]==host["adb"] and v["emulator"]==host["emulator"] and v["suite"]==suite and group_binding(v) and v["suite_members"]==sorted(set(v["suite_members"])) and not set(v["suite_members"]) & set(v["adb_members"]+v["emulator_members"]) for v in rr) and all(suite["pid"] in v["suite_members"] for v in rr[:-1]),"actual same owned host sessions and listener-to-group ownership throughout native and picker")
    need([x[5:] for x in (root/"picker-console.log").read_text().splitlines() if x.startswith("PASS ")]==PICKER,"all eight exact original picker checks")
    imgs={}
    for name in PHASES+["picker-final"]:
        p=root/("picker-final.png" if name=="picker-final" else "lifecycle/"+name+".png")
        imgs[name]=pin(p)|{"pixels":png(p.read_bytes())}
    need(len({tuple(x["pixels"]) for x in imgs.values()})==1,"fixed orientation during actual phases")
    for f in ("lifecycle/exported.pgpreset","lifecycle/secure-before.json","lifecycle/secure-final.json","picker/home.xml","picker/empty-search.xml","official-source-intake.json","installed-image-receipt.json","neutral-settings.txt","guest-readiness.txt","actual-debug-apk-inspection.json","actual-debug-apk-cert.log"):pin(root/f)
    allraw={}
    for p in root.rglob("*"):
        if p.is_file() and p.name!="actual-native-verification.json":allraw[p.relative_to(root).as_posix()]=pin(p,False)
    return {"schema":"pixelgesture-native-v9-actual-proof-v1","status":"FOCUSED_NATIVE_AND_PICKER_ACTUAL_PASS","producer":t["producer"],"debug_artifact":t["debug_artifact"],"debug_sha256":t["debug_sha256"],"phase_count":len(PHASES),"historical_picker_count":len(PICKER),"screenshots":imgs,"actual_receipt_members":allraw,"signed_upgrade":False,"hardware_android17":False,"actual_host_backend":"macos-15-intel-HVF-readonly","permission_mutation":False,**extra}
if __name__=="__main__":
    root=pathlib.Path(sys.argv[1]);r=verify(root)
    (root/"actual-native-verification.json").open("x").write(json.dumps(r,sort_keys=True,indent=2)+"\n");print(json.dumps({k:v for k,v in r.items() if k!="actual_receipt_members"},sort_keys=True))
