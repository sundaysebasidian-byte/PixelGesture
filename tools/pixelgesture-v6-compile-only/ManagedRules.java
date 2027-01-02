package io.pixelgesture.qa.managed;
import java.io.ByteArrayInputStream;
import java.nio.ByteBuffer;
import java.nio.charset.*;
import java.util.*;
import java.util.regex.*;
import javax.xml.parsers.DocumentBuilderFactory;
import org.w3c.dom.*;

/** Pure internal rules ported from the already frozen Python native test. */
final class ManagedRules {
    static final String PKG="com.pixelgesture.next";
    static final String RC="__PIXELGESTURE_MANAGED_SHELL_EXIT__=";
    static final String[] GESTURES=("left_in left_up left_down left_double left_triple left_long left_in_up left_in_down "+
        "right_in right_up right_down right_double right_triple right_long right_in_up right_in_down "+
        "bottom_up bottom_left bottom_right bottom_up_left bottom_up_right bottom_long bottom_double bottom_triple "+
        "top_left_down top_left_double top_left_long top_right_down top_right_double top_right_long "+
        "shake volume_chord volume_up_double volume_down_double volume_up_long volume_down_long").split(" ");
    static final List<String> ROSTER;
    static {
        List<String> k=new ArrayList<>(Arrays.asList("edge_width","haptic_enabled","touch_sensitivity","tap_timing"));
        for(String g:GESTURES){k.add(g);k.add(g+"_enabled");k.add(g+"_app_package");}
        ROSTER=Collections.unmodifiableList(k);
        need(GESTURES.length==36&&ROSTER.size()==112,"exact preset roster");
    }
    static void need(boolean v,String why){if(!v)throw new IllegalStateException(why);}
    static String utf(byte[] bytes)throws Exception{
        return StandardCharsets.UTF_8.newDecoder().onMalformedInput(CodingErrorAction.REPORT).onUnmappableCharacter(CodingErrorAction.REPORT).decode(ByteBuffer.wrap(bytes)).toString();
    }
    static byte[] frame(byte[] raw,byte[] err,boolean allowOne)throws Exception{
        String text=utf(raw);Matcher m=Pattern.compile("(?s)^(.*)\n"+RC+"([0-9]+)\\s*$").matcher(text);
        need(err.length==0&&m.matches()&&!m.group(1).contains(RC),"shell stream/marker exact");
        int ec=Integer.parseInt(m.group(2));need(ec==0||(allowOne&&ec==1&&m.group(1).trim().isEmpty()),"actual shell result");
        byte[] body=m.group(1).getBytes(StandardCharsets.UTF_8);need(body.length<=raw.length,"shell frame bounds");return body;
    }
    static int ownUid(String s){
        Matcher m=Pattern.compile("(?m)^package:"+Pattern.quote(PKG)+" uid:([0-9]+)$").matcher(s);
        need(m.find(),"actual package UID absent");int v=Integer.parseInt(m.group(1));need(v>=10000&&!m.find(),"actual unique app UID");return v;
    }
    static boolean secureOff(String first,String second){return (first.equals("null")||first.isEmpty())&&(second.equals("null")||second.isEmpty()||second.equals("0"));}
    // Direct provider values, not the shell's ambiguous printed "null".
    private static final String OWN_SERVICE=PKG+"/com.pixelgesture.GestureAccessibilityService";
    static boolean emptySetting(String v){return v==null||v.isEmpty();}
    static boolean knownGlobal(String v){return emptySetting(v)||v.equals("0")||v.equals("1");}
    static String shellSetting(String v){return v==null?"null":v;}
    static boolean emptyBaseline(String configured,String global,List<String> actualBound){
        // No admission authority here: this is the before-first-registration snapshot.
        return emptySetting(configured)&&knownGlobal(global)&&actualBound!=null&&actualBound.isEmpty();
    }
    static boolean pendingOwnTransition(String configured,String global,List<String> actualBound,boolean exactGuest,boolean ownNonSuppressing){
        return exactGuest&&ownNonSuppressing&&knownGlobal(global)&&actualBound!=null
                &&(emptySetting(configured)||OWN_SERVICE.equals(configured))
                &&(actualBound.isEmpty()||actualBound.equals(Collections.singletonList(OWN_SERVICE)));
    }
    static int managedServiceMode(String configured,String global,List<String> actualBound,boolean exactGuest,boolean ownNonSuppressing){
        if(!exactGuest||!ownNonSuppressing||actualBound==null||!knownGlobal(global))return -1;
        // Android 16 ACCESSIBILITY_ENABLED also reflects introspecting UiAutomation.
        // It must never alone confer permission to another component.
        if(emptySetting(configured)&&actualBound.isEmpty())return 0;
        if(OWN_SERVICE.equals(configured)&&"1".equals(global)&&actualBound.equals(Collections.singletonList(OWN_SERVICE)))return 1;
        return -1;
    }

