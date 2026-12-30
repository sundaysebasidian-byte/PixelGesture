#!/usr/bin/env python3
"""One exact PixelGesture standard-hosted environment retry. No broad mode/group changes."""
import argparse, fcntl, grp, hashlib, json, os, pathlib, platform, re, stat, subprocess, sys
NODE='/dev/kvm'
HEX=re.compile(r'[0-9a-f]{40}'); ACL_LINE=re.compile(r'(user|group|mask|other):([0-9]*):([r-][w-][x-])')
def need(ok,why):
    if not ok: raise ValueError(why)
def sha(data): return hashlib.sha256(data.encode() if isinstance(data,str) else data).hexdigest()
def unique(items):
    out={}
    for k,v in items: need(k not in out,'DUPLICATE_JSON_KEY');out[k]=v
    return out
def command(argv):
    return subprocess.run(argv,check=True,capture_output=True,text=True,timeout=15).stdout

def actual_scope():
    import importlib.util, platform
    p=pathlib.Path(__file__).with_name('source-intake.py')
    spec=importlib.util.spec_from_file_location('scope',p);I=importlib.util.module_from_spec(spec);spec.loader.exec_module(I)
    env=os.environ;root=pathlib.Path(env['GITHUB_WORKSPACE'])
    e=pathlib.Path(env['GITHUB_EVENT_PATH']);need(e.is_file() and not e.is_symlink() and e.stat().st_size<2_000_000,'EVENT_FILE')
    scope=I.source(root,env,json.loads(e.read_text(),object_pairs_hook=unique))
    need(platform.system()=='Linux' and platform.machine()=='x86_64' and env.get('RUNNER_OS')=='Linux' and env.get('GITHUB_JOB')=='native' and os.getuid()>0 and re.fullmatch(r'[1-9][0-9]{0,19}',env.get('GITHUB_RUN_ID','')),'EXACT_STANDARD_HOSTED_NONROOT_SCOPE')
    out=pathlib.Path(env['RUNNER_TEMP'])/'pixelgesture-native-results'
    proof=json.loads((out/'official-source-intake.json').read_bytes())
    need(proof['source']==scope and proof.get('prior_host_hold',{}).get('status')=='ACTUAL_PREVIOUS_KVM_OPEN_HOLD_NO_NATIVE' and proof.get('prior_image_hold',{}).get('status')=='ACTUAL_KVM_CAPABILITY_AND_EXACT_RESTORE_PASS_IMAGE_LAYOUT_HOLD' and proof.get('prior_modern_hold',{}).get('status')=='ACTUAL_MODERN_IMAGE_AND_UI_HELPER_PASS_KVM_UID_LOST_BEFORE_LAUNCH_HOLD','exact official source and previous red proof')
    return {'repo':I.REPO,'repoId':I.RID,'ownerId':I.OWNER,'ref':I.REF,'qa_head':scope['qa_head'],'qa_tree':scope['qa_tree'],'product_head':I.HEAD,'prior_run':52673093352,'prior_job':163008837764,'run':env['GITHUB_RUN_ID'],'attempt':1,'uid':os.getuid()}

def parse_acl(text):
    need(type(text) is str and 0<len(text)<=8192,'ACL_LIMIT');entries={}
    for line in text.splitlines():
        if line=='':continue
        m=ACL_LINE.fullmatch(line);need(m,'ACL_SHAPE');tag,name,perm=m.groups();need(tag not in ('mask','other') or name=='','ACL_TAG');key=tag+':'+name;need(key not in entries,'DUPLICATE_ACL_ENTRY');entries[key]=perm
    need(entries.get('user:')=='rw-' and entries.get('other:')=='---' and 'group:' in entries,'ACL_BASE_SCOPE')
    named=any(k not in ('user:','group:','mask:','other:') for k in entries)
    if 'mask:' in entries: need(entries['mask:']=='rw-','ACL_MASK_SCOPE')
    else: need(not named and entries['group:']=='rw-','ACL_MINIMAL_SCOPE')
    return entries

def intended(text,uid,requested):
    before=parse_acl(text);own='user:'+str(uid)
    if not requested:return before
    need(own not in before,'PREEXISTING_NAMED_UID_REFUSE');after=dict(before);after[own]='rw-'
    if 'mask:' not in after:after['mask:']=before['group:']
    return after

def identity(st,kvm_gid):
    need(stat.S_ISCHR(st.st_mode) and stat.S_IMODE(st.st_mode)==0o660 and st.st_uid==0 and st.st_gid==kvm_gid and os.major(st.st_rdev)==10 and os.minor(st.st_rdev)==232,'KVM_DEVICE_MODE_OWNER_SCOPE')
    return {'dev':st.st_dev,'inode':st.st_ino,'rdev':st.st_rdev,'mode':stat.S_IMODE(st.st_mode),'uid':st.st_uid,'gid':st.st_gid}

