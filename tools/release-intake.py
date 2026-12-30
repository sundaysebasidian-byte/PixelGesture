#!/usr/bin/env python3
"""Collect existing official unsigned release APK, never build/sign/publish."""
import argparse, hashlib, json, os, pathlib, re, shutil, stat, subprocess, zipfile
REPO="sundaysebasidian-byte/PixelGesture"; REPO_ID=1340725880; OWNER_ID=292981763
PACKAGE="com.pixelgesture.next"
PERMS={"android.permission.VIBRATE","android.permission.INTERNET","android.permission.REQUEST_INSTALL_PACKAGES"}
SHA40=re.compile(r"[0-9a-f]{40}")
SHA64=re.compile(r"[0-9a-f]{64}")
MAX=16*1024*1024
def need(ok, message):
    if not ok: raise ValueError(message)
def unique_json(path):
    def pairs(rows):
        d={}
        for k,v in rows:
            need(k not in d,"duplicate JSON key"); d[k]=v
        return d
    return json.loads(path.read_bytes(),object_pairs_hook=pairs)
def digest(p): return hashlib.sha256(p.read_bytes()).hexdigest()
def cmd(*args,cwd=None):
    p=subprocess.run(args,cwd=cwd,stdout=subprocess.PIPE,stderr=subprocess.PIPE,timeout=45,check=True)
    return p.stdout.decode("utf-8").strip()
def checkout(root, env, event):
    need(env.get("GITHUB_REPOSITORY")==REPO and env.get("GITHUB_REPOSITORY_ID")==str(REPO_ID),"repository identity")
    need(env.get("RUNNER_ENVIRONMENT")=="github-hosted" and env.get("GITHUB_ACTIONS")=="true","official standard runner")
    repo=event["repository"]; need(repo["id"]==REPO_ID and repo["full_name"]==REPO and repo["owner"]["id"]==OWNER_ID,"event repository")
    head=cmd("git","rev-parse","HEAD",cwd=root); tree=cmd("git","rev-parse","HEAD^{tree}",cwd=root)
    # Checkout is intentionally shallow in the existing CI. Read the immutable commit
    # object itself, not revision walking (which may hide the ordered parents).
    raw=subprocess.check_output(["git","--no-replace-objects","cat-file","commit",head],cwd=root,timeout=15)
    need(hashlib.sha1(b"commit "+str(len(raw)).encode()+b"\0"+raw).hexdigest()==head,"actual commit object")
    hdr=raw.split(b"\n\n",1)[0].splitlines()
    roots=[x[5:].decode("ascii") for x in hdr if x.startswith(b"tree ")]
    parents=[x[7:].decode("ascii") for x in hdr if x.startswith(b"parent ")]
    need(roots==[tree],"commit tree")
    need(all(SHA40.fullmatch(x) for x in [head,tree,*parents]),"Git hashes")
    need(head==env.get("GITHUB_SHA"),"workflow checkout")
    action=env.get("GITHUB_EVENT_NAME")
    if action=="pull_request":
        pr=event["pull_request"]; base,tip=pr["base"],pr["head"]
        need(base["repo"]["id"]==tip["repo"]["id"]==REPO_ID and base["ref"]=="main","same-owner PR main")
        need(parents==[base["sha"],tip["sha"]] and env.get("GITHUB_REF")==f"refs/pull/{pr['number']}/merge","ordered actual PR checkout")
        product_head=tip["sha"]; number=pr["number"]
    elif action=="push":
        need(event["ref"]==env.get("GITHUB_REF")=="refs/heads/main" and event["after"]==head,"main push")
        product_head=head; number=None
    else: raise ValueError("unsupported event for intake")
    run,attempt=env.get("GITHUB_RUN_ID",""),env.get("GITHUB_RUN_ATTEMPT","")
    need(run.isdecimal() and int(run)>0 and attempt.isdecimal() and int(attempt)>0,"producer identity")
    return {"repository":REPO,"repository_id":REPO_ID,"owner_id":OWNER_ID,"event":action,"pull_request":number,
      "head":product_head,"checkout":head,"checkout_parents":parents,"tree":tree,"run_id":int(run),"attempt":int(attempt)}
def declared_version(root):
    src=(root/"app/build.gradle").read_text("utf-8")
    code=re.findall(r"(?m)^\s*versionCode\s+(\d+)\s*$",src)
    name=re.findall(r'(?m)^\s*def releaseVersion = "(\d+\.\d+\.\d+)"\s*$',src)
    need(len(code)==len(name)==1 and int(code[0])>0,"unique source version")
    need(re.search(r'(?m)^\s*versionName releaseVersion\s*$',src) and re.search(r'(?m)^\s*applicationId "com\.pixelgesture\.next"\s*$',src),"source package/version name")
    return int(code[0]),name[0]
