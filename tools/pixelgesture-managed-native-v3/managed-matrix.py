#!/usr/bin/env python3
"""One project-only immutable-run Firebase Test Lab matrix. No service account key, no user account, no production signer."""
import base64,hashlib,importlib.util,io,json,os,pathlib,re,sys,time,urllib.request,urllib.parse,urllib.error,uuid
P=pathlib.Path(__file__).resolve().parent; QA=P/'runner-source'
C=json.loads((QA/'native-contract.json').read_bytes()); APP=C['candidate']; SIGN=C['signed_upgrade']
PROJECT='pixelgesture-arm-qa'; NUMBER='30326352013'; REPO='sundaysebasidian-byte/PixelGesture'; REPOID='1340725880'; OWNER='292981763'
REF='refs/heads/qa/pixelgesture-071-managed-arm36-v5-20270102'; DRY_REF='refs/heads/qa/pixelgesture-071-managed-arm36-v5-preflight-20270102'; WF='.github/workflows/pixelgesture-managed-arm36-v5.yml'; MODEL='MediumPhone.arm'; DEV='MediumPhone.arm-36-en-portrait'
POOL='pixelgesture-ci'; PROVIDER='github-qa-v3'; SA='pixelgesture-arm-runner@pixelgesture-arm-qa.iam.gserviceaccount.com'
RES='projects/'+NUMBER+'/locations/global/workloadIdentityPools/'+POOL+'/providers/'+PROVIDER
AUD='https://iam.googleapis.com/'+RES; STS_AUD='//iam.googleapis.com/'+RES
SCOPE='pixelgesture-managed-arm36-native-29-and-signed-upgrade-v3'; RUNNER='io.pixelgesture.qa.managed.PixelGestureManagedInstrumentation'; METHOD='testLifecycleAndFreshPicker'
ROOT='https://testing.googleapis.com/v1/projects/'+PROJECT+'/testMatrices'; TR='https://toolresults.googleapis.com/toolresults/v1beta3/projects/'+PROJECT
DIR='/sdcard/Android/data/io.pixelgesture.qa.managed.harness/files/pixelgesture-native'
PUSH={'debug_gcs_path':'/data/local/tmp/pixelgesture-v9-debug.apk','signed_old_gcs_path':'/data/local/tmp/pixelgesture-v8-signed-old.apk','signed_new_gcs_path':'/data/local/tmp/pixelgesture-v9-signed-new.apk'}
FILES={'harness_gcs_path':'harness.apk','test_gcs_path':'test.apk','debug_gcs_path':'debug.apk','signed_old_gcs_path':'signed-old.apk','signed_new_gcs_path':'signed-new.apk'}
HOSTS={'sts.googleapis.com','iamcredentials.googleapis.com','cloudbilling.googleapis.com','cloudresourcemanager.googleapis.com','testing.googleapis.com','toolresults.googleapis.com','storage.googleapis.com','serviceusage.googleapis.com','monitoring.googleapis.com'}
class Hold(RuntimeError):pass
def need(ok,msg):
 if not ok:raise Hold(msg)
def h(b):return hashlib.sha256(b).hexdigest()
def j(b):
 def pairs(rows):
  d={}
  for k,v in rows:need(k not in d,'duplicate JSON');d[k]=v
  return d
 return json.loads(b,object_pairs_hook=pairs)
def enc(v):return (json.dumps(v,sort_keys=True,separators=(',',':'))+'\n').encode()
def write(p,b):
 with p.open('xb') as f:f.write(b if isinstance(b,bytes) else enc(b))
class NoRedirect(urllib.request.HTTPRedirectHandler):
 def redirect_request(self,*a,**kw):return None
