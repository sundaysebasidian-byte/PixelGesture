#!/usr/bin/env python3
"""Exact official APK intake and disposable synthetic fixture build. No Google auth/network, no production signing key."""
import base64,hashlib,io,json,os,pathlib,re,secrets,shutil,subprocess,sys,urllib.error,urllib.parse,urllib.request,zipfile
P=pathlib.Path(__file__).resolve().parent; QA=P/'runner-source'; C=json.loads((QA/'native-contract.json').read_bytes()); APP=C['candidate']; SIG=C['signed_upgrade']; R='sundaysebasidian-byte/PixelGesture'
class Hold(RuntimeError):pass
def need(ok,n):
 if not ok:raise Hold(n)
def h(b):return hashlib.sha256(b).hexdigest()
def pin(p):return {'bytes':p.stat().st_size,'sha256':h(p.read_bytes())}
class NoRedirect(urllib.request.HTTPRedirectHandler):
 def redirect_request(self,*a,**k):return None
def response(url,headers=None,maxsize=2000000,redir=False):
 u=urllib.parse.urlsplit(url);need(u.scheme=='https' and u.port in (None,443) and not(u.username or u.password or u.fragment),'HTTPS exact ingress')
 try:
  with urllib.request.build_opener(NoRedirect()).open(urllib.request.Request(url,headers=headers or {}),timeout=120) as r:
   need(r.status==200,'exact ingress HTTP');b=r.read(maxsize+1);need(len(b)<=maxsize,'exact ingress cap');return b
 except urllib.error.HTTPError as e:
  if redir and e.code in (301,302,303,307,308):
   loc=e.headers.get('Location','');v=urllib.parse.urlsplit(loc)
   need(v.scheme=='https' and v.port in (None,443) and not(v.username or v.password or v.fragment) and ((v.hostname or '').endswith('.githubusercontent.com') or (v.hostname or '').endswith('.blob.core.windows.net') or v.hostname=='objects.githubusercontent.com'),'GitHub authorized asset redirect only, no bearer forwarding')
   return response(loc,maxsize=maxsize)
  raise Hold('ingress HTTP '+str(e.code)) from None
def gj(path,token):
 need(path.startswith('/repos/'+R+'/') or path=='/user','only exact repository API')
 return json.loads(response('https://api.github.com'+path,{'Authorization':'Bearer '+token,'Accept':'application/vnd.github+json','X-GitHub-Api-Version':'2022-11-28'}))
def public_payloads(out,token,d):
 need(d['repo_id']==1340725880 and d['owner_id']==292981763 and d['tag']=='v0.7.1' and d['head']==APP['head'] and d['signed_new_sha256']==SIG['new']['sha256'] and d['release_id']==504449582 and d['signed_asset_id']==973783961,'exact frozen private draft pins')
 a=gj('/repos/'+R+'/actions/artifacts/'+str(APP['debug_artifact']),token)
 need(a['id']==APP['debug_artifact'] and a['workflow_run']['id']==APP['producer_run'] and a['workflow_run']['head_sha']==APP['head'] and a['workflow_run']['repository_id']==1340725880 and a['size_in_bytes']==110329 and a['digest']=='sha256:97b7dc9b13437a71fd3e2991cffcbf116fee3acf8fa4a7bd0740afe8e736e7d3' and not a['expired'],'exact official debug artifact')
 z=response('https://api.github.com/repos/'+R+'/actions/artifacts/'+str(APP['debug_artifact'])+'/zip',{'Authorization':'Bearer '+token,'Accept':'application/vnd.github+json'},120000,True)
 need(len(z)==a['size_in_bytes'] and h(z)==a['digest'][7:],'actual debug artifact ZIP bytes')
 with zipfile.ZipFile(io.BytesIO(z)) as f:
  need(f.testzip() is None and len(set(f.namelist()))==len(f.namelist()),'exact artifact CRC')
  n=[x for x in f.namelist() if x.endswith('.apk')];need(len(n)==1,'one exact debug APK');debug=f.read(n[0])
 # No auth for predecessor. Exact previously published bytes and cert.
 old=response('https://github.com/'+R+'/releases/download/v0.7.0/Pixel-Gesture-0.7.0.apk',maxsize=SIG['old']['bytes'],redir=True)
 # Existing public update manifest must still be original predecessor to exercise actual opt-in no-update status.
 update=response('https://sundaysebasidian-byte.github.io/PixelGesture/update.properties',maxsize=1000)
 need(len(update)==151 and h(update)=="f4bcfa0df14b16aa3bcbfdcaccc4a63953590de39e0bdb3770551217a85b0a27","actual exact original stable feed remains unchanged before test")
 for name,v,e in (('debug.apk',debug,{'bytes':APP['apk_bytes'],'sha256':APP['apk_sha256']}),('signed-old.apk',old,SIG['old'])):
  need(len(v)==e['bytes'] and h(v)==e['sha256'],'exact admitted public APK '+name);(out/name).write_bytes(v)
 return {'debug':pin(out/'debug.apk'),'signed_old':pin(out/'signed-old.apk'),'feed':{'bytes':len(update),'sha256':h(update)}}
