"""Closed deterministic gate controls; no credential, official network, or actual device."""
import importlib.util,pathlib,os,copy,unittest,time,tempfile
from unittest.mock import patch
P=pathlib.Path(__file__).resolve().parent
def load(name):
 spec=importlib.util.spec_from_file_location(name,P/(name+'.py'));m=importlib.util.module_from_spec(spec);spec.loader.exec_module(m);return m
M=load('managed-matrix');I=load('build-and-intake')
def ci():
 return dict(GITHUB_REPOSITORY=M.REPO,GITHUB_REPOSITORY_ID=M.REPOID,GITHUB_REPOSITORY_OWNER_ID=M.OWNER,GITHUB_REF=M.REF,GITHUB_EVENT_NAME='push',GITHUB_RUN_ATTEMPT='1',GITHUB_WORKFLOW_REF=M.REPO+'/'+M.WF+'@'+M.REF,GITHUB_WORKFLOW_SHA='a'*40,GITHUB_SHA='a'*40,GITHUB_RUN_ID='1234567890')
def claims(c):
 return dict(iss='https://token.actions.githubusercontent.com',aud=M.AUD,repository=M.REPO,repository_id=M.REPOID,repository_owner_id=M.OWNER,ref=M.REF,event_name='push',run_attempt='1',sha=c['sha'],workflow_ref=M.REPO+'/'+M.WF+'@'+M.REF,workflow_sha=c['sha'],run_id=c['run_id'],iat=100000,exp=100300)
def catalog():
 return {'androidDeviceCatalog':{'models':[{'id':M.MODEL,'form':'VIRTUAL','formFactor':'PHONE','supportedAbis':['arm64-v8a'],'supportedVersionIds':['36'],'perVersionInfo':[{'versionId':'36','deviceCapacity':'DEVICE_CAPACITY_HIGH'}]}],'versions':[{'id':'36','apiLevel':36}]}}
