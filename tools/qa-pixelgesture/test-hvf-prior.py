"""Closed official previous-run binding.  No live GitHub token or execution."""
import copy,hashlib,importlib.util,json,unittest
from pathlib import Path
P=Path(__file__).resolve().parent
spec=importlib.util.spec_from_file_location("source",P/"source-intake.py");S=importlib.util.module_from_spec(spec);spec.loader.exec_module(S)
def fixture():
    p=json.loads((P/"prior-late-hold.json").read_bytes())
    names=[("Exact one-shot source and official v9 producer intake","success"),("Fresh official pinned AOSP36 image after exact readonly host admission","success"),("Build exact public-SDK self-target UI helper with ephemeral QA certificate","success"),("One owned Android guest, lifecycle plus fresh historical picker","failure"),("Always restore exact original device ACL and owned UID","success"),("Preserve scoped actual native or HOLD evidence","success")]
    return {"/actions/runs/52679684243":{"id":p["run"],"head_sha":p["qa_head"],"run_attempt":1,"event":"push","status":"completed","conclusion":"failure","repository":{"id":S.RID}},
            "/actions/jobs/163030489141":{"id":p["job"],"run_id":p["run"],"status":"completed","conclusion":"failure","steps":[{"name":n,"conclusion":v} for n,v in names]},
            "/actions/artifacts/18212270160":{"id":p["raw_artifact"],"digest":"sha256:"+p["raw_sha256"],"size_in_bytes":p["raw_bytes"],"workflow_run":{"id":p["run"]}}}
class PriorLinuxBoundary(unittest.TestCase):
    def test_actual_compact_custody(self):
        raw=(P/"prior-late-hold.json").read_bytes()
        self.assertEqual(hashlib.sha256(raw).hexdigest(),"e8fe3e3060923e2b8e1f41e0514b3d26a7c8000d6413ad24b9db28388a09a217")
        self.assertEqual(S.prior_late_hold(fixture().__getitem__),{"status":"LINUX_KVM_ROUTE_STOPS_RECURRING_UID_DISAPPEARANCE_NO_GUEST","run":52679684243,"job":163030489141,"raw_artifact":18212270160,"raw_sha256":"92866d06c104996aed3520b1aa4912b5f3f69dd958b86944e1edd7820c5baa45","linux_route_stopped":True,"actual_cases":0})
    def test_adverse_actual_prior_bindings(self):
        run="/actions/runs/52679684243";job="/actions/jobs/163030489141";artifact="/actions/artifacts/18212270160"
        for path,fn in ((run,lambda x:x.update(head_sha="0"*40)),(run,lambda x:x.update(run_attempt=2)),(run,lambda x:x.update(event="workflow_dispatch")),(run,lambda x:x.update(conclusion="success")),(run,lambda x:x.update(repository={"id":0})),(job,lambda x:x.update(run_id=0)),(job,lambda x:x["steps"][3].update(conclusion="success")),(job,lambda x:x["steps"][4].update(conclusion="failure")),(job,lambda x:x["steps"].append(x["steps"][0])),(artifact,lambda x:x.update(digest="sha256:"+"0"*64)),(artifact,lambda x:x.update(size_in_bytes=0)),(artifact,lambda x:x.update(workflow_run={"id":0}))):
            with self.subTest(path=path):
                f=fixture();fn(f[path])
                with self.assertRaises(ValueError):S.prior_late_hold(f.__getitem__)
if __name__=="__main__":unittest.main(verbosity=2)