def previous_dry(token,e):
 import importlib.util
 sp=importlib.util.spec_from_file_location('pg_matrix',P/'managed-matrix.py');m=importlib.util.module_from_spec(sp);sp.loader.exec_module(m)
 ci=m.expected_ci(e,'real')
 q=urllib.parse.urlencode({'branch':m.DRY_REF.removeprefix('refs/heads/'),'head_sha':ci['sha'],'event':'push','per_page':10})
 all0=gj('/repos/'+R+'/actions/runs?'+q,token);rs=[r for r in all0['workflow_runs'] if r.get('path')==m.WF]
 need(type(all0['total_count']) is int and 1<=all0['total_count']<10 and len(rs)==1,'one immutable precursor dry workflow')
 r=rs[0];need(type(r['id']) is int and r['head_sha']==ci['sha'] and r['head_branch']==m.DRY_REF.removeprefix('refs/heads/') and r['event']=='push' and r['run_attempt']==1 and r['status']=='completed' and r['conclusion']=='success','official same-commit dry success before real access')
 jobs=gj('/repos/'+R+'/actions/runs/'+str(r['id'])+'/jobs?filter=latest&per_page=10',token);rows=jobs['jobs']
 need(jobs['total_count']==2 and len(rows)==2 and {x['name'] for x in rows}=={'exact-dry','exact-real'},'official exact dry job roster')
 by={x['name']:x for x in rows};need(by['exact-dry']['conclusion']=='success' and by['exact-dry']['status']=='completed' and by['exact-real']['conclusion']=='skipped' and by['exact-real']['status']=='completed','official dry job succeeded, real was skipped')
 return {'run':r['id'],'head':r['head_sha'],'dry_success':True,'real_skipped':True}
def private_payload(out,token,d,mode):
 need(mode=='real','private draft ingress forbidden in dry preflight')
 release=gj('/repos/'+R+'/releases/'+str(d['release_id']),token)
 need(release['id']==d['release_id'] and release['tag_name']==d['tag'] and release['draft'] is True and release['target_commitish']==APP['head'] and not release.get('prerelease'),'exact same repository unpublished draft')
 assets=[x for x in release['assets'] if x['name']=='Pixel-Gesture-0.7.1.apk']
 need(len(assets)==1 and assets[0]['id']==d['signed_asset_id'] and assets[0]['size']==SIG['new']['bytes'] and assets[0]['digest']=='sha256:'+SIG['new']['sha256'],'exact private signed asset')
 signed=response('https://api.github.com/repos/'+R+'/releases/assets/'+str(d['signed_asset_id']),{'Authorization':'Bearer '+token,'Accept':'application/octet-stream'},SIG['new']['bytes'],True)
 need(len(signed)==SIG['new']['bytes'] and h(signed)==SIG['new']['sha256'],'exact admitted private signed APK');(out/'signed-new.apk').write_bytes(signed)
 return {'signed_new':pin(out/'signed-new.apk'),'release_id':d['release_id'],'signed_asset_id':d['signed_asset_id']}