def request(url,token=None,body=None,method='GET',cap=2_000_000,kind='application/json',oidc=False):
 u=urllib.parse.urlsplit(url)
 need(u.scheme=='https' and u.port in (None,443) and not(u.username or u.password or u.fragment) and (u.hostname in HOSTS or oidc and (u.hostname or '').endswith('.actions.githubusercontent.com')),'exact TLS provider destination')
 head={'Accept':'application/json'}
 if token:head['Authorization']='Bearer '+token
 if u.hostname=='serviceusage.googleapis.com':head['x-goog-user-project']=PROJECT
 if body is not None:head['Content-Type']=kind
 try:
  with urllib.request.build_opener(NoRedirect()).open(urllib.request.Request(url,data=body,headers=head,method=method),timeout=60) as r:
   need(r.status in (200,201),'exact response status');b=r.read(cap+1);need(len(b)<=cap,'bounded response');return b
 except urllib.error.HTTPError as e:raise Hold('official '+str(u.hostname)+' HTTP '+str(e.code)) from None
def api(url,token,body=None,method=None,cap=2_000_000):
 return j(request(url,token,enc(body) if body is not None else (b'' if method=='POST' else None),method or ('POST' if body is not None else 'GET'),cap))
def expected_ci(e,mode='real'):
 need(mode in ('real','dry'),'exact immutable caller mode')
 ref=REF if mode=='real' else DRY_REF
 if mode=='dry':need(not any(e.get(k) for k in ('ACTIONS_ID_TOKEN_REQUEST_URL','ACTIONS_ID_TOKEN_REQUEST_TOKEN')),'dry preflight must not have OIDC permission')
 need(e.get('GITHUB_REPOSITORY')==REPO and e.get('GITHUB_REPOSITORY_ID')==REPOID and e.get('GITHUB_REPOSITORY_OWNER_ID')==OWNER and e.get('GITHUB_REF')==ref and e.get('GITHUB_EVENT_NAME')=='push' and e.get('GITHUB_RUN_ATTEMPT')=='1' and e.get('GITHUB_WORKFLOW_REF')==REPO+'/'+WF+'@'+ref and e.get('GITHUB_WORKFLOW_SHA')==e.get('GITHUB_SHA') and re.fullmatch(r'[0-9a-f]{40}',e.get('GITHUB_SHA','')) and re.fullmatch(r'[1-9][0-9]{5,29}',e.get('GITHUB_RUN_ID','')),'exact same first GitHub push/ref/owner/immutable workflow')
 return {'sha':e['GITHUB_SHA'],'run_id':e['GITHUB_RUN_ID']}
def claim_exact(c,ci,now):
 expected={'iss':'https://token.actions.githubusercontent.com','aud':AUD,'repository':REPO,'repository_id':REPOID,'repository_owner_id':OWNER,'ref':REF,'event_name':'push','run_attempt':'1','sha':ci['sha'],'workflow_ref':REPO+'/'+WF+'@'+REF,'workflow_sha':ci['sha'],'run_id':ci['run_id']}
 need(all(c.get(k)==v for k,v in expected.items()) and type(c.get('iat'))is int and type(c.get('exp'))is int and now-300<=c['iat']<=now+10 and now<c['exp']<=now+600,'actual exact short-lived immutable GitHub OIDC assertion')
def login(ci,e=os.environ):
 q=e.get('ACTIONS_ID_TOKEN_REQUEST_URL','');u=urllib.parse.urlsplit(q)
 need(u.scheme=='https' and (u.hostname or '').endswith('.actions.githubusercontent.com') and not any(k=='audience' for k,v in urllib.parse.parse_qsl(u.query)),'safe official GitHub OIDC request')
 q+=('&' if '?' in q else '?')+urllib.parse.urlencode({'audience':AUD});assertion=j(request(q,e['ACTIONS_ID_TOKEN_REQUEST_TOKEN'],oidc=True))['value']
 parts=assertion.split('.');need(len(parts)==3 and 100<len(assertion)<20000,'actual bounded OIDC assertion')
 raw=parts[1];claims=j(base64.urlsafe_b64decode(raw+'='*(-len(raw)%4)));claim_exact(claims,ci,int(time.time()))
 st=api('https://sts.googleapis.com/v1/token',None,{'grantType':'urn:ietf:params:oauth:grant-type:token-exchange','requestedTokenType':'urn:ietf:params:oauth:token-type:access_token','audience':STS_AUD,'scope':'https://www.googleapis.com/auth/cloud-platform','subjectTokenType':'urn:ietf:params:oauth:token-type:jwt','subjectToken':assertion})
 need(st.get('token_type') in ('Bearer','bearer') and type(st.get('access_token'))is str and type(st.get('expires_in'))is int and 0<st['expires_in']<=3600,'Google short-lived federated token')
 tmp=api('https://iamcredentials.googleapis.com/v1/projects/-/serviceAccounts/'+urllib.parse.quote(SA,safe='@.-')+':generateAccessToken',st['access_token'],{'scope':['https://www.googleapis.com/auth/cloud-platform'],'lifetime':'3600s'})
 token=tmp['accessToken'];need(type(token)is str and 20<len(token)<8192,'only exact dedicated no-key account')
 return token
