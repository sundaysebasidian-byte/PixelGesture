#!/usr/bin/env python3
"""Read-only independent managed result verifier. Never runs a device or Google request.
Official actual matrix/toolresults/XML/approved source and billing are mandatory.
No public release claim; same-original-signed native proof and separate optical review required.
"""
import argparse,hashlib,io,json,pathlib,re,xml.etree.ElementTree as ET
from PIL import Image
P=pathlib.Path(__file__).resolve().parent
C=json.loads((P/"native-contract.json").read_bytes());APP=C["candidate"]
SCOPE="pixelgesture-managed-arm36-native-29-and-signed-upgrade-v3";PKG="com.pixelgesture.next";SERVICE=PKG+"/com.pixelgesture.GestureAccessibilityService";RC="__PIXELGESTURE_MANAGED_SHELL_EXIT__="
PHASES=[x["phase"] for x in C["native_lifecycle"]];PICKER=[x["case"] for x in C["picker"]];EXTRA=[x["phase"] for x in C["extra"]]; SIGNED=C["signed_upgrade"]; SIGNED_SCREENS=SIGNED["screens"]
PUSH={"debug_gcs_path":"/data/local/tmp/pixelgesture-v9-debug.apk","signed_old_gcs_path":"/data/local/tmp/pixelgesture-v8-signed-old.apk","signed_new_gcs_path":"/data/local/tmp/pixelgesture-v9-signed-new.apk"}
GESTURES=("left_in left_up left_down left_double left_triple left_long left_in_up left_in_down "
"right_in right_up right_down right_double right_triple right_long right_in_up right_in_down "
"bottom_up bottom_left bottom_right bottom_up_left bottom_up_right bottom_long bottom_double bottom_triple "
"top_left_down top_left_double top_left_long top_right_down top_right_double top_right_long "
"shake volume_chord volume_up_double volume_down_double volume_up_long volume_down_long").split()
ROSTER=["edge_width","haptic_enabled","touch_sensitivity","tap_timing"]+[k for g in GESTURES for k in (g,g+"_enabled",g+"_app_package")]
def need(v,m):
 if not v:raise ValueError(m)
def pairs(rows):
 d={}
 for k,v in rows:need(k not in d,"duplicate JSON");d[k]=v
 return d
def j(b):return json.loads(b,object_pairs_hook=pairs)
def sha(b):return hashlib.sha256(b).hexdigest()
def pin(b):return {"bytes":len(b),"sha256":sha(b)}
def raw(root,n):
 p=root/n;need(p.is_file() and not p.is_symlink() and p.resolve().parent==root.resolve() and p.stat().st_size<=16*1024*1024,"bounded exact raw file "+n);return p.read_bytes()
def pref(b):
 need(0<len(b)<=2_000_000 and b"<!" not in b,"bounded pref XML");x=ET.fromstring(b);need(x.tag=="map","prefs map");d={}
 for v in x:
  k=v.get("name");need(k and k not in d and v.tag in {"string","boolean","int","long","float"} and len(v)==0,"exact prefs key and type")
  d[k]=v.text or "" if v.tag=="string" else v.get("value");need(d[k] is not None,"exact prefs scalar")
 return d
def profile(before,after,expected):need(before.keys()==after.keys() and {k:v for k,v in after.items() if before[k]!=v}==expected,"exact preference difference")
def shell_body(b):
 m=re.fullmatch(rb"(?s)(.*)\n"+RC.encode()+rb"([0-9]+)\s*",b);need(m and RC.encode() not in m[1] and m[2]==b"0","actual exact shell frame exit0");return m[1]
def cmd(root,label):
 p=[x for x in root.glob("cmd-*-"+label+".txt") if re.fullmatch(r"cmd-[0-9]{4}-"+re.escape(label)+r"\.txt",x.name)]
 need(len(p)==1,"one actual shell raw "+label);return shell_body(raw(root,p[0].name))
def overlay(b,uid):
 s=b.decode();blocks=re.split(r"(?m)^\s*Window #\d+ Window\{",s)[1:];need(blocks,"actual WMS roster")
 out={}
 for v in blocks:
  if not re.search(r"\bmOwnerUid="+str(uid)+r"\b",v) or not re.search(r"\bty=(?:ACCESSIBILITY_OVERLAY|2032)\b",v):continue
  need(re.search(r"\bmHasSurface=(?:true|false)\b",v) and re.search(r"\bmViewVisibility=0x[048]\b",v),"known WMS surface/visible")
  k=v.splitlines()[0];need(k not in out,"exact distinct owner windows");out[k]="mHasSurface=true" in v and "mViewVisibility=0x0" in v
 return out
def picture(root,name):
 b=raw(root,name+".png")
 with Image.open(io.BytesIO(b)) as im:
  need(im.format=="PNG" and 100<=im.width<=4096 and 100<=im.height<=4096 and im.width*im.height<=20_000_000,"actual PNG bounds");size=im.size;im.verify()
 with Image.open(io.BytesIO(b)) as im:im.load()
 return pin(b)|{"pixels":list(size)}