class Device:
    def describe(self):
        try:
            z=os.lstat(NODE)
            try:gid=grp.getgrnam('kvm').gr_gid
            except KeyError:gid=None
            char=stat.S_ISCHR(z.st_mode)
            print(json.dumps({'preGrantCharacterDevice':char,'preGrantSymlink':stat.S_ISLNK(z.st_mode),'preGrantMode':oct(stat.S_IMODE(z.st_mode)),'preGrantOwnerRoot':z.st_uid==0,'preGrantGroupKvm':z.st_gid==gid,'preGrantReadAccess':os.access(NODE,os.R_OK) if char else None,'preGrantWriteAccess':os.access(NODE,os.W_OK) if char else None},sort_keys=True),flush=True)
        except OSError:
            print(json.dumps({'preGrantDeviceLookup':'unavailable','permissionChangeAttempted':False},sort_keys=True),flush=True);raise
    def snapshot(self):
        gid=grp.getgrnam('kvm').gr_gid;a=identity(os.lstat(NODE),gid)
        text=command(['getfacl','-cpnEP','--',NODE]);parse_acl(text)
        need(identity(os.lstat(NODE),gid)==a,'KVM_IDENTITY_DRIFT_DURING_READ')
        return a,text
    def accessible(self): return os.access(NODE,os.R_OK|os.W_OK)
    def grant(self,uid): command(['sudo','-n','setfacl','-P','-n','-m',f'u:{uid}:rw','--',NODE])
    def revoke(self,uid,own_mask): command(['sudo','-n','setfacl','-P','-n','-x',f'u:{uid}'+(',m:' if own_mask else ''),'--',NODE])
    def revoke_owned_mask_only(self): command(['sudo','-n','setfacl','-P','-n','-x','m:','--',NODE])

class Custody:
    def __init__(self,root):self.root=pathlib.Path(root);self.path=self.root/'before.json'
    def save(self,record):
        self.root.mkdir(mode=0o700);need(not self.root.is_symlink() and self.root.stat().st_uid==os.getuid() and stat.S_IMODE(self.root.stat().st_mode)==0o700,'RECEIPT_DIR_SCOPE')
        data=(json.dumps(record,sort_keys=True,indent=2)+'\n').encode();fd=os.open(self.path,os.O_WRONLY|os.O_CREAT|os.O_EXCL|os.O_NOFOLLOW,0o600)
        with os.fdopen(fd,'wb') as f:f.write(data);f.flush();os.fsync(f.fileno())
        d=os.open(self.root,os.O_DIRECTORY|os.O_NOFOLLOW);os.fsync(d);os.close(d)
    def load(self):
        need(self.root.is_dir() and not self.root.is_symlink() and self.root.stat().st_uid==os.getuid() and stat.S_IMODE(self.root.stat().st_mode)==0o700,'RECEIPT_DIR_MISSING_OR_SCOPE')
        fd=os.open(self.path,os.O_RDONLY|os.O_NOFOLLOW|os.O_NONBLOCK)
        with os.fdopen(fd,'rb') as f:
            z=os.fstat(f.fileno());need(stat.S_ISREG(z.st_mode) and z.st_uid==os.getuid() and stat.S_IMODE(z.st_mode)==0o600 and 0<z.st_size<=32768,'RECEIPT_FILE_SCOPE');b=f.read(32769);need(len(b)==z.st_size,'RECEIPT_SIZE')
        return json.loads(b,object_pairs_hook=unique)

def validate_receipt(r,sc):
    need(type(r) is dict and set(r)=={'schema','scope','device','beforeAcl','beforeSHA','requested','expected'} and r['schema']=='pixelgesture-native-single-kvm-acl-v1' and r['scope']==sc and r['beforeSHA']==sha(r['beforeAcl']) and type(r['requested']) is bool,'EXACT_PREGRANT_RECEIPT')
    need(r['expected']==intended(r['beforeAcl'],sc['uid'],r['requested']),'RECEIPT_EXPECTED_ACL_DRIFT')