def check_model(cat):
 a=cat['androidDeviceCatalog'];models=[r for r in a['models'] if r['id']==MODEL];versions=[r for r in a['versions'] if r['id']=='36'];need(len(models)==len(versions)==1,'exact stable Android36 model/version')
 m,v=models[0],versions[0];need(m['form']=='VIRTUAL' and m['formFactor']=='PHONE' and m['supportedAbis']==['arm64-v8a'] and '36' in m['supportedVersionIds'] and v['apiLevel']==36,'actual dedicated ARM64 virtual device')
 def tags(t):
  need(all(type(x)is str and not any(x.lower().replace('_','-').replace(' ','-').startswith(y) for y in ('preview','deprecated','unavailable','reduced-stability')) for x in (t or [])),'stable model/version only')
 tags(m.get('tags'));tags(v.get('tags'))
 rows=[r for r in m.get('perVersionInfo',[]) if r.get('versionId')=='36'];need(len(rows)<=1,'exact model version info')
 if rows:tags(rows[0].get('tags'));need(rows[0].get('deviceCapacity')!='DEVICE_CAPACITY_NONE','available managed model')
 return {'id':MODEL,'abi':'arm64-v8a','api':36,'virtual':True,'stable':True}
def billing(t):
 b=api('https://cloudbilling.googleapis.com/v1/projects/'+PROJECT+'/billingInfo',t);need(b.get('projectId')==PROJECT and b.get('billingEnabled') is False and not b.get('billingAccountName'),'actual project no billing');return b
def quota(t):
 r=api('https://serviceusage.googleapis.com/v1beta1/projects/'+NUMBER+'/services/testing.googleapis.com/consumerQuotaMetrics?view=FULL&pageSize=200',t)
 rows=[m for m in r.get('metrics',[]) if m.get('metric')=='testing.googleapis.com/spark_virtual_tests'];need(not r.get('nextPageToken') and len(rows)==1,'actual Spark daily quota metric')
 l=rows[0].get('consumerQuotaLimits');need(len(l)==1 and l[0].get('unit')=='1/d/{project}' and len(l[0]['quotaBuckets'])==1 and not l[0]['quotaBuckets'][0].get('dimensions') and str(l[0]['quotaBuckets'][0].get('effectiveLimit'))=='10','actual hard free daily quota10')
 # The old matrix used one virtual test. Current usage is deliberately not inferred from that history.
 # Hard no-billing limit is enforced by server. Independent live owner-console usage must be recorded before an authorized activation.
 return {'limit':10,'current_api_usage':'unavailable_or_not_measured','server_hard_cap':True}
def bucket(t):
 settings=api(TR+'/settings',t);need(settings.get('name')=='projects/'+PROJECT+'/settings','exact settings owner')
 if not settings.get('defaultBucket'):
  # Official FTL-owned Spark results bucket creation, not generic GCS/Firebase storage billing.
  settings=api(TR+':initializeSettings',t,method='POST')
 b=settings.get('defaultBucket')
 need(settings.get('name')=='projects/'+PROJECT+'/settings' and type(b)is str and re.fullmatch(r'test-lab-[a-z0-9-]{8,54}',b) and b!='test-lab-x72xsmdvm16wz-mpy13r6d0yi8w','actual dedicated FTL managed bucket only')
 check=api(TR+'/settings',t);need(check.get('name')=='projects/'+PROJECT+'/settings' and check.get('defaultBucket')==b,'actual exact own bucket readback');return b
