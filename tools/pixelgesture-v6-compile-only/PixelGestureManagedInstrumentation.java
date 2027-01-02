package io.pixelgesture.qa.managed;

import android.accessibilityservice.AccessibilityServiceInfo;
import android.app.Activity;
import android.app.Instrumentation;
import android.app.UiAutomation;
import android.content.Context;
import android.content.ComponentName;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageInfo;
import android.content.pm.PackageManager;
import android.graphics.Bitmap;
import android.graphics.Rect;
import android.os.Build;
import android.os.Bundle;
import android.os.ParcelFileDescriptor;
import android.os.SystemClock;
import android.os.UserHandle;
import android.provider.Settings;
import android.util.Base64;
import android.util.DisplayMetrics;
import android.util.Xml;
import android.view.WindowManager;
import android.view.accessibility.AccessibilityNodeInfo;
import android.view.accessibility.AccessibilityManager;
import org.json.JSONArray;
import org.json.JSONObject;
import org.xmlpull.v1.XmlSerializer;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.*;
import java.util.concurrent.*;
import java.util.regex.*;

import static io.pixelgesture.qa.managed.ManagedRules.*;

/**
 * INERT exact 13+8 source port. Binding a separately authorized project and
 * immutable producer/worker policy is mandatory before a single real run.
 * One plain Instrumentation and one non-suppressing automation, never nested.
 */