def tree(root,name,pkg=None):
 b=raw(root,name+".xml");need(0<len(b)<=180000 and b"<!" not in b,"bounded UI hierarchy");x=ET.fromstring(b);nodes=list(x.iter("node"))
 need(x.tag=="hierarchy" and 0<len(nodes)<=4096 and (pkg is None or nodes[0].get("package")==pkg),"actual owned UI hierarchy")
 return nodes
def terms(nodes,pkg):return {n.get(k,"") for n in nodes if n.get("package")==pkg and n.get("visible")=="true" for k in ("text","content-desc")}
def secure_off(a):return type(a) is list and len(a)==2 and a[0] in ("null","") and a[1] in ("null","","0")
# Android 16 global accessibility_enabled is derived from either introspecting
# UiAutomation or actual accessibility-event service handling. A global flag
# alone is never authority to install, enable or disable a component.
def snapshot_mode(v,isolated,non_suppressing):
 if not (isolated is True and non_suppressing is True) or type(v) is not dict:return -1
 if not {"configured","global","bound_components"}<=set(v):return -1
 c,g,b=v["configured"],v["global"],v["bound_components"]
 if g not in (None,"","0","1") or type(b) is not list:return -1
 if c in (None,"") and b==[]:return 0
 if c==SERVICE and g=="1" and b==[SERVICE]:return 1
 return -1
def printed_values(v):return ["null" if v[k] is None else v[k] for k in ("configured","global")]
def initial_accessibility(v):
 return type(v) is dict and set(v)=={"configured","global","bound_components"} and v["configured"] in (None,"") and v["global"] in (None,"","0","1") and v["bound_components"]==[]
def one_accessibility(records,label,values=None,want=None):
 rows=[v for v in records.values() if v["label"]==label]
 need(len(rows)==1,"one independently censused raw accessibility pair "+label);v=rows[0]
 if values is not None:need(printed_values(v)==values,"actual receipt matches direct settings and shell "+label)
 if want is not None:need(v["mode"]==want,"actual exact accessibility mode "+label)
 return v
def accessibility_evidence(root):
 pre=j(raw(root,"accessibility-before-automation.json"));need(initial_accessibility(pre),"actual no configured or bound service before first owned automation")
 services={};enabled={};census={}
 for p in root.iterdir():
  m=re.fullmatch(r"cmd-([0-9]{4})-([A-Za-z0-9_.-]+)-(services|enabled)\.txt",p.name)
  if m:
   seq,label,kind=int(m[1]),m[2],m[3];d=services if kind=="services" else enabled
   need(seq not in d,"unique accessibility command identity");d[seq]=(label,p.name)
  m=re.fullmatch(r"accessibility-([0-9]{4})\.json",p.name)
  if m:
   seq=int(m[1]);need(seq not in census,"unique accessibility census");census[seq]=j(raw(root,p.name))
 need(census and set(census)==set(enabled) and {k-1 for k in census}==set(services),"complete raw settings/census one-to-one coverage")
 for seq,v in census.items():
  need(set(v)=={"configured","global","bound_components","label","services_seq","enabled_seq","same_guest","automation_flag","mode"} and type(v["services_seq"]) is int and type(v["enabled_seq"]) is int and v["services_seq"]==seq-1 and v["enabled_seq"]==seq and services[seq-1][0]==enabled[seq][0]==v["label"] and v["same_guest"] is True and type(v["automation_flag"]) is int and v["automation_flag"]==1,"exact actual accessibility census paired owner/shell commands")
  vals=[shell_body(raw(root,services[seq-1][1])).decode().strip(),shell_body(raw(root,enabled[seq][1])).decode().strip()]
  mode=snapshot_mode(v,True,True)
  need(type(v["mode"]) is int and v["mode"]==mode and mode in (0,1) and vals==printed_values(v),"actual direct/shell settings with exact bound components")
 initial=one_accessibility(census,"initial-accessibility",want=0);need(initial["enabled_seq"]==min(census),"first actual shell census before package installation")
 toggles=[(v["label"],v["mode"]) for _,v in sorted(census.items()) if v["label"].startswith("toggle-")]
 # Two lifecycle enable/disable cycles, one practice cycle, exactly paired.
 expected=[("toggle-enable-before",0),("toggle-enable-after",1),("toggle-disable-before",1),("toggle-disable-after",0)]
 need(toggles==expected*3,"actual exact three owned toggles with fresh before/settled after censuses")
 final=one_accessibility(census,"cleanup-accessibility",want=0);need(final["enabled_seq"]==max(census),"last actual shell census after owned package retirement")
 clean=j(raw(root,"accessibility-cleanup.json"))
 need(clean=={"before_automation":pre,"final_before_framework_teardown":final,"restored_empty_service_state":True,"framework_teardown_pending":True} and final["bound_components"]==pre["bound_components"],"actual original empty configured and bound service state restored; framework teardown pending")
 before=one_accessibility(census,"lifecycle-baseline",want=0)
 for label in ("lifecycle-export-protected","lifecycle-import-protected","lifecycle-malformed-protected"):
  v=one_accessibility(census,label,want=0);need(printed_values(v)==printed_values(before) and v["bound_components"]==before["bound_components"],"actual protected settings unchanged "+label)
 need(j(raw(root,"secure-before.json"))=={"values":printed_values(before)},"actual baseline secure receipt")
 restored=one_accessibility(census,"lifecycle-restored",want=0)
 need(j(raw(root,"secure-final.json"))=={"values":printed_values(restored)},"actual restored secure receipt")
 return census

