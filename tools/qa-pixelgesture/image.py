"""Pinned official AOSP36 metadata and fresh SDK Manager installation receipts."""
import hashlib,json,re,sys,urllib.request,xml.etree.ElementTree as ET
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
    a=[x for x in one(n,"archives") if x.tag.rsplit("}",1)[-1]=="archive" and t(x,"host-os")=="linux"]
    need(len(a)==1,"stable Linux emulator archive")
    c=one(a[0],"complete");e=pin["emulator"]
    need(t(c,"url")==e["linux_archive"] and t(c,"size")==str(e["bytes"]) and t(c,"checksum")==e["sha1"],"exact stable Linux emulator checksum")
    return {"catalog_sha256":hashlib.sha256(raw).hexdigest(),**e}
def prop(raw,key):
    matches=re.findall(r"(?m)^"+re.escape(key)+r"\s*=\s*([^\r\n]+?)\s*$",raw.decode("ascii"))
    need(len(matches)==1,"exact source property "+key);return matches[0]
def installed(sdk,out):
    p=sdk/"system-images/android-36/default/x86_64";pp=p/"package.xml";sp=p/"source.properties";ep=sdk/"emulator/source.properties"
    for f in (p,pp,sp,ep):need(f.exists() and not f.is_symlink(),"installed exact metadata path")
    package(pp.read_bytes(),"localPackage");need(prop(sp.read_bytes(),"Pkg.Revision")=="2","installed revision2")
    ver=prop(ep.read_bytes(),"Pkg.Revision");need(ver==pin["emulator"]["revision"],"exact installed stable host emulator")
    physical={}
    for name in ("system.img","vendor.img","kernel-ranchu","ramdisk.img","userdata.img"):
        f=p/name
        if f.is_file():
            need(not f.is_symlink() and 0<f.stat().st_size<=8*1024**3,"bounded installed image member")
            with f.open("rb") as stream:physical[name]={"bytes":f.stat().st_size,"sha256":hashlib.file_digest(stream,"sha256").hexdigest()}
    need("system.img" in physical and "userdata.img" in physical,"actual installed system and fresh userdata")
    r={"official":remote((out/"official-image-catalog.xml").read_bytes()),"emulator_official":emulator_remote((out/"official-emulator-catalog.xml").read_bytes()),"installed_package_sha256":hashlib.sha256(pp.read_bytes()).hexdigest(),"source_properties_sha256":hashlib.sha256(sp.read_bytes()).hexdigest(),"actual_emulator_revision":ver,"emulator_properties_sha256":hashlib.sha256(ep.read_bytes()).hexdigest(),"actual_members":physical,"custody":"official SDK Manager validates published archive checksum; no separate archive byte hash claimed"}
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
