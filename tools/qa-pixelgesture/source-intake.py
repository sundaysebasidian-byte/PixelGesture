#!/usr/bin/env python3
"""Exact one-creation QA branch and official prior v9 immutable producer binding."""
import hashlib,json,os,pathlib,re,subprocess,sys,urllib.request
P=pathlib.Path(__file__).resolve().parent
REPO="sundaysebasidian-byte/PixelGesture";RID=1340725880;OWNER=292981763
BASE="0493cab86a3fc4aa083a5088c64546915572ef07";HEAD="5f7149f617379024ecf64bb666ef7b99257bb667";TREE="3495eeb90a35a8008823e656035d18f88b1b6f51"
REF="refs/heads/qa/pixelgesture-native-darwin-hvf-20261230";CHECKOUT="66929c011c5056a1a4cf9336c43c1c392a82cb3a"
ADDED={".github/workflows/pixelgesture-native-one-shot.yml"}|{"tools/qa-pixelgesture/"+n for n in ("native-smoke.py","image.py","image-pin.json","readiness.py","source-intake.py","launcher.py","producer.json","verify-result.py","test-integrated.py","prior-host-hold.json","prior-image-hold.json","test-modern-image.py","ui-tree/AndroidManifest.xml","ui-tree/UiTreeInstrumentation.java","ui-tree/build.py","ui-tree/parse.py","test-ui-tree.py","prior-modern-hold.json","prior-late-hold.json","darwin-owner.py","test-darwin-owner.py","test-hvf-prior.py") }
def need(v,m):
    if not v:raise ValueError(m)
def strict_json(b):
    def pairs(rows):
        d={}
        for k,v in rows:need(k not in d,"duplicate JSON");d[k]=v
        return d
    return json.loads(b,object_pairs_hook=pairs)
def git(cwd,*args):return subprocess.check_output(["git","--no-replace-objects",*args],cwd=cwd,timeout=20)
def oid(kind,b):return hashlib.sha1(kind+b" "+str(len(b)).encode()+b"\0"+b).hexdigest()
def tree_of(rows):
    d={}
    for k,v in rows.items():
        here=d;parts=k.split("/")
        for x in parts[:-1]:here=here.setdefault(x,{})
        here[parts[-1]]=v
    def rec(x):
        body=[]
        for name,v in sorted(x.items(),key=lambda p:(p[0]+("/" if isinstance(p[1],dict) else "")).encode()):
            mode,h=("40000",rec(v)) if isinstance(v,dict) else v
            body.append(mode.encode()+b" "+name.encode()+b"\0"+bytes.fromhex(h))
        return oid(b"tree",b"".join(body))
    return rec(d)
def source(root,env,event):
    repo=event["repository"];need(repo["id"]==RID and repo["owner"]["id"]==OWNER and repo["full_name"]==REPO,"exact official repo event")
    need(env.get("GITHUB_REPOSITORY")==REPO and env.get("GITHUB_REPOSITORY_ID")==str(RID) and env.get("GITHUB_REPOSITORY_OWNER_ID")==str(OWNER) and env.get("RUNNER_ENVIRONMENT")=="github-hosted" and env.get("GITHUB_ACTIONS")=="true","standard public same-owner runner")
    need(event.get("created") is True and event.get("deleted") is False and env.get("GITHUB_EVENT_NAME")=="push" and event.get("ref")==env.get("GITHUB_REF")==REF and env.get("GITHUB_RUN_ATTEMPT")=="1","one exact branch creation attempt1")
    head=git(root,"rev-parse","HEAD").decode().strip();need(head==env.get("GITHUB_SHA")==event.get("after"),"actual QA checkout")
    raw=git(root,"cat-file","commit",head);need(oid(b"commit",raw)==head,"actual commit bytes")
    hdr=raw.split(b"\n\n",1)[0].splitlines();parents=[x[7:].decode() for x in hdr if x.startswith(b"parent ")];tr=[x[5:].decode() for x in hdr if x.startswith(b"tree ")]
    need(parents==[HEAD] and len(tr)==1,"sole exact formal PR parent")
    leaves={}
    for row in git(root,"ls-tree","-r","-z","HEAD").split(b"\0"):
        if not row:continue
        v,name=row.split(b"\t");mode,typ,h=v.decode().split();need(typ=="blob" and name.decode() not in leaves,"exact regular tree roster");leaves[name.decode()]=[mode,h]
    need(tree_of(leaves)==tr[0] and set(ADDED)<=set(leaves),"actual QA tree and complete added roster")
    product={n:r for n,r in leaves.items() if n not in ADDED}
    need(len(product)==96 and tree_of(product)==TREE and len(leaves)==96+len(ADDED),"no shipping changes")
    return {"qa_head":head,"qa_tree":tr[0],"product_head":HEAD,"product_tree":TREE,"parent":HEAD,"qa_added":sorted(ADDED),"product_leaves":96,"qa_leaves":len(leaves)}
