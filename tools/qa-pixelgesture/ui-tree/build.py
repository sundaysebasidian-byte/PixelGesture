#!/usr/bin/env python3
"""Isolated QA-only APK build from pinned SDK33 public APIs; test-only ephemeral cert."""
import argparse,hashlib,json,os,pathlib,re,secrets,shutil,subprocess,tempfile,urllib.request,zipfile
P=pathlib.Path(__file__).resolve().parent
JAR_SHA="fd628aa21321859a9035c6aae4b084b7d3fdb3f230be5cd5ec76541e32f7c963"
PKG="io.pixelgesture.qa.tree"
RUNNER=PKG+"/.UiTreeInstrumentation"
def need(v,m):
    if not v:raise ValueError(m)
def sha(p):
    with p.open("rb") as f:return hashlib.file_digest(f,"sha256").hexdigest()
def run(args,timeout=90):
    r=subprocess.run([str(x) for x in args],capture_output=True,timeout=timeout,check=False)
    need(r.returncode==0,"QA build failed: "+str(pathlib.Path(args[0]).name)+" exit="+str(r.returncode)+" output="+(r.stdout+r.stderr).decode(errors="replace")[:1200])
    return r.stdout.decode(errors="replace")
def exact_jar(p):return p.is_file() and not p.is_symlink() and p.stat().st_size==27139018 and sha(p)==JAR_SHA
def select_sdk_jar(sdk,temp):
    # Installed platform metadata can differ on a hosted image. Only this exact
    # official known Android SDK33 revision is admissible; no different SDK fallback.
    existing=sdk/"platforms/android-33/android.jar"
    if exact_jar(existing):return existing,"installed_exact_official_jar"
    archive=temp/"platform-33-ext3_r03.zip";url="https://dl.google.com/android/repository/platform-33-ext3_r03.zip"
    with urllib.request.urlopen(url,timeout=40) as r,archive.open("xb") as f:
        need(r.status==200 and r.geturl()==url,"exact official SDK33 archive route")
        count=0;h=hashlib.sha256();h1=hashlib.sha1()
        while True:
            b=r.read(1024*1024)
            if not b:break
            count+=len(b);need(count<=67334237,"bounded exact SDK33 archive");f.write(b);h.update(b);h1.update(b)
    need(count==67334237 and h.hexdigest()=="b32b10f787867987f03ae8e101d217e053a9065b7136379fb353b388379aed1d" and h1.hexdigest()=="394bc86d8d3452aa4d419b67743025a6fb2cd9d0","exact official SDK33 archive bytes")
    jar=temp/"android-33.jar"
    with zipfile.ZipFile(archive) as z,jar.open("xb") as f:
        member=[x for x in z.infolist() if x.filename=="android-13/android.jar"]
        need(len(member)==1 and member[0].file_size==27139018,"exact official API member")
        with z.open(member[0]) as src:shutil.copyfileobj(src,f)
    need(exact_jar(jar),"exact extracted official API jar");archive.unlink()
    return jar,"downloaded_exact_pinned_official_jar"