public final class PixelGestureManagedInstrumentation extends Instrumentation {
    static final String HARNESS="io.pixelgesture.qa.managed.harness", TEST_PKG="io.pixelgesture.qa.managed.test";
    static final String LEGACY="com.pixelgesture", SETTINGS="com.android.settings";
    static final String MAIN=PKG+"/com.pixelgesture.MainActivity", SERVICE=PKG+"/com.pixelgesture.GestureAccessibilityService", TITLE="Pixel Gesture Next";
    static final String APK_SHA="e120cf33f3fdbf0cddba4f0b309a3b3c62630bb2511f66c79b0cc0b0e7dfb705", CERT="795020fbd3e261da9853976b8b49a5ed674886492bb0d54aaaa97b79a7a48569";
    static final String HEAD="b2e0d551de1b95c08421cc65b67a24451936685e", TREE="49ced5d2ac70c14bd2fff60e243d90981be910d4", RUN="52823785093", APK="/data/local/tmp/pixelgesture-v9-debug.apk";
    static final long APK_LEN=232403L;
    static final String EXPECTED_PROJECT="UNBOUND_SEPARATE_PIXELGESTURE_SPARK_PROJECT";
    static final String SCOPE="pixelgesture-managed-arm36-native-29-and-signed-upgrade-v3", TEST="testLifecycleAndFreshPicker";
    static final String EXPORT="PixelGesture-settings.pgpreset", BAD="PixelGesture-malformed-qa.pgpreset", DOWNLOAD="/sdcard/Download/";
    final List<String> phases=new ArrayList<>(), picker=new ArrayList<>(), extra=new ArrayList<>();
    Bundle args; Context context; UiAutomation ui; File results;
    boolean admitted=false,owned=false,cleaning=false;long startedMs;int uid,seq,trees;String serial,boot,system,user,exportName,exportSha,badSha,pendingSaf;
    byte[] exportBytes;
    boolean exactGuest=false,ownNonSuppressing=false;
    JSONObject beforeAutomation;
    final Map<String[],JSONObject> secureProofs=new IdentityHashMap<>();
    @Override public void onCreate(Bundle a){super.onCreate(a);args=a;start();}
    private Bundle status(){Bundle b=new Bundle();b.putString("class",getClass().getName());b.putString("test",TEST);b.putInt("current",1);b.putInt("numtests",1);return b;}
    @Override public void onStart(){
        startedMs=SystemClock.elapsedRealtime();Bundle s=status();s.putString("stream","\n"+getClass().getName()+":");sendStatus(1,s);
        Throwable failure=null;
        try {perform();}catch(Throwable e){failure=e;}
        if(admitted)try{cleaning=true;cleanup();}catch(Throwable e){if(failure==null)failure=e;else failure.addSuppressed(e);}
        if(results!=null)try{
            writeJson("terminal.json",new JSONObject().put("schema",SCOPE).put("status",failure==null?"MANAGED_NATIVE_29_ORIGINAL_SIGNED_UPGRADE_ACTUAL_PASS":"HOLD").put("phases",new JSONArray(phases)).put("picker",new JSONArray(picker)).put("extra",new JSONArray(extra)).put("signed_screens",new JSONArray(signedScreens)).put("original_same_signed_upgrade",signedUpgradePassed).put("app_debug_sha256",APK_SHA).put("project",EXPECTED_PROJECT).put("candidate_head",HEAD).put("candidate_tree",TREE).put("producer_run",RUN).put("test_elapsed_ms",SystemClock.elapsedRealtime()-startedMs).put("last_tree",trees).put("actual_owned_guest",new JSONArray(Arrays.asList(serial,boot,system))).put("error_type",failure==null?"":failure.getClass().getSimpleName()));
            if(failure!=null){byte[] stack=android.util.Log.getStackTraceString(failure).getBytes(StandardCharsets.UTF_8);need(stack.length>0&&stack.length<=131072,"bounded actual failure stack");persist("failure-stack.txt",stack);}
            index(failure==null);
        }catch(Throwable e){if(failure==null)failure=e;else failure.addSuppressed(e);}
        Bundle end=status();
        if(failure==null){end.putString("stream",".");sendStatus(0,end);}
        else{end.putString("stack",android.util.Log.getStackTraceString(failure));end.putString("stream","\nFAIL owned PixelGesture native");sendStatus(-2,end);}
        Bundle last=new Bundle();last.putString("stream",failure==null?"\nOK (1 test)\n":"\nFAILURES!!!\nTests run: 1, Failures: 1\n");
        // Stock framework owns the one registration teardown; no catch or disconnect.
        finish(failure==null?Activity.RESULT_OK:Activity.RESULT_CANCELED,last);
    }
    private void sourceGate(){
        need(EXPECTED_PROJECT.equals("pixelgesture-arm-qa")&&SIGNED_NEW_SHA.matches("[0-9a-f]{64}")&&SIGNED_NEW_LEN>0,"unbound project or original signed package refused");
        need(args!=null&&EXPECTED_PROJECT.equals(args.getString("project"))&&SCOPE.equals(args.getString("scope"))&&HEAD.equals(args.getString("head"))&&TREE.equals(args.getString("tree"))&&RUN.equals(args.getString("run"))&&APK_SHA.equals(args.getString("apkSha"))&&SIGNED_NEW_SHA.equals(args.getString("signedNewSha")),"exact root approved immutable producer arguments");
        context=getTargetContext();
        need(context.getPackageName().equals(HARNESS)&&getContext().getPackageName().equals(TEST_PKG)&&Build.VERSION.SDK_INT==36&&Build.SUPPORTED_ABIS.length>0&&Build.SUPPORTED_ABIS[0].equals("arm64-v8a")&&Build.HARDWARE.equals("ranchu")&&"true".equals(Settings.System.getString(context.getContentResolver(),"firebase.test.lab")),"actual owned managed ARM36 before any mutation");
    }
    private File fresh(String n)throws Exception{
        need(n.matches("[A-Za-z0-9_.-]+")&&!n.equals(".")&&!n.equals(".."),"exact output name");
        File f=new File(results,n);need(f.getCanonicalFile().getParentFile().equals(results.getCanonicalFile())&&f.createNewFile(),"fresh result file "+n);return f;
    }
    private void persist(String n,byte[] v)throws Exception{
        need(v.length<=16*1024*1024,"bounded raw evidence");try(OutputStream o=new FileOutputStream(fresh(n))){o.write(v);}
    }
    private void writeJson(String n,JSONObject v)throws Exception{persist(n,v.toString().getBytes(StandardCharsets.UTF_8));}
    private static String hex(byte[] b){StringBuilder s=new StringBuilder();for(byte x:b)s.append(String.format(Locale.ROOT,"%02x",x&255));return s.toString();}
    private static String sha(byte[] b)throws Exception{return hex(MessageDigest.getInstance("SHA-256").digest(b));}
    private static byte[] read(InputStream in,int cap)throws Exception{ByteArrayOutputStream o=new ByteArrayOutputStream();byte[] b=new byte[8192];int n;while((n=in.read(b))!=-1){need(o.size()+n<=cap,"bounded stream");o.write(b,0,n);}return o.toByteArray();}
    // Preserve the first actual partial shell streams when a managed command
    // fails or times out, without ever turning incomplete framing into success.
    private static final class Accumulator {
        final ByteArrayOutputStream out=new ByteArrayOutputStream();final int cap;
        Accumulator(int cap){this.cap=cap;}
        byte[] drain(InputStream in)throws Exception{byte[] b=new byte[8192];int n;while((n=in.read(b))!=-1){synchronized(this){need(out.size()+n<=cap,"bounded shell raw stream");out.write(b,0,n);}}return snapshot();}
        synchronized byte[] snapshot(){return out.toByteArray();}
    }
    private long absoluteDeadline(){return startedMs+(cleaning?43L:35L)*60L*1000L;}
    private void withinBudget(){need(SystemClock.elapsedRealtime()<absoluteDeadline(),"bounded actual native body/owned cleanup elapsed budget");}
    private byte[] shellRaw(String label,String command,int timeout,boolean allowOne)throws Exception{
        withinBudget();
        boolean normal=command.matches("[A-Za-z0-9_./=~#:,% -]+")&&!command.contains("..");
        // Only exact base64 freshly derived from the app's own exported preset
        // may write this fixed malformed SAF fixture; no arbitrary shell input.
        boolean malformed=command.matches("printf %s '[A-Za-z0-9+/=]{1,24000}' \\| base64 -d > /sdcard/Download/PixelGesture-malformed-qa\\.pgpreset");
        need(ui!=null&&(normal||malformed||command.equals(SAF_OPEN))&&timeout>0&&timeout<=180&&++seq<=1600,"fixed bounded literal shell command");
        String n=String.format(Locale.ROOT,"cmd-%04d-%s",seq,label);File dest=fresh(n+".txt");
        ParcelFileDescriptor[] p=ui.executeShellCommandRwe("sh");need(p!=null&&p.length==3&&p[0]!=null&&p[1]!=null&&p[2]!=null,"actual public shell bridge");
        ExecutorService workers=Executors.newFixedThreadPool(3);
        try(InputStream out=new ParcelFileDescriptor.AutoCloseInputStream(p[0]);OutputStream in=new ParcelFileDescriptor.AutoCloseOutputStream(p[1]);InputStream err=new ParcelFileDescriptor.AutoCloseInputStream(p[2])){
            byte[] script=(command+" 2>&1\nx=$?\nprintf '\\n"+RC+"%s\\n' \"$x\"\nexit \"$x\"\n").getBytes(StandardCharsets.UTF_8);
            final Accumulator oa=new Accumulator(16*1024*1024),ea=new Accumulator(65536);
            Future<byte[]> a=workers.submit(new Callable<byte[]>(){public byte[] call()throws Exception{return oa.drain(out);}}), b=workers.submit(new Callable<byte[]>(){public byte[] call()throws Exception{return ea.drain(err);}});
            Future<?> writer=workers.submit(new Callable<Void>(){public Void call()throws Exception{in.write(script);in.flush();in.close();return null;}});
            long until=Math.min(absoluteDeadline(),SystemClock.elapsedRealtime()+timeout*1000L);byte[] raw,errors;
            try{
                writer.get(Math.max(1,until-SystemClock.elapsedRealtime()),TimeUnit.MILLISECONDS);
                raw=a.get(Math.max(1,until-SystemClock.elapsedRealtime()),TimeUnit.MILLISECONDS);errors=b.get(Math.max(1,until-SystemClock.elapsedRealtime()),TimeUnit.MILLISECONDS);
            }catch(Exception failed){
                try(OutputStream f=new FileOutputStream(dest)){f.write(oa.snapshot());}
                byte[] stderrPartial=ea.snapshot();if(stderrPartial.length>0)persist(n+".bridge-stderr.txt",stderrPartial);
                throw failed;
            }
            try(OutputStream f=new FileOutputStream(dest)){f.write(raw);}
            if(errors.length>0)persist(n+".bridge-stderr.txt",errors);
            return frame(raw,errors,allowOne);
        }finally{workers.shutdownNow();}
    }
    private String sh(String label,String cmd,int sec)throws Exception{return utf(shellRaw(label,cmd,sec,false)).trim();}
    private String sh(String label,String cmd)throws Exception{return sh(label,cmd,25);}
    private void sameGuest(String n)throws Exception{
        need(sh(n+"-serial","getprop ro.serialno").equals(serial)&&sh(n+"-boot","cat /proc/sys/kernel/random/boot_id").equals(boot)&&sh(n+"-system","pidof system_server").equals(system)&&sh(n+"-user","am get-current-user").equals(user),"same actual guest/user");
    }
    private boolean exists(String n,String pkg)throws Exception{return containsPackage(sh(n,"pm list packages "+pkg),pkg);}
    private void stoppedPackage(String n)throws Exception{need(!exists(n+"-product",PKG)&&!exists(n+"-legacy",LEGACY),"fresh no existing target/legacy");}
    private void checkFile(String n,String path,String digest,long bytes)throws Exception{
        need(path.matches("/[A-Za-z0-9_/.=~-]+")&&!path.contains(".."),"fixed exact file path");
        need(sh(n+"-bytes","stat -c %s "+path).equals(Long.toString(bytes))&&sh(n+"-sha","sha256sum "+path,40).matches(Pattern.quote(digest)+"\\s+"+Pattern.quote(path)),"actual exact staged or installed immutable bytes "+n);
    }
    private void exactInstalled(String n)throws Exception{
        String path=sh(n+"-path","pm path "+PKG);need(path.matches("package:/data/app/[A-Za-z0-9_/.=~-]+/base\\.apk"),"single installed exact APK path");
        checkFile(n,path.substring(8),APK_SHA,APK_LEN);
        PackageInfo p=context.getPackageManager().getPackageInfo(PKG,PackageManager.GET_SIGNING_CERTIFICATES);
        need(p.packageName.equals(PKG)&&p.getLongVersionCode()==9&&p.versionName.equals("0.7.1")&&(p.applicationInfo.flags&ApplicationInfo.FLAG_DEBUGGABLE)!=0&&p.applicationInfo.uid==uid&&p.signingInfo!=null&&!p.signingInfo.hasMultipleSigners()&&p.signingInfo.getApkContentsSigners().length==1&&sha(p.signingInfo.getApkContentsSigners()[0].toByteArray()).equals(CERT),"exact installed package/version/debug/original producer signer");
    }
    private void install(String n)throws Exception{
        sameGuest(n);stoppedPackage(n+"-before");checkFile(n+"-stage",APK,APK_SHA,APK_LEN);
        // Mark ownership only after previously absent package install succeeds,
        // and require actual installed SHA before any cleanup action.
        String s=sh(n,"pm install "+APK,120);need(s.equals("Success"),"actual immutable fresh install");owned=true;
        uid=ownUid(sh(n+"-uid","cmd package list packages -U "+PKG));
        exactInstalled(n+"-identity");String runAs=sh(n+"-run-as","run-as "+PKG+" id");
        Matcher u=Pattern.compile("^uid=([0-9]+)\\b.*").matcher(runAs);need(u.matches()&&Integer.parseInt(u.group(1))==uid,"actual exact debuggable run-as owner; unavailable HOLD");
        writeJson(n+"-facts.json",new JSONObject().put("package",PKG).put("uid",uid).put("apk_sha256",APK_SHA).put("boot",boot).put("serial",serial).put("system_server",system));
    }
    private void uninstall(String n)throws Exception{
        need(admitted&&owned,"only exact installed owned fixture");sameGuest(n);exactInstalled(n+"-identity");
        need(inactive(secure()),"actual own service disabled before uninstall");
        need(sh(n,"pm uninstall "+PKG,120).equals("Success"),"actual owned uninstall");owned=false;stoppedPackage(n+"-after");
    }
    private static String nullable(JSONObject v,String key)throws Exception{return v.isNull(key)?null:v.getString(key);}
    private static List<String> components(JSONObject v)throws Exception{
        List<String> out=new ArrayList<>();JSONArray a=v.getJSONArray("bound_components");
        for(int i=0;i<a.length();i++)out.add(a.getString(i));return out;
    }
    private JSONObject accessibilitySnapshot()throws Exception{
        AccessibilityManager am=context.getSystemService(AccessibilityManager.class);
        need(am!=null,"actual accessibility manager");
        List<AccessibilityServiceInfo> enabled=am.getEnabledAccessibilityServiceList(AccessibilityServiceInfo.FEEDBACK_ALL_MASK);
        need(enabled!=null&&enabled.size()<=64,"bounded actual bound accessibility roster");
        SortedSet<String> ids=new TreeSet<>();
        for(AccessibilityServiceInfo svc:enabled){
            need(svc!=null&&svc.getId()!=null&&svc.getResolveInfo()!=null&&svc.getResolveInfo().serviceInfo!=null,"actual resolved service identity");
            ComponentName c=ComponentName.unflattenFromString(svc.getId());
            ComponentName resolved=new ComponentName(svc.getResolveInfo().serviceInfo.packageName,svc.getResolveInfo().serviceInfo.name);
            need(c!=null&&c.equals(resolved)&&ids.add(c.flattenToString()),"exact unique actual accessibility component");
        }
        String configured=Settings.Secure.getString(context.getContentResolver(),Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES);
        String global=Settings.Secure.getString(context.getContentResolver(),Settings.Secure.ACCESSIBILITY_ENABLED);
        return new JSONObject().put("configured",configured==null?JSONObject.NULL:configured).put("global",global==null?JSONObject.NULL:global)
                .put("bound_components",new JSONArray(ids));
    }
    private int mode(JSONObject v)throws Exception{
        return managedServiceMode(nullable(v,"configured"),nullable(v,"global"),components(v),exactGuest,ownNonSuppressing);
    }
    private String[] secure()throws Exception{return secure("secure");}
    private String[] secure(String label)throws Exception{
        need(exactGuest&&ownNonSuppressing&&ui!=null&&ui.getServiceInfo()!=null,"owned non-suppressing automation and exact guest before service census");
        String[] values={sh(label+"-services","settings get secure enabled_accessibility_services"),sh(label+"-enabled","settings get secure accessibility_enabled")};
        JSONObject v=accessibilitySnapshot();
        v.put("label",label).put("services_seq",seq-1).put("enabled_seq",seq).put("same_guest",exactGuest)
                .put("automation_flag",UiAutomation.FLAG_DONT_SUPPRESS_ACCESSIBILITY_SERVICES).put("mode",mode(v));
        writeJson(String.format(Locale.ROOT,"accessibility-%04d.json",seq),v);
        need(values[0].equals(shellSetting(nullable(v,"configured")))&&values[1].equals(shellSetting(nullable(v,"global"))),"actual independent direct settings and shell match");
        need(mode(v)>=0,"no foreign, malformed, or unmatched accessibility services");
        secureProofs.put(values,v);return values;
    }
    private boolean inactive(String[] s)throws Exception{
        JSONObject v=secureProofs.get(s);return v!=null&&mode(v)==0;
    }
    private boolean active(String[] s)throws Exception{
        JSONObject v=secureProofs.get(s);return v!=null&&mode(v)==1;
    }