class NoRedirect(urllib.request.HTTPRedirectHandler):
    def redirect_request(self,*a,**k):return None
def api(token,path):
    need(path.startswith("/") and ".." not in path and "://" not in path,"exact official route")
    q=urllib.request.Request("https://api.github.com/repos/"+REPO+path,headers={"Authorization":"Bearer "+token,"Accept":"application/vnd.github+json","X-GitHub-Api-Version":"2022-11-28"})
    with urllib.request.build_opener(NoRedirect()).open(q,timeout=25) as r:
        need(r.status==200,"official API status");b=r.read(4_000_001);need(len(b)<=4_000_000,"bounded API");return strict_json(b)
def producer(p,get):
    s=p["source"];need(s["head"]==HEAD and s["tree"]==TREE and s["checkout"]==CHECKOUT and s["checkout_parents"]==[BASE,HEAD] and s["run_id"]==52671032895 and s["attempt"]==1 and p["producer_job"]==163002135290,"exact previously independently verified source pin")
    r=get("/actions/runs/52671032895")
    need(r["id"]==52671032895 and r["repository"]["id"]==RID and r["head_sha"]==HEAD and r["run_attempt"]==1 and r["event"]=="pull_request" and r["path"].split("@")[0]==".github/workflows/android-ci.yml" and r["status"]=="completed" and r["conclusion"]=="success","actual producer run")
    j=get("/actions/jobs/163002135290");need(j["id"]==163002135290 and j["run_id"]==r["id"] and j["name"]=="verify" and j["status"]=="completed" and j["conclusion"]=="success","actual producer job")
    for name in ("Run verification and builds","Upload debug APK","Collect exact unsigned release intake","Upload exact unsigned intake"):
        x=[x for x in j["steps"] if x["name"]==name];need(len(x)==1 and x[0]["conclusion"]=="success","actual producer step "+name)
    arts=get("/actions/runs/52671032895/artifacts?per_page=100");need(arts["total_count"]==2 and len(arts["artifacts"])==2,"exact two official artifacts")
    for pin in p["artifacts"]:
        rows=[x for x in arts["artifacts"] if x["id"]==pin["id"]];need(len(rows)==1,"official actual artifact id")
        a=rows[0];need(not a["expired"] and all(a[k]==pin[k] for k in ("id","name","size_in_bytes","digest","workflow_run")),"exact artifact metadata")
    pr=get("/pulls/15");need(pr["state"]=="open" and pr["draft"] and pr["head"]["sha"]==HEAD and pr["base"]["sha"]==BASE and pr["head"]["repo"]["id"]==pr["base"]["repo"]["id"]==RID,"current owner draft same source")
    b=get("/git/ref/heads/main");need(b["object"]["sha"]==BASE,"current main unchanged")
    co=get("/git/commits/"+CHECKOUT);need(co["sha"]==CHECKOUT and co["tree"]["sha"]==TREE and [x["sha"] for x in co["parents"]]==[BASE,HEAD],"actual original formal checkout")
    return {"producer_run":r["id"],"producer_job":j["id"],"actual_artifacts":[x["id"] for x in p["artifacts"]],"checkout":CHECKOUT,"source":HEAD,"tree":TREE,"status":"ACTUAL_OFFICIAL_SOURCE_AND_ARTIFACT_GATE_PASS"}
