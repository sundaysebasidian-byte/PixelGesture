package io.pixelgesture.qa.managed;
import java.util.*;
import static io.pixelgesture.qa.managed.ManagedRules.*;

/** Synthetic pure controls only. No real device, activity or private XML. */
public final class PickerRulesCompileTest {
 static int passed, rejected;
 static void check(boolean b) { if(!b) throw new AssertionError("picker rule mismatch"); passed++; }
 interface Attempt { void run() throws Exception; }
 static void reject(Attempt a) throws Exception {
  try { a.run(); throw new AssertionError("ambiguous or unknown input accepted"); }
  catch(IllegalStateException expected){ rejected++; }
 }
 static final class Node implements SafNode {
  final String p,id,t,cl; final boolean visible,click;
  Node(String p,String id,String t,String cl,boolean visible,boolean click){
   this.p=p;this.id=id;this.t=t;this.cl=cl;this.visible=visible;this.click=click;
  }
  public String safPackage(){return p;} public String safId(){return id;} public String safText(){return t;}
  public String safClass(){return cl;} public boolean safUsable(){return visible;} public boolean safClickable(){return click;}
 }
 static final String NAME="PixelGesture-settings.pgpreset";
 static final String GOOGLE="com.google.android.documentsui", AOSP="com.android.documentsui";
 static Node save(String p,String id,String text,String cls,boolean visible,boolean click){return new Node(p,id,text,cls,visible,click);}
 static List<Node> fixture(String p){
  return Arrays.asList(new Node(p,"android:id/title",NAME,"android.widget.EditText",true,true),
   new Node(p,"android:id/button1",p.equals(GOOGLE)?"SAVE":"Save","android.widget.Button",true,true),
   new Node(p,p+":id/breadcrumb_text","Downloads","android.widget.TextView",true,false),
   new Node(p,p+":id/header_title","Files in Downloads","android.widget.TextView",true,false));
 }
 public static void main(String[] args)throws Exception{
  check(args.length==0);
  for(String p:Arrays.asList(GOOGLE,AOSP)){
   List<Node> n=fixture(p);String f=p+"/.picker.PickActivity";
   check(resolvedSaf(f).equals(p)); check(systemSaf(p,"package:"+p+"\n"));
   check(exactSafOwner(p,p,f)); check(safDownloads(p,p,n));
   check(safTarget(p,p,n,SafTarget.EXPORT_TITLE,NAME)!=null);
   check(safTarget(p,p,n,SafTarget.SAVE,NAME)!=null);
   check(safTarget(p,p,n,SafTarget.EXPORT_TITLE,"different.pgpreset")==null);
   check(!exactSafOwner(p,p+".evil",f));check(!exactSafOwner(p,p,p+".evil/.Fake"));
   check(!systemSaf(p,"package:"+p+"\npackage:other"));
   List<Node> missing=new ArrayList<>(n);missing.removeIf(x->x.id.equals("android:id/button1"));
   check(safTarget(p,p,missing,SafTarget.SAVE,NAME)==null);
   for(Node a:Arrays.asList(
    save("unknown","android:id/button1","SAVE","android.widget.Button",true,true),
    save(p,"wrong:id/button1","SAVE","android.widget.Button",true,true),
    save(p,"android:id/button1","Save as","android.widget.Button",true,true),
    save(p,"android:id/button1","SAVE","android.widget.TextView",true,true),
    save(p,"android:id/button1","SAVE","android.widget.Button",false,true),
    save(p,"android:id/button1","SAVE","android.widget.Button",true,false))){
      List<Node> malformed=new ArrayList<>(missing);malformed.add(a);
      check(safTarget(p,p,malformed,SafTarget.SAVE,NAME)==null);
   }
   List<Node> duplicate=new ArrayList<>(n);duplicate.add(n.get(1));
   reject(()->safTarget(p,p,duplicate,SafTarget.SAVE,NAME));
   List<Node> noBreadcrumb=new ArrayList<>(n);noBreadcrumb.removeIf(x->x.id.endsWith("breadcrumb_text"));
   check(!safDownloads(p,p,noBreadcrumb));
   List<Node> noHeader=new ArrayList<>(n);noHeader.removeIf(x->x.id.endsWith("header_title"));
   check(!safDownloads(p,p,noHeader));
   check(safTarget(p,"unowned",n,SafTarget.SAVE,NAME)==null);
  }
  reject(()->resolvedSaf("android/.ResolverActivity"));
  reject(()->resolvedSaf(GOOGLE+"/.Picker\n"+AOSP+"/.Picker"));
  reject(()->resolvedSaf(GOOGLE+".evil/.Picker"));
  reject(()->resolvedSaf("No activity found"));
  if(passed!=41 || rejected!=6) throw new AssertionError("exact synthetic control count");
  System.out.println("PG_V6_PURE_SYNTHETIC passed="+passed+" rejected="+rejected+" no_device=true");
 }
}