def build(out,jar,aapt,alignment,compiler,d8,signer,keytool,jar_route="local_closed_exact_official_jar"):
    need(exact_jar(jar),"exact official SDK33 API jar")
    out.mkdir(mode=0o700,exist_ok=False)
    with tempfile.TemporaryDirectory(prefix="qa-ui-build-",dir=out) as tmp:
        root=pathlib.Path(tmp);classes=root/"classes";classes.mkdir();dex=root/"dex";dex.mkdir()
        run(compiler+["-source","8","-target","8","-classpath",jar,"-d",classes,P/"UiTreeInstrumentation.java"])
        compiled=sorted(classes.rglob("*.class"));need([x.relative_to(classes).as_posix() for x in compiled]==["io/pixelgesture/qa/tree/UiTreeInstrumentation.class"],"exact single source class")
        run(d8+["--min-api","30","--lib",jar,"--output",dex,*compiled]);need([x.name for x in dex.iterdir()]==["classes.dex"],"exact one helper DEX")
        skeleton=root/"skeleton.apk";raw=root/"raw.apk";aligned=root/"aligned.apk";key=root/"synthetic-only.p12"
        run([aapt,"link","-I",jar,"--manifest",P/"AndroidManifest.xml","-o",skeleton])
        with zipfile.ZipFile(skeleton) as z,zipfile.ZipFile(raw,"w") as w:
            need(z.testzip() is None and "AndroidManifest.xml" in z.namelist() and "classes.dex" not in z.namelist(),"exact manifest skeleton")
            for m in z.infolist():w.writestr(m,z.read(m))
            w.write(dex/"classes.dex","classes.dex",compress_type=zipfile.ZIP_STORED)
        run([alignment,"-f","4",raw,aligned]);run([alignment,"-c","4",aligned])
        password=secrets.token_hex(24)
        run([keytool,"-genkeypair","-keystore",key,"-storetype","PKCS12","-alias","qa-only","-storepass",password,"-keyalg","RSA","-keysize","2048","-validity","2","-dname","CN=Isolated PixelGesture UI Test Only"])
        apk=out/"qa-ui.apk"
        run(signer+["sign","--ks",key,"--ks-key-alias","qa-only","--ks-pass","pass:"+password,"--v1-signing-enabled","false","--v2-signing-enabled","true","--v3-signing-enabled","false","--v4-signing-enabled","false","--out",apk,aligned])
        # Key is synthetic and task-owned. Never export or retain it.
        key.unlink();need(not key.exists(),"synthetic private key removed")
        cert=run(signer+["verify","--verbose","--print-certs",apk]);badging=run([aapt,"dump","badging",apk]);run([alignment,"-c","4",apk]);
        matches=re.findall(r"(?m)^Signer #1 certificate SHA-256 digest: ([0-9a-f]{64})$",cert)
        need(len(matches)==1 and "Verified using v2 scheme (APK Signature Scheme v2): true" in cert,"actual ephemeral QA certificate")
        need(re.findall(r"(?m)^package: name='([^']+)'",badging)==[PKG] and len(re.findall(r"(?m)^(?:minSdkVersion|sdkVersion):'(30)'$",badging))==1 and "targetSdkVersion:'33'" in badging and not any(x.startswith(("uses-permission","native-code:","launchable-activity:")) for x in badging.splitlines()),"isolated helper identity, no permissions/activity/native code")
        xml=run([aapt,"dump","xmltree",apk,"--file","AndroidManifest.xml"])
        need(re.findall(r"(?m)^\s*E: (\S+)",xml)==["manifest","uses-sdk","application","instrumentation"] and re.findall(r'(?m)^\s*A: (?:android:|http://schemas.android.com/apk/res/android:)targetPackage\([^)]*\)="([^"]+)"',xml)==[PKG],"exact no-component/no-permission self-target instrumentation manifest")
        with zipfile.ZipFile(apk) as z:
            names=z.namelist();need(z.testzip() is None and len(names)==len(set(names)) and set(names)<={"AndroidManifest.xml","classes.dex","resources.arsc"} and {"AndroidManifest.xml","classes.dex"}<=set(names),"exact helper APK roster")
            dexsha=hashlib.sha256(z.read("classes.dex")).hexdigest()
        need(0<apk.stat().st_size<=512*1024,"bounded test-only helper APK")
        receipt={"schema":"pixelgesture-public-sdk-ui-tree-helper-v1","package":PKG,"runner":RUNNER,"flag":1,"apk_sha256":sha(apk),"apk_bytes":apk.stat().st_size,"cert_sha256":matches[0],"dex_sha256":dexsha,"sdk_jar_sha256":JAR_SHA,"sdk_jar_route":jar_route,"source_sha256":sha(P/"UiTreeInstrumentation.java"),"manifest_sha256":sha(P/"AndroidManifest.xml"),"synthetic_key_removed":True,"product_apk_changed":False}
        (out/"receipt.json").write_text(json.dumps(receipt,sort_keys=True,indent=2)+"\n")
    need(set(x.name for x in out.iterdir())=={"qa-ui.apk","receipt.json"},"only test APK and public receipt retained")
    print(json.dumps(receipt,sort_keys=True));return receipt
if __name__=="__main__":
    p=argparse.ArgumentParser();p.add_argument("--out",required=True,type=pathlib.Path);p.add_argument("--sdk",type=pathlib.Path);p.add_argument("--closed-jar",type=pathlib.Path);p.add_argument("--closed-ecj",type=pathlib.Path);p.add_argument("--closed-d8",type=pathlib.Path);p.add_argument("--closed-signer",type=pathlib.Path);p.add_argument("--closed-aapt",type=pathlib.Path);p.add_argument("--closed-zipalign",type=pathlib.Path);a=p.parse_args()
    if a.sdk:
        need(not any((a.closed_jar,a.closed_ecj,a.closed_d8,a.closed_signer,a.closed_aapt,a.closed_zipalign)),"official actual build route only")
        sdk=a.sdk.resolve(strict=True);bt=sdk/"build-tools/33.0.2";java=pathlib.Path(os.environ["JAVA_HOME"])/"bin"
        with tempfile.TemporaryDirectory(prefix="pixelgesture-ui-api-",dir=a.out.resolve().parent) as t:
            jar,route=select_sdk_jar(sdk,pathlib.Path(t));build(a.out.resolve(),jar,bt/"aapt2",bt/"zipalign",[java/"javac"],[java/"java","-cp",bt/"lib/d8.jar","com.android.tools.r8.D8"],[bt/"apksigner"],java/"keytool",route)
    else:
        need(all((a.closed_jar,a.closed_ecj,a.closed_d8,a.closed_signer,a.closed_aapt,a.closed_zipalign)),"complete local closed SDK inputs");args=(a.closed_jar,a.closed_aapt,a.closed_zipalign,["java","-jar",a.closed_ecj],["java","-cp",a.closed_d8,"com.android.tools.r8.D8"],["java","-jar",a.closed_signer],pathlib.Path(shutil.which("keytool")))
        build(a.out.resolve(),*args)