def exact_matrix(a,m,step,xml,billing):
 need(set(a)=={"project","bucket","device_model","matrix","history_id","execution_id","step_id","debug_gcs_path","harness_gcs_path","test_gcs_path","head","tree","producer_run","debug_artifact","apk_sha256","results_gcs_path","signed_old_gcs_path","signed_new_gcs_path","signed_old_sha256","signed_new_sha256","signed_cert_sha256"} and type(a["project"]) is str and re.fullmatch("[a-z][a-z0-9-]{4,28}[a-z0-9]",a["project"]) and a["project"]=="pixelgesture-arm-qa" and a["device_model"]=="MediumPhone.arm" and re.fullmatch("matrix-[a-z0-9]+",a["matrix"]),"exact separate approved project/model")
 need(type(a["bucket"]) is str and re.fullmatch("[a-z0-9][a-z0-9_.-]{1,61}[a-z0-9]",a["bucket"]) and a["bucket"]!="test-lab-x72xsmdvm16wz-mpy13r6d0yi8w","actual separately approved private bucket, not Weave")
 prefix="gs://"+a["bucket"]+"/pixelgesture-native/"
 for name in ("debug_gcs_path","harness_gcs_path","test_gcs_path","signed_old_gcs_path","signed_new_gcs_path"):
  need(a[name].startswith(prefix) and re.fullmatch(r"[a-z0-9_-]+/[A-Za-z0-9_-]+\.apk",a[name][len(prefix):]),"exact owned private artifact path")
 need(len({a[k] for k in ("debug_gcs_path","harness_gcs_path","test_gcs_path","signed_old_gcs_path","signed_new_gcs_path")})==5 and re.fullmatch(r"bh\.[A-Za-z0-9]+",a["history_id"]) and re.fullmatch("[1-9][0-9]{1,24}",a["execution_id"]) and re.fullmatch(r"bs\.[A-Za-z0-9]+",a["step_id"]),"separate exact artifact and ToolResults identities")
 need(a["head"]==APP["head"] and a["tree"]==APP["tree"] and a["producer_run"]==APP["producer_run"] and a["debug_artifact"]==APP["debug_artifact"] and a["apk_sha256"]==APP["apk_sha256"],"exact immutable product source")
 need(SIGNED["original_signing_pending"] is False and SIGNED["actual_original_signature_verified"] is True and a["signed_old_sha256"]==SIGNED["old"]["sha256"] and a["signed_new_sha256"]==SIGNED["new"]["sha256"] and a["signed_cert_sha256"]==SIGNED["old"]["cert_sha256"]==SIGNED["new"]["cert_sha256"],"exact original Next signature continuity")
 need(type(a["results_gcs_path"]) is str and a["results_gcs_path"].startswith(prefix) and re.fullmatch(r"[a-z0-9_-]+",a["results_gcs_path"][len(prefix):]) is not None and all(a[k].startswith(a["results_gcs_path"]+"/") for k in ("debug_gcs_path","harness_gcs_path","test_gcs_path","signed_old_gcs_path","signed_new_gcs_path")),"one exact result and staged private prefix")
 need(billing["projectId"]==a["project"] and billing["billingEnabled"] is False,"actual dedicated project no billing")
 d={"androidModelId":a["device_model"],"androidVersionId":"36","locale":"en","orientation":"portrait"}
 need(m["testMatrixId"]==a["matrix"] and m["projectId"]==a["project"] and m["state"]=="FINISHED" and m["outcomeSummary"]=="SUCCESS" and m["environmentMatrix"]["androidDeviceList"]["androidDevices"]==[d] and len(m["testExecutions"])==1 and m["testExecutions"][0]["environment"]["androidDevice"]==d,"one exact official virtual result")
 need(m.get("flakyTestAttempts",0)==0,"no test retries")
 spec=m["testSpecification"];ins=spec["androidInstrumentationTest"]
 need(ins["appApk"]["gcsPath"]==a["harness_gcs_path"] and ins["testApk"]["gcsPath"]==a["test_gcs_path"] and ins["testRunnerClass"]=="io.pixelgesture.qa.managed.PixelGestureManagedInstrumentation","actual synthetic harness/test only")
 need(spec.get("testTimeout")=="2700s" and ins.get("testTargets")==["class io.pixelgesture.qa.managed.PixelGestureManagedInstrumentation#testLifecycleAndFreshPicker"] and ins.get("orchestratorOption") in (None,"DO_NOT_USE_ORCHESTRATOR") and not ins.get("shardingOption"),"original exact one unsharded test target and 45 minute cap")
 setup=spec["testSetup"];need(setup.get("directoriesToPull")==["/sdcard/Android/data/io.pixelgesture.qa.managed.harness/files/pixelgesture-native"] and not any(setup.get(k) for k in ("account","initialSetupApks","additionalApks","networkProfile")),"exact owned result directory and no account/setup extras")
 need(setup["filesToPush"]==[{"regularFile":{"content":{"gcsPath":a[k]},"devicePath":v}} for k,v in PUSH.items()],"exact three private original un-resigned product APKs")
 env={"project":a["project"],"scope":SCOPE,"head":APP["head"],"tree":APP["tree"],"run":str(APP["producer_run"]),"apkSha":APP["apk_sha256"],"signedNewSha":SIGNED["new"]["sha256"]}
 evars=setup["environmentVariables"];need(len(evars)==len(env) and all(set(v)=={"key","value"} for v in evars) and {v["key"]:v["value"] for v in evars}==env,"actual exact bound project/producer arguments")
 e=m["testExecutions"][0]["toolResultsStep"];need(e=={"projectId":a["project"],"historyId":a["history_id"],"executionId":a["execution_id"],"stepId":a["step_id"]} and e["stepId"]==step["stepId"] and step["state"]=="complete" and step["outcome"]["summary"]=="success","actual bound ToolResults success")
 rs=m["resultStorage"];need(rs["googleCloudStorage"]["gcsPath"].rstrip("/")==a["results_gcs_path"] and rs["toolResultsExecution"]=={"projectId":a["project"],"historyId":a["history_id"],"executionId":a["execution_id"]},"exact official storage and execution provenance")
 summaries=step["testExecutionStep"]["testSuiteOverviews"];need(len(summaries)==1 and summaries[0]["totalCount"]==1 and all(summaries[0].get(k,0)==0 for k in ("failureCount","errorCount","skippedCount")),"actual official one complete case")
 need(re.fullmatch(re.escape(a["results_gcs_path"]+"/MediumPhone.arm-36-en-portrait")+r"/test_result_[0-9]+\.xml(?:#[0-9]+)?",summaries[0]["xmlSource"]["fileUri"]) is not None,"actual one exact backend test XML path")
 need(len(xml)<2_000_000 and b"<!" not in xml,"bounded official XML");x=ET.fromstring(xml);cases=list(x.iter("testcase"));need(len(cases)==1 and cases[0].get("classname")=="io.pixelgesture.qa.managed.PixelGestureManagedInstrumentation" and cases[0].get("name")=="testLifecycleAndFreshPicker" and not any(list(cases[0].iter(tag)) for tag in ("failure","error","skipped")),"actual official single testcase no failed/skipped")
 return e