def payloads(out,token,d,mode):
 need(mode in ('dry','real'),'exact explicit intake mode')
 a=public_payloads(out,token,d)
 if mode=='real':a.update(private_payload(out,token,d,mode))
 else:need(not (out/'signed-new.apk').exists(),'no private APK read in dry mode')
 return a
URLS={'build-tools.zip':('https://dl.google.com/android/repository/build-tools_r36_linux.zip',63737259,'5d9ac77fb6ff43d9da518a337b4fcf8f9097113df531d99ccefe80ef7ce8250b'),'platform.zip':('https://dl.google.com/android/repository/platform-37.0_r02.zip',67281901,'840b23e827f96e64aea4c89a1194aac3dc5f6bad37edb231c5c795d890330e8d')}
FILES={'build-tools.zip':{'android-16/aapt2':('aapt2','1a6a396b9cd071f7040071fdd108718cb98c3c9f4960044f373b288993d19eb7'),'android-16/zipalign':('zipalign','c5f559e946de5a9e7d58792181db20383b228877812136bc469d97ae00a43b0a'),'android-16/lib/apksigner.jar':('apksigner.jar','3716d9311e55d2b0918a2fd9d54ba9e406c5f6abeea700b287f11259bc163dec'),'android-16/lib64/libc++.so':('lib64/libc++.so','96a19cd2154a4423a61f8444e5d3148a608fa3033bc1a22285d19855a950d05a'),'android-16/lib/d8.jar':('d8.jar','4097ff9c46c185c6e7214da7fe9b1befb5adeea5cc9ca349270e0249904f9240')},'platform.zip':{'android-37.0/android.jar':('android.jar','bf1b4387cc7ca94fc6ef684f040d9d16fbf16248e181819f020736ea2053f177')}}
def sdk(root):
 root.mkdir(mode=0o700)
 for n,(url,size,digest) in URLS.items():
  b=response(url,maxsize=size);need(len(b)==size and h(b)==digest,'official exact locked Android SDK archive')
  with zipfile.ZipFile(io.BytesIO(b)) as z:
   need(z.testzip() is None and len(set(z.namelist()))==len(z.namelist()),'SDK archive CRC')
   for k,(dst,pin0) in FILES[n].items():
    data=z.read(k);need(h(data)==pin0,'exact SDK internal member');p=root/dst;p.parent.mkdir(exist_ok=True);p.write_bytes(data);p.chmod(0o700 if dst in ('aapt2','zipalign') else 0o600)
def run(a,env=None,check=True):
 r=subprocess.run([str(k) for k in a],env=env,capture_output=True,timeout=180)
 if check:need(r.returncode==0,'bounded local QA tool '+pathlib.Path(str(a[0])).name)
 return r
def cert(java,t,apk,required=None):
 r=run([java,'-jar',t/'apksigner.jar','verify','--verbose','--print-certs',apk])
 o=r.stdout.decode();a=re.findall(r'Signer #\d certificate SHA-256 digest: ([0-9a-f]{64})',o)
 need(len(a)==1 and (required is None or a[0]==required),'actual exact APK signer');return a[0]