def prior_host_hold(get):
    p=strict_json((P/"prior-host-hold.json").read_bytes())
    need(p["status"]=="HOLD_HOST_KVM_PERMISSION_ERRNO13" and p["run_id"]==52673093352 and p["job_id"]==163008837764 and p["raw_artifact"]==18208403076 and p["raw_sha256"]=="51835182ba8be1033a13d36d4c7741fbecf024d9b9172d3908e5ba02c10efd0e" and p["native_cases_executed"]==0 and p["image_download"] is False and p["emulator_launched"] is False,"exact frozen original actual host HOLD")
    r=get("/actions/runs/52673093352");j=get("/actions/jobs/163008837764");a=get("/actions/artifacts/18208403076")
    need(r["id"]==p["run_id"] and r["head_sha"]==p["qa_head"] and r["run_attempt"]==1 and r["event"]=="push" and r["status"]=="completed" and r["conclusion"]=="failure" and r["repository"]["id"]==RID,"prior actual sole failed hosted run")
    need(j["id"]==p["job_id"] and j["run_id"]==r["id"] and j["conclusion"]=="failure","prior actual job")
    for name,state in (("Exact one-shot source and official v9 producer intake","success"),("Effective KVM and host resource preflight without grants","failure"),("Fresh official pinned AOSP36 image after effective KVM only","skipped"),("One owned Android guest, lifecycle plus fresh historical picker","skipped"),("Preserve scoped actual native or HOLD evidence","success")):
        x=[x for x in j["steps"] if x["name"]==name];need(len(x)==1 and x[0]["conclusion"]==state,"exact prior failed-only host boundary")
    need(a["id"]==p["raw_artifact"] and a["digest"]=="sha256:"+p["raw_sha256"] and a["size_in_bytes"]==p["raw_bytes"] and a["workflow_run"]["id"]==r["id"],"prior raw official immutable artifact")
    return {"status":"ACTUAL_PREVIOUS_KVM_OPEN_HOLD_NO_NATIVE","run":r["id"],"job":j["id"],"raw_artifact":a["id"],"raw_sha256":p["raw_sha256"]}
def prior_image_hold(get):
    p=strict_json((P/"prior-image-hold.json").read_bytes())
    need(p=={"acl_restored":True,"actual_blocker":"ValueError: actual installed system and fresh userdata","actual_kvm_api":12,"actual_one_uid":1001,"actual_sdk_manager_install_complete":True,"apk_installed":False,"artifact":18210020433,"attempt":1,"before_after_acl_sha256":"cd2e67f3b009d5683569ac8c3c2155f8206ff6aef030d0d761a63be7b4d243c8","emulator_launched":False,"job":163014469132,"native_cases_executed":0,"no_new_permission_scope":True,"qa_head":"8871f5f441febbc7f365d1d311c8db9aa6492047","qa_tree":"b1f9721b9e202a6397b8d1fc206eebe2b9aeded8","raw_bytes":77176,"raw_crc":13,"raw_sha256":"9883982539fcd5d31fe58f7366479050756246dd34da02b998aae126c4cbcb52","run":52674818757,"schema":"pixelgesture-acl-actual-native-HOLD-v1","status":"ACTUAL_KVM_CAPABILITY_AND_EXACT_RESTORE_PASS_IMAGE_LAYOUT_HOLD"},"exact prior routine ACL and modern image-layout hold")
    r=get("/actions/runs/52674818757");j=get("/actions/jobs/163014469132");a=get("/actions/artifacts/18210020433")
    need(r["id"]==p["run"] and r["head_sha"]==p["qa_head"] and r["run_attempt"]==1 and r["event"]=="push" and r["status"]=="completed" and r["conclusion"]=="failure" and r["repository"]["id"]==RID,"prior actual sole image-layout failed run")
    need(j["id"]==p["job"] and j["run_id"]==r["id"] and j["status"]=="completed" and j["conclusion"]=="failure","prior actual image-layout job")
    for name,state in (("Exact one-shot source and official v9 producer intake","success"),("Read-only host resource and exact KVM-open boundary","success"),("One temporary numeric runner UID ACL only if actual open EACCES","success"),("Fresh official pinned AOSP36 image after effective KVM only","failure"),("One owned Android guest, lifecycle plus fresh historical picker","skipped"),("Always restore exact original device ACL and owned UID","success"),("Preserve scoped actual native or HOLD evidence","success")):
        x=[x for x in j["steps"] if x["name"]==name];need(len(x)==1 and x[0]["conclusion"]==state,"exact prior failed-only image boundary")
    need(a["id"]==p["artifact"] and a["digest"]=="sha256:"+p["raw_sha256"] and a["size_in_bytes"]==p["raw_bytes"] and a["workflow_run"]["id"]==r["id"],"prior image raw official immutable artifact")
    return {"status":p["status"],"run":r["id"],"job":j["id"],"raw_artifact":a["id"],"raw_sha256":p["raw_sha256"],"kvm_api":12,"restored_acl":True,"native_executed":0}
