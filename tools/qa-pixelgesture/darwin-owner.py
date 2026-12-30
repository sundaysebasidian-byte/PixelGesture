"""Exact standard GitHub Intel Darwin owned host, no permission mutation.
Process/listener parser and direct child ownership sourced from the previously
verified user-owned Weave hosted HVF controller; PixelGesture-specific ports only.
"""
import argparse,hashlib,importlib.util,json,os,pathlib,re,shlex,shutil,signal,socket,subprocess,sys,time
from pathlib import Path
PORTS=(5047,5554,5555);SERIAL="emulator-5554";GIB=1024**3;PS="/bin/ps";LSOF="/usr/sbin/lsof"
def need(ok, reason):
    if not ok:
        raise RuntimeError(reason)


def encoded(obj):
    return json.dumps(obj, sort_keys=True, separators=(",", ":")).encode()


def save(path, obj):
    with path.open("xb") as f:
        f.write(encoded(obj) + b"\n")


def command(args, timeout=15):
    return subprocess.run(list(map(str, args)), capture_output=True, timeout=timeout,
                          env=os.environ | {"LC_ALL": "C"}, text=True,
                          errors="strict")


def result_text(r):
    return {"exit": r.returncode, "stdout": r.stdout, "stderr": r.stderr}


def parse_ps(raw):
    """Only five explicit identity fields, no foreign process command lines."""
    rows = {}
    for value in raw.splitlines():
        parts = value.split(maxsplit=4)
        need(len(parts) == 5 and all(v.isascii() and v.isdecimal() for v in parts[:4]),
             "unreadable process identity")
        pid, ppid, pgid, uid = map(int, parts[:4])
        born = " ".join(parts[4].split())
        need(pid >= 0 and pgid >= 0 and pid not in rows and
             re.fullmatch(r"[A-Z][a-z]{2} [A-Z][a-z]{2} [0-9]{1,2} [0-9]{2}:[0-9]{2}:[0-9]{2} [0-9]{4}", born),
             "invalid/repeated process identity")
        rows[pid] = {"pid": pid, "ppid": ppid, "pgid": pgid, "uid": uid, "birth": born}
    need(rows, "empty process census")
    return rows


def census():
    r = command([PS, "-A", "-o", "pid=,ppid=,pgid=,uid=,lstart="])
    need(r.returncode == 0 and not r.stderr.strip(), "process census failed")
    return parse_ps(r.stdout)


def process_marker_census():
    result = command([PS, "-Aww", "-o", "pid=,comm="])
    need(result.returncode == 0 and not result.stderr.strip(), "process command census failed")
    ids = []
    for line in result.stdout.splitlines():
        fields = line.split(maxsplit=1)
        need(len(fields) == 2 and fields[0].isdigit(), "invalid process command record")
        executable = Path(fields[1].strip()).name.lower()
        if re.fullmatch(r"(?:adb|emulator(?:64-x86)?|qemu-system-[a-z0-9_-]+|crashpad_handler)", executable):
            ids.append(int(fields[0]))
    return sorted(ids)


def parse_lsof(exit_code, raw, stderr):
    if exit_code == 1 and not raw.strip() and not stderr.strip():
        return []
    need(exit_code == 0 and not stderr.strip(), "unreadable listener census")
    # Explicit -Fpf gives the same process/file grammar on Darwin lsof 4.91
    # (which emits an f field even for -Fp) and newer lsof releases.
    need(raw.endswith("\n") and len(raw) <= 65536, "invalid listener field framing")
    groups={}; pid=None
    for row in raw[:-1].split("\n"):
        if re.fullmatch(r"p[1-9][0-9]*",row):
            need(pid is None or groups[pid],"listener process without descriptor")
            pid=int(row[1:])
            need(pid not in groups,"repeated listener process identity")
            groups[pid]=set()
        elif re.fullmatch(r"f(?:0|[1-9][0-9]*)",row):
            need(pid is not None,"listener descriptor without process")
            fd=int(row[1:])
            need(fd not in groups[pid],"repeated listener descriptor")
            groups[pid].add(fd)
        else:raise RuntimeError("unexpected lsof listener identity")
    need(groups and pid is not None and groups[pid],"listener process without descriptor")
    return sorted(groups)


def listener_query(port):
    need(type(port) is int and 1 <= port <= 65535,"invalid listener port")
    return command([LSOF, "-nP", "-a", f"-iTCP:{port}", "-sTCP:LISTEN", "-Fpf"])


