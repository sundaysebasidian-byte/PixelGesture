#!/usr/bin/env python3
"""Single owned AOSP36 guest, exact v9 debug APK, lifecycle then fresh picker fixture."""
import contextlib,hashlib,importlib.util,json,os,pathlib,re,secrets,shlex,shutil,signal,socket,stat,subprocess,sys,time
import readiness

P=pathlib.Path(__file__).resolve().parent
PORT="5047";SERIAL="emulator-5554";PKG="com.pixelgesture.next"
def need(v,m):
    if not v:raise RuntimeError(m)
def load(name,path):
    s=importlib.util.spec_from_file_location(name,path);m=importlib.util.module_from_spec(s);s.loader.exec_module(m);return m
N=load("native",P/"native-smoke.py");D=load("darwin",P/"darwin-owner.py");IIMG=load("image",P/"image.py");UI=load("ui_parse",P/"ui-tree/parse.py")
def dump(p,x):p.write_text(json.dumps(x,sort_keys=True,indent=2)+"\n")
def sha(p):return hashlib.sha256(p.read_bytes()).hexdigest()
def run(argv,env=None,cwd=None,timeout=30,stdin=None,check=True):
    p=subprocess.run(argv,input=stdin,capture_output=True,env=env,cwd=cwd,timeout=timeout,check=check)
    need(len(p.stdout)+len(p.stderr)<32*1024*1024,"bounded command output")
    return p
def terminate_signal(sig, frame):
    raise RuntimeError("hosted controller interrupted by signal "+str(sig))