def prior_modern_hold(get):
    raw=(P/"prior-modern-hold.json").read_bytes();need(hashlib.sha256(raw).hexdigest()=="c8622edc7f54b630b53b5c413d806664184ca6caeb230f5b7ce5f3723f4d112b","exact actual prior modern drift compact")
    p=strict_json(raw);need(p["status"]=="ACTUAL_MODERN_IMAGE_AND_UI_HELPER_PASS_KVM_UID_LOST_BEFORE_LAUNCH_HOLD" and p["run"]==52678059570 and p["job"]==163025146239 and p["raw_artifact"]==18210376931 and p["raw_sha256"]=="67e16395beb275ec1cec4d4ddfcc4bcf449e1646d19d08398d6e7e9b5de482cc" and p["exact_acl_restored"] is p["only_owned_mask_later"] is p["modern_image_actual_match"] is True and p["post_grant_actual_api"]==12 and p["guest_launched"] is p["apk_installed"] is False and p["native_cases_executed"]==0,"actual prior same-scope environment boundary")
    r=get("/actions/runs/52678059570");j=get("/actions/jobs/163025146239");a=get("/actions/artifacts/18210376931")
    need(r["id"]==p["run"] and r["head_sha"]==p["qa_head"] and r["run_attempt"]==1 and r["event"]=="push" and r["status"]=="completed" and r["conclusion"]=="failure" and r["repository"]["id"]==RID,"prior actual sole postgrant lost-UID run")
    need(j["id"]==p["job"] and j["run_id"]==r["id"] and j["status"]=="completed" and j["conclusion"]=="failure","prior actual modern prerequisite job")
    for name,state in (("Exact one-shot source and official v9 producer intake","success"),("One temporary numeric runner UID ACL only if actual open EACCES","success"),("Fresh official pinned AOSP36 image after effective KVM only","success"),("Build exact public-SDK self-target UI helper with ephemeral QA certificate","success"),("One owned Android guest, lifecycle plus fresh historical picker","failure"),("Always restore exact original device ACL and owned UID","success"),("Preserve scoped actual native or HOLD evidence","success")):
        x=[x for x in j["steps"] if x["name"]==name];need(len(x)==1 and x[0]["conclusion"]==state,"exact actual modern prelaunch boundary")
    need(a["id"]==p["raw_artifact"] and a["digest"]=="sha256:"+p["raw_sha256"] and a["size_in_bytes"]==p["raw_bytes"] and a["workflow_run"]["id"]==r["id"],"prior exact modern raw official artifact")
    return {"status":p["status"],"run":r["id"],"job":j["id"],"raw_artifact":a["id"],"raw_sha256":p["raw_sha256"],"modern_image":True,"helper_build":True,"kvm_lost_before_launch":True,"acl_restored":True,"native_executed":0}