def object_name(n,prefix):
 need(n.startswith(prefix+'/') and len(n)<1024 and all(x not in ('.','..','') for x in n.split('/')) and re.fullmatch(r'[A-Za-z0-9_./=+@-]+',n),'owned bounded object path')
def media(t,b,n,prefix,gen=None,cap=16*1024*1024):
 object_name(n,prefix);q={'alt':'media'}
 if gen is not None:need(re.fullmatch(r'[0-9]+',str(gen)),'exact object generation');q['generation']=str(gen)
 return request('https://storage.googleapis.com/storage/v1/b/'+b+'/o/'+urllib.parse.quote(n,safe='')+'?'+urllib.parse.urlencode(q),t,cap=cap)
def put(t,b,n,prefix,data):
 object_name(n,prefix);q={'uploadType':'media','name':n,'ifGenerationMatch':'0'}
 r=j(request('https://storage.googleapis.com/upload/storage/v1/b/'+b+'/o?'+urllib.parse.urlencode(q),t,data,'POST',kind='application/octet-stream'))
 need(r.get('bucket')==b and r.get('name')==n and str(r.get('size'))==str(len(data)) and re.fullmatch(r'[0-9]+',str(r.get('generation'))),'actual immutable upload receipt')
 need(media(t,b,n,prefix,r['generation'],max(len(data),1))==data,'actual exact upload readback')
 return {'generation':r['generation'],'bytes':len(data),'sha256':h(data)}
def body(prefix,b):
 a={k:'gs://'+b+'/'+prefix+'/'+v for k,v in FILES.items()}
 env={'project':PROJECT,'scope':SCOPE,'head':APP['head'],'tree':APP['tree'],'run':str(APP['producer_run']),'apkSha':APP['apk_sha256'],'signedNewSha':SIGN['new']['sha256']}
 d={'androidModelId':MODEL,'androidVersionId':'36','locale':'en','orientation':'portrait'}
 spec={'testTimeout':'2700s','disableVideoRecording':True,'disablePerformanceMetrics':True,'androidInstrumentationTest':{'appApk':{'gcsPath':a['harness_gcs_path']},'testApk':{'gcsPath':a['test_gcs_path']},'testRunnerClass':RUNNER,'testTargets':['class '+RUNNER+'#'+METHOD],'orchestratorOption':'DO_NOT_USE_ORCHESTRATOR'},'testSetup':{'environmentVariables':[{'key':k,'value':v} for k,v in env.items()],'filesToPush':[{'regularFile':{'content':{'gcsPath':a[k]},'devicePath':v}}for k,v in PUSH.items()],'directoriesToPull':[DIR]}}
 return {'projectId':PROJECT,'testSpecification':spec,'environmentMatrix':{'androidDeviceList':{'androidDevices':[d]}},'resultStorage':{'googleCloudStorage':{'gcsPath':'gs://'+b+'/'+prefix}},'flakyTestAttempts':0,'clientInfo':{'name':'PixelGesture exact managed QA V4'}},a
def list_raw(t,b,prefix):
 base=prefix+'/'+DEV+'/artifacts'+DIR+'/';items={};page=None
 for _ in range(5):
  q={'prefix':base,'maxResults':'1000','fields':'items(name,generation,size),nextPageToken'}
  if page:q['pageToken']=page
  r=api('https://storage.googleapis.com/storage/v1/b/'+b+'/o?'+urllib.parse.urlencode(q),t)
  for x in r.get('items',[]):
   n=x['name'];need(n.startswith(base),'actual exact owned raw scope');leaf=n[len(base):]
   need(re.fullmatch(r'[A-Za-z0-9_.-]+',leaf) and leaf not in ('.','..') and leaf not in items and str(x['generation']).isdigit() and str(x['size']).isdigit(),'unique exact bounded raw member');items[leaf]=x
  page=r.get('nextPageToken')
  if not page:break
 need(not page and len(items)<2000,'actual bounded complete owned object roster');return items