    static boolean containsPackage(String lines,String pkg){return Arrays.asList(lines.split("\r?\n")).contains("package:"+pkg);}
    static Map<String,Boolean> overlays(String raw,int uid){
        String[] blocks=raw.split("(?m)^\\s*Window #[0-9]+ Window\\{",-1);need(blocks.length>1,"WMS window roster absent");
        Map<String,Boolean> out=new LinkedHashMap<>();
        for(int i=1;i<blocks.length;i++){
            String b=blocks[i];
            if(!Pattern.compile("\\bmOwnerUid="+uid+"\\b").matcher(b).find()||!Pattern.compile("\\bty=(?:ACCESSIBILITY_OVERLAY|2032)\\b").matcher(b).find())continue;
            need(Pattern.compile("\\bmHasSurface=(?:true|false)\\b").matcher(b).find()&&Pattern.compile("\\bmViewVisibility=0x[048]\\b").matcher(b).find(),"WMS unknown surface/visibility");
            String k=b.split("\r?\n",2)[0];need(!out.containsKey(k),"duplicate WMS identity");out.put(k,b.contains("mHasSurface=true")&&b.contains("mViewVisibility=0x0"));
        }return out;
    }
    static boolean visible(Map<String,Boolean> o,int count){return o.size()==count&&!o.containsValue(Boolean.FALSE);}
    static Map<String,String> prefs(byte[] data)throws Exception{
        need(data.length>0&&data.length<=2_000_000,"bounded preference XML");
        String raw=utf(data);need(!raw.contains("<!"),"no XML declarations/entities besides standard XML header");
        DocumentBuilderFactory f=DocumentBuilderFactory.newInstance();f.setNamespaceAware(false);f.setExpandEntityReferences(false);
        Document d=f.newDocumentBuilder().parse(new ByteArrayInputStream(data));Element root=d.getDocumentElement();need(root.getTagName().equals("map"),"prefs exact map");
        Map<String,String> out=new TreeMap<>();NodeList nodes=root.getChildNodes();
        for(int i=0;i<nodes.getLength();i++){
            Node n=nodes.item(i);
            if(n.getNodeType()!=Node.ELEMENT_NODE){need(n.getNodeType()==Node.TEXT_NODE&&n.getNodeValue().trim().isEmpty(),"unexpected prefs XML content");continue;}
            Element e=(Element)n;String name=e.getAttribute("name"),tag=e.getTagName();need(!name.isEmpty()&&!out.containsKey(name)&&Arrays.asList("string","boolean","int","long","float").contains(tag),"prefs exact key/type");
            String val;if(tag.equals("string")){need(e.getElementsByTagName("*").getLength()==0,"prefs scalar");val=e.getTextContent();}
            else{need(e.hasAttribute("value")&&e.getElementsByTagName("*").getLength()==0,"prefs exact value");val=e.getAttribute("value");}
            out.put(name,val);
        }
        return out;
    }
    static Map<String,String> diff(Map<String,String> before,Map<String,String> after){
        need(before.keySet().equals(after.keySet()),"same preference keys");Map<String,String>d=new TreeMap<>();for(String k:after.keySet())if(!after.get(k).equals(before.get(k)))d.put(k,after.get(k));return d;
    }
    static void checkProfile(Map<String,String> before,Map<String,String> after,Map<String,String> expected){need(diff(before,after).equals(expected),"exact named persistent changes");}
    // SharedPreferences.apply() updates the in-memory UI before disk. Permit only
    // the exact before value or the exact named target while observing persistence;
    // unrelated/missing/extra/third values or regression after convergence fail closed.
    interface PersistenceObservation { boolean observe(Map<String,String> now); }
    static final class NamedPersistence implements PersistenceObservation {
        final Map<String,String> before,expected;int consecutive;
        NamedPersistence(Map<String,String> before,Map<String,String> expected){
            need(before!=null&&expected!=null&&!expected.isEmpty()&&!before.containsValue(null)&&!expected.containsValue(null),"exact nonempty named persistence target");
            this.before=new TreeMap<>(before);this.expected=new TreeMap<>(expected);
            for(Map.Entry<String,String> e:this.expected.entrySet())need(this.before.containsKey(e.getKey())&&e.getValue()!=null&&!Objects.equals(this.before.get(e.getKey()),e.getValue()),"actual named target differs from baseline");
        }
        public boolean observe(Map<String,String> now){
            need(now!=null&&!now.containsValue(null)&&before.keySet().equals(now.keySet()),"same preference keys during durable observation");
            Map<String,String> d=diff(before,now);
            for(Map.Entry<String,String> e:d.entrySet())need(expected.containsKey(e.getKey())&&Objects.equals(expected.get(e.getKey()),e.getValue()),"only exact named persistent changes during observation");
            if(!d.equals(expected)){need(consecutive==0,"persistent state regressed after exact target");return false;}
            checkProfile(before,now,expected);return ++consecutive>=2;
        }
    }
    // A single app-picker/preset Editor.apply() modifies all named values atomically.
    // Permit only the full before or full target map (including explicit key addition).
    static final class ExactPersistence implements PersistenceObservation {
        final Map<String,String> before,target;int consecutive;
        ExactPersistence(Map<String,String> before,Map<String,String> target){
            need(before!=null&&target!=null&&!before.equals(target)&&!before.containsValue(null)&&!target.containsValue(null),"exact differing atomic persistent states");
            this.before=new TreeMap<>(before);this.target=new TreeMap<>(target);
        }
        public boolean observe(Map<String,String> now){
            need(now!=null&&(now.equals(before)||now.equals(target)),"only exact original or atomic persistent target");
            if(!now.equals(target)){need(consecutive==0,"atomic persistence regressed after exact target");return false;}
            return ++consecutive>=2;
        }
    }
    static void validateExport(byte[] data,Map<String,String> prefs)throws Exception{
        need(data.length>0&&data.length<=16384&&data[data.length-1]=='\n',"actual bounded preset bytes");
        String[] lines=utf(data).split("\n",-1);need(lines.length==114&&lines[0].equals("PixelGesture-preset-v1")&&lines[113].isEmpty(),"header and exact 112 lines");
        for(int i=0;i<ROSTER.size();i++){
            String k=ROSTER.get(i);String[] parts=lines[i+1].split("=",-1);need(parts.length==2&&parts[0].equals(k),"exact ordered roster");
            String v=prefs.get(k);if(v==null&&k.endsWith("_app_package"))v="";need(v!=null&&v.equals(parts[1]),"exact exported persistent value");
        }
    }
    static int[] bounds(String s){
        Matcher m=Pattern.compile("\\[([0-9]+),([0-9]+)\\]\\[([0-9]+),([0-9]+)\\]").matcher(s);
        need(m.matches(),"valid UI bounds");int[] a={Integer.parseInt(m.group(1)),Integer.parseInt(m.group(2)),Integer.parseInt(m.group(3)),Integer.parseInt(m.group(4))};need(a[2]-a[0]>=4&&a[3]-a[1]>=4,"nonempty UI target");return a;
    }

