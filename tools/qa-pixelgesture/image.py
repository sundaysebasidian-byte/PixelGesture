"""Pinned official AOSP36 metadata and fresh SDK Manager installation receipts."""
import binascii,hashlib,json,re,sys,urllib.request,xml.etree.ElementTree as ET
from pathlib import Path
P=Path(__file__).resolve().parent
pin=json.loads((P/"image-pin.json").read_bytes())
URL=pin["repository"];PACKAGE=pin["package"]
def need(v,m):
    if not v:raise ValueError(m)
def one(el,n):
    a=[x for x in el if x.tag.rsplit("}",1)[-1]==n];need(len(a)==1,"exact "+n);return a[0]
def t(el,n):return one(el,n).text
def package(raw,kind):
    need(0<len(raw)<=2*1024*1024 and b"<!DOCTYPE" not in raw.upper() and b"<!ENTITY" not in raw.upper(),"bounded official package XML")
    n=[x for x in ET.fromstring(raw).iter() if x.tag.rsplit("}",1)[-1]==kind and x.get("path")==PACKAGE]
    need(len(n)==1,"exact AOSP36 image")
    n=n[0];d=one(n,"type-details");need(t(d,"api-level")=="36" and t(d,"abi")=="x86_64" and t(one(d,"tag"),"id")=="default","stock API36 ABI")
    rev=one(n,"revision");v={x.tag.rsplit("}",1)[-1]:x.text for x in rev}
    need(len(v)==len(rev) and v.get("major")=="2" and set(v)<={"major","minor","micro"} and all(v.get(k,"0")=="0" for k in ("minor","micro")),"exact image revision2")
    return n
def remote(raw):
    n=package(raw,"remotePackage");need(one(n,"channelRef").get("ref")=="channel-0","stable image")
    c=one(one(one(n,"archives"),"archive"),"complete")
    need(t(c,"size")==str(pin["bytes"]) and t(c,"url")==pin["archive"].split("/")[-1] and t(c,"checksum")==pin["official_sha1"],"exact official archive metadata")
    alg=one(c,"checksum").get("type")
    # Older official sys-img2-1 schema omits type (SHA1 checksum is schema-defined).
    need(alg in (None,"sha1") and len(t(c,"checksum"))==40,"official SHA1")
    return {"catalog_sha256":hashlib.sha256(raw).hexdigest(),**pin}
def emulator_remote(raw):
    need(0<len(raw)<=8*1024*1024 and b"<!DOCTYPE" not in raw.upper() and b"<!ENTITY" not in raw.upper(),"bounded emulator catalog")
    nodes=[]
    for n in ET.fromstring(raw).iter():
        if n.tag.rsplit("}",1)[-1]!="remotePackage" or n.get("path")!="emulator":continue
        ch=[x for x in n if x.tag.rsplit("}",1)[-1]=="channelRef"]
        if len(ch)==1 and ch[0].get("ref")=="channel-0":nodes.append(n)
    need(len(nodes)==1,"one stable official emulator")
    n=nodes[0];v=one(n,"revision")
    need(".".join(t(v,k) for k in ("major","minor","micro"))==pin["emulator"]["revision"],"exact current stable emulator version")
    a=[x for x in one(n,"archives") if x.tag.rsplit("}",1)[-1]=="archive" and t(x,"host-os")=="macosx" and t(x,"host-bits")=="64"]
    need(len(a)==1,"stable Intel Darwin emulator archive")
    c=one(a[0],"complete");e=pin["emulator"]
    need(t(c,"url")==e["darwin_archive"] and t(c,"size")==str(e["bytes"]) and t(c,"checksum")==e["sha1"],"exact stable Intel Darwin emulator checksum")
    return {"catalog_sha256":hashlib.sha256(raw).hexdigest(),**e}
def prop(raw,key):
    matches=re.findall(r"(?m)^"+re.escape(key)+r"\s*=\s*([^\r\n]+?)\s*$",raw.decode("ascii"))
    need(len(matches)==1,"exact source property "+key);return matches[0]
def no_link(path,leaf_file=True):
    need(path.is_absolute() and path == path.resolve(strict=True),"exact no-symlink path")
    need(path.is_file() if leaf_file else path.is_dir(),"exact regular installed path")