def get_receipts(t,b,prefix,root,success):
 files=list_raw(t,b,prefix);raw=root/'raw';raw.mkdir(mode=0o700);total=0
 if success:need('evidence-index.json'in files,'actual complete index')
 # Native failure diagnostics must survive the unchanged 32 MiB aggregate cap.
 priority=('terminal.json','failure-stack.txt','evidence-index.json','cleanup.json','accessibility-cleanup.json')
 order=list(files) if success else sorted(files,key=lambda k:(priority.index(k) if k in priority else len(priority),k))
 for k in order:
  x=files[k];size=int(x['size'])
  if not success and (size>2*1024*1024 or total+size>32*1024*1024):continue
  need(size<=16*1024*1024 and total+size<256*1024*1024,'bounded raw evidence');data=media(t,b,x['name'],prefix,x['generation'],max(size,1));need(len(data)==size,'exact raw object size');write(raw/k,data);total+=size
 return raw
def read_backend_xml(t,b,prefix,root,step):
 suites=step['testExecutionStep']['testSuiteOverviews'];need(len(suites)==1,'actual exactly one backend suite')
 uri=suites[0]['xmlSource']['fileUri'];match=re.fullmatch(r'gs://'+re.escape(b)+'/(.+?)(?:#([0-9]+))?',uri);need(match and re.fullmatch(re.escape(prefix+'/'+DEV)+r'/test_result_[0-9]+\.xml',match[1]),'exact actual backend XML')
 xml=media(t,b,match[1],prefix,match[2],2_000_000);write(root/'actual-test.xml',xml);return xml
def terminal(t,r,expected,a,b,prefix,root,mid,billing0):
 need(r.get('testMatrixId')==mid and r.get('projectId')==PROJECT,'exact matrix identity')
 write(root/'terminal-matrix.json',r)
 success=r.get('state')=='FINISHED' and r.get('outcomeSummary')=='SUCCESS'
 execs=r.get('testExecutions',[]);need(len(execs)<=1,'one owned execution only')
 if not execs:
  need(not success,'actual successful execution absent');return False
 e=execs[0].get('toolResultsStep');need(type(e)is dict and e.get('projectId')==PROJECT and re.fullmatch(r'bh\.[A-Za-z0-9]+',e.get('historyId','')) and re.fullmatch(r'[1-9][0-9]{1,24}',e.get('executionId','')) and re.fullmatch(r'bs\.[A-Za-z0-9]+',e.get('stepId','')),'exact tool result identity')
 step=api(TR+'/histories/'+e['historyId']+'/executions/'+e['executionId']+'/steps/'+e['stepId'],t);write(root/'toolresults-step.json',step)
 # The exact backend suite stack is diagnostic even on RED. Preserve it
 # where available; never infer successful native execution from a failure.
 if not success:
  try:read_backend_xml(t,b,prefix,root,step)
  except (Hold,KeyError,TypeError,IndexError,OSError,ValueError):print('FAILURE_BACKEND_XML_UNAVAILABLE',flush=True)
  get_receipts(t,b,prefix,root,False);return False
 raw=get_receipts(t,b,prefix,root,True)
 xml=read_backend_xml(t,b,prefix,root,step)
 approval={'project':PROJECT,'bucket':b,'device_model':MODEL,'matrix':mid,'history_id':e['historyId'],'execution_id':e['executionId'],'step_id':e['stepId'],'results_gcs_path':'gs://'+b+'/'+prefix,**a,'head':APP['head'],'tree':APP['tree'],'producer_run':APP['producer_run'],'debug_artifact':APP['debug_artifact'],'apk_sha256':APP['apk_sha256'],'signed_old_sha256':SIGN['old']['sha256'],'signed_new_sha256':SIGN['new']['sha256'],'signed_cert_sha256':SIGN['new']['cert_sha256']}
 write(root/'actual-approval.json',approval)
 after=billing(t);write(root/'billing-after.json',after)
 sp=importlib.util.spec_from_file_location('verify',QA/'verify-managed-native.py');v=importlib.util.module_from_spec(sp);sp.loader.exec_module(v);out=v.verify(raw,approval,r,step,xml,after)
 write(root/'strict-result.json',out);return True