def bounds(node):
 m=re.fullmatch(r"\[([0-9]+),([0-9]+)\]\[([0-9]+),([0-9]+)\]",node.get("bounds",""))
 need(m is not None,"actual finite node bounds");r=list(map(int,m.groups()));need(r[0]<r[2] and r[1]<r[3],"actual positive node bounds");return r
def owned_one(nodes,key,value,checkable=False):
 rows=[n for n in nodes if n.get("package")==PKG and n.get("visible")=="true" and n.get("enabled")=="true" and n.get(key)==value and (not checkable or n.get("checkable")=="true")]
 need(len(rows)==1,"one actual visible owned "+value);return rows[0]
def actual_extra(root,p2,g,final_picker,images,accessibility):
 keys=C["extra"]
 expected_names=[x["phase"] for x in keys]
 values=[];raw_updates=[]
 for i,n in enumerate(expected_names):
  r=j(raw(root,n+"-receipt.json"));b=raw(root,n+"-prefs.xml");p=pref(b)
  need(p==final_picker==r["actual_prefs"] and b==cmd(root,n+"-prefs") and sha(b)==r["prefs_sha256"],"extra actual exact final picker preferences retained")
  need(r["phase"]==n and r["uid"]==p2["uid"] and (r["boot"],r["system_server"])==(g["boot"],g["system_server"]) and r["xml"]==n+".xml" and r["png"]==n+".png","extra exact owner/guest/source receipt")
  count=2 if i<4 else 0
  sec=[cmd(root,n+"-secure-services").decode().strip(),cmd(root,n+"-secure-enabled").decode().strip()]
  one_accessibility(accessibility,n+"-secure",sec,1 if count==2 else 0)
  need(sec==r["secure"] and r["wms_count"]==count,"extra actual exact service state")
  states=[overlay(raw(root,n+"-windows-"+k+".txt"),p2["uid"]) for k in ("before","after")]
  need(states[0]==states[1] and len(states[0])==count and all(states[0].values()),"extra actual stable owned visible WMS")
  for k in ("before","after"):need(raw(root,n+"-windows-"+k+".txt").decode()==cmd(root,n+"-windows-"+k).decode().strip(),"extra raw actual window snapshot")
  u=raw(root,n+"-updates.xml") if r["update_bytes"] else b""
  need(len(u)==r["update_bytes"] and sha(u)==r["update_sha256"],"extra actual raw update state")
  raw_updates.append(u);values.append(pref(u) if u else {})
  nodes=tree(root,n,PKG);v=terms(nodes,PKG)
  if i<3:
   expected=["Recognized: Left edge inward swipe\nAction: Back (preview only)","Recognized: Right edge inward swipe\nAction: Back (preview only)","Try an enabled gesture"][i]
   desc="Local gesture practice area. Begin near the highlighted line and move or tap inside the area."
   need(expected in v and "Zone: "+["Left edge","Right edge","Bottom edge"][i] in v,"actual practice zone and result")
   if i==2:need("No active shortcuts in this zone. Choose another zone or configure a gesture first." in v and not any(x.startswith("Recognized:")for x in v),"actual disabled zone no recognized action")
   else:need("Configured shortcuts: 1" in v,"actual one configured touched zone")
   before=tree(root,n+"-input-before",PKG);pad=owned_one(before,"content-desc",desc)
   proof=j(raw(root,n+"-input.json"))
   need(set(proof)=={"direction","pad","track","display","command","expected","duration"} and proof["direction"]==i and proof["expected"]==expected and proof["duration"]==300,"actual exact scoped swipe receipt")
   rr=bounds(pad);need(proof["pad"]==rr and bounds(owned_one(nodes,"content-desc",desc))==rr,"same actual owned inset pad before and after")
   dd=proof["display"];tr=proof["track"]
   need(type(dd)is list and len(dd)==3 and all(type(x)is int for x in dd) and dd[:2]==images[n]["pixels"] and 100<=dd[2]<=1000 and type(tr)is list and len(tr)==4 and all(type(x)is int for x in tr),"actual display/coordinates")
   w,h,dpi=dd;scale=dpi/160;left,top,right,bottom=rr
   need(right<=w-round(40*scale) and left>=round(40*scale) and top>=round(40*scale) and bottom<=h-round(40*scale) and bottom-top>=round(180*scale)-1,"actual complete pad inset from system strips")
   x1,y1,x2,y2=tr;inside=lambda x,y:left<=x<right and top<=y<bottom
   need(inside(x1,y1) and inside(x2,y2) and ((i==0 and y1==y2 and x2>x1)or(i==1 and y1==y2 and x2<x1)or(i==2 and x1==x2 and y2<y1)) and ((x2-x1)**2+(y2-y1)**2)**.5>=round(56*scale)+2,"actual physical swipe direction/threshold")
   need(proof["command"]==f"input swipe {x1} {y1} {x2} {y2} 300" and not cmd(root,n+"-swipe").strip(),"actual successful single input swipe")
  elif i==3:
   need("Service connected" in v and "Gesture practice" in v and not any(x.startswith("Recognized:") for x in v),"practice closed real ordinary app")
  else:
   sw=owned_one(nodes,"text","Check automatically when opening or returning to the app",True)
   need(sw.get("checked")==("true" if i in (5,6) else "false"),"actual opt-in switch state")
   if i==4:need("Installed 0.7.1\nNot checked yet" in v,"actual not-yet-checked status")
   else:need(any(x.startswith("Installed 0.7.1\nLast successful check: ")for x in v),"actual last-success status")
 need(all(u==raw_updates[0] for u in raw_updates[:5]),"practice plus initial updater preserves protected update state")
 a,b,c,d=values[4:]
 need(a.get("auto_check","false")=="false" and "last_checked" not in a and "last_auto_attempt" not in a,"actual initial no prior auto check")
 need(set(b)==set(a)|{"auto_check","last_auto_attempt","last_checked"} and b.get("auto_check")=="true" and {k:v for k,v in b.items() if k not in ("auto_check","last_auto_attempt","last_checked")}=={k:v for k,v in a.items() if k!="auto_check"},"actual opted-in successful no new release; exact preference scope")
 window=j(raw(root,"update-check-window.json"))
 need(set(window)=={"startMs","completedMs","attemptMs","successMs"} and all(type(x)is int for x in window.values()) and 0<window["startMs"]<=window["attemptMs"]<=window["successMs"]<=window["completedMs"] and window["attemptMs"]==int(b["last_auto_attempt"]) and window["successMs"]==int(b["last_checked"]),"actual wall timestamp receipt joins prefs")
 focus=cmd(root,"update-background-confirmed").decode()
 need(re.search(r"(?m)^\s*mCurrentFocus=Window\{[^\n]*\s(?:com\.android\.launcher3|com\.google\.android\.apps\.nexuslauncher)/",focus) is not None and not cmd(root,"update-background").strip(),"actual native background to stock launcher")
 need(c==b and d==dict(b,auto_check="false"),"actual foreground daily/cooldown no duplicate and opt-out exact")
 return {"practice_count":4,"update_count":4}
