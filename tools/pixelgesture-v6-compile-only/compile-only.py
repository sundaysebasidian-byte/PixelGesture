#!/usr/bin/env python3
"""Inert original V6 source compile. No APK, signing, device or credentials."""
import hashlib,json,os,pathlib,subprocess,sys,tempfile,urllib.request,urllib.parse,zipfile
P=pathlib.Path(__file__).resolve().parent
BASE="b2e0d551de1b95c08421cc65b67a24451936685e"
BASE_TREE="49ced5d2ac70c14bd2fff60e243d90981be910d4"
REF="refs/heads/qa/pixelgesture-v6-compile-only-r3-20270102"
SDK = {
 "build":("https://dl.google.com/android/repository/build-tools_r36_linux.zip",63737259,"5d9ac77fb6ff43d9da518a337b4fcf8f9097113df531d99ccefe80ef7ce8250b",
          "android-16/lib/d8.jar","d8.jar","4097ff9c46c185c6e7214da7fe9b1befb5adeea5cc9ca349270e0249904f9240"),
 "platform":("https://dl.google.com/android/repository/platform-37.0_r02.zip",67281901,"840b23e827f96e64aea4c89a1194aac3dc5f6bad37edb231c5c795d890330e8d",
             "android-37.0/android.jar","android.jar","bf1b4387cc7ca94fc6ef684f040d9d16fbf16248e181819f020736ea2053f177")
}
TEST_CLASSES={
 "ManagedRules$ExactPersistence.class","ManagedRules$NamedPersistence.class","ManagedRules$PersistenceObservation.class",
 "ManagedRules$SafNode.class","ManagedRules$SafTarget.class","ManagedRules.class",
 "PixelGestureManagedInstrumentation$1.class","PixelGestureManagedInstrumentation$2.class",
 "PixelGestureManagedInstrumentation$3.class","PixelGestureManagedInstrumentation$Accumulator.class",
 "PixelGestureManagedInstrumentation$Node.class","PixelGestureManagedInstrumentation$Tree.class",
 "PixelGestureManagedInstrumentation.class"
}
HARNESS={"ManagedHarnessActivity.class"}
def need(ok,reason):
 if not ok:raise RuntimeError(reason)
def sha(path):
 h=hashlib.sha256()
 with path.open("rb") as f:
  for data in iter(lambda:f.read(1024*1024),b""):h.update(data)
 return h.hexdigest()
def pin(path):return {"bytes":path.stat().st_size,"sha256":sha(path)}
def command(args,timeout=90):
 result=subprocess.run([str(x) for x in args],capture_output=True,text=True,timeout=timeout)
 if result.returncode:
  print(result.stdout[-3000:]+result.stderr[-3000:],file=sys.stderr)
  raise RuntimeError("exact compile tool exit "+str(result.returncode))
 return result
def preflight():
 e=os.environ
 need(e.get("GITHUB_ACTIONS")=="true" and e.get("RUNNER_ENVIRONMENT")=="github-hosted" and e.get("GITHUB_REPOSITORY_ID")=="1340725880" and e.get("GITHUB_REPOSITORY_OWNER_ID")=="292981763" and e.get("GITHUB_ACTOR_ID")=="292981763" and e.get("GITHUB_REF")==REF and e.get("GITHUB_JOB")=="compile-only" and e.get("GITHUB_RUN_ATTEMPT")=="1","exact hosted, single dry branch only")
 need(not any(e.get(k) for k in ("ACTIONS_ID_TOKEN_REQUEST_TOKEN","ACTIONS_ID_TOKEN_REQUEST_URL","GOOGLE_APPLICATION_CREDENTIALS","GH_TOKEN")),"no OIDC, Google or GitHub token admitted")
 head=e["GITHUB_SHA"]
 need(command(["git","rev-list","--parents","-n1","HEAD"]).stdout.strip()==head+" "+BASE,"exact original candidate parent")
 need(command(["git","rev-parse","HEAD^1^{tree}"]).stdout.strip()==BASE_TREE,"exact original product tree")
 names=set(command(["git","diff","--name-only","HEAD^","HEAD"]).stdout.splitlines())
 expected={".github/workflows/pixelgesture-v6-compile-only.yml",*["tools/pixelgesture-v6-compile-only/"+n for n in
             ("ManagedRules.java","ManagedHarnessActivity.java","PixelGestureManagedInstrumentation.java","PickerRulesCompileTest.java","compile-only.py","source-pins.sha256","README.md")]}
 need(names==expected and not command(["git","status","--porcelain"]).stdout,"only 8 new dry QA leaves")
 need(command(["git","diff","--name-only","--diff-filter=ACDMRTUXB","HEAD^","HEAD"]).stdout and
      set(command(["git","diff","--name-only","--diff-filter=A","HEAD^","HEAD"]).stdout.splitlines())==expected,"all original product files unchanged")
 return head