def build(out,tools,java):
 s=(QA/'PixelGestureManagedInstrumentation.java').read_bytes();need(h(s)=='5ef009d75962b8d952df0eba984a1b19096f850a05dbcc0aa75a51cada1c7bc3','frozen V5 persistence source')
 old=b'EXPECTED_PROJECT="UNBOUND_SEPARATE_PIXELGESTURE_SPARK_PROJECT"';new=b'EXPECTED_PROJECT="pixelgesture-arm-qa"';need(s.count(old)==1,'exact one project literal');bound=s.replace(old,new);need(bound.replace(new,old)==s,'only exact project literal')
 src=out/'PixelGestureManagedInstrumentation.java';src.write_bytes(bound);cl=out/'classes';cl.mkdir()
 javac=java.with_name('javac');keytool=java.with_name('keytool')
 run([javac,'-source','8','-target','8','-bootclasspath',tools/'android.jar','-d',cl,QA/'ManagedRules.java',src,QA/'ManagedHarnessActivity.java'])
 tests=sorted((cl/'io/pixelgesture/qa/managed').glob('*.class'));need([x.name for x in tests]==['ManagedRules$ExactPersistence.class', 'ManagedRules$NamedPersistence.class', 'ManagedRules$PersistenceObservation.class', 'ManagedRules.class', 'PixelGestureManagedInstrumentation$1.class', 'PixelGestureManagedInstrumentation$2.class', 'PixelGestureManagedInstrumentation$3.class', 'PixelGestureManagedInstrumentation$Accumulator.class', 'PixelGestureManagedInstrumentation$Node.class', 'PixelGestureManagedInstrumentation$Tree.class', 'PixelGestureManagedInstrumentation.class'],'exact bound test class roster')
 password=secrets.token_hex(32);env=dict(os.environ,QA_FIXTURE_PASS=password);ks=out/'disposable-qa.p12'
 try:
  run([keytool,'-genkeypair','-alias','qa','-keyalg','RSA','-keysize','2048','-validity','2','-dname','CN=PixelGesture Disposable QA','-storetype','PKCS12','-keystore',ks,'-storepass:env','QA_FIXTURE_PASS','-keypass:env','QA_FIXTURE_PASS','-noprompt'],env)
  ks.chmod(0o600);result={};cs={}
  for k,classes in (('harness',[cl/'io/pixelgesture/qa/managed/harness/ManagedHarnessActivity.class']),('test',tests)):
   dex=out/(k+'-dex');dex.mkdir();sk=out/(k+'-skeleton.apk');raw=out/(k+'-raw.apk');u=out/(k+'-unsigned.apk');apk=out/(k+'.apk')
   run([tools/'aapt2','link','-I',tools/'android.jar','--manifest',QA/(k+'-manifest.xml.INERT'),'-o',sk,'--min-sdk-version','36','--target-sdk-version','36'])
   run([java,'-cp',tools/'d8.jar','com.android.tools.r8.D8','--min-api','36','--lib',tools/'android.jar','--output',dex,*classes])
   dx=(dex/'classes.dex').read_bytes();need(dx[:4]==b'dex\n','actual DEX')
   if k=='test':need(b'pixelgesture-arm-qa' in dx and b'UNBOUND_SEPARATE_PIXELGESTURE_SPARK_PROJECT' not in dx and SIG['new']['sha256'].encode() in dx,'exact bound synthetic DEX')
   with zipfile.ZipFile(sk) as zin, zipfile.ZipFile(raw,'x') as zout:
    need(zin.testzip() is None,'skeleton CRC')
    for i in zin.infolist():zout.writestr(i,zin.read(i.filename))
    zout.writestr('classes.dex',dx,compress_type=zipfile.ZIP_STORED)
   run([tools/'zipalign','-p','-f','4',raw,u]);run([tools/'zipalign','-c','-p','4',u])
   bad=run([tools/'aapt2','dump','badging',u]).stdout.decode();need("package: name='io.pixelgesture.qa.managed."+k+"'" in bad and 'uses-permission' not in bad and "minSdkVersion:'36'" in bad and "targetSdkVersion:'36'" in bad,'synthetic package/ABI no permissions')
   run([java,'-jar',tools/'apksigner.jar','sign','--ks',ks,'--ks-type','PKCS12','--ks-pass','env:QA_FIXTURE_PASS','--key-pass','env:QA_FIXTURE_PASS','--v1-signing-enabled','false','--v2-signing-enabled','true','--v3-signing-enabled','true','--v4-signing-enabled','false','--out',apk,u],env)
   cs[k]=cert(java,tools,apk);run([tools/'zipalign','-c','-p','4',apk])
   with zipfile.ZipFile(u) as a,zipfile.ZipFile(apk) as b:need(a.testzip() is None and b.testzip() is None and a.namelist()==b.namelist() and all(a.read(n)==b.read(n) for n in a.namelist()) and not any(n.startswith(('META-INF/','lib/')) for n in a.namelist()),'synthetic exact only QA payload')
   result[k]=pin(apk)
  need(cs['harness']==cs['test']!=SIG['new']['cert_sha256'],'disposable synthetic shared nonproduction cert')
  return {'apk_pins':result,'same_dummy_cert':cs['test'],'bound_java_sha256':h(bound),'actual_key_retired':True}
 finally:
  if ks.exists():ks.unlink()
  del env,password