def actual_members(p,expected):
    need(not (p/"userdata.img").exists() and not (p/"userdata.img").is_symlink(),"modern revision2 has no legacy userdata.img")
    physical={}
    for name,expected_member in expected.items():
        f=p/name;no_link(f);need(f.stat().st_size==expected_member["bytes"],"exact official installed image member size: "+name)
        h=hashlib.sha256();crc=0;size=0
        with f.open("rb") as stream:
            while True:
                chunk=stream.read(1024*1024)
                if not chunk:break
                h.update(chunk);crc=binascii.crc32(chunk,crc);size+=len(chunk)
        actual={"bytes":size,"crc32":f"{crc:08x}","sha256":h.hexdigest()}
        need(all(actual[k]==v for k,v in expected_member.items()),"exact official installed member integrity: "+name)
        physical[name]=actual
    return physical
def fresh_avd(root,avd):
    avdhome=root/"avds";avdpath=avdhome/(avd+".avd");index=avdhome/(avd+".ini")
    no_link(root,False);no_link(avdhome,False);no_link(avdpath,False);no_link(index);no_link(avdpath/"config.ini")
    need({p.name for p in avdhome.iterdir()}=={avdpath.name,index.name},"sole newly owned AVD")
    rows={}
    for f in sorted(avdpath.rglob("*")):
        rel=f.relative_to(avdpath).as_posix();need(not f.is_symlink(),"no inherited AVD symlink")
        need(not any(x.startswith(("userdata","snapshot","quickboot")) for x in rel.lower().split("/")),"no inherited data/snapshot seed in new AVD")
        need(f.is_dir() or f.is_file(),"only regular AVD inventory")
        if f.is_file():
            need(f.stat().st_size<=8*1024*1024,"bounded prelaunch AVD config inventory")
            rows[rel]={"bytes":f.stat().st_size,"sha256":hashlib.sha256(f.read_bytes()).hexdigest()}
    return {"schema":"pixelgesture-fresh-modern-avd-prelaunch-v1","name":avd,"legacy_userdata_absent":True,"snapshots_absent":True,"config_files":rows,"index_sha256":hashlib.sha256(index.read_bytes()).hexdigest(),"launch_flags":["-wipe-data","-no-snapshot"],"seed":"empty_ext4_marker_no_legacy_userdata"}
def installed(sdk,out):
    sdk=sdk.resolve(strict=True)
    p=sdk/"system-images/android-36/default/x86_64";pp=p/"package.xml";sp=p/"source.properties";ep=sdk/"emulator/source.properties"
    no_link(p,False)
    for f in (pp,sp,ep):no_link(f)
    package(pp.read_bytes(),"localPackage");need(prop(sp.read_bytes(),"Pkg.Revision")=="2" and prop(sp.read_bytes(),"AndroidVersion.ApiLevel")=="36","installed revision2/API36")
    ver=prop(ep.read_bytes(),"Pkg.Revision");need(ver==pin["emulator"]["revision"],"exact installed stable host emulator")
    physical=actual_members(p,pin["modern_members"])
    r={"official":remote((out/"official-image-catalog.xml").read_bytes()),"emulator_official":emulator_remote((out/"official-emulator-catalog.xml").read_bytes()),"installed_package_sha256":hashlib.sha256(pp.read_bytes()).hexdigest(),"source_properties_sha256":hashlib.sha256(sp.read_bytes()).hexdigest(),"actual_emulator_revision":ver,"emulator_properties_sha256":hashlib.sha256(ep.read_bytes()).hexdigest(),"actual_members":physical,"data_seed":pin["data_seed"],"legacy_userdata_absent":True,"custody":"SDK Manager published archive checksum; actual installed members sizes/CRCs matched official central directory, marker and build.prop SHA matched official bytes, installed SHA measured; no separate full archive byte hash claimed"}
    (out/"installed-image-receipt.json").write_text(json.dumps(r,sort_keys=True,indent=2)+"\n")
def main():
    mode,out,*args=sys.argv[1:];out=Path(out)
    if mode=="fetch":
        with urllib.request.urlopen(URL,timeout=30) as r:
            need(r.status==200 and r.geturl()==URL,"official catalog HTTP identity");data=r.read(2*1024*1024+1)
        remote(data);(out/"official-image-catalog.xml").open("xb").write(data)
        emurl=pin["emulator"]["repository"]
        with urllib.request.urlopen(emurl,timeout=30) as r:
            need(r.status==200 and r.geturl()==emurl,"official emulator catalog HTTP");raw=r.read(8*1024*1024+1)
        emulator_remote(raw);(out/"official-emulator-catalog.xml").open("xb").write(raw)
    elif mode=="installed":installed(Path(args[0]),out)
    else:raise ValueError("exact image mode")
if __name__=="__main__":main()