def prepare_local(e,mode):
 ci=expected_ci(e,mode);d=pathlib.Path(e['RUNNER_TEMP'])/'pixelgesture-native-v3-input';root=pathlib.Path(e['RUNNER_TEMP'])/'pixelgesture-native-v3-evidence';need(d.is_dir() and root.is_dir(),'actual prior input stage')
 a0=j((root/'actual-intake.json').read_bytes())
 need(a0['mode']==mode and a0['actual_signed_candidate_not_resigned'] is (True if mode=='real' else None) and a0['private_draft_accessed'] is (mode=='real') and a0['no_production_key'] is True and a0['fixtures']['actual_key_retired'] is True and not(d/'disposable-qa.p12').exists(),'actual ready exact isolated intake')
 pins={'debug.apk':a0['original']['debug'],'signed-old.apk':a0['original']['signed_old'],'harness.apk':a0['fixtures']['apk_pins']['harness'],'test.apk':a0['fixtures']['apk_pins']['test']}
 need(pins['debug.apk']=={'bytes':APP['apk_bytes'],'sha256':APP['apk_sha256']} and pins['signed-old.apk']=={k:SIGN['old'][k] for k in ('bytes','sha256')},'actual original public APK pins unchanged')
 need(a0['runtime']['python']=='3.12.16' and a0['runtime']['java']=='openjdk version "17.0.21.1" 2026-11-17' and 'Temurin-17.0.21.1+2' in a0['runtime']['java_runtime'],'actual pinned Python and Java17 runtime')
 need(a0['fixtures']['bound_java_sha256']=='6c58a75cb624f85fe7da714434de23fd1097c51cd9fcc92b3420292451c4c60b' and a0['fixtures']['same_dummy_cert']!=SIGN['new']['cert_sha256'] and re.fullmatch(r'[0-9a-f]{64}',a0['fixtures']['same_dummy_cert']),'frozen bound fixture and disposable distinct cert')
 required_certs={'debug.apk':APP['debug_cert_sha256'],'signed-old.apk':SIGN['old']['cert_sha256']}
 if mode=='real':
  prior=a0['previous_dry'];need(type(prior['run']) is int and prior['head']==ci['sha'] and prior['dry_success'] is True and prior['real_skipped'] is True,'actual official prior dry success proof')
  pins['signed-new.apk']=a0['original']['signed_new']
  need(pins['signed-new.apk']=={k:SIGN['new'][k] for k in ('bytes','sha256')} and a0['original']['release_id']==504449582 and a0['original']['signed_asset_id']==973783961,'actual fixed draft signed APK')
  required_certs['signed-new.apk']=SIGN['new']['cert_sha256']
 else:
  need(a0['previous_dry'] is None and set(a0['original'])=={'debug','signed_old','feed'} and not(d/'signed-new.apk').exists(),'dry never reached private draft')
 need(a0['actual_cert_sha256']==required_certs,'actual admitted certificate roster')
 for name,pin in pins.items():
  f=d/name;need(f.is_file() and not f.is_symlink() and f.stat().st_size==pin['bytes'] and h(f.read_bytes())==pin['sha256'],'actual unchanged local stage')
 return ci,d,root,pins