def listeners(result):
    records = {}
    for port in PORTS:
        r = listener_query(port)
        try:records[str(port)] = parse_lsof(r.returncode, r.stdout, r.stderr)
        except RuntimeError:
            # Only filtered fixed-port field output, not foreign command lines.
            # Keep first failure in bounded evidence; never silently skip fields.
            failure=result/"listener-census-first-RED.json"
            if not failure.exists():
                raw=result_text(r)
                save(failure,{"port":port,"exit":raw["exit"],
                    "stdout":raw["stdout"][:65536],"stderr":raw["stderr"][:65536],
                    "stdout_bytes":len(raw["stdout"].encode()),"stderr_bytes":len(raw["stderr"].encode())})
            raise
    return records


def probe_listener_contract(result):
    """Exercise actual host tool against our own ephemeral loopback socket."""
    with socket.socket(socket.AF_INET,socket.SOCK_STREAM) as sock:
        sock.bind(("127.0.0.1",0));sock.listen(1)
        port=sock.getsockname()[1]
        raw=result_text(listener_query(port))
        save(result/"listener-probe.json",{"port":port,"pid":os.getpid(),"uid":os.getuid(),
             "query":"-nP -a -iTCP:<port> -sTCP:LISTEN -Fpf","raw":raw})
        need(parse_lsof(raw["exit"],raw["stdout"],raw["stderr"])==[os.getpid()],
             "host lsof does not identify exact owned loopback listener")


def check_empty(ports):
    need(set(ports) == {str(p) for p in PORTS} and
         all(isinstance(v, list) and not v for v in ports.values()), "owned ports are not empty")


def owned_leader(rows, pid, uid, parent):
    p = rows.get(pid)
    need(pid>0 and p is not None and p["pid"] == p["pgid"] == pid and p["uid"] == uid and p["ppid"] == parent,
         "new process is not direct owned session leader")
    return p


def token(owner):
    return f'{owner["pid"]}:{owner["uid"]}:{hashlib.sha256(encoded(owner)).hexdigest()}'


def same_leader(rows, owner):
    need(rows.get(owner["pid"]) == owner, "owned leader changed/exited")
    members = [p for p in rows.values() if p["pgid"] == owner["pid"]]
    need(members and all(p["uid"] == owner["uid"] for p in members), "foreign process in owned session")
    return sorted(p["pid"] for p in members)


def bind_listeners(ports, rows, adb, emulator=None):
    adb_members = same_leader(rows, adb)
    need(ports["5047"] == [adb["pid"]], "private ADB listener not exact foreground owner")
    if emulator is None:
        need(not ports["5554"] and not ports["5555"], "emulator ports occupied before launch")
        return
    emu_members = same_leader(rows, emulator)
    need(adb["pid"] != emulator["pid"] and not set(adb_members) & set(emu_members), "owner sessions overlap")
    for port in ("5554", "5555"):
        need(ports[port] and set(ports[port]) <= set(emu_members), "port not bound to exact emulator session")


def child_owned(proc, uid, parent, timeout=5):
    end=time.monotonic()+timeout
    while time.monotonic()<end:
        need(proc.poll() is None, "owned child exited before identity")
        try:return owned_leader(census(),proc.pid,uid,parent)
        except RuntimeError:time.sleep(.1)
    raise RuntimeError("owned child identity not captured")


def wait_ports(proc, owner, result, other=None, timeout=45):
    end=time.monotonic()+timeout
    while time.monotonic()<end:
        need(proc.poll() is None,"owned launch exited before ready listener")
        rows=census();p=listeners(result)
        same_leader(rows, owner)
        if other is None:
            if p["5047"]:
                bind_listeners(p,rows,owner)
                return
            need(not p["5554"] and not p["5555"],"foreign emulator listener")
        else:
            same_leader(rows,other)
            need(p["5047"]==[other["pid"]],"private ADB changed")
            members=same_leader(rows,owner)
            need(all(set(p[k])<=set(members) for k in ("5554","5555")),"foreign emulator listener")
            if p["5554"] and p["5555"]:
                bind_listeners(p,rows,other,owner)
                return
        time.sleep(.5)
    raise RuntimeError("bounded listener readiness expired")


