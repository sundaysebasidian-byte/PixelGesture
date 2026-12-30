#!/usr/bin/env python3
"""INERT until reviewed: native PixelGesture fresh owned Android36 AOSP QA only."""
import argparse, hashlib, importlib.util, json, os, pathlib, re, subprocess, time, xml.etree.ElementTree as ET
_UIPATH=pathlib.Path(__file__).resolve().parent/"ui-tree/parse.py"
_UISPEC=importlib.util.spec_from_file_location("qa_ui_result",_UIPATH); UI=importlib.util.module_from_spec(_UISPEC);_UISPEC.loader.exec_module(UI)
PKG="com.pixelgesture.next"
LEGACY="com.pixelgesture"
SERVICE=PKG+"/com.pixelgesture.GestureAccessibilityService"
MAIN=PKG+"/com.pixelgesture.MainActivity"
TITLE="Pixel Gesture Next"
APK_SHA="83eb079b46d5a6bb3953a6e16df3a9746041ebe064abc7a0b8c421435098f057"
APK_LEN=208551
DOCS="com.android.documentsui"; SETTINGS="com.android.settings"
GESTURES=("left_in left_up left_down left_double left_triple left_long left_in_up left_in_down "
"right_in right_up right_down right_double right_triple right_long right_in_up right_in_down "
"bottom_up bottom_left bottom_right bottom_up_left bottom_up_right bottom_long bottom_double bottom_triple "
"top_left_down top_left_double top_left_long top_right_down top_right_double top_right_long "
"shake volume_chord volume_up_double volume_down_double volume_up_long volume_down_long").split()
TUNING=("edge_width","haptic_enabled","touch_sensitivity","tap_timing")
ROSTER=list(TUNING)+[k for g in GESTURES for k in (g,g+"_enabled",g+"_app_package")]
EXPORT="PixelGesture-settings.pgpreset"
BAD="PixelGesture-malformed-qa.pgpreset"
def need(v,why):
    if not v: raise AssertionError(why)
def sha(b):return hashlib.sha256(b).hexdigest()
def inactive_accessibility(raw):
    return raw[0] in ("null","") and raw[1] in ("null","","0")
def own_uid(s):
    matches=re.findall(r"(?m)^package:"+re.escape(PKG)+r" uid:(\d+)$",s)
    need(len(matches)==1 and int(matches[0])>=10000,"actual app UID");return int(matches[0])
def overlay_windows(raw,uid):
    # Source uses TYPE_ACCESSIBILITY_OVERLAY (2032). Count WMS owner and surfaced
    # state independently of the app's own connection label. Unknown format HOLD.
    blocks=re.split(r"(?m)^\s*Window #\d+ Window\{",raw)[1:]
    need(blocks,"WindowManager window roster absent")
    out=[]
    for b in blocks:
        if not re.search(r"\bmOwnerUid="+str(uid)+r"\b",b):continue
        if not re.search(r"\bty=(?:ACCESSIBILITY_OVERLAY|2032)\b",b):continue
        need(re.search(r"\bmHasSurface=(?:true|false)\b",b),"overlay surface unknown")
        need(re.search(r"\bmViewVisibility=0x[048]\b",b),"overlay visibility unknown")
        out.append((b.splitlines()[0], "mHasSurface=true" in b and "mViewVisibility=0x0" in b))
    need(len({x[0] for x in out})==len(out),"duplicate WMS owner identity")
    return out
def prefs_xml(data):
    x=ET.fromstring(data);need(x.tag=="map","prefs map")
    out={}
    for item in x:
        k=item.get("name")
        need(k and k not in out and item.tag in {"string","boolean","int","long","float"},"prefs exact key/type")
        out[k]=item.text or "" if item.tag=="string" else item.get("value")
        need(out[k] is not None,"prefs value")
    return out
def expected_preset(p):
    out={}
    for k in ROSTER:
        if k.endswith("_app_package"):out[k]=p.get(k,"")
        else:need(k in p,f"missing prefs {k}");out[k]=p[k]
    return out
def validate_export(data,prefs):
    need(0<len(data)<=16384 and data.endswith(b"\n"),"export bytes")
    lines=data.decode("utf-8").splitlines()
    need(lines[0]=="PixelGesture-preset-v1" and len(lines)==113,"header and 112 fields")
    pairs=[s.split("=") for s in lines[1:]]
    need(all(len(c)==2 for c in pairs) and [c[0] for c in pairs]==ROSTER,"exact ordered export roster")
    need(dict(pairs)==expected_preset(prefs),"all actual preference values exported")
