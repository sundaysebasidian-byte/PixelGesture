"""Closed deterministic gate controls; no credential, official network, or actual device."""
import importlib.util,pathlib,os,copy,unittest,time
P=pathlib.Path(__file__).resolve().parent
def load(name):
 spec=importlib.util.spec_from_file_location(name,P/(name+'.py'));m=importlib.util.module_from_spec(spec);spec.loader.exec_module(m);return m
M=load('managed-matrix')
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
if __name__=='__main__':unittest.main(verbosity=2)