def actual_signed(root,g,images,accessibility):
 old,new=SIGNED["old"],SIGNED["new"]
 need(old["package"]==new["package"]==PKG and old["code"]==8 and new["code"]==9 and old["sha256"]!=new["sha256"] and old["cert_sha256"]==new["cert_sha256"],"exact distinct original signed versions")
 def exact_file(label,path,b):
  need(re.fullmatch(r"/[A-Za-z0-9_/.=~-]+",path) and ".." not in path,"safe exact staged or installed path")
  need(cmd(root,label+"-bytes").decode().strip()==str(b["bytes"]) and re.fullmatch(re.escape(b["sha256"])+r"\s+"+re.escape(path),cmd(root,label+"-sha").decode().strip()) is not None,"actual exact staged or installed bytes "+label)
 def guest(label):
  need(all(cmd(root,label+"-"+k).decode().strip()==g[v] for k,v in (("serial","serial"),("boot","boot"),("system","system_server"),("user","user"))),"actual same guest "+label)
 def uid_raw(label):
  s=cmd(root,label).decode().strip();m=re.findall(r"(?m)^package:"+re.escape(PKG)+r" uid:([0-9]+)$",s)
  need(len(m)==1 and int(m[0])>=10000,"actual exact owned UID "+label);return int(m[0])
 def absent(label):
  need(not cmd(root,label+"-product").strip() and not cmd(root,label+"-legacy").strip(),"actual target and legacy absent "+label)
 def signed_id(label,b,uid):
  r=j(raw(root,label+"-facts.json"))
  want={"package":PKG,"uid":uid,"apk_sha256":b["sha256"],"apk_bytes":b["bytes"],"version_code":b["code"],"version_name":b["version"],"cert_sha256":b["cert_sha256"],"debuggable":False,"boot":g["boot"],"serial":g["serial"],"system_server":g["system_server"]}
  need(r==want and type(r["uid"]) is int and type(r["version_code"]) is int and type(r["apk_bytes"]) is int and r["debuggable"] is False,"actual same original signed non-debug identity "+label)
  guest(label)
  path=cmd(root,label+"-path").decode().strip()
  need(re.fullmatch(r"package:/data/app/[A-Za-z0-9_/.=~-]+/base\.apk",path) is not None,"exact installed base path")
  exact_file(label,path[8:],b);need(uid_raw(label+"-uid")==uid,"actual same UID after overlay");return path
 absent("signed-old-before");absent("cleanup-owned-package-after")
 exact_file("actual-staged-product",PUSH["debug_gcs_path"],{"bytes":APP["apk_bytes"],"sha256":APP["apk_sha256"]})
 for k,b in (("old",old),("new",new)):
  path=PUSH["signed_"+k+"_gcs_path"];exact_file("actual-staged-"+k+"-signed",path,b);exact_file("signed-"+k+"-stage",path,b)
 need(cmd(root,"signed-old-install").decode().strip()=="Success" and cmd(root,"signed-new-upgrade").decode().strip()=="Success" and cmd(root,"signed-owned-uninstall").decode().strip()=="Success","actual fresh original then covering install then cleanup")
 uid=uid_raw("signed-old-uid-initial")
 paths={}
 for label,b in (("signed-old-identity",old),("signed-before-upgrade",old),("signed-new-identity",new),("signed-after-upgrade",new),("signed-cleanup-identity",new)):
  paths[label]=signed_id(label,b,uid)
 need(paths["signed-old-identity"]==paths["signed-before-upgrade"] and paths["signed-new-identity"]==paths["signed-after-upgrade"]==paths["signed-cleanup-identity"],"exact old/new installed paths stable within each generation")
 specs=(("master","text","Enable all configured gestures",False),("left","content-desc","Left edge inward swipe: Home",None),("right","content-desc","Right edge inward swipe: Recent apps",None),("haptic","text","Light haptic feedback after an action",False),("version","text",None,None))
 for name,b in (("old",old),("new",new)):
  for k,key,value,checked in specs:
   n="signed-"+name+"-"+k;guest(n);nodes=tree(root,n,PKG)
   if k=="version":value="Pixel Gesture "+b["version"]+" · Android 11+"
   target=owned_one(nodes,key,value,checked is not None)
   rr=bounds(target);w,h=images[n]["pixels"];need(0<=rr[0]<rr[2]<=w and 0<=rr[1]<rr[3]<=h,"actual fully visible signed control")
   if checked is not None:need(target.get("checked")=="false","actual retained unchecked switch")
   win=[]
   for side in ("before","after"):
    vals=[cmd(root,n+"-secure-"+side+"-"+a).decode().strip() for a in ("services","enabled")]
    one_accessibility(accessibility,n+"-secure-"+side,vals,0)
    data=raw(root,n+"-windows-"+side+".txt");need(data.decode()==cmd(root,n+"-windows-"+side).decode().strip(),"actual signed raw WMS same snapshot")
    win.append(overlay(data,uid))
   need(win==[{},{}],"actual no owned signed overlays before/after screenshot")
 absent("signed-cleanup-final")
 need(j(raw(root,"signed-cleanup.json"))=={"actual_owned_signed_package_absent":True,"actual_same_original_signer_upgrade":True,"same_guest":True},"actual signed package cleanup and covering upgrade")
 return {"original_cert":old["cert_sha256"],"old_sha256":old["sha256"],"new_sha256":new["sha256"],"same_installed_uid":uid,"four_settings_preserved":True,"native_screens":len(SIGNED_SCREENS),"cleanup":True}