def check_profile(before,after,expected):
    need(set(before)==set(after),"persistent key set")
    diff={k:v for k,v in after.items() if v!=before[k]}
    need(diff==expected,"exact named preference changes only")
def bounds(n):
    b=re.fullmatch(r"\[(\d+),(\d+)\]\[(\d+),(\d+)\]",n.get("bounds",""))
    need(b is not None,"valid UI bounds");l,t,r,b=map(int,b.groups());need(r-l>=4 and b-t>=4,"nonempty UI bounds")
    return ((l+r)//2,(t+b)//2)
def find(tree,pkg,*,text=None,desc=None,klass=None):
    a=[]
    for n in tree.iter("node"):
        if n.get("package")!=pkg or n.get("enabled")!="true":continue
        if text is not None and n.get("text")!=text:continue
        if desc is not None and n.get("content-desc")!=desc:continue
        if klass is not None and n.get("class")!=klass:continue
        try:bounds(n)
        except AssertionError:continue
        a.append(n)
    need(len(a)<=1,"ambiguous owned UI selector")
    return a[0] if a else None
def owner_record(path):
    need(path.is_file() and not path.is_symlink(),"owner record")
    r=json.loads(path.read_text())
    need(set(r)=={"schema","avd","pid","start_ticks","serial","root","api","abi","image"} and r["schema"]=="pixelgesture-owned-avd-v1","exact owner roster")
    need(r["api"]==36 and r["abi"]=="x86_64" and r["image"]=="system-images;android-36;default;x86_64","exact isolated target")
    need(re.fullmatch("pixelgesture-qa-[0-9a-f]{16}",r["avd"]) and r["serial"]=="emulator-5554" and type(r["pid"]) is int and r["pid"]>1,"owner AVD identity")
    return r
def process_alive(r):
    p=pathlib.Path("/proc")/str(r["pid"])
    stat=(p/"stat").read_text().rsplit(")",1)[1].split()
    need(stat[19]==str(r["start_ticks"]) and p.stat().st_uid==os.getuid(),"actual same owned emulator process")
    args=(p/"cmdline").read_bytes().split(b"\0")
    need(r["avd"].encode() in args and b"-port" in args and b"5554" in args,"exact owned AVD args")
    avdroot=pathlib.Path(r["root"]).resolve()
    need(avdroot.is_dir() and not avdroot.stat().st_mode&0o077 and avdroot.stat().st_uid==os.getuid(),"isolated owner root")
    need((p/"cwd").resolve()==avdroot,"actual emulator process launched in owner root")
class Device:
    def __init__(self,adb,owner,evidence,helper):
        self.adb=str(adb);self.r=owner;self.e=evidence;self.boot=None;self.installed=False;self.i=0
        self.events=[];self.helper=helper
    def raw(self,*args,timeout=25):
        p=subprocess.run([self.adb,"-P","5047",*args],capture_output=True,timeout=timeout,check=True)
        return p.stdout
    def run(self,*args,timeout=25):
        process_alive(self.r)
        return self.raw("-s",self.r["serial"],*args,timeout=timeout)
    def sh(self,*args,timeout=25):return self.run("shell",*args,timeout=timeout).decode().strip()
    def persist(self,name,data):
        need(re.fullmatch(r"[a-zA-Z0-9._-]+",name),"evidence name")
        (self.e/name).write_bytes(data)
    def preflight(self):
        need(os.environ.get("GITHUB_ACTIONS")=="true" and os.environ.get("RUNNER_ENVIRONMENT")=="github-hosted"
             and os.environ.get("GITHUB_REPOSITORY")=="sundaysebasidian-byte/PixelGesture"
             and os.environ.get("GITHUB_REPOSITORY_ID")=="1340725880","dedicated public standard-hosted QA only")
        root=pathlib.Path(self.r["root"]).resolve(strict=True)
        temp=pathlib.Path(os.environ["RUNNER_TEMP"]).resolve(strict=True)
        need(root.parent==temp and root.name==self.r["avd"],"exact fresh runner-temp root")
        process_alive(self.r)
        devices=self.raw("devices","-l").decode().splitlines()
        actual=[x for x in devices[1:] if x.strip()]
        need(len(actual)==1 and actual[0].split()[:2]==[self.r["serial"],"device"],"exact isolated single emulator")
        need(self.run("emu","avd","name").decode().splitlines()[0]==self.r["avd"],"AVD actual name")
        for k,v in {"ro.kernel.qemu":"1","ro.build.version.sdk":"36","ro.product.cpu.abi":"x86_64","sys.boot_completed":"1","init.svc.bootanim":"stopped"}.items():
            need(self.sh("getprop",k)==v,"device property "+k)
        need(self.sh("getprop","ro.product.locale").startswith("en"),"explicit English fixture")
        self.boot=self.sh("cat","/proc/sys/kernel/random/boot_id");need(re.fullmatch(r"[0-9a-f-]{36}",self.boot),"boot identity")
        self.same()
        for pkg in (PKG,LEGACY):
            need(not self.sh("pm","list","packages",pkg),"fresh no existing package "+pkg)
        need(self.sh("settings","get","secure","enabled_accessibility_services") in ("null",""),"fresh no accessibility service")
        self.helper_sha();self.persist("owner-preflight.json",json.dumps({"record":self.r,"boot":self.boot,"devices":actual},sort_keys=True).encode())
    def same(self):
        need(self.sh("cat","/proc/sys/kernel/random/boot_id")==self.boot,"same actual guest boot")
    def installed_sha(self):
        rows=self.sh("pm","path",PKG).splitlines();need(len(rows)==1 and rows[0].startswith("package:/data/app/") and rows[0].endswith("/base.apk"),"installed exact base")
        s=self.sh("sha256sum",rows[0][8:]).split();need(s and s[0]==APK_SHA,"actual installed APK hash")
    def install(self,apk):
        need(apk.is_file() and not apk.is_symlink() and apk.stat().st_size==APK_LEN and sha(apk.read_bytes())==APK_SHA,"exact official immutable APK")
        need(self.run("install",str(apk),timeout=90).decode().strip()=="Success","actual fresh install")
        self.installed_sha();self.installed=True
        self.uid=own_uid(self.sh("cmd","package","list","packages","-U",PKG))
        self.persist("installed-target.json",json.dumps({"package":PKG,"uid":self.uid,"apk_sha256":APK_SHA,"boot":self.boot},sort_keys=True).encode())
    def helper_sha(self):
        raw=self.sh("pm","path",UI.PKG).splitlines();need(len(raw)==1 and raw[0].startswith("package:/data/app/") and raw[0].endswith("/base.apk"),"actual self-target UI helper")
        need(self.sh("sha256sum",raw[0][8:]).split()[0]==self.helper["apk_sha256"],"actual exact UI helper SHA")
    def tree(self):
        # The stock uiautomator CLI suppresses ordinary accessibility services on
        # Android16. The self-targeted public-SDK helper preserves them, and the
        # complete actual transcript is retained before parsing.
        self.i+=1
        actual=self.run("shell","am","instrument","-w","-r",UI.RUNNER,timeout=30)
        self.persist(f"ui-{self.i:03}.instrumentation.txt",actual)
        raw,root,count=UI.result(actual);self.persist(f"ui-{self.i:03}.xml",raw)
        return root
    def snap(self,name):
        self.same();self.tree()
        png=self.run("exec-out","screencap","-p")
        need(png.startswith(b"\x89PNG\r\n\x1a\n") and len(png)>1024,"actual screenshot")
        self.persist(name+".png",png)
    def focused(self,pkg,timeout=15):
        deadline=time.monotonic()+timeout
        while time.monotonic()<deadline:
            raw=self.sh("dumpsys","window"); line=re.findall(r"(?m)^\s*mCurrentFocus=([^\n]*)$",raw)
            if len(line)==1 and re.search(r"\b"+re.escape(pkg)+r"/",line[0]):return
            time.sleep(.25)
        raise AssertionError("actual focused "+pkg)
    def tap(self,pkg,n):
        self.focused(pkg);x,y=bounds(n);self.sh("input","tap",str(x),str(y))
    def expect(self,pkg,timeout=35,**cond):
        deadline=time.monotonic()+timeout
        while time.monotonic()<deadline:
            r=self.tree();n=find(r,pkg,**cond)
            if n is not None:return n
        raise AssertionError(f"native missing {pkg} {cond}")
    def click(self,pkg,**cond):self.tap(pkg,self.expect(pkg,**cond))
    def back(self,pkg):
        self.focused(pkg);self.sh("input","keyevent","BACK")
    def open(self):
        self.sh("am","start","-W","-n",MAIN,timeout=35)
        self.focused(PKG);self.top();self.expect(PKG,text=TITLE)
    def scroll(self,r,down):
        scroll=[n for n in r.iter("node") if n.get("package")==PKG and n.get("class")=="android.widget.ScrollView"]
        need(len(scroll)==1,"owned settings scroll")
        b=re.fullmatch(r"\[(\d+),(\d+)\]\[(\d+),(\d+)\]",scroll[0].get("bounds",""))
        need(b is not None,"scroll bounds")
        l,t,r,b=map(int,b.groups()); x=str((l+r)//2); y1=str(t+(b-t)*4//5); y2=str(t+(b-t)//4)
        self.sh("input","swipe",x,y1 if down else y2,x,y2 if down else y1,"350")
    def top(self):
        for _ in range(18):
            self.focused(PKG);r=self.tree()
            if find(r,PKG,text=TITLE) is not None:return
            self.scroll(r,False)
        raise AssertionError("settings page top")
    def scrollto(self,**cond):
        # A previous SAF dialog or Activity recreation may preserve a lower
        # scroll offset. First inspect the actual visible tree, then top/down.
        self.focused(PKG);r=self.tree();n=find(r,PKG,**cond)
        if n is not None:return n
        self.top()
        for _ in range(26):
            self.focused(PKG);r=self.tree();n=find(r,PKG,**cond)
            if n is not None:return n
            self.scroll(r,True)
        raise AssertionError("missing settings control "+str(cond))
    def prefs(self):return prefs_xml(self.run("exec-out","run-as",PKG,"cat","shared_prefs/pixel_gesture_preferences.xml"))
    def updates(self):
        files=self.sh("run-as",PKG,"ls","shared_prefs").splitlines()
        return self.run("exec-out","run-as",PKG,"cat","shared_prefs/release_updates.xml") if "release_updates.xml" in files else b""
    def secure(self):
        return (self.sh("settings","get","secure","enabled_accessibility_services"),self.sh("settings","get","secure","accessibility_enabled"))
    def verify_state(self,text,count):
        self.expect(PKG,text=text); deadline=time.monotonic()+20
        while time.monotonic()<deadline:
            w=self.sh("dumpsys","window","windows");rows=overlay_windows(w,self.uid)
            if len(rows)==count and all(yes for _,yes in rows):
                self.persist(f"windows-{self.i:03}.txt",w.encode());return
            time.sleep(0.25)
        raise AssertionError(f"actual owner overlay count {count}")
    def step(self,name):
        self.same();self.installed_sha();self.helper_sha()
        # Independently prove the connected overlay identities survive the UI
        # query/screenshot itself, rather than observing an artificial reconnect.
        phase=int(name[:2]);expected={8:2,9:0,10:2,11:0,12:2,13:0}.get(phase)
        def owned_windows(label):
            w=self.sh("dumpsys","window","windows");rows=overlay_windows(w,self.uid)
            self.persist(f"{name}-windows-{label}.txt",w.encode())
            need(len(rows)==expected and all(visible for _,visible in rows),"actual expected overlay state around hierarchy/screenshot")
            return rows
        before=owned_windows("before") if expected is not None else None
        self.snap(name)
        if expected is not None:need(set(owned_windows("after"))==set(before),"same actual overlay identities across hierarchy/screenshot")
        self.events.append(name);self.persist("progress.json",json.dumps(self.events).encode())
    def export(self):
        self.tap(PKG,self.scrollto(text="Export preset"))
        self.expect(DOCS,text=EXPORT)
        # Explicit local Downloads; no arbitrary provider or network path.
        self.focused(DOCS)
        self.click(DOCS,desc="Show roots");self.click(DOCS,text="Downloads")
        self.click(DOCS,text="Save");self.focused(PKG);self.expect(PKG,text="Export preset")
        deadline=time.monotonic()+30
        while time.monotonic()<deadline:
            names=self.sh("ls","-1","/sdcard/Download").splitlines()
            matches=[x for x in names if x in (EXPORT,EXPORT+".txt")]
            need(len(matches)<=1,"one exact exported document")
            if matches:
                self.export_name=matches[0]
                data=self.run("exec-out","cat","/sdcard/Download/"+self.export_name)
                if data.endswith(b"\n") and data.count(b"\n")==113:
                    self.persist("exported.pgpreset",data);return data
            time.sleep(.25)
        raise AssertionError("SAF export did not complete")
    def select_import(self,name):
        self.tap(PKG,self.scrollto(text="Import preset"));self.focused(DOCS)
        self.click(DOCS,desc="Show roots");self.click(DOCS,text="Downloads")
        self.click(DOCS,text=name);self.focused(PKG)
    def change_profile(self,field,current,new):
        self.tap(PKG,self.scrollto(desc=field+": "+current));self.click(PKG,text=new)
    def enable_service(self):
        self.click(PKG,text="Open accessibility settings")
        self.click(SETTINGS,text=TITLE);self.click(SETTINGS,text="Use "+TITLE)
        self.click(SETTINGS,text="Allow");self.open()
        need(self.secure()[0].split(":")==[SERVICE] and self.secure()[1]=="1","actual exact accessibility enabled")
    def disable_service(self):
        self.click(PKG,text="Manage accessibility service")
        self.click(SETTINGS,text=TITLE);self.click(SETTINGS,text="Use "+TITLE);self.click(SETTINGS,text="Stop")
        self.open();need(inactive_accessibility(self.secure()),"actual disabled")
    def exercise(self):
        self.open();baseline=self.prefs();up=self.updates();sec=self.secure()
        need(inactive_accessibility(sec),"initial actual accessibility disabled");self.persist("secure-before.json",json.dumps(sec).encode())
        need(baseline["edge_width"]=="18" and baseline["master_enabled"]=="true" and baseline["touch_sensitivity"]=="standard" and baseline["tap_timing"]=="system" and baseline["language"]=="en" and baseline["left_in"]==baseline["right_in"]=="back","fresh settings")
        need({g for g in GESTURES if baseline[g+"_enabled"]=="true"}=={"left_in","right_in"},"two initial bindings")
        self.verify_state("Service off. Enable Pixel Gesture in Android settings.",0);self.step("01-fresh-off")
        # The existing separate app-target picker smoke remains independently required;
        # this exact phase measures the new profile/SAF/lifecycle behavior only.
        self.change_profile("Swipe distance","Standard","Shorter")
        self.change_profile("Multi-tap timing","System timing","More time between taps (+150 ms)")
        configured=self.prefs();check_profile(baseline,configured,{"touch_sensitivity":"shorter","tap_timing":"relaxed"});self.step("02-profile")
        # Real SAF picker export, exact all112 fields; no private provider selected.
        data=self.export();validate_export(data,configured)
        need(self.prefs()==configured and self.updates()==up and self.secure()==sec,"export preserves all local state");self.step("03-export")
        self.change_profile("Swipe distance","Shorter","Longer")
        self.change_profile("Multi-tap timing","More time between taps (+150 ms)","System timing")
        altered=self.prefs();check_profile(configured,altered,{"touch_sensitivity":"longer","tap_timing":"system"})
        self.select_import(self.export_name);self.expect(PKG,text="Replace gesture settings?")
        review=self.tree();detail=[n.get("text","") for n in review.iter("node") if n.get("package")==PKG and "This preset has 36 bindings, with 2 active" in n.get("text","") and "Active shortcuts in this preset:" in n.get("text","")]
        need(len(detail)==1 and "Left edge inward swipe: Back" in detail[0] and "Right edge inward swipe: Back" in detail[0],"actual explicit review")
        self.step("04-import-preview");self.click(PKG,text="Cancel")
        need(self.prefs()==altered,"cancelled review no changes");self.step("05-import-cancel")
        self.select_import(self.export_name);self.click(PKG,text="Replace bindings and tuning")
        deadline=time.monotonic()+10
        while time.monotonic()<deadline and self.prefs()!=configured:time.sleep(.2)
        need(self.prefs()==configured and self.secure()==sec and self.updates()==up,"applied exact restoral and protected fields");self.step("06-import-apply")
        # Test malformed selected file through DocumentsUI, not direct app prefs.
        bad=self.e/BAD;bad.write_bytes(data+b"master_enabled=false\n")
        need(BAD not in self.sh("ls","-1","/sdcard/Download").splitlines(),"fresh malformed fixture path")
        self.run("push",str(bad),"/sdcard/Download/"+BAD)
        need(self.run("exec-out","cat","/sdcard/Download/"+BAD)==bad.read_bytes(),"exact native selected malformed file bytes")
        self.select_import(BAD);self.expect(PKG,text="Import preset")
        # Wait the full normal provider acceptance budget; no review and no state mutation.
        until=time.monotonic()+27
        while time.monotonic()<until:
            r=self.tree();need(find(r,PKG,text="Replace gesture settings?") is None and self.prefs()==configured,"malformed input unexpectedly accepted")
        need(self.updates()==up and self.secure()==sec,"malformed retained protected state")
        # Actual recovery: the exact good selected file opens review again, then cancel.
        self.select_import(self.export_name);self.expect(PKG,text="Replace gesture settings?");self.click(PKG,text="Cancel")
        need(self.prefs()==configured,"good retry after rejected file preserves state on cancel")
        self.step("07-malformed-rejects-and-recovery")
        self.open();self.enable_service();self.verify_state("Service connected",2);self.step("08-connected-two-overlays")
        self.click(PKG,text="Enable all configured gestures");self.verify_state("Service connected. Gestures paused.",0)
        check_profile(configured,self.prefs(),{"master_enabled":"false"});self.step("09-paused-no-overlay")
        self.click(PKG,text="Enable all configured gestures");self.verify_state("Service connected",2)
        need(self.prefs()==configured,"resume exact settings");self.step("10-resumed-two-overlays")
        self.disable_service();self.verify_state("Service off. Enable Pixel Gesture in Android settings.",0)
        self.step("11-disconnected-no-overlay")
        self.enable_service();self.verify_state("Service connected",2);self.step("12-reconnected-two-overlays")
        self.disable_service();self.verify_state("Service off. Enable Pixel Gesture in Android settings.",0)
        need(self.prefs()==configured and inactive_accessibility(self.secure()) and self.updates()==up,"final protected state");self.persist("secure-final.json",json.dumps(self.secure()).encode())
        self.step("13-restored-off")
def main():
    p=argparse.ArgumentParser(description=__doc__);p.add_argument("--adb",required=True,type=pathlib.Path);p.add_argument("--owner-record",required=True,type=pathlib.Path);p.add_argument("--apk",required=True,type=pathlib.Path);p.add_argument("--ui-helper-receipt",required=True,type=pathlib.Path);p.add_argument("--evidence",required=True,type=pathlib.Path);a=p.parse_args()
    r=owner_record(a.owner_record);helper=json.loads(a.ui_helper_receipt.read_bytes());need(helper["package"]==UI.PKG and helper["runner"]==UI.RUNNER and helper["flag"]==1,"exact self-target helper")
    a.evidence.mkdir(mode=0o700,exist_ok=False);d=Device(a.adb.resolve(strict=True),r,a.evidence,helper)
    result={"schema":"pixelgesture-owned-native-smoke-v1","status":"HOLD","official_debug_artifact":18208356003,"apk":APK_SHA}
    try:
        d.preflight();d.install(a.apk);d.exercise();result["status"]="NATIVE_FOCUSED_SMOKE_ACTUAL_PASS"
    except (Exception,KeyboardInterrupt) as e:
        result["error_type"]=type(e).__name__;result["error"]=str(e)[:400]
        if d.installed:
            try:d.same();d.installed_sha();d.snap("terminal-hold")
            except Exception:pass
    finally:
        result["events"]=d.events;result["last_ui_dump"]=d.i;result["ui_helper_sha256"]=helper["apk_sha256"];result["ui_automation_flag"]=1
        result["signed_upgrade_or_hardware_acceptance"]=False
        # No cleanup of other processes/devices. Launcher is sole owner of the fresh QA AVD;
        # it tears it down only after sealing this terminal receipt. Exact install and boot guarded.
        d.persist("terminal.json",json.dumps(result,sort_keys=True,indent=2).encode()+b"\n")
        print(json.dumps(result,sort_keys=True))
    return 0 if result["status"].endswith("_PASS") else 1
if __name__=="__main__":raise SystemExit(main())