    private Map<String,String> prefsNow()throws Exception{return prefsNow(25);}
    private Map<String,String> prefsNow(int timeout)throws Exception{return prefs(shellRaw("actual-prefs","run-as "+PKG+" cat shared_prefs/pixel_gesture_preferences.xml",timeout,false));}
    // No repeated UI action, no changed preference gate, and no synthetic success.
    private Map<String,String> awaitNamedPersistence(Map<String,String> before,Map<String,String> expected)throws Exception{
        return awaitPersistence(new NamedPersistence(before,expected),5000L);
    }
    private Map<String,String> awaitPersistence(PersistenceObservation transition,long cap)throws Exception{
        need(cap==4000L||cap==5000L||cap==10000L,"exact bounded durable observation budget");long end=Math.min(absoluteDeadline(),SystemClock.elapsedRealtime()+cap);
        while(SystemClock.elapsedRealtime()<end){
            long remaining=end-SystemClock.elapsedRealtime();if(remaining<=0)break;
            Map<String,String> now=prefsNow((int)Math.max(1L,Math.min(5L,(remaining+999L)/1000L)));
            need(SystemClock.elapsedRealtime()<=end,"named persistence observation exceeded deadline");
            if(transition.observe(now))return now;
            SystemClock.sleep(Math.min(100L,Math.max(0L,end-SystemClock.elapsedRealtime())));
        }
        throw new IllegalStateException("exact persistent changes did not durably settle twice within bounded deadline");
    }
    private byte[] updates()throws Exception{
        String fs=sh("pref-files","run-as "+PKG+" ls shared_prefs");
        return Arrays.asList(fs.split("\\r?\\n")).contains("release_updates.xml")?shellRaw("actual-update-prefs","run-as "+PKG+" cat shared_prefs/release_updates.xml",25,false):new byte[0];
    }
    private boolean equal(String[] a,String[] b)throws Exception{return Arrays.equals(a,b)&&secureProofs.containsKey(a)&&secureProofs.containsKey(b)&&components(secureProofs.get(a)).equals(components(secureProofs.get(b)));}
    private static Map<String,String> change(String... pairs){Map<String,String> v=new TreeMap<>();for(int i=0;i<pairs.length;i+=2)v.put(pairs[i],pairs[i+1]);return v;}

    private static String clean(CharSequence s){
        if(s==null)return "";StringBuilder b=new StringBuilder();for(int i=0;i<s.length();){int c=Character.codePointAt(s,i);i+=Character.charCount(c);if(c==9||c==10||c==13||(c>=32&&c<=0xd7ff)||(c>=0xe000&&c<=0xfffd)||(c>=0x10000&&c<=0x10ffff))b.appendCodePoint(c);else b.append('\ufffd');}return b.toString();
    }
    static final class Node implements SafNode {
        final String pkg,text,desc,klass,res;final boolean enabled,visible,checkable,checked,clickable;final Rect r;
        Node(AccessibilityNodeInfo n,int w,int h){pkg=clean(n.getPackageName());text=clean(n.getText());desc=clean(n.getContentDescription());klass=clean(n.getClassName());res=clean(n.getViewIdResourceName());clickable=n.isClickable();enabled=n.isEnabled();visible=n.isVisibleToUser();checkable=n.isCheckable();checked=n.isChecked();r=new Rect();n.getBoundsInScreen(r);if(!r.intersect(0,0,w,h))r.setEmpty();}
        boolean usable(){return enabled&&visible&&r.width()>=4&&r.height()>=4;}
        String coords(){return r.centerX()+" "+r.centerY();}
        public String safPackage(){return pkg;} public String safId(){return res;} public String safText(){return text;} public String safClass(){return klass;} public boolean safUsable(){return usable();} public boolean safClickable(){return clickable;}
    }
    static final class Tree {final List<Node> nodes=new ArrayList<>();byte[] xml;String pkg;}
    private void node(XmlSerializer x,AccessibilityNodeInfo n,int depth,int w,int h,Tree t)throws Exception{
        need(depth<=96&&t.nodes.size()<4096,"bounded exact visible UI tree");Node q=new Node(n,w,h);t.nodes.add(q);
        x.startTag(null,"node");x.attribute(null,"text",q.text);x.attribute(null,"resource-id",clean(n.getViewIdResourceName()));x.attribute(null,"class",q.klass);x.attribute(null,"package",q.pkg);x.attribute(null,"content-desc",q.desc);
        x.attribute(null,"enabled",Boolean.toString(q.enabled));x.attribute(null,"visible",Boolean.toString(q.visible));x.attribute(null,"clickable",Boolean.toString(n.isClickable()));x.attribute(null,"checkable",Boolean.toString(n.isCheckable()));x.attribute(null,"checked",Boolean.toString(n.isChecked()));x.attribute(null,"focusable",Boolean.toString(n.isFocusable()));x.attribute(null,"focused",Boolean.toString(n.isFocused()));x.attribute(null,"scrollable",Boolean.toString(n.isScrollable()));x.attribute(null,"selected",Boolean.toString(n.isSelected()));x.attribute(null,"bounds","["+q.r.left+","+q.r.top+"]["+q.r.right+","+q.r.bottom+"]");
        for(int i=0;i<n.getChildCount();i++){AccessibilityNodeInfo c=n.getChild(i);if(c!=null)try{if(c.isVisibleToUser())node(x,c,depth+1,w,h,t);}finally{c.recycle();}}
        x.endTag(null,"node");
    }
    private Tree tree()throws Exception{
        withinBudget();need(++trees<=400&&absoluteDeadline()-SystemClock.elapsedRealtime()>1000,"bounded hierarchy census");ui.waitForIdle(1000L,Math.min(10000L,absoluteDeadline()-SystemClock.elapsedRealtime()));
        WindowManager wm=context.getSystemService(WindowManager.class);need(wm!=null,"display");DisplayMetrics m=new DisplayMetrics();wm.getDefaultDisplay().getRealMetrics(m);
        need(m.widthPixels>0&&m.widthPixels<=4096&&m.heightPixels>0&&m.heightPixels<=4096,"actual screen bounds");
        AccessibilityNodeInfo root=ui.getRootInActiveWindow();need(root!=null,"actual active UI root");Tree t=new Tree();t.pkg=clean(root.getPackageName());
        ByteArrayOutputStream b=new ByteArrayOutputStream();XmlSerializer x=Xml.newSerializer();x.setOutput(b,"UTF-8");x.startDocument("UTF-8",true);x.startTag(null,"hierarchy");
        try{node(x,root,0,m.widthPixels,m.heightPixels,t);}finally{root.recycle();}
        x.endTag(null,"hierarchy");x.endDocument();x.flush();t.xml=b.toByteArray();need(t.xml.length>0&&t.xml.length<=180000,"bounded actual UI XML");persist(String.format(Locale.ROOT,"ui-%03d.xml",trees),t.xml);return t;
    }
    private Node find(Tree t,String pkg,String text,String desc,String klass){
        if(!t.pkg.equals(pkg))return null;Node got=null;
        for(Node n:t.nodes)if(n.pkg.equals(pkg)&&n.usable()&&(text==null||n.text.equals(text))&&(desc==null||n.desc.equals(desc))&&(klass==null||n.klass.equals(klass))){need(got==null,"ambiguous exact owned selector");got=n;}
        return got;
    }
    private Node expect(String pkg,String text,String desc,String klass)throws Exception{
        long end=SystemClock.elapsedRealtime()+35000;
        while(SystemClock.elapsedRealtime()<end){Node n=find(tree(),pkg,text,desc,klass);if(n!=null)return n;SystemClock.sleep(Math.min(250L,Math.max(0L,end-SystemClock.elapsedRealtime())));}
        throw new IllegalStateException("native exact UI selector unavailable "+pkg+" "+text+" "+desc);
    }
    private String focusedPackage(String label)throws Exception{
        String raw=sh(label,"dumpsys window",25);Matcher f=Pattern.compile("(?m)^\\s*mCurrentFocus=(.*)$").matcher(raw);String line=null;
        while(f.find()){need(line==null,"ambiguous actual focused owner");line=f.group(1);}
        if(line==null||line.equals("null"))return "";need(!line.contains("Application Not Responding:"),"native SystemUI/app ANR owns window");
        Matcher p=Pattern.compile("Window\\{[^\\s}]+\\s+u([0-9]+)\\s+([A-Za-z0-9_.]+/[A-Za-z0-9_.$]+)(?:\\s|\\})").matcher(line);
        return p.find()&&p.group(1).equals(user)?p.group(2):"";
    }
    private void focused(String pkg)throws Exception{
        long end=SystemClock.elapsedRealtime()+15000;
        while(SystemClock.elapsedRealtime()<end){String f=focusedPackage("actual-focus");if(f.startsWith(pkg+"/"))return;SystemClock.sleep(250);}
        throw new IllegalStateException("actual focused "+pkg);
    }
    private void tap(String pkg,Node n)throws Exception{need(n!=null&&n.pkg.equals(pkg)&&n.usable(),"exact real owned target");focused(pkg);sh("tap","input tap "+n.coords());}
    private void clickText(String pkg,String v)throws Exception{tap(pkg,expect(pkg,v,null,null));}
    private void clickDesc(String pkg,String v)throws Exception{tap(pkg,expect(pkg,null,v,null));}
    private void back(String pkg)throws Exception{focused(pkg);sh("back","input keyevent BACK");}
    private void scroll(Tree t,boolean down)throws Exception{
        Node s=find(t,PKG,null,null,"android.widget.ScrollView");need(s!=null&&s.r.height()>=40,"owned app scroll view");
        int x=s.r.centerX(),a=s.r.top+s.r.height()*4/5,b=s.r.top+s.r.height()/4;
        focused(PKG);sh("scroll","input swipe "+x+" "+(down?a:b)+" "+x+" "+(down?b:a)+" 350");
    }
    private void top()throws Exception{
        for(int i=0;i<18;i++){focused(PKG);Tree t=tree();if(find(t,PKG,TITLE,null,null)!=null)return;scroll(t,false);}
        throw new IllegalStateException("actual settings top");
    }
    private Node scrollTo(String text,String desc)throws Exception{
        focused(PKG);Tree t=tree();Node n=find(t,PKG,text,desc,null);if(n!=null)return n;top();
        for(int i=0;i<26;i++){focused(PKG);t=tree();n=find(t,PKG,text,desc,null);if(n!=null)return n;scroll(t,true);}
        throw new IllegalStateException("actual scrolled setting unavailable");
    }
    private void open()throws Exception{need(sh("launch","am start -W -n "+MAIN,35).contains("Status: ok"),"actual launch");focused(PKG);top();expect(PKG,TITLE,null,null);}
    private void snap(String n,String pkg)throws Exception{
        sameGuest(n);focused(pkg);Tree t=tree();need(t.pkg.equals(pkg),"actual snapshot owner");persist(n+".xml",t.xml);
        Bitmap b=ui.takeScreenshot();need(b!=null&&b.getWidth()>=100&&b.getHeight()>=100&&(long)b.getWidth()*b.getHeight()<=20_000_000,"actual screenshot");
        try(OutputStream o=new FileOutputStream(fresh(n+".png"))){need(b.compress(Bitmap.CompressFormat.PNG,100,o),"PNG capture");}finally{b.recycle();}
        focused(pkg);
    }
    private Map<String,Boolean> windowState(String label,int count)throws Exception{return windowState(label,count,uid);}
    private Map<String,Boolean> windowState(String label,int count,int ownerUid)throws Exception{
        need(ownerUid>=10000,"exact app owner UID for actual WMS");String raw=sh(label,"dumpsys window windows");Map<String,Boolean> r=overlays(raw,ownerUid);need(visible(r,count),"actual visible owned WMS state");persist(label+".txt",raw.getBytes(StandardCharsets.UTF_8));return r;
    }
    private void state(String text,int count)throws Exception{
        expect(PKG,text,null,null);long end=SystemClock.elapsedRealtime()+20000;
        while(SystemClock.elapsedRealtime()<end){Map<String,Boolean> r=overlays(sh("wms-poll","dumpsys window windows"),uid);if(visible(r,count))return;SystemClock.sleep(250);}
        throw new IllegalStateException("actual expected owned WMS count");
    }
    private void step(String n)throws Exception{
        exactInstalled(n+"-sha");sameGuest(n);int phase=Integer.parseInt(n.substring(0,2));int count=phase>=8?(phase%2==0?2:0):-1;
        Map<String,Boolean> before=count>=0?windowState(n+"-windows-before",count):null;snap(n,PKG);
        if(count>=0)need(before.equals(windowState(n+"-windows-after",count)),"same actual overlay identities across capture");
        byte[] pref=shellRaw(n+"-prefs","run-as "+PKG+" cat shared_prefs/pixel_gesture_preferences.xml",25,false),update=updates();
        persist(n+"-prefs.xml",pref);
        if(update.length>0)persist(n+"-updates.xml",update);
        phases.add(n);writeJson(n+"-receipt.json",new JSONObject().put("phase",n).put("actual_prefs",new JSONObject(prefs(pref))).put("secure",new JSONArray(Arrays.asList(secure(n+"-secure")))).put("update_sha256",sha(update)).put("update_bytes",update.length).put("prefs_sha256",sha(pref)).put("uid",uid).put("boot",boot).put("system_server",system).put("wms_count",count).put("xml",n+".xml").put("png",n+".png"));
    }


