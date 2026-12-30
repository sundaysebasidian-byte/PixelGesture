"""Closed transcript/parser controls only, never actual native evidence."""
import base64,importlib.util,pathlib,unittest,xml.etree.ElementTree as ET
P=pathlib.Path(__file__).resolve().parent
s=importlib.util.spec_from_file_location("ui_parse",P/"ui-tree/parse.py");U=importlib.util.module_from_spec(s);s.loader.exec_module(U)
def fixture():
 attrs={k:"false" for k in U.BOOL};attrs.update(text="Service connected",**{"resource-id":"", "class":"android.widget.TextView", "package":"com.pixelgesture.next", "content-desc":"", "bounds":"[0,0][100,20]", "enabled":"true"})
 root=ET.Element("hierarchy");ET.SubElement(root,"node",attrs);raw=ET.tostring(root,encoding="utf-8")
 return raw,wrap(raw)
def wrap(raw,flag="1",num="1",code="-1"):
 return ("INSTRUMENTATION_RESULT: qa_tree="+base64.b64encode(raw).decode()+"\nINSTRUMENTATION_RESULT: qa_flag="+flag+"\nINSTRUMENTATION_RESULT: qa_nodes="+num+"\nINSTRUMENTATION_RESULT: qa_status=ACTUAL_NON_SUPPRESSING_HIERARCHY\nINSTRUMENTATION_CODE: "+code+"\n").encode()
class Controls(unittest.TestCase):
 def test_exact_tree_and_real_source_selector(self):
  raw,r=fixture();actual,root,count=U.result(r);self.assertEqual((actual,count),(raw,1));self.assertEqual(root[0].get("text"),"Service connected")
  s=importlib.util.spec_from_file_location("native",P/"native-smoke.py");n=importlib.util.module_from_spec(s);s.loader.exec_module(n)
  self.assertEqual(n.find(root,n.PKG,text="Service connected").get("package"),n.PKG)
  self.assertIsNone(n.find(root,n.PKG,text="Service off"))
 def test_typed_non_suppressing_and_terminal_rejects(self):
  raw,r=fixture()
  for bad in (wrap(raw,flag="0"),wrap(raw,flag="2"),wrap(raw,num="2"),wrap(raw,code="0"),r+b"INSTRUMENTATION_RESULT: qa_flag=1\n",r+b"INSTRUMENTATION_CODE: -1\n",r.replace(b"ACTUAL_NON_SUPPRESSING_HIERARCHY",b"HOLD_IllegalStateException"),r+b"Exception\n",r[:-20],b"x"*300001):
   with self.assertRaises((ValueError,ET.ParseError)):U.result(bad)
 def test_actual_xml_schema_and_adversaries(self):
  raw,_=fixture()
  for bad in (b'<!DOCTYPE hierarchy>'+raw,raw.replace(b'[0,0][100,20]',b'[-1,0][100,20]'),raw.replace(b'[0,0][100,20]',b'[0,0][9000,20]'),raw.replace(b'enabled="true"',b'enabled="maybe"'),raw.replace(b'enabled="true"',b'unknown="true"'),raw.replace(b'</hierarchy>',b'<node /></hierarchy>')):
   with self.assertRaises((ValueError,ET.ParseError)):U.result(wrap(bad))
 def test_qa_self_target_source_contract(self):
  java=(P/"ui-tree/UiTreeInstrumentation.java").read_text();m=ET.parse(P/"ui-tree/AndroidManifest.xml").getroot();ns="{http://schemas.android.com/apk/res/android}"
  self.assertEqual(m.get("package"),U.PKG);self.assertEqual([x.tag for x in m],["uses-sdk","application","instrumentation"]);self.assertEqual(m.find("instrumentation").get(ns+"targetPackage"),U.PKG)
  self.assertEqual(java.count("getUiAutomation(flag)"),1);self.assertEqual(java.count("finish(status,result)"),1);self.assertIn("UiAutomation.FLAG_DONT_SUPPRESS_ACCESSIBILITY_SERVICES",java)
  for forbidden in ("adoptShellPermissionIdentity(","Runtime.getRuntime(","executeShellCommand(","getUiAutomation()",".disconnect("):
   self.assertNotIn(forbidden,java)
  native=(P/"native-smoke.py").read_text();self.assertNotIn('"uiautomator","dump"',native)
  self.assertIn('"instrument","-w","-r",UI.RUNNER',native)
if __name__=="__main__":unittest.main(verbosity=2)
