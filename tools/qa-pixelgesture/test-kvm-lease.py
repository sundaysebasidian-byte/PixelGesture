"""Closed transactional controls: never touches real /dev/kvm, sudo or ACL."""
import copy,importlib.util,pathlib,os,stat,types,unittest
P=pathlib.Path(__file__).resolve().parent
def load(n):
 s=importlib.util.spec_from_file_location(n,P/(n+".py"));m=importlib.util.module_from_spec(s);s.loader.exec_module(m);return m
A=load("kvm-lease");S=load("source-intake")
BEFORE="user::rw-\ngroup::rw-\nother::---\n"
GRANTED="user::rw-\nuser:1001:rw-\ngroup::rw-\nmask::rw-\nother::---\n"
FOREIGN="user::rw-\nuser:1001:rw-\nuser:1002:r--\ngroup::rw-\nmask::rw-\nother::---\n"
FOREIGN_LEFT="user::rw-\nuser:1002:r--\ngroup::rw-\nmask::rw-\nother::---\n"
RESIDUAL="user::rw-\ngroup::rw-\nmask::rw-\nother::---\n"
SCOPE={"repo":S.REPO,"uid":1001,"run":"123","attempt":1}
PASS={"status":"KVM_EFFECTIVE_CAPABILITY_ACTUAL_PASS","api":12,"uid":1001}
DENIED={"status":"HOLD_KVM_UNAVAILABLE","type":"PermissionError","errno":13,"phase":"open"}
class Custody:
 def __init__(self):self.r=None
 def save(self,v):
  if self.r is not None:raise ValueError("duplicate")
  self.r=copy.deepcopy(v)
 def load(self):
  if self.r is None:raise ValueError("missing")
  return copy.deepcopy(self.r)
class Dev:
 def __init__(self,c,accessible=False):
  self.c=c;self.acl=BEFORE;self.existing=accessible;self.events=[]
  self.identity={"dev":1,"inode":2,"rdev":os.makedev(10,232),"mode":0o660,"uid":0,"gid":128}
 def snapshot(self):return self.identity.copy(),self.acl
 def accessible(self):return self.existing or "user:1001:rw-" in self.acl
 def grant(self,uid):
  assert uid==1001 and self.c.r is not None;self.events.append(("grant",uid));self.acl=GRANTED
 def revoke(self,uid,mask):
  assert uid==1001;self.events.append(("revoke",uid,mask))
  if self.acl==GRANTED and mask:self.acl=BEFORE
  elif self.acl==FOREIGN and not mask:self.acl=FOREIGN_LEFT
  else:raise ValueError("unsafe foreign edit")
 def revoke_owned_mask_only(self):
  assert self.acl==RESIDUAL;self.events.append(("mask",));self.acl=BEFORE