    private String beginSaf(boolean export,Node trigger)throws Exception{
        need(pendingSaf==null,"no prior pending owned SAF journey");
        String docs=resolvedSaf(sh(export?"saf-create-resolve":"saf-open-resolve",export?SAF_CREATE:SAF_OPEN));
        need(systemSaf(docs,sh("saf-system-package","pm list packages -s "+docs)),"actual allowed preinstalled system SAF owner");
        // Record only a picker resolved for this exact owned app action. It is
        // the sole external owner cleanup may dismiss if the app remains there.
        pendingSaf=docs;tap(PKG,trigger);focused(docs);return docs;
    }
    private void ensureSafDownloads(String docs)throws Exception{
        focused(docs);Tree t=tree();
        if(safDownloads(docs,t.pkg,t.nodes))return;
        clickDesc(docs,"Show roots");clickText(docs,"Downloads");
        long end=SystemClock.elapsedRealtime()+35000;
        while(SystemClock.elapsedRealtime()<end){
            t=tree();if(safDownloads(docs,t.pkg,t.nodes)){focused(docs);return;}
            SystemClock.sleep(250);
        }
        throw new IllegalStateException("actual SAF Downloads folder not verified");
    }
    private void saveExactSaf(String docs)throws Exception{
        long end=SystemClock.elapsedRealtime()+35000;
        while(SystemClock.elapsedRealtime()<end){
            Tree t=tree();Node title=safTarget(docs,t.pkg,t.nodes,SafTarget.EXPORT_TITLE,EXPORT);
            Node save=safTarget(docs,t.pkg,t.nodes,SafTarget.SAVE,EXPORT);
            if(safDownloads(docs,t.pkg,t.nodes)&&title!=null&&save!=null){
                need(exactSafOwner(docs,t.pkg,focusedPackage("saf-save-focus")),"actual exact focused SAF save owner");
                tap(docs,save);return;
            }
            SystemClock.sleep(250);
        }
        throw new IllegalStateException("actual exact SAF title, Downloads and Save unavailable");
    }
    private void endSaf()throws Exception{focused(PKG);pendingSaf=null;}
    private void dismissPendingOwnedSaf()throws Exception{
        if(pendingSaf==null)return;final String pkg=pendingSaf;
        for(int i=0;i<3;i++){
            String f=focusedPackage("cleanup-saf-focus");
            if(f.startsWith(PKG+"/")){pendingSaf=null;return;}
            Tree t=tree();need(exactSafOwner(pkg,t.pkg,f),"cleanup refuses unknown or changed SAF owner");
            back(pkg);SystemClock.sleep(250);
        }
        endSaf();
    }

    private byte[] exportPreset()throws Exception{
        String docs=beginSaf(true,scrollTo("Export preset",null));ensureSafDownloads(docs);saveExactSaf(docs);endSaf();expect(PKG,"Export preset",null,null);
        long end=SystemClock.elapsedRealtime()+30000;while(SystemClock.elapsedRealtime()<end){
            List<String> names=Arrays.asList(sh("download-list","ls -1 "+DOWNLOAD).split("\\r?\\n"));int c=(names.contains(EXPORT)?1:0)+(names.contains(EXPORT+".txt")?1:0);need(c<=1,"exact one exported document");
            if(c==1){exportName=names.contains(EXPORT)?EXPORT:EXPORT+".txt";byte[] b=shellRaw("export-bytes","cat "+DOWNLOAD+exportName,25,false);int lines=0;for(byte v:b)if(v=='\n')lines++;
                if(b.length>0&&b[b.length-1]=='\n'&&lines==113){persist("exported.pgpreset",b);exportBytes=b;exportSha=sha(b);return b;}}
            SystemClock.sleep(250);
        }throw new IllegalStateException("actual SAF export not complete");
    }
    private void selectImport(String name)throws Exception{need(name.equals(EXPORT)||name.equals(EXPORT+".txt")||name.equals(BAD),"exact owned SAF document");String docs=beginSaf(false,scrollTo("Import preset",null));ensureSafDownloads(docs);clickText(docs,name);endSaf();}
    private void changeProfile(String field,String cur,String next)throws Exception{tap(PKG,scrollTo(null,field+": "+cur));clickText(PKG,next);}
    private void awaitOwnTransition(int target)throws Exception{
        // Binding/unbinding is asynchronous. Only our exact service (or empty)
        // may appear while waiting; never tolerate an unknown or foreign entry.
        long end=SystemClock.elapsedRealtime()+5000;
        do {
            withinBudget();JSONObject v=accessibilitySnapshot();
            need(pendingOwnTransition(nullable(v,"configured"),nullable(v,"global"),components(v),exactGuest,ownNonSuppressing),"no foreign service during actual own UI transition");
            if(mode(v)==target)return;
            SystemClock.sleep(100);
        }while(SystemClock.elapsedRealtime()<end);
        throw new IllegalStateException("actual own accessibility connection/disconnection did not settle");
    }
    private void enableService()throws Exception{
        need(inactive(secure("toggle-enable-before")),"no accessibility service before owned enable UI");
        clickText(PKG,"Open accessibility settings");clickText(SETTINGS,TITLE);clickText(SETTINGS,"Use "+TITLE);clickText(SETTINGS,"Allow");open();
        awaitOwnTransition(1);
        String[] s=secure("toggle-enable-after");need(active(s),"actual exact enabled accessibility service");
    }
    private void disableService()throws Exception{
        need(active(secure("toggle-disable-before")),"only exact owned accessibility service before disable UI");
        clickText(PKG,"Manage accessibility service");clickText(SETTINGS,TITLE);clickText(SETTINGS,"Use "+TITLE);clickText(SETTINGS,"Stop");open();
        awaitOwnTransition(0);need(inactive(secure("toggle-disable-after")),"actual disabled accessibility service");
    }

