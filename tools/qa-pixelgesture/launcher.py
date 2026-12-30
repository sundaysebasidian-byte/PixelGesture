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
N=load("native",P/"native-smoke.py");K=load("kvm",P/"kvm-preflight.py");IIMG=load("image",P/"image.py");KL=load("kvm_lease",P/"kvm-lease.py");UI=load("ui_parse",P/"ui-tree/parse.py")
def dump(p,x):p.write_text(json.dumps(x,sort_keys=True,indent=2)+"\n")
def sha(p):return hashlib.sha256(p.read_bytes()).hexdigest()
def startticks(pid):
    p=pathlib.Path("/proc")/str(pid);v=(p/"stat").read_text().rsplit(")",1)[1].split()
    need(p.stat().st_uid==os.getuid(),"same UID process")
    return v[19]
def group_members(group):
    rows=[]
    for p in pathlib.Path("/proc").iterdir():
        if not p.name.isdecimal():continue
        try:
            v=(p/"stat").read_text().rsplit(")",1)[1].split()
            if int(v[2])==group:
                rows.append({"pid":int(p.name),"uid":p.stat().st_uid,"session":int(v[3]),"start_ticks":v[19],"state":v[0]})
        except (OSError,ValueError,IndexError):continue
    return rows
def owned_group(group,start):
    rows=group_members(group);need(all(x["uid"]==os.getuid() and x["session"]==group and int(x["start_ticks"])>=int(start) for x in rows),"all members of new owned session")
    return rows
def stop_group(proc,start):
    rows=owned_group(proc.pid,start)
    # This group was created with start_new_session by this process only.
    if rows:
        try:os.killpg(proc.pid,signal.SIGTERM)
        except ProcessLookupError:pass
    try:proc.wait(timeout=20)
    except subprocess.TimeoutExpired:pass
    deadline=time.monotonic()+8
    while time.monotonic()<deadline and any(x["state"]!="Z" for x in owned_group(proc.pid,start)):time.sleep(.2)
    live=[x for x in owned_group(proc.pid,start) if x["state"]!="Z"]
    if live:
        os.killpg(proc.pid,signal.SIGKILL)
        try:proc.wait(timeout=10)
        except subprocess.TimeoutExpired:pass
    need(not [x for x in owned_group(proc.pid,start) if x["state"]!="Z"],"owned emulator group stopped")
    return {"group":proc.pid,"start_ticks":start,"remaining":group_members(proc.pid),"exit":proc.poll()}
def port_unused(port):
    with socket.socket() as s:
        s.settimeout(.5);return s.connect_ex(("127.0.0.1",port))!=0
def run(argv,env=None,cwd=None,timeout=30,stdin=None,check=True):
    p=subprocess.run(argv,input=stdin,capture_output=True,env=env,cwd=cwd,timeout=timeout,check=check)
    need(len(p.stdout)+len(p.stderr)<32*1024*1024,"bounded command output")
    return p
def grant_then_spawn(grant,probe,record,start,clock=time.monotonic_ns):
    # Exactly one call to grant, no retry or alternate identity. A failure
    # after the grant cannot start the guest; the workflow's always restore owns cleanup.
    grant();completed=clock();actual=probe();record(actual)
    need(actual.get("status")=="KVM_EFFECTIVE_CAPABILITY_ACTUAL_PASS" and actual.get("api")==12,"actual immediate postgrant effective KVM")
    elapsed=clock()-completed;need(0<=elapsed<=2_000_000_000,"bounded grant-to-actual-emulator spawn interval")
    return start(),{"schema":"pixelgesture-sole-late-KVM-launch-v1","grant_calls":1,"actual_immediate_api":12,"postgrant_to_spawn_ns":elapsed,"max_ns":2_000_000_000,"before_any_emulator_process":True,"no_regrant":True}