def main():
    rootrepo=pathlib.Path(os.environ["GITHUB_WORKSPACE"]).resolve(strict=True);tmp=pathlib.Path(os.environ["RUNNER_TEMP"]).resolve(strict=True)
    out=tmp/"pixelgesture-native-results";need(out.is_dir() and not out.is_symlink() and (out/"official-source-intake.json").is_file() and (out/"installed-image-receipt.json").is_file(),"actual prerequisite receipts")
    helper=tmp/"pixelgesture-qa-ui-helper";helper_apk=helper/"qa-ui.apk"
    producer=json.loads((P/"producer.json").read_bytes());apkdir=tmp/"pixelgesture-native-artifact";apk=apkdir/"app-debug.apk"
    sdk=pathlib.Path(os.environ["ANDROID_HOME"]).resolve(strict=True);adb=sdk/"platform-tools/adb";emu=sdk/"emulator/emulator";bt=sdk/"build-tools/33.0.2"
    terminal={"schema":"pixelgesture-native-v9-integrated-actual-v1","status":"HOLD","producer":producer["source"],"debug_artifact":18208356003,"debug_sha256":N.APK_SHA,"native":False,"picker":False,"signed_upgrade":False,"cleanup":False}
    proc=adb_proc=None;emu_owner=adb_owner=None;root=None;owner=None;boot=None
    oldhandlers={s:signal.signal(s,terminate_signal) for s in (signal.SIGTERM,signal.SIGINT)}
    try:
        h=json.loads((helper/"receipt.json").read_bytes());need(h["schema"]=="pixelgesture-public-sdk-ui-tree-helper-v1" and h["package"]==UI.PKG and h["runner"]==UI.RUNNER and h["flag"]==1 and h["sdk_jar_route"] in ("installed_exact_official_jar","downloaded_exact_pinned_official_jar") and h["synthetic_key_removed"] is True and h["product_apk_changed"] is False,"exact separately built self-target QA helper")
        need(helper.is_dir() and not helper.is_symlink() and set(x.name for x in helper.iterdir())=={"qa-ui.apk","receipt.json"} and helper_apk.is_file() and not helper_apk.is_symlink() and helper_apk.stat().st_size==h["apk_bytes"] and sha(helper_apk)==h["apk_sha256"],"exact QA-only helper APK custody")
        need(h["source_sha256"]==sha(P/"ui-tree/UiTreeInstrumentation.java") and h["manifest_sha256"]==sha(P/"ui-tree/AndroidManifest.xml"),"exact reviewed QA source binding")
        (out/"qa-ui-tree-helper.json").write_bytes((helper/"receipt.json").read_bytes())
        D.verify_scope(emu,out);hv=json.loads((out/"hvf-preflight.json").read_bytes());D.check_accel(hv["acceleration"]);need(hv["permission_mutation"] is hv["linux_KVM_route_reused"] is False,"actual prior readonly HVF gate, no KVM route")
        need(apkdir.is_dir() and not apkdir.is_symlink() and list(apkdir.iterdir())==[apk] and apk.is_file() and not apk.is_symlink() and apk.stat().st_size==N.APK_LEN and sha(apk)==N.APK_SHA,"exact downloaded producer debug APK")
        I=load("release_intake",rootrepo/"tools/release-intake.py")
        info=I.inspect_apk(apk,bt/"aapt2",bt/"zipalign",(9,"0.7.1"),True);need(info==producer["debug_apk"],"real Android APK semantic identity")
        cert=run([str(bt/"apksigner"),"verify","--verbose","--print-certs",str(apk)],timeout=20).stdout.decode()
        need(re.findall(r"(?m)^Signer #1 certificate SHA-256 digest: ([0-9a-f]{64})$",cert)==[producer["debug_cert_sha256"]] and "Verified using v2 scheme (APK Signature Scheme v2): true" in cert,"actual same immutable debug cert")
        (out/"actual-debug-apk-cert.log").write_text(cert);dump(out/"actual-debug-apk-inspection.json",info)
        D.check_empty(D.listeners(out));need(not D.process_marker_census(),"fresh private ADB/emulator ports and no foreign marker")
        avd="pixelgesture-qa-"+secrets.token_hex(8);root=tmp/avd;root.mkdir(mode=0o700,exist_ok=False)
        env=dict(os.environ);env.update(ANDROID_USER_HOME=str(root/"android-user"),ANDROID_EMULATOR_HOME=str(root/"emulator-home"),
          ANDROID_AVD_HOME=str(root/"avds"),ANDROID_ADB_SERVER_PORT=PORT,ADB_MDNS_AUTO_CONNECT="",ANDROID_SERIAL=SERIAL)
        for k in ("ANDROID_USER_HOME","ANDROID_EMULATOR_HOME","ANDROID_AVD_HOME"):pathlib.Path(env[k]).mkdir(mode=0o700)
        # Strip any unrelated remote/alternate adb server override. All commands use the own port.
        env.pop("ADB_SERVER_SOCKET",None);env.pop("ANDROID_ADB_SERVER_ADDRESS",None)
        a=lambda *x,**kw:run([str(adb),"-P",PORT,*x],env=env,cwd=root,**kw).stdout
        avdm_path=shutil.which("avdmanager");need(avdm_path is not None,"official SDK avdmanager on configured PATH")
        avdm=pathlib.Path(avdm_path).resolve(strict=True)
        need(avdm.is_file() and avdm.is_relative_to(sdk/"cmdline-tools") and adb.is_file() and emu.is_file(),"official SDK tools resolved")
        create=run([str(avdm),"create","avd","-n",avd,"-k","system-images;android-36;default;x86_64","-p",str(root/"avds"/(avd+".avd"))],env=env,cwd=root,stdin=b"no\n",timeout=90,check=False)
        (out/"avd-create.log").write_bytes(create.stdout+create.stderr);need(create.returncode==0,"official fresh AVD create")
        dump(out/"fresh-modern-avd-prelaunch.json",IIMG.fresh_avd(root,avd))
        free=shutil.disk_usage(tmp).free;dump(out/"hvf-launch-capacity.json",{"free_bytes":free,"guest_memory_mib":3072,"guest_cores":2});need(free>=8*1024**3,"credible free space at actual isolated launch")
        # Actual read-only accelerated route only; never attempt any host permission change.
        hvf=D.result_text(D.command([emu,"-accel-check"],timeout=30));dump(out/"hvf-immediately-before-launch.json",hvf);D.check_accel(hvf)
        D.check_empty(D.listeners(out));need(not D.process_marker_census(),"actual fresh owned ports immediately before start")
        with (out/"adb-server.log").open("xb") as log:
            adb_proc=subprocess.Popen([str(adb),"-P",PORT,"--one-device","pixelgesture-isolated-no-usb","server","nodaemon"],env=env,cwd=root,stdout=log,stderr=subprocess.STDOUT,stdin=subprocess.DEVNULL,start_new_session=True)
        adb_owner=D.child_owned(adb_proc,os.getuid(),os.getpid());D.wait_ports(adb_proc,adb_owner,out,timeout=20)
        before=a("devices","-l").decode();(out/"adb-before.txt").write_text(before)
        need(not [x for x in before.splitlines()[1:] if x.strip()],"fresh isolated ADB server no device")
        eargs=[str(emu),"-avd",avd,"-port","5554","-no-window","-no-audio","-no-snapshot","-wipe-data","-gpu","swiftshader","-accel","on","-cores","2","-memory","3072","-no-boot-anim","-no-metrics","-camera-back","none","-camera-front","none"]
        with (out/"emulator-console.log").open("xb") as log:
            proc=subprocess.Popen(eargs,env=env,cwd=root,stdout=log,stderr=subprocess.STDOUT,stdin=subprocess.DEVNULL,start_new_session=True)
        emu_owner=D.child_owned(proc,os.getuid(),os.getpid());D.wait_ports(proc,emu_owner,out,adb_owner,timeout=45);ports=D.listeners(out);D.bind_listeners(ports,D.census(),adb_owner,emu_owner)
        owner={"schema":"pixelgesture-owned-avd-darwin-v1","avd":avd,"pid":proc.pid,"leader":emu_owner,"adb_leader":adb_owner,"serial":SERIAL,"root":str(root),"api":36,"abi":"x86_64","image":"system-images;android-36;default;x86_64"}
        group_rows=D.census();D.bind_listeners(ports,group_rows,adb_owner,emu_owner)
        dump(out/"owner-record.json",owner);dump(out/"owned-host-start.json",{"adb":adb_owner,"emulator":emu_owner,"listeners":ports,"permission_mutation":False,"linux_KVM_route_reused":False,"guest_memory_mib":3072,"adb_members":D.same_leader(group_rows,adb_owner),"emulator_members":D.same_leader(group_rows,emu_owner)});N.process_alive(owner)
        # The previously independently reviewed readiness functions call adb with
        # the explicit owned port; set isolated process environment for them too.
        saved=dict(os.environ);os.environ.clear();os.environ.update(env)
        try:
            with (out/"guest-readiness.txt").open("x") as f:
                with contextlib.redirect_stdout(f):readiness.wait_ready(str(adb),SERIAL,int(PORT),840,proc.pid)
            N.process_alive(owner);D.bind_listeners(D.listeners(out),D.census(),adb_owner,emu_owner)
            readiness.check_guest_ui(str(adb),SERIAL,int(PORT),out/"neutral-settings.txt","com.android.launcher3")
        finally:os.environ.clear();os.environ.update(saved)
        N.process_alive(owner);D.bind_listeners(D.listeners(out),D.census(),adb_owner,emu_owner)
        need(a("-s",SERIAL,"emu","avd","name").decode().splitlines()[0]==avd,"actual owner AVD post-neutral")
        boot=a("-s",SERIAL,"shell","cat","/proc/sys/kernel/random/boot_id").decode().strip()
        sys_pid=a("-s",SERIAL,"shell","pidof","system_server").decode().strip()
        need(re.fullmatch(r"[0-9a-f-]{36}",boot) and re.fullmatch(r"\d+",sys_pid),"actual neutral guest identity")
        dump(out/"neutral-pass.json",{"boot":boot,"system_server":sys_pid,"owner":owner,"stock_settings_and_launcher":True})
        need(not a("-s",SERIAL,"shell","pm","list","packages",UI.PKG).strip(),"fresh no UI QA helper")
        need(a("-s",SERIAL,"install",str(helper_apk),timeout=60).decode().strip()=="Success","actual self-target helper installed")
        def same_helper():
            paths=a("-s",SERIAL,"shell","pm","path",UI.PKG).decode().strip();need(paths.startswith("package:/data/app/") and paths.endswith("/base.apk") and "\n" not in paths and a("-s",SERIAL,"shell","sha256sum",paths[8:]).decode().split()[0]==h["apk_sha256"],"actual exact separately owned UI helper")
            names=a("-s",SERIAL,"shell","pm","list","instrumentation",UI.PKG).decode().strip();need(names=="instrumentation:"+UI.RUNNER+" (target="+UI.PKG+")","actual self-target only instrumentation registered")
            return names
        actual_helper=same_helper();dump(out/"qa-ui-tree-installed.json",{"package":UI.PKG,"apk_sha256":h["apk_sha256"],"instrumentation":actual_helper,"boot":boot})
        result=D.run_owned_child([sys.executable,"-B",str(P/"native-smoke.py"),"--adb",str(adb),"--owner-record",str(out/"owner-record.json"),"--apk",str(apk),"--ui-helper-receipt",str(helper/"receipt.json"),"--evidence",str(out/"lifecycle")],env,root,1080,out/"native-driver-console.log",out,adb_owner,emu_owner)
        d=json.loads((out/"lifecycle/terminal.json").read_bytes());need(result==0 and d["status"]=="NATIVE_FOCUSED_SMOKE_ACTUAL_PASS" and len(d["events"])==13,"actual native lifecycle full terminal")
        terminal["native"]=True
        same_helper();need(a("-s",SERIAL,"uninstall",UI.PKG,timeout=35).decode().strip()=="Success" and not a("-s",SERIAL,"shell","pm","list","packages",UI.PKG).strip(),"exact owned UI helper removed before unchanged picker")
        dump(out/"qa-ui-tree-cleanup.json",{"package":UI.PKG,"apk_sha256":h["apk_sha256"],"removed":True,"before_historical_picker":True,"boot":boot})
        # Fresh independent app-target picker fixture, on same owned stock guest.
        # Only uninstall the exact installed reviewed test package, never legacy/user apps.
        N.process_alive(owner);need(a("-s",SERIAL,"shell","cat","/proc/sys/kernel/random/boot_id").decode().strip()==boot and a("-s",SERIAL,"shell","pidof","system_server").decode().strip()==sys_pid,"same guest after lifecycle")
        path=a("-s",SERIAL,"shell","pm","path",PKG).decode().strip()
        need(path.startswith("package:/data/app/") and path.endswith("/base.apk") and "\n" not in path and a("-s",SERIAL,"shell","sha256sum",path[8:]).decode().split()[0]==N.APK_SHA,"exact owned APK before uninstall")
        need(a("-s",SERIAL,"shell","settings","get","secure","enabled_accessibility_services").decode().strip() in ("null",""),"native service disabled before fixture reset")
        need(a("-s",SERIAL,"uninstall",PKG,timeout=35).decode().strip()=="Success","owned one app uninstall")
        need(not a("-s",SERIAL,"shell","pm","list","packages",PKG).strip() and not a("-s",SERIAL,"shell","pm","list","packages","com.pixelgesture").strip(),"exact fresh picker fixture")
        need(a("-s",SERIAL,"install",str(apk),timeout=90).decode().strip()=="Success","actual independent fresh debug install")
        fresh=a("-s",SERIAL,"shell","pm","path",PKG).decode().strip()
        need(fresh.startswith("package:/data/app/") and fresh.endswith("/base.apk") and "\n" not in fresh and a("-s",SERIAL,"shell","sha256sum",fresh[8:]).decode().split()[0]==N.APK_SHA,"exact fresh picker APK")
        # The unchanged original picker script lacks a -P arg, so pass a
        # private executable shim whose only operation is the exact ADB port.
        shim=root/"owned-adb";shim.write_text("#!/bin/sh\nexec "+shlex.quote(str(adb))+" -P "+PORT+' "$@"\n');shim.chmod(0o700)
        picker=D.run_owned_child([sys.executable,"-B",str(rootrepo/"tools/settings-smoke.py"),"--adb",str(shim),"--serial",SERIAL,"--package",PKG,"--isolated-test-avd","--evidence",str(out/"picker")],env,root,300,out/"picker-console.log",out,adb_owner,emu_owner)
        need(picker==0 and len([x for x in (out/"picker-console.log").read_text().splitlines() if x.startswith("PASS ")])==8,"actual eight historical picker checks")
        terminal["picker"]=True
        need(a("-s",SERIAL,"shell","cat","/proc/sys/kernel/random/boot_id").decode().strip()==boot and a("-s",SERIAL,"shell","pidof","system_server").decode().strip()==sys_pid,"same guest final picker")
        png=a("-s",SERIAL,"exec-out","screencap","-p");(out/"picker-final.png").write_bytes(png)
        terminal.update(boot=boot,system_server=sys_pid)
    except Exception as e:
        terminal["error_type"]=type(e).__name__;terminal["error"]=str(e)[:500]
        if isinstance(e,subprocess.TimeoutExpired):
            stdout=e.stdout or b"";stderr=e.stderr or b""
            if isinstance(stdout,str):stdout=stdout.encode()
            if isinstance(stderr,str):stderr=stderr.encode()
            (out/"timed-command-partial.log").write_bytes((stdout+stderr)[:8*1024*1024])
    finally:
        if proc is not None and owner is not None and proc.poll() is None:
            try:
                N.process_alive(owner)
                if boot is not None and a("-s",SERIAL,"emu","avd","name",timeout=10).decode().splitlines()[0]==owner["avd"] and a("-s",SERIAL,"shell","cat","/proc/sys/kernel/random/boot_id",timeout=10).decode().strip()==boot:
                    (out/"owned-terminal-logcat.txt").write_bytes(a("-s",SERIAL,"shell","logcat","-d","-t","1200","-v","threadtime","-s","AndroidRuntime","ActivityTaskManager","AccessibilityManagerService","WindowManager",timeout=15))
                    if not terminal["native"] or not terminal["picker"]:(out/"owned-terminal-hold.png").write_bytes(a("-s",SERIAL,"exec-out","screencap","-p",timeout=15))
            except Exception as e:terminal["diagnostic_error_type"]=type(e).__name__
        failures=[];statuses={}
        for name,child,identity in (("emulator",proc,emu_owner),("adb",adb_proc,adb_owner)):
            try:statuses[name]=D.stop_owned(child,identity)
            except Exception as e:failures.append(name+":"+type(e).__name__)
        closed=False;ports=None;markers=None;remaining=[];launched=[c.pid for c in (proc,adb_proc) if c is not None]
        until=time.monotonic()+12
        while time.monotonic()<until:
            try:
                rows=D.census();ports=D.listeners(out);markers=D.process_marker_census();remaining=[p["pid"] for p in rows.values() if p["pgid"] in launched];D.stop_proof(ports,rows,(emu_owner,adb_owner),markers,launched);closed=True;break
            except Exception:time.sleep(.5)
        # A preflight failure with no created process is not a native cleanup pass.
        terminal["cleanup"]=closed and not failures and proc is not None and adb_proc is not None
        dump(out/"owned-emulator-cleanup.json",{"schema":"pixelgesture-darwin-owned-stop-v1","group":proc.pid if proc is not None else None,"emulator":emu_owner,"adb":adb_owner,"child_statuses":statuses,"ports_after":ports,"remaining":remaining,"marker_pids_after":markers,"closed":closed,"permission_mutation":False,"failures":failures})
        if terminal["native"] and terminal["picker"] and terminal["cleanup"] and "error" not in terminal:terminal["status"]="PIXELGESTURE_V9_NATIVE_ACTUAL_PASS"
        dump(out/"terminal.json",terminal);print(json.dumps(terminal,sort_keys=True))
        for sig,handler in oldhandlers.items():signal.signal(sig,handler)
    return 0 if terminal["status"].endswith("_PASS") else 1
if __name__=="__main__":raise SystemExit(main())