def stop_owned(proc, owner):
    """Signal a minted session iff its exact direct leader token is still present."""
    if proc is None:return None
    if owner is None:
        # No foreign process guessing. A direct, unreaped Popen child is still ours.
        if proc.poll() is None:
            proc.terminate()
            proc.wait(timeout=8)
        return proc.returncode
    if proc.poll() is None:
        same_leader(census(),owner);os.killpg(owner["pid"],signal.SIGTERM)
        try:proc.wait(timeout=8)
        except subprocess.TimeoutExpired:
            same_leader(census(),owner);os.killpg(owner["pid"],signal.SIGKILL);proc.wait(timeout=5)
    return proc.returncode


def stop_proof(ports, rows, owners, markers, launched=()):
    check_empty(ports)
    for owner in owners:
        if owner is not None:
            need(not any(p["pgid"]==owner["pid"] for p in rows.values()),"owned session member remained")
    need(not any(p["pgid"] in launched for p in rows.values()),"unidentified launched-session member remained")
    need(not markers,"ADB/emulator marker remained")


def direct_identity(owner):
    r=command([PS,"-p",str(owner["pid"]),"-o","pid=,ppid=,pgid=,uid=,lstart="])
    need(r.returncode==0 and not r.stderr.strip() and parse_ps(r.stdout)=={owner["pid"]:owner},"same exact owned direct leader birth/UID/parent/group")
    return owner

def require_cwd(info,pid,root):
    expected=f"p{pid}\nfcwd\nn{root}\n"
    need(info["exit"]==0 and not info["stderr"].strip() and info["stdout"]==expected,"actual exact isolated process cwd")
def process_alive(r):
    direct_identity(r["leader"]);direct_identity(r["adb_leader"])
    need(r["pid"]==r["leader"]["pid"] and r["leader"]["uid"]==r["adb_leader"]["uid"]==os.getuid(),"same actual owned host process identities")
    q=command([PS,"-p",str(r["pid"]),"-ww","-o","command="]);need(q.returncode==0 and not q.stderr.strip(),"owned emulator args readback")
    argv=shlex.split(q.stdout);need(r["avd"] in argv or "@"+r["avd"] in argv,"actual exact AVD process args")
    need("-port" in argv and argv[argv.index("-port")+1]=="5554","actual exact owned emulator port arg")
    root=Path(r["root"]);need(root.is_dir() and root==root.resolve(strict=True) and root.stat().st_uid==os.getuid() and not root.stat().st_mode&0o077,"exact private fresh guest root")
    require_cwd(result_text(command([LSOF,"-nP","-a","-p",str(r["pid"]),"-d","cwd","-Ffn"])),r["pid"],root)

def verify_scope(emulator,result):
    scope={"GITHUB_ACTIONS":"true","RUNNER_ENVIRONMENT":"github-hosted","RUNNER_OS":"macOS","RUNNER_ARCH":"X64","GITHUB_REPOSITORY":"sundaysebasidian-byte/PixelGesture","GITHUB_REPOSITORY_ID":"1340725880","GITHUB_REPOSITORY_OWNER_ID":"292981763","GITHUB_EVENT_NAME":"push","GITHUB_REF":"refs/heads/qa/pixelgesture-native-darwin-hvf-20261230","GITHUB_RUN_ATTEMPT":"1","GITHUB_JOB":"native"}
    need(all(os.environ.get(k)==v for k,v in scope.items()) and os.uname().sysname=="Darwin" and os.uname().machine=="x86_64" and os.getuid()>0,"exact dedicated standard public Intel Darwin QA; no personal Mac")
    runner=Path(os.environ["RUNNER_TEMP"]).resolve(strict=True);sdk=Path(os.environ["ANDROID_HOME"]).resolve(strict=True)
    need(result==runner/"pixelgesture-native-results" and result.is_dir() and not result.is_symlink() and emulator==sdk/"emulator/emulator" and os.access(emulator,os.X_OK),"exact owned runner and SDK paths")
    p=Path(__file__).with_name("source-intake.py");s=importlib.util.spec_from_file_location("source",p);S=importlib.util.module_from_spec(s);s.loader.exec_module(S)
    event=S.strict_json(Path(os.environ["GITHUB_EVENT_PATH"]).read_bytes());proof=json.loads((result/"official-source-intake.json").read_bytes());need(proof["source"]==S.source(Path(os.environ["GITHUB_WORKSPACE"]),os.environ,event) and proof.get("prior_late_hold",{}).get("linux_route_stopped") is True,"actual source and prior Linux route stop")
    scope.update(GITHUB_RUN_ID=os.environ["GITHUB_RUN_ID"],GITHUB_SHA=os.environ["GITHUB_SHA"])
    return runner,sdk,scope