class Tests(unittest.TestCase):
 def test_ci_and_oidc(self):
  c=M.expected_ci(ci());M.claim_exact(claims(c),c,100001)
  for k,b in [('GITHUB_REPOSITORY_ID','1'),('GITHUB_REPOSITORY_OWNER_ID','1'),('GITHUB_REF','refs/heads/main'),('GITHUB_EVENT_NAME','pull_request'),('GITHUB_RUN_ATTEMPT','2'),('GITHUB_WORKFLOW_SHA','b'*40),('GITHUB_WORKFLOW_REF','foreign'),('GITHUB_SHA','bad'),('GITHUB_RUN_ID','0')]:
   e=ci();e[k]=b
   with self.assertRaises(M.Hold):M.expected_ci(e)
  for k,b in [('iss','https://foreign'),('aud','wrong'),('repository_id','1'),('repository_owner_id','2'),('sha','b'*40),('workflow_sha','b'*40),('ref','refs/heads/main'),('workflow_ref','foreign'),('event_name','workflow_dispatch'),('run_attempt','2'),('run_id','9876543210'),('exp',99999),('iat',99000)]:
   x=claims(c);x[k]=b
   with self.assertRaises(M.Hold):M.claim_exact(x,c,100001)
 def test_catalog_strict(self):
  self.assertEqual(M.check_model(catalog())['api'],36)
  for k,b in [('id','shiba'),('form','PHYSICAL'),('formFactor','TABLET'),('supportedAbis',['x86_64']),('supportedVersionIds',['37']),('tags',['preview']),('perVersionInfo',[{'versionId':'36','deviceCapacity':'DEVICE_CAPACITY_NONE'}])]:
   x=catalog();x['androidDeviceCatalog']['models'][0][k]=b
   with self.assertRaises(M.Hold):M.check_model(x)
 def test_one_exact_matrix(self):
  b='test-lab-closed-pixelgesture';prefix='pixelgesture-native/pg071-closed'
  r,a=M.body(prefix,b);spec=r['testSpecification'];self.assertEqual(r['projectId'],M.PROJECT);self.assertEqual(r['flakyTestAttempts'],0);self.assertEqual(spec['testTimeout'],'2700s');self.assertEqual(spec['androidInstrumentationTest']['orchestratorOption'],'DO_NOT_USE_ORCHESTRATOR');self.assertEqual(len(r['environmentMatrix']['androidDeviceList']['androidDevices']),1);self.assertEqual(spec['testSetup']['directoriesToPull'],[M.DIR]);self.assertEqual([v['regularFile']['devicePath'] for v in spec['testSetup']['filesToPush']],list(M.PUSH.values()));self.assertEqual(len(set(a.values())),5);self.assertNotIn('account',spec['testSetup'])
 def test_exact_object_scope(self):
  pr='pixelgesture-native/pg071-closed'; M.object_name(pr+'/foo.apk',pr)
  for n in ('weave-arm36/x.apk',pr+'/../escape',pr+'-similar/x',pr+'/x?abc',pr+'//x',pr+'/x:ads',pr+'/x#frag'):
   with self.assertRaises(M.Hold):M.object_name(n,pr)
 def test_dry_boundary_modes(self):
  e=ci();e['GITHUB_REF']=M.DRY_REF;e['GITHUB_WORKFLOW_REF']=M.REPO+'/'+M.WF+'@'+M.DRY_REF
  self.assertEqual(M.expected_ci(e,'dry')['sha'],'a'*40)
  with self.assertRaises(M.Hold):M.expected_ci(e,'real')
  with self.assertRaises(M.Hold):M.expected_ci(ci(),'dry')
  for k in ('ACTIONS_ID_TOKEN_REQUEST_URL','ACTIONS_ID_TOKEN_REQUEST_TOKEN'):
   x=dict(e);x[k]='present'
   with self.assertRaises(M.Hold):M.expected_ci(x,'dry')
  with self.assertRaises(M.Hold):M.expected_ci(e,'unknown')
 def test_dry_never_private(self):
  with tempfile.TemporaryDirectory() as tmp:
   p=pathlib.Path(tmp)
   with patch.object(I,'public_payloads',return_value={'public':True}) as public,patch.object(I,'private_payload',side_effect=AssertionError('private invoked')) as private:
    self.assertEqual(I.payloads(p,'mock',{},'dry'),{'public':True});public.assert_called_once();private.assert_not_called()
    with self.assertRaises(I.Hold):I.payloads(p,'mock',{},'unknown')
    (p/'signed-new.apk').write_bytes(b'forbidden')
    with self.assertRaises(I.Hold):I.payloads(p,'mock',{},'dry')
   with patch.object(I,'gj',side_effect=AssertionError('network')) as req:
    with self.assertRaises(I.Hold):I.private_payload(p,'mock',{},'dry')
    req.assert_not_called()
   with patch.object(I,'public_payloads',return_value={'public':True}),patch.object(I,'private_payload',return_value={'private':True}) as private:
    self.assertEqual(I.payloads(p,'mock',{},'real'),{'public':True,'private':True});private.assert_called_once()
 def test_previous_dry_exact_same_head(self):
  run={'id':1234567,'head_sha':'a'*40,'head_branch':M.DRY_REF.removeprefix('refs/heads/'),'event':'push','run_attempt':1,'status':'completed','conclusion':'success','path':M.WF}
  jobs={'total_count':2,'jobs':[{'name':'exact-dry','conclusion':'success','status':'completed'},{'name':'exact-real','conclusion':'skipped','status':'completed'}]}
  def check(r,j):
   with patch.object(I,'gj',side_effect=[r,j]):return I.previous_dry('mock',ci())
  runs={'total_count':1,'workflow_runs':[run]};self.assertEqual(check(runs,jobs)['run'],run['id'])
  for k,v in [('head_sha','b'*40),('head_branch','foreign'),('path','foreign'),('event','workflow_dispatch'),('run_attempt',2),('status','in_progress'),('conclusion','failure')]:
   r=copy.deepcopy(runs);r['workflow_runs'][0][k]=v
   with self.assertRaises(I.Hold):check(r,jobs)
  for i,k,v in [(0,'conclusion','failure'),(0,'name','foreign'),(1,'conclusion','success'),(1,'status','in_progress')]:
   j=copy.deepcopy(jobs);j['jobs'][i][k]=v
   with self.assertRaises(I.Hold):check(runs,j)
 def test_quota_no_stale_usage(self):
  row={'metrics':[{'metric':'testing.googleapis.com/spark_virtual_tests','consumerQuotaLimits':[{'unit':'1/d/{project}','quotaBuckets':[{'effectiveLimit':'10'}]}]}]}
  with patch.object(M,'api',return_value=row) as request:
   self.assertEqual(M.quota('mock'),{'limit':10,'current_api_usage':'unavailable_or_not_measured','server_hard_cap':True});request.assert_called_once()
  for key,val in [('unit','1/h/{project}'),('quotaBuckets',[{'effectiveLimit':'0'}]),('quotaBuckets',[{'effectiveLimit':'10','dimensions':{'region':'x'}}])]:
   bad=copy.deepcopy(row);bad['metrics'][0]['consumerQuotaLimits'][0][key]=val
   with patch.object(M,'api',return_value=bad):
    with self.assertRaises(M.Hold):M.quota('mock')
  with patch.object(M,'api',return_value={**row,'nextPageToken':'unexpected'}):
   with self.assertRaises(M.Hold):M.quota('mock')
if __name__=='__main__':unittest.main(verbosity=2)