def main():
    rootrepo=pathlib.Path(os.environ["GITHUB_WORKSPACE"]).resolve(strict=True);tmp=pathlib.Path(os.environ["RUNNER_TEMP"]).resolve(strict=True)
    out=tmp/"pixelgesture-native-results";need(out.is_dir() and not out.is_symlink() and (out/"official-source-intake.json").is_file() and (out/"installed-image-receipt.json").is_file(),"actual prerequisite receipts")
    helper=tmp/"pixelgesture-qa-ui-helper";helper_apk=helper/"qa-ui.apk"
    producer=json.loads((P/"producer.json").read_bytes());apkdir=tmp/"pixelgesture-native-artifact";apk=apkdir/"app-debug.apk"
    sdk=pathlib.Path(os.environ["ANDROID_HOME"]).resolve(strict=True);adb=sdk/"platform-tools/adb";emu=sdk/"emulator/emulator";bt=sdk/"build-tools/33.0.2"
    terminal={"schema":"pixelgesture-native-v9-integrated-actual-v1","status":"HOLD","producer":producer["source"],"debug_artifact":18208356003,"debug_sha256":N.APK_SHA,"native":False,"picker":False,"signed_upgrade":False,"cleanup":False}
    proc=None;start=None;server=False;root=None
    try:
        h=json.loads((helper/"receipt.json").read_bytes());need(h["schema"]=="pixelgesture-public-sdk-ui-tree-helper-v1" and h["package"]==UI.PKG and h["runner"]==UI.RUNNER and h["flag"]==1 and h["sdk_jar_route"] in ("installed_exact_official_jar","downloaded_exact_pinned_official_jar") and h["synthetic_key_removed"] is True and h["product_apk_changed"] is False,"exact separately built self-target QA helper")
        need(helper.is_dir() and not helper.is_symlink() and set(x.name for x in helper.iterdir())=={"qa-ui.apk","receipt.json"} and helper_apk.is_file() and not helper_apk.is_symlink() and helper_apk.stat().st_size==h["apk_bytes"] and sha(helper_apk)==h["apk_sha256"],"exact QA-only helper APK custody")
        need(h["source_sha256"]==sha(P/"ui-tree/UiTreeInstrumentation.java") and h["manifest_sha256"]==sha(P/"ui-tree/AndroidManifest.xml"),"exact reviewed QA source binding")
        (out/"qa-ui-tree-helper.json").write_bytes((helper/"receipt.json").read_bytes())
        need((out/"kvm-pre-sdk-readonly.json").is_file() and not (out/"kvm-lease").exists(),"initial readonly host preflight, no early ACL mutation")
        need(apkdir.is_dir() and not apkdir.is_symlink() and list(apkdir.iterdir())==[apk] and apk.is_file() and not apk.is_symlink() and apk.stat().st_size==N.APK_LEN and sha(apk)==N.APK_SHA,"exact downloaded producer debug APK")
        I=load("release_intake",rootrepo/"tools/release-intake.py")
        info=I.inspect_apk(apk,bt/"aapt2",bt/"zipalign",(9,"0.7.1"),True);need(info==producer["debug_apk"],"real Android APK semantic identity")
        cert=run([str(bt/"apksigner"),"verify","--verbose","--print-certs",str(apk)],timeout=20).stdout.decode()
        need(re.findall(r"(?m)^Signer #1 certificate SHA-256 digest: ([0-9a-f]{64})$",cert)==[producer["debug_cert_sha256"]] and "Verified using v2 scheme (APK Signature Scheme v2): true" in cert,"actual same immutable debug cert")
        (out/"actual-debug-apk-cert.log").write_text(cert);dump(out/"actual-debug-apk-inspection.json",info)
        need(all(port_unused(p) for p in (int(PORT),5554,5555)),"fresh private ADB and emulator ports")
        avd="pixelgesture-qa-"+secrets.token_hex(8);root=tmp/avd;root.mkdir(mode=0o700,exist_ok=False)
        env=dict(os.environ);env.update(ANDROID_USER_HOME=str(root/"android-user"),ANDROID_EMULATOR_HOME=str(root/"emulator-home"),
          ANDROID_AVD_HOME=str(root/"avds"),ANDROID_ADB_SERVER_PORT=PORT,ADB_MDNS_AUTO_CONNECT="",ANDROID_SERIAL=SERIAL)
        for k in ("ANDROID_USER_HOME","ANDROID_EMULATOR_HOME","ANDROID_AVD_HOME"):pathlib.Path(env[k]).mkdir(mode=0o700)
        # Strip any unrelated remote/alternate adb server override. All commands use the own port.
        env.pop("ADB_SERVER_SOCKET",None);env.pop("ANDROID_ADB_SERVER_ADDRESS",None)
        a=lambda *x,**kw:run([str(adb),"-P",PORT,*x],env=env,cwd=root,**kw).stdout
        server=True;before=a("devices","-l").decode()
        (out/"adb-before.txt").write_text(before)
        need(not [x for x in before.splitlines()[1:] if x.strip()],"fresh isolated ADB server no device")
        avdm_path=shutil.which("avdmanager");need(avdm_path is not None,"official SDK avdmanager on configured PATH")
        avdm=pathlib.Path(avdm_path).resolve(strict=True)
        need(avdm.is_file() and avdm.is_relative_to(sdk/"cmdline-tools") and adb.is_file() and emu.is_file(),"official SDK tools resolved")
        create=run([str(avdm),"create","avd","-n",avd,"-k","system-images;android-36;default;x86_64","-p",str(root/"avds"/(avd+".avd"))],env=env,cwd=root,stdin=b"no\n",timeout=90,check=False)
        (out/"avd-create.log").write_bytes(create.stdout+create.stderr);need(create.returncode==0,"official fresh AVD create")
        dump(out/"fresh-modern-avd-prelaunch.json",IIMG.fresh_avd(root,avd))
        eargs=[str(emu),"-avd",avd,"-port","5554","-no-window","-no-audio","-no-snapshot","-wipe-data","-gpu","swiftshader_indirect","-accel","on","-cores","2","-memory","3072","-no-boot-anim"]
        with (out/"emulator-console.log").open("xb") as log:
            def sole_grant():
                with (out/"kvm-lease-grant-console.log").open("x") as g:
                    with contextlib.redirect_stdout(g):KL.grant_for_launch(out)
            proc,timing=grant_then_spawn(sole_grant,K.probe,lambda actual:dump(out/"kvm-immediate-before-launch.json",actual),lambda:subprocess.Popen(eargs,env=env,cwd=root,stdout=log,stderr=subprocess.STDOUT,start_new_session=True))
        start=startticks(proc.pid)
        dump(out/"kvm-launch-timing.json",timing)
        need(os.getpgid(proc.pid)==proc.pid and os.getsid(proc.pid)==proc.pid,"new isolated emulator process group")
        owner={"schema":"pixelgesture-owned-avd-v1","avd":avd,"pid":proc.pid,"start_ticks":start,"serial":SERIAL,"root":str(root),"api":36,"abi":"x86_64","image":"system-images;android-36;default;x86_64"}
        dump(out/"owner-record.json",owner);N.process_alive(owner)
        # The previously independently reviewed readiness functions call adb with
        # the explicit owned port; set isolated process environment for them too.
        saved=dict(os.environ);os.environ.clear();os.environ.update(env)
        try:
            with (out/"guest-readiness.txt").open("x") as f:
                with contextlib.redirect_stdout(f):readiness.wait_ready(str(adb),SERIAL,int(PORT),840,proc.pid)
            N.process_alive(owner)
            readiness.check_guest_ui(str(adb),SERIAL,int(PORT),out/"neutral-settings.txt","com.android.launcher3")
        finally:os.environ.clear();os.environ.update(saved)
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
        result=run([sys.executable,"-B",str(P/"native-smoke.py"),"--adb",str(adb),"--owner-record",str(out/"owner-record.json"),"--apk",str(apk),"--ui-helper-receipt",str(helper/"receipt.json"),"--evidence",str(out/"lifecycle")],env=env,cwd=root,timeout=1080,check=False)
        (out/"native-driver-console.log").write_bytes(result.stdout+result.stderr)
        d=json.loads((out/"lifecycle/terminal.json").read_bytes());need(result.returncode==0 and d["status"]=="NATIVE_FOCUSED_SMOKE_ACTUAL_PASS" and len(d["events"])==13,"actual native lifecycle full terminal")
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
        picker=run([sys.executable,"-B",str(rootrepo/"tools/settings-smoke.py"),"--adb",str(shim),"--serial",SERIAL,"--package",PKG,"--isolated-test-avd","--evidence",str(out/"picker")],env=env,cwd=root,timeout=300,check=False)
        (out/"picker-console.log").write_bytes(picker.stdout+picker.stderr)
        need(picker.returncode==0 and len([x for x in picker.stdout.decode().splitlines() if x.startswith("PASS ")])==8,"actual eight historical picker checks")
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
        if proc is not None and start is not None:
            try:
                if proc.poll() is None:
                    N.process_alive(owner)
                    if a("-s",SERIAL,"emu","avd","name",timeout=10).decode().splitlines()[0]==owner["avd"]:
                        # Same owned synthetic guest only. No credentials or user apps.
                        if "boot" in locals() and a("-s",SERIAL,"shell","cat","/proc/sys/kernel/random/boot_id",timeout=10).decode().strip()==boot:
                            (out/"owned-terminal-logcat.txt").write_bytes(a("-s",SERIAL,"shell","logcat","-d","-t","1200","-v","threadtime","-s","AndroidRuntime","ActivityTaskManager","AccessibilityManagerService","WindowManager",timeout=15))
                            if not terminal["native"] or not terminal["picker"]:
                                (out/"owned-terminal-hold.png").write_bytes(a("-s",SERIAL,"exec-out","screencap","-p",timeout=15))
            except Exception as e:terminal["diagnostic_error_type"]=type(e).__name__
            try:
                if proc.poll() is None:
                    N.process_alive(owner)
                    # Graceful only on same exact guest, then owned group stop.
                    if a("-s",SERIAL,"emu","avd","name",timeout=10).decode().splitlines()[0]==owner["avd"]:
                        a("-s",SERIAL,"emu","kill",timeout=10)
            except Exception as e:terminal["graceful_stop_type"]=type(e).__name__
            try:dump(out/"owned-emulator-cleanup.json",stop_group(proc,start));terminal["cleanup"]=True
            except Exception as e:terminal["cleanup_error_type"]=type(e).__name__
        if server:
            try:
                # Port lifetime is exclusively the one we created after fresh absence.
                a("kill-server",timeout=10)
                need(port_unused(int(PORT)),"owned adb stopped")
            except Exception:terminal["cleanup"]=False;terminal["adb_cleanup_hold"]=True
        if terminal["native"] and terminal["picker"] and terminal["cleanup"] and "error" not in terminal:terminal["status"]="PIXELGESTURE_V9_NATIVE_ACTUAL_PASS"
        dump(out/"terminal.json",terminal);print(json.dumps(terminal,sort_keys=True))
    return 0 if terminal["status"].endswith("_PASS") else 1
if __name__=="__main__":raise SystemExit(main())