def dry_boundary():
 ci,d,root,pins=prepare_local(os.environ,'dry')
 # Import the exact real consumer with the installed locked Pillow, and decode a locally generated image.
 from PIL import Image
 need(Image.__version__=='13.0.0','actual original locked image runtime')
 sp=importlib.util.spec_from_file_location('verify',QA/'verify-managed-native.py');v=importlib.util.module_from_spec(sp);sp.loader.exec_module(v)
 mem=io.BytesIO();Image.new('RGB',(3,2),(11,22,33)).save(mem,format='PNG');im=Image.open(io.BytesIO(mem.getvalue()));im.load();need(im.getpixel((2,1))==(11,22,33),'actual local PNG decoder')
 req,paths=body('pixelgesture-native/pg071-dry-not-submitted','test-lab-dry-placeholder')
 need(len(paths)==5 and len(req['environmentMatrix']['androidDeviceList']['androidDevices'])==1 and req['flakyTestAttempts']==0,'exact serialized one-matrix body only')
 write(root/'dry-auth-boundary.json',{'status':'DRY_READY_NO_MATRIX','head':ci['sha'],'run':ci['run_id'],'mode':'dry','actual_pins':pins,'no_oidc':True,'no_private_draft':True,'no_google_request':True,'no_matrix':True,'image_decoder':'13.0.0','strict_consumer_loaded':True,'exact_local_matrix_request_sha256':h(enc(req))})
 print('ACTUAL_HOST_DRY_READY_NO_MATRIX',flush=True)
def main():
 os.umask(0o077);need(len(sys.argv)==2 and sys.argv[1] in ('dry','real'),'exact explicit caller mode')
 if sys.argv[1]=='dry':dry_boundary();return
 ci,d,root,pins=prepare_local(os.environ,'real')
 t=login(ci);b0=billing(t);write(root/'billing-before.json',b0)
 cat=api('https://testing.googleapis.com/v1/testEnvironmentCatalog/ANDROID?projectId='+PROJECT,t,cap=5_000_000);write(root/'actual-catalog.json',check_model(cat));write(root/'actual-quota.json',quota(t))
 b=bucket(t);prefix='pixelgesture-native/pg071-v5-'+ci['run_id']+'-'+ci['sha'][:12]
 reqid=str(uuid.uuid5(uuid.NAMESPACE_URL,PROJECT+'/'+REF+'/'+ci['sha']+'/'+ci['run_id']))
 reserve={'request_id':reqid,'project':PROJECT,'repo':REPOID,'owner':OWNER,'head':ci['sha'],'run':ci['run_id'],'prefix':prefix,'one_attempt':True}
 write(root/'reservation.json',reserve);put(t,b,prefix+'/one-shot-reservation.json',prefix,enc(reserve))
 upload={}
 for n,pin in pins.items():upload[n]=put(t,b,prefix+'/'+n,prefix,(d/n).read_bytes());need(upload[n]['sha256']==pin['sha256'],'exact upload join')
 write(root/'staged-immutable.json',upload);billing(t)
 req,a=body(prefix,b);write(root/'exact-matrix-request.json',req)
 r=api(ROOT+'?requestId='+urllib.parse.quote(reqid),t,req);mid=r.get('testMatrixId','')
 need(re.fullmatch(r'matrix-[a-z0-9]+',mid) and r.get('projectId')==PROJECT,'actual once-only matrix receipt');write(root/'matrix-created.json',r);print('MATRIX_CREATED '+mid,flush=True)
 # One single submission; reads only after it, even when the network fails.
 end=time.monotonic()+3000
 while time.monotonic()<end:
  r=api(ROOT+'/'+mid,t);need(r.get('projectId')==PROJECT and r.get('testMatrixId')==mid,'exact same matrix poll')
  state=r.get('state');print('MATRIX '+mid+' '+str(state),flush=True)
  if state in ('FINISHED','ERROR','INVALID','CANCELLED','UNSUPPORTED','INCONCLUSIVE'):
   need(terminal(t,r,req,a,b,prefix,root,mid,b0),'actual native terminal HOLD');print('ACTUAL_NATIVE_RAW_VERIFIED_VISUAL_PENDING',flush=True);return
  need(state in ('PENDING','VALIDATING','RUNNING'),'actual known matrix state');time.sleep(15)
 raise Hold('actual bounded poll timeout; do not submit again')
if __name__=='__main__':
 try:main()
 except Hold as e:raise SystemExit('HOLD '+str(e))