def inspect_apk(p, aapt2, align, version, debug=False):
    need(p.is_file() and not p.is_symlink() and 0<p.stat().st_size<=MAX,"bounded regular APK")
    with zipfile.ZipFile(p) as z, p.open("rb") as f:
        ns=z.namelist()
        need(len(ns)==len(set(ns)) and 3<=len(ns)<=1024,"member uniqueness/count")
        need(all(not n.startswith("/") and "\\" not in n and not any(part in ("",".","..") for part in n.rstrip("/").split("/")) for n in ns),"safe ZIP paths")
        need(all(stat.S_IFMT(x.external_attr>>16) in (0,stat.S_IFREG,stat.S_IFDIR) and x.file_size<=MAX for x in z.infolist()),"safe members")
        need(sum(x.file_size for x in z.infolist())<=MAX*4 and z.testzip() is None,"ZIP bounds/CRC")
        need({"AndroidManifest.xml","classes.dex","resources.arsc"}<=set(ns),"required APK content")
        need(not any(n.startswith("lib/") or n.endswith(".so") for n in ns),"Java-only APK")
        if not debug:
            need(not any(re.fullmatch(r"META-INF/(?:MANIFEST\.MF|[^/]+\.(?:SF|RSA|DSA|EC)|SIG-[^/]+)",n,re.I) for n in ns),"no v1 signature")
            need(z.start_dir>=16,"central directory")
            f.seek(z.start_dir-16); need(f.read(16)!=b"APK Sig Block 42","no APK Signing Block")
    b=cmd(str(aapt2),"dump","badging",str(p))
    pack=re.search(r"(?m)^package: name='([^']+)' versionCode='(\d+)' versionName='([^']+)'",b)
    need(pack is not None and (pack[1],int(pack[2]),pack[3])==(PACKAGE,*version),"actual APK package/version")
    need(re.findall(r"(?m)^(?:minSdkVersion|sdkVersion):'(\d+)'$",b)==["30"] and re.findall(r"(?m)^targetSdkVersion:'(\d+)'$",b)==["33"],"SDK levels")
    perms=re.findall(r"(?m)^uses-permission: name='([^']+)'",b)
    need(len(perms)==len(PERMS) and set(perms)==PERMS,"exact permissions")
    need(bool(re.search(r"(?m)^application-debuggable$",b))==debug,"debug flag")
    need(re.findall(r"(?m)^launchable-activity: name='([^']+)'",b)==["com.pixelgesture.MainActivity"],"launcher")
    cmd(str(align),"-c","4",str(p))
    return {"package":PACKAGE,"version_code":version[0],"version_name":version[1],"bytes":p.stat().st_size,"sha256":digest(p),"members":len(ns),"sdk_min":30,"sdk_target":33,"permissions":sorted(PERMS),"native_libraries":0,"unsigned":not debug}
def main():
    p=argparse.ArgumentParser(description=__doc__); p.add_argument("--root",type=pathlib.Path,required=True); p.add_argument("--sdk",type=pathlib.Path,required=True); p.add_argument("--out",type=pathlib.Path,required=True); a=p.parse_args()
    root=a.root.resolve(strict=True); env=os.environ
    e=unique_json(pathlib.Path(env["GITHUB_EVENT_PATH"])); bind=checkout(root,env,e)
    version=declared_version(root)
    need(a.out.parent.resolve(strict=True)==pathlib.Path(env["RUNNER_TEMP"]).resolve(strict=True),"runner-private output")
    apkdir=root/"app/build/outputs/apk/release"; files=list(apkdir.glob("*.apk"))
    need(len(files)==1 and files[0].name=="app-release-unsigned.apk","exact one release output")
    apk=files[0]
    t=a.sdk/"build-tools/33.0.2"; info=inspect_apk(apk,t/"aapt2",t/"zipalign",version)
    a.out.mkdir(mode=0o700,exist_ok=False)
    target=a.out/"release-unsigned.apk"; shutil.copyfile(apk,target)
    need(digest(target)==info["sha256"] and target.stat().st_size==info["bytes"],"post-copy exact identity")
    receipt={"schema":"pixelgesture-official-unsigned-intake-v1","status":"UNSIGNED_INTAKE_ONLY","source":bind,"apk":info,
      "native_acceptance":False,"production_signing":False,"published":False}
    (a.out/"manifest.json").write_text(json.dumps(receipt,sort_keys=True,indent=2)+"\n")
    print(json.dumps(receipt,sort_keys=True))
if __name__=="__main__": main()