class Tests(unittest.TestCase):
 def test_exact_permission_transaction(self):
  c=Custody();d=Dev(c);r,p=A.grant_checked(d,c,SCOPE,lambda:PASS if d.accessible() else DENIED)
  self.assertEqual((r["result"],p["api"]),("ONE_UID_RW_GRANTED",12))
  self.assertEqual(d.events,[("grant",1001)])
  self.assertTrue(A.revoke(d,c,SCOPE)["restored"]);self.assertEqual(d.acl,BEFORE);self.assertEqual(d.events,[("grant",1001),("revoke",1001,True)])
 def test_existing_effective_no_mutation(self):
  c=Custody();d=Dev(c,True);A.grant_checked(d,c,SCOPE,lambda:PASS)
  self.assertTrue(A.revoke(d,c,SCOPE)["restored"]);self.assertEqual(d.events,[])
 def test_non_open_denied_never_mutates(self):
  for bad in ({**DENIED,"phase":"create_vm"},{**DENIED,"errno":1},{**DENIED,"phase":"api"},{"status":"HOLD_NOT_STANDARD_HOSTED"}):
   c=Custody();d=Dev(c)
   with self.assertRaises(ValueError):A.grant_checked(d,c,SCOPE,lambda:bad)
   self.assertEqual((d.events,c.r),([],None))
  c=Custody();d=Dev(c,True)
  with self.assertRaises(ValueError):A.grant_checked(d,c,SCOPE,lambda:DENIED)
  self.assertEqual(d.events,[])
 def test_failed_effective_after_grant_restored(self):
  c=Custody();d=Dev(c)
  with self.assertRaisesRegex(ValueError,"after grant"):A.grant_checked(d,c,SCOPE,lambda:DENIED)
  self.assertEqual(d.events,[("grant",1001)]);self.assertTrue(A.revoke(d,c,SCOPE)["restored"])
 def test_foreign_drift_only_ours_revoked_hold(self):
  c=Custody();d=Dev(c);A.grant(d,c,SCOPE);d.acl=FOREIGN
  with self.assertRaisesRegex(ValueError,"RESTORE_DRIFT"):A.revoke(d,c,SCOPE)
  self.assertEqual(d.acl,FOREIGN_LEFT);self.assertEqual(d.events[-1],("revoke",1001,False))
 def test_residual_exact_task_mask_only(self):
  c=Custody();d=Dev(c);A.grant(d,c,SCOPE);d.acl=RESIDUAL
  self.assertTrue(A.revoke(d,c,SCOPE)["restored"]);self.assertEqual(d.acl,BEFORE);self.assertEqual(d.events[-1],("mask",))
 def test_foreign_residual_mask_untouched(self):
  c=Custody();d=Dev(c);A.grant(d,c,SCOPE);d.acl=FOREIGN_LEFT
  with self.assertRaises(ValueError):A.revoke(d,c,SCOPE)
  self.assertEqual(d.acl,FOREIGN_LEFT);self.assertEqual(d.events,[("grant",1001)])
 def test_inode_or_receipt_drift_before_mutation(self):
  c=Custody();d=Dev(c);A.grant(d,c,SCOPE);d.identity["inode"]=3
  with self.assertRaises(ValueError):A.revoke(d,c,SCOPE)
  self.assertEqual(d.events,[("grant",1001)])
  c=Custody();d=Dev(c)
  with self.assertRaises(ValueError):A.revoke(d,c,SCOPE)
  self.assertEqual(d.events,[])
 def test_preexisting_named_uid_or_mask_refuse(self):
  with self.assertRaises(ValueError):A.intended(GRANTED,1001,True)
  for text in (BEFORE.replace("other::---","other::rw-"),BEFORE.replace("group::rw-","group::r--"),GRANTED.replace("mask::rw-","mask::r--")):
   with self.assertRaises(ValueError):A.parse_acl(text)
 def test_exact_kvm_node_type_major_minor(self):
  v=types.SimpleNamespace(st_mode=stat.S_IFCHR|0o660,st_uid=0,st_gid=128,st_dev=1,st_ino=2,st_rdev=os.makedev(10,232))
  self.assertEqual(A.identity(v,128)["inode"],2)
  for key,val in (("st_mode",stat.S_IFREG|0o660),("st_mode",stat.S_IFCHR|0o666),("st_uid",1001),("st_gid",129),("st_rdev",os.makedev(1,3))):
   x=types.SimpleNamespace(**vars(v));setattr(x,key,val)
   with self.assertRaises(ValueError):A.identity(x,128)
 def test_prior_official_red_gate(self):
  p=__import__("json").loads((P/"prior-host-hold.json").read_bytes())
  facts={"/actions/runs/52673093352":{"id":p["run_id"],"head_sha":p["qa_head"],"run_attempt":1,"event":"push","status":"completed","conclusion":"failure","repository":{"id":S.RID}},"/actions/jobs/163008837764":{"id":p["job_id"],"run_id":p["run_id"],"conclusion":"failure","steps":[{"name":n,"conclusion":s} for n,s in (("Exact one-shot source and official v9 producer intake","success"),("Effective KVM and host resource preflight without grants","failure"),("Fresh official pinned AOSP36 image after effective KVM only","skipped"),("One owned Android guest, lifecycle plus fresh historical picker","skipped"),("Preserve scoped actual native or HOLD evidence","success"))]},"/actions/artifacts/18208403076":{"id":p["raw_artifact"],"digest":"sha256:"+p["raw_sha256"],"size_in_bytes":p["raw_bytes"],"workflow_run":{"id":p["run_id"]}}}
  self.assertEqual(S.prior_host_hold(facts.__getitem__)["status"],"ACTUAL_PREVIOUS_KVM_OPEN_HOLD_NO_NATIVE")
  for key,change in (("/actions/runs/52673093352",{"conclusion":"success"}),("/actions/jobs/163008837764",{"conclusion":"success"}),("/actions/artifacts/18208403076",{"digest":"sha256:"+"0"*64})):
   x=copy.deepcopy(facts);x[key].update(change)
   with self.assertRaises(ValueError):S.prior_host_hold(x.__getitem__)
if __name__=="__main__":unittest.main(verbosity=2)
