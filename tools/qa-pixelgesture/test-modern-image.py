"""Actual small-file controls, pinned official modern schema; no emulator or fake native pass."""
import binascii,copy,hashlib,importlib.util,json,pathlib,tempfile,unittest
P=pathlib.Path(__file__).resolve().parent
def mod(n):
 s=importlib.util.spec_from_file_location(n,P/(n+".py"));m=importlib.util.module_from_spec(s);s.loader.exec_module(m);return m
I=mod("image");S=mod("source-intake")
MARKER=b"This special file tells the host side to keep the data partition empty.\n\nSee b/326479561 for more details.\n"
def pin(raw):return {"bytes":len(raw),"crc32":"%08x"%binascii.crc32(raw),"sha256":hashlib.sha256(raw).hexdigest()}
class Modern(unittest.TestCase):
 def test_exact_official_marker_and_critical_member_sizes(self):
  self.assertEqual(pin(MARKER),I.pin["modern_members"]["data/empty_data_disk"])
  self.assertEqual({k:I.pin["modern_members"][k]["bytes"] for k in ("system.img","vendor.img","kernel-ranchu","ramdisk.img","build.prop")},{"system.img":1898971136,"vendor.img":103809024,"kernel-ranchu":20489216,"ramdisk.img":2184138,"build.prop":5281})
  self.assertEqual(I.pin["data_seed"],"empty_ext4_marker_no_legacy_userdata")
  self.assertNotIn("userdata.img",I.pin["modern_members"])
 def test_closed_member_integrity_and_seed(self):
  with tempfile.TemporaryDirectory() as td:
   root=pathlib.Path(td).resolve();(root/"data").mkdir();rows={"system.img":b"closed system fixture","vendor.img":b"closed vendor fixture","data/empty_data_disk":MARKER};expected={n:pin(b) for n,b in rows.items()}
   for n,b in rows.items():(root/n).write_bytes(b)
   self.assertEqual(I.actual_members(root,expected),expected)
   for name,new in (("system.img",b"x"*len(rows["system.img"])),("vendor.img",b"x"),("data/empty_data_disk",b"x"*len(MARKER))):
    (root/name).write_bytes(new)
    with self.assertRaises(ValueError):I.actual_members(root,expected)
    (root/name).write_bytes(rows[name])
   (root/"userdata.img").write_bytes(b"legacy")
   with self.assertRaises(ValueError):I.actual_members(root,expected)
   (root/"userdata.img").unlink();(root/"userdata.img").symlink_to(root/"missing")
   with self.assertRaises(ValueError):I.actual_members(root,expected)
   (root/"userdata.img").unlink();(root/"vendor.img").unlink()
   with self.assertRaises((OSError,ValueError)):I.actual_members(root,expected)
   (root/"vendor.img").symlink_to(root/"system.img")
   with self.assertRaises(ValueError):I.actual_members(root,expected)
 def test_fresh_avd_owned_roster_rejects_inherited_state(self):
  with tempfile.TemporaryDirectory() as td:
   root=pathlib.Path(td).resolve();home=root/"avds";home.mkdir();name="pixelgesture-qa-1234567890abcdef";d=home/(name+".avd");d.mkdir();(home/(name+".ini")).write_text("closed")
   (d/"config.ini").write_text("closed fixture")
   self.assertEqual(I.fresh_avd(root,name)["launch_flags"],["-wipe-data","-no-snapshot"])
   for leaf in ("userdata.img","userdata-qemu.img","userdata-qemu.img.qcow2","snapshots","quickbootChoice.ini"):
    (d/leaf).write_text("closed old state")
    with self.assertRaises(ValueError):I.fresh_avd(root,name)
    (d/leaf).unlink()
   (d/"foreign").symlink_to(d/"config.ini")
   with self.assertRaises(ValueError):I.fresh_avd(root,name)
   (d/"foreign").unlink();(home/"foreign.ini").write_text("closed foreign")
   with self.assertRaises(ValueError):I.fresh_avd(root,name)
 def test_prior_actual_image_hold_official_identity(self):
  p=json.loads((P/"prior-image-hold.json").read_bytes())
  states=(("Exact one-shot source and official v9 producer intake","success"),("Read-only host resource and exact KVM-open boundary","success"),("One temporary numeric runner UID ACL only if actual open EACCES","success"),("Fresh official pinned AOSP36 image after effective KVM only","failure"),("One owned Android guest, lifecycle plus fresh historical picker","skipped"),("Always restore exact original device ACL and owned UID","success"),("Preserve scoped actual native or HOLD evidence","success"))
  f={"/actions/runs/52674818757":{"id":p["run"],"head_sha":p["qa_head"],"run_attempt":1,"event":"push","status":"completed","conclusion":"failure","repository":{"id":S.RID}},"/actions/jobs/163014469132":{"id":p["job"],"run_id":p["run"],"status":"completed","conclusion":"failure","steps":[{"name":n,"conclusion":s} for n,s in states]},"/actions/artifacts/18210020433":{"id":p["artifact"],"digest":"sha256:"+p["raw_sha256"],"size_in_bytes":p["raw_bytes"],"workflow_run":{"id":p["run"]}}}
  self.assertEqual(S.prior_image_hold(f.__getitem__)["native_executed"],0)
  for path,mutate in (("/actions/runs/52674818757",lambda x:x.update(run_attempt=2)),("/actions/jobs/163014469132",lambda x:x["steps"][3].update(conclusion="success")),("/actions/jobs/163014469132",lambda x:x["steps"][5].update(conclusion="failure")),("/actions/artifacts/18210020433",lambda x:x.update(digest="sha256:"+"0"*64))):
   altered=copy.deepcopy(f);mutate(altered[path])
   with self.assertRaises(ValueError):S.prior_image_hold(altered.__getitem__)
if __name__=="__main__":unittest.main(verbosity=2)