def main():
 need(len(sys.argv)==2 and sys.argv[1] in ('dry','real'),'exact explicit mode')
 mode=sys.argv[1];import importlib.util
 sp=importlib.util.spec_from_file_location('pg_matrix',P/'managed-matrix.py');m=importlib.util.module_from_spec(sp);sp.loader.exec_module(m)
 m.expected_ci(os.environ,mode)
 token=os.environ.pop('GH_TOKEN');need(len(token)>20,'exact temporary GitHub token');os.umask(0o077);out=pathlib.Path(os.environ['RUNNER_TEMP'])/'pixelgesture-native-v3-input';out.mkdir(mode=0o700)
 try:
  d=json.loads((P/'private-intake.json').read_bytes());dry=previous_dry(token,os.environ) if mode=='real' else None;a=payloads(out,token,d,mode)
 finally:del token
 sdk(out/'sdk')
 home=pathlib.Path(os.environ['JAVA_HOME']);java=home/'bin/java'
 need(home.is_absolute() and all((home/'bin'/n).is_file() for n in ('java','javac','keytool')),'official configured Java17 tools')
 version=run([java,'-version']).stderr.decode();need(version.splitlines()[0]=='openjdk version "17.0.21.1" 2026-11-17' and 'Temurin-17.0.21.1+2' in version,'actual configured OpenJDK17')
 inputs=[('debug.apk',APP['debug_cert_sha256']),('signed-old.apk',SIG['old']['cert_sha256'])]
 if mode=='real':inputs.append(('signed-new.apk',SIG['new']['cert_sha256']))
 for n,expected in inputs:need(cert(java,out/'sdk',out/n,expected)==expected,'actual unchanged existing signer')
 result=build(out,out/'sdk',java);need(not(out/'disposable-qa.p12').exists(),'dummy QA key retired')
 ev=pathlib.Path(os.environ['RUNNER_TEMP'])/'pixelgesture-native-v3-evidence';ev.mkdir(mode=0o700)
 receipt={'mode':mode,'previous_dry':dry,'original':a,'fixtures':result,'actual_signed_candidate_not_resigned':True if mode=='real' else None,'private_draft_accessed':mode=='real','no_production_key':True,'runtime':{'python':sys.version.split()[0],'java':version.splitlines()[0],'java_runtime':version.splitlines()[1]},'actual_cert_sha256':{n:ex for n,ex in inputs}}
 (ev/'actual-intake.json').write_text(json.dumps(receipt,sort_keys=True)+'\n')
 print('Exact '+mode+' original inputs and separate synthetic QA fixtures verified',flush=True)
if __name__=='__main__':
 try:main()
 except Hold as e:raise SystemExit('HOLD '+str(e))