def grant(dev,custody,sc,expected_before=None):
    before,acl=dev.snapshot();need(expected_before is None or (before,acl)==expected_before,"readonly initial KVM inode/ACL drift before sole grant")
    uid=sc['uid'];requested=not dev.accessible();expected=intended(acl,uid,requested)
    r={'schema':'pixelgesture-native-single-kvm-acl-v1','scope':sc,'device':before,'beforeAcl':acl,'beforeSHA':sha(acl),'requested':requested,'expected':expected}
    custody.save(r) # durable pre-mutation receipt; if missing no grant is permitted.
    print(json.dumps({'phase':'PREGRANT_RECEIPT','scope':sc,'device':before,'beforeAcl':acl,'beforeSHA':sha(acl),'expectedAcl':expected,'requested':requested},sort_keys=True),flush=True)
    need(dev.snapshot()==(before,acl),'KVM_OR_ACL_DRIFT_BEFORE_GRANT')
    if requested:dev.grant(uid) # exactly one numeric runner UID, no mask recalculation.
    after,actual=dev.snapshot();need(after==before and parse_acl(actual)==expected and dev.accessible(),'GRANT_READBACK_SCOPE')
    return {'result':'EXISTING_ACCESS_NO_GRANT' if not requested else 'ONE_UID_RW_GRANTED','uid':uid,'run':sc['run'],'attempt':1,'beforeSHA':sha(acl),'afterSHA':sha(actual),'afterAcl':actual,'device':after,'onlyRequestedUid':requested}

def revoke(dev,custody,sc):
    r=custody.load();validate_receipt(r,sc);uid=sc['uid'];before,acl=r['device'],r['beforeAcl'];orig=parse_acl(acl);own='user:'+str(uid)
    now,current=dev.snapshot();need(now==before,'KVM_IDENTITY_DRIFT_REFUSE_REVOKE');cur=parse_acl(current)
    if not r['requested']:
        need(current==acl,'UNREQUESTED_ACL_DRIFT_HOLD');return {'result':'NO_GRANT_ORIGINAL_ACL_UNCHANGED','uid':uid,'run':sc['run'],'attempt':1,'beforeSHA':sha(acl),'afterSHA':sha(current),'afterAcl':current,'device':now,'restored':True}
    if current==acl:return {'result':'ORIGINAL_ACL_ALREADY_PRESENT','uid':uid,'run':sc['run'],'attempt':1,'beforeSHA':sha(acl),'afterSHA':sha(current),'afterAcl':current,'device':now,'restored':True}
    need(own not in orig,'PREVIOUS_UID_MUST_BE_ABSENT')
    # A task-created rw mask can remain after the exact granted UID vanishes.
    # Remove this mask only when every original entry is unchanged, no named
    # entries remain, original had no mask, and this exact grant introduced it.
    introduced_mask = 'mask:' not in orig and r['expected']==dict(orig, **{own:'rw-', 'mask:':orig['group:']})
    residual = dict(orig, **{'mask:':orig['group:']}) if introduced_mask else None
    exact = cur == r['expected']
    only_owned_mask = introduced_mask and cur == residual
    print(json.dumps({'phase':'PRE_REVOKE_READBACK','scope':sc,'device':now,'currentAcl':current,
                    'currentSHA':sha(current),'exactGrantAcl':exact,'onlyOwnedMask':only_owned_mask},sort_keys=True),flush=True)
    need(dev.snapshot()==(now,current),'KVM_OR_ACL_DRIFT_BEFORE_REVOKE')
    if own in cur:
        # On foreign drift revoke this newly introduced UID only; never modify foreign entries or mask.
        dev.revoke(uid, exact and introduced_mask)
        now,after=dev.snapshot();need(now==before and own not in parse_acl(after),'UID_REVOKE_NOT_VERIFIED')
    else:
        after=current
    # Handles the observed exact residual mask after owned UID disappeared,
    # and a residual mask from an otherwise exact removal; no foreign edit.
    if (exact or only_owned_mask) and introduced_mask and parse_acl(after)==residual:
        need(dev.snapshot()==(before,after),'KVM_OR_ACL_DRIFT_BEFORE_MASK_REVOKE')
        dev.revoke_owned_mask_only()
        now,after=dev.snapshot();need(now==before,'KVM_IDENTITY_DRIFT_AFTER_MASK_REVOKE')
    print(json.dumps({'phase':'REVOKE_READBACK','scope':sc,'device':now,'beforeSHA':sha(acl),'afterSHA':sha(after),'afterAcl':after,'ownedUidAbsent':own not in parse_acl(after),'exactOriginalACL':after==acl,'foreignDrift':not (exact or only_owned_mask)},sort_keys=True),flush=True)
    need((exact or only_owned_mask) and after==acl,'ACL_RESTORE_DRIFT_HOLD')
    return {'result':'ONE_UID_REVOKED_ORIGINAL_ACL_RESTORED','uid':uid,'run':sc['run'],'attempt':1,'beforeSHA':sha(acl),'afterSHA':sha(after),'afterAcl':after,'device':now,'restored':True}


def effective_probe():
    import importlib.util
    p=pathlib.Path(__file__).with_name('kvm-preflight.py')
    spec=importlib.util.spec_from_file_location('kvm',p);m=importlib.util.module_from_spec(spec);spec.loader.exec_module(m)
    return m.probe()