    private void nativeLifecycle()throws Exception{
        open();Map<String,String> baseline=prefsNow();byte[] up=updates();String[] sec=secure("lifecycle-baseline");need(inactive(sec),"initial secure disabled");
        writeJson("secure-before.json",new JSONObject().put("values",new JSONArray(Arrays.asList(sec))));
        need("18".equals(baseline.get("edge_width"))&&"true".equals(baseline.get("master_enabled"))&&"standard".equals(baseline.get("touch_sensitivity"))&&"system".equals(baseline.get("tap_timing"))&&"en".equals(baseline.get("language"))&&"back".equals(baseline.get("left_in"))&&"back".equals(baseline.get("right_in")),"fresh exact prefs");
        Set<String> enabled=new HashSet<>();for(String g:GESTURES)if("true".equals(baseline.get(g+"_enabled")))enabled.add(g);
        need(enabled.equals(new HashSet<>(Arrays.asList("left_in","right_in"))),"only two default bindings");
        state("Service off. Enable Pixel Gesture in Android settings.",0);step("01-fresh-off");
        changeProfile("Swipe distance","Standard","Shorter");
        Map<String,String> shorter=awaitNamedPersistence(baseline,change("touch_sensitivity","shorter"));
        changeProfile("Multi-tap timing","System timing","More time between taps (+150 ms)");
        Map<String,String> configured=awaitNamedPersistence(shorter,change("tap_timing","relaxed"));
        checkProfile(baseline,configured,change("touch_sensitivity","shorter","tap_timing","relaxed"));step("02-profile");
        byte[] exported=exportPreset();validateExport(exported,configured);need(prefsNow().equals(configured)&&Arrays.equals(updates(),up)&&equal(secure("lifecycle-export-protected"),sec),"export preserves all local state");step("03-export");
        changeProfile("Swipe distance","Shorter","Longer");
        Map<String,String> longer=awaitNamedPersistence(configured,change("touch_sensitivity","longer"));
        changeProfile("Multi-tap timing","More time between taps (+150 ms)","System timing");
        Map<String,String> altered=awaitNamedPersistence(longer,change("tap_timing","system"));
        checkProfile(configured,altered,change("touch_sensitivity","longer","tap_timing","system"));
        selectImport(exportName);expect(PKG,"Replace gesture settings?",null,null);Tree review=tree();int found=0;
        for(Node n:review.nodes)if(n.pkg.equals(PKG)&&n.text.contains("This preset has 36 bindings, with 2 active")&&n.text.contains("Active shortcuts in this preset:")&&n.text.contains("Left edge inward swipe: Back")&&n.text.contains("Right edge inward swipe: Back"))found++;
        need(found==1,"actual explicit exact review");step("04-import-preview");clickText(PKG,"Cancel");need(prefsNow().equals(altered),"canceled review no changes");step("05-import-cancel");
        selectImport(exportName);clickText(PKG,"Replace bindings and tuning");
        need(awaitPersistence(new ExactPersistence(altered,configured),10000L).equals(configured)&&equal(secure("lifecycle-import-protected"),sec)&&Arrays.equals(updates(),up),"applied exact settings protected state");step("06-import-apply");
        ByteArrayOutputStream bytes=new ByteArrayOutputStream();bytes.write(exported);bytes.write("master_enabled=false\n".getBytes(StandardCharsets.UTF_8));byte[] bad=bytes.toByteArray();need(!Arrays.asList(sh("malformed-dir","ls -1 "+DOWNLOAD).split("\\r?\\n")).contains(BAD),"fresh malformed owned path");
        String encoded=Base64.encodeToString(bad,Base64.NO_WRAP);need(encoded.matches("[A-Za-z0-9+/=]{1,24000}"),"bounded fixed encoded fixture");
        sh("write-malformed","printf %s '"+encoded+"' | base64 -d > "+DOWNLOAD+BAD);
        need(Arrays.equals(shellRaw("malformed-readback","cat "+DOWNLOAD+BAD,25,false),bad),"exact owned malformed bytes");badSha=sha(bad);persist("malformed.pgpreset",bad);
        selectImport(BAD);expect(PKG,"Import preset",null,null);long until=SystemClock.elapsedRealtime()+27000;
        while(SystemClock.elapsedRealtime()<until){Tree t=tree();need(find(t,PKG,"Replace gesture settings?",null,null)==null&&prefsNow().equals(configured),"malformed unexpectedly accepted");SystemClock.sleep(Math.min(250L,Math.max(0L,until-SystemClock.elapsedRealtime())));}
        need(Arrays.equals(updates(),up)&&equal(secure("lifecycle-malformed-protected"),sec),"malformed protected retained");
        selectImport(exportName);expect(PKG,"Replace gesture settings?",null,null);clickText(PKG,"Cancel");need(prefsNow().equals(configured),"good retry and cancel preserved");step("07-malformed-rejects-and-recovery");
        open();enableService();state("Service connected",2);step("08-connected-two-overlays");
        clickText(PKG,"Enable all configured gestures");state("Service connected. Gestures paused.",0);
        Map<String,String> paused=awaitNamedPersistence(configured,change("master_enabled","false"));checkProfile(configured,paused,change("master_enabled","false"));step("09-paused-no-overlay");
        clickText(PKG,"Enable all configured gestures");state("Service connected",2);need(awaitNamedPersistence(paused,change("master_enabled","true")).equals(configured),"resume exact prefs");step("10-resumed-two-overlays");
        disableService();state("Service off. Enable Pixel Gesture in Android settings.",0);step("11-disconnected-no-overlay");
        enableService();state("Service connected",2);step("12-reconnected-two-overlays");
        disableService();state("Service off. Enable Pixel Gesture in Android settings.",0);need(prefsNow().equals(configured)&&inactive(secure())&&Arrays.equals(updates(),up),"final protected state");
        writeJson("secure-final.json",new JSONObject().put("values",new JSONArray(Arrays.asList(secure("lifecycle-restored")))));step("13-restored-off");
    }

    private void checkPicker(String n,boolean ok)throws Exception{
        need(ok,"historical picker "+n);String label=String.format(Locale.ROOT,"picker-%02d",picker.size()+1);
        exactInstalled(label+"-identity");sameGuest(label);Tree t=tree();need(t.pkg.equals(PKG),"actual picker owned UI");persist(label+".xml",t.xml);picker.add(n);
        byte[] pref=shellRaw(label+"-prefs","run-as "+PKG+" cat shared_prefs/pixel_gesture_preferences.xml",25,false);persist(label+"-prefs.xml",pref);
        writeJson(label+"-receipt.json",new JSONObject().put("case",n).put("actual_prefs",new JSONObject(prefs(pref))).put("prefs_sha256",sha(pref)).put("uid",uid).put("boot",boot).put("system_server",system));
    }
    private void pickerExercise()throws Exception{
        open();Map<String,String> initial=prefsNow();String old=initial.get("left_in_app_package");need("back".equals(initial.get("left_in"))&&(old==null||old.isEmpty()||old.equals(PKG)),"fresh picker target");
        snap("picker-home",PKG);checkPicker("start keeps existing binding","back".equals(prefsNow().get("left_in")));
        tap(PKG,scrollTo(null,"Left edge inward swipe: Back"));expect(PKG,"Open app",null,null);back(PKG);
        checkPicker("cancel does not modify action","back".equals(prefsNow().get("left_in")));
        tap(PKG,expect(PKG,null,"Left edge inward swipe: Back",null));clickText(PKG,"Open app");Node edit=expect(PKG,null,null,"android.widget.EditText");
        checkPicker("first Open app choice does not replace Back before choosing a target","back".equals(prefsNow().get("left_in")));
        tap(PKG,edit);sh("unmatched-search","input text thisisnotapackage999");expect(PKG,"No matching apps",null,null);snap("picker-empty-search",PKG);checkPicker("unmatched query shows recoverable empty state",true);
        if(find(tree(),PKG,"Cancel",null,null)==null)back(PKG);clickText(PKG,"Cancel");Map<String,String> now=prefsNow();
        checkPicker("cancelled first app choice preserves the previously working Back gesture","back".equals(now.get("left_in"))&&Objects.equals(old,now.get("left_in_app_package")));
        tap(PKG,scrollTo(null,"Left edge inward swipe: Back"));clickText(PKG,"Open app");edit=expect(PKG,null,null,"android.widget.EditText");tap(PKG,edit);sh("exact-app-search","input text "+PKG);
        tap(PKG,expect(PKG,TITLE,null,"android.widget.CheckedTextView"));expect(PKG,null,"Left edge inward swipe: Open app",null);
        Map<String,String> assigned=new TreeMap<>(initial);assigned.put("left_in","open_app");assigned.put("left_in_app_package",PKG);
        now=awaitPersistence(new ExactPersistence(initial,assigned),5000L);
        checkPicker("filtered row commits both action and exact target","open_app".equals(now.get("left_in"))&&PKG.equals(now.get("left_in_app_package")));
        tap(PKG,scrollTo(null,"Left edge inward swipe: Open app"));tap(PKG,expect(PKG,"Back",null,"android.widget.CheckedTextView"));expect(PKG,null,"Left edge inward swipe: Back",null);
        Map<String,String> restored=awaitPersistence(new NamedPersistence(assigned,change("left_in","back")),4000L);
        checkPicker("re-selecting Back restores saved action","back".equals(restored.get("left_in")));
        checkPicker("other gesture bindings preserved",Objects.equals(prefsNow().get("right_in"),initial.get("right_in")));snap("picker-final",PKG);
    }

    static final String PRACTICE_PAD="Local gesture practice area. Begin near the highlighted line and move or tap inside the area.";
    static final String AUTO_CHECK="Check automatically when opening or returning to the app";
    static final String UPDATE_INITIAL="Installed 0.7.1\nNot checked yet";
    static final String UPDATE_CHECKED="Installed 0.7.1\nLast successful check: ";