def verify(root,approval,matrix,step,xml,billing):
 official=exact_matrix(approval,matrix,step,xml,billing);idx=j(raw(root,"evidence-index.json"))
 need(idx["schema"]==SCOPE+"-evidence" and idx["success"] is True and set(idx)=={"schema","success","files"},"actual terminal success index")
 files={p.name for p in root.iterdir() if p.is_file()};need(files==set(idx["files"])|{"evidence-index.json"} and len(files)==len(list(root.iterdir())) and len(files)<2000,"actual exact raw roster")
 total=0
 for n,v in idx["files"].items():
  need(re.fullmatch("[A-Za-z0-9_.-]+",n) and n not in (".",".."),"exact raw member path");b=raw(root,n);total+=len(b);need(0<len(b)<=16*1024*1024 and total<256*1024*1024 and pin(b)==v,"actual every raw member")
 t=j(raw(root,"terminal.json"));need(t["schema"]==SCOPE and t["status"]=="MANAGED_NATIVE_29_ORIGINAL_SIGNED_UPGRADE_ACTUAL_PASS" and t["phases"]==PHASES and t["picker"]==PICKER and t["extra"]==EXTRA and t["signed_screens"]==SIGNED_SCREENS and t["original_same_signed_upgrade"] is True and t["app_debug_sha256"]==APP["apk_sha256"] and t["project"]==approval["project"] and t["candidate_head"]==APP["head"] and t["candidate_tree"]==APP["tree"] and t["producer_run"]==str(APP["producer_run"]) and t["error_type"]=="" and type(t["test_elapsed_ms"]) is int and 0<t["test_elapsed_ms"]<=45*60*1000,"actual terminal exact debug29 and original signed upgrade")
 g=j(raw(root,"neutral-admission.json"));need([g["serial"],g["boot"],g["system_server"]]==t["actual_owned_guest"] and re.fullmatch("[A-Za-z0-9_.:-]{1,128}",g["serial"]) and g["serial"]!="unknown" and re.fullmatch("[0-9a-f]{8}(?:-[0-9a-f]{4}){3}-[0-9a-f]{12}",g["boot"]) and re.fullmatch("[1-9][0-9]*",g["system_server"]) and type(g["single_ui_automation_flag"]) is int and g["single_ui_automation_flag"]==1 and g["user"]=="0","one actual managed neutral guest and automation")
 for n,v in (("qemu","1"),("ftl","true"),("abi","arm64-v8a"),("api","36"),("hardware","ranchu"),("boot-complete","1")):need(cmd(root,n).decode().strip()==v,"actual raw "+n)
 need(cmd(root,"locale").decode().strip().startswith("en"),"actual raw guest locale")
 for n,k in (("serial","serial"),("boot","boot"),("system","system_server"),("user","user")):
  need(cmd(root,n+"-original").decode().strip()==g[k] and cmd(root,"cleanup-end-"+n).decode().strip()==g[k],"actual original/final same guest "+n)
 for label in ("initial-product","initial-legacy","old-ui-helper"):
  need(not cmd(root,label).strip(),"actual initial no target/legacy/helper package")
 accessibility=accessibility_evidence(root)

 p1=j(raw(root,"fresh-native-install-facts.json"));p2=j(raw(root,"fresh-picker-install-facts.json"))
 for p in (p1,p2):
  need(p["package"]==PKG and p["apk_sha256"]==APP["apk_sha256"] and type(p["uid"]) is int and p["uid"]>=10000 and (p["boot"],p["serial"],p["system_server"])==(g["boot"],g["serial"],g["system_server"]),"actual identical immutable APK/same guest fresh scopes")
 for label in ("fresh-native-install","fresh-picker-install"):
  need(cmd(root,label).decode().strip()=="Success","actual successful fresh install")
  need(cmd(root,label+"-stage-bytes").decode().strip()==str(APP["apk_bytes"]) and cmd(root,label+"-stage-sha").decode().split()[0]==APP["apk_sha256"],"actual exact staged immutable APK")
 need(cmd(root,"native-fixture-removed").decode().strip()=="Success","actual original owned uninstall before picker")
 images={n:picture(root,n) for n in PHASES+EXTRA+SIGNED_SCREENS+["neutral-settings","neutral-launcher","picker-home","picker-empty-search","picker-final"]};need(len({tuple(v["pixels"]) for v in images.values()})==1,"actual same screen orientation")
 tree(root,"neutral-settings","com.android.settings");launcher=tree(root,"neutral-launcher");need(launcher[0].get("package") in ("com.android.launcher3","com.google.android.apps.nexuslauncher"),"actual stock launcher")
 phase=[];sec=[];up=[]
 for i,n in enumerate(PHASES):
  r=j(raw(root,n+"-receipt.json"));b=raw(root,n+"-prefs.xml");p=pref(b);need(p==r["actual_prefs"] and sha(b)==r["prefs_sha256"] and b==cmd(root,n+"-prefs"),"actual raw pref XML same phase")
  need(r["phase"]==n and r["uid"]==p1["uid"] and r["boot"]==g["boot"] and r["system_server"]==g["system_server"] and r["xml"]==n+".xml" and r["png"]==n+".png","actual phase identity")
  s=[cmd(root,n+"-secure-services").decode().strip(),cmd(root,n+"-secure-enabled").decode().strip()];need(s==r["secure"],"actual same raw secure values");one_accessibility(accessibility,n+"-secure",s,1 if i in (7,8,9,11) else 0)
  u=raw(root,n+"-updates.xml") if r["update_bytes"] else b"";need(len(u)==r["update_bytes"] and sha(u)==r["update_sha256"],"actual exact update state")
  nodes=tree(root,n,PKG);v=terms(nodes,PKG)
  for i0,msg in ((0,"Service off. Enable Pixel Gesture in Android settings."),(7,"Service connected"),(8,"Service connected. Gestures paused."),(9,"Service connected"),(10,"Service off. Enable Pixel Gesture in Android settings."),(11,"Service connected"),(12,"Service off. Enable Pixel Gesture in Android settings.")):
   if i==i0:need(msg in v,"actual visible status "+n)
  if i==3:need(any("This preset has 36 bindings, with 2 active" in x and "Active shortcuts in this preset:" in x and "Left edge inward swipe: Back" in x and "Right edge inward swipe: Back" in x for x in v),"real 36/2 exact review")
  if i>=7:
   count=2 if i in (7,9,11) else 0;need(r["wms_count"]==count,"actual overlay expected")
   states=[overlay(raw(root,n+"-windows-"+k+".txt"),p1["uid"]) for k in ("before","after")]
   need(states[0]==states[1] and len(states[0])==count and all(states[0].values()),"actual same owner/surfaces across screenshots")
   for k in ("before","after"):need(raw(root,n+"-windows-"+k+".txt").decode()==cmd(root,n+"-windows-"+k).decode().strip(),"actual WMS raw same phase")
  else:need(r["wms_count"]==-1,"no invented overlay count")
  phase.append(p);sec.append(s);up.append(u)
 baseline,configured=phase[0],phase[1]
 need(all(baseline.get(k)==v for k,v in {"edge_width":"18","master_enabled":"true","touch_sensitivity":"standard","tap_timing":"system","language":"en","left_in":"back","right_in":"back"}.items()) and {g0 for g0 in GESTURES if baseline.get(g0+"_enabled")=="true"}=={"left_in","right_in"},"actual initial default")
 profile(baseline,configured,{"touch_sensitivity":"shorter","tap_timing":"relaxed"})
 need(phase[2]==configured,"export unchanged");profile(configured,phase[3],{"touch_sensitivity":"longer","tap_timing":"system"});need(phase[4]==phase[3] and all(phase[i]==configured for i in (5,6,7,9,10,11,12)),"exact import/cancel/recovery and final prefs");profile(configured,phase[8],{"master_enabled":"false"})
 need(all(u==up[0] for u in up),"actual preserved update state; each lifecycle secure state independently censused above")
 e=raw(root,"exported.pgpreset");lines=e.decode("utf-8").splitlines();need(0<len(e)<=16384 and e.endswith(b"\n") and len(lines)==113 and lines[0]=="PixelGesture-preset-v1","actual 112-field export")
 rows=[x.split("=") for x in lines[1:]];need(all(len(x)==2 for x in rows) and [x[0] for x in rows]==ROSTER and dict(rows)=={k:configured.get(k,"") if k.endswith("_app_package") else configured[k] for k in ROSTER},"actual exact exported preferences")
 need(raw(root,"malformed.pgpreset")==e+b"master_enabled=false\n","actual exact malformed owned SAF fixture")
 checks=[]
 for i,n in enumerate(PICKER,1):
  label=f"picker-{i:02d}";r=j(raw(root,label+"-receipt.json"));b=raw(root,label+"-prefs.xml");p=pref(b)
  need(r["case"]==n and r["actual_prefs"]==p and r["prefs_sha256"]==sha(b) and b==cmd(root,label+"-prefs") and r["uid"]==p2["uid"] and (r["boot"],r["system_server"])==(g["boot"],g["system_server"]),"actual same fresh picker raw")
  tree(root,label,PKG);checks.append(p)
 old=checks[0].get("left_in_app_package");need(old in (None,"",PKG) and all(p["left_in"]=="back" for p in checks[:5]) and checks[4].get("left_in_app_package")==old and checks[5]["left_in"]=="open_app" and checks[5]["left_in_app_package"]==PKG and checks[6]["left_in"]==checks[7]["left_in"]=="back" and checks[7]["right_in"]==checks[0]["right_in"],"all original exact picker state")
 need("No matching apps" in terms(tree(root,"picker-empty-search",PKG),PKG),"actual recoverable empty search")
 tree(root,"picker-home",PKG);tree(root,"picker-final",PKG)
 extra_count=actual_extra(root,p2,g,checks[7],images,accessibility)
 clean=j(raw(root,"cleanup.json"));need(clean=={"exact_owned_fixture_absent":True,"actual_secure_disabled":True,"same_guest":True} and cmd(root,"cleanup-owned-package").decode().strip()=="Success" and not cmd(root,"cleanup-final-product").strip() and not cmd(root,"cleanup-final-legacy").strip(),"actual no owned remaining or legacy")
 signed=actual_signed(root,g,images,accessibility)
 return {"status":"MANAGED_29_ORIGINAL_SIGNED_UPGRADE_RAW_VERIFIED_VISUAL_PENDING","project":approval["project"],"official_matrix":approval["matrix"],"tool_results":official,"apk_sha256":APP["apk_sha256"],"guest":g,"lifecycle_count":13,"picker_count":8,**extra_count,"screen_pins":images,"raw_count":len(idx["files"]),"official_xml_sha256":sha(xml),"visual_review_pending":True,"signed_upgrade":True,"signed_receipt":signed,"actual_accessibility_census_pairs":len(accessibility),"framework_automation_teardown_poststate_measured":False}
if __name__=="__main__":
 a=argparse.ArgumentParser()
 for n in ("raw","approval","matrix","step","xml","billing","out"):a.add_argument("--"+n,type=pathlib.Path,required=True)
 x=a.parse_args();r=verify(x.raw,j(x.approval.read_bytes()),j(x.matrix.read_bytes()),j(x.step.read_bytes()),x.xml.read_bytes(),j(x.billing.read_bytes()))
 with x.out.open("x") as f:json.dump(r,f,sort_keys=True);f.write("\n")
