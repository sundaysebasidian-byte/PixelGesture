#!/usr/bin/env python3
"""Standard hosted Linux only; actual KVM API and VM-create capability; no grant."""
import fcntl,json,os,stat,sys
def probe():
    if os.environ.get("GITHUB_ACTIONS")!="true" or os.environ.get("RUNNER_ENVIRONMENT")!="github-hosted":
        return {"status":"HOLD_NOT_STANDARD_HOSTED"} # no device open outside dedicated job
    fd=None; vm=None; phase="open"
    try:
        fd=os.open("/dev/kvm",os.O_RDWR|os.O_CLOEXEC|os.O_NOFOLLOW)
        if not stat.S_ISCHR(os.fstat(fd).st_mode):raise ValueError("not KVM char device")
        phase="api";v=fcntl.ioctl(fd,0xae00,0)
        if v!=12:raise ValueError("unexpected KVM API")
        # Actual local empty VM capability, closed immediately; no launch or guest.
        phase="create_vm";vm=fcntl.ioctl(fd,0xae01,0)
        if vm<0:raise ValueError("VM create")
        return {"status":"KVM_EFFECTIVE_CAPABILITY_ACTUAL_PASS","api":v,"uid":os.getuid()}
    except (OSError,ValueError) as e:
        return {"status":"HOLD_KVM_UNAVAILABLE","type":type(e).__name__,"errno":getattr(e,"errno",None),"phase":phase}
    finally:
        if vm is not None and vm>=0:os.close(vm)
        if fd is not None:os.close(fd)
if __name__=="__main__":
    r=probe();print(json.dumps(r,sort_keys=True));sys.exit(0 if r["status"].endswith("_PASS") else 1)