    private Map<String,String> updateValues(byte[] raw)throws Exception {
        return raw.length==0?new TreeMap<>():prefs(raw);
    }
    private void extraStep(String n,int count,Map<String,String> expected)throws Exception{
        exactInstalled(n+"-sha");sameGuest(n);
        Map<String,Boolean> before=windowState(n+"-windows-before",count);
        snap(n,PKG);need(before.equals(windowState(n+"-windows-after",count)),"same exact extra overlay identities");
        byte[] b=shellRaw(n+"-prefs","run-as "+PKG+" cat shared_prefs/pixel_gesture_preferences.xml",25,false);
        Map<String,String> actual=prefs(b);need(actual.equals(expected),"extra preserves exact configured gestures");
        byte[] u=updates();String[] sec=secure(n+"-secure");
        need(count==2?active(sec):inactive(sec),"extra exact service state");
        persist(n+"-prefs.xml",b);if(u.length>0)persist(n+"-updates.xml",u);
        extra.add(n);
        writeJson(n+"-receipt.json",new JSONObject().put("phase",n).put("actual_prefs",new JSONObject(actual))
                .put("secure",new JSONArray(Arrays.asList(sec))).put("prefs_sha256",sha(b)).put("update_sha256",sha(u))
                .put("update_bytes",u.length).put("uid",uid).put("boot",boot).put("system_server",system)
                .put("wms_count",count).put("xml",n+".xml").put("png",n+".png"));
    }
    private void practiceSwipe(String n,int direction,String expectedText,Map<String,String> before,byte[] update)throws Exception{
        Tree t=tree();Node pad=find(t,PKG,null,PRACTICE_PAD,null);
        WindowManager wm=context.getSystemService(WindowManager.class);DisplayMetrics d=new DisplayMetrics();
        wm.getDefaultDisplay().getRealMetrics(d);Rect r=pad==null?new Rect():pad.r;
        need(pad!=null&&r.height()>=Math.round(180*d.density)-1&&r.left>=Math.round(40*d.density)
                &&r.right<=d.widthPixels-Math.round(40*d.density)&&r.top>=Math.round(40*d.density)
                &&r.bottom<=d.heightPixels-Math.round(40*d.density),"fully visible app-owned inset practice pad");
        int x1=r.centerX(),x2=x1,y1=r.centerY(),y2=y1;
        if(direction==0){x1=r.left+r.width()/6;x2=r.right-r.width()/6;}
        else if(direction==1){x1=r.right-r.width()/6;x2=r.left+r.width()/6;}
        else {y1=r.bottom-r.height()/6;y2=r.top+r.height()/6;}
        need(Math.hypot(x2-x1,y2-y1)>=Math.round(56*d.density)+2&&r.contains(x1,y1)&&r.contains(x2,y2),"owned physical swipe exceeds actual standard threshold");
        String command="input swipe "+x1+" "+y1+" "+x2+" "+y2+" 300";
        persist(n+"-input-before.xml",t.xml);focused(PKG);
        writeJson(n+"-input.json",new JSONObject().put("direction",direction).put("pad",new JSONArray(Arrays.asList(r.left,r.top,r.right,r.bottom)))
                .put("track",new JSONArray(Arrays.asList(x1,y1,x2,y2))).put("display",new JSONArray(Arrays.asList(d.widthPixels,d.heightPixels,d.densityDpi)))
                .put("command",command).put("expected",expectedText).put("duration",300));
        sh(n+"-swipe",command);
        expect(PKG,expectedText,null,null);expect(PKG,null,PRACTICE_PAD,null);
        need(Arrays.equals(updates(),update),"practice does not mutate update state");
        extraStep(n,2,before);
    }
    private void practiceExercise()throws Exception{
        open();enableService();state("Service connected",2);
        Map<String,String> before=prefsNow();byte[] update=updates();
        need("back".equals(before.get("left_in"))&&"back".equals(before.get("right_in"))
                &&"standard".equals(before.get("touch_sensitivity"))&&"system".equals(before.get("tap_timing")),
                "exact fresh-picker standard two Back fixtures");
        tap(PKG,scrollTo("Gesture practice",null));expect(PKG,"Zone: Left edge",null,null);
        expect(PKG,"Configured shortcuts: 1",null,null);
        practiceSwipe("practice-left",0,"Recognized: Left edge inward swipe\nAction: Back (preview only)",before,update);
        clickText(PKG,"Zone: Left edge");clickText(PKG,"Right edge");
        expect(PKG,"Zone: Right edge",null,null);
        practiceSwipe("practice-right",1,"Recognized: Right edge inward swipe\nAction: Back (preview only)",before,update);
        clickText(PKG,"Zone: Right edge");clickText(PKG,"Bottom edge");
        expect(PKG,"No active shortcuts in this zone. Choose another zone or configure a gesture first.",null,null);
        practiceSwipe("practice-disabled",2,"Try an enabled gesture",before,update);
        clickText(PKG,"Close");top();state("Service connected",2);need(Arrays.equals(updates(),update),"practice close preserves updater");
        extraStep("practice-closed",2,before);
        disableService();state("Service off. Enable Pixel Gesture in Android settings.",0);
        need(prefsNow().equals(before)&&Arrays.equals(updates(),update),"practice never edits settings");
    }
    private Node checkedStatus()throws Exception{
        long deadline=SystemClock.elapsedRealtime()+15000;
        while(SystemClock.elapsedRealtime()<deadline){
            Tree t=tree();Node found=null;
            for(Node n:t.nodes)if(n.pkg.equals(PKG)&&n.usable()&&n.text.startsWith(UPDATE_CHECKED)){
                need(found==null,"one actual updater state");found=n;
            }
            if(found!=null&&t.pkg.equals(PKG))return found;
        }throw new IllegalStateException("actual successful update status not visible");
    }
    private boolean currentCheck(Map<String,String> m,long start){
        if(!"true".equals(m.get("auto_check"))||m.containsKey("discovered_version")||m.containsKey("discovered_code")
                ||m.containsKey("discovered_size")||m.containsKey("discovered_digest"))return false;
        try{long a=Long.parseLong(m.get("last_auto_attempt")),checked=Long.parseLong(m.get("last_checked"));
            return a>=start&&checked>=a&&checked<=System.currentTimeMillis();
        }catch(RuntimeException invalid){return false;}
    }
    private void updatesExercise()throws Exception{
        Map<String,String> before=prefsNow();need(inactive(secure()),"exact inactive service before update test");
        Node auto=scrollTo(AUTO_CHECK,null);expect(PKG,UPDATE_INITIAL,null,null);
        Map<String,String> initial=updateValues(updates());need(!"true".equals(initial.get("auto_check"))
                &&!initial.containsKey("last_checked")&&!initial.containsKey("last_auto_attempt"),"actual opt-in defaults off");
        extraStep("update-initial",0,before);
        long start=System.currentTimeMillis();tap(PKG,scrollTo(AUTO_CHECK,null));
        long deadline=SystemClock.elapsedRealtime()+35000;Map<String,String> success=null;
        while(SystemClock.elapsedRealtime()<deadline){
            Map<String,String> v=updateValues(updates());if(currentCheck(v,start)){success=v;break;}SystemClock.sleep(750);
        }
        need(success!=null,"actual opt-in public HTTPS check success on published prior version");
        writeJson("update-check-window.json",new JSONObject().put("startMs",start).put("completedMs",System.currentTimeMillis())
                .put("attemptMs",Long.parseLong(success.get("last_auto_attempt"))).put("successMs",Long.parseLong(success.get("last_checked"))));
        checkedStatus();extraStep("update-auto-success",0,before);
        String launcher=component(sh("update-home-resolve","cmd package resolve-activity --brief -a android.intent.action.MAIN -c android.intent.category.HOME"),null).split("/")[0];
        need(launcher.equals("com.android.launcher3")||launcher.equals("com.google.android.apps.nexuslauncher"),"actual stock launcher");
        sh("update-background","input keyevent KEYCODE_HOME");waitLauncher(launcher,30);
        need(focusedPackage("update-background-confirmed").startsWith(launcher+"/"),"actual foreground leaves app");
        open();scrollTo(AUTO_CHECK,null);checkedStatus();
        need(success.equals(updateValues(updates())),"same last attempt/success after actual foreground return");
        extraStep("update-resume-cooldown",0,before);
        tap(PKG,scrollTo(AUTO_CHECK,null));Map<String,String> optedOut=new TreeMap<>(success);optedOut.put("auto_check","false");
        long end=SystemClock.elapsedRealtime()+5000;
        while(SystemClock.elapsedRealtime()<end&&!optedOut.equals(updateValues(updates())))SystemClock.sleep(100);
        need(optedOut.equals(updateValues(updates())),"actual opted-out preference only changed");
        checkedStatus();extraStep("update-disabled",0,before);
        open();state("Service off. Enable Pixel Gesture in Android settings.",0);
    }

    // Actual original 0.7.0 Next key and exact separately signed, never debug, 0.7.1 candidate.
    static final String SIGNED_OLD="/data/local/tmp/pixelgesture-v8-signed-old.apk", SIGNED_NEW="/data/local/tmp/pixelgesture-v9-signed-new.apk";
    static final String SIGNED_CERT="06007ac55fb89efba0c825b4a41f34131078cb17ca28748ef070216809e56ae2";
    static final String SIGNED_OLD_SHA="9829eeb6a61b70ced3a817b9923c39f67dc6838338f1d4cffaf52da39b204676";
    static final long SIGNED_OLD_LEN=111631L;
    static final String SIGNED_NEW_SHA="6acc7362da41c40af8027c8b01801a966de3a6d5caf13da83665c3df5ab9d736";
    static final long SIGNED_NEW_LEN=144200L;
    boolean signedOwned=false,signedObserved=false,signedUpgradePassed=false;int signedUid;
    final List<String> signedScreens=new ArrayList<>();