def check_accel(info):
    need(info["exit"]==0 and not info["stderr"].strip(),"HVF check failed")
    lines=info["stdout"].splitlines();need(lines[0:2]==["accel:","0"] and len(lines)==4 and lines[-1]=="accel" and re.fullmatch(r"Hypervisor\.Framework OS X Version [0-9]+(?:\.[0-9]+)+",lines[2]),"actual usable Intel Hypervisor.Framework not observed")

def preflight(emulator,result):
    runner,sdk,scope=verify_scope(emulator,result)
    p=Path(__file__).with_name("image.py");spec=importlib.util.spec_from_file_location("image_pin",p);I=importlib.util.module_from_spec(spec);spec.loader.exec_module(I)
    props=sdk/"emulator/source.properties";I.no_link(props);raw_properties=props.read_bytes();revision=I.prop(raw_properties,"Pkg.Revision");need(revision==I.pin["emulator"]["revision"],"actual installed pinned Intel emulator before guest/image")
    raw=result_text(command([emulator,"-accel-check"],timeout=30));memory=command(["/usr/sbin/sysctl","-n","hw.memsize"]);cpu=command(["/usr/sbin/sysctl","-n","hw.logicalcpu"]);need(memory.returncode==cpu.returncode==0 and memory.stdout.strip().isdigit() and cpu.stdout.strip().isdigit(),"actual Intel hosted resource facts")
    h={"scope":scope,"uid":os.getuid(),"machine":os.uname().machine,"memory_bytes":int(memory.stdout.strip()),"logical_cpus":int(cpu.stdout.strip()),"free_bytes":shutil.disk_usage(runner).free,"acceleration":raw,"emulator_revision":revision,"emulator_properties_sha256":hashlib.sha256(raw_properties).hexdigest(),"permission_mutation":False,"linux_KVM_route_reused":False};save(result/"hvf-preflight.json",h);(result/"acceleration.txt").write_text(raw["stdout"]+raw["stderr"])
    check_accel(raw);need(h["memory_bytes"]>=12*GIB and h["logical_cpus"]>=2 and h["free_bytes"]>=8*GIB,"credible actual free Intel hosted resources before image install")
    check_empty(listeners(result));need(not process_marker_census(),"preexisting ADB/emulator/crash handler, no interaction");probe_listener_contract(result)
    print("PIXELGESTURE_STANDARD_INTEL_HVF_ACTUAL_PREFLIGHT_PASS_NO_PERMISSION_MUTATION",flush=True)

def run_owned_child(argv,env,cwd,timeout,log,result,adb_owner,emu_owner):
    proc=None;owner=None;deadline=time.monotonic()+timeout
    try:
        with log.open("xb") as f:proc=subprocess.Popen(argv,stdin=subprocess.DEVNULL,stdout=f,stderr=subprocess.STDOUT,start_new_session=True,env=env,cwd=cwd)
        owner=child_owned(proc,os.getuid(),os.getpid())
        with (result/(log.stem+"-owned-observations.jsonl")).open("xb") as obs:
            while True:
                rows=census();ports=listeners(result);bind_listeners(ports,rows,adb_owner,emu_owner);rc=proc.poll()
                suite_members=same_leader(rows,owner) if rc is None else sorted(p["pid"] for p in rows.values() if p["pgid"]==owner["pid"])
                obs.write(encoded({"monotonic_ns":time.monotonic_ns(),"adb":adb_owner,"emulator":emu_owner,"suite":owner,"listeners":ports,"suite_exit":rc,"adb_members":same_leader(rows,adb_owner),"emulator_members":same_leader(rows,emu_owner),"suite_members":suite_members})+b"\n");obs.flush()
                if rc is not None:return rc
                need(time.monotonic()<deadline,"bounded owned native child timeout");time.sleep(2)
    finally:
        if proc is not None:stop_owned(proc,owner)
        if proc is not None:need(not any(row["pgid"]==proc.pid for row in census().values()),"owned native child session stopped")

if __name__=="__main__":
    a=argparse.ArgumentParser();a.add_argument("mode",choices=["preflight"]);a.add_argument("emulator",type=Path);a.add_argument("result",type=Path);x=a.parse_args();preflight(x.emulator.resolve(strict=True),x.result.resolve(strict=True))