def get_sdk(root,spec):
 url,size,digest,member,name,file_sha=spec
 path=root/(name+".official.zip")
 h=hashlib.sha256();total=0
 with urllib.request.urlopen(urllib.request.Request(url),timeout=120) as response,path.open("xb") as out:
  need(response.status==200 and urllib.parse.urlsplit(response.geturl()).scheme=="https" and urllib.parse.urlsplit(response.geturl()).hostname=="dl.google.com","official locked SDK origin")
  while True:
   chunk=response.read(1024*1024)
   if not chunk:break
   total+=len(chunk);need(total<=size,"SDK download size cap");h.update(chunk);out.write(chunk)
 need(total==size and h.hexdigest()==digest,"exact official SDK archive")
 dst=root/name
 with zipfile.ZipFile(path) as z:
  need(len(z.namelist())==len(set(z.namelist())) and z.namelist().count(member)==1 and z.testzip() is None,"unique exact official SDK CRC")
  with z.open(member) as source,dst.open("xb") as out:
   for data in iter(lambda:source.read(1024*1024),b""):out.write(data)
 need(sha(dst)==file_sha,"exact official SDK tool")
 path.unlink()
 return dst
def exact_class_paths(classes):
 actual={x.relative_to(classes).as_posix():x for x in classes.rglob("*.class")}
 groups={"test":sorted("io/pixelgesture/qa/managed/"+x for x in TEST_CLASSES),
         "harness":sorted("io/pixelgesture/qa/managed/harness/"+x for x in HARNESS)}
 expected=set(groups["test"]+groups["harness"])
 need(set(actual)==expected and len(actual)==14,"exact package-qualified V6 class roster")
 return groups,actual

def compile_exact(root):
 java=pathlib.Path(os.environ["JAVA_HOME"])/"bin/java";javac=java.with_name("javac")
 version=command([java,"-version"]).stderr.splitlines()
 jvc=command([javac,"-version"]).stdout.strip()
 need(version[0].startswith('openjdk version "17.') and jvc.startswith("javac 17."),"actual configured official JDK17")
 pure=root/"pure";pure.mkdir()
 command([javac,"-source","8","-target","8","-d",pure,P/"ManagedRules.java",P/"PickerRulesCompileTest.java"])
 pure_out=command([java,"-cp",pure,"io.pixelgesture.qa.managed.PickerRulesCompileTest"]).stdout.strip()
 need(pure_out=="PG_V6_PURE_SYNTHETIC passed=41 rejected=6 no_device=true","actual pure matcher controls")
 print(pure_out,flush=True)
 android=get_sdk(root,SDK["platform"]);d8=get_sdk(root,SDK["build"])
 classes=root/"classes";classes.mkdir()
 native=P/"PixelGestureManagedInstrumentation.java"
 need(native.read_bytes().count(b'EXPECTED_PROJECT="UNBOUND_SEPARATE_PIXELGESTURE_SPARK_PROJECT"')==1,"must remain unbound")
 command([javac,"-source","8","-target","8","-bootclasspath",android,"-d",classes,P/"ManagedRules.java",native,P/"ManagedHarnessActivity.java"])
 groups,actual=exact_class_paths(classes)
 result={}
 for name,roster in groups.items():
  dest=root/name;dest.mkdir()
  command([java,"-cp",d8,"com.android.tools.r8.D8","--min-api","36","--lib",android,"--output",dest,*[actual[x] for x in roster]])
  need(set(p.name for p in dest.iterdir())=={"classes.dex"},"exact inert dex output")
  dex=dest/"classes.dex";need(dex.read_bytes().startswith(b"dex\n"),"actual D8 output")
  if name=="test":need(b"UNBOUND_SEPARATE_PIXELGESTURE_SPARK_PROJECT" in dex.read_bytes(),"unbound string remains in actual DEX")
  result[name]=pin(dex)
 need(not any(root.rglob("*.apk")) and not any(root.rglob("*.p12")) and not any(root.rglob("*.jks")),"no package or signing key generated")
 return {"jdk":version,"javac":jvc,"pure":pure_out,"sdk":{"android.jar":pin(android),"d8.jar":pin(d8)},"classRoster":{name:pin(path) for name,path in sorted(actual.items())},"inertDex":result,"unbound":True}
def main():
 head=preflight()
 ev=pathlib.Path(os.environ["RUNNER_TEMP"])/"pg-v6-compile-only-receipt";ev.mkdir(mode=0o700)
 with tempfile.TemporaryDirectory(prefix="pg-v6-dry.",dir=os.environ["RUNNER_TEMP"]) as t:
  detail=compile_exact(pathlib.Path(t))
 receipt={"schema":"pixelgesture-v6-source-only-compile","head":head,"productParent":BASE,"productTree":BASE_TREE,
          "sourcePins":{p.name:pin(p) for p in sorted(P.iterdir()) if p.is_file()},
          "actualHostedJDK17":True,"actualAndroidSDK37AndD8":True,"actualNativeDevice":False,
          "actualProjectAccess":False,"privateDraftAccess":False,"signedAPKGenerated":False,"productionKeyAccess":False,
          "temporaryCompileRetired":not pathlib.Path(t).exists(),"detail":detail}
 (ev/"receipt.json").write_text(json.dumps(receipt,indent=2,sort_keys=True)+"\n")
 print("PG_V6_ACTUAL_HOSTED_COMPILE_ONLY_PASS no_native=true no_project=true no_apk=true")
if __name__=="__main__":main()
