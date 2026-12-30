"""Closed late-grant ordering, initially read-only identity and original drift custody."""
import copy,importlib.util,json,pathlib,unittest
P=pathlib.Path(__file__).resolve().parent
def mod(n):
 s=importlib.util.spec_from_file_location(n,P/(n+".py"));m=importlib.util.module_from_spec(s);s.loader.exec_module(m);return m
A=mod("kvm-lease");T=mod("test-kvm-lease");L=mod("launcher");S=mod("source-intake")
class Tests(unittest.TestCase):
 def test_single_grant_and_launch_order_closed(self):
  events=[];ticks=iter([100,230]);p,t=L.grant_then_spawn(lambda:events.append("grant"),lambda:events.append("probe") or T.PASS,lambda r:events.append("record"),lambda:events.append("spawn") or "closed owned process",lambda:next(ticks))
  self.assertEqual(events,["grant","probe","record","spawn"]);self.assertEqual(t["grant_calls"],1);self.assertEqual(t["postgrant_to_spawn_ns"],130);self.assertIs(p,"closed owned process")
 def test_lost_access_no_regrant_or_spawn(self):
  evt=[];ticks=iter([100,200])
  with self.assertRaises(RuntimeError):L.grant_then_spawn(lambda:evt.append("grant"),lambda:evt.append("probe") or T.DENIED,lambda r:evt.append("record"),lambda:evt.append("spawn"),lambda:next(ticks))
  self.assertEqual(evt,["grant","probe","record"])
 def test_late_spawn_overbound_no_regrant_or_spawn(self):
  evt=[];ticks=iter([100,2000000101])
  with self.assertRaises(RuntimeError):L.grant_then_spawn(lambda:evt.append("grant"),lambda:evt.append("probe") or T.PASS,lambda r:evt.append("record"),lambda:evt.append("spawn"),lambda:next(ticks))
  self.assertEqual(evt,["grant","probe","record"])
 def test_initial_readonly_and_single_same_inode_acl_grant(self):
  c=T.Custody();d=T.Dev(c);sc=T.SCOPE;probe=lambda:T.PASS if d.accessible() else T.DENIED
  first=A.observe(d,sc,probe);self.assertFalse(first["permission_change_attempted"]);self.assertEqual(d.events,[]);self.assertIsNone(c.r)
  expected=A.before_grant(d,sc,first,probe);self.assertEqual(d.events,[]);r,cap=A.grant_checked(d,c,sc,probe,expected);self.assertEqual(cap,T.PASS);self.assertEqual(d.events,[("grant",1001)])
  with self.assertRaises(ValueError):A.before_grant(d,sc,first,probe)
  self.assertTrue(A.revoke(d,c,sc)["restored"])
 def test_readonly_inode_or_acl_drift_denied_before_mutation(self):
  for mutate in (lambda d:d.identity.update(inode=3),lambda d:setattr(d,"acl",T.FOREIGN_LEFT),lambda d:setattr(d,"existing",True)):
   c=T.Custody();d=T.Dev(c);probe=lambda:T.PASS if d.accessible() else T.DENIED;first=A.observe(d,T.SCOPE,probe);mutate(d)
   with self.assertRaises(ValueError):A.before_grant(d,T.SCOPE,first,probe)
   self.assertEqual(d.events,[]);self.assertIsNone(c.r)
  # Adversary changes fresh snapshot after the previously checked observe.
  c=T.Custody();d=T.Dev(c);probe=lambda:T.PASS if d.accessible() else T.DENIED;first=A.observe(d,T.SCOPE,probe);old=A.before_grant(d,T.SCOPE,first,probe);d.identity.update(inode=9)
  with self.assertRaises(ValueError):A.grant_checked(d,c,T.SCOPE,probe,old)
  self.assertEqual(d.events,[]);self.assertIsNone(c.r)
 def test_existing_effective_stays_no_grant(self):
  c=T.Custody();d=T.Dev(c,True);first=A.observe(d,T.SCOPE,lambda:T.PASS);old=A.before_grant(d,T.SCOPE,first,lambda:T.PASS);r,cap=A.grant_checked(d,c,T.SCOPE,lambda:T.PASS,old);self.assertEqual(r["result"],"EXISTING_ACCESS_NO_GRANT");self.assertEqual(d.events,[]);self.assertTrue(A.revoke(d,c,T.SCOPE)["restored"])
 def test_exact_prior_modern_actual_boundary(self):
  p=json.loads((P/"prior-modern-hold.json").read_bytes());states=(("Exact one-shot source and official v9 producer intake","success"),("One temporary numeric runner UID ACL only if actual open EACCES","success"),("Fresh official pinned AOSP36 image after effective KVM only","success"),("Build exact public-SDK self-target UI helper with ephemeral QA certificate","success"),("One owned Android guest, lifecycle plus fresh historical picker","failure"),("Always restore exact original device ACL and owned UID","success"),("Preserve scoped actual native or HOLD evidence","success"))
  f={"/actions/runs/52678059570":{"id":p["run"],"head_sha":p["qa_head"],"run_attempt":1,"event":"push","status":"completed","conclusion":"failure","repository":{"id":S.RID}},"/actions/jobs/163025146239":{"id":p["job"],"run_id":p["run"],"status":"completed","conclusion":"failure","steps":[{"name":n,"conclusion":s} for n,s in states]},"/actions/artifacts/18210376931":{"id":p["raw_artifact"],"digest":"sha256:"+p["raw_sha256"],"size_in_bytes":p["raw_bytes"],"workflow_run":{"id":p["run"]}}}
  self.assertEqual(S.prior_modern_hold(f.__getitem__)["native_executed"],0)
  for path,mutate in (("/actions/runs/52678059570",lambda x:x.update(run_attempt=2)),("/actions/jobs/163025146239",lambda x:x["steps"][2].update(conclusion="failure")),("/actions/jobs/163025146239",lambda x:x["steps"][5].update(conclusion="failure")),("/actions/artifacts/18210376931",lambda x:x.update(digest="sha256:"+"0"*64))):
   bad=copy.deepcopy(f);mutate(bad[path]);self.assertRaises(ValueError,S.prior_modern_hold,bad.__getitem__)
 def test_workflow_and_launcher_order_source(self):
  w=(P.parent.parent/".github/workflows/pixelgesture-native-one-shot.yml").read_text();l=(P/"launcher.py").read_text();self.assertIn("kvm-lease.py observe",w);self.assertNotIn("kvm-lease.py grant",w);self.assertIn("kvm-lease.py revoke",w)
  a=l.index("def main():");l=l[a:];self.assertLess(l.index("IIMG.fresh_avd(root,avd)"),l.index("KL.grant_for_launch(out)"));self.assertLess(l.index("KL.grant_for_launch(out)"),l.index("subprocess.Popen(eargs"));self.assertEqual(l.count("KL.grant_for_launch(out)"),1)
if __name__=="__main__":unittest.main(verbosity=2)