def prior_late_hold(get):
    raw=(P/"prior-late-hold.json").read_bytes();need(hashlib.sha256(raw).hexdigest()=="e8fe3e3060923e2b8e1f41e0514b3d26a7c8000d6413ad24b9db28388a09a217","exact actual Linux route closure compact")
    p=strict_json(raw);need(p["status"]=="LINUX_KVM_ROUTE_STOPS_RECURRING_UID_DISAPPEARANCE_NO_GUEST" and p["run"]==52679684243 and p["job"]==163030489141 and p["raw_artifact"]==18212270160 and p["raw_sha256"]=="92866d06c104996aed3520b1aa4912b5f3f69dd958b86944e1edd7820c5baa45" and p["original_acl_restored"] is p["no_further_linux_KVM_regrant_or_retry"] is p["actual_fresh_avd_prepared_no_mutable_data"]["legacy_userdata_absent"] is True and p["first_postgrant_actual_api"]==12 and p["emulator_spawned"] is p["apk_installed"] is False and p["native_cases_executed"]==0,"exact Linux permission route stopped, no native credit")
    r=get("/actions/runs/52679684243");j=get("/actions/jobs/163030489141");a=get("/actions/artifacts/18212270160")
    need(r["id"]==p["run"] and r["head_sha"]==p["qa_head"] and r["run_attempt"]==1 and r["event"]=="push" and r["status"]=="completed" and r["conclusion"]=="failure" and r["repository"]["id"]==RID,"prior actual sole late lease failure")
    need(j["id"]==p["job"] and j["run_id"]==r["id"] and j["status"]=="completed" and j["conclusion"]=="failure","prior actual final Linux job")
    for name,state in (("Exact one-shot source and official v9 producer intake","success"),("Fresh official pinned AOSP36 image after exact readonly host admission","success"),("Build exact public-SDK self-target UI helper with ephemeral QA certificate","success"),("One owned Android guest, lifecycle plus fresh historical picker","failure"),("Always restore exact original device ACL and owned UID","success"),("Preserve scoped actual native or HOLD evidence","success")):
        x=[x for x in j["steps"] if x["name"]==name];need(len(x)==1 and x[0]["conclusion"]==state,"prior actual Linux postgrant failure boundary")
    need(a["id"]==p["raw_artifact"] and a["digest"]=="sha256:"+p["raw_sha256"] and a["size_in_bytes"]==p["raw_bytes"] and a["workflow_run"]["id"]==r["id"],"prior exact official final Linux raw archive")
    return {"status":p["status"],"run":r["id"],"job":j["id"],"raw_artifact":a["id"],"raw_sha256":p["raw_sha256"],"linux_route_stopped":True,"actual_cases":0}
def main():
    root=pathlib.Path(os.environ["GITHUB_WORKSPACE"]);out=pathlib.Path(os.environ["RUNNER_TEMP"])/"pixelgesture-native-results"
    out.mkdir(mode=0o700,exist_ok=False)
    s=source(root,os.environ,strict_json(pathlib.Path(os.environ["GITHUB_EVENT_PATH"]).read_bytes()))
    token=os.environ.get("GH_READ_TOKEN","");need(20<=len(token)<=8192,"read-only official GitHub token")
    a=producer(strict_json((P/"producer.json").read_bytes()),lambda x:api(token,x))
    prior=prior_host_hold(lambda x:api(token,x))
    image_prior=prior_image_hold(lambda x:api(token,x))
    modern_prior=prior_modern_hold(lambda x:api(token,x))
    late_prior=prior_late_hold(lambda x:api(token,x))
    (out/"official-source-intake.json").write_text(json.dumps({"source":s,"producer":a,"prior_host_hold":prior,"prior_image_hold":image_prior,"prior_modern_hold":modern_prior,"prior_late_hold":late_prior},sort_keys=True,indent=2)+"\n")
    print(json.dumps({"source":s,"producer":a,"prior_host_hold":prior,"prior_image_hold":image_prior,"prior_modern_hold":modern_prior,"prior_late_hold":late_prior},sort_keys=True))
if __name__=="__main__":main()