    private long signedVersion()throws Exception {
        return context.getPackageManager().getPackageInfo(PKG,PackageManager.GET_SIGNING_CERTIFICATES).getLongVersionCode();
    }
    private void signedExact(String n,int version)throws Exception {
        need(signedOwned&&(version==8||version==9)&&signedUid>=10000,"exact owned signed fixture");
        sameGuest(n);
        String path=sh(n+"-path","pm path "+PKG);
        need(path.matches("package:/data/app/[A-Za-z0-9_/.=~-]+/base\\.apk"),"single actual signed installed APK path");
        String digest=version==8?SIGNED_OLD_SHA:SIGNED_NEW_SHA;
        long length=version==8?SIGNED_OLD_LEN:SIGNED_NEW_LEN;
        checkFile(n,path.substring(8),digest,length);
        PackageInfo p=context.getPackageManager().getPackageInfo(PKG,PackageManager.GET_SIGNING_CERTIFICATES);
        String name=version==8?"0.7.0":"0.7.1";
        need(p.packageName.equals(PKG)&&p.getLongVersionCode()==version&&p.versionName.equals(name)
                &&(p.applicationInfo.flags&ApplicationInfo.FLAG_DEBUGGABLE)==0&&p.applicationInfo.uid==signedUid
                &&p.signingInfo!=null&&!p.signingInfo.hasMultipleSigners()&&p.signingInfo.getApkContentsSigners().length==1
                &&sha(p.signingInfo.getApkContentsSigners()[0].toByteArray()).equals(SIGNED_CERT),
                "actual original Next nondebug installed signer/version/UID");
        need(ownUid(sh(n+"-uid","cmd package list packages -U "+PKG))==signedUid,"same installed UID");
        writeJson(n+"-facts.json",new JSONObject().put("package",PKG).put("uid",signedUid).put("apk_sha256",digest)
                .put("apk_bytes",length).put("version_code",version).put("version_name",name).put("cert_sha256",SIGNED_CERT)
                .put("debuggable",false).put("boot",boot).put("serial",serial).put("system_server",system));
    }
    private void requireSwitch(String name,boolean value)throws Exception{
        Node n=scrollTo(name,null);
        need(n.checkable&&n.checked==value,"actual exact visible signed switch "+name);
    }
    private void signedSnap(String n,int version,String text,String desc,Boolean checked)throws Exception{
        need(signedVersion()==version,"actual exact signed version during UI readback");
        Node target=scrollTo(text,desc);
        if(checked!=null)need(target.checkable&&target.checked==checked,"actual signed retained switch");
        need(inactive(secure(n+"-secure-before")),"actual original signed service inactive before capture");
        Map<String,Boolean> exclusive=windowState(n+"-windows-before",0,signedUid);snap(n,PKG);
        need(exclusive.equals(windowState(n+"-windows-after",0,signedUid))&&inactive(secure(n+"-secure-after")),"actual no service enabled across signed capture");
        Tree after=tree();Node same=find(after,PKG,text,desc,null);
        need(same!=null&&(checked==null||(same.checkable&&same.checked==checked)),"actual retained selector after screenshot");
        signedScreens.add(n);
    }
    private void signedSentinels(String prefix,int version)throws Exception{
        signedSnap(prefix+"-master",version,"Enable all configured gestures",null,false);
        signedSnap(prefix+"-left",version,null,"Left edge inward swipe: Home",null);
        signedSnap(prefix+"-right",version,null,"Right edge inward swipe: Recent apps",null);
        signedSnap(prefix+"-haptic",version,"Light haptic feedback after an action",null,false);
        signedSnap(prefix+"-version",version,"Pixel Gesture "+(version==8?"0.7.0":"0.7.1")+" · Android 11+",null,null);
    }
    private void signedExercise()throws Exception {
        need(!owned&&inactive(secure()),"debug retired before original signed install");
        stoppedPackage("signed-old-before");
        checkFile("signed-old-stage",SIGNED_OLD,SIGNED_OLD_SHA,SIGNED_OLD_LEN);
        checkFile("signed-new-stage",SIGNED_NEW,SIGNED_NEW_SHA,SIGNED_NEW_LEN);
        need(sh("signed-old-install","pm install "+SIGNED_OLD,120).equals("Success"),"actual signed current predecessor install");
        signedOwned=true;
        signedUid=ownUid(sh("signed-old-uid-initial","cmd package list packages -U "+PKG));
        signedExact("signed-old-identity",8);
        open();expect(PKG,"Disabled · Enable Pixel Gesture in system settings",null,null);
        requireSwitch("Enable all configured gestures",true);
        tap(PKG,scrollTo("Enable all configured gestures",null));requireSwitch("Enable all configured gestures",false);
        tap(PKG,scrollTo(null,"Left edge inward swipe: Back"));clickText(PKG,"Home");
        expect(PKG,null,"Left edge inward swipe: Home",null);
        tap(PKG,scrollTo(null,"Right edge inward swipe: Back"));clickText(PKG,"Recent apps");
        expect(PKG,null,"Right edge inward swipe: Recent apps",null);
        requireSwitch("Light haptic feedback after an action",true);
        tap(PKG,scrollTo("Light haptic feedback after an action",null));requireSwitch("Light haptic feedback after an action",false);
        signedSentinels("signed-old",8);
        signedExact("signed-before-upgrade",8);
        need(inactive(secure()),"no permission changes before original signed overlay");
        need(sh("signed-new-upgrade","pm install -r "+SIGNED_NEW,120).equals("Success"),"actual original same-key covering upgrade");
        signedExact("signed-new-identity",9); // Same actual package UID and original Next certificate.
        open();expect(PKG,"Service off. Enable Pixel Gesture in Android settings.",null,null);
        signedSentinels("signed-new",9);signedExact("signed-after-upgrade",9);
        signedObserved=true;
    }
    private void signedCleanup()throws Exception{
        if(!signedOwned)return;
        int v=(int)signedVersion();signedExact("signed-cleanup-identity",v);
        need(inactive(secure()),"actual signed fixture inactive before scoped uninstall");
        need(sh("signed-owned-uninstall","pm uninstall "+PKG,120).equals("Success"),"actual owned signed package retired");
        signedOwned=false;stoppedPackage("signed-cleanup-final");
        signedUpgradePassed=signedObserved&&v==9;
        writeJson("signed-cleanup.json",new JSONObject().put("actual_owned_signed_package_absent",true)
                .put("actual_same_original_signer_upgrade",signedUpgradePassed).put("same_guest",true));
    }

    private String component(String raw,String pkg){
        Matcher m=Pattern.compile("(?m)^\\s*([A-Za-z0-9_.]+/[A-Za-z0-9_.$]+)\\s*$").matcher(raw);need(m.find(),"resolved exact component");String c=m.group(1);need(!m.find()&&(pkg==null||c.startsWith(pkg+"/")),"unique exact resolved activity");return c;
    }
    private static String canon(String s){int i=s.indexOf('/');return s.substring(0,i+1)+(s.charAt(i+1)=='.'?s.substring(0,i):"")+s.substring(i+1);}
    private String record(String raw,String prefix,String selected){
        Matcher m=Pattern.compile("(?m)^\\s*"+prefix+"ActivityRecord\\{([^\\s}]+)\\s+u([0-9]+)\\s+([A-Za-z0-9_.]+/[A-Za-z0-9_.$]+)\\s+t([0-9]+)(?:\\s|\\})").matcher(raw);
        String result=null;while(m.find()){String component=canon(m.group(3));if(!m.group(2).equals(user)||!component.equals(selected))return null;String v=m.group(1)+" "+m.group(2)+" "+component+" "+m.group(4);if(result!=null&&!result.equals(v))return null;result=v;}
        return result;
    }
    private void waitLauncher(String pkg,int seconds)throws Exception{
        long end=SystemClock.elapsedRealtime()+seconds*1000L;int n=0;
        while(SystemClock.elapsedRealtime()<end){n=focusedPackage("neutral-launcher").startsWith(pkg+"/")?n+1:0;if(n>=2)return;SystemClock.sleep(1000);}
        throw new IllegalStateException("actual stock launcher did not stabilize");
    }
    private void neutral()throws Exception{
        for(int i=0;i<2;i++){String a=sh("neutral-system","dumpsys activity -a processes");need(a.contains("mProcessesReady=true")&&a.contains("mSystemReady=true")&&a.contains("mBooted=true")&&a.contains("mBooting=false")&&sh("neutral-system-pid","pidof system_server").equals(system)&&sh("neutral-package","cmd package path android").startsWith("package:")&&sh("neutral-user","am get-current-user").equals(user),"actual neutral stable system readiness");SystemClock.sleep(2000);}
        String home=component(sh("neutral-home-resolve","cmd package resolve-activity --brief -a android.intent.action.MAIN -c android.intent.category.HOME"),null),pkg=home.split("/")[0];
        need(pkg.equals("com.android.launcher3")||pkg.equals("com.google.android.apps.nexuslauncher"),"actual stock launcher only");
        sh("neutral-awake","svc power stayon true");sh("neutral-wake","input keyevent KEYCODE_WAKEUP");sh("neutral-keyguard","wm dismiss-keyguard");sh("neutral-stock-home","input keyevent KEYCODE_HOME");waitLauncher(pkg,90);
        String selected=component(sh("neutral-settings-resolve","cmd package resolve-activity --brief -a android.settings.SETTINGS"),SETTINGS);
        String started=sh("neutral-settings-start","am start -a android.settings.SETTINGS -n "+selected);
        Matcher dispatch=Pattern.compile("(?m)^Starting:\\s+Intent\\s+\\{([^\\n}]*)\\}\\s*$").matcher(started);
        need(dispatch.find(),"actual exact Settings dispatch missing");String body=dispatch.group(1);need(!dispatch.find()&&!Pattern.compile("(?mi)^\\s*(?:Error|Warning|Exception|SecurityException)(?:[:\\s]|$)").matcher(started).find(),"actual exact Settings dispatch adverse");
        List<String> fs=Arrays.asList(body.split("\\s+"));String cmp=null;for(String field:fs)if(field.startsWith("cmp=")){need(cmp==null,"duplicate exact Settings dispatch component");cmp=field.substring(4);}
        need(fs.contains("act=android.settings.SETTINGS")&&cmp!=null&&cmp.matches("[A-Za-z0-9_.]+/[A-Za-z0-9_.$]+")&&canon(cmp).equals(canon(selected)),"actual exact canonical dispatched Settings identity");
        long end=SystemClock.elapsedRealtime()+45000;String prev=null;int stable=0;
        while(SystemClock.elapsedRealtime()<end){
            String f=focusedPackage("neutral-settings-window"),w=sh("neutral-settings-focused-record","dumpsys window"),a=sh("neutral-settings-resumed","dumpsys activity activities");
            if(w.contains("mCurrentFocus=")&&Pattern.compile("(?m)^\\s*mCurrentFocus=.*Application Not Responding:").matcher(w).find())throw new IllegalStateException("actual neutral ANR");
            String fc=record(w,"mFocusedApp=",canon(selected)),rs=record(a,"topResumedActivity[=:]\\s*",canon(selected));if(rs==null&&!Pattern.compile("(?m)^\\s*topResumedActivity[=:]\\s*ActivityRecord\\{").matcher(a).find())rs=record(a,"mResumedActivity[=:]\\s*",canon(selected));
            String valid=!f.isEmpty()&&canon(f).equals(canon(selected))&&fc!=null&&fc.equals(rs)?fc:null;stable=valid!=null?(valid.equals(prev)?stable+1:1):0;prev=valid;if(stable>=2)break;SystemClock.sleep(1000);
        }
        need(stable>=2&&SystemClock.elapsedRealtime()<=end,"actual exact Settings focused/resumed same identity");
        snap("neutral-settings",SETTINGS);sh("neutral-home","input keyevent KEYCODE_HOME");waitLauncher(pkg,30);snap("neutral-launcher",pkg);sameGuest("neutral-final");
    }