    // Exact native SAF owners only: stock AOSP and Google's API36 system
    // DocumentsUI variant. Resolution and system-only package membership are
    // validated before the owned app launches either picker.
    static final String SAF_CREATE="cmd package resolve-activity --brief -a android.intent.action.CREATE_DOCUMENT -c android.intent.category.OPENABLE -t text/plain";
    static final String SAF_OPEN="cmd package resolve-activity --brief -a android.intent.action.OPEN_DOCUMENT -c android.intent.category.OPENABLE -t '*/*'";
    static boolean knownSaf(String pkg){return "com.android.documentsui".equals(pkg)||"com.google.android.documentsui".equals(pkg);}
    static String resolvedSaf(String raw){
        Matcher m=Pattern.compile("(?m)^\\s*([A-Za-z0-9_.]+/[A-Za-z0-9_.$]+)\\s*$").matcher(raw);
        need(m.find(),"exact SAF resolved activity absent");String c=m.group(1);
        String pkg=c.substring(0,c.indexOf('/'));
        need(!m.find()&&knownSaf(pkg),"unique allowed native SAF owner");return pkg;
    }
    static boolean systemSaf(String pkg,String actual){return knownSaf(pkg)&&actual!=null&&actual.trim().equals("package:"+pkg);}
    static boolean exactSafFocus(String pkg,String component){
        return knownSaf(pkg)&&component!=null&&component.matches(Pattern.quote(pkg)+"/[A-Za-z0-9_.$]+");
    }
    static boolean exactSafOwner(String pkg,String root,String component){return knownSaf(pkg)&&pkg.equals(root)&&exactSafFocus(pkg,component);}
    interface SafNode {
        String safPackage();String safId();String safText();String safClass();boolean safUsable();boolean safClickable();
    }
    enum SafTarget { EXPORT_TITLE, SAVE, DOWNLOADS_BREADCRUMB, DOWNLOADS_HEADER }
    static <T extends SafNode> T safTarget(String pkg,String root,List<T> nodes,SafTarget target,String exportName){
        if(!knownSaf(pkg)||!pkg.equals(root))return null;
        T got=null;
        for(T n : nodes){
            if(!pkg.equals(n.safPackage())||!n.safUsable())continue;
            String id=n.safId(),txt=n.safText(),klass=n.safClass();
            // Explicit equality keeps class roster stable across javac17/21
            // without relying on the compiler's synthetic enum-switch map.
            boolean ok;
            if(target==SafTarget.EXPORT_TITLE)ok=id.equals("android:id/title")&&klass.equals("android.widget.EditText")&&txt.equals(exportName);
            else if(target==SafTarget.SAVE)ok=id.equals("android:id/button1")&&klass.equals("android.widget.Button")&&n.safClickable()&&(txt.equals("SAVE")||txt.equals("Save"));
            else if(target==SafTarget.DOWNLOADS_BREADCRUMB)ok=id.equals(pkg+":id/breadcrumb_text")&&klass.equals("android.widget.TextView")&&txt.equals("Downloads");
            else if(target==SafTarget.DOWNLOADS_HEADER)ok=id.equals(pkg+":id/header_title")&&klass.equals("android.widget.TextView")&&txt.equals("Files in Downloads");
            else throw new IllegalStateException("unknown exact SAF target");
            if(ok){need(got==null,"ambiguous exact SAF target");got=n;}
        }
        return got;
    }
    static <T extends SafNode> boolean safDownloads(String pkg,String root,List<T> nodes){
        return safTarget(pkg,root,nodes,SafTarget.DOWNLOADS_BREADCRUMB,"")!=null&&safTarget(pkg,root,nodes,SafTarget.DOWNLOADS_HEADER,"")!=null;
    }
}
