package io.pixelgesture.qa.tree;

import android.accessibilityservice.AccessibilityServiceInfo;
import android.app.Activity;
import android.app.Instrumentation;
import android.app.UiAutomation;
import android.graphics.Rect;
import android.os.Bundle;
import android.util.Base64;
import android.util.DisplayMetrics;
import android.util.Xml;
import android.view.WindowManager;
import android.view.accessibility.AccessibilityNodeInfo;
import org.xmlpull.v1.XmlSerializer;
import java.io.ByteArrayOutputStream;

/** One self-targeted public-SDK instrumentation. Never instruments the product. */
public final class UiTreeInstrumentation extends Instrumentation {
    private static final int MAX_NODES = 4096, MAX_DEPTH = 96, MAX_BYTES = 180000;
    private int nodes;
    private int width, height;
    @Override public void onCreate(Bundle arguments) { super.onCreate(arguments); start(); }
    private static void need(boolean condition) {
        if (!condition) throw new IllegalStateException("UI tree admission");
    }
    private static String clean(CharSequence s) {
        if (s == null) return "";
        StringBuilder out = new StringBuilder();
        for (int i = 0; i < s.length();) {
            int x = Character.codePointAt(s, i); i += Character.charCount(x);
            if (x == 9 || x == 10 || x == 13 || (x >= 32 && x <= 0xd7ff) ||
                    (x >= 0xe000 && x <= 0xfffd) || (x >= 0x10000 && x <= 0x10ffff)) out.appendCodePoint(x);
            else out.append('\ufffd');
        }
        return out.toString();
    }
    private void node(XmlSerializer xml, AccessibilityNodeInfo n, int depth) throws Exception {
        need(depth <= MAX_DEPTH && ++nodes <= MAX_NODES);
        Rect r = new Rect(); n.getBoundsInScreen(r);
        if (!r.intersect(0,0,width,height)) r.setEmpty();
        xml.startTag(null,"node");
        xml.attribute(null,"text",clean(n.getText()));
        xml.attribute(null,"resource-id",clean(n.getViewIdResourceName()));
        xml.attribute(null,"class",clean(n.getClassName()));
        xml.attribute(null,"package",clean(n.getPackageName()));
        xml.attribute(null,"content-desc",clean(n.getContentDescription()));
        xml.attribute(null,"enabled",Boolean.toString(n.isEnabled()));
        xml.attribute(null,"clickable",Boolean.toString(n.isClickable()));
        xml.attribute(null,"checkable",Boolean.toString(n.isCheckable()));
        xml.attribute(null,"checked",Boolean.toString(n.isChecked()));
        xml.attribute(null,"focusable",Boolean.toString(n.isFocusable()));
        xml.attribute(null,"focused",Boolean.toString(n.isFocused()));
        xml.attribute(null,"scrollable",Boolean.toString(n.isScrollable()));
        xml.attribute(null,"selected",Boolean.toString(n.isSelected()));
        xml.attribute(null,"bounds","["+r.left+","+r.top+"]["+r.right+","+r.bottom+"]");
        /* Same visible active-window hierarchy as the stock dump tool. */
        for(int i=0;i<n.getChildCount();i++) {
            AccessibilityNodeInfo child=n.getChild(i);
            if(child != null) try { if(child.isVisibleToUser()) node(xml,child,depth+1); }
            finally { child.recycle(); }
        }
        xml.endTag(null,"node");
    }
    @Override public void onStart() {
        Bundle result = new Bundle(); int status=Activity.RESULT_CANCELED;
        try {
            // Android's documented flag preserves ordinary accessibility services.
            // Do not create a competing runner or use hidden APIs/shell identity.
            int flag=UiAutomation.FLAG_DONT_SUPPRESS_ACCESSIBILITY_SERVICES;
            UiAutomation automation=getUiAutomation(flag);
            need(automation!=null);
            AccessibilityServiceInfo info=automation.getServiceInfo(); need(info!=null);
            // Android16 stock dump defaults to uncompressed (include not-important views).
            info.flags |= AccessibilityServiceInfo.FLAG_INCLUDE_NOT_IMPORTANT_VIEWS;
            automation.setServiceInfo(info);
            automation.waitForIdle(1000L,10000L);
            WindowManager wm=getTargetContext().getSystemService(WindowManager.class); need(wm!=null);
            DisplayMetrics metrics=new DisplayMetrics(); wm.getDefaultDisplay().getRealMetrics(metrics);
            width=metrics.widthPixels;height=metrics.heightPixels;
            need(width>0 && width<=4096 && height>0 && height<=4096);
            AccessibilityNodeInfo root=automation.getRootInActiveWindow();need(root!=null);
            ByteArrayOutputStream body=new ByteArrayOutputStream(); XmlSerializer xml=Xml.newSerializer();
            xml.setOutput(body,"UTF-8");xml.startDocument("UTF-8",true);xml.startTag(null,"hierarchy");
            try {node(xml,root,0);} finally {root.recycle();}
            xml.endTag(null,"hierarchy");xml.endDocument();xml.flush();
            byte[] data=body.toByteArray(); need(data.length>0 && data.length<=MAX_BYTES);
            result.putString("qa_tree",Base64.encodeToString(data,Base64.NO_WRAP));
            result.putInt("qa_nodes",nodes);result.putInt("qa_flag",flag);
            result.putString("qa_status","ACTUAL_NON_SUPPRESSING_HIERARCHY");
            status=Activity.RESULT_OK;
        } catch(Exception e) {result=new Bundle(); result.putString("qa_status","HOLD_"+e.getClass().getSimpleName());}
        // Standard framework-owned lifecycle: finish performs the one teardown.
        // No nested registration, no manual disconnect, no swallowed finish error.
        finish(status,result);
    }
}