    private void perform()throws Exception{
        sourceGate();
        File outer=context.getExternalFilesDir(null);need(outer!=null,"owned result path");results=new File(outer,"pixelgesture-native");need(results.mkdir(),"fresh scoped result directory");
        // Observe before our first automation registration. This does not itself admit a guest.
        beforeAutomation=accessibilitySnapshot();writeJson("accessibility-before-automation.json",beforeAutomation);
        need(emptyBaseline(nullable(beforeAutomation,"configured"),nullable(beforeAutomation,"global"),components(beforeAutomation)),"no configured or bound accessibility service before owned automation");
        ui=getUiAutomation(UiAutomation.FLAG_DONT_SUPPRESS_ACCESSIBILITY_SERVICES);need(ui!=null,"one actual ordinary-accessibility preserving UiAutomation");
        AccessibilityServiceInfo info=ui.getServiceInfo();need(info!=null,"actual accessibility service info");info.flags|=AccessibilityServiceInfo.FLAG_INCLUDE_NOT_IMPORTANT_VIEWS;ui.setServiceInfo(info);
        ownNonSuppressing=true;
        need(sh("qemu","getprop ro.kernel.qemu").equals("1")&&sh("ftl","settings get system firebase.test.lab").equals("true")&&sh("abi","getprop ro.product.cpu.abi").equals("arm64-v8a")&&sh("api","getprop ro.build.version.sdk").equals("36")&&sh("hardware","getprop ro.hardware").equals("ranchu")&&sh("boot-complete","getprop sys.boot_completed").equals("1")&&sh("locale","getprop ro.product.locale").startsWith("en"),"actual disposable owned test lab API/ABI/locale");
        serial=sh("serial-original","getprop ro.serialno");boot=sh("boot-original","cat /proc/sys/kernel/random/boot_id");system=sh("system-original","pidof system_server");user=sh("user-original","am get-current-user");
        need(serial.matches("[A-Za-z0-9_.:-]{1,128}")&&!serial.equals("unknown")&&boot.matches("[0-9a-f]{8}(?:-[0-9a-f]{4}){3}-[0-9a-f]{12}")&&system.matches("[1-9][0-9]*")&&user.equals("0")&&android.os.Process.myUserHandle().equals(UserHandle.getUserHandleForUid(android.os.Process.SYSTEM_UID)),"actual managed guest identity in current primary user");
        exactGuest=true;
        stoppedPackage("initial");need(!exists("old-ui-helper","io.pixelgesture.qa.tree")&&inactive(secure("initial-accessibility")),"fresh isolated service/helper");
        checkFile("actual-staged-product",APK,APK_SHA,APK_LEN);checkFile("actual-staged-old-signed",SIGNED_OLD,SIGNED_OLD_SHA,SIGNED_OLD_LEN);checkFile("actual-staged-new-signed",SIGNED_NEW,SIGNED_NEW_SHA,SIGNED_NEW_LEN);neutral();
        List<String> downloads=Arrays.asList(sh("initial-downloads","ls -1 "+DOWNLOAD).split("\\r?\\n"));need(!downloads.contains(EXPORT)&&!downloads.contains(EXPORT+".txt")&&!downloads.contains(BAD),"fresh no owned SAF fixture path");
        admitted=true;writeJson("neutral-admission.json",new JSONObject().put("serial",serial).put("boot",boot).put("system_server",system).put("user",user).put("single_ui_automation_flag",UiAutomation.FLAG_DONT_SUPPRESS_ACCESSIBILITY_SERVICES));
        install("fresh-native-install");nativeLifecycle();need(phases.size()==13,"full original lifecycle");uninstall("native-fixture-removed");
        sameGuest("fresh-picker");install("fresh-picker-install");pickerExercise();need(picker.size()==8,"all historical picker checks");
        practiceExercise();updatesExercise();need(extra.size()==8,"all additional actual practice/update states");
        uninstall("cleanup-owned-package");signedExercise();need(signedScreens.size()==10,"both actual old/new signed UI readbacks");
    }
    private void cleanupFile(String n,String file,String hash)throws Exception{
        if(file==null||hash==null)return;
        need(file.equals(EXPORT)||file.equals(EXPORT+".txt")||file.equals(BAD),"only owned generated SAF fixture");
        need(sh(n+"-sha","sha256sum "+DOWNLOAD+file).matches(Pattern.quote(hash)+"\\s+"+Pattern.quote(DOWNLOAD+file)),"owned fixture exact checksum before remove");
        sh(n+"-remove","rm "+DOWNLOAD+file);need(!Arrays.asList(sh(n+"-ls","ls -1 "+DOWNLOAD).split("\\r?\\n")).contains(file),"actual own fixture absent");
    }
    private void cleanup()throws Exception{
        sameGuest("cleanup");if(owned){exactInstalled("cleanup-installed-first");String[] s=secure();
            // The failed test may be deep in its own scroll view. Reopen/top the
            // exact owned verified APK before the existing strict off-state check.
            need(inactive(s)||active(s),"no foreign accessibility change");dismissPendingOwnedSaf();open();
            if(!inactive(s))disableService();
            state("Service off. Enable Pixel Gesture in Android settings.",0);uninstall("cleanup-owned-package");
        }
        signedCleanup();
        cleanupFile("export-cleanup",exportName,exportSha);cleanupFile("malformed-cleanup",BAD,badSha);
        stoppedPackage("cleanup-final");String[] finalSecure=secure("cleanup-accessibility");need(inactive(finalSecure),"final owned service disabled");sameGuest("cleanup-end");
        JSONObject finalProof=secureProofs.get(finalSecure);
        need(emptyBaseline(nullable(beforeAutomation,"configured"),nullable(beforeAutomation,"global"),components(beforeAutomation))
                &&mode(finalProof)==0&&components(finalProof).equals(components(beforeAutomation)),"restored original empty configured and bound service state");
        // No settings write: the framework will tear down the owned UiAutomation.
        // ACCESSIBILITY_ENABLED can remain 1 while that owned automation is registered.
        writeJson("accessibility-cleanup.json",new JSONObject().put("before_automation",beforeAutomation)
                .put("final_before_framework_teardown",finalProof).put("restored_empty_service_state",true).put("framework_teardown_pending",true));
        writeJson("cleanup.json",new JSONObject().put("exact_owned_fixture_absent",true).put("actual_secure_disabled",true).put("same_guest",true));
    }
    private void index(boolean good)throws Exception{
        File[] files=results.listFiles();need(files!=null&&files.length>0&&files.length<2000,"bounded raw evidence roster");JSONObject m=new JSONObject();long total=0;
        for(File f:files){need(f.isFile()&&f.getCanonicalFile().getParentFile().equals(results.getCanonicalFile())&&f.length()<=16*1024*1024&&(!good||f.length()>0),"bounded actual raw member");total+=f.length();need(total<256L*1024*1024,"bounded raw aggregate");try(InputStream in=new FileInputStream(f)){m.put(f.getName(),new JSONObject().put("bytes",f.length()).put("sha256",sha(read(in,16*1024*1024))));}}
        writeJson("evidence-index.json",new JSONObject().put("schema",SCOPE+"-evidence").put("success",good).put("files",m));
    }
}