def grant_checked(dev,custody,sc,probe,expected_before=None):
    before=probe()
    need(before.get('status')=='KVM_EFFECTIVE_CAPABILITY_ACTUAL_PASS' or (before=={'status':'HOLD_KVM_UNAVAILABLE','type':'PermissionError','errno':13,'phase':'open'} and not dev.accessible()),'ONLY_ACTUAL_OPEN_EACCES_OR_EXISTING_ACCESS')
    need((before['status']=='KVM_EFFECTIVE_CAPABILITY_ACTUAL_PASS')==dev.accessible(),'actual effective capability and DAC agree')
    r=grant(dev,custody,sc,expected_before);after=probe()
    need(after.get('status')=='KVM_EFFECTIVE_CAPABILITY_ACTUAL_PASS','actual API12 and empty VM create after grant')
    return r,after
def observe(dev,sc,probe):
    before,acl=dev.snapshot();r=probe()
    need(r.get("status")=="KVM_EFFECTIVE_CAPABILITY_ACTUAL_PASS" or r=={"status":"HOLD_KVM_UNAVAILABLE","type":"PermissionError","errno":13,"phase":"open"},"only actual prior qualified KVM access boundary")
    need((r["status"]=="KVM_EFFECTIVE_CAPABILITY_ACTUAL_PASS")==dev.accessible() and dev.snapshot()==(before,acl),"exact initial KVM readonly ACL/access identity")
    return {"schema":"pixelgesture-pre-sdk-readonly-kvm-v1","scope":sc,"device":before,"acl":acl,"acl_sha256":sha(acl),"effective":r,"permission_change_attempted":False}
def before_grant(dev,sc,record,probe):
    need(record==observe(dev,sc,probe),"initial readonly KVM inode, ACL or access drift: no mutation")
    return record["device"],record["acl"]
def result_root():
    root=pathlib.Path(os.environ['RUNNER_TEMP']);need(root.is_dir() and not root.is_symlink(),'RUNNER_TEMP_SCOPE')
    out=root/'pixelgesture-native-results';need(out.is_dir() and not out.is_symlink() and out.stat().st_uid==os.getuid(),'owned evidence root');return out
def write_new(p,obj):
    with p.open("x") as f:f.write(json.dumps(obj,sort_keys=True,indent=2)+"\n")
def grant_for_launch(out):
    # Only launcher calls this once, after authentic SDK/APK and fresh AVD
    # preparation. No KVM permission is requested while downloading/building.
    need(out==result_root(),"exact one owned output root")
    for name in ("kvm-pre-sdk-readonly.json","installed-image-receipt.json","qa-ui-tree-helper.json","actual-debug-apk-inspection.json","actual-debug-apk-cert.log","adb-before.txt","avd-create.log","fresh-modern-avd-prelaunch.json"):
        f=out/name;need(f.is_file() and not f.is_symlink() and (f.stat().st_size>0 or name=="avd-create.log"),"actual complete prelaunch step: "+name)
    need(not any((out/n).exists() or (out/n).is_symlink() for n in ("kvm-lease","kvm-lease-grant.json","kvm-preflight.json","owner-record.json","kvm-launch-timing.json")),"no previous grant or emulator launch")
    sc=actual_scope();dev=Device();custody=Custody(out/'kvm-lease');dev.describe()
    initial=json.loads((out/'kvm-pre-sdk-readonly.json').read_bytes(),object_pairs_hook=unique)
    old=before_grant(dev,sc,initial,effective_probe)
    r,actual=grant_checked(dev,custody,sc,effective_probe,old)
    write_new(out/'kvm-preflight.json',actual);write_new(out/'kvm-lease-grant.json',r)
    print(json.dumps(r,sort_keys=True),flush=True)
    return r

def main():
    p=argparse.ArgumentParser();p.add_argument('mode',choices=['observe','revoke']);a=p.parse_args();out=result_root();custody=Custody(out/'kvm-lease');dev=Device()
    if a.mode=='revoke' and not custody.path.exists():
        print(json.dumps({'status':'NO_PREGRANT_RECEIPT_NO_MUTATION'}));return
    sc=actual_scope()
    if a.mode=='observe':
        dev.describe();r=observe(dev,sc,effective_probe)
        write_new(out/'kvm-pre-sdk-readonly.json',r);write_new(out/'kvm-before-sdk-tools.json',r['effective'])
    else:
        r=revoke(dev,custody,sc);write_new(out/'kvm-lease-restored.json',r)
    print(json.dumps(r,sort_keys=True),flush=True)
if __name__=='__main__':main()
